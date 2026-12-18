package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.connectors.assets.AssetDownloadListener;
import de.mephisto.vpin.connectors.assets.ProgressOutputStream;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.server.games.Game;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;

import org.apache.commons.io.IOUtils;


abstract public class DefaultTableAssetAdapter implements TableAssetsAdapter<Game> {

  @NonNull
  protected final TableAssetSource source;

  public DefaultTableAssetAdapter(@NonNull TableAssetSource source) {
    this.source = source;
  }

  protected boolean matches(String screenSegment, String path) {
    path = path.toLowerCase();
    screenSegment = screenSegment.toLowerCase();

    if (path.contains(screenSegment)) {
      return true;
    }

    if (screenSegment.equals("menu")) {
      if (path.contains("fulldmd") || path.contains("apron")) {
        return true;
      }
    }

    if (screenSegment.equals("gameinfo")) {
      if (path.contains("flyer")) {
        return true;
      }
    }

    if (screenSegment.equals("gamehelp")) {
      if (path.contains("help")) {
        return true;
      }
    }

    return false;
  }

  protected void writeUrlAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length) throws Exception {
    writeUrlAsset(outputStream, tableAsset, start, length, null);
  }

  /**
   * Downloads an asset from its http(s) url.
   *
   * @param listener receives the progress, may be null; the total comes from the Content-Length of the response,
   *                 as the url based sources do not know the size of their assets
   */
  protected void writeUrlAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length,
                               @Nullable AssetDownloadListener listener) throws Exception {
    String urlString = tableAsset.getUrl();
    URL url = URI.create(urlString.replaceAll(" ", "%20")).toURL();
    HttpURLConnection connection = (HttpURLConnection) url.openConnection();
    try {
      int status = connection.getResponseCode();
      if (status >= 400) {
        throw new IOException("Download of " + urlString + " failed with HTTP status " + status);
      }
      OutputStream out = outputStream;
      if (listener != null) {
        long total = start >= 0 ? length : connection.getContentLengthLong();
        out = new ProgressOutputStream(outputStream, total, listener);
      }
      try (BufferedInputStream in = new BufferedInputStream(connection.getInputStream())) {
        if (start < 0) {
          IOUtils.copyLarge(in, out);
        }
        else {
          IOUtils.copyLarge(in, out, start, length);
        }
      }
    }
    finally {
      connection.disconnect();
    }
  }
}
