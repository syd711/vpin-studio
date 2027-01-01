package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.BackglassPluginStatus;
import de.mephisto.vpin.server.components.facades.VpmuComponent;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BackglassPluginInstallerTest {

  @TempDir
  Path tempDir;

  private final Map<String, byte[]> downloads = new HashMap<>();
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final FrontendService frontendService = mock(FrontendService.class);
  private final VpmuComponent vpmuComponent = mock(VpmuComponent.class);
  private boolean vpxRunning;
  private BackglassPluginInstaller installer;
  private Path plugin;

  @BeforeEach
  void setUp() throws Exception {
    VpxSettingsService settingsService = new VpxSettingsService() {
      @Override
      File appData() {
        return tempDir.resolve("appdata").toFile();
      }

      @Override
      public boolean isVpxRunning() {
        return vpxRunning;
      }
    };
    ReflectionTestUtils.setField(settingsService, "frontendService", frontendService);
    VpxPluginsService pluginsService = new VpxPluginsService();
    ReflectionTestUtils.setField(pluginsService, "vpxSettingsService", settingsService);
    EmulatorService emulatorService = mock(EmulatorService.class);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    installer = new BackglassPluginInstaller() {
      @Override
      byte[] get(String url) throws IOException {
        byte[] data = downloads.get(url);
        if (data == null) {
          throw new IOException("HTTP 404 for " + url);
        }
        return data;
      }

      @Override
      boolean isSupported(GameEmulator e, ExternalPlugin p) {
        return true;
      }
    };
    ReflectionTestUtils.setField(installer, "emulatorService", emulatorService);
    ReflectionTestUtils.setField(installer, "vpxSettingsService", settingsService);
    ReflectionTestUtils.setField(installer, "vpxPluginsService", pluginsService);
    ReflectionTestUtils.setField(installer, "vpmuComponent", vpmuComponent);

    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    when(emulator.getInstallationFolder()).thenReturn(tempDir.resolve("vpx").toFile());
    plugin = tempDir.resolve("vpx/plugins/b2spro");
    write("vpx/plugins/b2s/plugin.cfg", "[configuration]\nid = \"B2S\"\n");
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.B2S]\nEnable = 0\n[Plugin.B2SPro]\nEnable = 1\n");
    release("1.9.1", "b2spro/");
  }

  private void write(String relative, String text) throws IOException {
    Path file = tempDir.resolve(relative);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
  }

  private void release(String version, String root) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      for (Map.Entry<String, String> e : Map.of("plugin.cfg", "[configuration]\nid = \"B2SPro\"\nversion = \"" + version + "\"\n",
          BackglassPluginInstaller.ExternalPlugin.PRO.library, "dll " + version).entrySet()) {
        zip.putNextEntry(new ZipEntry(root + e.getKey()));
        zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
      }
    }
    downloads.put("zip", out.toByteArray());
    downloads.put("sha", (HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(out.toByteArray())) + "  B2S.zip\n").getBytes());
    downloads.put(BackglassPluginInstaller.ExternalPlugin.PRO.releasesUrl, ("{\"tag_name\":\"v" + version + "\",\"assets\":["
        + "{\"name\":\"B2S-Pro-Plugin-" + version + ".zip\",\"browser_download_url\":\"zip\"},"
        + "{\"name\":\"B2S-Pro-Plugin-" + version + ".zip.sha256\",\"browser_download_url\":\"sha\"}]}").getBytes());
    ((Map<?, ?>) ReflectionTestUtils.getField(installer, "cachedReleases")).clear();
  }

  /** nothing but the folders of VPX */
  private void assertNoLeftovers() {
    assertThat(tempDir.resolve("vpx").toFile().list()).containsExactly("plugins");
  }

  @Test
  void installsAndUpdates() throws Exception {
    BackglassPluginStatus status = installer.getStatus(emulator, "B2SPro");
    assertThat(status.isInstalled()).isFalse();
    assertThat(status.getLatestVersion()).isEqualTo("1.9.1");
    assertThat(status.getFolder()).isEqualTo(plugin.toFile().getAbsolutePath());

    installer.install(emulator, "B2SPro");
    status = installer.getStatus(emulator, "B2SPro");
    assertThat(status.isInstalled()).isTrue();
    assertThat(status.getInstalledVersion()).isEqualTo("1.9.1");
    assertThat(status.isUpdateAvailable()).isFalse();

    Files.writeString(plugin.resolve("notes.txt"), "mine");
    release("1.10.0", "b2spro/");
    assertThat(installer.getStatus(emulator, "B2SPro").isUpdateAvailable()).isTrue();
    installer.install(emulator, "B2SPro");
    assertThat(installer.getStatus(emulator, "B2SPro").getInstalledVersion()).isEqualTo("1.10.0");
    assertThat(plugin.resolve(BackglassPluginInstaller.ExternalPlugin.PRO.library)).hasContent("dll 1.10.0");
    assertThat(plugin.resolve("notes.txt")).hasContent("mine");
    assertNoLeftovers();
  }

  @Test
  void aFailedUpdateKeepsTheInstalledVersion() throws Exception {
    installer.install(emulator, "B2SPro");

    release("2.0.0", "b2spro/");
    downloads.put("sha", "0000".getBytes());
    assertThatThrownBy(() -> installer.install(emulator, "B2SPro")).isInstanceOf(IOException.class).hasMessageContaining("checksum");
    release("2.0.0", "other/");
    assertThatThrownBy(() -> installer.install(emulator, "B2SPro")).isInstanceOf(IOException.class);
    release("2.0.0", "b2spro/../../");
    assertThatThrownBy(() -> installer.install(emulator, "B2SPro")).isInstanceOf(IOException.class).hasMessageContaining("Invalid path");
    release("2.0.0", "b2spro/");
    vpxRunning = true;
    assertThatThrownBy(() -> installer.install(emulator, "B2SPro")).isInstanceOf(IllegalStateException.class);

    assertThat(installer.getStatus(emulator, "B2SPro").getInstalledVersion()).isEqualTo("1.9.1");
    assertNoLeftovers();
  }

  @Test
  void theStatusIsAvailableWithoutGitHub() {
    downloads.clear();
    ((Map<?, ?>) ReflectionTestUtils.getField(installer, "cachedReleases")).clear();
    BackglassPluginStatus status = installer.getStatus(emulator, "B2SPro");
    assertThat(status.getLatestVersion()).isNull();
    assertThat(status.getLatestVersionError()).contains("404");
    assertThatThrownBy(() -> installer.install(emulator, "B2SPro")).isInstanceOf(IOException.class);
  }

  @Test
  void uninstallEnablesTheB2SPluginAgain() throws Exception {
    installer.install(emulator, "B2SPro");
    vpxRunning = true;
    assertThatThrownBy(() -> installer.uninstall(emulator, "B2SPro")).isInstanceOf(IllegalStateException.class);
    assertThat(plugin).exists();

    vpxRunning = false;
    write("tables/a.ini", "[Plugin.B2S]\nEnable = 0\n[Plugin.B2SPro]\nEnable = 1\n");
    de.mephisto.vpin.server.games.Game game = mock(de.mephisto.vpin.server.games.Game.class);
    when(game.getEffectiveIniFile()).thenReturn(tempDir.resolve("tables/a.ini").toFile());
    when(frontendService.getGamesByEmulator(org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(game));
    installer.uninstall(emulator, "B2SPro");
    assertThat(plugin).doesNotExist();
    // the table does not depend on the removed plugin
    assertThat(Files.readString(tempDir.resolve("tables/a.ini"))).isEqualTo("[Plugin.B2S]\n[Plugin.B2SPro]\n");
    assertThat(tempDir.resolve("vpx/plugins/b2s/plugin.cfg")).exists();
    assertThat(Files.readString(tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini"))).isEqualTo("[Plugin.B2S]\nEnable = 1\n[Plugin.B2SPro]\nEnable = 0\n");
    assertNoLeftovers();
  }

  private void legacyReleases(String... versions) throws Exception {
    StringBuilder json = new StringBuilder("[");
    for (String version : versions) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      try (ZipOutputStream zip = new ZipOutputStream(out)) {
        for (Map.Entry<String, String> e : Map.of("plugin.cfg", "[configuration]\nid = \"B2SLegacy\"\nversion = \"" + version
            + "\"\nlink = \"https://github.com/vpinball/vpx-b2slegacy-plugin\"\n", BackglassPluginInstaller.ExternalPlugin.LEGACY.library, "dll", "licenses/license.txt", "GPL").entrySet()) {
          zip.putNextEntry(new ZipEntry("b2slegacy/" + e.getKey()));
          zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
          zip.closeEntry();
        }
      }
      downloads.put("legacy" + version, out.toByteArray());
      boolean preRelease = version.startsWith("0.");
      String asset = "vpx-b2slegacy-plugin-" + version + "-8e145fb-";
      json.append(json.length() > 1 ? "," : "").append("{\"tag_name\":\"").append(preRelease ? "latest" : "v" + version).append("\",\"draft\":false,\"prerelease\":")
          .append(preRelease).append(",\"assets\":[{\"name\":\"").append(asset).append("linux-x64.tar.gz\",\"browser_download_url\":\"linux\",\"digest\":\"sha256:00\"},")
          .append("{\"name\":\"").append(asset).append("windows-x64.zip\",\"browser_download_url\":\"legacy").append(version).append("\",\"digest\":\"sha256:")
          .append(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(out.toByteArray()))).append("\"}]}");
    }
    downloads.put(BackglassPluginInstaller.ExternalPlugin.LEGACY.releasesUrl, json.append("]").toString().getBytes());
    ((Map<?, ?>) ReflectionTestUtils.getField(installer, "cachedReleases")).clear();
  }

  @Test
  void installsTheLegacyPlugin() throws Exception {
    // only the pre-release of the last build
    legacyReleases("0.5.0");
    assertThat(installer.getStatus(emulator)).extracting(BackglassPluginStatus::getPluginId).containsExactly("B2SPro", "B2SLegacy", "PinVolLink", "VPMU");
    assertThat(installer.getStatus(emulator, "B2SLegacy").getLatestVersion()).isEqualTo("0.5.0");
    installer.install(emulator, "B2SLegacy");
    Path legacy = tempDir.resolve("vpx/plugins/b2slegacy");
    assertThat(legacy.resolve("licenses/license.txt")).hasContent("GPL");
    assertThat(plugin).doesNotExist();
    assertThat(installer.getStatus(emulator, "B2SLegacy").isUpdateAvailable()).isFalse();

    // a release is preferred to a newer pre-release
    legacyReleases("0.9.0", "1.2.0", "1.1.0");
    BackglassPluginStatus status = installer.getStatus(emulator, "B2SLegacy");
    assertThat(status.getLatestVersion()).isEqualTo("1.2.0");
    assertThat(status.isUpdateAvailable()).isTrue();

    legacyReleases("1.3.0");
    downloads.put("legacy1.3.0", "damaged".getBytes());
    assertThatThrownBy(() -> installer.install(emulator, "B2SLegacy")).isInstanceOf(IOException.class).hasMessageContaining("checksum");

    installer.uninstall(emulator, "B2SLegacy");
    assertThat(legacy).doesNotExist();
    assertNoLeftovers();
    assertThatThrownBy(() -> installer.install(emulator, "B2S")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void listsTheUpdatesOfInstalledPlugins() throws Exception {
    when(emulator.getId()).thenReturn(7);
    assertThat(installer.getUpdates()).isEmpty();
    installer.install(emulator, "B2SPro");
    assertThat(installer.getUpdates()).isEmpty();

    release("1.10.0", "b2spro/");
    assertThat(installer.getUpdates()).singleElement().satisfies(update -> {
      assertThat(update.getPluginId()).isEqualTo("B2SPro");
      assertThat(update.getEmulatorIds()).containsExactly(7);
    });
    assertThat(installer.getUpdateErrors()).isEmpty();

    // only installed plugins are checked
    downloads.clear();
    installer.clearReleaseCache();
    assertThat(installer.getUpdates()).isEmpty();
    assertThat(installer.getUpdateErrors()).singleElement().satisfies(error -> {
      assertThat(error.getPluginId()).isEqualTo("B2SPro");
      assertThat(error.getError()).contains("404");
      assertThat(error.getEmulatorIds()).containsExactly(7);
    });
  }

  @Test
  void theLegacyPluginOfAnOlderVpxBuildCanBeReplaced() throws Exception {
    legacyReleases("0.5.0");
    write("vpx/plugins/b2slegacy/plugin.cfg", "[configuration]\nid = \"B2SLegacy\"\nversion = \"1.0\"\nlink = \"\"\n");
    assertThat(installer.getStatus(emulator, "B2SLegacy").isUpdateAvailable()).isTrue();
    installer.install(emulator, "B2SLegacy");
    BackglassPluginStatus status = installer.getStatus(emulator, "B2SLegacy");
    assertThat(status.getInstalledVersion()).isEqualTo("0.5.0");
    assertThat(status.isUpdateAvailable()).isFalse();
  }

  @Test
  void installsVpmuFromTheComponent() throws Exception {
    assertThat(installer.getStatus(emulator, "VPMU").getLatestVersion()).isNull();
    assertThatThrownBy(() -> installer.install(emulator, "VPMU")).isInstanceOf(IOException.class);

    when(vpmuComponent.getInstalledVersion()).thenReturn("1.4.6");
    when(vpmuComponent.getPluginFolder()).thenReturn(tempDir.resolve("vpmu/plugins/vpmu").toFile());
    when(vpmuComponent.getScriptsFolder()).thenReturn(tempDir.resolve("vpmu/scripts").toFile());
    write("vpmu/plugins/vpmu/plugin.cfg", "[configuration]\nid = \"VPMU\"\nversion = \"1.4.6\"\n");
    write("vpmu/plugins/vpmu/" + BackglassPluginInstaller.ExternalPlugin.VPMU.library, "dll");
    write("vpmu/scripts/spike2.vbs", "VPMUSystemScript \"spike2\"");
    write("vpmu/scripts/cgc.vbs", "VPMUSystemScript \"cgc\"");
    write("vpx/scripts/cgc.vbs", "script of the user");
    write("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.PinMAME]\nPinMAMEPath = C:/pinmame\n");

    // an update of the component does not install it, its first installation does
    assertThat(installer.updateVpmuPlugins(false)).isEmpty();
    assertThat(tempDir.resolve("vpx/plugins/vpmu")).doesNotExist();
    assertThat(installer.updateVpmuPlugins(true)).singleElement().asString().startsWith("Installed");
    BackglassPluginStatus status = installer.getStatus(emulator, "VPMU");
    assertThat(status.getInstalledVersion()).isEqualTo("1.4.6");
    assertThat(status.isUpdateAvailable()).isFalse();
    assertThat(tempDir.resolve("vpx/scripts/spike2.vbs")).exists();
    assertThat(tempDir.resolve("vpx/scripts/cgc.vbs")).hasContent("script of the user");

    VpxPluginsService plugins = (VpxPluginsService) ReflectionTestUtils.getField(installer, "vpxPluginsService");
    Path ini = tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini");
    // enabled by the installation
    assertThat(ini).content().containsPattern("\\[Plugin.VPMU]\\s+Enable = 1\\s+PinMAMEPath = C:/pinmame");

    when(vpmuComponent.getInstalledVersion()).thenReturn("1.4.7");
    assertThat(installer.getStatus(emulator, "VPMU").isUpdateAvailable()).isTrue();

    // updated with the component, a disabled plugin stays disabled
    write("vpmu/plugins/vpmu/plugin.cfg", "[configuration]\nid = \"VPMU\"\nversion = \"1.4.7\"\n");
    plugins.setPluginEnabled(emulator, "VPMU", false);
    vpxRunning = true;
    assertThat(installer.updateVpmuPlugins(false)).singleElement().asString().contains("was not installed or updated");
    assertThat(installer.getStatus(emulator, "VPMU").getInstalledVersion()).isEqualTo("1.4.6");
    vpxRunning = false;
    assertThat(installer.updateVpmuPlugins(false)).singleElement().asString().contains("1.4.7");
    assertThat(installer.getStatus(emulator, "VPMU").getInstalledVersion()).isEqualTo("1.4.7");
    assertThat(ini).content().containsPattern("\\[Plugin.VPMU]\\s+Enable = 0");
    assertThat(installer.updateVpmuPlugins(false)).isEmpty();

    installer.uninstall(emulator, "VPMU");
    assertThat(tempDir.resolve("vpx/plugins/vpmu")).doesNotExist();
    assertThat(tempDir.resolve("vpx/scripts/spike2.vbs")).doesNotExist();
    assertThat(tempDir.resolve("vpx/scripts/cgc.vbs")).hasContent("script of the user");
    assertThat(ini).content().containsPattern("\\[Plugin.VPMU]\\s+Enable = 0");
  }

  /** the setup of VPMU 1.4.8 only writes a plugin.cfg with the path of the library */
  @Test
  void vpmuOfAnotherInstallationIsNotReplaced() throws Exception {
    when(vpmuComponent.getInstalledVersion()).thenReturn("1.5.0");
    Path real = tempDir.resolve("VPMU/plugins/vpmu");
    String library = BackglassPluginInstaller.ExternalPlugin.VPMU.library;
    write("VPMU/plugins/vpmu/" + library, "dll");
    write("VPMU/plugins/vpmu/plugin.cfg", "[configuration]\nid = \"VPMU\"\nversion = \"1.4.9\"\n[libraries]\nwindows.x64 = \"" + library + "\"\n");
    String pointer = "[configuration]\nid = \"VPMU\"\nversion = \"1.4.8\"\n[libraries]\nwindows.x64 = \"" + real.resolve(library) + "\"\n";
    write("appdata/VPinballX/10.9/plugins/vpmu/plugin.cfg", pointer);

    BackglassPluginStatus status = installer.getStatus(emulator, "VPMU");
    assertThat(status.isInstalled()).isTrue();
    assertThat(status.getFolder()).isEqualTo(real.toFile().getAbsolutePath());
    assertThat(status.getInstalledVersion()).isEqualTo("1.4.9");
    assertThat(status.isUpdateAvailable()).isFalse();
    assertThat(installer.getInstalledPluginFolder(emulator, "VPMU")).isEqualTo(real.toFile().getAbsoluteFile());
    assertThatThrownBy(() -> installer.install(emulator, "VPMU")).isInstanceOf(IllegalStateException.class).hasMessageContaining("VPMU");
    assertThat(installer.updateVpmuPlugins(true)).isEmpty();
    assertThat(tempDir.resolve("appdata/VPinballX/10.9/plugins/vpmu/plugin.cfg")).hasContent(pointer);

    installer.uninstall(emulator, "VPMU");
    assertThat(tempDir.resolve("appdata/VPinballX/10.9/plugins/vpmu")).doesNotExist();
    assertThat(real.resolve(library)).exists();
  }

  @Test
  void installsAndRemovesPinVolLink() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry("pinvollink/plugin.cfg"));
      zip.write("[configuration]\nid = \"PinVolLink\"\nversion = \"2026.12.26.22\"\n".getBytes(StandardCharsets.UTF_8));
      zip.putNextEntry(new ZipEntry("pinvollink/" + BackglassPluginInstaller.ExternalPlugin.PINVOL_LINK.library));
      zip.putNextEntry(new ZipEntry("PinVol/PinVol.exe"));
    }
    downloads.put("pinvol", out.toByteArray());
    downloads.put(BackglassPluginInstaller.ExternalPlugin.PINVOL_LINK.releasesUrl, ("[{\"name\":\"PinVol-Ltek-2026.12.26.22.zip\",\"download_url\":\"pinvol\",\"sha\":\""
        + de.mephisto.vpin.server.pinvol.PinVolReleases.gitSha(out.toByteArray()) + "\"}]").getBytes());
    VpxPluginsService plugins = (VpxPluginsService) ReflectionTestUtils.getField(installer, "vpxPluginsService");

    installer.install(emulator, "PinVolLink");
    BackglassPluginStatus status = installer.getStatus(emulator, "PinVolLink");
    assertThat(status.getInstalledVersion()).isEqualTo("2026.12.26.22");
    assertThat(status.isUpdateAvailable()).isFalse();
    plugins.setPluginEnabled(emulator, "PinVolLink", true);
    Path ini = tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini");
    assertThat(ini).content().contains("[Plugin.PinVolLink]").contains("[Plugin.B2SPro]\nEnable = 1");

    installer.uninstall(emulator, "PinVolLink");
    assertThat(tempDir.resolve("vpx/plugins/pinvollink")).doesNotExist();
    // the backglass plugins are not changed
    assertThat(ini).content().contains("[Plugin.B2S]\nEnable = 0").contains("[Plugin.B2SPro]\nEnable = 1").containsPattern("\\[Plugin.PinVolLink]\\s+Enable = 0");
    assertNoLeftovers();
  }
}
