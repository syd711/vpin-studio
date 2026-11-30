package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.Score;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class HighscoreExportServiceTest {

  @Mock
  private FrontendService frontendService;

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private GameService gameService;

  @InjectMocks
  private HighscoreExportService service;

  @Test
  void export_headersOnly_whenNoEmulators() throws Exception {
    when(emulatorService.getValidGameEmulators()).thenReturn(Collections.emptyList());

    ExportTable table = service.exportTable(ExportOptions.parse(new HashMap<>()));

    assertThat(table.getHeaders()).hasSize(3 + 2 * HighscoreExportService.MAX_SCORES);
    assertThat(table.getRows()).isEmpty();
  }

  @Test
  void export_specificEmulator_doesNotLoadAllEmulators() throws Exception {
    when(gameService.getKnownGames(5)).thenReturn(Collections.emptyList());

    service.exportTable(ExportOptions.parse(Map.of("emulatorId", "5")));

    verify(emulatorService, never()).getValidGameEmulators();
  }

  @Test
  void export_shortScoreListsArePadded_andScoresAreRawNumbers() throws Exception {
    Game game = new Game();
    game.setId(3);
    game.setGameDisplayName("Medieval");
    when(gameService.getKnownGames(1)).thenReturn(List.of(game));
    Score score = new Score(Instant.now(), 3, "ABC", null, "1.234.567", 1234567L, 1);
    when(gameService.getScores(3)).thenReturn(new ScoreSummary(List.of(score), Instant.now(), "raw"));

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("emulatorId", "1")));

    List<String> row = table.getRows().get(0);
    assertThat(row).hasSameSizeAs(table.getHeaders());
    assertThat(row.get(table.getHeaders().indexOf("playerInitials1"))).isEqualTo("ABC");
    assertThat(row.get(table.getHeaders().indexOf("score1"))).isEqualTo("1234567");
    assertThat(row.get(table.getHeaders().indexOf("score2"))).isEmpty();
  }

  @Test
  void export_delimiterDoesNotLeakIntoNextExport() throws Exception {
    when(emulatorService.getValidGameEmulators()).thenReturn(Collections.emptyList());

    assertThat(service.export(Map.of("delimiter", "|"))).startsWith("gameId|");
    assertThat(service.export(new HashMap<>())).startsWith("gameId;");
  }
}
