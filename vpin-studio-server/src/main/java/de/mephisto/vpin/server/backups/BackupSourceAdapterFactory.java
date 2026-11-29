package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.backups.BackupSourceType;
import de.mephisto.vpin.server.backups.adapters.vpa.BackupSourceAdapterFolder;

public class BackupSourceAdapterFactory {

  public static boolean isSupported(BackupSource source) {
    return BackupSourceType.Folder.name().equals(source.getType());
  }

  public static BackupSourceAdapter create(BackupSource source) {
    if (!isSupported(source)) {
      throw new UnsupportedOperationException("Invalid source type: " + source.getType());
    }
    return new BackupSourceAdapterFolder(source);
  }
}
