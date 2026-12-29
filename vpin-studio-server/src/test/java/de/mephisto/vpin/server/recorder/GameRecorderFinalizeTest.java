package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.recorder.RecorderSettings;
import de.mephisto.vpin.restclient.recorder.RecordingData;
import de.mephisto.vpin.restclient.recorder.RecordingScreenOptions;
import de.mephisto.vpin.restclient.recorder.RecordingWriteMode;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests how the recorded videos are moved into the media folder for the different write modes.
 */
public class GameRecorderFinalizeTest {

  @TempDir
  Path tempDir;

  private File mediaFolder;
  private Game game;
  private GameRecorder gameRecorder;

  @BeforeEach
  public void setUp() throws IOException {
    mediaFolder = Files.createDirectory(tempDir.resolve("media")).toFile();
    game = new Game();
    game.setGameName("Attack");
    game.setGameDisplayName("Attack");

    MediaAccessStrategy strategy = mock(MediaAccessStrategy.class);
    when(strategy.getGameMediaFolder(any(), any(), any(), anyBoolean())).thenReturn(mediaFolder);
    when(strategy.getScreenMediaFiles(any(), any(), any())).thenAnswer(invocation -> {
      File[] files = mediaFolder.listFiles((dir, name) -> name.matches("Attack\\d{0,2}\\..*"));
      return files != null ? Arrays.asList(files) : Collections.emptyList();
    });
    // same naming as DefaultMediaAccessStrategy
    when(strategy.createMedia(any(Game.class), any(), anyString(), anyBoolean())).thenAnswer(invocation -> {
      String suffix = invocation.getArgument(2);
      boolean append = invocation.getArgument(3);
      File out = new File(mediaFolder, "Attack." + suffix);
      int index = 1;
      while (append && out.exists()) {
        out = new File(mediaFolder, "Attack" + (index <= 9 ? "0" + index : String.valueOf(index)) + "." + suffix);
        index++;
      }
      return out;
    });

    FrontendConnector frontend = mock(FrontendConnector.class);
    when(frontend.getMediaAccessStrategy()).thenReturn(strategy);
    gameRecorder = new GameRecorder(frontend, game, new RecorderSettings(), new RecordingData(), Collections.emptyList());
  }

  @Test
  public void testOverwriteInSharedFolderKeepsOtherMedia() throws IOException {
    write("Attack.mp4", "old");
    write("Attack01.mp4", "media of another table");
    File target = new File(mediaFolder, "Attack.mp4");
    MediaAccessStrategy strategy = mock(MediaAccessStrategy.class);
    when(strategy.isMediaFolderShared(any())).thenReturn(true);
    when(strategy.getDefaultMediaFile(any(), any(), any())).thenReturn(target);
    when(strategy.createReplacement(any(), any(), anyString())).thenReturn(target);
    when(strategy.getObsoleteMedia(any(), any(), any(), any())).thenReturn(Collections.emptyList());
    FrontendConnector frontend = mock(FrontendConnector.class);
    when(frontend.getMediaAccessStrategy()).thenReturn(strategy);
    gameRecorder = new GameRecorder(frontend, game, new RecorderSettings(), new RecordingData(), Collections.emptyList());

    gameRecorder.addRecordingResult(result("new", RecordingWriteMode.overwrite));
    assertThat(gameRecorder.finalizeRecordings()).isEmpty();
    assertThat(Files.readString(target.toPath())).isEqualTo("new");
    assertThat(new File(mediaFolder, "Attack01.mp4")).hasContent("media of another table");
  }

  @Test
  public void testClosedEmulatorKeepsExistingMedia() throws IOException {
    write("Attack.mp4", "old");
    RecordingResult result = result("desktop", RecordingWriteMode.overwrite);
    result.setEmulatorExited(true);
    gameRecorder.addRecordingResult(result);

    assertThat(gameRecorder.finalizeRecordings()).containsExactly(VPinScreen.PlayField.name());
    assertThat(gameRecorder.isEmulatorExited()).isTrue();
    assertThat(new File(mediaFolder, "Attack.mp4")).hasContent("old");
  }

  @Test
  public void testSkippedScreenIsNoFailure() throws IOException {
    write("Attack.mp4", "old");
    RecordingResult result = result("", RecordingWriteMode.overwrite);
    result.setExitCode(-1);
    result.setSkipped(true);
    gameRecorder.addRecordingResult(result);

    assertThat(gameRecorder.finalizeRecordings()).isEmpty();
    assertThat(gameRecorder.getSkippedScreens()).containsExactly(VPinScreen.PlayField.name());
    assertThat(gameRecorder.getSuccessfulRecordings()).isZero();
    assertThat(new File(mediaFolder, "Attack.mp4")).hasContent("old");
  }

