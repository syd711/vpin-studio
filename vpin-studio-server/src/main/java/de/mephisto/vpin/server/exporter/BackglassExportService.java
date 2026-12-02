package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.games.Game;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Exports the backglass data and the B2S table settings of the VPX tables that have a backglass.
 */
@Service
public class BackglassExportService extends ExporterService {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassExportService.class);

  /**
   * "scores" is the list of score positions on the backglass, its size is exported as "nbScores".
   */
  static final List<String> IGNORE_LIST = List.of("filename", "filesize", "gameId", "name", "emulatorId", "scores");

  static final List<String> SETTINGS_HEADERS = List.of("backglassHidden", "dmdHidden", "startInBackground", "hideGrill");

  @Autowired
  private BackglassService backglassService;

  @NonNull
  @Override
  public String getName() {
    return "backglasses";
  }

  @NonNull
  @Override
  public ExportTable exportTable(@NonNull ExportOptions options) {
    BeanColumns<DirectB2SData> dataColumns = new BeanColumns<>(DirectB2SData.class, IGNORE_LIST);

    List<String> headers = new ArrayList<>(List.of("gameId", "vpxFile"));
    headers.addAll(SETTINGS_HEADERS);
    headers.addAll(dataColumns.getHeaders());

    ExportTable table = new ExportTable(headers);
    for (Game game : getGames(options)) {
      try {
        if (!game.isVpxGame()) {
          continue;
        }
        File directB2SFile = game.getDirectB2SFile();
        if (directB2SFile == null || !directB2SFile.exists()) {
          continue;
        }

        DirectB2SData directB2SData = backglassService.getDirectB2SData(game);
        if (directB2SData == null) {
          continue;
        }

        List<String> row = new ArrayList<>(headers.size());
        row.addAll(cells(game.getId(), game.getGameFileName()));
        DirectB2STableSettings tableSettings = backglassService.getTableSettings(game);
        if (tableSettings != null) {
          row.addAll(cells(tableSettings.isHideB2SBackglass(), tableSettings.isHideB2SDMD(),
              tableSettings.getStartBackground(), tableSettings.getHideGrill()));
        }
        else {
          row.addAll(cells(null, null, null, null));
        }
        row.addAll(dataColumns.getValues(directB2SData));
        table.addRow(row);
      }
      catch (Exception e) {
        LOG.error("Backglass export failed for table \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      }
    }
    return table;
  }
}
