package de.mephisto.vpin.server.games;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.GameEntry;
import de.mephisto.vpin.server.frontend.standalone.StandaloneConnector;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/**
 * The VPS id of the information file with a real {@link StandaloneConnector} when a VPS link is set or reset.
 */
@ExtendWith(MockitoExtension.class)
public class GameServiceVpsLinkTest {
  private static final int GAME_ID = 1;
  private static final int EMU_ID = 1;
  private static final String TABLE = "Twister (Sega 1996)/Twister.vpx";

  @TempDir
  File tablesFolder;

  @Mock
  private FrontendService frontendService;
  @Mock
  private GameDetailsRepositoryService gameDetailsRepositoryService;
  @Mock
  private VpsService vpsService;
  @Mock
  private GameLifecycleService gameLifecycleService;

  @InjectMocks
  private GameService gameService;

  private final GameDetails gameDetails = new GameDetails();
  private StandaloneConnector connector;
  private File table;
  private File infoFile;

  @BeforeEach
  void setUp() throws Exception {
    table = new File(tablesFolder, TABLE);
    table.getParentFile().mkdirs();
    table.createNewFile();
    infoFile = new File(table.getParentFile(), "Twister (Sega 1996).info");
    Files.writeString(infoFile.toPath(), "{\"Info\": {\"Title\": \"Twister\", \"VPSId\": \"abc123\"}, \"User\": {\"Rating\": 8}}");

    GameEmulator emulator = new GameEmulator();
    emulator.setId(EMU_ID);
    emulator.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    emulator.setGamesDirectory(tablesFolder.getAbsolutePath());
    connector = spy(new StandaloneConnector());
    lenient().doReturn(emulator).when(connector).getEmulator(EMU_ID);
    ReflectionTestUtils.setField(connector, "mapFilenames", new HashMap<>(Map.of(GAME_ID, new GameEntry(EMU_ID, TABLE, GAME_ID))));

    lenient().when(frontendService.getFrontendType()).thenReturn(FrontendType.Standalone);
    lenient().when(frontendService.getTableInfoVpsId(GAME_ID)).thenAnswer(i -> connector.getTableInfoVpsId(GAME_ID));
    lenient().doAnswer(i -> {
      connector.vpsLink(i.getArgument(0), i.getArgument(1), i.getArgument(2));
      return null;
    }).when(frontendService).vpsLink(anyInt(), any(), any());
    lenient().doAnswer(i -> {
      connector.removeTableInfoVpsId(i.getArgument(0));
      return null;
    }).when(frontendService).removeTableInfoVpsId(anyInt());
    lenient().when(gameDetailsRepositoryService.findByPupId(GAME_ID)).thenReturn(gameDetails);
  }

  @Test
  void reset_removesTheVpsIdBeforeTheResetIsSaved() throws Exception {
    gameDetails.setExtTableId("abc123");
    gameDetails.setExtTableVersionId("v1");
    doAnswer(i -> {
      assertThat(infoVpsId()).isNull();
      return null;
    }).when(gameDetailsRepositoryService).saveAndFlush(any());

    gameService.vpsLink(GAME_ID, null, null);

    assertThat(gameDetails.getExtTableId()).isNull();
    assertThat(gameDetails.getExtTableVersionId()).isNull();
    // not matched again
    assertThat(gameDetails.isVpsAutoMatched()).isTrue();
    assertThat(infoVpsId()).isNull();
    assertThat(connector.getTableDetails(GAME_ID).getWebGameId()).isNull();
    assertThat(Files.readString(infoFile.toPath())).contains("Twister").contains("Rating");
  }

  /**
   * The table data dialog saves its table details before the VPS link, they may still have the VPS id of a link that
   * has been reset already.
   */
  @Test
  void reset_ofAnAlreadyResetTable_removesAnIdWrittenByOutdatedTableDetails() {
    lenient().when(vpsService.getTableById("abc123")).thenReturn(new VpsTable());
    gameDetails.setExtTableId("abc123");
    TableDetails outdated = connector.getTableDetails(GAME_ID);
    gameService.vpsLink(GAME_ID, null, null);

    connector.saveTableDetails(GAME_ID, outdated);
    assertThat(infoVpsId()).isEqualTo("abc123");
    gameService.vpsLink(GAME_ID, null, null);

    assertThat(infoVpsId()).isNull();
  }

