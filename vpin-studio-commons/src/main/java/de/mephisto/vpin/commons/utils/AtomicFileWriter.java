package de.mephisto.vpin.commons.utils;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Replaces a file in one step, so that a terminated process or a second writer never leaves a half written file.
 */
public class AtomicFileWriter {
  private final static Logger LOG = LoggerFactory.getLogger(AtomicFileWriter.class);

  private AtomicFileWriter() {
  }

  public static void write(@NonNull File file, byte @NonNull [] content) throws IOException {
    Path target = resolveTarget(file);
    Path tmp = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + ".tmp");
    try {
      try {
        Files.write(tmp, content);
      }
      catch (AccessDeniedException e) {
        LOG.warn("Failed to create {}, writing {} directly: {}", tmp, target, e.getMessage());
        Files.write(target, content);
        return;
      }
      replace(tmp, target, content);
    }
    finally {
      deleteTemporaryFile(tmp);
    }
  }

  /**
   * Replaces the target with the given temporary file of the same folder, which is deleted in any case.
   * <p>
   * Never use {@link Files#move} with only {@link StandardCopyOption#REPLACE_EXISTING} for this: on Windows it deletes the
   * target first, which is lost then if the temporary file can not be moved, e.g. because a virus scanner has opened it.
   */
  public static void replace(@NonNull File tmp, @NonNull File file) throws IOException {
    try {
      replace(tmp.toPath(), resolveTarget(file), null);
    }
    finally {
      deleteTemporaryFile(tmp.toPath());
    }
  }

  private static void replace(@NonNull Path tmp, @NonNull Path target, byte @Nullable [] content) throws IOException {
    try {
      Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
    catch (IOException e) {
      // Windows does not move or replace a file that is opened by somebody else, but the target can be written
      LOG.warn("Failed to replace {}, writing it directly: {}", target, e.getMessage());
      // read before the target is opened, so that it is kept if the temporary file is not readable
      byte[] data = content != null ? content : Files.readAllBytes(tmp);
      Files.write(target, data);
    }
  }

  /**
   * A symbolic link is kept, only the file it points to is replaced.
   */
  @NonNull
  private static Path resolveTarget(@NonNull File file) throws IOException {
    return file.exists() ? file.toPath().toRealPath() : file.getAbsoluteFile().toPath();
  }

  private static void deleteTemporaryFile(@NonNull Path tmp) {
    try {
      Files.deleteIfExists(tmp);
    }
    catch (IOException e) {
      // still opened by somebody else, the target has been written nevertheless
      LOG.warn("Failed to delete temporary file {}: {}", tmp, e.getMessage());
    }
  }
}
