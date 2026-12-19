package de.mephisto.vpin.server.assets;

import com.fasterxml.jackson.annotation.JsonProperty;
import de.mephisto.vpin.connectors.assets.AssetLookupStrategy;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetSourceType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.util.MimeTypeUtil;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.util.VersionUtil;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Searches the VPinPlay media library, see https://media.vpinplay.com/api-spec (section 12).
 * The API key is only sent to the API, the media files are public.
 */
public class VPinPlayTableAssetAdapter extends DefaultTableAssetAdapter {
  private final static Logger LOG = LoggerFactory.getLogger(VPinPlayTableAssetAdapter.class);

  public final static String SOURCE_ID = TableAssetSourceType.VPinPlayMedia.name();
  public final static String BASE_URL = "https://media.vpinplay.com";

  /**
   * The library has no playfield, backglass and DMD media.
   */
  final static Map<VPinScreen, String> MEDIA_TYPES = new EnumMap<>(Map.of(
      VPinScreen.Wheel, "Wheel",
      VPinScreen.Logo, "Logo",
      VPinScreen.GameInfo, "GameInfo",
      VPinScreen.GameHelp, "GameHelp",
      VPinScreen.Audio, "Audio",
      VPinScreen.AudioLaunch, "AudioLaunch",
      VPinScreen.Topper, "Topper",
      VPinScreen.Loading, "Loading",
      VPinScreen.Other2, "Other"));

  private final static int MIN_TERM_LENGTH = 2;
  private final static int MAX_TERM_LENGTH = 100;
  private final static int MAX_CACHE_SIZE = 500;
  private final static long CACHE_TTL_MS = Duration.ofHours(1).toMillis();
  private final static int DEFAULT_RETRY_SECONDS = 60;

  // redirects are not followed, so neither the key nor a download can end up on another host
  private final static HttpClient HTTP_CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
  private final static ObjectMapper OBJECT_MAPPER = JsonMapper.builder()
      .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .build();

  private final URI baseUri;
  private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
  private volatile long blockedUntil = 0;

  public VPinPlayTableAssetAdapter(@NonNull TableAssetSource source) {
    this(source, BASE_URL);
  }

  VPinPlayTableAssetAdapter(@NonNull TableAssetSource source, @NonNull String baseUrl) {
    super(source);
    this.baseUri = URI.create(baseUrl + "/");
  }

  @Override
  public TableAssetSource getAssetSource() {
    return source;
  }

  @Override
  public List<TableAsset> search(String emulatorName, String screenSegment, @Nullable Game game, String term) throws Exception {
    if (!source.isEnabled() || StringUtils.isBlank(source.getApiKey())) {
      return Collections.emptyList();
    }

    if (source.getLookupStrategy().equals(AssetLookupStrategy.screens) && !source.supportsScreen(screenSegment)) {
      return Collections.emptyList();
    }

    VPinScreen screen = VPinScreen.valueOfSegment(screenSegment);
    String mediaType = screen != null ? MEDIA_TYPES.get(screen) : null;
    if (mediaType == null) {
      return Collections.emptyList();
    }

    // the media of the matched VPS table first, followed by the matches of the search term
    Map<String, TableAsset> result = new LinkedHashMap<>();
    if (game != null && !StringUtils.isBlank(game.getExtTableId())) {
      collectAssets(result, findTables("vps_id", game.getExtTableId().trim()), mediaType, screenSegment);
    }
    String query = StringUtils.left(StringUtils.trimToEmpty(term), MAX_TERM_LENGTH);
    if (query.length() >= MIN_TERM_LENGTH) {
      collectAssets(result, findTables("q", query), mediaType, screenSegment);
    }
    return new ArrayList<>(result.values());
  }

  private void collectAssets(Map<String, TableAsset> result, List<LibraryTable> tables, String mediaType, String screenSegment) {
    for (LibraryTable table : tables) {
      List<LibraryFile> files = table.media() != null ? table.media().get(mediaType) : null;
      if (files == null) {
        continue;
      }
      for (LibraryFile file : files) {
        TableAsset asset = toTableAsset(file, screenSegment);
        if (asset != null) {
          result.putIfAbsent(asset.getUrl(), asset);
        }
      }
    }
  }

