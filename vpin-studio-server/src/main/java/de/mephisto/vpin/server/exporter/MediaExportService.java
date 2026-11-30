package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.games.Game;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Exports the media of the tables, one column per frontend screen. A cell contains the number of media files, or
 * with the parameter "details=true" their file names.
 */
@Service
public class MediaExportService extends ExporterService {
  private final static Logger LOG = LoggerFactory.getLogger(MediaExportService.class);

  static final String PARAM_DETAILS = "details";

  @NonNull
  @Override
  public String getName() {
    return "table-media";
  }

  @NonNull
  @Override
  public ExportTable exportTable(@NonNull ExportOptions options) {
    boolean details = options.isFlagSet(PARAM_DETAILS);
    List<VPinScreen> screens = frontendService.getFrontend().getSupportedScreens();

    List<String> headers = new ArrayList<>(List.of("gameId", "gameDisplayName"));
    for (VPinScreen screen : screens) {
      headers.add(screen.name());
    }

    ExportTable table = new ExportTable(headers);
    for (Game game : getGames(options)) {
      try {
        List<String> row = new ArrayList<>(headers.size());
        row.addAll(cells(game.getId(), game.getGameDisplayName()));

        FrontendMedia gameMedia = frontendService.getGameMedia(game);
        for (VPinScreen screen : screens) {
          List<FrontendMediaItem> mediaItems = gameMedia != null ? gameMedia.getMediaItems(screen) : List.of();
          if (details) {
            row.add(ExportEntityConverter.convert(mediaItems.stream().map(FrontendMediaItem::getName).toList()));
          }
          else {
            row.add(String.valueOf(mediaItems.size()));
          }
        }
        table.addRow(row);
      }
      catch (Exception e) {
        LOG.error("Media export failed for table \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      }
    }
    return table;
  }
}
