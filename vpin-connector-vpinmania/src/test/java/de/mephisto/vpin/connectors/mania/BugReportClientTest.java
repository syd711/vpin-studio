package de.mephisto.vpin.connectors.mania;

import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.connectors.mania.model.BugReport;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

public class BugReportClientTest {

  /**
   * The live server loses the body of chunked requests ("Invalid report"), so the length must be known.
   */
  @Test
  public void testSubmitSendsContentLength() throws Exception {
    AtomicReference<String> contentLength = new AtomicReference<>();
    AtomicReference<String> body = new AtomicReference<>();
    HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/api/bugreports", exchange -> {
      contentLength.set(exchange.getRequestHeaders().getFirst("Content-Length"));
      body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      byte[] response = "{\"number\":\"BR-12\"}".getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, response.length);
      exchange.getResponseBody().write(response);
      exchange.close();
    });
    server.start();
    File file = File.createTempFile("bug-report", ".zip");
    try {
      Files.writeString(file.toPath(), "zip content");
      BugReport report = new BugReport();
      report.setTitle("Tür");
      String host = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + "/";
      assertEquals("BR-12", new VPinManiaClient(host, null).getBugReportClient().submit(report, file));
      assertEquals(String.valueOf(body.get().getBytes(StandardCharsets.UTF_8).length), contentLength.get());
      assertTrue(body.get().contains("Tür"));
      assertTrue(body.get().contains("zip content"));
    }
    finally {
      server.stop(0);
      Files.deleteIfExists(file.toPath());
    }
  }

  /**
   * The live server closes idle connections after 5 seconds, so the upload must not reuse the one of the status request.
   */
  @Test
  public void testSubmitUsesNewConnection() throws Exception {
    AtomicReference<InetSocketAddress> statusConnection = new AtomicReference<>();
    AtomicReference<InetSocketAddress> uploadConnection = new AtomicReference<>();
    HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/api/bugreports", exchange -> {
      boolean status = exchange.getRequestURI().getPath().endsWith("/status");
      (status ? statusConnection : uploadConnection).set(exchange.getRemoteAddress());
      exchange.getRequestBody().readAllBytes();
      byte[] response = (status ? "{\"enabled\":true,\"maxFileSize\":1000}" : "{\"number\":\"BR-12\"}").getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, response.length);
      exchange.getResponseBody().write(response);
      exchange.close();
    });
    server.start();
    File file = File.createTempFile("bug-report", ".zip");
    try {
      Files.writeString(file.toPath(), "zip content");
      String host = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + "/";
      BugReportClient client = new VPinManiaClient(host, null).getBugReportClient();
      assertTrue(client.getStatus().isEnabled());
      assertEquals("BR-12", client.submit(new BugReport(), file));
      assertNotNull(statusConnection.get());
      assertNotEquals(statusConnection.get(), uploadConnection.get());
    }
    finally {
      server.stop(0);
      Files.deleteIfExists(file.toPath());
    }
  }
}
