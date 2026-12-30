package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.vpmu.VpmuUpload;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import jakarta.annotation.PostConstruct;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Collection;
import java.util.UUID;

/**
 * The software files remote clients upload for the creation of a ROM. They can have several GB and are only kept until the ROM
 * has been created. Every file has its own folder, the name of the folder is the id of the upload.
 */
@Service
public class VpmuUploads {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuUploads.class);

  private final File folder;

  public VpmuUploads() {
    this(new File(SystemService.RESOURCES, "vpmu-uploads"));
  }

  VpmuUploads(@NonNull File folder) {
    this.folder = folder.getAbsoluteFile();
  }

  /**
   * Deletes the files of clients that were closed before the ROM was created.
   */
  @PostConstruct
  void deleteLeftovers() {
    if (folder.exists() && !FileUtils.deleteQuietly(folder)) {
      LOG.warn("Failed to delete old VPMU uploads in {}", folder.getAbsolutePath());
    }
  }

  /**
   * @return the free space for uploads in bytes
   */
  public long getUsableSpace() {
    File existing = folder;
    while (existing != null && !existing.exists()) {
      existing = existing.getParentFile();
    }
    return existing != null ? existing.getUsableSpace() : 0;
  }

  /**
   * @param size the expected size in bytes, a file with another size is incomplete and is not kept
   */
  @NonNull
  public VpmuUpload save(@NonNull String fileName, long size, @NonNull InputStream in) throws IOException {
    String name = toFileName(fileName);
    if (name.isEmpty() || size <= 0) {
      throw new IOException(ServerMessages.msg("vpmu.error.upload_incomplete", fileName));
    }
    if (size > getUsableSpace()) {
      throw new IOException(ServerMessages.msg("vpmu.error.upload_space", fileName));
    }

    String id = UUID.randomUUID().toString();
    File target = new File(new File(folder, id), name);
    boolean complete = false;
    try {
      Files.createDirectories(target.getParentFile().toPath());
      long written = Files.copy(in, target.toPath());
      if (written != size) {
        throw new IOException(ServerMessages.msg("vpmu.error.upload_incomplete", fileName));
      }
      complete = true;
      LOG.info("Uploaded {} for VPMU ({} bytes)", target.getAbsolutePath(), size);
      return new VpmuUpload(id, name);
    }
    finally {
      if (!complete) {
        delete(id);
      }
    }
  }

  /**
   * @return the uploaded file, null if there is none with this id
   */
  @Nullable
  public File getFile(@NonNull String id) {
    File uploadFolder = getUploadFolder(id);
    File[] files = uploadFolder != null ? uploadFolder.listFiles(File::isFile) : null;
    return files != null && files.length == 1 ? files[0] : null;
  }

  public void delete(@Nullable Collection<String> ids) {
    if (ids != null) {
      ids.forEach(this::delete);
    }
  }

  public void delete(@NonNull String id) {
    File uploadFolder = getUploadFolder(id);
    if (uploadFolder != null && uploadFolder.exists() && !FileUtils.deleteQuietly(uploadFolder)) {
      LOG.warn("Failed to delete the VPMU upload {}", uploadFolder.getAbsolutePath());
    }
  }

  /**
   * The ids are sent by clients, anything else than an id must not be used as path.
   */
  @Nullable
  private File getUploadFolder(@Nullable String id) {
    return id != null && id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") ? new File(folder, id) : null;
  }

  /**
   * VPMU detects the software by the extension, so the name is kept.
   */
  @NonNull
  static String toFileName(@NonNull String name) {
    String fileName = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    // Windows ignores dots and spaces at the end
    return StringUtils.stripEnd(fileName.replaceAll("[<>:\"|?*\\p{Cntrl}]", "_").strip(), ". ");
  }
}
