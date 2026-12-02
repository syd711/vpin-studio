package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Base class of the exporters. Implementations are stateless: everything request specific lives in
 * {@link ExportOptions}.
 */
public abstract class ExporterService {

  @Autowired
  protected FrontendService frontendService;

  @Autowired
  protected GameService gameService;

  @Autowired
  private EmulatorService emulatorService;

  /**
   * The base name of the exported file, e.g. "tables".
   */
  @NonNull
  public abstract String getName();

  /**
   * @throws IllegalArgumentException for invalid options
   * @throws Exception                when the export failed
   */
  @NonNull
  public abstract ExportTable exportTable(@NonNull ExportOptions options) throws Exception;

  /**
   * Exports as CSV.
   */
  @NonNull
  public String export(Map<String, String> customQuery) throws Exception {
    ExportOptions options = ExportOptions.parse(customQuery);
    return ExportWriter.toCsv(exportTable(options), options);
  }

  /**
   * The ids of the requested emulators, all valid emulators when none were requested.
   */
  @NonNull
  protected List<Integer> getEmulatorIds(@NonNull ExportOptions options) {
    if (!options.emulatorIds().isEmpty()) {
      return options.emulatorIds();
    }
    return emulatorService.getValidGameEmulators().stream().map(GameEmulator::getId).toList();
  }

  /**
   * The games of the requested emulators, filtered by the requested game ids.
   */
  @NonNull
  protected List<Game> getGames(@NonNull ExportOptions options) {
    List<Game> games = new ArrayList<>();
    for (Integer emulatorId : getEmulatorIds(options)) {
      for (Game game : gameService.getKnownGames(emulatorId)) {
        if (options.gameIds().isEmpty() || options.gameIds().contains(game.getId())) {
          games.add(game);
        }
      }
    }
    return games;
  }

  protected static List<String> cells(Object... values) {
    List<String> cells = new ArrayList<>(values.length);
    for (Object value : values) {
      cells.add(ExportEntityConverter.convert(value));
    }
    return cells;
  }
}
