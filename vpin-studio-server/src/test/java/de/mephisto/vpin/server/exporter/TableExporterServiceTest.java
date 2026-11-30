package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TableExporterServiceTest {

  @Mock
  private FrontendService frontendService;

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private GameService gameService;

  @Mock
  private PupPacksService pupPacksService;

  @InjectMocks
  private TableExporterService service;

  private Game game(int id, String name) {
    Game game = new Game();
    game.setId(id);
    game.setGameDisplayName(name);
    game.setGameFileName(name + ".vpx");
    game.setEmulatorId(1);
    game.setGameFile(new File("does-not-exist/" + name + ".vpx"));
    return game;
  }

  @Test
  void export_headersOnly_whenNoEmulators() throws Exception {
    when(emulatorService.getValidGameEmulators()).thenReturn(Collections.emptyList());

    ExportTable table = service.exportTable(ExportOptions.parse(new HashMap<>()));

    assertThat(table.getHeaders()).contains("gameDisplayName", pupColumn(), "POVFileExists");
    assertThat(table.getHeaders()).doesNotHaveDuplicates();
    assertThat(table.getRows()).isEmpty();
  }

  private static String pupColumn() {
    return TableExporterService.COLUMN_PUP_PACK_INSTALLED;
  }

  @Test
  void export_specificEmulator_doesNotLoadAllEmulators() throws Exception {
    when(gameService.getKnownGames(99)).thenReturn(Collections.emptyList());

    service.exportTable(ExportOptions.parse(Map.of("emulatorId", "99")));

    verify(emulatorService, never()).getValidGameEmulators();
  }

  @Test
  void export_rowsMatchHeaders_andFrontendDuplicatesArePrefixed() throws Exception {
    when(gameService.getKnownGames(1)).thenReturn(List.of(game(1, "Attack;From \"Mars\""), game(2, "Medieval")));
    TableDetails details = new TableDetails();
    details.setGameDisplayName("Frontend Name");
    when(frontendService.getTableDetails(anyInt())).thenReturn(details);
    when(pupPacksService.hasPupPack(any())).thenReturn(true);

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("emulatorId", "1")));

    assertThat(table.getHeaders()).doesNotHaveDuplicates();
    assertThat(table.getRows()).hasSize(2);
    List<String> row = table.getRows().get(0);
    assertThat(row).hasSameSizeAs(table.getHeaders());
    assertThat(row.get(table.getHeaders().indexOf("gameDisplayName"))).isEqualTo("Attack;From \"Mars\"");
    assertThat(row.get(table.getHeaders().indexOf(TableExporterService.FRONTEND_PREFIX + "gameDisplayName"))).isEqualTo("Frontend Name");
    assertThat(row.get(table.getHeaders().indexOf(pupColumn()))).isEqualTo("true");
  }

  @Test
  void export_sourceStudio_doesNotReadFrontendData() throws Exception {
    when(gameService.getKnownGames(1)).thenReturn(List.of(game(1, "Medieval")));

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("emulatorId", "1", "source", "studio")));

    verify(frontendService, never()).getTableDetails(anyInt());
    assertThat(table.getHeaders()).noneMatch(h -> h.startsWith(TableExporterService.FRONTEND_PREFIX));
    assertThat(table.getRows().get(0)).hasSameSizeAs(table.getHeaders());
  }

  @Test
  void export_sourceFrontend_hasNoStudioColumns() throws Exception {
    when(gameService.getKnownGames(1)).thenReturn(List.of(game(1, "Medieval")));
    when(frontendService.getTableDetails(1)).thenReturn(null);

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("emulatorId", "1", "source", "frontend")));

    assertThat(table.getHeaders()).doesNotContain(pupColumn(), "POVFileExists");
    assertThat(table.getRows().get(0)).hasSameSizeAs(table.getHeaders());
    verifyNoInteractions(pupPacksService);
  }

  @Test
  void export_ignoreList_removesColumns() throws Exception {
    when(emulatorService.getValidGameEmulators()).thenReturn(Collections.emptyList());

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("ignoreList", "rom, POVFileExists," + pupColumn())));

    assertThat(table.getHeaders()).doesNotContain("rom", "POVFileExists", pupColumn());
  }

  @Test
  void export_csv_customDelimiter() throws Exception {
    when(emulatorService.getValidGameEmulators()).thenReturn(Collections.emptyList());

    String csv = service.export(Map.of("delimiter", "|"));

    assertThat(csv).contains("|gameDisplayName|");
  }
}
