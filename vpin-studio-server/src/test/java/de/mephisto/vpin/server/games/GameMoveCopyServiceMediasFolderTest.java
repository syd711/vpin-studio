package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

public class GameMoveCopyServiceMediasFolderTest {

  @TempDir
  File tablesFolder;

  private File file(File folder, String name, String content) throws IOException {
    File file = new File(folder, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  @Test
  void copyMediasFolder_renamesTheMediaForTheNewFolderName() throws IOException {
    File source = new File(tablesFolder, "Medieval Madness/medias");
    File target = new File(tablesFolder, "Medieval Madness_1/medias");
    file(source, "(Playfield) Medieval Madness.mp4", "pf");
    file(source, "(Wheel) Medieval Madness01.png", "wheel");
    file(source, "notes.txt", "notes");
    file(source, "vsthumbs/(Wheel) Medieval Madness.png", "backup");

    int count = GameMoveCopyService.copyMediasFolder(source, target, "Medieval Madness", "Medieval Madness_1");

    assertThat(count).isEqualTo(3);
    assertThat(new File(target, "(Playfield) Medieval Madness_1.mp4")).hasContent("pf");
    assertThat(new File(target, "(Wheel) Medieval Madness_101.png")).hasContent("wheel");
    assertThat(new File(target, "notes.txt")).hasContent("notes");
    assertThat(new File(target, "(Playfield) Medieval Madness.mp4")).doesNotExist();
    assertThat(new File(target, "vsthumbs")).doesNotExist();
  }

  @Test
  void copyMediasFolder_keepsExistingFiles() throws IOException {
    File source = new File(tablesFolder, "Medieval Madness/medias");
    File target = new File(tablesFolder, "MM/medias");
    file(source, "(Playfield) Medieval Madness.mp4", "old");
    file(target, "(Playfield) MM.mp4", "cloned");

    assertThat(GameMoveCopyService.copyMediasFolder(source, target, "Medieval Madness", "MM")).isZero();
    assertThat(new File(target, "(Playfield) MM.mp4")).hasContent("cloned");
  }
}
