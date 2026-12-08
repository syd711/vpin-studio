package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.games.EmulatorCrash;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class VPXCrashReportTest {

  private static List<String> sample() throws Exception {
    return Files.readAllLines(Path.of(VPXCrashReportTest.class.getResource("/vpx/crash.txt").toURI()), StandardCharsets.UTF_8);
  }

  @Test
  public void parsesPluginCrash() throws Exception {
    EmulatorCrash crash = VPXCrashReport.parse(sample(), "VPinballX_BGFX64.exe");
    assertThat(crash.getVersion()).startsWith("v10.9.0 Beta");
    assertThat(crash.getReason()).isEqualTo("0xC0000005 - EXCEPTION_ACCESS_VIOLATION");
    //the top frame is VPX itself, the culprit is the plugin below it
    assertThat(crash.getModule()).isEqualTo("plugin-score-server64.dll");
    assertThat(crash.getFunction()).isEqualTo("ScoreServerPluginLoad");
  }

  @Test
  public void noCulpritWhenOnlyVpxAndWindowsFrames() {
    List<String> lines = List.of("Crash report VPX - v10.8.1", "Reason: 0xC0000005 - EXCEPTION_ACCESS_VIOLATION at 0033:01", "",
        "Call stack", "==========",
        "0000000140132666 VPinballX64.exe Player::Player + 0x16 player.cpp(1)",
        "00007FFB9534DDA7 KERNEL32.DLL BaseThreadInitThunk + 0x17 (0x00000000)",
        "", "Environment", "===========", "Date/time: 8/12/2026, 17:10:08:239");
    EmulatorCrash crash = VPXCrashReport.parse(lines, "VPinballX64.exe");
    assertThat(crash.getModule()).isNull();
    assertThat(crash.getReason()).isEqualTo("0xC0000005 - EXCEPTION_ACCESS_VIOLATION");
  }

  @Test
  public void ignoresReportsOlderThanTheLaunch(@TempDir File dir) throws Exception {
    File exe = new File(dir, "VPinballX64.exe");
    File report = new File(dir, VPXCrashReport.CRASH_FILE);
    Files.write(report.toPath(), sample());

    long now = System.currentTimeMillis();
    report.setLastModified(now - 60_000);
    assertThat(VPXCrashReport.read(exe, now)).isNull();

    report.setLastModified(now);
    EmulatorCrash crash = VPXCrashReport.read(exe, now);
    assertThat(crash).isNotNull();
    assertThat(crash.getCrashReport()).isEqualTo(report.getAbsolutePath());
  }

  @Test
  public void crashExitCodes() {
    assertThat(VPXCrashReport.isCrashExitCode(0xC0000005)).isTrue();
    assertThat(VPXCrashReport.isCrashExitCode(0xC0000409)).isTrue();
    assertThat(VPXCrashReport.isCrashExitCode(0)).isFalse();
    assertThat(VPXCrashReport.isCrashExitCode(1)).isFalse();
  }
}
