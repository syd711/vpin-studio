package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.puppack.PupPacksService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Exports the Studio data ({@link Game}) and the frontend data ({@link TableDetails}) of the tables.
 * <p>
 * Parameters: "source" (studio, frontend or both, default both), "ignoreList" (comma separated column names).
 * Frontend columns whose name is also a Studio column get the prefix "frontend.".
 */
@Service
public class TableExporterService extends ExporterService {
  private final static Logger LOG = LoggerFactory.getLogger(TableExporterService.class);

  static final List<String> SYSTEM_IGNORE_LIST = List.of("directB2SPath", "gameFilePath",
      "gameFileSize", "disabled", "eventLogAvailable", "foundControllerStop", "dateAdded", "dateUpdated", "launcherList",
      "foundTableExit", "ignoredValidations", "pupPack", "romRequired", "wheelImage", "vpxGame", "vpsUpdates", "validationState",
      "updateAvailable");

  private static final List<String> FRONTEND_IGNORE_LIST = List.of("emulatorId");

  static final String PARAM_SOURCE = "source";
  static final String PARAM_SOURCE_STUDIO = "studio";
  static final String PARAM_SOURCE_FRONTEND = "frontend";
  static final String PARAM_IGNORE_LIST = "ignoreList";

  static final String COLUMN_PUP_PACK_INSTALLED = "pupPackInstalled";
  static final String FRONTEND_PREFIX = "frontend.";

  @Autowired
  private PupPacksService pupPacksService;

  @NonNull
  @Override
  public String getName() {
    return "tables";
  }

  @NonNull
  @Override
  public ExportTable exportTable(@NonNull ExportOptions options) {
    Set<String> ignored = getIgnoreList(options);
    List<String> sources = resolveSources(options);

    BeanColumns<Game> studioColumns = sources.contains(PARAM_SOURCE_STUDIO)
        ? new BeanColumns<>(Game.class, ignored) : BeanColumns.none();
    boolean exportPupPackInstalled = sources.contains(PARAM_SOURCE_STUDIO) && !ignored.contains(COLUMN_PUP_PACK_INSTALLED);

    Set<String> frontendIgnored = new HashSet<>(ignored);
    frontendIgnored.addAll(FRONTEND_IGNORE_LIST);
    BeanColumns<TableDetails> frontendColumns = sources.contains(PARAM_SOURCE_FRONTEND)
        ? new BeanColumns<>(TableDetails.class, frontendIgnored) : BeanColumns.none();

    List<String> headers = new ArrayList<>(studioColumns.getHeaders());
    if (exportPupPackInstalled) {
      headers.add(COLUMN_PUP_PACK_INSTALLED);
    }
    for (String header : frontendColumns.getHeaders()) {
      headers.add(headers.contains(header) ? FRONTEND_PREFIX + header : header);
    }

    ExportTable table = new ExportTable(headers);
    for (Game game : getGames(options)) {
      List<String> row = new ArrayList<>(headers.size());
      row.addAll(studioColumns.getValues(game));
      if (exportPupPackInstalled) {
        row.add(hasPupPack(game));
      }
      if (!frontendColumns.isEmpty()) {
        row.addAll(frontendColumns.getValues(getTableDetails(game)));
      }
      table.addRow(row);
    }
    return table;
  }

  private String hasPupPack(Game game) {
    try {
      return String.valueOf(pupPacksService.hasPupPack(game));
    }
    catch (Exception e) {
      LOG.warn("Failed to check the PUP pack of \"{}\": {}", game.getGameDisplayName(), e.getMessage());
      return "";
    }
  }

  private TableDetails getTableDetails(Game game) {
    try {
      return frontendService.getTableDetails(game.getId());
    }
    catch (Exception e) {
      LOG.warn("Failed to read the frontend data of \"{}\": {}", game.getGameDisplayName(), e.getMessage());
      return null;
    }
  }

  private static Set<String> getIgnoreList(ExportOptions options) {
    Set<String> ignoreList = new HashSet<>(SYSTEM_IGNORE_LIST);
    String value = options.get(PARAM_IGNORE_LIST);
    if (value != null) {
      for (String s : value.split(",")) {
        if (!StringUtils.isBlank(s)) {
          ignoreList.add(s.trim());
        }
      }
    }
    return ignoreList;
  }

  private static List<String> resolveSources(ExportOptions options) {
    List<String> sources = new ArrayList<>();
    String value = options.get(PARAM_SOURCE);
    if (value != null) {
      String sourceString = value.toLowerCase();
      if (sourceString.contains(PARAM_SOURCE_STUDIO)) {
        sources.add(PARAM_SOURCE_STUDIO);
      }
      if (sourceString.contains(PARAM_SOURCE_FRONTEND)) {
        sources.add(PARAM_SOURCE_FRONTEND);
      }
    }
    if (sources.isEmpty()) {
      sources.add(PARAM_SOURCE_STUDIO);
      sources.add(PARAM_SOURCE_FRONTEND);
    }
    return sources;
  }
}
