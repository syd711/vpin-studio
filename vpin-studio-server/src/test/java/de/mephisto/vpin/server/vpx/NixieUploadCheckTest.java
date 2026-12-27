package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

public class NixieUploadCheckTest {
  private static final String DMD = """
      # comment
      - ScoreView
      \tWidth: 128
      \tHeight: 32
      \tFit: Contain

      \tVisuals:
      \t\t- Picture:
      \t\t\tRect: [0,0,128,32]
      \t\t\tImage: ./back.png
      \t\t- DMD:
      \t\t\tRect: [0,0,128,32]
      \t\t\tStyle: Neon Plasma
      \t\t\tSize: [128, 32]
      \t\t\tGlass:
      \t\t\t\tTint: [1,1,1]
      \t\t\t\tRoughness: 0.15
      \t\t\t\tImage: ./glass.webp
      """;
  private static final String SEGMENTS = """
      - ScoreView
      \tVisuals:
      \t\t- SegDisplay:
      \t\t\tRect: [0,0,310,32]
      \t\t\tSrc: ctrl://default/seg?id=0
      \t\t\tNElements: 16
      """;

  @TempDir
  Path tempDir;

  private Game game;

  @BeforeEach
  void setUp() throws Exception {
    File table = tempDir.resolve("T.vpx").toFile();
    Files.writeString(table.toPath(), "vpx");
    game = new Game();
    game.setGameFile(table);
    game.setGameFileName("T.vpx");
  }

  private static Integer line(String text) {
    NixieUploadCheck.Problem problem = NixieUploadCheck.validate(text);
    return problem != null ? problem.line() : null;
  }

  @Test
  void validFiles() {
    assertThat(line(DMD)).isNull();
    assertThat(line(DMD.replace("\n", "\r\n"))).isNull();
    assertThat(line(DMD.replace("\t", "  "))).isNull();
    assertThat(line(SEGMENTS)).isNull();
    assertThat(line(DMD + "\n" + SEGMENTS + DMD.replace("ScoreView", "Topper"))).isNull();
    // ignored by the plugin
    assertThat(line(DMD.replace("Roughness: 0.15", "Unknown: 1"))).isNull();
  }

  @Test
  void invalidFiles() {
    assertThat(line("")).isZero();
    assertThat(line("# only a comment\n")).isZero();
    assertThat(line("PNG binary")).isEqualTo(1);
    // the plugin does not skip a byte order mark
    assertThat(line("\uFEFF" + SEGMENTS)).isEqualTo(1);
    assertThat(line(DMD.replace("ScoreView", "DMD"))).isEqualTo(2);
    assertThat(line(DMD.replace("Width: 128", "Width: 0"))).isEqualTo(3);
    assertThat(line(DMD.replace("Contain", "Stretch"))).isEqualTo(5);
    assertThat(line(DMD.replace("Neon Plasma", "Blue VFD"))).isEqualTo(13);
    assertThat(line(DMD.replace("Size: [128, 32]", "Size: [128]"))).isEqualTo(14);
    assertThat(line(DMD.replace("\t\t\t\tRoughness", "\t\t\t\t\tRoughness"))).isEqualTo(17);
    // incomplete displays are reported with their first line
    assertThat(line(DMD.replace("\t\t\tSize: [128, 32]\n", ""))).isEqualTo(11);
    assertThat(line(DMD.replace("\t\t\tImage: ./back.png\n", ""))).isEqualTo(8);
    assertThat(line(SEGMENTS.replace("NElements: 16", "NElements: 33"))).isEqualTo(6);
    assertThat(line(SEGMENTS.replace("\t\t\tNElements: 16\n", ""))).isEqualTo(3);
    assertThat(line(SEGMENTS.replace("NElements: 16", "NElements: 2\n\t\t\tXPos: [0,1,2]"))).isEqualTo(7);
    // also in the first of several layouts
    assertThat(line("- ScoreView\n\tVisuals:\n" + SEGMENTS)).isEqualTo(1);
  }

  @Test
  void errorNamesTheLine() throws Exception {
    File file = tempDir.resolve("upload.tmp").toFile();
    Files.writeString(file.toPath(), DMD);
    assertThat(NixieUploadCheck.getError(file, "my.nix")).isNull();
    Files.writeString(file.toPath(), DMD.replace("Contain", "Stretch"));
    assertThat(NixieUploadCheck.getError(file, "my.nix")).contains("my.nix", "5", "Fit: Stretch");
    Files.writeString(file.toPath(), "");
    assertThat(NixieUploadCheck.getError(file, "my.nix")).contains("my.nix");
  }

  @Test
  void warnings() throws Exception {
    assertThat(NixieUploadCheck.getWarning(game)).isNull();

    Files.writeString(tempDir.resolve("T.nix"), DMD);
    assertThat(NixieUploadCheck.getWarning(game)).contains("./back.png, ./glass.webp");
    Files.writeString(tempDir.resolve("back.png"), "image");
    Files.writeString(tempDir.resolve("glass.webp"), "image");
    // without a known ROM, the display can't be checked
    assertThat(NixieUploadCheck.getWarning(game)).isNull();

    game.setRom("afm_113b");
    assertThat(NixieUploadCheck.getWarning(game)).isNull();
    game.setRom("bcats_l5");
    assertThat(NixieUploadCheck.getWarning(game)).contains("bcats_l5");
    game.setLcdTable(true);
    assertThat(NixieUploadCheck.getWarning(game)).isNull();
  }
}
