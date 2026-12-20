package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

/**
 * The backups to check before they are restored onto the given emulator, see {@link MoveCopyCheck}: only the file name
 * and the backup source of the {@link BackupRestoreDescriptor}s are used.
 */
public class BackupRestoreCheckDescriptor {
  private int emulatorId = -1;
  private List<BackupRestoreDescriptor> backups = new ArrayList<>();

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public List<BackupRestoreDescriptor> getBackups() {
    return backups;
  }

  public void setBackups(List<BackupRestoreDescriptor> backups) {
    this.backups = backups;
  }
}
