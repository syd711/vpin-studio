package de.mephisto.vpin.restclient.util;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import net.sf.sevenzipjbinding.IInArchive;
import net.sf.sevenzipjbinding.ISequentialOutStream;
import net.sf.sevenzipjbinding.PropID;
import net.sf.sevenzipjbinding.SevenZip;
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.RandomAccessFile;
import java.lang.invoke.MethodHandles;
import java.util.HashSet;
import java.util.Set;
import java.util.function.DoubleConsumer;

/**
 * Measures how much of the archives unpacked by the current thread has been written, based on the uncompressed size.
 * The archive utilities report to the tracker of their thread, so the installers do not have to pass listeners around.
 */
public class UnpackProgress implements AutoCloseable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static double MIN_STEP = 0.005;
  private final static ThreadLocal<UnpackProgress> CURRENT = new ThreadLocal<>();
  private final static UnpackProgress NONE = new UnpackProgress(null, null);

  @Nullable
  private final DoubleConsumer listener;
  @Nullable
  private final UnpackProgress parent;

  private final Set<File> archives = new HashSet<>();
  private long total = 0;
  private long unpacked = 0;
  private double percent = 0;

  private UnpackProgress(@Nullable DoubleConsumer listener, @Nullable UnpackProgress parent) {
    this.listener = listener;
    this.parent = parent;
  }

  /**
   * Tracks everything the current thread unpacks until the returned instance is closed.
   * The listener receives increasing values from 0 to 1, possibly from another thread.
   */
  public static UnpackProgress start(@NonNull DoubleConsumer listener) {
    UnpackProgress progress = new UnpackProgress(listener, CURRENT.get());
    CURRENT.set(progress);
    return progress;
  }

  /**
   * @return the tracker of the current thread, its total includes the given archive. Never null.
   */
  public static UnpackProgress of(@NonNull File archive) {
    UnpackProgress progress = CURRENT.get();
    if (progress == null) {
      return NONE;
    }
    progress.addArchive(archive, -1);
    return progress;
  }

  public void add(long bytes) {
    if (listener == null) {
      return;
    }
    synchronized (this) {
      unpacked += bytes;
      double value = total > 0 ? Math.min(1, (double) unpacked / total) : 0;
      if (value - percent >= MIN_STEP || (value == 1 && percent < 1)) {
        percent = value;
        listener.accept(value);
      }
    }
    if (parent != null) {
      parent.add(bytes);
    }
  }

  public ISequentialOutStream wrap(@NonNull ISequentialOutStream out) {
    return data -> {
      int written = out.write(data);
      add(written);
      return written;
    };
  }

  @Override
  public void close() {
    if (parent != null) {
      CURRENT.set(parent);
    }
    else {
      CURRENT.remove();
    }
  }

  private synchronized void addArchive(File archive, long knownSize) {
    if (archives.add(archive)) {
      long size = knownSize >= 0 ? knownSize : getUnpackedSize(archive);
      total += size;
      if (parent != null) {
        parent.addArchive(archive, size);
      }
    }
  }

  private static long getUnpackedSize(File archive) {
    long size = 0;
    String name = archive.getName().toLowerCase();
    try {
      if (name.endsWith(".rar") || name.endsWith(".7z")) {
        try (RandomAccessFile file = new RandomAccessFile(archive, "r");
             RandomAccessFileInStream stream = new RandomAccessFileInStream(file);
             IInArchive inArchive = SevenZip.openInArchive(null, stream)) {
          for (int i = 0; i < inArchive.getNumberOfItems(); i++) {
            if (inArchive.getProperty(i, PropID.SIZE) instanceof Number itemSize) {
              size += itemSize.longValue();
            }
          }
        }
      }
      else {
        try (ZipFile zipFile = new ZipFile(archive)) {
          for (FileHeader header : zipFile.getFileHeaders()) {
            size += header.getUncompressedSize();
          }
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to read the unpacked size of {}: {}", archive.getAbsolutePath(), e.getMessage());
    }
    return size;
  }
}
