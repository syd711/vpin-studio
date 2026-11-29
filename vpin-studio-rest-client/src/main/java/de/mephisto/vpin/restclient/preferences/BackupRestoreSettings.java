package de.mephisto.vpin.restclient.preferences;

import de.mephisto.vpin.restclient.PreferenceNames;

/**
 * What is restored from a backup. Stored separately from the {@link BackupSettings}, so that a selection
 * in the restore dialog does not change what the next backups contain.
 */
public class BackupRestoreSettings extends BackupSettings {

  /**
   * True to restore over a table that is still installed (same game file), false to install it a second time.
   */
  private boolean replaceExisting = true;

  public boolean isReplaceExisting() {
    return replaceExisting;
  }

  public void setReplaceExisting(boolean replaceExisting) {
    this.replaceExisting = replaceExisting;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.BACKUP_RESTORE_SETTINGS;
  }
}
