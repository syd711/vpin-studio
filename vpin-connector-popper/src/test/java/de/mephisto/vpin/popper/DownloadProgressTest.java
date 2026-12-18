package de.mephisto.vpin.popper;

import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.connectors.assets.TableAsset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DownloadProgressTest {

  private static final byte[] CONTENT = new byte[100_000];

  static {
    for (int i = 0; i < CONTENT.length; i++) {
      CONTENT[i] = (byte) i;
    }
  }

  private HttpServer server;
  private String baseUrl;

  @BeforeEach
  public void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/asset.mp4", exchange -> {
      exchange.sendResponseHeaders(200, CONTENT.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(CONTENT);
      }
    });
    server.createContext("/missing.mp4", exchange -> {
      exchange.sendResponseHeaders(404, -1);
      exchange.close();
    });
    server.start();
    baseUrl = "http://localhost:" + server.getAddress().getPort();
  }

  @AfterEach
  public void stopServer() {
    server.stop(0);
  }

  @Test
  public void testProgressIsReported() throws Exception {
    TableAsset asset = new TableAsset();
    asset.setName("asset.mp4");
    asset.setUrl(baseUrl + "/asset.mp4");

    List<long[]> events = new ArrayList<>();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    new PopperAssetAdapter().writeAsset(out, asset, -1, -1, (written, total) -> events.add(new long[]{written, total}));

    assertArrayEquals(CONTENT, out.toByteArray());
    assertFalse(events.isEmpty());
    assertArrayEquals(new long[]{0, CONTENT.length}, events.getFirst());
    assertArrayEquals(new long[]{CONTENT.length, CONTENT.length}, events.getLast());
    for (int i = 1; i < events.size(); i++) {
      assertTrue(events.get(i)[0] >= events.get(i - 1)[0], "progress must not go backwards");
    }
  }

  @Test
  public void testRangeWithoutServerSupportIsSkipped() throws Exception {
    TableAsset asset = new TableAsset();
    asset.setName("asset.mp4");
    asset.setUrl(baseUrl + "/asset.mp4");

    List<long[]> events = new ArrayList<>();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    new PopperAssetAdapter().writeAsset(out, asset, 1000, 500, (written, total) -> events.add(new long[]{written, total}));

    assertArrayEquals(Arrays.copyOfRange(CONTENT, 1000, 1500), out.toByteArray());
    assertArrayEquals(new long[]{500, 500}, events.getLast());
  }

  @Test
  public void testHttpErrorFails() {
    TableAsset asset = new TableAsset();
    asset.setName("missing.mp4");
    asset.setUrl(baseUrl + "/missing.mp4");

    assertThrows(IOException.class, () -> new PopperAssetAdapter().writeAsset(new ByteArrayOutputStream(), asset, -1, -1));
  }
}
