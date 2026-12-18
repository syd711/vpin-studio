package de.mephisto.vpin.popper;

import de.mephisto.vpin.connectors.assets.AssetDownloadListener;
import de.mephisto.vpin.connectors.assets.ProgressOutputStream;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetSourceType;
import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Those are valid pupid folders:
 * PlayField
 * Wheel
 * Menu
 * Topper
 * Loading
 * GameSelect
 * GameInfo
 * GameHelp
 * DMD
 * Backglass
 * audiolaunch
 * audio
 */
public class PopperAssetAdapter implements TableAssetsAdapter<Object> {
  private final static Logger LOG = LoggerFactory.getLogger(PopperAssetAdapter.class);

  private static final int CONNECT_TIMEOUT_MS = 10_000;
  private static final int SEARCH_READ_TIMEOUT_MS = 15_000;
  private static final int DOWNLOAD_READ_TIMEOUT_MS = 60_000;

  private volatile String key = EncryptDecrypt.KEY;

  private final static String URL = "S7vTc7A79UkHtE+/rY9jZXxNZkB4L9kEwrE470eoKZukcdnCK6nKv6Me7Voj0ZCE";

  private TableAssetSource assetSource;

  private final ReentrantLock searchLock = new ReentrantLock();

  private static final int SEARCH_CACHE_SIZE = 200;
  private final Map<String, List<String>> searchResultCache = new LinkedHashMap<>(SEARCH_CACHE_SIZE + 1, 0.75f, true) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<String, List<String>> eldest) {
      return size() > SEARCH_CACHE_SIZE;
    }
  };

  private static final int NOT_FOUND_CACHE_SIZE = 500;
  private final Set<String> notFoundCache = Collections.newSetFromMap(
      new LinkedHashMap<String, Boolean>(NOT_FOUND_CACHE_SIZE + 1, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
          return size() > NOT_FOUND_CACHE_SIZE;
        }
      }
  );

  @Override
  public TableAssetSource getAssetSource() {
    if (assetSource == null) {
      assetSource = new TableAssetSource();
      assetSource.setName("PinUP Popper");
      assetSource.setId(TableAssetSourceType.PinUPPopper.name());
      assetSource.setLocation("https://www.nailbuster.com/");
      assetSource.setAssetSearchLabel("PinUP Popper Assets Search");
      assetSource.setAssetSearchIcon("pinup-system.png");
      assetSource.setEnabled(true);
      assetSource.setType(TableAssetSourceType.PinUPPopper);
    }
    return assetSource;
  }

  @Override
  public List<TableAsset> search(@NonNull String emulatorName, @NonNull String screenName, @Nullable Object game, @NonNull String term) throws Exception {
    if (term.length() == 1) {
      return Collections.emptyList();
    }

    while (term.length() < 3) {
      term = term + " ";
    }
    EncryptDecrypt encryptDecrypt = new EncryptDecrypt(key);
    String searchUrl = formatSearchUrl(encryptDecrypt, screenName, term);
    List<String> rawResults = search(searchUrl);
    if (rawResults.isEmpty()) {
      return Collections.emptyList();
    }

    String base = encryptDecrypt.decrypt(URL);
    String assetBaseUrl = base.substring(0, base.lastIndexOf("/") + 1);
    return rawResults.stream().filter(raw -> !raw.contains("@2x")).map(raw -> {
      try {
        return toTableAsset(assetBaseUrl, raw);
      }
      catch (Exception e) {
        LOG.error("Error creating table asset from \"{}\": {}", raw, e.getMessage());
      }
      return null;
    }).filter(Objects::nonNull).collect(Collectors.toList());
  }

  @Override
  public Optional<TableAsset> get(String emulatorName, String screenSegment, @Nullable Object game, String folder, String name) throws Exception {
    List<TableAsset> search = search(emulatorName, screenSegment, game, folder + name);
    if (!search.isEmpty()) {
      return Optional.of(search.get(0));
    }
    return Optional.empty();
  }

  @Override
  public void writeAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length) throws Exception {
    writeAsset(outputStream, tableAsset, start, length, null);
  }

  @Override
  public void writeAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length,
                         @Nullable AssetDownloadListener listener) throws Exception {
    String urlString = tableAsset.getUrl();
    URL url = URI.create(urlString.replaceAll(" ", "%20")).toURL();
    HttpURLConnection connection = (HttpURLConnection) url.openConnection();
    connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
    connection.setReadTimeout(DOWNLOAD_READ_TIMEOUT_MS);
    if (start >= 0) {
      // ask the server for the range only, so that seeking in a video does not download everything before it
      String end = length > 0 ? String.valueOf(start + length - 1) : "";
      connection.setRequestProperty("Range", "bytes=" + start + "-" + end);
    }

    try {
      int responseCode = connection.getResponseCode();
      if (responseCode != HttpURLConnection.HTTP_OK && responseCode != HttpURLConnection.HTTP_PARTIAL) {
        throw new IOException("Download of " + tableAsset.getName() + " failed with HTTP " + responseCode);
      }
      // when the server ignored the range, the bytes before start must be skipped here
      boolean partial = responseCode == HttpURLConnection.HTTP_PARTIAL;
      long skip = start > 0 && !partial ? start : 0;

      OutputStream out = outputStream;
      if (listener != null) {
        long contentLength = connection.getContentLengthLong();
        long total = start >= 0 && length > 0 ? length : (contentLength > 0 ? contentLength - skip : -1);
        out = new ProgressOutputStream(outputStream, total, listener);
      }

      try (InputStream in = connection.getInputStream()) {
        if (start < 0) {
          IOUtils.copy(in, out);
        }
        else {
          IOUtils.copyLarge(in, out, skip, length);
        }
      }
      out.flush();
    }
    finally {
      connection.disconnect();
    }
  }

  @Override
  public void invalidateMediaCache() {
    searchLock.lock();
    try {
      searchResultCache.clear();
      notFoundCache.clear();
    }
    finally {
      searchLock.unlock();
    }
  }

  private TableAsset toTableAsset(String assetBaseUrl, String raw) {
    if (raw.startsWith("http")) {
      int index = raw.indexOf("POPMedia/");
      if (index < 0) {
        throw new IllegalArgumentException("Unexpected asset URL");
      }
      raw = raw.substring(index);
    }
    String[] split = raw.split("/");
    if (split.length < 4) {
      throw new IllegalArgumentException("Unexpected asset path");
    }
    String author = split[1];
    String screen = split[2];
    String emulator = split[3];
    String file = split[split.length - 1];

    // the search answers unencoded paths, so every segment is encoded, not only the file name
    String url = assetBaseUrl + Arrays.stream(split).map(UrlEncoder::encodeUrlPath).collect(Collectors.joining("/"));

    String mimeType = URLConnection.guessContentTypeFromName(file);
    if (file.endsWith(".apng")) {
      mimeType = "image/png";
    }
    TableAsset asset = new TableAsset();
    asset.setMimeType(mimeType);
    asset.setUrl(url);
    asset.setSourceId(TableAssetSourceType.PinUPPopper.name());
    asset.setAuthor(author);
    asset.setEmulator(emulator);
    asset.setScreen(screen);
    asset.setName(file);
    return asset;
  }

  private String formatSearchUrl(EncryptDecrypt encryptDecrypt, String screenName, String term) throws Exception {
    term = UrlEncoder.encodeUrlPath(term);
    String url = encryptDecrypt.decrypt(URL) + encryptDecrypt.decrypt("kO97uIzbhuy9geYQN7XFd9jxbNDAGfUKn9GluyD+Yiw=");
    return String.format(url, screenName, term);
  }

  private List<String> search(String urlString) throws Exception {
    searchLock.lock();
    try {
      if (notFoundCache.contains(urlString)) {
        return Collections.emptyList();
      }
      List<String> cached = searchResultCache.get(urlString);
      if (cached != null) {
        return cached;
      }

      SearchResponse response = fetch(urlString);
      if (response.code == HttpURLConnection.HTTP_NOT_FOUND) {
        notFoundCache.add(urlString);
        return Collections.emptyList();
      }
      if (response.code != HttpURLConnection.HTTP_OK) {
        LOG.error("Request failed: {}", response.code);
        return Collections.emptyList();
      }
      searchResultCache.put(urlString, response.entries);
      return response.entries;
    }
    finally {
      searchLock.unlock();
    }
  }

  /**
   * Runs the search request, bypassing the caches.
   */
  private SearchResponse fetch(String urlString) throws IOException {
    URL url = URI.create(urlString).toURL();
    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
    conn.setRequestMethod("GET");
    conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
    conn.setReadTimeout(SEARCH_READ_TIMEOUT_MS);
    try {
      int responseCode = conn.getResponseCode();
      if (responseCode != HttpURLConnection.HTTP_OK) {
        return new SearchResponse(responseCode, Collections.emptyList());
      }

      List<String> entries = new ArrayList<>();
      try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
        for (String line; (line = reader.readLine()) != null; ) {
          entries.add(line);
        }
      }
      return new SearchResponse(responseCode, Collections.unmodifiableList(entries));
    }
    finally {
      conn.disconnect();
    }
  }

  public void setKey(String key) {
    this.key = key;
  }

  /**
   * Checks that the search server answers, without using the caches.
   * A search without a match answers 404, so any 200 or 404 means the server is reachable.
   */
  @Override
  public boolean testConnection() {
    try {
      String searchUrl = formatSearchUrl(new EncryptDecrypt(key), "PlayField", "test connection");
      int code = fetch(searchUrl).code;
      if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_NOT_FOUND) {
        LOG.warn("Popper asset server connection test failed: HTTP {}", code);
        return false;
      }
      return true;
    }
    catch (Exception e) {
      LOG.warn("Popper asset server connection test failed: {}", e.getMessage());
      return false;
    }
  }

  private record SearchResponse(int code, List<String> entries) {
  }
}
