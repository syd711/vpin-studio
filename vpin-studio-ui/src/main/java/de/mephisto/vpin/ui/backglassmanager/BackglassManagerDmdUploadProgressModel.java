package de.mephisto.vpin.ui.backglassmanager;

import static de.mephisto.vpin.ui.Studio.client;

import java.io.File;
import java.util.Arrays;
import java.util.Iterator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;

public class BackglassManagerDmdUploadProgressModel extends ProgressModel<File> {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassManagerDmdUploadProgressModel.class);

  private int emulatorId;
  private String fileName;

  private final Iterator<File> iterator;

  public BackglassManagerDmdUploadProgressModel(String title, int emulatorId, String fileName, File file) {
    super(title);
    this.emulatorId = emulatorId;
    this.fileName = fileName;
    this.iterator = Arrays.asList(file).iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return 1;
  }

  @Override
  public boolean hasNext() {
    return this.iterator.hasNext();
  }

  @Override
  public File getNext() {
    return iterator.next();
  }

  @Override
  public boolean isIndeterminate() {
    return true;
  }

  @Override
  public String nextToString(File f) {
    return f != null?
      Messages.get("dialog.setting_dmd_image_in_backglass", f.getName()) :
      Messages.get("dialog.removing_dmd_image_from_backglass");
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, File f) {
    try {
      boolean success = f != null ? client.getBackglassServiceClient().uploadDMDImage(emulatorId, fileName, f)
          : client.getBackglassServiceClient().removeDMDImage(emulatorId, fileName);
      if (success) {
        progressResultModel.addProcessed();
      }
      else {
        progressResultModel.addError();
      }
    }
    catch (Exception e) {
      LOG.error("Failed to change the DMD image of {}: {}", fileName, e.getMessage(), e);
      progressResultModel.addError();
    }
  }
}