  /**
   * Same modification time as before, so only an updated cache returns the new state.
   */
  @Test
  void reset_updatesTheCachedInformationFile() {
    assertThat(connector.getTableInfoVpsId(GAME_ID)).isEqualTo("abc123");
    long lastModified = infoFile.lastModified();

    connector.removeTableInfoVpsId(GAME_ID);

    assertThat(infoFile.setLastModified(lastModified)).isTrue();
    assertThat(connector.getTableInfoVpsId(GAME_ID)).isNull();
  }

  @Test
  void reset_keepsAnUnknownIdThatWasNeverLinked() {
    gameService.vpsLink(GAME_ID, null, null);

    assertThat(infoVpsId()).isEqualTo("abc123");
  }

  @Test
  void link_writesTheNewVpsId() {
    gameDetails.setExtTableId("abc123");

    gameService.vpsLink(GAME_ID, "def456", "v2");

    assertThat(gameDetails.getExtTableId()).isEqualTo("def456");
    assertThat(infoVpsId()).isEqualTo("def456");
    assertThat(connector.getTableInfoVpsVersionId(GAME_ID)).isEqualTo("v2");
    verify(frontendService, never()).removeTableInfoVpsId(anyInt());
  }

  @Test
  void link_versionIsKeptByOtherChangesAndRemovedWithTheLink() throws Exception {
    gameService.vpsLink(GAME_ID, "abc123", "v1");
    connector.saveTableDetails(GAME_ID, connector.getTableDetails(GAME_ID));
    assertThat(connector.getTableInfoVpsVersionId(GAME_ID)).isEqualTo("v1");

    gameService.vpsLink(GAME_ID, "abc123", null);
    assertThat(infoVpsId()).isEqualTo("abc123");
    assertThat(connector.getTableInfoVpsVersionId(GAME_ID)).isNull();

    gameService.vpsLink(GAME_ID, "abc123", "v1");
    gameService.vpsLink(GAME_ID, null, null);
    assertThat(Files.readString(infoFile.toPath())).doesNotContain("VPSId").doesNotContain("VPSVersionId").contains("Rating");
  }

  /**
   * The version of a file that is shared by the tables of a folder is the one of the table linked last.
   */
  @Test
  void versionOfASharedInformationFile_isNotUsed() throws Exception {
    gameService.vpsLink(GAME_ID, "abc123", "v1");
    new File(table.getParentFile(), "Other version.vpx").createNewFile();

    assertThat(connector.getTableInfoVpsVersionId(GAME_ID)).isNull();
    assertThat(connector.getTableInfoVpsId(GAME_ID)).isEqualTo("abc123");
  }

  @Test
  void reset_ofOtherFrontends_removesTheVpsIdOfTheLink() {
    lenient().when(frontendService.getFrontendType()).thenReturn(FrontendType.Popper);
    gameDetails.setExtTableId("abc123");

    gameService.vpsLink(GAME_ID, null, null);

    assertThat(infoVpsId()).isNull();
  }

  /**
   * The table data dialog also saves the empty VPS link of a table that is not linked.
   */
  @Test
  void reset_ofOtherFrontends_keepsAnIdThatWasNeverLinked() {
    lenient().when(vpsService.getTableById("abc123")).thenReturn(new VpsTable());
    for (FrontendType type : List.of(FrontendType.Popper, FrontendType.PinballX, FrontendType.PinballY)) {
      lenient().when(frontendService.getFrontendType()).thenReturn(type);

      gameService.vpsLink(GAME_ID, null, null);
    }

    verify(frontendService, never()).removeTableInfoVpsId(anyInt());
  }

  private String infoVpsId() {
    return VpxTableInfoFile.read(table).getVpsId();
  }
}
