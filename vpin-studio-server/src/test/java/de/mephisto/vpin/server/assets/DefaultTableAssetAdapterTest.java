package de.mephisto.vpin.server.assets;

import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DefaultTableAssetAdapterTest {

  private static final int SIZE = 100_000;

  private HttpServer server;
  private String baseUrl;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/asset.png", exchange -> {
      exchange.sendResponseHeaders(200, SIZE);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(new byte[SIZE]);
      }
    });
    server.createContext("/missing.png", exchange -> {
      exchange.sendResponseHeaders(404, -1);
      exchange.close();
    });
    server.start();
    baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  @Test
  void writeAsset_reportsProgressFromContentLength() throws Exception {
    SuperHacTableAssetAdapter adapter = new SuperHacTableAssetAdapter(new TableAssetSource());
    TableAsset asset = new TableAsset();
    asset.setUrl(baseUrl + "/asset.png");
    asset.setLength(-1);

    List<long[]> updates = new ArrayList<>();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    adapter.writeAsset(out, asset, -1, -1, (written, total) -> updates.add(new long[]{written, total}));

    assertEquals(SIZE, out.size());
    assertFalse(updates.isEmpty());
    assertTrue(updates.stream().allMatch(u -> u[1] == SIZE), "the total must be the Content-Length");
    assertEquals(SIZE, updates.getLast()[0]);
  }

  @Test
  void writeAsset_httpError_throws() {
    SuperHacTableAssetAdapter adapter = new SuperHacTableAssetAdapter(new TableAssetSource());
    TableAsset asset = new TableAsset();
    asset.setUrl(baseUrl + "/missing.png");

    assertThrows(IOException.class, () -> adapter.writeAsset(new ByteArrayOutputStream(), asset, -1, -1, null));
  }
}
