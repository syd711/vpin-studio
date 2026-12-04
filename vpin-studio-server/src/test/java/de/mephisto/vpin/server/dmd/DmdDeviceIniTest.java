package de.mephisto.vpin.server.dmd;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class DmdDeviceIniTest {
  private static final String CONTENT = "﻿[global]\r\n; how to scale\r\nvni.key = abc\r\n\r\n; the virtual DMD\r\n[virtualdmd]\r\nenabled = true ; inline\r\nleft = 10.6\r\nuseregistry =\r\n\r\n; alphanumeric\r\n[alphanumeric]\r\nenabled=false\r\n";

  @TempDir
  Path tempDir;

  private File file;

  @BeforeEach
  void setup() throws Exception {
    file = tempDir.resolve("DmdDevice.ini").toFile();
    Files.writeString(file.toPath(), CONTENT);
  }

  @Test
  void reads() throws Exception {
    DmdDeviceIni ini = DmdDeviceIni.read(file);

    assertThat(ini.get("global", "vni.key")).isEqualTo("abc");
    assertThat(ini.getBoolean("virtualdmd", "enabled")).isTrue();
    assertThat(ini.getInt("virtualdmd", "left")).isEqualTo(10);
    assertThat(ini.getBoolean("virtualdmd", "useregistry")).isNull();
    assertThat(ini.getBoolean("alphanumeric", "enabled")).isFalse();
    assertThat(ini.get("missing", "enabled")).isNull();
    assertThat(ini.get(null, "enabled")).isNull();
  }

  @Test
  void onlyChangesTheGivenLines() throws Exception {
    DmdDeviceIni ini = DmdDeviceIni.read(file);
    ini.set("virtualdmd", "enabled", false);
    ini.set("virtualdmd", "top", 5);
    ini.set("My Game 1.0 (2019)", "virtualdmd left", 7);
    ini.save();

    assertThat(Files.readString(file.toPath())).isEqualTo(CONTENT
        .replace("enabled = true ; inline", "enabled = false ; inline")
        .replace("useregistry =\r\n", "useregistry =\r\ntop = 5\r\n")
        + "\r\n[My Game 1.0 (2019)]\r\nvirtualdmd left = 7\r\n");
    assertThat(DmdDeviceIni.read(file).getInt("My Game 1.0 (2019)", "virtualdmd left")).isEqualTo(7);
  }

  @Test
  void doesNotWriteWithoutChanges() throws Exception {
    assertThat(file.setLastModified(1_000_000_000L)).isTrue();

    DmdDeviceIni ini = DmdDeviceIni.read(file);
    ini.set("virtualdmd", "enabled", true);
    ini.remove("virtualdmd", "missing");
    ini.save();

    assertThat(file.lastModified()).isEqualTo(1_000_000_000L);
  }

  @Test
  void removeSectionKeepsTheCommentOfTheNextOne() throws Exception {
    DmdDeviceIni ini = DmdDeviceIni.read(file);
    ini.removeSection("virtualdmd");
    ini.removeSection("missing");
    ini.save();

    assertThat(Files.readString(file.toPath())).isEqualTo("﻿[global]\r\n; how to scale\r\nvni.key = abc\r\n\r\n; the virtual DMD\r\n; alphanumeric\r\n[alphanumeric]\r\nenabled=false\r\n");
  }

  @Test
  void refusesBlankSections() throws Exception {
    DmdDeviceIni ini = DmdDeviceIni.read(file);

    assertThatThrownBy(() -> ini.set("", "enabled", true)).isInstanceOf(IllegalArgumentException.class);
  }
}
