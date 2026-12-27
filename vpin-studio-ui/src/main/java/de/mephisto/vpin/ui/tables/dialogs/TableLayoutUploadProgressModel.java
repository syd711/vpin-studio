package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import javafx.application.Platform;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;

/**
 * Upload of a Nixie (.nix) or ScoreView (.scv) plugin layout of VPX 10.8.1+.
 */
public class TableLayoutUploadProgressModel extends UploadProgressModel {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final int gameId;
  private final AssetType assetType;
  private String warning;

  public TableLayoutUploadProgressModel(int gameId, AssetType assetType, String title, File file) {
    super(file, title);
    this.gameId = gameId;
    this.assetType = assetType;
  }

  /** @return what may not work with the installed layout, null if nothing is known */
  @Nullable
  public String getWarning() {
    return warning;
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, File next) {
    try {
      UploadDescriptor result = Studio.client.getVpxService().uploadTableLayoutFile(next, assetType, gameId, percent -> progressResultModel.setProgress(percent));
      progressResultModel.addProcessed();
      warning = result.getWarning();
      if (!StringUtils.isEmpty(result.getError())) {
        progressResultModel.addError();
        Platform.runLater(() -> {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), result.getError());
        });
      }
      EventManager.getInstance().notifyTableChange(gameId, null);
    }
    catch (Exception e) {
      progressResultModel.addError();
      LOG.error("Table layout upload failed: " + e.getMessage(), e);
      showUploadError(e);
    }
  }
}
