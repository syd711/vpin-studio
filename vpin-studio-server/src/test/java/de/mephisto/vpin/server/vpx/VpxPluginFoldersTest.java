package de.mephisto.vpin.server.vpx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxPluginFoldersTest {

  @TempDir
  Path tempDir;

  private String path(String name) {
    return tempDir.resolve(name).toString();
  }

  private Map<String, Map<String, String>> ini() {
    return Map.of(
        "plugin.pinmame", Map.of("pinmamepath", path("VPinMAME")),
        "plugin.altsound", Map.of("folder", path("altsound")),
        "plugin.serum", Map.of("serumpath", path("serum")),
        "plugin.vni", Map.of("vnipath", path("vni")),
        "plugin.pup", Map.of("pupfolder", path("PinUPSystem")),
        "plugin.dof", Map.of("dofpath", path("DirectOutput")),
        "frontend", Map.of("tablefolders", path("Tables") + ";" + path("More Tables") + ";"));
  }

  @Test
  void vpx109_corePluginsAreEnabledByDefault() {
    VpxPluginFolders folders = VpxPluginFolders.of(ini(), "10.9.0.7267", tempDir.toFile());

    assertThat(folders.pinMamePath()).isEqualTo(new File(path("VPinMAME")));
    assertThat(folders.altSoundFolder()).isEqualTo(new File(path("altsound")));
    assertThat(folders.serumPath()).isEqualTo(new File(path("serum")));
    assertThat(folders.vniPath()).isEqualTo(new File(path("vni")));
    assertThat(folders.pupFolder()).isEqualTo(new File(path("PinUPSystem")));
    // DOF is off unless enabled
    assertThat(folders.dofPath()).isNull();
    assertThat(folders.tableFolders()).containsExactly(new File(path("Tables")), new File(path("More Tables")));
  }

  @Test
  void enableValueWins() {
    Map<String, Map<String, String>> ini = Map.of(
        "plugin.pinmame", Map.of("enable", "0", "pinmamepath", path("VPinMAME")),
        "plugin.dof", Map.of("enable", "1", "dofpath", path("DirectOutput")));
    VpxPluginFolders folders = VpxPluginFolders.of(ini, "10.9.0", tempDir.toFile());

    assertThat(folders.pinMamePath()).isNull();
    assertThat(folders.dofPath()).isEqualTo(new File(path("DirectOutput")));
  }

  @Test
  void olderVersions_needEnable() {
    assertThat(VpxPluginFolders.of(ini(), "10.8.1.3788", tempDir.toFile()).pinMamePath()).isNull();
    assertThat(VpxPluginFolders.of(ini(), null, tempDir.toFile()).pinMamePath()).isNull();

    Map<String, Map<String, String>> ini = Map.of("plugin.pinmame", Map.of("enable", "1", "pinmamepath", path("VPinMAME")));
    assertThat(VpxPluginFolders.of(ini, "10.8.1.3788", tempDir.toFile()).pinMamePath()).isEqualTo(new File(path("VPinMAME")));
  }

  @Test
  void relativePath_isRelativeToInstallationFolder() {
    Map<String, Map<String, String>> ini = Map.of("plugin.pinmame", Map.of("pinmamepath", "VPinMAME"));
    assertThat(VpxPluginFolders.of(ini, "10.9.0", tempDir.toFile()).pinMamePath()).isEqualTo(new File(tempDir.toFile(), "VPinMAME"));
  }

  @Test
  void emptyIni_isNone() {
    assertThat(VpxPluginFolders.of(Map.of(), "10.9.0", tempDir.toFile()).isEmpty()).isTrue();
  }

  @Test
  void enableValue_isParsedLikeVpx() {
    assertThat(VpxPluginFolders.isPluginEnabled(Map.of("plugin.dof", Map.of("enable", "true")), "DOF", "10.9.0")).isTrue();
    assertThat(VpxPluginFolders.isPluginEnabled(Map.of("plugin.dof", Map.of("enable", " On ")), "DOF", "10.9.0")).isTrue();
    assertThat(VpxPluginFolders.isPluginEnabled(Map.of("plugin.pup", Map.of("enable", "off")), "PUP", "10.9.0")).isFalse();
    // invalid values keep the default
    assertThat(VpxPluginFolders.isPluginEnabled(Map.of("plugin.pup", Map.of("enable", "")), "PUP", "10.9.0")).isTrue();
    assertThat(VpxPluginFolders.isPluginEnabled(Map.of("plugin.pup", Map.of("enable", "yes")), "PUP", "10.8.1")).isFalse();
  }

  @Test
  void findDisabledPlugins_vpx109UsesDefaults() throws Exception {
    Map<String, String> needed = new java.util.LinkedHashMap<>();
    needed.put("PinMAME", "Table A");
    needed.put("B2S", "Table B");
    needed.put("DOF", "Table C");

    // no ini: the core plugins are on, DOF is off
    File missing = tempDir.resolve("missing.ini").toFile();
    assertThat(VpxPluginFolders.findDisabledPlugins(missing, "10.9.0", needed)).containsOnlyKeys("DOF");
    assertThat(VpxPluginFolders.findDisabledPlugins(null, "10.9.0", needed)).containsOnlyKeys("DOF");

    // an ini without plugin sections, B2S explicitly disabled
    File ini = tempDir.resolve("VPinballX.ini").toFile();
    java.nio.file.Files.writeString(ini.toPath(), "[Player]\nBallSize = 50\n[Plugin.B2S]\nEnable = 0\n[Plugin.DOF]\nEnable = true\n");
    assertThat(VpxPluginFolders.findDisabledPlugins(ini, "10.9.0", needed)).containsOnlyKeys("B2S");
  }

  @Test
  void findDisabledPlugins_olderVersionsNeedTheIni() throws Exception {
    Map<String, String> needed = Map.of("PinMAME", "Table A");
    assertThat(VpxPluginFolders.findDisabledPlugins(null, "10.8.1.3788", needed)).isNull();
    assertThat(VpxPluginFolders.findDisabledPlugins(null, "10.8.1.3788", Map.of())).isEmpty();

    File ini = tempDir.resolve("VPinballX.ini").toFile();
    java.nio.file.Files.writeString(ini.toPath(), "[Player]\nBallSize = 50\n");
    assertThat(VpxPluginFolders.findDisabledPlugins(ini, "10.8.1.3788", needed)).containsOnlyKeys("PinMAME");
  }
}
