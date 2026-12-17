package de.mephisto.vpin.server.frontend;


import de.mephisto.vpin.commons.utils.FolderChangeListener;
import de.mephisto.vpin.commons.utils.FolderMonitoringThread;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FilenameFilter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MediaMonitor implements FolderChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(MediaMonitor.class);

  @NonNull
  private final File folder;

  private FolderMonitoringThread monitoringThread;
  private volatile List<File> files = new ArrayList<>();
  private volatile long folderLastModified;

  public MediaMonitor(@NonNull File folder) {
    this.folder = folder;
    if (folder.exists()) {
      monitoringThread = new FolderMonitoringThread(this, true, false);
      monitoringThread.setFolder(folder);
      monitoringThread.startMonitoring();

      notifyFolderChange(folder, null);
    }
  }

  public void stopMonitoring() {
    if (monitoringThread != null) {
      monitoringThread.stopMonitoring();
    }
  }

  @Override
  public String toString() {
    return folder.getAbsolutePath();
  }

  /**
   * The watch service reports changes asynchronously, so right after a delete, rename or upload the list may still be
   * stale. Creating, deleting or renaming an entry changes the folder's modification time: read the folder again if
   * it differs from the time of the last listing.
   */
  public List<File> getFiles() {
    if (folder.lastModified() != folderLastModified) {
      notifyFolderChange(folder, null);
    }
    return new ArrayList<>(files);
  }

  @Override
  public synchronized void notifyFolderChange(@NonNull File f, @Nullable File file) {
//    LOG.info("Notified change for \"" + folder.getAbsolutePath() + "\"");
    // taken before listing: a change during the listing triggers another one on the next call
    long lastModified = folder.lastModified();
    File[] list = folder.listFiles(new FilenameFilter() {
      @Override
      public boolean accept(File dir, String name) {
        return new File(dir, name).isFile();
      }
    });

    this.files = list != null ? new ArrayList<>(Arrays.asList(list)) : new ArrayList<>();
    this.folderLastModified = lastModified;
  }
}