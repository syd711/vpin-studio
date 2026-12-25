package de.mephisto.vpin.server.achievements.scoreserver;

import de.mephisto.vpin.restclient.achievements.VpxPluginStatus;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A plugin the user disabled in VPX is only enabled again by an explicit installation.
 */
@EnabledOnOs(OS.WINDOWS)
public class VpxPluginInstallerUserDisabledTest {
  private static final String TAG = "vpx-plugins-10.9.0-01908a0-r11";

  @TempDir
  File tmp;

  private File ini;
  private GameEmulator emulator;
  private EmulatorService emulatorService;
  private boolean vpxRunning;
  private VpxPluginInstaller installer;

  @BeforeEach
  public void setUp() throws Exception {
    File vpxFolder = new File(tmp, "vpx");
    write(new File(vpxFolder, "VPinballX_BGFX64.exe"), "");
    write(new File(vpxFolder, "plugins/pinmame/plugin-pinmame64.dll"), "official");
    ini = new File(tmp, "appdata/VPinballX/10.9/VPinballX.ini");
    write(ini, "[Player]\nBallTrail = 1\n");

    // the package is cached, GitHub is offline
    File cache = new File(tmp, "vpx-plugins/" + TAG);
    File server = new File(cache, "score-server/plugin-score-server64.dll");
    File pinmame = new File(cache, "pinmame/plugin-pinmame64.dll");
    write(server, "score-server");
    write(pinmame, "patched");
    write(new File(cache, "manifest.json"), "{\"tag\":\"" + TAG + "\",\"vpx_version\":\"10.9.0\",\"vpx_build\":\"7328\",\"files\":{"
        + "\"score-server/plugin-score-server64.dll\":\"" + VpxPluginInstaller.sha256(server) + "\","
        + "\"pinmame/plugin-pinmame64.dll\":\"" + VpxPluginInstaller.sha256(pinmame) + "\"}}");
    write(new File(tmp, "vpx-plugins/state.json"), "{\"cache\":\"" + cache.getAbsolutePath().replace("\\", "\\\\") + "\"}");

    emulator = mock(GameEmulator.class);
    when(emulator.getInstallationFolder()).thenReturn(vpxFolder);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7328");
    emulatorService = mock(EmulatorService.class);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    installer = installer();
  }

  @Test
  public void periodicCheckKeepsADisabledPlugin() throws Exception {
    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);
    assertThat(isEnabled()).isTrue();

    VpxIni.setPluginEnabled(ini, VpxPluginInstaller.SCORE_SERVER_ID, false);

