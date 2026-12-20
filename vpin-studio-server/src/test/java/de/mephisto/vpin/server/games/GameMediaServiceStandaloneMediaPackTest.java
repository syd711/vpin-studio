package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Standalone mode has no FullDMD screen, the DMD screen is the score view of VPX 10.9.
 */
public class GameMediaServiceStandaloneMediaPackTest {

  private static class TestAnalysis extends UploaderAnalysis {
    TestAnalysis(String... fileNames) {
      super(true, new File("backup.vpa"));
      for (String fileName : fileNames) {
        analyze(fileName, false, 0);
      }
    }
  }

  private UploaderAnalysis analysis(String... fileNames) {
    return new TestAnalysis(fileNames);
  }

  @Test
  void popperBackup_fullDmdMediaWins() {
    UploaderAnalysis analysis = analysis("Screens/DMD/Twister.mp4", "Screens/Menu/Twister.mp4", "Screens/BackGlass/Twister.png");

    assertThat(GameMediaService.getStandaloneMediaPackFiles(analysis, VPinScreen.DMD)).containsExactly("Screens/Menu/Twister.mp4");
    assertThat(GameMediaService.getStandaloneMediaPackFiles(analysis, VPinScreen.BackGlass)).containsExactly("Screens/BackGlass/Twister.png");
  }

  @Test
  void popperBackup_dmdMediaWithoutFullDmdMedia() {
    UploaderAnalysis analysis = analysis("Screens/DMD/Twister.mp4");

    assertThat(GameMediaService.getStandaloneMediaPackFiles(analysis, VPinScreen.DMD)).containsExactly("Screens/DMD/Twister.mp4");
  }

  @Test
  void standaloneBackup_keepsAllScoreViewMedia() {
    // a Standalone backup has its "(FullDMD)" files in "Screens/DMD" too
    UploaderAnalysis analysis = analysis("Screens/DMD/(ScoreView) Twister.mp4", "Screens/DMD/(FullDMD) Twister.mp4");

    assertThat(GameMediaService.getStandaloneMediaPackFiles(analysis, VPinScreen.DMD))
        .containsExactlyInAnyOrder("Screens/DMD/(ScoreView) Twister.mp4", "Screens/DMD/(FullDMD) Twister.mp4");
  }
}
