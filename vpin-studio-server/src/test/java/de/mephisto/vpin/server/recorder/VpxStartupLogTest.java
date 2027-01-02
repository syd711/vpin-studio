package de.mephisto.vpin.server.recorder;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxStartupLogTest {
  private static final String PREVIOUS_TABLE = """
      2026-12-25 10:10:01.000 INFO  [1234] [VPApp::InitInstance@354] Starting VPX - 10.9.0
      2026-12-25 10:10:30.123 INFO  [1234] [Player::Player@473] Startup done
      """;

  @TempDir
  Path tempDir;

  private Path log;

  @BeforeEach
  void setUp() {
    log = tempDir.resolve("vpinball.log");
  }

  private VpxStartupLog launch() {
    return new VpxStartupLog(List.of(new File("does/not/exist/vpinball.log"), log.toFile()));
  }

  private void append(String text) throws IOException {
    Files.writeString(log, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }

  @Test
  void loadedAfterStartupDone() throws IOException {
    VpxStartupLog startupLog = launch();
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
    append(PREVIOUS_TABLE);
    VpxStartupLog startupLog = launch();
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.noLog);

    // VPX clears the log on the start
    Files.writeString(log, "2026-12-25 10:15:01.000 INFO  [1] [a@1] Start\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loading);
    append("2026-12-25 10:15:09.000 INFO  [1] [Player::Player@473] Startup done\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loaded);
  }

  @Test
  void ignoresThePreviousTableIfTheClockWasSetBack() throws IOException {
    append(PREVIOUS_TABLE);
    VpxStartupLog startupLog = launch();
    append("2026-12-25 09:15:01.000 INFO  [1] [VPApp::InitInstance@354] Starting VPX - 10.9.0\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loading);
    append("2026-12-25 09:15:13.000 INFO  [1] [Player::Player@473] Startup done\n");
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loaded);
  }

  @Test
  void readsAClearedLogThatIsAlreadyLongerThanTheOldOne() throws IOException {
    append(PREVIOUS_TABLE);
    VpxStartupLog startupLog = launch();
    Files.writeString(log, "2026-12-25 10:15:01.000 INFO  [1] [Player::Player@473] Startup done\n"
        + "2026-12-25 10:15:02.000 INFO  [1] [a@1] Running\n".repeat(10));
    assertThat(startupLog.read()).isEqualTo(VpxStartupLog.State.loaded);
  }
}
