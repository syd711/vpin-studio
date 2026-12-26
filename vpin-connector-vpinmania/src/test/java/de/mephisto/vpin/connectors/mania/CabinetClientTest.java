package de.mephisto.vpin.connectors.mania;

import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs against a local stub server, VPin Mania is not needed.
 */
public class CabinetClientTest {
  private final AtomicReference<String> remote = new AtomicReference<>();
  private final AtomicReference<String> posted = new AtomicReference<>();
  private HttpServer server;
  private CabinetClient client;

  @BeforeEach
  void setUp() throws Exception {
    remote.set(json("Name", true));
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      if ("POST".equals(exchange.getRequestMethod())) {
        posted.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      }
      if ("DELETE".equals(exchange.getRequestMethod())) {
        remote.set("");
      }
      byte[] body = remote.get().getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, body.length == 0 ? -1 : body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();
    client = new VPinManiaClient("http://localhost:" + server.getAddress().getPort() + "/", "token").getCabinetClient();
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
  }

  private static String json(String name, boolean searchable) {
    return "{\"id\":1,\"uuid\":\"uuid\",\"displayName\":\"" + name + "\",\"status\":null,\"settings\":{\"searchable\":" + searchable + ",\"installedTables\":[]}}";
  }

  @Test
  void modify_keepsChangesOfOtherClients() throws Exception {
    client.getDefaultCabinetCached("uuid");
    //changed by the website or the other Studio process
    remote.set(json("New Name", false));

    client.modifyDefaultCabinet(cabinet -> {
      cabinet.setStatus(null);
      return true;
    });

    assertTrue(posted.get().contains("\"displayName\":\"New Name\""), posted.get());
    assertTrue(posted.get().contains("\"searchable\":false"), posted.get());
  }

  @Test
  void modify_sendsNothingWithoutChange() throws Exception {
    client.getDefaultCabinetCached("uuid");
    client.modifyDefaultCabinet(cabinet -> false);
    assertNull(posted.get());
  }

  @Test
  void cachedCabinet_survivesNetworkProblems() {
    client.getDefaultCabinetCached("uuid");
    server.stop(0);

    Cabinet cabinet = client.getDefaultCabinetCached("uuid");
    assertNotNull(cabinet);
    assertSame(cabinet, client.getDefaultCabinetCached());
    assertThrows(ResourceAccessException.class, () -> client.deleteCabinet("uuid"));
    assertNotNull(client.getDefaultCabinetCached());
    assertNull(client.getDefaultCabinetCached("other"));
  }

  @Test
  void deletedCabinet_isRemovedFromCache() {
    client.getDefaultCabinetCached("uuid");
    assertTrue(client.deleteCabinet("uuid"));
    assertNull(client.getDefaultCabinetCached());
    //already deleted
    assertTrue(client.deleteCabinet("uuid"));
  }
}
