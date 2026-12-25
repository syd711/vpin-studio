package de.mephisto.vpin.server.recorder;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxStartupLogTest {
  private static final long LAUNCHED = LocalDateTime.of(2026, 12, 25, 10, 15, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

  @TempDir
  Path tempDir;

  private Path log;
  private VpxStartupLog startupLog;

  @BeforeEach
  void setUp() {
    log = tempDir.resolve("vpinball.log");
    startupLog = new VpxStartupLog(List.of(new File("does/not/exist/vpinball.log"), log.toFile()), LAUNCHED);
  }

  private void append(String text) throws IOException {
    Files.writeString(log, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }

  @Test
  void loadedAfterStartupDone() throws IOException {
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.noLog);
    append("2026-12-25 10:15:01.000 INFO  [1234] [VPApp::InitInstance@354] Starting VPX - 10.9.0\r\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loading);
    // the line is not complete yet
    append("2026-12-25 10:15:30.123 INFO  [1234] [Player::Player@473] Startup");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loading);
    append(" done\r\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loaded);
  }

  @Test
  void ignoresThePreviousTable() throws IOException {
    append("2026-12-25 10:10:30.123 INFO  [1234] [Player::Player@473] Startup done\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.noLog);

    // VPX clears the log on the start
    Files.writeString(log, "2026-12-25 10:15:01.000 INFO  [1] [a@1] Start\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loading);
    append("2026-12-25 10:15:09.000 INFO  [1] [Player::Player@473] Startup done\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loaded);
  }
}
