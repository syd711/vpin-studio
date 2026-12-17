package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.Iterator;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Copies the media of tables between the medias folder next to the table (VPX 10.8.1 layout) and the media folders of
 * the frontend.
 */
public class MediasFolderProgressModel extends ProgressModel<GameRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final List<GameRepresentation> games;
  private final Iterator<GameRepresentation> iterator;
  private final boolean importMedia;
  private final boolean replace;

  private int fileCount = 0;
  private int skippedCount = 0;

  private MediasFolderProgressModel(List<GameRepresentation> games, boolean importMedia, boolean replace) {
    super(Messages.get(importMedia ? "dialog.medias_folder.importing" : "dialog.medias_folder.copying"));
    this.games = games;
    this.iterator = games.iterator();
    this.importMedia = importMedia;
    this.replace = replace;
  }

  /**
   * Medias folder → frontend, asks whether existing media should be replaced.
   */
  public static void runImport(List<GameRepresentation> games) {
    String frontendName = client.getFrontendService().getFrontendCached().getName();
    ConfirmationResult confirmation = WidgetFactory.showConfirmationWithCheckbox(Studio.stage,
        Messages.get("dialog.medias_folder.import_title", frontendName), Messages.get("dialog.medias_folder.import"),
        Messages.get("dialog.medias_folder.import_help", frontendName), null,
        Messages.get("dialog.medias_folder.replace"), false);
    if (confirmation.isOkClicked()) {
      run(new MediasFolderProgressModel(games, true, confirmation.isChecked()));
    }
  }

  /**
   * Frontend → medias folder, existing files that have not been written by the Studio are kept.
   */
  public static void runCopy(List<GameRepresentation> games) {
    run(new MediasFolderProgressModel(games, false, false));
  }

  private static void run(MediasFolderProgressModel model) {
    ProgressDialog.createProgressDialog(model);
    String help = model.skippedCount > 0 ? Messages.get("dialog.medias_folder.skipped", model.skippedCount) : null;
    WidgetFactory.showInformation(Studio.stage,
        Messages.get(model.importMedia ? "dialog.medias_folder.imported" : "dialog.medias_folder.copied", model.fileCount), help);
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public boolean isIndeterminate() {
    return games.size() == 1;
  }

  @Override
  public int getMax() {
    return games.size();
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  @Override
  public GameRepresentation getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(GameRepresentation game) {
    return game.getGameDisplayName();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, GameRepresentation game) {
    try {
      int count = importMedia ? client.getGameMediaService().importMediasFolder(game.getId(), replace)
          : client.getGameMediaService().copyToMediasFolder(game.getId());
      if (count < 0) {
        skippedCount++;
      }
      else {
        fileCount += count;
      }
      if (importMedia && count > 0) {
        Platform.runLater(() -> EventManager.getInstance().notifyTableChange(game.getId(), null));
      }
      progressResultModel.addProcessed(game.getId());
    }
    catch (Exception e) {
      skippedCount++;
      progressResultModel.addError();
      LOG.error("Failed to {} the medias folder of \"{}\": {}", importMedia ? "import" : "update", game.getGameDisplayName(), e.getMessage(), e);
    }
  }
}
