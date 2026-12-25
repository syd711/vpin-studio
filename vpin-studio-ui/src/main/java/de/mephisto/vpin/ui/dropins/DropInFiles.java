package de.mephisto.vpin.ui.dropins;

import de.mephisto.vpin.restclient.util.FileUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

/**
 * File operations of the drop-in folder, not to be called on the JavaFX thread.
 */
public class DropInFiles {
  private final static Logger LOG = LoggerFactory.getLogger(DropInFiles.class);

  /**
   * A file that was changed within this time may still be written.
   */
  static final long WRITE_IDLE_MS = 2000;
  /**
   * Older files are not checked for locks, which would open every file of the folder.
   */
  private static final long LOCK_CHECK_MS = 24 * 60 * 60 * 1000L;

  /**
   * @param files   the complete files of the folder and its subfolders
   * @param pending true if there are files that are still copied or downloaded
   */
  public record Scan(@NonNull List<File> files, boolean pending) {
  }

  private DropInFiles() {
  }

  /**
   * Lists the folder recursively, subfolders that can't be read are skipped.
   */
  @NonNull
  public static Scan scan(@NonNull File folder) {
    List<File> files = new ArrayList<>();
    boolean[] pending = {false};
    Path root = folder.toPath();
    long now = System.currentTimeMillis();
    try {
      Files.walkFileTree(root, new SimpleFileVisitor<>() {
        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
          return !dir.equals(root) && isHidden(dir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) {
          File file = path.toFile();
          // follows links to files
          if (file.isFile() && !FileUtils.isTempFile(file) && !isHidden(path)) {
            if (file.length() == 0) {
              // placeholder of a running download, a really empty file can't be installed
              return FileVisitResult.CONTINUE;
            }
            if (isComplete(file, now)) {
              files.add(file);
            }
            else {
              pending[0] = true;
            }
          }
          return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path path, IOException e) {
          LOG.info("Skipped \"{}\" of the drop-in folder: {}", path, e.getMessage());
          return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, IOException e) {
          return FileVisitResult.CONTINUE;
        }
      });
    }
    catch (IOException e) {
      LOG.error("Failed to walk drop-in folder: {}", e.getMessage(), e);
    }
    return new Scan(files, pending[0]);
  }

  private static boolean isHidden(Path path) {
    try {
      return Files.isHidden(path);
    }
    catch (IOException e) {
      return false;
    }
  }

  /**
   * False if the file is still written or locked by the program that is copying it.
   */
  static boolean isComplete(@NonNull File file, long now) {
    long age = now - file.lastModified();
    // dates in the future (e.g. of a network share) say nothing
    if (age >= 0 && age < WRITE_IDLE_MS) {
      return false;
    }
    if (Math.abs(age) < LOCK_CHECK_MS) {
      try (var ignored = Files.newByteChannel(file.toPath(), StandardOpenOption.READ)) {
        return true;
      }
      catch (IOException e) {
        return false;
      }
    }
    return true;
  }

  static boolean isSameFile(@NonNull File file, @NonNull File other) {
    try {
      return other.exists() && Files.isSameFile(file.toPath(), other.toPath());
    }
    catch (IOException e) {
      return file.getAbsoluteFile().equals(other.getAbsoluteFile());
    }
  }

  /**
   * Moves the file and replaces an existing target. Neither the file nor the existing target is lost if this fails.
   */
  static void move(@NonNull File file, @NonNull File target) throws IOException {
    if (isSameFile(file, target)) {
      return;
    }
    try {
      Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
    }
    catch (AtomicMoveNotSupportedException e) {
      moveByCopy(file, target);
    }
  }

  /**
   * For another drive: the target is only replaced once the copy is complete.
   */
  static void moveByCopy(@NonNull File file, @NonNull File target) throws IOException {
    Path temp = Files.createTempFile(target.getAbsoluteFile().getParentFile().toPath(), "dropin", ".tmp");
    try {
      Files.copy(file.toPath(), temp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
      Files.move(temp, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    finally {
      Files.deleteIfExists(temp);
    }
    Files.delete(file.toPath());
  }
}
