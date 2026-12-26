package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class VpxFirstStartServiceTest {

  @TempDir
  Path tempDir;

  private final VpxSettingsService settingsService = mock(VpxSettingsService.class);
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final CountDownLatch closed = new CountDownLatch(1);

  private volatile List<String> command;
  private Callable<Integer> process = () -> {
    closed.await();
    return 0;
  };

  private final VpxFirstStartService service = new VpxFirstStartService(settingsService) {
    @Override
    int execute(List<String> cmd, File folder) throws Exception {
      command = cmd;
      return process.call();
    }
  };

  private File exe;

  @BeforeEach
  void setUp() throws Exception {
    exe = Files.createFile(tempDir.resolve("VPinballX_BGFX64.exe")).toFile();
    when(emulator.getId()).thenReturn(1);
    when(emulator.getName()).thenReturn("VPX 10.9");
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    when(emulator.getExe()).thenReturn(exe);
    when(settingsService.getLaunchOptions(emulator)).thenReturn(VpxLaunchOptions.NONE);
  }

  @AfterEach
  void tearDown() {
    closed.countDown();
  }

  @Test
  void required_onlyForVpx109WithoutItsOwnIni() {
    assertThat(service.getStatus(emulator).isRequired()).isTrue();

    when(settingsService.isIniCreated(emulator)).thenReturn(true);
    assertThat(service.getStatus(emulator).isRequired()).isFalse();

    when(settingsService.isIniCreated(emulator)).thenReturn(false);
    when(emulator.getEmulatorVersion()).thenReturn("10.8.1.3788");
    assertThat(service.getStatus(emulator).isRequired()).isFalse();
  }

  @Test
  void start_runsUntilVpxIsClosed() throws Exception {
    File pref = tempDir.resolve("Settings").toFile();
    when(settingsService.getLaunchOptions(emulator)).thenReturn(new VpxLaunchOptions(pref, null));

    assertThat(service.start(emulator).isRunning()).isTrue();
    // no command, otherwise the setup wizard is not shown
    assertThat(command).containsExactly(exe.getAbsolutePath(), "-PrefPath", pref.getAbsolutePath());
    assertThatThrownBy(() -> service.start(emulator)).isInstanceOf(IllegalStateException.class).hasMessageContaining("already running");

    closed.countDown();
    for (int i = 0; i < 100 && service.getStatus(emulator).isRunning(); i++) {
      Thread.sleep(20);
    }
    assertThat(service.getStatus(emulator).isRunning()).isFalse();
  }

  @Test
  void start_reportsFailures() {
    process = () -> {
      throw new IOException("access denied");
    };
    assertThatThrownBy(() -> service.start(emulator)).isInstanceOf(IllegalStateException.class).hasMessageContaining("access denied");
    process = () -> -1;
    assertThatThrownBy(() -> service.start(emulator)).isInstanceOf(IllegalStateException.class).hasMessageContaining("-1");
    assertThat(service.getStatus(emulator).isRunning()).isFalse();

    command = null;
    when(emulator.getExe()).thenReturn(new File(exe.getParentFile(), "missing.exe"));
    assertThatThrownBy(() -> service.start(emulator)).isInstanceOf(IllegalStateException.class).hasMessageContaining("missing.exe");
    when(emulator.getExe()).thenReturn(exe);
    when(settingsService.isVpxRunning()).thenReturn(true);
    assertThatThrownBy(() -> service.start(emulator)).isInstanceOf(IllegalStateException.class).hasMessageContaining("already running");
    assertThat(command).isNull();
  }
}