  /**
   * The search is limited to 300 calls per hour, so all media types of a table are requested and cached at once.
   */
  private List<LibraryTable> findTables(String parameter, String value) throws Exception {
    String query = parameter + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
    // VPS ids are case-sensitive, search terms are not
    String cacheKey = parameter.equals("q") ? query.toLowerCase(Locale.ROOT) : query;

    CacheEntry entry = cache.get(cacheKey);
    if (entry != null && System.currentTimeMillis() - entry.created() < CACHE_TTL_MS) {
      return entry.tables();
    }

    if (System.currentTimeMillis() < blockedUntil) {
      LOG.info("Skipped VPinPlay media search, the request limit has been reached.");
      return Collections.emptyList();
    }

    HttpResponse<String> response = get("api/v1/media?" + query);
    if (response.statusCode() != 200) {
      handleError(response);
      return Collections.emptyList();
    }

    SearchResult searchResult = OBJECT_MAPPER.readValue(response.body(), SearchResult.class);
    List<LibraryTable> tables = searchResult.tables() != null ? searchResult.tables() : Collections.emptyList();
    if (cache.size() >= MAX_CACHE_SIZE) {
      cache.clear();
    }
    cache.put(cacheKey, new CacheEntry(System.currentTimeMillis(), tables));
    return tables;
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path))
        .timeout(Duration.ofSeconds(6))
        .header("Authorization", "Bearer " + source.getApiKey().trim())
        .header("User-Agent", getUserAgent())
        .GET()
        .build();
    return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private void handleError(HttpResponse<String> response) {
    int status = response.statusCode();
    if (status == 429) {
      int seconds = response.headers().firstValue("Retry-After").filter(StringUtils::isNumeric)
          .map(s -> Integer.parseInt(StringUtils.left(s, 6))).orElse(DEFAULT_RETRY_SECONDS);
      blockedUntil = System.currentTimeMillis() + seconds * 1000L;
      LOG.warn("The VPinPlay media request limit has been reached, the search is paused for {} seconds.", seconds);
    }
    else if (status == 401) {
      LOG.error("The VPinPlay media API key has been rejected, check the key in the media source settings.");
    }
    else {
      LOG.error("The VPinPlay media request failed with HTTP status {}", status);
    }
  }

  @Nullable
  private TableAsset toTableAsset(LibraryFile file, String screenSegment) {
    if (StringUtils.isBlank(file.name()) || StringUtils.isBlank(file.url())) {
      return null;
    }

    URI uri = toLibraryUri(file.url());
    if (uri == null) {
      LOG.warn("Ignored VPinPlay media file with invalid URL: {}", file.url());
      return null;
    }

    String name = file.name();
    String suffix = FilenameUtils.getExtension(name).toLowerCase(Locale.ROOT);
    String mimeType = getMimeType(suffix, file.kind());
    if (mimeType == null) {
      return null;
    }
    if (suffix.equals("webp")) {
      // The download is converted to PNG. With the final suffix, existing PNG files are detected instead of overwritten.
      name = FilenameUtils.removeExtension(name) + ".png";
    }

    TableAsset asset = new TableAsset();
    asset.setEmulator(null);
    asset.setScreen(screenSegment);
    if (suffix.equals("webm") && TableAssetsService.isApngScreen(asset)) {
      // Wheel and logo videos are converted to APNG, the mime type stays for the preview of the original video
      name = FilenameUtils.removeExtension(name) + ".apng";
    }
    asset.setMimeType(mimeType);
    asset.setUrl(uri.toASCIIString());
    asset.setSourceId(source.getId());
    asset.setName(name);
    asset.setAuthor(source.getName());
    asset.setLength(file.size() != null ? file.size() : -1);
    asset.setSha1(file.sha1());
    return asset;
  }

  @Nullable
  private static String getMimeType(String suffix, @Nullable String kind) {
    if (suffix.equals("webp")) {
      return "image/webp";
    }
    String mimeType = MimeTypeUtil.determineMimeType(suffix);
    if (mimeType == null && !suffix.isEmpty() && ("image".equals(kind) || "video".equals(kind) || "audio".equals(kind))) {
      mimeType = kind + "/" + suffix;
    }
    return mimeType;
  }

  /**
   * @return the absolute URI of the file or null if it is not located on the media server
   */
  @Nullable
  private URI toLibraryUri(@NonNull String url) {
    try {
      URI uri = baseUri.resolve(url.replace(" ", "%20"));
      if (baseUri.getScheme().equalsIgnoreCase(uri.getScheme())
          && baseUri.getHost().equalsIgnoreCase(uri.getHost())
          && baseUri.getPort() == uri.getPort()) {
        return uri;
      }
    }
    catch (IllegalArgumentException e) {
      LOG.warn("Invalid VPinPlay media URL: {}", e.getMessage());
    }
    return null;
  }

  /**
   * Only used for assets with relative URLs, the client loads the previews directly from the public URLs.
   */
  @Override
  public Optional<TableAsset> get(String emulatorName, String screenSegment, @Nullable Game game, String folder, String name) throws Exception {
    return Optional.empty();
  }

  @Override
  public void writeAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length) throws Exception {
    URI uri = toLibraryUri(tableAsset.getUrl());
    if (uri == null) {
      throw new IOException("Invalid VPinPlay media URL: " + tableAsset.getUrl());
    }

    File tempFile = Files.createTempFile("vpinplay-", ".tmp").toFile();
    try {
      HttpRequest request = HttpRequest.newBuilder(uri)
          .timeout(Duration.ofMinutes(5))
          .header("User-Agent", getUserAgent())
          .GET()
          .build();
      MessageDigest digest = MessageDigest.getInstance("SHA-1");
      HttpResponse<InputStream> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
      try (InputStream in = new DigestInputStream(response.body(), digest)) {
        if (response.statusCode() != 200) {
          throw new IOException("The download of \"" + tableAsset.getName() + "\" failed with HTTP status " + response.statusCode());
        }
        FileUtils.copyInputStreamToFile(in, tempFile);
      }

      String sha1 = HexFormat.of().formatHex(digest.digest());
      boolean sizeMismatch = tableAsset.getLength() >= 0 && tableAsset.getLength() != tempFile.length();
      boolean hashMismatch = !StringUtils.isBlank(tableAsset.getSha1()) && !tableAsset.getSha1().equalsIgnoreCase(sha1);
      if (sizeMismatch || hashMismatch) {
        throw new IOException("The download of \"" + tableAsset.getName() + "\" is incomplete or damaged.");
      }

      try (InputStream in = new FileInputStream(tempFile)) {
        if (start < 0) {
          IOUtils.copy(in, outputStream);
        }
        else {
          IOUtils.copyLarge(in, outputStream, start, length);
        }
      }
    }
    finally {
      FileUtils.deleteQuietly(tempFile);
    }
  }

  @Override
  public boolean testConnection() {
    if (StringUtils.isBlank(source.getApiKey())) {
      return false;
    }
    try {
      HttpResponse<String> response = get("api/v1/me");
      if (response.statusCode() == 200) {
        return true;
      }
      handleError(response);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Exception e) {
      LOG.error("VPinPlay media connection test failed: {}", e.getMessage());
    }
    return false;
  }

  @Override
  public void invalidateMediaCache() {
    cache.clear();
  }

  private static String getUserAgent() {
    return "VPin-Studio/" + StringUtils.defaultIfBlank(VersionUtil.getVersion(), "dev");
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) return false;
    VPinPlayTableAssetAdapter that = (VPinPlayTableAssetAdapter) o;
    return Objects.equals(source, that.source);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(source);
  }

  @Override
  public String toString() {
    return "VPinPlayTableAssetAdapter{" +
        "mediaSource=" + source +
        '}';
  }

  private record CacheEntry(long created, List<LibraryTable> tables) {
  }

  record SearchResult(List<LibraryTable> tables) {
  }

  record LibraryTable(String name, @JsonProperty("vps_id") String vpsId, Map<String, List<LibraryFile>> media) {
  }

  record LibraryFile(String name, String kind, Long size, String sha1, String url) {
  }
}
