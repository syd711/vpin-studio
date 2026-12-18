package de.mephisto.vpin.connectors.assets;

/**
 * Receives the progress of an asset download, see
 * {@link TableAssetsAdapter#writeAsset(java.io.OutputStream, TableAsset, long, long, AssetDownloadListener)}.
 * <p>
 * Called from the downloading thread for every chunk written, so implementations must be cheap and thread-safe.
 */
@FunctionalInterface
public interface AssetDownloadListener {

  /**
   * @param bytesWritten the number of bytes written so far
   * @param totalBytes   the expected number of bytes, or -1 if unknown
   */
  void onProgress(long bytesWritten, long totalBytes);
}
