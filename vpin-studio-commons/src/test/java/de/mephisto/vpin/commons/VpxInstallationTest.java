package de.mephisto.vpin.commons;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class VpxInstallationTest {

  @TempDir
  File root;

  private final Map<File, String> versions = new HashMap<>();

  private File exe(String folder, String name, String version) throws IOException {
    File exe = new File(new File(root, folder), name);
    exe.getParentFile().mkdirs();
    assertTrue(exe.createNewFile());
    versions.put(exe, version);
    return exe;
  }

  private List<String> names(VpxInstallation installation) {
    return installation.executables().stream().map(VpxInstallation.Executable::name).toList();
  }

  @Test
  void mixedFolder_newestMinorVersionFirst() throws IOException {
    exe("VisualPinball", "VPinballX64.exe", "10.8.0.2051");
    exe("VisualPinball", "VPinballX.exe", "10.8.0.2058");
    exe("VisualPinball", "VPinballX_BGFX64.exe", "10.9.0.7468");
    exe("VisualPinball", "VPinballX107_64bit.exe", "10.7.4.0");
    exe("VisualPinball", "VPinballX64_10_8_0.exe", "10.8.1.3155");
    exe("VisualPinball", "VPinballX_unknown.exe", null);
    exe("VisualPinball", "vpinballxPOV.exe", "10.9.0.7468");
    exe("VisualPinball", "VPinball995.exe", "9.9.5.0");

    VpxInstallation installation = VpxInstallation.of(new File(root, "VisualPinball"), versions::get);
    assertNotNull(installation);
    assertEquals(List.of("VPinballX_BGFX64.exe", "VPinballX64.exe", "VPinballX.exe", "VPinballX64_10_8_0.exe",
        "VPinballX107_64bit.exe", "VPinballX_unknown.exe"), names(installation));
    assertEquals("VPinballX64.exe", installation.getDefaultExecutable().name());
  }

  @Test
  void renamedExecutableOnly() throws IOException {
    exe("vpx", "VPinballX64_10.9.exe", "10.9.0.7468");
    VpxInstallation installation = VpxInstallation.of(new File(root, "vpx"), versions::get);
    assertNotNull(installation);
    assertNull(installation.getDefaultExecutable());
  }

  @Test
  void noVpx() throws IOException {
    exe("vp9", "VPinball995.exe", "9.9.5.0");
    assertNull(VpxInstallation.of(new File(root, "vp9"), versions::get));
    assertNull(VpxInstallation.of(new File(root, "missing"), versions::get));
    assertNull(VpxInstallation.of(null, versions::get));
  }

  @Test
  void find_siblingsOfTheRegisteredInstallation_newestFirst() throws IOException {
    File registered = exe("VisualPinball", "VPinballX64.exe", "10.8.0.2051");
    exe("VisualPinball109", "VPinballX_BGFX64.exe", "10.9.0.7468");
    exe("Visual Pinball X 10.7", "VPinballX.exe", "10.7.4.0");
    exe("Visual Pinball Infinite", "vpi-app.exe", "1.0.0.0");
    exe("Other", "VPinballX64.exe", "10.9.0.7468");

    List<VpxInstallation> found = VpxInstallation.find(List.of(registered), List.of(root), versions::get);
    assertEquals(List.of("VisualPinball109", "VisualPinball", "Visual Pinball X 10.7"),
        found.stream().map(i -> i.folder().getName()).toList());
  }
}