    VpxPluginStatus status = installer.ensure();
    assertThat(status.state).isEqualTo(VpxPluginStatus.DISABLED_IN_VPX);
    assertThat(status.ready).isFalse();
    assertThat(status.installedTag).isEqualTo(TAG);
    assertThat(isEnabled()).isFalse();
    // server restart
    assertThat(installer().ensure(true, false).state).isEqualTo(VpxPluginStatus.DISABLED_IN_VPX);
    assertThat(isEnabled()).isFalse();
  }

  @Test
  public void keepsADisabledPinmamePlugin() throws Exception {
    installer.ensure();
    VpxIni.setPluginEnabled(ini, VpxPluginInstaller.PINMAME_ID, false);

    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.DISABLED_IN_VPX);
    assertThat(VpxIni.isPluginEnabled(ini, VpxPluginInstaller.PINMAME_ID)).isFalse();
  }

  /**
   * VPX writes an empty value for a setting that is reset to its default, which is on for PinMAME in VPX 10.9.
   */
  @Test
  public void emptyPinmameValueIsEnabled() throws Exception {
    installer.ensure();
    write(ini, "[Plugin.ScoreServer]\nEnable = 1\n[Plugin.PinMAME]\nEnable = \n");
    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);

    write(ini, "[Plugin.ScoreServer]\nEnable = \n[Plugin.PinMAME]\nEnable = \n");
    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.DISABLED_IN_VPX);
  }

  /**
   * A newer VPX is installed next to the old one.
   */
  @Test
  public void movesThePluginsToTheNewestInstallation() throws Exception {
    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);
    File oldFolder = emulator.getInstallationFolder();
    File newFolder = new File(tmp, "vpx-new");
    write(new File(newFolder, "VPinballX_BGFX64.exe"), "");
    write(new File(newFolder, "plugins/pinmame/plugin-pinmame64.dll"), "official new");
    GameEmulator newEmulator = mock(GameEmulator.class);
    when(newEmulator.getInstallationFolder()).thenReturn(newFolder);
    when(newEmulator.getEmulatorVersion()).thenReturn("10.9.0.7468");
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator, newEmulator));

    VpxPluginStatus status = installer.ensure();

    assertThat(status.state).isEqualTo(VpxPluginStatus.READY);
    assertThat(status.vpxFolder).isEqualTo(newFolder.getAbsolutePath());
    assertThat(isEnabled()).isTrue();
    assertThat(new File(newFolder, "plugins/pinmame/plugin-pinmame64.dll")).hasContent("patched");
    assertThat(new File(oldFolder, "plugins/pinmame/plugin-pinmame64.dll")).hasContent("official");
    assertThat(new File(oldFolder, "plugins/score-server")).doesNotExist();
    assertThat(installer.isInstalledFor(newEmulator)).isTrue();
    assertThat(installer.isInstalledFor(emulator)).isFalse();
    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);

    installer.uninstall(true);
    assertThat(new File(newFolder, "plugins/pinmame/plugin-pinmame64.dll")).hasContent("official new");
  }

  @Test
  public void explicitInstallationEnablesThePluginAgain() throws Exception {
    installer.ensure();
    VpxIni.setPluginEnabled(ini, VpxPluginInstaller.SCORE_SERVER_ID, false);
    installer.ensure();

    assertThat(installer.ensure(true, true).state).isEqualTo(VpxPluginStatus.READY);
    assertThat(isEnabled()).isTrue();
    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);
  }

  @Test
  public void explicitInstallationWhileVpxIsRunningIsMadeUpLater() throws Exception {
    installer.ensure();
    VpxIni.setPluginEnabled(ini, VpxPluginInstaller.SCORE_SERVER_ID, false);
    installer.ensure();

    vpxRunning = true;
    assertThat(installer.ensure(true, true).state).isEqualTo(VpxPluginStatus.BUSY);
    assertThat(isEnabled()).isFalse();

    vpxRunning = false;
    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);
    assertThat(isEnabled()).isTrue();
  }

  @Test
  public void enablingInVpxResumesTheLiveTracking() throws Exception {
    installer.ensure();
    VpxIni.setPluginEnabled(ini, VpxPluginInstaller.SCORE_SERVER_ID, false);
    installer.ensure();
    VpxIni.setPluginEnabled(ini, VpxPluginInstaller.SCORE_SERVER_ID, true);

    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);
  }

  @Test
  public void pluginDisabledByTheStudioIsEnabledAgain() throws Exception {
    installer.ensure();
    installer.uninstall();
    assertThat(isEnabled()).isFalse();

    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.READY);
    assertThat(isEnabled()).isTrue();
  }

  @Test
  public void uninstallKeepsTheChoiceOfTheUser() throws Exception {
    installer.ensure();
    VpxIni.setPluginEnabled(ini, VpxPluginInstaller.SCORE_SERVER_ID, false);
    // e.g. the rollback after a VPX update, before the periodic check noticed the disabled plugin
    installer.uninstall();

    assertThat(installer.ensure().state).isEqualTo(VpxPluginStatus.DISABLED_IN_VPX);
    assertThat(isEnabled()).isFalse();
  }

  private boolean isEnabled() throws IOException {
    return VpxIni.isPluginEnabled(ini, VpxPluginInstaller.SCORE_SERVER_ID);
  }

  private VpxPluginInstaller installer() {
    VpxPluginInstaller result = new VpxPluginInstaller() {
      @Override
      public File getFolder() {
        return new File(tmp, "vpx-plugins");
      }

      @Override
      boolean isRunning() {
        return vpxRunning;
      }

      @Override
      File appData() {
        return new File(tmp, "appdata");
      }

      @Override
      byte[] get(String url) throws Exception {
        throw new IOException("offline");
      }
    };
    ReflectionTestUtils.setField(result, "emulatorService", emulatorService);
    return result;
  }

  private static void write(File file, String content) throws Exception {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
  }
}
