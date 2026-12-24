package de.mephisto.vpin.ui.backglassmanager;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import java.io.File;

import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.WaitProgressModel;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static de.mephisto.vpin.ui.Studio.client;

public class BackglassManagerControllerUtils {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassManagerControllerUtils.class);

  /**
   * Returns the icon literal of a backglass file, depending on its type (.directb2s or .B2SPro)
   * and the number of available versions.
   */
  public static String getBackglassIconLiteral(@Nullable String b2sFileName, int nbVersions) {
    boolean b2sPro = BackglassFileType.isB2SPro(b2sFileName);
    if (nbVersions > 9) {
      return b2sPro ? "mdi2n-numeric-9-plus-box-multiple" : "mdi2n-numeric-9-plus-box-multiple-outline";
    }
    if (nbVersions > 1) {
      return "mdi2n-numeric-" + nbVersions + (b2sPro ? "-box-multiple" : "-box-multiple-outline");
    }
    return b2sPro ? "mdi2f-file-star-outline" : "mdi2f-file-document-edit-outline";
  }

  /**
   * Returns the label of the backglass file type, used for tooltips
   */
  public static String getBackglassTypeLabel(@Nullable String b2sFileName) {
    return BackglassFileType.isB2SPro(b2sFileName) ? "B2SPro Backglass" : "DirectB2S Backglass";
  }

  public static void updateDMDImage(int emulatorId, String b2sFileName, GameRepresentation game, File selection) {
    changeDMDImage(Messages.get("dialog.set_dmd_image"), emulatorId, b2sFileName, game, selection);
  }

  private static void changeDMDImage(String title, int emulatorId, String b2sFileName, GameRepresentation game, @Nullable File image) {
    ProgressResultModel result = ProgressDialog.createProgressDialog(new BackglassManagerDmdUploadProgressModel(title, emulatorId, b2sFileName, image));
    if (result.getWithError() > 0) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("backglass.dmd_image_failed", b2sFileName));
      return;
    }
    notifyChange(emulatorId, b2sFileName, game);
  }

  /**
   * Uses a media asset of the table as DMD image of the backglass
   */
  public static void useMediaAsDMDImage(int emulatorId, String b2sFileName, GameRepresentation game, FrontendMediaItemRepresentation item) {
    ProgressResultModel result = ProgressDialog.createProgressDialog(new WaitProgressModel<>(Messages.get("dialog.set_dmd_image"),
        Messages.get("dialog.setting_dmd_image_in_backglass", item.getName()), () -> {
      try {
        return client.getBackglassServiceClient().useMediaAsDMDImage(emulatorId, b2sFileName, game.getId(), item.getScreen(), item.getName());
      }
      catch (Exception e) {
        LOG.error("Failed to use {} as DMD image of {}: {}", item.getName(), b2sFileName, e.getMessage(), e);
        return false;
      }
    }));
    if (result.getResults().contains(Boolean.TRUE)) {
      notifyChange(emulatorId, b2sFileName, game);
    }
    else {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("backglass.use_scoreview_asset.failed", item.getName()));
    }
  }

  public static void deleteDMDImage(int emulatorId, String b2sFileName, GameRepresentation game) {
    changeDMDImage(Messages.get("dialog.delete_dmd_image"), emulatorId, b2sFileName, game, null);
  }

  public static void notifyChange(DirectB2S b2s) {
    if (b2s != null) {
      notifyChange(b2s.getEmulatorId(), b2s.getFileName(), b2s.getGameId());
    }
  }

  public static void notifyChange(int emulatorId, String b2sFileName, @Nullable GameRepresentation game) {
    notifyChange(emulatorId, b2sFileName, game != null ? game.getId() : -1);
  }

  public static void notifyChange(int emulatorId, String b2sFileName, int gameId) {
    // the tableChange notification will trigger a backglass change as well
    if (gameId > 0) {
      EventManager.getInstance().notifyTableChange(gameId, null);
    }
    else {
      EventManager.getInstance().notifyBackglassChange(emulatorId, b2sFileName);
    }
  }

}
