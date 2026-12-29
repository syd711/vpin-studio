package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.DeleteFailure;
import de.mephisto.vpin.restclient.games.descriptors.DeleteResult;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;

public class TableDeleteProgressModel extends ProgressModel<GameRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(TableDeleteProgressModel.class);
  private final TableOverviewController tableOverviewController;
  private final List<GameRepresentation> games;
  private final DeleteDescriptor descriptor;
  private final Map<GameRepresentation, DeleteResult> failed = new LinkedHashMap<>();

  private final Iterator<GameRepresentation> gameIterator;

  public TableDeleteProgressModel(TableOverviewController tableOverviewController, DeleteDescriptor descriptor, List<GameRepresentation> games) {
    super(Messages.get("dialog.table_deletion"));
    this.tableOverviewController = tableOverviewController;
    this.games = games;
    this.descriptor = descriptor;
    this.gameIterator = games.iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return games.size();
  }

  @Override
  public boolean hasNext() {
    return this.gameIterator.hasNext();
  }

  @Override
  public GameRepresentation getNext() {
    return gameIterator.next();
  }

  @Override
  public boolean isIndeterminate() {
    return this.games.size() == 1;
  }

  @Override
  public String nextToString(GameRepresentation game) {
    return Messages.get("dialog.deleting_table_status") + ": " + game.getGameDisplayName();
  }

  @Override
  public void finalizeModel(ProgressResultModel progressResultModel) {
    super.finalizeModel(progressResultModel);
    //TODO mpf, better client cache handling
    client.getPinVolService().clearCache();
    tableOverviewController.doReload(false);

    if (!failed.isEmpty()) {
      String names = failed.keySet().stream().map(GameRepresentation::getGameDisplayName).collect(Collectors.joining(", "));
      Platform.runLater(() -> WidgetFactory.showAlertWithDetails(Studio.stage, Messages.get("tables.table_delete.failed_title"),
          Messages.get("tables.table_delete.failed_text", names), null, getDetails()));
    }
  }

  /**
   * Lists the parts that are left of every table, with the paths of their files.
   */
  private String getDetails() {
    List<String> lines = new ArrayList<>();
    for (Map.Entry<GameRepresentation, DeleteResult> entry : failed.entrySet()) {
      if (failed.size() > 1) {
        if (!lines.isEmpty()) {
          lines.add("");
        }
        lines.add(entry.getKey().getGameDisplayName());
      }
      for (DeleteFailure failure : entry.getValue().getFailures()) {
        lines.add("• " + getLabel(failure));
        failure.getFiles().forEach(file -> lines.add("    " + file));
      }
    }
    return String.join("\n", lines);
  }

  private static String getLabel(DeleteFailure failure) {
    if (failure.getOption() == null) {
      return Messages.get("tables.table_delete.failed_table");
    }
    return Messages.get(switch (failure.getOption()) {
      case GAME_FILE -> "tables.table_delete.opt_game_file";
      case DIRECTB2S -> "tables.table_delete.opt_directb2s";
      case POV -> "tables.table_delete.opt_pov";
      case INI -> "tables.table_delete.opt_ini";
      case RES -> "tables.table_delete.opt_res";
      case VBS -> "tables.table_delete.opt_vbs";
      case ROM -> "tables.table_delete.opt_rom";
      case PUP_PACK -> "tables.table_delete.opt_pup_pack";
      case DMD -> "tables.table_delete.opt_dmd";
      case ALT_SOUND -> "tables.table_delete.opt_altsound";
      case ALT_COLOR -> "tables.table_delete.opt_altcolor";
      case MUSIC -> "tables.table_delete.opt_music";
      case HIGHSCORES -> "tables.table_delete.opt_highscores";
      case PINVOL -> "tables.table_delete.opt_pinvol";
      case BAM_CFG -> "tables.table_delete.opt_bam";
      case ALIAS -> "tables.table_delete.opt_alias";
      case MAME_CFG -> "tables.table_delete.opt_mame";
      case DMD_DEVICE_INI -> "tables.table_delete.opt_dmddevice";
      case B2S_TABLE_SETTINGS -> "tables.table_delete.opt_b2s_settings";
      case FRONTEND -> failure.getFiles().isEmpty() ? "tables.table_delete.failed_frontend_entry" : "tables.table_delete.failed_frontend_media";
    });
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, GameRepresentation game) {
    try {
      //one table per request for the progress, the selection tells the server which tables are deleted together
      descriptor.setGameIds(List.of(game.getId()));
      DeleteResult result = client.getGameService().deleteGame(descriptor, game);
      if (!result.isSuccess()) {
        failed.put(game, result);
        progressResultModel.addError();
      }
      else {
        progressResultModel.addProcessed();
      }
    }
    catch (Exception e) {
      LOG.error("Error during table deletion: " + e.getMessage(), e);
      DeleteResult result = new DeleteResult();
      result.addFailure(null, List.of());
      failed.put(game, result);
      progressResultModel.addError();
    }
  }
}
