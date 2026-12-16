package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.TableFolderRenameResult;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.vr.VRService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class TableFolderRenameServiceTest {

  @TempDir
  File tablesFolder;

  @Mock
  private FrontendService frontendService;
  @Mock
  private FrontendStatusService frontendStatusService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @Mock
  private BackglassService backglassService;
  @Mock
  private VRService vrService;
  @InjectMocks
  private TableFolderRenameService service;

  private final List<Game> games = new ArrayList<>();
  /** the game file names of the frontend database */
  private final Map<Integer, String> database = new HashMap<>();
  /** the database update of this game is lost */
  private int failingGameId = -1;

  @BeforeEach
  void setUp() throws IOException {
    addGame(1, "Twister", "Twister v1.0.vpx");
    addGame(2, "Twister", "Twister v1.1.vpx");
    addGame(3, "Twister 2", "Twister 2.vpx");
    addGame(4, null, "Root.vpx");

    when(frontendService.getGames()).thenReturn(games);
    when(vrService.restoreTableIni(any())).thenReturn(true);
    when(frontendService.getTableDetails(anyInt())).thenAnswer(i -> {
      TableDetails tableDetails = new TableDetails();
      tableDetails.setGameFileName(database.get(i.<Integer>getArgument(0)));
      return tableDetails;
    });
    doAnswer(i -> {
      int id = i.getArgument(0);
      if (id != failingGameId) {
        database.put(id, i.<TableDetails>getArgument(1).getGameFileName());
      }
      return null;
    }).when(frontendService).saveTableDetails(anyInt(), any());
  }

  private void addGame(int id, String folder, String name) throws IOException {
    File file = folder != null ? new File(new File(tablesFolder, folder), name) : new File(tablesFolder, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), name);

    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getGamesFolder()).thenReturn(tablesFolder);
    when(emulator.getGameFileName(any(File.class))).thenAnswer(i -> tablesFolder.toPath().relativize(i.<File>getArgument(0).toPath()).toString());

    Game game = mock(Game.class);
    when(game.getId()).thenReturn(id);
    when(game.isVpxGame()).thenReturn(true);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getEmulatorId()).thenReturn(1);
    when(game.getGameFile()).thenReturn(file);
    when(game.getGameFolder()).thenReturn(file.getParentFile());
    games.add(game);
    database.put(id, path(folder, name));
    when(frontendService.getOriginalGame(id)).thenReturn(game);
  }

  private static String path(String folder, String name) {
    return folder != null ? folder + File.separator + name : name;
  }

  @Test
  void updatesAllTablesOfTheFolder() {
    TableFolderRenameResult result = service.rename(2, " Twister (Sega 1996) ");

    assertThat(result.getError()).isNull();
    assertThat(result.getGameIds()).containsExactly(1, 2);
    assertThat(database).containsEntry(1, path("Twister (Sega 1996)", "Twister v1.0.vpx"))
        .containsEntry(2, path("Twister (Sega 1996)", "Twister v1.1.vpx"))
        .containsEntry(3, path("Twister 2", "Twister 2.vpx"))
        .containsEntry(4, "Root.vpx");
    assertThat(new File(tablesFolder, "Twister (Sega 1996)/Twister v1.1.vpx")).exists();
    assertThat(new File(tablesFolder, "Twister")).doesNotExist();
    verify(backglassService).tableFolderRenamed(eq(1), any(), any());
  }

  @Test
  void revertsEverythingIfTheDatabaseUpdateFails() {
    Map<Integer, String> before = new HashMap<>(database);
    failingGameId = 2;

    TableFolderRenameResult result = service.rename(1, "New");

    assertThat(result.getError()).isNotNull();
    assertThat(database).isEqualTo(before);
    assertThat(new File(tablesFolder, "Twister/Twister v1.0.vpx")).exists();
    assertThat(new File(tablesFolder, "New")).doesNotExist();
    verify(backglassService, never()).tableFolderRenamed(anyInt(), any(), any());
  }

  @Test
  void rejectsInvalidRequests() {
    Map<Integer, String> before = new HashMap<>(database);
    for (String name : new String[]{null, " ", "..", "a/b", "a\\b", "a:b", "con", "name."}) {
      assertThat(service.rename(1, name).getError()).as("name: %s", name).isNotNull();
    }
    assertThat(service.rename(1, "Twister 2").getError()).contains("already exists");
    assertThat(service.rename(4, "New").getError()).contains("no table folder");
    assertThat(service.rename(99, "New").getError()).isNotNull();
    assertThat(database).isEqualTo(before);
    assertThat(new File(tablesFolder, "Twister/Twister v1.0.vpx")).exists();
  }
}
