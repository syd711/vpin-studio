package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.List;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class RomUploadProgressModel extends UploadProgressModel {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final int emuId;
  private final int gameId;
  private double percentage = 0;

  public RomUploadProgressModel(String title, List<File> files, int emuId, int gameId) {
    super(files, title);
    this.emuId = emuId;
    this.gameId = gameId;
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, File next) {
    try {
      UploadDescriptor descriptor = Studio.client.getMameService().uploadRom(emuId, gameId, next, percent -> {
        double total = percentage + percent;
        progressResultModel.setProgress(total / getMax());
      });
      progressResultModel.addProcessed();
      percentage++;

      Platform.runLater(() -> {
        EventManager.getInstance().notifyTableUploaded(descriptor);
      });

      if (descriptor.getError() != null) {
        throw new Exception(descriptor.getError());
      }
    }
    catch (Exception e) {
      progressResultModel.addError();
      LOG.error("ROM upload failed: " + e.getMessage(), e);
      Platform.runLater(() -> {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.rom_upload_failed", e.getMessage()));
      });
    }
  }
}
