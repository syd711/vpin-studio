package de.mephisto.vpin.commons.utils;

import com.sun.nio.file.ExtendedWatchEventModifier;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class FolderMonitoringThread {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private final AtomicBoolean running = new AtomicBoolean(false);

  private FolderChangeListener listener;
  private final boolean modifyEvents;
  private final boolean recursive;

  private Thread monitorThread;
  private File folder;
  private WatchService watchService;
  private Consumer<Path> register;

  public FolderMonitoringThread(FolderChangeListener listener, boolean modifyEvents, boolean recursive) {
    this.listener = listener;
    this.modifyEvents = modifyEvents;
    this.recursive = recursive;
  }


  public void startMonitoring() {
    if (this.monitorThread == null && folder != null) {
      startMonitor();
    }
  }

  public void stopMonitoring() {
    try {
      this.running.set(false);
      if (watchService != null) {
        watchService.close();
      }
      if (monitorThread != null) {
        monitorThread.interrupt();
      }
    }
    catch (IOException e) {
      LOG.error("Failed to close watch service: " + e.getMessage(), e);
    }
    finally {
      monitorThread = null;
    }
  }

  private void startMonitor() {
    this.running.set(true);
    try {
      watchService = FileSystems.getDefault().newWatchService();
    }
    catch (IOException e) {
      LOG.error("Failed to create watch service: " + e.getMessage(), e);
    }

    final Path path = folder.toPath();
    final Map<WatchKey, Path> keys = new HashMap<>();

    if (recursive) {
      if (OSUtil.isWindows()) {
        try {
          WatchKey register = path.register(watchService, new WatchEvent.Kind[]{StandardWatchEventKinds.ENTRY_CREATE,
                  StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_MODIFY},
              ExtendedWatchEventModifier.FILE_TREE);
          keys.put(register, path);
        }
        catch (IOException e) {
          LOG.error("Error registering path " + path);
        }
      }
      else {
        register = p -> {
          if (!p.toFile().exists() || !p.toFile().isDirectory()) {
            LOG.warn("Folder \"{}\" does not exist or is not a directory, it is not monitored.", p);
            return;
          }
          try {
            Files.walkFileTree(p, new SimpleFileVisitor<Path>() {
              @Override
              public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attrs) throws IOException {
                LOG.info("registering " + path + " in watcher service");
                WatchKey watchKey = path.register(watchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_MODIFY);
                keys.put(watchKey, path);
                return FileVisitResult.CONTINUE;
              }
            });
          }
          catch (IOException e) {
            LOG.error("Error registering path " + p);
          }
        };
        register.accept(folder.toPath());
      }
    }
    else {
      try {
        WatchKey register = path.register(watchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_MODIFY);
        keys.put(register, path);
      }
      catch (IOException e) {
        LOG.error("Error registering path " + path);
      }
    }


    // the fields belong to the next monitor once this one has been stopped
    final WatchService service = watchService;
    monitorThread = new Thread(() -> {
      Thread.currentThread().setName("Folder Monitoring Thread for \"" + folder + "\"");
      try {
        while (running.get()) {
          try {
            final WatchKey wk = service.take();

            Path dir = keys.get(wk);
            if (dir == null) {
              LOG.info("WatchKey " + wk + " not recognized!");
              wk.reset();
              continue;
            }

            boolean notifyGlobal = false;
            for (WatchEvent<?> event : wk.pollEvents()) {
              if (event.kind().equals(StandardWatchEventKinds.OVERFLOW)) {
                // too many changes at once: the single files are unknown, the event has no path
                LOG.info("Too many changes in \"{}\", triggering a full refresh.", folder);
                if (register != null) {
                  // folders created in the meantime
                  register.accept(folder.toPath());
                }
                notifyGlobal = true;
                continue;
              }

              final Path filedropped = (Path) event.context();
              File f = new File(dir.toFile(), filedropped.toString());
              if (f.isFile()) {
                if (event.kind().equals(StandardWatchEventKinds.ENTRY_CREATE)) {
                  if (FileUtils.isTempFile(f)) {
                    waitABit(f, 3000);
                  }
                  // still exists ?
                  if (f.exists()) {
                    notifyUpdates(f);
                  }
                }
                else if (modifyEvents && event.kind().equals(StandardWatchEventKinds.ENTRY_MODIFY)) {
                  notifyUpdates(f);
                }
              }
              else if (f.isDirectory() && recursive && !OSUtil.isWindows()) {
                if (event.kind().equals(StandardWatchEventKinds.ENTRY_CREATE)) {
                  Path absPath = dir.resolve(filedropped);
                  register.accept(absPath);
                  notifyGlobal = true;
                }
              }

              if (event.kind().equals(StandardWatchEventKinds.ENTRY_DELETE)) {
                notifyGlobal = true;
              }
            }

            if (notifyGlobal) {
              notifyUpdates(null);
            }

            wk.reset();
          }
          catch (ClosedWatchServiceException e) {
            LOG.info("Terminated closed watch service.");
            break;
          }
        }
        LOG.info("Terminated: " + Thread.currentThread().getName());
      }
      catch (Exception e) {
        LOG.error("Folder monitor failed: {}", e.getMessage(), e);
      }
      finally {
        LOG.info(Thread.currentThread().getName() + " terminated.");
      }
    }, "Folder Monitor (" + folder.getAbsolutePath() + ")");
    monitorThread.start();
  }

  /**
   * taken from https://stackoverflow.com/questions/3369383/java-watching-a-directory-to-move-large-files
   */
  private void waitABit(File file, long delayMillis) throws Exception {
    LOG.info("File detected: '{}'", file.getAbsolutePath());
    boolean locked = true;
    while (locked) {
      // opening the file fails if it is still used exclusively
      try (FileChannel channel = openShared(file)) {
        locked = false;
      }
      catch (Exception e) {
        locked = file.exists();
        if (locked) {
          LOG.info("File locked: '{}'", file.getAbsolutePath());
          Thread.sleep(delayMillis); // waits some time
        }
        else {
          LOG.info("File was deleted while copying: '{}'", file.getAbsolutePath());
        }
      }
    }
  }

  /**
   * Opens the file without blocking others: on Windows, a file opened with java.io (e.g. RandomAccessFile) can't be renamed or
   * deleted until it is closed, so the check would break operations that rename their temporary file right after creating it.
   */
  static FileChannel openShared(File file) throws IOException {
    return FileChannel.open(file.toPath(), StandardOpenOption.READ);
  }

  private void notifyUpdates(@Nullable File file) {
    try {
      listener.notifyFolderChange(folder, file);
    }
    catch (RuntimeException e) {
      // a failing listener must not end the monitoring
      LOG.error("Folder change listener failed for \"{}\": {}", folder, e.getMessage(), e);
    }
  }

  public void setFolder(@Nullable File folder) {
    this.folder = folder;

    if (monitorThread != null) {
      stopMonitoring();
      monitorThread = null;
    }
    startMonitoring();
  }
}
