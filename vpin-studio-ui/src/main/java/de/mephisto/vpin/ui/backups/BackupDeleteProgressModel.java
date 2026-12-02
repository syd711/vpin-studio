package de.mephisto.vpin.ui.backups;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.backups.BackupDescriptorRepresentation;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;

public class BackupDeleteProgressModel extends ProgressModel<BackupDescriptorRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(BackupDeleteProgressModel.class);

  private final Iterator<BackupDescriptorRepresentation> iterator;
  @org.jetbrains.annotations.NotNull
  private final List<BackupDescriptorRepresentation> backups;

  public BackupDeleteProgressModel(List<BackupDescriptorRepresentation> backups) {
    super(Messages.get("dialog.backup_deletion"));
    this.iterator = backups.iterator();
    this.backups = backups;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return backups.size();
  }

  @Override
  public boolean hasNext() {
    return this.iterator.hasNext();
  }

  @Override
  public BackupDescriptorRepresentation getNext() {
    return iterator.next();
  }

  @Override
  public boolean isIndeterminate() {
    return backups.size() == 1;
  }

  @Override
  public String nextToString(BackupDescriptorRepresentation f) {
    return Messages.get("dialog.deleting_named", f.getFilename());
  }

  @Override
  public void finalizeModel(ProgressResultModel progressResultModel) {
    super.finalizeModel(progressResultModel);
    client.getBackupService().invalidateBackupCache();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, BackupDescriptorRepresentation backup) {
    try {
      TableDetails tableDetails = backup.getTableDetails();
      client.getBackupService().deleteBackup(backup.getSource().getId(), backup.getFilename());

      // unreadable backups have no table details to find the table with
      if (tableDetails == null || tableDetails.getGameFileName() == null) {
        return;
      }
      List<GameRepresentation> gamesByFileName = client.getGameService().getGamesByFileName(-1, tableDetails.getGameFileName());

      for (GameRepresentation gameRepresentation : gamesByFileName) {
        EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), null);
      }
    }
    catch (Exception e) {
      LOG.error("Error deleting backup file: " + e.getMessage(), e);
    }
  }
}
