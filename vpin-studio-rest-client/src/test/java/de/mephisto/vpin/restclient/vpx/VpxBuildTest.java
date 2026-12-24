package de.mephisto.vpin.restclient.vpx;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VpxBuildTest {
  private static final String V109 = "-10.9.0-7477-001ea6b4f-windows-";
  private static final List<String> ARTIFACTS_109 = List.of("VPinballX" + V109 + "x64-Release.zip",
      "VPinballX-Legacy_BGFX" + V109 + "x64-Release.zip", "VPinballX-Legacy_BGFX" + V109 + "x86-Release.zip",
      "VPinballX-Legacy_GL" + V109 + "x64-Release.zip", "VPinballX-Legacy_GL" + V109 + "x86-Release.zip");
  private static final String V108 = "-10.8.0-2051-28dd6c3-Release-win-";
  private static final List<String> ARTIFACTS_108 = List.of("Developer.VPinballX" + V108 + "x64.zip", "Developer.VPinballX" + V108 + "x86.zip",
      "Developer.VPinballX_GL" + V108 + "x64.zip", "Developer.VPinballX_GL" + V108 + "x86.zip", "Main.Download.Minimal.-.VPinballX80_Minimal.zip");

  @Test
  void selectArtifact_109() {
    assertEquals(ARTIFACTS_109.get(0), VpxBuild.BGFX_X64.selectArtifact(ARTIFACTS_109));
    assertEquals(ARTIFACTS_109.get(1), VpxBuild.LEGACY_BGFX_X64.selectArtifact(ARTIFACTS_109));
    assertEquals(ARTIFACTS_109.get(2), VpxBuild.LEGACY_BGFX_X86.selectArtifact(ARTIFACTS_109));
    assertEquals(ARTIFACTS_109.get(3), VpxBuild.GL_X64.selectArtifact(ARTIFACTS_109));
    assertEquals(ARTIFACTS_109.get(4), VpxBuild.GL_X86.selectArtifact(ARTIFACTS_109));
    assertNull(VpxBuild.DX9_X64.selectArtifact(ARTIFACTS_109));
  }

  @Test
  void selectArtifact_108() {
    assertEquals(ARTIFACTS_108.get(0), VpxBuild.DX9_X64.selectArtifact(ARTIFACTS_108));
    assertEquals(ARTIFACTS_108.get(1), VpxBuild.DX9_X86.selectArtifact(ARTIFACTS_108));
    assertEquals(ARTIFACTS_108.get(2), VpxBuild.GL_X64.selectArtifact(ARTIFACTS_108));
    assertEquals(ARTIFACTS_108.get(3), VpxBuild.GL_X86.selectArtifact(ARTIFACTS_108));
    assertNull(VpxBuild.BGFX_X64.selectArtifact(ARTIFACTS_108));
  }

  @Test
  void selectArtifact_defaultBuild() {
    // the order of the release page
    List<String> reversed = ARTIFACTS_108.reversed();
    assertEquals(ARTIFACTS_108.get(0), VpxBuild.selectArtifact(null, reversed));
    assertEquals(ARTIFACTS_108.get(2), VpxBuild.selectArtifact(VpxBuild.GL_X64, reversed));
    assertEquals(ARTIFACTS_109.get(0), VpxBuild.selectArtifact(null, ARTIFACTS_109));
    assertEquals(ARTIFACTS_109.get(0), VpxBuild.selectArtifact(VpxBuild.DX9_X64, ARTIFACTS_109));
    assertNull(VpxBuild.selectArtifact(VpxBuild.DX9_X64, List.of("VPinballX74_Minimal.zip")));
  }

  @Test
  void ofExecutable() {
    assertEquals(VpxBuild.DX9_X64, VpxBuild.ofExecutable("VPinballX64.exe", true));
    assertEquals(VpxBuild.DX9_X86, VpxBuild.ofExecutable("VPinballX.exe", true));
    assertEquals(VpxBuild.BGFX_X64, VpxBuild.ofExecutable("VPinballX_BGFX64.exe", false));
    assertEquals(VpxBuild.LEGACY_BGFX_X64, VpxBuild.ofExecutable("VPinballX_BGFX64.exe", true));
    assertEquals(VpxBuild.LEGACY_BGFX_X86, VpxBuild.ofExecutable("VPinballX_BGFX.exe", true));
    assertEquals(VpxBuild.GL_X64, VpxBuild.ofExecutable("VPinballX_GL64.exe", true));
    assertEquals(VpxBuild.GL_X86, VpxBuild.ofExecutable("VPinballX_GL.exe", true));
  }
}