  private RecordingResult result(String content, RecordingWriteMode mode) throws IOException {
    File file = Files.createTempFile(tempDir, "recording", ".mp4").toFile();
    Files.writeString(file.toPath(), content);
    RecordingScreenOptions options = new RecordingScreenOptions();
    options.setRecordMode(mode);
    RecordingResult result = new RecordingResult();
    result.setGame(game);
    result.setScreen(VPinScreen.PlayField);
    result.setRecordingScreenOptions(options);
    result.setRecordingTempFile(file);
    result.setExitCode(0);
    return result;
  }

  @Test
  public void testOverwriteReplacesAllMediaOfTheScreen() throws IOException {
    write("Attack.mp4", "old");
    write("Attack01.png", "old image");
    write("Other.mp4", "other game");
    File recording = recording("new video", 0, RecordingWriteMode.overwrite);

    assertThat(gameRecorder.finalizeRecordings()).isEmpty();

    assertThat(fileNames()).containsExactlyInAnyOrder("Attack.mp4", "Other.mp4");
    assertThat(Files.readString(new File(mediaFolder, "Attack.mp4").toPath())).isEqualTo("new video");
    assertThat(recording).doesNotExist();
    assertThat(gameRecorder.getSuccessfulRecordings()).isEqualTo(1);
  }

  @Test
  public void testAppendKeepsExistingMedia() throws IOException {
    write("Attack.mp4", "old");
    recording("new video", 0, RecordingWriteMode.append);

    assertThat(gameRecorder.finalizeRecordings()).isEmpty();

    assertThat(fileNames()).containsExactlyInAnyOrder("Attack.mp4", "Attack01.mp4");
    assertThat(Files.readString(new File(mediaFolder, "Attack.mp4").toPath())).isEqualTo("old");
    assertThat(Files.readString(new File(mediaFolder, "Attack01.mp4").toPath())).isEqualTo("new video");
  }

  @Test
  public void testIfMissingAddsMedia() throws IOException {
    recording("new video", 0, RecordingWriteMode.ifMissing);

    assertThat(gameRecorder.finalizeRecordings()).isEmpty();
    assertThat(fileNames()).containsExactly("Attack.mp4");
  }

  @Test
  public void testFailedFfmpegRunKeepsExistingMedia() throws IOException {
    write("Attack.mp4", "old");
    // non-empty, but ffmpeg crashed or was killed: the mp4 is incomplete
    File recording = recording("truncated", 1, RecordingWriteMode.overwrite);

    assertThat(gameRecorder.finalizeRecordings()).containsExactly(VPinScreen.PlayField.name());

    assertThat(fileNames()).containsExactly("Attack.mp4");
    assertThat(Files.readString(new File(mediaFolder, "Attack.mp4").toPath())).isEqualTo("old");
    assertThat(recording).doesNotExist();
    assertThat(gameRecorder.getSuccessfulRecordings()).isZero();
  }

  @Test
  public void testEmptyRecordingKeepsExistingMedia() throws IOException {
    write("Attack.mp4", "old");
    recording("", 0, RecordingWriteMode.overwrite);

    assertThat(gameRecorder.finalizeRecordings()).containsExactly(VPinScreen.PlayField.name());
    assertThat(Files.readString(new File(mediaFolder, "Attack.mp4").toPath())).isEqualTo("old");
  }

  @Test
  public void testCancelledRecordingIsDiscarded() throws IOException {
    write("Attack.mp4", "old");
    File recording = recording("partial", 0, RecordingWriteMode.overwrite);
    gameRecorder.cancel(null);

    assertThat(gameRecorder.finalizeRecordings()).isEmpty();
    assertThat(Files.readString(new File(mediaFolder, "Attack.mp4").toPath())).isEqualTo("old");
    assertThat(recording).doesNotExist();
  }

  private File recording(String content, int exitCode, RecordingWriteMode mode) throws IOException {
    File temp = Files.createTempFile(tempDir, "Attack-PlayField", ".mp4").toFile();
    Files.writeString(temp.toPath(), content);

    RecordingScreenOptions options = new RecordingScreenOptions();
    options.setRecordMode(mode);

    RecordingResult result = new RecordingResult();
    result.setGame(game);
    result.setScreen(VPinScreen.PlayField);
    result.setRecordingScreenOptions(options);
    result.setRecordingTempFile(temp);
    result.setExitCode(exitCode);
    gameRecorder.addRecordingResult(result);
    return temp;
  }

  private void write(String name, String content) throws IOException {
    Files.writeString(new File(mediaFolder, name).toPath(), content);
  }

  private List<String> fileNames() {
    return Arrays.stream(Objects.requireNonNull(mediaFolder.list())).toList();
  }
}
