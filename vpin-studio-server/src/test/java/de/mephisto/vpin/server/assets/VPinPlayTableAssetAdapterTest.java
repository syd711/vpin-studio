package de.mephisto.vpin.server.assets;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.connectors.assets.AssetLookupStrategy;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetSourceType;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

public class VPinPlayTableAssetAdapterTest {
  private final static String KEY = "vpxm_test";
  private final static String ETAG = "\"c1\"";
  private final static byte[] FILE = "media file".getBytes(StandardCharsets.UTF_8);

  private final List<String> apiCalls = Collections.synchronizedList(new ArrayList<>());
  private final List<String> mediaAuthHeaders = Collections.synchronizedList(new ArrayList<>());

  private HttpServer server;
  private String baseUrl;
  private TableAssetSource source;
  private VPinPlayTableAssetAdapter adapter;
  private int libraryStatus = 200;

  @BeforeEach
  void setUp() throws Exception {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    server.createContext("/api/v1/me", e -> respond(e, isAuthorized(e) ? 200 : 401, "{}".getBytes()));
    server.createContext("/api/v1/library", this::handleLibrary);
    server.createContext("/media/", e -> {
      mediaAuthHeaders.add(String.valueOf(e.getRequestHeaders().getFirst("Authorization")));
      respond(e, 200, FILE);
    });
    server.start();

    source = new TableAssetSource();
    source.setId(VPinPlayTableAssetAdapter.SOURCE_ID);
    source.setName("VPinPlay Media");
    source.setType(TableAssetSourceType.VPinPlayMedia);
    source.setLookupStrategy(AssetLookupStrategy.screens);
    source.setEnabled(true);
    source.setApiKey(KEY);
    adapter = new VPinPlayTableAssetAdapter(source, baseUrl);
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
  }

  private static boolean isAuthorized(HttpExchange e) {
    return ("Bearer " + KEY).equals(e.getRequestHeaders().getFirst("Authorization"));
  }

  private static void respond(HttpExchange e, int status, byte[] body) throws IOException {
    e.sendResponseHeaders(status, body.length);
    e.getResponseBody().write(body);
    e.close();
  }

