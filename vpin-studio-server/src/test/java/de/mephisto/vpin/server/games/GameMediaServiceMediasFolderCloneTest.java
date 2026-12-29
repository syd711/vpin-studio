package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.frontend.popper.PinUPConnector;
import de.mephisto.vpin.server.frontend.popper.PinUPMediaAccessStrategyNext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Copies between an emulator with a media folder and one without, which uses the medias folder of the table.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class GameMediaServiceMediasFolderCloneTest {

  @TempDir
  File tempDir;

  @Mock
  private FrontendService frontendService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @InjectMocks
  private GameMediaService gameMediaService;

  private final MediaAccessStrategy strategy = new PinUPMediaAccessStrategyNext(mock(PinUPConnector.class));

  @BeforeEach
  void setUp() {
    FrontendConnector connector = mock(FrontendConnector.class);
    when(connector.getMediaAccessStrategy()).thenReturn(strategy);
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    Frontend frontend = new Frontend();
    frontend.setSupportedScreens(List.of(VPinScreen.values()));
    when(frontendService.getFrontend()).thenReturn(frontend);
    when(frontendService.getMediaFolder(any(), any(), any(), anyBoolean()))
        .thenAnswer(i -> strategy.getGameMediaFolder(i.getArgument(0), i.getArgument(1), i.getArgument(2), i.getArgument(3)));
    when(frontendService.getMediaFiles(any(), any()))
        .thenAnswer(i -> strategy.getScreenMediaFiles(i.getArgument(0), i.getArgument(1), null));
  }

  private Game game(int id, String fileName, String mediaDirectory) throws IOException {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(id);
    emulator.setType(EmulatorType.VisualPinball);
    emulator.setMediaDirectory(mediaDirectory);
    emulator.setGamesDirectory(new File(tempDir, "tables" + id).getAbsolutePath());
    emulator.setPerTableFileStructureSupported(true);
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
    Files.writeString(file.toPath(), path);
    return file;
  }

  @Test
  void copiesFrontendMediaIntoTheMediasFolder() throws IOException {
    Game original = game(1, "24.vpx", new File(tempDir, "POPMedia").getAbsolutePath());
    Game clone = game(2, "24 (Stern)/24.vpx", "");
    FrontendMedia media = new FrontendMedia();
    media.getMedia().put("Topper", List.of(FrontendMediaItem.forGame(1, VPinScreen.Topper, write("POPMedia/Topper/24.mp4"))));
    media.getMedia().put("Menu", List.of(FrontendMediaItem.forGame(1, VPinScreen.Menu, write("POPMedia/Menu/24.mp4"))));
    when(frontendService.getGameMedia(original)).thenReturn(media);

    assertThat(gameMediaService.cloneGameMedia(original, clone)).isTrue();
    assertThat(new File(tempDir, "tables2/24 (Stern)/medias").list())
        .containsExactlyInAnyOrder("(Topper) 24 (Stern).mp4", "(ScoreView) 24 (Stern).mp4");
  }

  @Test
  void copiesTheMediasFolderIntoTheFrontendMedia() throws IOException {
    Game original = game(1, "24 (Stern)/24.vpx", null);
    write("tables1/24 (Stern)/medias/(Topper) 24 (Stern).mp4");
    Game clone = game(2, "24 (Stern)/24.vpx", new File(tempDir, "POPMedia").getAbsolutePath());

    assertThat(gameMediaService.cloneGameMedia(original, clone)).isTrue();
    assertThat(new File(tempDir, "POPMedia/Topper/24.mp4")).exists();

    // existing media is kept, so the original must be kept too
    assertThat(gameMediaService.cloneGameMedia(original, clone)).isFalse();
  }

  @Test
  void keepsTheOriginalWithoutAPlaceForTheMedia() throws IOException {
    Game original = game(1, "24 (Stern)/24.vpx", null);
    write("tables1/24 (Stern)/medias/(Topper) 24 (Stern).mp4");
    Game clone = game(2, "24.vpx", "");

    assertThat(gameMediaService.cloneGameMedia(original, clone)).isFalse();
  }
}
