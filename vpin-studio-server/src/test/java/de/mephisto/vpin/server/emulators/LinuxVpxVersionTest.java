package de.mephisto.vpin.server.emulators;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class LinuxVpxVersionTest {
  private static final int MB = 1024 * 1024;

  @TempDir
  Path folder;

  private File exe(String name, String start, int offset, String text) throws IOException {
    byte[] data = new byte[2 * MB + 5000];
    System.arraycopy(start.getBytes(StandardCharsets.ISO_8859_1), 0, data, 0, start.length());
    System.arraycopy(text.getBytes(StandardCharsets.ISO_8859_1), 0, data, offset, text.length());
    return Files.write(folder.resolve(name), data).toFile();
  }

  @Test
  void readsTheVersion() throws Exception {
    String text = "v10.9.0 Beta (Rev. 7546 (3c0fa80d6), linux BGFX 64bits)";
    // also if the text is split by the end of a block
    for (int offset : new int[]{100, MB - 20, MB + 4 - 20, 2 * MB + 4 - 50, 2 * MB + 4000}) {
      assertThat(LinuxVpxVersion.read(exe("VPinballX_BGFX" + offset, "\u007fELF", offset, text))).as("offset " + offset).isEqualTo("10.9.0.7546");
    }
    assertThat(LinuxVpxVersion.read(exe("VPinballX_GL", "\u007fELF", 100, "v10.8.0 Final (Rev. 9999 (unknown), linux GL 64bits)"))).isEqualTo("10.8.0");
  }

  @Test
  void ignoresOtherFiles() throws Exception {
    assertThat(LinuxVpxVersion.read(exe("other", "\u007fELF", 100, "10.9.0.7546"))).isNull();
    assertThat(LinuxVpxVersion.read(exe("launcher.sh", "#!/bin/sh", 100, "v10.9.0 Beta (Rev. 7546 (3c0fa80d6)"))).isNull();
  }

  @Test
  void findsTheExecutable() throws Exception {
    File installation = folder.toFile();
    assertThat(EmulatorVersion.findLinuxVpxExe(null, installation)).isNull();

    String text = "v10.9.0 Beta (Rev. 7546 (3c0fa80d6), linux BGFX 64bits)";
    File launcher = exe("start.sh", "#!/bin/sh", 100, "exec VPinballX_BGFX");
    File unknown = exe("VPinballX_BGFX", "\u007fELF", 100, "unknown");
    assertThat(EmulatorVersion.findLinuxVpxExe(launcher, installation)).isEqualTo(unknown);
    File renamed = exe("VPinballX_10.9", "\u007fELF", 100, text);
    assertThat(EmulatorVersion.findLinuxVpxExe(launcher, installation)).isEqualTo(renamed);
    File configured = exe("vpx", "\u007fELF", 100, text);
    assertThat(EmulatorVersion.findLinuxVpxExe(configured, installation)).isEqualTo(configured);
  }

  @Test
  void prefersTheConfiguredExecutable() throws Exception {
    Files.createFile(folder.resolve("VPinballX.ini"));
    File installation = folder.toFile();
    File bgfx = new File(installation, "VPinballX_BGFX");
    File launcher = new File(installation, "start.sh");
    assertThat(EmulatorVersion.getLinuxCandidates(null, installation)).startsWith(bgfx);
    assertThat(EmulatorVersion.getLinuxCandidates(launcher, installation)).startsWith(launcher, bgfx);

    File renamed = Files.createFile(folder.resolve("VPinballX_10.9")).toFile();
    assertThat(EmulatorVersion.getLinuxCandidates(null, installation)).isEqualTo(List.of(bgfx,
        new File(installation, "VPinballX_GL"), new File(installation, "VPinballX")));
    assertThat(EmulatorVersion.getRenamedLinuxVpxExes(installation)).containsExactly(renamed);
  }
}
