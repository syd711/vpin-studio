package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class GameMoveCopyServiceParkedBackglassTest {

  private static final String B2S = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\r\n<DirectB2SData Version=\"1.2\">\r\n</DirectB2SData>";

  @TempDir
  Path tempDir;

  private File write(String name, String content) throws Exception {
    File file = tempDir.resolve(name).toFile();
    Files.writeString(file.toPath(), content);
    return file;
  }

  @Test
  void parkedBackglassesAreFoundByTheirContent() throws Exception {
    File bg = write("Attack from Mars (Bally 1995).BG", B2S);
    File bak = write("Attack from Mars (Bally 1995).directb2s.bak", B2S);
    File pro = write("Attack from Mars (Bally 1995).B2SPro.disabled", B2S);
    write("Attack from Mars (Bally 1995).directb2s", B2S);
    write("Attack from Mars (Bally 1995) (1).directb2s", B2S);
    write("Attack from Mars (Bally 1995).vpx", "not xml");
    write("Attack from Mars (Bally 1995).ini", "[TableOverride]");
    write("Attack from Mars (Bally 1995).txt", "readme");
    write("Medieval Madness.BG", B2S);

    List<GameMoveCopyService.ParkedBackglass> parked = GameMoveCopyService.findParkedBackglasses(tempDir.toFile(), "Attack from Mars (Bally 1995)");

    assertThat(parked).extracting(GameMoveCopyService.ParkedBackglass::file).containsExactly(pro, bg, bak);
    assertThat(parked).extracting(GameMoveCopyService.ParkedBackglass::suffix).containsExactly(".B2SPro.disabled", ".BG", ".directb2s.bak");
    assertThat(parked).extracting(GameMoveCopyService.ParkedBackglass::type)
        .containsExactly(BackglassFileType.B2SPRO, BackglassFileType.DIRECTB2S, BackglassFileType.DIRECTB2S);
  }

  @Test
  void bothBaseNamesAreSearchedOnce() throws Exception {
    File bg = write("AFM.BG", B2S);

    assertThat(GameMoveCopyService.findParkedBackglasses(tempDir.toFile(), "AFM", "afm", null))
        .extracting(GameMoveCopyService.ParkedBackglass::file).containsExactly(bg);
  }
}
