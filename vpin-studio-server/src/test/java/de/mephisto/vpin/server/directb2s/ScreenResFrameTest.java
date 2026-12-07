package de.mephisto.vpin.server.directb2s;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ScreenResFrameTest {

  @TempDir
  File tmp;

  private File writeRes(File folder, String baseName, String framePath) throws IOException {
    folder.mkdirs();
    File res = new File(folder, baseName + ".res");
    String content = String.join("\n",
        "# V2.0",
        "# Playfield",
        "1920", "1080",
        "# Backglass",
        "1280", "1024", "2", "0", "0",
        "# DMD",
        "512", "128", "100", "800", "0",
        "# Background",
        "0", "0", "1920", "1080",
        framePath) + "\n";
    Files.writeString(res.toPath(), content, StandardCharsets.UTF_8);
    return res;
  }

  private File writeFrame(File b2sFolder, String name) throws IOException {
    File folder = new File(b2sFolder, ScreenResFrame.FRAMES_FOLDER);
    folder.mkdirs();
    File frame = new File(folder, name);
    Files.writeString(frame.toPath(), "png " + name);
    return frame;
  }

  @Test
  void readsFrameAfterCommentsAndVersion() throws IOException {
    File res = writeRes(tmp, "Table", "C:\\frames\\x.png");
    assertThat(ScreenResFrame.readFramePath(res)).isEqualTo("C:\\frames\\x.png");
  }

  @Test
  void noFrameValue() throws IOException {
    File res = new File(tmp, "Short.res");
    Files.writeString(res.toPath(), "# V2.0\n1920\n1080\n");
    assertThat(ScreenResFrame.readFramePath(res)).isNull();
    assertThat(ScreenResFrame.relocateFrame(res, null, new File(tmp, "Short.directb2s"), false)).isNull();
  }

  @Test
  void frameName() {
    assertThat(ScreenResFrame.frameName("Old STRETCH.png", "Old", "New")).isEqualTo("New STRETCH.png");
    assertThat(ScreenResFrame.frameName("New frame.png", "Old", "New")).isEqualTo("New frame.png");
    assertThat(ScreenResFrame.frameName("frame.png", null, "New")).isEqualTo("New frame.png");
  }

  @Test
  void copyToOtherFolder() throws IOException {
    File source = new File(tmp, "emu1");
    File target = new File(tmp, "emu2");
    File frame = writeFrame(source, "Table STRETCH.png");
    writeRes(source, "Table", frame.getAbsolutePath());
    File targetRes = writeRes(target, "Table", frame.getAbsolutePath());

    File result = ScreenResFrame.relocateFrame(targetRes, new File(source, "Table.directb2s"), new File(target, "Table.directb2s"), false);

    File expected = new File(target, "_Frames/Table STRETCH.png");
    assertThat(result).isEqualTo(expected.getAbsoluteFile());
    assertThat(expected).exists();
    assertThat(frame).exists();
    assertThat(ScreenResFrame.readFramePath(targetRes)).isEqualTo(expected.getAbsolutePath());

    // all other lines are kept
    List<String> lines = Files.readAllLines(targetRes.toPath());
    assertThat(lines).hasSize(22);
    assertThat(lines.get(0)).isEqualTo("# V2.0");
    assertThat(lines.get(20)).isEqualTo("1080");
  }

  @Test
  void renameMovesFrame() throws IOException {
    File frame = writeFrame(tmp, "Old STRETCH.png");
    File res = writeRes(tmp, "New", frame.getAbsolutePath());

    ScreenResFrame.relocateFrame(res, new File(tmp, "Old.directb2s"), new File(tmp, "New.directb2s"), true);

    File expected = new File(tmp, "_Frames/New STRETCH.png");
    assertThat(expected).exists();
    assertThat(frame).doesNotExist();
    assertThat(ScreenResFrame.readFramePath(res)).isEqualTo(expected.getAbsolutePath());
  }

  @Test
  void renameKeepsFrameUsedByOtherRes() throws IOException {
    File frame = writeFrame(tmp, "Old STRETCH.png");
    writeRes(tmp, "Other", frame.getAbsolutePath());
    File res = writeRes(tmp, "New", frame.getAbsolutePath());

    ScreenResFrame.relocateFrame(res, new File(tmp, "Old.directb2s"), new File(tmp, "New.directb2s"), true);

    assertThat(frame).exists();
    assertThat(new File(tmp, "_Frames/New STRETCH.png")).exists();
  }

  @Test
  void foreignFrameIsKept() throws IOException {
    File shared = new File(tmp, "shared/frame.png");
    shared.getParentFile().mkdirs();
    Files.writeString(shared.toPath(), "png");
    File target = new File(tmp, "emu2");
    File res = writeRes(target, "Table", shared.getAbsolutePath());

    File result = ScreenResFrame.relocateFrame(res, new File(tmp, "emu1/Table.directb2s"), new File(target, "Table.directb2s"), false);

    assertThat(result).isEqualTo(shared);
    assertThat(ScreenResFrame.readFramePath(res)).isEqualTo(shared.getAbsolutePath());
    assertThat(new File(target, ScreenResFrame.FRAMES_FOLDER)).doesNotExist();
  }

  @Test
  void missingFrameIsFoundInFramesFolder() throws IOException {
    File frame = writeFrame(tmp, "Table STRETCH.png");
    File res = writeRes(tmp, "Table", "D:\\Other Cabinet\\Tables\\_Frames\\Table STRETCH.png");

    File result = ScreenResFrame.relocateFrame(res, null, new File(tmp, "Table.directb2s"), false);

    assertThat(result).isEqualTo(frame.getAbsoluteFile());
    assertThat(ScreenResFrame.readFramePath(res)).isEqualTo(frame.getAbsolutePath());
  }

  @Test
  void installFrameFromArchive() throws IOException {
    File extracted = new File(tmp, "extracted.png");
    Files.writeString(extracted.toPath(), "png");
    File tables = new File(tmp, "tables");
    File res = writeRes(tables, "New", "D:\\Tables\\_Frames\\Old STRETCH.png");

    File installed = ScreenResFrame.installFrame(res, extracted, "Old STRETCH.png", "Old", new File(tables, "New.directb2s"));

    assertThat(installed).isEqualTo(new File(tables, "_Frames/New STRETCH.png").getAbsoluteFile());
    assertThat(installed).exists();
    assertThat(ScreenResFrame.readFramePath(res)).isEqualTo(installed.getAbsolutePath());
  }

  @Test
  void frameToDelete() throws IOException {
    File frame = writeFrame(tmp, "Table STRETCH.png");
    File res = writeRes(tmp, "Table", frame.getAbsolutePath());
    assertThat(ScreenResFrame.getFrameToDelete(res)).isEqualTo(frame);

    File other = writeRes(tmp, "Other", frame.getAbsolutePath());
    assertThat(ScreenResFrame.getFrameToDelete(res)).isNull();

    other.delete();
    ScreenResFrame.deleteFrame(ScreenResFrame.getFrameToDelete(res));
    assertThat(frame).doesNotExist();
    assertThat(frame.getParentFile()).doesNotExist();
  }
}
