package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.games.descriptors.BackupExportDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.server.backups.adapters.TableBackupAdapter;
import de.mephisto.vpin.server.frontend.FrontendService;
import org.jspecify.annotations.NonNull;

public class TableBackupJob implements Job {
  private final FrontendService frontendService;
  private final BackupSourceAdapter sourceAdapter;
  private final TableBackupAdapter tableBackupAdapter;
  private final BackupExportDescriptor backupExportDescriptor;
  private final int gameId;

  public TableBackupJob(@NonNull FrontendService frontendService,
                        @NonNull BackupSourceAdapter sourceAdapter,
                        @NonNull TableBackupAdapter tableBackupAdapter,
                        @NonNull BackupExportDescriptor backupExportDescriptor,
                        int gameId) {
    this.frontendService = frontendService;
    this.sourceAdapter = sourceAdapter;
    this.tableBackupAdapter = tableBackupAdapter;
    this.backupExportDescriptor = backupExportDescriptor;
    this.gameId = gameId;
  }

  public void execute(JobDescriptor result) {
    tableBackupAdapter.execute(result);
    if (result.isCancelled() || result.isErrorneous()) {
      return;
    }

    if (backupExportDescriptor.isRemoveFromPlaylists()) {
      frontendService.deleteFromPlaylists(gameId);
    }
    sourceAdapter.invalidate();
    // only mark the job as finished once the cache has actually been invalidated,
    // otherwise pollers can observe "finished" and refresh clients before the new
    // backup is visible to getBackupDescriptorForGame()/GameSerializer
    result.setProgress(1);
  }

  @Override
  public void cancel(JobDescriptor jobDescriptor) {
    tableBackupAdapter.cancel(jobDescriptor);
  }

  @Override
  public boolean isCancelable() {
    return tableBackupAdapter.isCancelable();
  }
}
