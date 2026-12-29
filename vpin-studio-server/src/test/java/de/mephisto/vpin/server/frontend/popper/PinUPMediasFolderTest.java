package de.mephisto.vpin.server.frontend.popper;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Emulators of PinUP Popper without a media folder.
 */
public class PinUPMediasFolderTest {

  @TempDir
  File tempDir;

  private PinUPMediaAccessStrategy strategy;

  @BeforeEach
  void setUp() {
    strategy = new PinUPMediaAccessStrategyNext(mock(PinUPConnector.class));
  }

  private Game game(int id, String fileName, String mediaDirectory, boolean perTable) throws IOException {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(id);
    emulator.setType(EmulatorType.VisualPinball);
    emulator.setMediaDirectory(mediaDirectory);
    emulator.setGamesDirectory(new File(tempDir, "tables" + id).getAbsolutePath());
    emulator.setPerTableFileStructureSupported(perTable);
    Game game = new Game();
    game.setId(id);
    game.setGameFileName(fileName);
    game.setGameName("24");
    game.setEmulator(emulator);
    game.setEmulatorId(id);
    game.setGameFile(write("tables" + id + "/" + fileName));
    return game;
  }

  private File write(String path) throws IOException {
    File file = new File(tempDir, path);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), "x");
    return file;
  }

  @Test
  void readsAndWritesTheMediasFolder() throws IOException {
    for (String mediaDirectory : new String[]{null, "", " "}) {
      Game game = game(1, "24 (Stern)/24.vpx", mediaDirectory, true);
      File topper = write("tables1/24 (Stern)/medias/(Topper) 24 (Stern).mp4");
      File scoreView = write("tables1/24 (Stern)/medias/(ScoreView) 24 (Stern).png");

      assertThat(strategy.isUsingMediasFolder(game)).isTrue();
      assertThat(strategy.getScreenMediaFiles(game, VPinScreen.Topper, null)).containsExactly(topper);
      assertThat(strategy.getScreenMediaFiles(game, VPinScreen.DMD, null)).containsExactly(scoreView);
      assertThat(strategy.isMediaMissing(game, VPinScreen.Menu, null)).isFalse();
      assertThat(strategy.createMedia(game, VPinScreen.Wheel, "png", false))
          .isEqualTo(new File(tempDir, "tables1/24 (Stern)/medias/(Wheel) 24 (Stern).png"));
    }
  }

  @Test
  void neverResolvesAnEmptyMediaFolder() throws IOException {
    for (Game game : new Game[]{game(1, "24.vpx", "", true), game(2, "24/24.vpx", null, false)}) {
      assertThat(strategy.isUsingMediasFolder(game)).isFalse();
      assertThat(strategy.getGameMediaFolder(game, VPinScreen.Topper, null, true)).isNull();
      assertThat(strategy.getEmulatorMediaFolder(game.getEmulator(), VPinScreen.Topper)).isNull();
      assertThat(strategy.getScreenMediaFiles(game, VPinScreen.Topper, null)).isEmpty();
      assertThat(strategy.deleteMedia(game, VPinScreen.Topper)).isTrue();
      assertThatThrownBy(() -> strategy.createMedia(game, VPinScreen.Topper, "mp4", false)).isInstanceOf(UnsupportedOperationException.class);
    }
  }

  @Test
  void mediaFolderIsStillUsedIfSet() throws IOException {
    File media = new File(tempDir, "POPMedia");
    Game game = game(1, "24 (Stern)/24.vpx", media.getAbsolutePath(), true);
    write("tables1/24 (Stern)/medias/(Topper) 24 (Stern).mp4");

    assertThat(strategy.isUsingMediasFolder(game)).isFalse();
    assertThat(strategy.getScreenMediaFiles(game, VPinScreen.Topper, null)).isEmpty();
    assertThat(strategy.createMedia(game, VPinScreen.Topper, "mp4", false)).isEqualTo(new File(media, "Topper/24.mp4"));
  }

  @Test
  void copiedTableDoesNotShareTheMediaOfTheOriginal() throws IOException {
    Game original = game(1, "24.vpx", new File(tempDir, "POPMedia").getAbsolutePath(), false);
    Game copy = game(2, "24 (Stern)/24.vpx", "", true);

    assertThat(strategy.isSharingMedia(original, copy)).isFalse();
    assertThat(strategy.isSharingMedia(copy, original)).isFalse();
  }
}
