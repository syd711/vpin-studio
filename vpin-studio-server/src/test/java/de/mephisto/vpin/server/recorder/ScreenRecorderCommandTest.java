package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.recorder.RecordingScreenOptions;
import de.mephisto.vpin.restclient.util.Ffmpeg;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class ScreenRecorderCommandTest {

  @Test
  public void testDefaultCommandSelection() {
    RecordingScreenOptions options = new RecordingScreenOptions();
    assertThat(ScreenRecorder.buildDefaultCommand(VPinScreen.BackGlass, false, options, false, false)).isEqualTo(Ffmpeg.DEFAULT_COMMAND);
    assertThat(ScreenRecorder.buildDefaultCommand(VPinScreen.BackGlass, false, options, false, true)).isEqualTo(Ffmpeg.DEFAULT_COMMAND_NVENC);
    // OpenGL wins over NVENC
    assertThat(ScreenRecorder.buildDefaultCommand(VPinScreen.BackGlass, false, options, true, true)).isEqualTo(Ffmpeg.OPEN_GL_COMMAND);
  }

  @Test
  public void testFps60() {
    RecordingScreenOptions options = new RecordingScreenOptions();
    options.setFps60(true);
    for (boolean[] mode : new boolean[][]{{false, false}, {false, true}, {true, false}}) {
      String command = ScreenRecorder.buildDefaultCommand(VPinScreen.DMD, false, options, mode[0], mode[1]);
      assertThat(command).doesNotContain("30").contains("60");
    }
  }

  @Test
  public void testFlipIsAddedToTheFilterGraph() {
    RecordingScreenOptions options = new RecordingScreenOptions();
    String command = ScreenRecorder.buildDefaultCommand(VPinScreen.PlayField, true, options, true, false);
    // -vf can't be combined with -filter_complex
    assertThat(command).doesNotContain("-vf");
    assertThat(command).contains("format=bgra,hflip,vflip\"");
  }

  @Test
  public void testFlipForGdigrab() {
    RecordingScreenOptions options = new RecordingScreenOptions();
    options.setRotated(true);
    assertThat(ScreenRecorder.buildDefaultCommand(VPinScreen.PlayField, false, options, false, false)).endsWith(" -vf hflip,vflip");
    // the flip only applies to the playfield
    assertThat(ScreenRecorder.buildDefaultCommand(VPinScreen.BackGlass, false, options, false, false)).doesNotContain("flip");
  }

  @Test
  public void testInvertedAndRotatedCancelOut() {
    RecordingScreenOptions options = new RecordingScreenOptions();
    options.setRotated(true);
    assertThat(ScreenRecorder.buildDefaultCommand(VPinScreen.PlayField, true, options, false, false)).doesNotContain("flip");
  }

  @Test
  public void testContentRotationIsTurnedBack() {
    RecordingScreenOptions options = new RecordingScreenOptions();
    String gdi = ScreenRecorder.buildDefaultCommand(VPinScreen.BackGlass, false, options, false, false);
    assertThat(ScreenRecorder.addContentRotation(gdi, 0)).isEqualTo(gdi);
    assertThat(ScreenRecorder.addContentRotation(gdi, 90)).endsWith(" -vf transpose=2");
    assertThat(ScreenRecorder.addContentRotation(gdi, 180)).endsWith(" -vf hflip,vflip");
    assertThat(ScreenRecorder.addContentRotation(gdi, 270)).endsWith(" -vf transpose=1");

    String openGl = ScreenRecorder.buildDefaultCommand(VPinScreen.BackGlass, false, options, true, false);
    assertThat(ScreenRecorder.addContentRotation(openGl, 90)).doesNotContain("-vf").contains("format=bgra,transpose=2\"");
  }

  @Test
  public void testCancelWhileWaitingForTheWindow() throws Exception {
    // no window, and cancelled right away instead of waiting for it
    ScreenRecorder[] recorder = new ScreenRecorder[1];
    RecordingScreenOptions options = new RecordingScreenOptions();
    options.setInitialDelay(0);
    recorder[0] = new ScreenRecorder(new de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay(VPinScreen.Topper), File.createTempFile("topper", ".mp4"), d -> {
      recorder[0].cancel();
      return null;
    });
    RecordingResult result = recorder[0].record(options);
    assertThat(result.isSkipped()).isFalse();
    assertThat(result.getCommand()).isNull();
  }

  @Test
  public void testPlaceholders() {
    String command = ScreenRecorder.applyPlaceholders(Ffmpeg.OPEN_GL_COMMAND, 1920, 1080, 10, 20, 15, 1, 2);
    assertThat(command).doesNotContain("[");
    assertThat(command).contains("d3d11va:1").contains("output_idx=2").contains("video_size=1920x1080")
        .contains("offset_x=10").contains("offset_y=20").contains("-t 15");

    String gdi = ScreenRecorder.formatCommand(Ffmpeg.DEFAULT_COMMAND, 800, 600, -1920, 0, 5);
    assertThat(gdi).contains("-video_size 800x600 -offset_x -1920 -offset_y 0").contains("-t 5");
  }

  @Test
  public void testCustomCommand() {
    RecordingScreenOptions options = new RecordingScreenOptions();
    options.setCustomFfmpegCommand("ffmpeg.exe -y -f gdigrab -i desktop");
    // expert mode disabled
    assertThat(ScreenRecorder.getCustomCommand(options)).isNull();

    options.setExpertSettingsEnabled(true);
    assertThat(ScreenRecorder.getCustomCommand(options)).isEqualTo("ffmpeg.exe -y -f gdigrab -i desktop");

    options.setCustomFfmpegCommand("  ffmpeg.exe   -y\n -f gdigrab ");
    assertThat(ScreenRecorder.getCustomCommand(options)).isEqualTo("ffmpeg.exe -y -f gdigrab");

    options.setCustomFfmpegCommand("   ");
    assertThat(ScreenRecorder.getCustomCommand(options)).isNull();

    // the restored default keeps the automatic NVENC / desktop duplication selection
    options.setCustomFfmpegCommand(Ffmpeg.DEFAULT_COMMAND);
    assertThat(ScreenRecorder.getCustomCommand(options)).isNull();
  }

  @Test
  public void testCommandList() {
    List<String> commandList = ScreenRecorder.toCommandList(" ffmpeg.exe  -y   -i desktop ", new File("C:/temp/my video.mp4"));
    assertThat(commandList).hasSize(5);
    assertThat(commandList).doesNotContain("");
    assertThat(commandList.getLast()).startsWith("\"").endsWith("my video.mp4\"");
  }

  @Test
  public void testGlExecutableNames() {
    assertThat(SystemService.isGlExecutableName("VPinballX_GL64.exe")).isTrue();
    assertThat(SystemService.isGlExecutableName("vpinballx_gl.exe")).isTrue();
    assertThat(SystemService.isGlExecutableName("C:\\vPinball\\VisualPinball\\VPinballXGL64.exe")).isTrue();
    assertThat(SystemService.isGlExecutableName("VPinballX64.exe")).isFalse();
    assertThat(SystemService.isGlExecutableName("C:\\Global\\English\\VPinballX64.exe")).isFalse();
    assertThat(SystemService.isGlExecutableName(null)).isFalse();
  }
}
