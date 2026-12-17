package de.mephisto.vpin.server.directb2s;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

public class BackglassDisplaysFileTest {

  @TempDir
  File folder;

  private File backglass(String name, String displays) throws IOException {
    File file = new File(folder, name);
    if (displays != null) {
      Files.writeString(BackglassDisplaysFile.of(file).toPath(), displays);
    }
    return file;
  }

  private String displays(File backglass) throws IOException {
    File file = BackglassDisplaysFile.of(backglass);
    return file.exists() ? Files.readString(file.toPath()) : null;
  }

  @Test
  void renameReplacesLeftovers() throws IOException {
    File source = backglass("Twister.B2SPro", "a");
    File target = backglass("Twister VPW.B2SPro", "leftover");

    BackglassDisplaysFile.renamed(source, target);
    assertThat(displays(source)).isNull();
    assertThat(displays(target)).isEqualTo("a");

    BackglassDisplaysFile.renamed(source, target);
    assertThat(displays(target)).isEqualTo("a");
  }

  @Test
  void swap() throws IOException {
    File main = backglass("Twister.B2SPro", "main");
    File version = backglass("Twister (1).B2SPro", "version");
    BackglassDisplaysFile.swapped(main, version);
    assertThat(displays(main)).isEqualTo("version");
    assertThat(displays(version)).isEqualTo("main");

    BackglassDisplaysFile.deleted(main);
    assertThat(displays(main)).isNull();
    BackglassDisplaysFile.swapped(main, version);
    assertThat(displays(main)).isEqualTo("main");
    assertThat(displays(version)).isNull();
  }

  @Test
  void copy() throws IOException {
    File source = backglass("Twister.B2SPro", "a");
    File target = backglass("Copy.B2SPro", null);
    BackglassDisplaysFile.copied(source, target);
    BackglassDisplaysFile.copied(source, source);
    assertThat(displays(source)).isEqualTo("a");
    assertThat(displays(target)).isEqualTo("a");
  }

  @Test
  void backglassFileName() {
    assertThat(BackglassDisplaysFile.toBackglassFileName("Twister (1).B2SPro.displays.xml")).isEqualTo("Twister (1).B2SPro");
    assertThat(BackglassDisplaysFile.toBackglassFileName("Twister.displays.xml")).isEqualTo("Twister.displays.xml");
    assertThat(BackglassDisplaysFile.toBackglassFileName("Twister.B2SPro")).isEqualTo("Twister.B2SPro");
  }
}
