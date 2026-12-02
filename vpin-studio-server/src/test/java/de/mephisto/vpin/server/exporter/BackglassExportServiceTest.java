package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class BackglassExportServiceTest {

  @Mock
  private FrontendService frontendService;

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private BackglassService backglassService;

  @Mock
  private GameService gameService;

  @InjectMocks
  private BackglassExportService service;

  @Test
  void export_headersOnly_whenNoGames() throws Exception {
    when(emulatorService.getValidGameEmulators()).thenReturn(Collections.emptyList());

    ExportTable table = service.exportTable(ExportOptions.parse(new HashMap<>()));

    assertThat(table.getRows()).isEmpty();
    assertThat(table.getHeaders()).startsWith("gameId", "vpxFile", "backglassHidden", "dmdHidden", "startInBackground", "hideGrill");
    assertThat(table.getHeaders()).contains("nbScores", "numberOfPlayers", "tableType", "author");
    assertThat(table.getHeaders()).doesNotContain("scores", "filename", "class");
    verify(backglassService, never()).getDirectB2SData(any());
  }

  @Test
  void export_allColumnsAreExported(@TempDir Path dir) throws Exception {
    File b2s = Files.createFile(dir.resolve("table.directb2s")).toFile();
    Game game = mock(Game.class);
    when(game.getId()).thenReturn(7);
    when(game.getGameFileName()).thenReturn("table.vpx");
    when(game.isVpxGame()).thenReturn(true);
    when(game.getDirectB2SFile()).thenReturn(b2s);
    when(gameService.getKnownGames(1)).thenReturn(List.of(game));

    DirectB2SData data = new DirectB2SData();
    data.setAuthor("Somebody");
    data.setNumberOfPlayers(4);
    data.setTableType(3);
    when(backglassService.getDirectB2SData(game)).thenReturn(data);
    DirectB2STableSettings settings = new DirectB2STableSettings();
    settings.setHideB2SBackglass(true);
    when(backglassService.getTableSettings(game)).thenReturn(settings);

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("emulatorId", "1")));

    assertThat(table.getRows()).hasSize(1);
    List<String> row = table.getRows().get(0);
    List<String> headers = table.getHeaders();
    assertThat(row).hasSameSizeAs(headers);
    assertThat(row.get(headers.indexOf("gameId"))).isEqualTo("7");
    assertThat(row.get(headers.indexOf("backglassHidden"))).isEqualTo("true");
    assertThat(row.get(headers.indexOf("author"))).isEqualTo("Somebody");
    assertThat(row.get(headers.indexOf("numberOfPlayers"))).isEqualTo("4");
    assertThat(row.get(headers.indexOf("tableType"))).isEqualTo("3");
  }

  @Test
  void export_skipsGamesWithoutBackglass(@TempDir Path dir) throws Exception {
    Game game = mock(Game.class);
    when(game.isVpxGame()).thenReturn(true);
    when(game.getDirectB2SFile()).thenReturn(dir.resolve("missing.directb2s").toFile());
    when(gameService.getKnownGames(1)).thenReturn(List.of(game));

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("emulatorId", "1")));

    assertThat(table.getRows()).isEmpty();
    verify(backglassService, never()).getDirectB2SData(any());
  }
}
