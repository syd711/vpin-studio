package de.mephisto.vpin.restclient.util;

import org.jspecify.annotations.NonNull;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes the zip file of a bug report. Everything that is added goes through the {@link LogRedactor}.
 */
public class SupportArchive implements Closeable {
  private final ZipOutputStream out;
  private final LogRedactor redactor;
  private final Set<String> names = new HashSet<>();

  public SupportArchive(@NonNull OutputStream out, @NonNull LogRedactor redactor) {
    this.out = new ZipOutputStream(out, StandardCharsets.UTF_8);
    this.redactor = redactor;
  }

  /**
   * Adds the end of a log file, where the latest entries are.
   *
   * @param maxBytes the number of bytes that are read from the end of the file
   */
  public void addLog(@NonNull String name, @NonNull File file, long maxBytes) throws IOException {
    // read shared: the log files are still written
    try (InputStream in = new FileInputStream(file)) {
      addLog(name, in, file.length(), maxBytes);
    }
  }

  public void addLog(@NonNull String name, @NonNull InputStream in, long size, long maxBytes) throws IOException {
    if (!names.add(name)) {
      return;
    }
    out.putNextEntry(new ZipEntry(name));
    BufferedInputStream buffered = new BufferedInputStream(in);
    boolean shortened = size > maxBytes;
    if (shortened) {
      buffered.skipNBytes(size - maxBytes);
    }
    // no try-with-resources: closing the reader or writer would close the zip stream of the other entries
    BufferedReader reader = new BufferedReader(new InputStreamReader(buffered, StandardCharsets.UTF_8));
    Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
    if (shortened) {
      reader.readLine(); // incomplete
      writer.write("[… shortened, " + size + " bytes in total]\n");
    }
    String line;
    while ((line = reader.readLine()) != null) {
      writer.write(redactor.redact(line));
      writer.write('\n');
    }
    writer.flush();
    out.closeEntry();
  }

  public void addText(@NonNull String name, @NonNull String text) throws IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    addLog(name, new ByteArrayInputStream(bytes), bytes.length, Long.MAX_VALUE);
  }

  @Override
  public void close() throws IOException {
    out.close();
  }
}
