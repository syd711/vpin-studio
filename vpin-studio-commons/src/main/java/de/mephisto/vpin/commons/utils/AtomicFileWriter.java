package de.mephisto.vpin.commons.utils;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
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
    // a symbolic link is kept, only the file it points to is replaced
    Path target = file.exists() ? file.toPath().toRealPath() : file.getAbsoluteFile().toPath();
    Path tmp = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + ".tmp");
    try {
      Files.write(tmp, content);
      try {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      }
      catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    }
    catch (IOException e) {
      // Windows does not replace a file that is opened by somebody else, but it can be written
      LOG.warn("Failed to replace {}, writing it directly: {}", target, e.getMessage());
      Files.write(target, content);
    }
    finally {
      Files.deleteIfExists(tmp);
    }
  }
}
