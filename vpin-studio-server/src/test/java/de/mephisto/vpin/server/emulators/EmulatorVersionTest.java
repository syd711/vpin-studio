package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.restclient.vpx.VpxBuild;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.assertj.core.api.Assertions.assertThat;

public class EmulatorVersionTest {

  @Test
  void isVpxPerTableFileLayoutSupported_fromVpx1081() {
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("10.8.1.3788")).isTrue();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("10.8.1")).isTrue();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("10.8.2.0")).isTrue();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("10.9.0.0")).isTrue();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("11.0.0.0")).isTrue();
  }

  @Test
  void isVpxPerTableFileLayoutSupported_notForOlderVersions() {
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("10.8.0.2058")).isFalse();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("10.8")).isFalse();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("10.7.4.0")).isFalse();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("9.9.1.0")).isFalse();
  }

  @Test
  void isVpxPerTableFileLayoutSupported_unknownVersions() {
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported(null)).isFalse();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("")).isFalse();
    assertThat(EmulatorVersion.isVpxPerTableFileLayoutSupported("abc")).isFalse();
  }

  @Test
  void isVpx109CommandLine() {
    assertThat(EmulatorVersion.isVpx109CommandLine("10.9.0.0")).isTrue();
    assertThat(EmulatorVersion.isVpx109CommandLine("10.9")).isTrue();
    assertThat(EmulatorVersion.isVpx109CommandLine("11.0.0.0")).isTrue();
    assertThat(EmulatorVersion.isVpx109CommandLine("10.8.1.3788")).isFalse();
    assertThat(EmulatorVersion.isVpx109CommandLine("10.8.0.2058")).isFalse();
    assertThat(EmulatorVersion.isVpx109CommandLine(null)).isFalse();
  }

  @Test
  void compare_numerically() {
    assertThat(EmulatorVersion.compare("10.9.0.1", "10.8.1.3788")).isPositive();
    assertThat(EmulatorVersion.compare("10.10", "10.9")).isPositive();
    assertThat(EmulatorVersion.compare("10.8.1", "10.8.1.0")).isZero();
  }

  @Test
  void getBuild_legacyBuildsHaveTheScriptEditor(@org.junit.jupiter.api.io.TempDir java.io.File folder) throws Exception {
    java.io.File exe = new java.io.File(folder, "VPinballX_BGFX64.exe");
    assertThat(EmulatorVersion.getBuild(exe)).isEqualTo(VpxBuild.BGFX_X64);
    assertThat(new java.io.File(folder, "SciLexerVP64.dll").createNewFile()).isTrue();
    assertThat(EmulatorVersion.getBuild(exe)).isEqualTo(VpxBuild.LEGACY_BGFX_X64);
    // the editor of VPX 10.8 in the same folder
    assertThat(new java.io.File(folder, "VPinballX64.exe").createNewFile()).isTrue();
    assertThat(EmulatorVersion.getBuild(exe)).isEqualTo(VpxBuild.BGFX_X64);
  }

  @Test
  void newestVersion_noneReadable() {
    assertThat(EmulatorVersion.newestVersion(java.util.List.of(new java.io.File("missing.exe")))).isNull();
  }

  @Test
  public void testVpxVersionLabel() {
    assertEquals("VPX 10.8", EmulatorVersion.getVpxVersionLabel("10.8.1.3788"));
    assertEquals("VPX 10.9", EmulatorVersion.getVpxVersionLabel("10.9.0.1"));
    assertEquals("VPX 10.7 (older than 10.8)", EmulatorVersion.getVpxVersionLabel("10.7.4"));
    assertEquals("unknown version (handled as older than 10.9)", EmulatorVersion.getVpxVersionLabel(null));
  }
}
