package de.mephisto.vpin.connectors.assets;

import org.jspecify.annotations.NonNull;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * An {@link OutputStream} that counts the bytes written through it and reports them to an {@link AssetDownloadListener}.
 * Closing this stream does not close the wrapped stream: the caller that opened it stays responsible for it.
 */
public class ProgressOutputStream extends FilterOutputStream {

  private final AssetDownloadListener listener;
  private final long totalBytes;
  private long bytesWritten;

  /**
   * @param totalBytes the expected number of bytes, or -1 (or any value &lt;= 0) if unknown
   */
  public ProgressOutputStream(@NonNull OutputStream out, long totalBytes, @NonNull AssetDownloadListener listener) {
    super(out);
    this.totalBytes = totalBytes > 0 ? totalBytes : -1;
    this.listener = listener;
    listener.onProgress(0, this.totalBytes);
  }

  @Override
  public void write(int b) throws IOException {
    out.write(b);
    advance(1);
  }

  @Override
  public void write(byte @NonNull [] b, int off, int len) throws IOException {
    // FilterOutputStream would write byte by byte, write the chunk at once instead
    out.write(b, off, len);
    advance(len);
  }

  @Override
  public void close() throws IOException {
    flush();
  }

  public long getBytesWritten() {
    return bytesWritten;
  }

  private void advance(long count) {
    bytesWritten += count;
    listener.onProgress(bytesWritten, totalBytes);
  }
}
