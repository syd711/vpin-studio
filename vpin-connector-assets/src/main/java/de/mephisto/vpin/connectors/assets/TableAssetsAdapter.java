package de.mephisto.vpin.connectors.assets;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.List;
import java.util.Optional;

public interface TableAssetsAdapter<T> {

  TableAssetSource getAssetSource();

  List<TableAsset> search(String emulatorName, String screenSegment, T game, String term) throws Exception;

  Optional<TableAsset> get(String emulatorName, String screenSegment, T game, String folder, String name) throws Exception;

  /**
   * Download the asset and write it to the stream
   *
   * @param outputStream the stream to write on
   * @param tableAsset   The asset
   */
  void writeAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length) throws Exception;

  /**
   * Download the asset and write it to the stream, reporting the progress to the listener.
   * <p>
   * The default implementation counts the bytes written and takes the total size from the requested length,
   * or else from {@link TableAsset#getLength()}. Adapters that learn the real size while downloading,
   * e.g. from a Content-Length header, should override this method; wrapping adapters must forward it.
   *
   * @param outputStream the stream to write on
   * @param tableAsset   the asset
   * @param start        the first byte to write, or -1 for the whole asset
   * @param length       the number of bytes to write when start &gt;= 0
   * @param listener     receives the progress, may be null
   */
  default void writeAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length,
                          @Nullable AssetDownloadListener listener) throws Exception {
    if (listener == null) {
      writeAsset(outputStream, tableAsset, start, length);
      return;
    }
    long total = start >= 0 ? length : tableAsset.getLength();
    writeAsset(new ProgressOutputStream(outputStream, total, listener), tableAsset, start, length);
  }

  /**
   * Test the connection to the remote search server
   *
   * @return true if connection successfully
   */
  boolean testConnection();

  /**
   * Invalidate the underlying cache if any.
   * Do nothing by default, must be overwritten when cache is used.
   */
  default void invalidateMediaCache() {
  }
}
