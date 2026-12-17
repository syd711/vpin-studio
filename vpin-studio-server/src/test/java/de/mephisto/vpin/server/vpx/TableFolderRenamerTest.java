package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.directb2s.ScreenResFrame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class TableFolderRenamerTest {

  @TempDir
  File tablesFolder;

  private File folder;

  @BeforeEach
  void setUp() throws IOException {
    folder = new File(tablesFolder, "Twister");
    file("Twister v1.1.vpx");
    file("Twister v1.1.ini");
    file("pinmame/nvram/twst_405.nv");
  }

  private File file(String name) throws IOException {
    return file(name, name);
  }

  private File file(String name, String content) throws IOException {
    File file = new File(folder, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  private void resFile(String name, File frame) throws IOException {
    file(name, "# V2\n" + "0\n".repeat(16) + frame.getAbsolutePath() + "\n");
  }

  private TreeMap<String, String> snapshot() throws IOException {
    TreeMap<String, String> result = new TreeMap<>();
    try (Stream<Path> paths = Files.walk(tablesFolder.toPath())) {
      for (Path path : paths.filter(Files::isRegularFile).toList()) {
        result.put(tablesFolder.toPath().relativize(path).toString().replace('\\', '/'), Files.readString(path));
      }
    }
    return result;
  }

  @Test
  void renamesDisplaysFilesOfB2SProBackglasses() throws IOException {
    file("Twister.B2SPro");
    file("Twister.B2SPro.displays.xml");
    file("Twister (1).B2SPro.displays.xml");
    file("Twister v1.1.B2SPro.displays.xml");

    new TableFolderRenamer(folder, "Twister (Sega 1996)").rename();

    assertThat(snapshot().keySet()).contains(
        "Twister (Sega 1996)/Twister (Sega 1996).B2SPro",
        "Twister (Sega 1996)/Twister (Sega 1996).B2SPro.displays.xml",
        "Twister (Sega 1996)/Twister (Sega 1996) (1).B2SPro.displays.xml",
        "Twister (Sega 1996)/Twister v1.1.B2SPro.displays.xml");
  }

  @Test
  void renamesFolderAndFilesNamedAfterIt() throws IOException {
    file("Twister.directb2s");
    file("Twister (1).directb2s");
    file("twister.info");
    file("Twister Rules.pdf");
    file("medias/(Wheel) Twister.png");
    file("medias/(PlayField) Twister01.mp4");
    file("medias/(Wheel) Twister v1.1.png");

    new TableFolderRenamer(folder, "Twister (Sega 1996)").rename();

    assertThat(snapshot().keySet()).containsExactlyInAnyOrder(
        "Twister (Sega 1996)/Twister v1.1.vpx",
        "Twister (Sega 1996)/Twister v1.1.ini",
        "Twister (Sega 1996)/pinmame/nvram/twst_405.nv",
        "Twister (Sega 1996)/Twister (Sega 1996).directb2s",
        "Twister (Sega 1996)/Twister (Sega 1996) (1).directb2s",
        "Twister (Sega 1996)/Twister (Sega 1996).info",
        "Twister (Sega 1996)/Twister Rules.pdf",
        "Twister (Sega 1996)/medias/(Wheel) Twister (Sega 1996).png",
        "Twister (Sega 1996)/medias/(PlayField) Twister (Sega 1996)01.mp4",
        "Twister (Sega 1996)/medias/(Wheel) Twister v1.1.png");
  }

  @Test
  void keepsFilesOfATableNamedLikeTheFolder() throws IOException {
    file("Twister.vpx");
    file("Twister.directb2s");
    file("medias/(Wheel) Twister.png");

    new TableFolderRenamer(folder, "New").rename();

    assertThat(snapshot().keySet()).contains("New/Twister.vpx", "New/Twister.directb2s", "New/medias/(Wheel) New.png");
  }

  @Test
  void updatesFramePath() throws IOException {
    File frame = file("_Frames/Twister Frame.png");
    File shared = new File(tablesFolder, "Shared/frame.png");
    resFile("Twister v1.1.res", frame);
    resFile("Other.res", shared);

    new TableFolderRenamer(folder, "New").rename();

    File target = new File(tablesFolder, "New");
    assertThat(ScreenResFrame.readFramePath(new File(target, "Twister v1.1.res"))).isEqualTo(new File(target, "_Frames/Twister Frame.png").getAbsolutePath());
    assertThat(ScreenResFrame.readFramePath(new File(target, "Other.res"))).isEqualTo(shared.getAbsolutePath());
  }

  @Test
  void undoRevertsEverything() throws IOException {
    file("Twister.directb2s");
    file("medias/(Wheel) Twister.png");
    resFile("Twister v1.1.res", file("_Frames/Twister Frame.png"));
    TreeMap<String, String> before = snapshot();

    TableFolderRenamer renamer = new TableFolderRenamer(folder, "New");
    renamer.rename();
    assertThat(snapshot()).isNotEqualTo(before);
    renamer.undo();

    assertThat(snapshot().keySet()).isEqualTo(before.keySet());
    assertThat(ScreenResFrame.readFramePath(new File(folder, "Twister v1.1.res"))).isEqualTo(new File(folder, "_Frames/Twister Frame.png").getAbsolutePath());
  }

  @Test
  void changesTheCase() throws IOException {
    file("Twister.info");
    new TableFolderRenamer(folder, "TWISTER").rename();
    assertThat(tablesFolder.list()).containsExactly("TWISTER");
    assertThat(new File(tablesFolder, "TWISTER").list()).contains("TWISTER.info", "Twister v1.1.vpx");
  }

  @Test
  void existingFolderIsNotTouched() throws IOException {
    Files.createDirectory(new File(tablesFolder, "New").toPath());
    TreeMap<String, String> before = snapshot();
    assertThatThrownBy(() -> new TableFolderRenamer(folder, "New").rename()).isInstanceOf(IOException.class).hasMessageContaining("already exists");
    assertThat(snapshot()).isEqualTo(before);
  }

  @Test
  void existingFileIsNotOverwritten() throws IOException {
    file("Twister.info", "old");
    file("New.info", "existing");
    new TableFolderRenamer(folder, "New").rename();
    assertThat(snapshot()).containsEntry("New/Twister.info", "old").containsEntry("New/New.info", "existing");
  }
}
