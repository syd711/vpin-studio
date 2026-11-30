package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.Score;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Exports the top 10 highscores of all tables. Scores are exported as plain numbers (no locale formatting) so that
 * spreadsheets can sort and calculate with them.
 */
@Service
public class HighscoreExportService extends ExporterService {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreExportService.class);

  static final int MAX_SCORES = 10;

  @NonNull
  @Override
  public String getName() {
    return "highscores";
  }

  @NonNull
  @Override
  public ExportTable exportTable(@NonNull ExportOptions options) {
    List<String> headers = new ArrayList<>(List.of("gameId", "gameDisplayName", "createdAt"));
    for (int i = 1; i <= MAX_SCORES; i++) {
      headers.add("playerInitials" + i);
      headers.add("score" + i);
    }

    ExportTable table = new ExportTable(headers);
    for (Game game : getGames(options)) {
      try {
        ScoreSummary scores = gameService.getScores(game.getId());
        if (scores == null) {
          continue;
        }

        List<String> row = new ArrayList<>(headers.size());
        row.addAll(cells(game.getId(), game.getGameDisplayName(), scores.getCreatedAt()));
        List<Score> entries = scores.getScores();
        if (entries != null) {
          for (Score score : entries.subList(0, Math.min(MAX_SCORES, entries.size()))) {
            row.addAll(cells(score.getPlayerInitials(), score.getScore()));
          }
        }
        // ExportTable fills up the missing positions
        table.addRow(row);
      }
      catch (Exception e) {
        LOG.error("Highscore export failed for table \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      }
    }
    return table;
  }
}
