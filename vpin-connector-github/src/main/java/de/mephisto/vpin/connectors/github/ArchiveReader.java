package de.mephisto.vpin.connectors.github;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads the entries of a zip or tar.gz archive one after the other.
 */
interface ArchiveReader extends Closeable {

  /**
   * @param size       -1 if unknown
   * @param executable only known for tar archives
   */
  record Entry(@NonNull String name, boolean directory, long size, boolean executable) {
  }

  /**
   * @return the next entry, null at the end of the archive
   */
  @Nullable
  Entry next() throws IOException;

  /**
   * @return the content of the current entry
   */
  @NonNull
  InputStream stream();

  @NonNull
  static ArchiveReader open(@NonNull String fileName, @NonNull InputStream in) throws IOException {
    String name = fileName.toLowerCase(Locale.ROOT);
    try {
      return name.endsWith(".tar.gz") || name.endsWith(".tgz") ? new Tar(in) : new Zip(in);
    }
    catch (IOException e) {
      in.close();
      throw e;
    }
  }

  class Zip implements ArchiveReader {
    private final ZipInputStream in;

    Zip(@NonNull InputStream in) {
      this.in = new ZipInputStream(in);
    }

    @Nullable
    @Override
    public Entry next() throws IOException {
      ZipEntry entry = in.getNextEntry();
      return entry != null ? new Entry(entry.getName(), entry.isDirectory(), entry.getSize(), false) : null;
    }

    @NonNull
    @Override
    public InputStream stream() {
      return in;
    }

    @Override
    public void close() throws IOException {
      in.close();
    }
  }

  class Tar implements ArchiveReader {
    private static final int EXECUTABLE = 0111;

    private final TarArchiveInputStream in;

    Tar(@NonNull InputStream in) throws IOException {
      this.in = new TarArchiveInputStream(new GZIPInputStream(in));
    }

    @Nullable
    @Override
    public Entry next() throws IOException {
      TarArchiveEntry entry = in.getNextEntry();
      if (entry == null) {
        return null;
      }
      if (!entry.isDirectory() && !entry.isFile() || entry.isSymbolicLink() || entry.isLink()) {
        throw new IOException("Unsupported entry in the archive: " + entry.getName());
      }
      return new Entry(entry.getName(), entry.isDirectory(), entry.getSize(), (entry.getMode() & EXECUTABLE) != 0);
    }

    @NonNull
    @Override
    public InputStream stream() {
      return in;
    }

    @Override
    public void close() throws IOException {
      in.close();
    }
  }
}
