package de.mephisto.vpin.server.dof;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

public class DOFServiceTest {

  @TempDir
  private Path folder;

  @Test
  void syncIsDueOnlyAfterTheInterval() throws Exception {
    File mappings = Files.createFile(folder.resolve("tablemappings.xml")).toFile();
    Instant written = Instant.parse("2026-12-04T20:00:00Z");
    assertTrue(mappings.setLastModified(written.toEpochMilli()));

    assertFalse(DOFService.isSyncDue(mappings, 7, written.plus(Duration.ofHours(2))));
    assertFalse(DOFService.isSyncDue(mappings, 7, written.plus(Duration.ofDays(6))));
    // 30 days later, but at an earlier time of the day
    assertTrue(DOFService.isSyncDue(mappings, 7, written.plus(Duration.ofDays(30)).minus(Duration.ofHours(5))));
  }

  @Test
  void syncIsDueWithoutConfig() {
    assertTrue(DOFService.isSyncDue(folder.resolve("missing.xml").toFile(), 7, Instant.now()));
  }

  @Test
  void detectsInstallationLayout() throws Exception {
    assertFalse(DOFService.isMultiPlatformInstallation(folder.toFile()));

    Files.createDirectories(folder.resolve("x64"));
    Files.createFile(folder.resolve("x64/DirectOutputComObject.dll"));
    assertTrue(DOFService.isMultiPlatformInstallation(folder.toFile()));

    Files.createFile(folder.resolve("DirectOutputComObject.dll"));
    assertFalse(DOFService.isMultiPlatformInstallation(folder.toFile()));
  }
}
