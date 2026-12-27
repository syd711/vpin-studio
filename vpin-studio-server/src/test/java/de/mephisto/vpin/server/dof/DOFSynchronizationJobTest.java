package de.mephisto.vpin.server.dof;

import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.restclient.dof.DOFSettings;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.server.util.ServerMessages;
import net.sf.sevenzipjbinding.SevenZip;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

public class DOFSynchronizationJobTest {
  private static final String API_KEY = "secret-key";

  @TempDir
  private Path folder;

  private Path ini;
  private DOFSettings settings;

  @BeforeAll
  static void initSevenZip() throws Exception {
    // the default folder may be locked by another process, the server uses its own folder too
    if (!SevenZip.isInitializedSuccessfully()) {
      SevenZip.initSevenZipFromPlatformJAR(Files.createTempDirectory("sevenzip").toFile());
    }
  }

  @BeforeEach
  void setUp() throws Exception {
    ini = Files.createDirectories(folder.resolve("Config")).resolve("directoutputconfig51.ini");
    Files.writeString(ini, "old config");
    settings = new DOFSettings();
    settings.setApiKey(API_KEY);
    settings.setInstallationPath(folder.toString());
  }

  @Test
  void replacesConfig() throws Exception {
    assertTrue(ini.toFile().setLastModified(0));
    JobDescriptor result = run(200, "application/zip", zip("directoutputconfig51.ini", "new"));

    assertNull(result.getError());
    assertEquals(1, result.getProgress());
    assertEquals("new", Files.readString(ini));
    // the interval check depends on the file date
    assertTrue(ini.toFile().lastModified() > System.currentTimeMillis() - 60_000);
  }

  @Test
  void invalidApiKeyIsReportedWithoutLeakingIt() throws Exception {
    JobDescriptor result = run(401, "text/html", "Unauthorized".getBytes(StandardCharsets.UTF_8));
    assertFailed(result);
    assertEquals(ServerMessages.get("dof.sync.error.invalid_api_key", Locale.ENGLISH), result.getError());
  }

  @Test
  void keepsConfigIfServerAnswersWithHtml() throws Exception {
    assertFailed(run(200, "text/html", "<html><body>Maintenance</body></html>".getBytes(StandardCharsets.UTF_8)));
  }

  @Test
  void keepsConfigIfArchiveIsBroken() throws Exception {
    assertFailed(run(200, "application/zip", "no archive".getBytes(StandardCharsets.UTF_8)));
  }

  @Test
  void keepsConfigIfArchiveHasNoConfig() throws Exception {
    JobDescriptor result = run(200, "application/zip", zip("readme.txt", "hello"));
    assertFailed(result);
    assertEquals(ServerMessages.get("dof.sync.error.extract_failed", Locale.ENGLISH), result.getError());
  }

  @Test
  void masksApiKeyInExceptions() throws Exception {
    JobDescriptor result = new JobDescriptor();
    new DOFSynchronizationJob(settings) {
      @Override
      protected int download(String downloadUrl, File targetFile) throws Exception {
        throw new IOException("Failed: " + downloadUrl);
      }
    }.execute(result);
    assertFailed(result);
  }

  @Test
  void failsWithoutInstallationFolder() {
    settings.setInstallationPath("");
    JobDescriptor result = new JobDescriptor();
    new DOFSynchronizationJob(settings).execute(result);
    assertNotNull(result.getError());
  }

  @Test
  void copiesConfigToVpxFolders() throws Exception {
    Path vpxBase = Files.createDirectories(folder.resolve("VPinballX/10.9"));
    Path vpxConfig = vpxBase.resolve("directoutputconfig");
    JobDescriptor result = run(List.of(vpxConfig.toFile()), 200, "application/zip", zip("directoutputconfig51.ini", "new"));

    assertNull(result.getError());
    assertEquals("new", Files.readString(ini));
    assertEquals("new", Files.readString(vpxConfig.resolve("directoutputconfig51.ini")));
  }

  @Test
  void createsMissingConfigFolder() throws Exception {
    Path installation = Files.createDirectories(folder.resolve("DirectOutput"));
    settings.setInstallationPath(installation.toString());
    assertNotNull(run(200, "application/zip", zip("directoutputconfig51.ini", "new")).getError());

    Files.createDirectories(installation.resolve("x64"));
    Files.createFile(installation.resolve("x64/DirectOutputComObject.dll"));
    JobDescriptor result = run(200, "application/zip", zip("directoutputconfig51.ini", "new"));

    assertNull(result.getError());
    assertEquals("new", Files.readString(installation.resolve("Config/directoutputconfig51.ini")));
  }

  @Test
  void syncsVpxFoldersWithoutDofInstallation() throws Exception {
    settings.setInstallationPath("");
    Path vpxConfig = Files.createDirectories(folder.resolve("VPinballX/10.9/directoutputconfig"));
    JobDescriptor result = run(List.of(vpxConfig.toFile()), 200, "application/zip", zip("directoutputconfig51.ini", "new"));

    assertNull(result.getError());
    assertEquals("new", Files.readString(vpxConfig.resolve("directoutputconfig51.ini")));
  }

  @Test
  void reportsFailedVpxFolderButKeepsInstallationConfig() throws Exception {
    // a file where the folder should be
    Path blocked = Files.writeString(folder.resolve("directoutputconfig"), "file");
    JobDescriptor result = run(List.of(blocked.toFile()), 200, "application/zip", zip("directoutputconfig51.ini", "new"));

    assertNotNull(result.getError());
    assertTrue(result.getError().contains(blocked.toString()), result.getError());
    assertEquals("new", Files.readString(ini));
  }

  private void assertFailed(JobDescriptor result) throws IOException {
    assertNotNull(result.getError());
    assertFalse(result.getError().contains(API_KEY), result.getError());
    assertEquals("old config", Files.readString(ini));
  }

  private JobDescriptor run(int status, String contentType, byte[] body) throws Exception {
    return run(List.of(), status, contentType, body);
  }

  private JobDescriptor run(List<File> vpxConfigFolders, int status, String contentType, byte[] body) throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      exchange.getResponseHeaders().add("Content-Type", contentType);
      exchange.sendResponseHeaders(status, body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();
    try {
      JobDescriptor result = new JobDescriptor();
      new DOFSynchronizationJob(settings, vpxConfigFolders) {
        @Override
        protected int download(String downloadUrl, File targetFile) throws Exception {
          return super.download("http://127.0.0.1:" + server.getAddress().getPort() + "/api.php?apikey=" + API_KEY, targetFile);
        }
      }.execute(result);
      return result;
    }
    finally {
      server.stop(0);
    }
  }

  private static byte[] zip(String name, String content) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry(name));
      zip.write(content.getBytes(StandardCharsets.UTF_8));
    }
    return out.toByteArray();
  }
}
