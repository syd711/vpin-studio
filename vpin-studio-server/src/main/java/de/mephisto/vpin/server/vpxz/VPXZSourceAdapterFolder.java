package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.commons.utils.TrashBin;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.vpxz.VPXZPackageInfo;
import de.mephisto.vpin.restclient.vpxz.VPXZType;
import de.mephisto.vpin.restclient.vpxz.VpxzArchiveUtil;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class VPXZSourceAdapterFolder implements VPXZSourceAdapter {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZSourceAdapterFolder.class);

  public static final String VPXZ_SUFFIX = "." + VPXZType.VPXZ.name().toLowerCase();

  private final VPXZSource source;
  private final File archiveFolder;
  private final List<VPXZDescriptor> cache = new ArrayList<>();
  private boolean loaded = false;

  public VPXZSourceAdapterFolder(VPXZSource source) {
    this.source = source;
    this.archiveFolder = new File(source.getLocation());
  }

  public File getFolder() {
    return archiveFolder;
  }

  /**
   * @return a snapshot of the .vpxz files of this folder, safe to iterate while the cache is invalidated
   */
  @Override
  public synchronized Collection<VPXZDescriptor> getVPXZDescriptors() {
    if (!loaded) {
      long start = System.currentTimeMillis();
      cache.clear();
      File[] vpxzFiles = archiveFolder.listFiles((dir, name) -> name.toLowerCase().endsWith(VPXZ_SUFFIX));
      if (vpxzFiles != null) {
        for (File vpxzFile : vpxzFiles) {
          cache.add(readDescriptor(vpxzFile));
        }
        LOG.info("Loaded {} .vpxz files from \"{}\", took {}ms.", cache.size(), archiveFolder.getAbsolutePath(), (System.currentTimeMillis() - start));
      }
      loaded = true;
    }
    return new ArrayList<>(cache);
  }

  private VPXZDescriptor readDescriptor(File vpxzFile) {
    TableDetails manifest = null;
    VPXZPackageInfo packageInfo = null;
    try {
      VpxzArchiveUtil.ArchiveInfo info = VpxzArchiveUtil.readArchiveInfo(vpxzFile);
      manifest = info.tableDetails();
      packageInfo = info.packageInfo();
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", vpxzFile.getAbsolutePath(), e.getMessage(), e);
    }

    if (manifest == null) {
      // still listed, so that the file can be seen and deleted
      LOG.warn(".vpxz file {} could not be read, listing it without table details.", vpxzFile.getAbsolutePath());
      manifest = new TableDetails();
      manifest.setGameDisplayName(FilenameUtils.getBaseName(vpxzFile.getName()));
    }
    return new VPXZDescriptor(source, manifest, packageInfo, Instant.ofEpochMilli(vpxzFile.lastModified()), vpxzFile.getName(), vpxzFile.getAbsolutePath(), vpxzFile.length());
  }

  @Override
  public VPXZSource getVPXZSource() {
    return source;
  }

  @Override
  public boolean delete(VPXZDescriptor descriptor) {
    File file = getFile(descriptor.getFilename());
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
  public FileInputStream getVPXMobileInputStream(VPXZDescriptor vpxzDescriptor) throws IOException {
    File file = getFile(vpxzDescriptor.getFilename());
    if (file == null || !file.isFile()) {
      throw new FileNotFoundException(".vpxz file not found: " + vpxzDescriptor.getFilename());
    }
    return new FileInputStream(file);
  }

  @Override
  public synchronized void invalidate() {
    cache.clear();
    loaded = false;
  }

  @Override
  public synchronized void refresh(@NonNull String filename) {
    if (!loaded) {
      // the next listing reads the whole folder anyway
      return;
    }
    cache.removeIf(d -> d.getFilename().equals(filename));
    File file = getFile(filename);
    if (file != null && file.isFile()) {
      cache.add(readDescriptor(file));
    }
  }

  /**
   * The descriptor file names come from the client, they must not contain a path.
   */
  @Override
  @Nullable
  public File getFile(@Nullable String filename) {
    if (filename == null || filename.isEmpty() || !filename.equals(FilenameUtils.getName(filename))) {
      LOG.error("Invalid .vpxz filename \"{}\"", filename);
      return null;
    }
    return new File(archiveFolder, filename);
  }
}
