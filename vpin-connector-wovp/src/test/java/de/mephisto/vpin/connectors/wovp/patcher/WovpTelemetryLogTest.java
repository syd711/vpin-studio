package de.mephisto.vpin.connectors.wovp.patcher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

public class WovpTelemetryLogTest {
  private static final Instant STARTED = Instant.parse("2026-12-04T12:00:00Z");

  @TempDir
  Path folder;

  private File log(String name, int secondsAfterStart) throws IOException {
    File file = Files.writeString(folder.resolve(name), "V09WUC1MT0ctVjE=").toFile();
    assertTrue(file.setLastModified(STARTED.plusSeconds(secondsAfterStart).toEpochMilli()));
    return file;
  }

  @Test
  public void findsLatestLogOfTheActiveGame() throws IOException {
    log("WoVP_bdk_294_20261204_115000.log", -10);
    log("WoVP_bdk_294_20261204_120010.log", 20);
    File expected = log("WoVP_bdk_294_20261204_120100.log", 90);
    log("other.log", 100);

    assertEquals(expected, WovpTelemetryLog.find(folder.toFile(), STARTED));
  }

  @Test
  public void ignoresLogsOfPreviousGames() throws IOException {
    log("WoVP_bdk_294_20261204_115000.log", -10);

    assertNull(WovpTelemetryLog.find(folder.toFile(), STARTED));
  }

  @Test
  public void missingFolder() {
    assertNull(WovpTelemetryLog.find(folder.resolve("missing").toFile(), STARTED));
  }
}
