package de.mephisto.vpin.connectors.github;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Extracts the zip and tar.gz archives of releases, or compares them with an installation.
 */
public class ArchiveHandler {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @NonNull
  private final File archiveFile;

  @NonNull
  private final ReleaseArtifactActionLog installLog;

  @NonNull
  private final List<String> excludedFiles;

  @NonNull
  private final List<String> includedFiles;

  private List<String> rootFileIndicators;

  private boolean diff = false;
  private boolean simulate = false;

  public ArchiveHandler(@NonNull File archiveFile, @NonNull ReleaseArtifactActionLog installLog, @NonNull List<String> rootFileIndicators, @NonNull List<String> excludedFiles, @NonNull List<String> includedFiles) {
    this.archiveFile = archiveFile;
    this.installLog = installLog;
    this.rootFileIndicators = rootFileIndicators;
    this.includedFiles = includedFiles;
    this.excludedFiles = excludedFiles.stream().map(f -> f.toLowerCase()).collect(Collectors.toList());
  }

  public void diff(@NonNull File destinationDir) {
    this.diff = true;
    this.simulate = true;
    run(destinationDir);
  }

  public void simulate(@NonNull File destinationDir) {
    this.diff = false;
    this.simulate = true;
    run(destinationDir);
  }

  public void unzip(@NonNull File destinationDir) {
    this.diff = false;
    this.simulate = false;
    run(destinationDir);
  }

  private void run(@NonNull File destinationDir) {
    try {
      if (simulate) {
        installLog.log("Simulating extraction of \"" + archiveFile.getName() + "\" to \"" + destinationDir.getAbsolutePath() + "\"");
      }
      else {
        installLog.log("Extracting \"" + archiveFile.getName() + "\" to \"" + destinationDir.getAbsolutePath() + "\"");
      }

      boolean skipRoot = isRootSkipped();

      ReleaseArtifactProgressListener.Phase phase = diff ? ReleaseArtifactProgressListener.Phase.COMPARE
          : simulate ? ReleaseArtifactProgressListener.Phase.SIMULATE : ReleaseArtifactProgressListener.Phase.EXTRACT;
      long archiveSize = archiveFile.length();
      installLog.progress(phase, 0, archiveSize);
      InputStream fileInputStream = new ProgressInputStream(new FileInputStream(archiveFile), phase, archiveSize);
      try (ArchiveReader reader = ArchiveReader.open(archiveFile.getName(), fileInputStream)) {
        extract(reader, destinationDir, skipRoot);
      }
      installLog.progress(phase, archiveSize, archiveSize);
    }
    catch (Exception e) {
      installLog.setStatus("Unzipping of " + archiveFile.getAbsolutePath() + " failed: " + e.getMessage());
      throw new UnsupportedOperationException("Unzipping of " + archiveFile.getAbsolutePath() + " failed: " + e.getMessage(), e);
    }
  }

  private void extract(@NonNull ArchiveReader reader, @NonNull File destinationDir, boolean skipRoot) throws IOException {
    byte[] buffer = new byte[1024];
    ArchiveReader.Entry entry = reader.next();

    while (entry != null) {
      String name = entry.name();
      if (skipRoot && name.contains("/")) {
        name = name.substring(name.indexOf("/"));
      }

      File newFile = new File(destinationDir, name);
      if (!newFile.toPath().normalize().startsWith(destinationDir.toPath().normalize())) {
        throw new IOException("Invalid path in the archive: " + entry.name());
      }

      if (entry.directory() || name.endsWith("\\")) {
        checkDirectory(newFile);
      }
      else {
        // fix for Windows-created archives
        File parent = newFile.getParentFile();
        if (!simulate && !parent.exists() && !parent.mkdirs()) {
          installLog.setStatus("Failed to create directory " + parent.getAbsolutePath());
          throw new IOException("Failed to create directory " + parent.getAbsolutePath());
        }

        boolean exists = newFile.exists();
        long installedSize = exists ? newFile.length() : -1;
        if (checkFile(entry, reader.stream(), newFile)) {
          unzipFile(newFile, reader.stream(), buffer);
          if (!diff) {
            long releaseSize = simulate ? getSize(entry, reader.stream()) : newFile.length();
            installLog.addDiffEntry(newFile.getAbsolutePath(), exists ? DiffState.OVERWRITTEN : DiffState.NEW, installedSize, releaseSize);
          }
          if (!simulate && entry.executable() && !newFile.setExecutable(true, false)) {
            LOG.warn("Failed to make {} executable", newFile.getAbsolutePath());
          }
        }
      }
      entry = reader.next();
    }
  }

  private boolean isRootSkipped() {
    try (ArchiveReader reader = ArchiveReader.open(archiveFile.getName(), new FileInputStream(archiveFile))) {
      ArchiveReader.Entry entry;
      while ((entry = reader.next()) != null) {
        String name = entry.name();
        for (String rootFileIndicator : rootFileIndicators) {
          if (name.contains(rootFileIndicator) && name.contains("/")) {
            return true;
          }
        }
      }
    }
    catch (IOException e) {
      LOG.error("Error determining root folder of \"" + archiveFile.getAbsolutePath() + "\": " + e.getMessage(), e);
    }
    return false;
  }

