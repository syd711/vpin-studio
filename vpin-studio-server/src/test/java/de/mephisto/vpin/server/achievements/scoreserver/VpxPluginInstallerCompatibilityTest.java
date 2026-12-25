package de.mephisto.vpin.server.achievements.scoreserver;

import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * VPX 10.9 installed into the folder of a 10.8.1 installation: the 10.8.1 score-server plugin crashes it.
 */
@EnabledOnOs(OS.WINDOWS)
public class VpxPluginInstallerCompatibilityTest {

  @TempDir
  File tmp;

  private File vpxFolder;
  private File pluginsCache;
  private File appData;
  private File ssDll;
  private GameEmulator emulator;
  private VpxPluginInstaller installer;
  private EmulatorService emulatorService;
  private final Map<File, List<String>> exeVersions = new HashMap<>();
  private final Map<String, String> watcherBuilds = new HashMap<>();

  @BeforeEach
  public void setUp() throws Exception {
    vpxFolder = new File(tmp, "Visual Pinball X 10.8.1");
    pluginsCache = new File(tmp, "vpx-plugins");
    appData = new File(tmp, "appdata");

    ssDll = new File(vpxFolder, "plugins/score-server/plugin-score-server64.dll");
    write(ssDll, "score-server 10.8.1.5436");
    String sha = VpxPluginInstaller.sha256(ssDll);
    write(new File(pluginsCache, "vpx-plugins-10.8.1-af26b2d-r5/manifest.json"),
        "{\"tag\":\"vpx-plugins-10.8.1-af26b2d-r5\",\"vpx_version\":\"10.8.1\",\"vpx_build\":\"5436\","
            + "\"files\":{\"score-server/plugin-score-server64.dll\":\"" + sha + "\"}}");
    write(new File(pluginsCache, "state.json"), "{\"vpxFolder\":" + json(vpxFolder.getAbsolutePath()) + ",\"vpxVersion\":\"10.8.1.5436\"}");
    write(ini("10.8"), "[Plugin.ScoreServer]\nEnable = 1\n");
    write(ini("10.9"), "[Plugin.ScoreServer]\nEnable = 1\n");

    emulator = mock(GameEmulator.class);
    when(emulator.getInstallationFolder()).thenReturn(vpxFolder);
    emulatorService = mock(EmulatorService.class);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));

    installer = new VpxPluginInstaller() {
      @Override
      public File getFolder() {
        return pluginsCache;
      }

      @Override
      File appData() {
        return appData;
      }

      @Override
      List<String> readVpxVersions(File vpxFolder) {
        return exeVersions.getOrDefault(vpxFolder, List.of());
      }

      @Override
      Map<String, String> watcherBuilds() {
        return watcherBuilds;
      }

      @Override
      boolean isRunning() {
        return false;
      }
    };
    ReflectionTestUtils.setField(installer, "emulatorService", emulatorService);
  }

  @Test
  public void uninstallsThePluginOfAnotherVpxVersion() throws Exception {
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7267");

    assertThat(installer.removeIncompatible()).isTrue();

    assertThat(ssDll.getParentFile()).doesNotExist();
    // the 10.9 ini is the one VPX 10.9 reads, it was copied from the 10.8 ini with the plugin enabled
    assertThat(VpxIni.isPluginEnabled(ini("10.9"), VpxPluginInstaller.SCORE_SERVER_ID)).isFalse();
    assertThat(VpxIni.isPluginEnabled(ini("10.8"), VpxPluginInstaller.SCORE_SERVER_ID)).isFalse();
  }

  @Test
  public void keepsACompatiblePlugin() throws Exception {
    when(emulator.getEmulatorVersion()).thenReturn("10.8.1.5436");

    assertThat(installer.removeIncompatible()).isFalse();
    assertThat(ssDll).isFile();
    assertThat(VpxIni.isPluginEnabled(ini("10.8"), VpxPluginInstaller.SCORE_SERVER_ID)).isTrue();
  }

  @Test
  public void keepsAnUnknownBuild() throws Exception {
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7267");
    // e.g. built by hand for VPX 10.9
    write(ssDll, "own score-server build");

    assertThat(installer.removeIncompatible()).isFalse();
    assertThat(ssDll).isFile();
  }

  /**
   * Only an older VPX is configured, its version says nothing about the installation with the plugins.
   */
  @Test
  public void keepsThePluginIfItsEmulatorIsNotConfigured() throws Exception {
    when(emulator.getInstallationFolder()).thenReturn(new File(tmp, "VisualPinball"));
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0.2051");
    exeVersions.put(vpxFolder, List.of("10.8.1.5436"));

    assertThat(installer.removeIncompatible()).isFalse();
    assertThat(ssDll).isFile();

    exeVersions.put(vpxFolder, List.of("10.9.0.7468"));
    assertThat(installer.removeIncompatible()).isTrue();
    assertThat(ssDll).doesNotExist();
  }

  /**
   * All installations of a VPX version read the same ini, so the plugins must not stay in the old one.
   */
  @Test
  public void removesThePluginsFromThePreviousInstallation() throws Exception {
    when(emulator.getEmulatorVersion()).thenReturn("10.8.1.5436");
    File old = new File(tmp, "VPX old");
    write(new File(old, "plugins/score-server/plugin-score-server64.dll"), "some older build");
    File pinmame = new File(old, "plugins/pinmame/plugin-pinmame64.dll");
    write(pinmame, "patched");
    write(new File(old, "plugins/pinmame/plugin-pinmame64.dll.studio-original"), "official");
    write(new File(pluginsCache, "state.json"), "{\"vpxFolder\":" + json(vpxFolder.getAbsolutePath())
        + ",\"previousFolders\":[" + json(old.getAbsolutePath()) + "],\"patchedShas\":[\"" + VpxPluginInstaller.sha256(pinmame) + "\"]}");

    assertThat(installer.removeIncompatible()).isFalse();

    assertThat(new File(old, "plugins/score-server")).doesNotExist();
    assertThat(pinmame).hasContent("official");
    assertThat(ssDll).isFile();
    assertThat(new File(pluginsCache, "state.json")).content().doesNotContain("previousFolders");
    assertThat(VpxIni.isPluginEnabled(ini("10.8"), VpxPluginInstaller.SCORE_SERVER_ID)).isTrue();
  }

  /**
   * VPX 10.9 next to VPX 10.8.0 in the same folder, with the plugin of the Achievement Watcher for VPX 10.8.1.
   */
  @Test
  public void disablesAnIncompatibleWatcherPluginInAnotherInstallation() throws Exception {
    when(emulator.getEmulatorVersion()).thenReturn("10.8.1.5436");
    File other = new File(tmp, "VisualPinball");
    File watcherDll = new File(other, "plugins/score-server/plugin-score-server64.dll");
    File cfg = new File(other, "plugins/score-server/plugin.cfg");
    write(watcherDll, "watcher");
    write(cfg, "[configuration]");
    watcherBuilds.put(VpxPluginInstaller.sha256(watcherDll), "10.8.1.5436");
    GameEmulator otherEmulator = mock(GameEmulator.class);
    when(otherEmulator.getInstallationFolder()).thenReturn(other);
    when(otherEmulator.getEmulatorVersion()).thenReturn("10.8.0.2051");
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(otherEmulator, emulator));

    exeVersions.put(other, List.of("10.8.0.2051", "10.8.1.5436"));
    installer.removeIncompatible();
    assertThat(cfg).isFile();

    exeVersions.put(other, List.of("10.8.0.2051", "10.9.0.7468"));
    installer.removeIncompatible();
    assertThat(cfg).doesNotExist();
    assertThat(watcherDll).isFile();
    assertThat(ssDll).isFile();
  }

  private File ini(String version) {
    return new File(appData, "VPinballX/" + version + "/VPinballX.ini");
  }

  private static void write(File file, String content) throws Exception {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
  }

  private static String json(String s) {
    return "\"" + s.replace("\\", "\\\\") + "\"";
  }
}
