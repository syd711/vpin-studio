package de.mephisto.vpin.ui.support;

import de.mephisto.vpin.connectors.mania.model.BugReport;
import de.mephisto.vpin.restclient.util.LogRedactor;
import de.mephisto.vpin.restclient.util.SupportArchive;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

public class BugReportArchiverTest {
  @TempDir
  private Path folder;

  private File logs;
  private File target;
  private File serverFiles;
  private final BugReport report = new BugReport();

  @BeforeEach
  public void setUp() throws IOException {
    logs = Files.createDirectory(folder.resolve("logs")).toFile();
    target = folder.resolve("report.zip").toFile();
    serverFiles = folder.resolve("server.zip").toFile();
    Files.writeString(new File(logs, "vpin-studio-ui.log").toPath(), "Tür in C:\\Users\\joe\\x.ini\n");
    Files.writeString(new File(logs, "vpin-studio-server.log").toPath(), "local copy\n");
    try (SupportArchive archive = new SupportArchive(new FileOutputStream(serverFiles), new LogRedactor(List.of()))) {
      archive.addText("context.json", "{}");
      archive.addText("vpin-studio-server.log", "server\n");
    }
    report.setTitle("Title");
    report.setContact("joe#1234");
  }

  @Test
  public void testRemoteClient() throws IOException {
    BugReportArchiver.create(target, report, serverFiles, null, logs, false, Long.MAX_VALUE);
    Map<String, String> files = read();
    assertEquals(Set.of("report.json", "client/context.json", "server/context.json", "server/vpin-studio-server.log",
        "client/vpin-studio-ui.log", "client/vpin-studio-server.log"), files.keySet());
    assertEquals("Tür in C:\\Users\\***\\x.ini\n", files.get("client/vpin-studio-ui.log"));
    assertTrue(files.get("report.json").contains("Title"));
    assertFalse(files.get("report.json").contains("joe#1234"));
  }

  @Test
  public void testSharedLogsAreAddedOnce() throws IOException {
    BugReportArchiver.create(target, report, serverFiles, null, logs, true, Long.MAX_VALUE);
    assertFalse(read().containsKey("client/vpin-studio-server.log"));
    assertTrue(read().containsKey("client/vpin-studio-ui.log"));
  }

  @Test
  public void testServerNotAvailable() throws IOException {
    BugReportArchiver.create(target, report, null, "Connection refused", logs, false, Long.MAX_VALUE);
    assertEquals("Connection refused\n", read().get("server/error.txt"));
  }

  @Test
  public void testLogsAreShortened() throws IOException {
    Random random = new Random(1);
    StringBuilder log = new StringBuilder();
    for (int i = 0; i < 40_000; i++) {
      log.append(Long.toString(random.nextLong(), 36)).append(" ").append(Long.toString(random.nextLong(), 36)).append('\n');
    }
    Files.writeString(new File(logs, "vpin-studio-ui.log").toPath(), log + "last line\n");
    BugReportArchiver.create(target, report, serverFiles, null, logs, false, 300_000);
    assertTrue(target.length() <= 300_000);
    String shortened = read().get("client/vpin-studio-ui.log");
    assertTrue(shortened.startsWith("[… shortened"));
    assertTrue(shortened.endsWith("last line\n"));
    assertThrows(IOException.class, () -> BugReportArchiver.create(target, report, serverFiles, null, logs, false, 100));
  }

  private Map<String, String> read() throws IOException {
    Map<String, String> result = new HashMap<>();
    try (ZipFile zip = new ZipFile(target)) {
      for (ZipEntry entry : Collections.list(zip.entries())) {
        result.put(entry.getName(), new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    return result;
  }
}