  private void checkDirectory(File newFile) throws IOException {
    if (!simulate && !newFile.exists() && !newFile.mkdirs()) {
      installLog.setStatus("Failed to create directory " + newFile.getAbsolutePath());
      throw new IOException("Failed to create directory " + newFile.getAbsolutePath());
    }

    if (diff) {
      if (!newFile.exists()) {
        installLog.addDiffEntry(newFile.getAbsolutePath(), DiffState.TARGET_FOLDER_NOT_EXIST, -1, -1);
      }
    }
  }

  private boolean checkFile(ArchiveReader.Entry entry, InputStream in, File newFile) throws IOException {
    if (isExcluded(entry.name())) {
      // excluded files are only installed if they don't exist yet
      if (diff || newFile.exists()) {
        installLog.log("Skipped excluded file " + entry.name());
        if (diff) {
          installLog.addDiffEntry(newFile.getAbsolutePath(), DiffState.SKIPPED, -1, -1);
        }
        else {
          installLog.addDiffEntry(newFile.getAbsolutePath(), DiffState.KEPT, newFile.length(), -1);
        }
        return false;
      }
    }

    if (newFile.exists()) {
      if (simulate && !newFile.canWrite()) {
        installLog.setStatus("Failed to delete file: " + newFile.getAbsolutePath());
        throw new UnsupportedOperationException("Failed to delete file: " + newFile.getAbsolutePath());
      }
      if (!simulate && !newFile.delete()) {
        installLog.setStatus("Failed to delete file: " + newFile.getAbsolutePath());
        throw new UnsupportedOperationException("Failed to delete file: " + newFile.getAbsolutePath());
      }

      if (simulate) {
        installLog.log("Simulating overwrite of " + newFile.getAbsolutePath());
        LOG.debug("Simulating overwriting of " + newFile.getAbsolutePath());
      }
      else {
        installLog.log("Overwriting " + newFile.getAbsolutePath());
        LOG.debug("Overwriting " + newFile.getAbsolutePath());
      }
    }
    else {
      if (simulate) {
        installLog.log("Simulating write of " + newFile.getAbsolutePath());
        LOG.debug("Simulating writing of " + newFile.getAbsolutePath());
      }
      else {
        installLog.log("Writing " + newFile.getAbsolutePath());
        LOG.debug("Writing " + newFile.getAbsolutePath());
      }
    }


    if (diff) {
      if (newFile.exists()) {
        long zipSize = entry.size();
        long fileSize = newFile.length();

        if (zipSize == -1) {
          byte[] buffer = new byte[1024];
          File tempFile = File.createTempFile(newFile.getName(), ".tmp");
          tempFile.deleteOnExit();
          doUnzip(tempFile, in, buffer);
          zipSize = tempFile.length();
          tempFile.delete();
        }

        if (zipSize != fileSize) {
          installLog.addDiffEntry(newFile.getAbsolutePath(), DiffState.SIZE_DIFF, fileSize, zipSize);
        }
        else {
          installLog.addDiffEntry(newFile.getAbsolutePath(), DiffState.FILE_MATCH, fileSize, zipSize);
        }
      }
      else {
        installLog.addDiffEntry(newFile.getAbsolutePath(), DiffState.TARGET_FILE_NOT_EXIST, -1, -1);
      }
    }

    return true;
  }

  private boolean isExcluded(String name) {
    name = new File(name).getName();

    for (String includedFile : includedFiles) {
      if (name.contains(includedFile)) {
        return false;
      }
    }

    if (this.excludedFiles.contains(name.toLowerCase())) {
      return true;
    }

    for (String excludedFile : this.excludedFiles) {
      if (excludedFile.startsWith(".") && name.toLowerCase().endsWith(excludedFile)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Zip files may not contain the size of an entry, it is only known after reading it then.
   */
  private static long getSize(ArchiveReader.Entry entry, InputStream in) throws IOException {
    return entry.size() != -1 ? entry.size() : in.transferTo(OutputStream.nullOutputStream());
  }

  private void unzipFile(File newFile, InputStream in, byte[] buffer) throws IOException {
    if (!simulate) {
      doUnzip(newFile, in, buffer);
    }
  }

  /**
   * Reports the bytes read from the archive file as progress of the current phase.
   */
  private class ProgressInputStream extends FilterInputStream {
    private static final long REPORT_INTERVAL = 256 * 1024;

    private final ReleaseArtifactProgressListener.Phase phase;
    private final long total;
    private long read = 0;
    private long reported = 0;

    ProgressInputStream(InputStream in, ReleaseArtifactProgressListener.Phase phase, long total) {
      super(in);
      this.phase = phase;
      this.total = total;
    }

    @Override
    public int read() throws IOException {
      int b = super.read();
      if (b != -1) {
        count(1);
      }
      return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
      int n = super.read(b, off, len);
      if (n > 0) {
        count(n);
      }
      return n;
    }

    @Override
    public long skip(long n) throws IOException {
      long skipped = super.skip(n);
      if (skipped > 0) {
        count(skipped);
      }
      return skipped;
    }

    private void count(long n) {
      read += n;
      if (read - reported >= REPORT_INTERVAL) {
        reported = read;
        installLog.progress(phase, read, total);
      }
    }
  }

  private void doUnzip(File newFile, InputStream in, byte[] buffer) throws IOException {
    FileOutputStream fos = new FileOutputStream(newFile);
    int len;
    while ((len = in.read(buffer)) > 0) {
      fos.write(buffer, 0, len);
    }
    fos.close();
  }
}