  private void handleLibrary(HttpExchange e) throws IOException {
    String etag = e.getRequestHeaders().getFirst("If-None-Match");
    apiCalls.add(String.valueOf(etag));
    if (!isAuthorized(e)) {
      respond(e, 401, new byte[0]);
      return;
    }
    if (libraryStatus != 200) {
      e.getResponseHeaders().add("Retry-After", "120");
      respond(e, libraryStatus, new byte[0]);
      return;
    }
    if (ETAG.equals(etag)) {
      e.sendResponseHeaders(304, -1);
      e.close();
      return;
    }

    String t2 = table("T/Terminator 2 (Williams 1991)", "BunvWvh9", "\"mergedId\"", """
        "Wheel": [%s, %s], "Audio": [%s], "Topper": [%s], "Logo": [%s]
        """.formatted(file("(Wheel) Terminator 2.webp", "image"), file("(Wheel) Terminator 2 ALT1.png", "image"),
        file("(Audio) Terminator 2.mp3", "audio"), file("(Topper) Terminator 2.webm", "video"),
        file("(Logo) Terminator 2.webm", "video")));
    String jps = table("J/JPs Terminator 2 (Original 2020)", "", "", """
        "Wheel": [%s, {"name": "(Wheel) evil.png", "kind": "image", "size": 1, "sha1": "", "url": "https://example.com/evil.png"}]
        """.formatted(file("(Wheel) JPs Terminator 2.png", "image")));

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
      gzip.write(("{\"cursor\": \"c1\", \"full\": true, \"tables\": [" + jps + "," + t2 + "], \"removed\": []}").getBytes(StandardCharsets.UTF_8));
    }
    e.getResponseHeaders().add("ETag", ETAG);
    e.getResponseHeaders().add("Content-Encoding", "gzip");
    respond(e, 200, out.toByteArray());
  }

  private static String table(String folder, String vpsId, String also, String media) {
    return "{\"folder\": \"%s\", \"name\": \"%s\", \"vps_id\": \"%s\", \"also\": [%s], \"media\": {%s}}".formatted(folder, folder.substring(2), vpsId, also, media);
  }

  private String file(String name, String kind) {
    return "{\"name\": \"%s\", \"alt\": 0, \"main\": true, \"kind\": \"%s\", \"size\": %d, \"sha1\": \"%s\", \"url\": \"%s/media/%s\"}"
        .formatted(name, kind, FILE.length, sha1(), baseUrl, name.replace(" ", "%20"));
  }

  private static String sha1() {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(FILE));
    }
    catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static Game game(String vpsId) {
    Game game = new Game();
    game.setExtTableId(vpsId);
    return game;
  }

  private List<TableAsset> search(VPinScreen screen, Game game, String term) throws Exception {
    return adapter.search(EmulatorType.VisualPinball.name(), screen.getSegment(), game, term);
  }

  @Test
  void search_returnsMediaOfVpsTableFirst_withoutDuplicatesAndForeignUrls() throws Exception {
    List<TableAsset> result = search(VPinScreen.Wheel, game("BunvWvh9"), "terminator");

    // WebP files are converted to PNG by the download, so they must be offered with the final suffix
    assertEquals(List.of("(Wheel) Terminator 2.png", "(Wheel) Terminator 2 ALT1.png", "(Wheel) JPs Terminator 2.png"),
        result.stream().map(TableAsset::getName).toList());

    TableAsset wheel = result.getFirst();
    assertEquals("image/webp", wheel.getMimeType());
    assertEquals(baseUrl + "/media/(Wheel)%20Terminator%202.webp", wheel.getUrl());
    assertEquals(VPinPlayTableAssetAdapter.SOURCE_ID, wheel.getSourceId());
    assertEquals(FILE.length, wheel.getLength());
    assertEquals(sha1(), wheel.getSha1());
  }

  @Test
  void search_loadsTheLibraryOnce_andChecksItForChangesAfterInvalidate() throws Exception {
    assertEquals(2, search(VPinScreen.Wheel, game("BunvWvh9"), "").size());
    assertEquals("audio/mpeg", search(VPinScreen.Audio, game("BunvWvh9"), "").getFirst().getMimeType());
    assertEquals("video/webm", search(VPinScreen.Topper, game("BunvWvh9"), "").getFirst().getMimeType());
    assertTrue(search(VPinScreen.AudioLaunch, game("BunvWvh9"), "").isEmpty());
    assertEquals(3, search(VPinScreen.Wheel, null, "terminator").size());
    assertEquals(List.of("null"), apiCalls);

    adapter.invalidateMediaCache();
    assertEquals(2, search(VPinScreen.Wheel, game("BunvWvh9"), "").size());
    assertEquals(2, search(VPinScreen.Wheel, game("BunvWvh9"), "").size());
    assertEquals(List.of("null", ETAG), apiCalls);
  }

  @Test
  void search_keepsTheLoadedLibrary_whenTheServerFails() throws Exception {
    assertEquals(2, search(VPinScreen.Wheel, game("BunvWvh9"), "").size());
    adapter.invalidateMediaCache();
    libraryStatus = 503;
    assertEquals(2, search(VPinScreen.Wheel, game("BunvWvh9"), "").size());
    assertEquals(2, search(VPinScreen.Wheel, game("BunvWvh9"), "").size());
    assertEquals(2, apiCalls.size());
  }

  @Test
  void search_offersWheelAndLogoVideosWithTheConvertedApngSuffix() throws Exception {
    TableAsset logo = search(VPinScreen.Logo, game("BunvWvh9"), "").getFirst();
    // the download converts the video, the preview still uses the original video
    assertEquals("(Logo) Terminator 2.apng", logo.getName());
    assertEquals("video/webm", logo.getMimeType());
    assertEquals(baseUrl + "/media/(Logo)%20Terminator%202.webm", logo.getUrl());

    assertEquals("(Topper) Terminator 2.webm", search(VPinScreen.Topper, game("BunvWvh9"), "").getFirst().getName());
  }

  @Test
  void search_findsMergedVpsIds() throws Exception {
    assertEquals(2, search(VPinScreen.Wheel, game("mergedId"), "").size());
    assertTrue(search(VPinScreen.Wheel, game("unknown"), "").isEmpty());
  }

  @Test
  void search_matchesTheStartOfAllWords() throws Exception {
    assertEquals(3, search(VPinScreen.Wheel, null, "2 TERMI").size());
    assertEquals(1, search(VPinScreen.Wheel, null, "JP's Terminator").size());
    assertEquals(2, search(VPinScreen.Wheel, null, "terminator (Williams)").size());
    assertTrue(search(VPinScreen.Wheel, null, "minator").isEmpty());
    assertTrue(search(VPinScreen.Wheel, null, "--").isEmpty());
  }

  @Test
  void search_doesNotCallServer_forUnsupportedScreensAndInactiveSources() throws Exception {
    assertTrue(search(VPinScreen.PlayField, game("BunvWvh9"), "terminator").isEmpty());
    assertTrue(search(VPinScreen.BackGlass, game("BunvWvh9"), "terminator").isEmpty());
    assertTrue(search(VPinScreen.DMD, game("BunvWvh9"), "terminator").isEmpty());
    source.setApiKey(" ");
    assertTrue(search(VPinScreen.Wheel, game("BunvWvh9"), "terminator").isEmpty());
    source.setApiKey(KEY);
    source.setEnabled(false);
    assertTrue(search(VPinScreen.Wheel, game("BunvWvh9"), "terminator").isEmpty());
    assertTrue(apiCalls.isEmpty());
  }

  @Test
  void search_pausesAfterRequestLimit() throws Exception {
    libraryStatus = 429;
    assertTrue(search(VPinScreen.Wheel, game("BunvWvh9"), "terminator").isEmpty());
    libraryStatus = 200;
    assertTrue(search(VPinScreen.Wheel, game("BunvWvh9"), "terminator").isEmpty());
    assertEquals(1, apiCalls.size());
  }

  @Test
  void writeAsset_downloadsWithoutApiKey() throws Exception {
    TableAsset asset = search(VPinScreen.Wheel, game("BunvWvh9"), "").getFirst();
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    adapter.writeAsset(out, asset, -1, -1);

    assertArrayEquals(FILE, out.toByteArray());
    assertEquals(List.of("null"), mediaAuthHeaders);
  }

  @Test
  void writeAsset_rejectsDamagedFilesAndForeignUrls() throws Exception {
    TableAsset asset = search(VPinScreen.Wheel, game("BunvWvh9"), "").getFirst();
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    asset.setSha1("0000000000000000000000000000000000000000");
    assertThrows(IOException.class, () -> adapter.writeAsset(out, asset, -1, -1));
    asset.setUrl("http://localhost:1/media/file.png");
    assertThrows(IOException.class, () -> adapter.writeAsset(out, asset, -1, -1));
    assertEquals(0, out.size());
  }

  @Test
  void testConnection_checksApiKey() {
    assertTrue(adapter.testConnection());
    source.setApiKey("wrong");
    assertFalse(adapter.testConnection());
    source.setApiKey(null);
    assertFalse(adapter.testConnection());
  }

  /**
   * Runs against the real server if the environment variable VPINPLAY_API_KEY is set.
   */
  @Test
  @EnabledIfEnvironmentVariable(named = "VPINPLAY_API_KEY", matches = ".+")
  void liveServer() throws Exception {
    source.setApiKey(System.getenv("VPINPLAY_API_KEY"));
    adapter = new VPinPlayTableAssetAdapter(source);
    assertTrue(adapter.testConnection());

    List<TableAsset> result = search(VPinScreen.Wheel, game("BunvWvh9"), "terminator");
    assertFalse(result.isEmpty());

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    adapter.writeAsset(out, result.getFirst(), -1, -1);
    assertEquals(result.getFirst().getLength(), out.size());
  }
}
