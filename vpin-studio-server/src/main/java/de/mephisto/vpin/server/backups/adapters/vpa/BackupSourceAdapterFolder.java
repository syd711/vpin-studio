package de.mephisto.vpin.server.backups.adapters.vpa;

import de.mephisto.vpin.commons.utils.TrashBin;
import de.mephisto.vpin.restclient.backups.BackupPackageInfo;
import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.backups.BackupDescriptor;
import de.mephisto.vpin.server.backups.BackupSource;
import de.mephisto.vpin.server.backups.BackupSourceAdapter;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.time.Instant;
import java.util.*;

public class BackupSourceAdapterFolder implements BackupSourceAdapter {
  private final static Logger LOG = LoggerFactory.getLogger(BackupSourceAdapterFolder.class);

  private final BackupSource source;
  private final File archiveFolder;
  private final List<BackupDescriptor> cache = new ArrayList<>();
  private boolean loaded = false;

  public BackupSourceAdapterFolder(BackupSource source) {
    this.source = source;
    this.archiveFolder = new File(source.getLocation());
  }

  @Override
  @Nullable
  public File export(BackupDescriptor backupDescriptor) {
    File file = getBackupFile(backupDescriptor.getFilename());
    return file != null && file.isFile() ? file : null;
  }

  public File getFolder() {
    return archiveFolder;
  }

  /**
   * @return a snapshot of the backups of this folder, safe to iterate while the cache is invalidated
   */
  public synchronized Collection<BackupDescriptor> getBackupDescriptors() {
    if (!loaded) {
      long start = System.currentTimeMillis();
      cache.clear();
      File[] vpaFiles = archiveFolder.listFiles((dir, name) -> name.toLowerCase().endsWith(".vpa"));
      if (vpaFiles != null) {
        for (File archiveFile : vpaFiles) {
          cache.add(readDescriptor(archiveFile));
        }
        LOG.info("Loaded {} backups from \"{}\", took {}ms.", cache.size(), archiveFolder.getAbsolutePath(), (System.currentTimeMillis() - start));
      }
      loaded = true;
    }
    return new ArrayList<>(cache);
  }

  private BackupDescriptor readDescriptor(File archiveFile) {
    TableDetails manifest = null;
    BackupPackageInfo packageInfo = null;
    try {
      manifest = VpaArchiveUtil.readTableDetails(archiveFile);
      if (manifest != null) {
        packageInfo = VpaArchiveUtil.readPackageInfo(archiveFile);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", archiveFile.getAbsolutePath(), e.getMessage(), e);
    }

    if (manifest == null) {
      // still listed, so that the archive can be seen and deleted: it may have been created with another account
      LOG.warn("Backup {} could not be read, listing it without table details.", archiveFile.getAbsolutePath());
      manifest = new TableDetails();
      manifest.setGameDisplayName(FilenameUtils.getBaseName(archiveFile.getName()));
    }
    return new BackupDescriptor(source, manifest, packageInfo, Instant.ofEpochMilli(archiveFile.lastModified()), archiveFile.getName(), archiveFile.getAbsolutePath(), archiveFile.length());
  }

  public BackupSource getBackupSource() {
    return source;
  }

  @Override
  public boolean delete(BackupDescriptor descriptor) {
    File file = getBackupFile(descriptor.getFilename());
    if (file == null) {
      return false;
    }
    LOG.info("Deleting {}", file.getAbsolutePath());
    if (file.exists() && !TrashBin.moveTo(file) && file.exists() && !file.delete()) {
      LOG.error("Failed to delete {}", file.getAbsolutePath());
      return false;
    }
    synchronized (this) {
      cache.removeIf(d -> d.getFilename().equals(descriptor.getFilename()));
    }
    return true;
  }

  @Override
  public FileInputStream getBackupInputStream(BackupDescriptor backupDescriptor) throws IOException {
    File file = getBackupFile(backupDescriptor.getFilename());
    if (file == null || !file.isFile()) {
      throw new FileNotFoundException("Backup not found: " + backupDescriptor.getFilename());
    }
    return new FileInputStream(file);
  }

  @Override
  public synchronized void invalidate() {
    loaded = false;
    cache.clear();
  }

  /**
   * @return the file of the backup with the given name, null if the name points outside of this folder
   */
  @Nullable
  private File getBackupFile(@Nullable String filename) {
    if (filename == null || !filename.equals(FilenameUtils.getName(filename))) {
      LOG.error("Invalid backup filename \"{}\"", filename);
      return null;
    }
    return new File(archiveFolder, filename);
  }
}
