package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.recorder.RecordingScreenOptions;
import de.mephisto.vpin.restclient.util.Ffmpeg;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * ffmpeg -video_size 800x600 -offset_x 1000 -offset_y 20 -y -rtbufsize 100M -f gdigrab -framerate 30 -t 5 -draw_mouse 1 -i desktop -c:v libx264 -r 30 -preset ultrafast -tune zerolatency -crf 25 -pix_fmt yuv420p video_comapre2.mp4
 * ffmpeg -video_size 254x927 -offset_x 716  -offset_y 83 -y -rtbufsize 100M -f gdigrab -framerate 30 -t 3 -draw_mouse 0 -i desktop -c:v libx264 -r 30 -preset ultrafast -tune zerolatency -crf 25 -pix_fmt yuv420p
 * <p>
 * Popper nvidia=0
 * ffmpeg -y -rtbufsize 100M -report %wAudio% -f gdigrab -t 60 -framerate %curFPS% -probesize 10M -offset_x %1 -offset_y %2 -video_size %3x%4 -i desktop -c:v h264_nvenc -preset:v fast -pix_fmt nv12 -r %curFPS% -b:v %cbitrate%M output.mkv
 * <p>
 * /test
 * ffmpeg.exe -y -video_size 3374x1852 -offset_x 213 -offset_y 161 -rtbufsize 100M -f gdigrab -framerate 30 -t 10 -draw_mouse 0 -i desktop -c:v libx264 -r 30 -preset fast -tune zerolatency -crf 25 -pix_fmt yuv420p out85.mp4
 * <p>
 * ffmpeg.exe -y -f dshow -i audio="SPDIF-Schnittstelle (Sound Blaster X4)" -acodec aac -y -video_size 3374x1852 -offset_x 213 -offset_y 161 -rtbufsize 100M -f gdigrab -framerate 30 -draw_mouse 0 -i desktop -c:v libx264 -r 30 -preset fast -tune zerolatency -crf 25
 * -pix_fmt yuv420p -t 5 out.mp4
 */
public class ScreenRecorder {
  private final static Logger LOG = LoggerFactory.getLogger(ScreenRecorder.class);

  private static final String FILTER_COMPLEX = "-filter_complex \"";
  private static final String FLIP_FILTER = "hflip,vflip";
  /**
   * How long to wait for the window of the screen after the initial delay.
   */
  private static final int WINDOW_TIMEOUT_MILLIS = 10_000;
  private static final int WINDOW_POLL_MILLIS = 500;

  @NonNull
  private final FrontendPlayerDisplay recordingScreen;

  @NonNull
  private final File temporaryTarget;

  private volatile SystemCommandExecutor executor;
  private volatile boolean cancelled = false;
  /**
   * true while ffmpeg is running, i.e. not during the initial delay
   */
  private volatile boolean capturing = false;

  /**
   * Resolves the area to capture once the initial delay is over, null if there is nothing to capture (yet)
   */
  @NonNull
  private final UnaryOperator<FrontendPlayerDisplay> captureDisplayResolver;

  public ScreenRecorder(@NonNull FrontendPlayerDisplay recordingScreen, @NonNull File temporaryTarget,
                        @NonNull UnaryOperator<FrontendPlayerDisplay> captureDisplayResolver) {
    this.recordingScreen = recordingScreen;
    this.temporaryTarget = temporaryTarget;
    this.captureDisplayResolver = captureDisplayResolver;
  }

  @NonNull
  public VPinScreen getScreen() {
    return recordingScreen.getScreen();
  }

  public RecordingResult record(@NonNull RecordingScreenOptions options) {
    long start = System.currentTimeMillis();
    RecordingResult result = new RecordingResult();
    result.setFileName(temporaryTarget.getAbsolutePath());

    try {
      if (options.getInitialDelay() > 0) {
        LOG.info("{} is waiting for the initial recording delay of {} seconds.", this, options.getInitialDelay());
        for (int i = 0; i < options.getInitialDelay(); i++) {
          Thread.sleep(1000);
          if (cancelled) {
            return result;
          }
        }
      }
      else {
        LOG.info("Recording delay for {} has been skipped because it is set to {} seconds.", this, options.getInitialDelay());
      }

      FrontendPlayerDisplay display = waitForCaptureDisplay();
      if (cancelled) {
        return result;
      }
      if (display == null) {
        LOG.warn("{} has been skipped, VPX shows no window for this screen.", this);
        result.setSkipped(true);
        return result;
      }

      int width = display.getWidth();
      if (width % 2 == 1) {
        width--;
      }

      int height = display.getHeight();
      if (height % 2 == 1) {
        height--;
      }
      int x = display.getX();
      int y = display.getY();

      Rectangle captureArea = new Rectangle(x, y, width, height);
      Rectangle desktopBounds = getVirtualDesktopBounds();
      if (desktopBounds != null && !desktopBounds.contains(captureArea)) {
        String msg = String.format(
            "%s capture area (%d,%d)-(%d,%d) extends outside the desktop bounds (%d,%d)-(%d,%d). " +
                "This usually means the screen configuration (PinUP Popper: ScreenXPos/ScreenYPos/ScreenWidth/ScreenHeight for '%s' in PinUpPlayer.ini, " +
                "Standalone: the VPinballX.ini or screenres.txt) is out of sync with the actual monitor layout. Skipping recording to avoid producing an empty video file.",
            this, captureArea.x, captureArea.y, captureArea.x + captureArea.width, captureArea.y + captureArea.height,
            desktopBounds.x, desktopBounds.y, desktopBounds.x + desktopBounds.width, desktopBounds.y + desktopBounds.height,
            recordingScreen.getTechnicalName() != null ? recordingScreen.getTechnicalName() : recordingScreen.getName());
        LOG.error(msg);
        result.setErrorLog(msg);
        result.setDuration(System.currentTimeMillis() - start);
        return result;
      }

      long duration = options.getRecordingDuration();
      boolean openGl = options.isOpenGlCommand();
      boolean inverted = display.isInverted();
      int contentRotation = display.getContentRotation();

      String customCommand = getCustomCommand(options);
      String command = customCommand != null ? customCommand : addContentRotation(buildDefaultCommand(getScreen(), inverted, options, openGl, options.isNvencCommand()), contentRotation);
      String formattedCommand = openGl ? formatOpenGlCommand(command, width, height, x, y, duration) : formatCommand(command, width, height, x, y, duration);
      executeCommand(formattedCommand, result, start);

      if (customCommand == null && !cancelled && !isValidRecording(result)) {
        // ddagrab (desktop duplication) can fail right away, e.g. when the output is lost to an exclusive fullscreen
        // window or the monitor is attached to another adapter. The playfield is skipped here, because it is the screen
        // rendered by the GL emulator itself and gdigrab would only produce a black video that replaces existing media.
        if (openGl && !VPinScreen.PlayField.equals(getScreen())) {
          LOG.warn("{} failed with the desktop duplication command (exit code {}), retrying with gdigrab. ffmpeg error log: {}", this, result.getExitCode(), result.getErrorLog());
          executeCommand(formatCommand(addContentRotation(buildDefaultCommand(getScreen(), inverted, options, false, false), contentRotation), width, height, x, y, duration), result, start);
        }
        // NVENC is not available with every driver, GPU or ffmpeg build and consumer cards limit the number of
        // parallel encoding sessions, so fall back to the software encoder.
        else if (!openGl && options.isNvencCommand()) {
          LOG.warn("{} failed with the NVENC encoder (exit code {}), retrying with libx264. ffmpeg error log: {}", this, result.getExitCode(), result.getErrorLog());
          executeCommand(formatCommand(addContentRotation(buildDefaultCommand(getScreen(), inverted, options, false, false), contentRotation), width, height, x, y, duration), result, start);
        }
      }
    }
    catch (InterruptedException e) {
      LOG.info("{} has been interrupted.", this);
      Thread.currentThread().interrupt();
      result.setErrorLog("Recording interrupted.");
    }
    catch (Exception e) {
      LOG.error("Screen recording failed: {}", e.getMessage(), e);
      result.setErrorLog(e.getMessage());
    }
    return result;
  }

  /**
   * VPX only shows a window once the table draws something on it, which may take a moment longer than the initial delay.
   */
  @Nullable
  private FrontendPlayerDisplay waitForCaptureDisplay() throws InterruptedException {
    long deadline = System.currentTimeMillis() + WINDOW_TIMEOUT_MILLIS;
    FrontendPlayerDisplay display = captureDisplayResolver.apply(recordingScreen);
    while (display == null && !cancelled && System.currentTimeMillis() < deadline) {
      Thread.sleep(WINDOW_POLL_MILLIS);
      display = captureDisplayResolver.apply(recordingScreen);
    }
    return display;
  }

  private boolean isValidRecording(@NonNull RecordingResult result) {
    return result.getExitCode() == 0 && temporaryTarget.length() > 0;
  }

  /**
   * The bounds of all monitors in physical pixels, the coordinate system the frontend screen settings and ffmpeg use.
   * DXGI reports physical coordinates, Java's GraphicsDevices are DPI scaled and therefore only the fallback.
   */
  @Nullable
  static Rectangle getVirtualDesktopBounds() {
    Rectangle bounds = null;
    for (DxgiAdapterUtil.OutputInfo output : DxgiAdapterUtil.getOutputsViaDxgi()) {
      bounds = bounds == null ? new Rectangle(output.bounds) : bounds.union(output.bounds);
    }
    if (bounds != null) {
      return bounds;
    }

    if (GraphicsEnvironment.isHeadless()) {
      return null;
    }
    for (GraphicsDevice screen : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
      GraphicsConfiguration configuration = screen.getDefaultConfiguration();
      Rectangle r = configuration.getBounds();
      AffineTransform transform = configuration.getDefaultTransform();
      // on Windows the origin is in device pixels while the size is in scaled user space
      Rectangle device = new Rectangle(r.x, r.y, (int) Math.round(r.width * transform.getScaleX()), (int) Math.round(r.height * transform.getScaleY()));
      bounds = bounds == null ? device : bounds.union(device);
    }
    return bounds;
  }

  /**
   * @return the user's ffmpeg command if the expert settings are enabled and a command has been entered that differs
   * from the default, so that restoring the default keeps the automatic NVENC / desktop duplication selection.
   */
  @Nullable
  static String getCustomCommand(@NonNull RecordingScreenOptions options) {
    if (!options.isExpertSettingsEnabled()) {
      return null;
    }
    String custom = StringUtils.normalizeSpace(options.getCustomFfmpegCommand());
    if (StringUtils.isEmpty(custom) || custom.equals(StringUtils.normalizeSpace(Ffmpeg.DEFAULT_COMMAND))) {
      return null;
    }
    return custom;
  }

  static String buildDefaultCommand(@Nullable VPinScreen screen, boolean inverted, @NonNull RecordingScreenOptions options, boolean openGl, boolean nvenc) {
    String command;
    if (openGl) {
      command = Ffmpeg.OPEN_GL_COMMAND;
    }
    else if (nvenc) {
      command = Ffmpeg.DEFAULT_COMMAND_NVENC;
    }
    else {
      command = Ffmpeg.DEFAULT_COMMAND;
    }

    if (options.isFps60()) {
      command = command.replace("framerate=30", "framerate=60");
      command = command.replace("framerate 30", "framerate 60");
      command = command.replace("-r 30", "-r 60");
    }

    // an inverted playfield and the user's rotation option both turn the video by 180 degrees
    boolean playfield = VPinScreen.PlayField.equals(screen);
    if (playfield && (inverted ^ options.isRotated())) {
      command = addFlipFilter(command);
    }
    return command;
  }

  /**
   * Turns the content of a rotated window back: VPX rotates the media it shows in this window again.
   *
   * @param contentRotation the clockwise rotation of the window content
   */
  static String addContentRotation(@NonNull String command, int contentRotation) {
    return switch (contentRotation) {
      case 90 -> addFilter(command, "transpose=2");
      case 180 -> addFilter(command, FLIP_FILTER);
      case 270 -> addFilter(command, "transpose=1");
      default -> command;
    };
  }

  /**
   * Rotates the video by 180 degrees.
   */
  static String addFlipFilter(@NonNull String command) {
    return addFilter(command, FLIP_FILTER);
  }

  /**
   * ffmpeg refuses -vf next to -filter_complex for the same stream,
   * so commands with a filter graph get the filter appended to that graph.
   */
  private static String addFilter(@NonNull String command, @NonNull String filter) {
    int filterStart = command.indexOf(FILTER_COMPLEX);
    if (filterStart >= 0) {
      int filterEnd = command.indexOf('"', filterStart + FILTER_COMPLEX.length());
      if (filterEnd > 0) {
        return command.substring(0, filterEnd) + "," + filter + command.substring(filterEnd);
      }
    }
    return command + " -vf " + filter;
  }

  static String formatCommand(String cmd, int width, int height, int x, int y, long duration) {
    return applyPlaceholders(cmd, width, height, x, y, duration, 0, 0);
  }

  static String applyPlaceholders(String cmd, int width, int height, int x, int y, long duration, int adapterIdx, int outputIdx) {
    String command = cmd;
    command = command.replace("[output_idx]", String.valueOf(outputIdx));
    command = command.replace("[x]", String.valueOf(x));
    command = command.replace("[y]", String.valueOf(y));
    command = command.replace("[duration]", String.valueOf(duration));
    command = command.replace("[width]", String.valueOf(width));
    command = command.replace("[height]", String.valueOf(height));
    command = command.replace("[adapter_idx]", String.valueOf(adapterIdx));
    return command;
  }

  private String formatOpenGlCommand(String cmd, int width, int height, int x, int y, long duration) {
    int adapterIdx = 0;
    int outputIdx = 0;
    int relX = x;
    int relY = y;
    // resolve via DXGI, as the order of Java's GraphicsDevices doesn't have to match the DXGI adapter/output order ffmpeg uses
    DxgiAdapterUtil.OutputInfo output = DxgiAdapterUtil.resolveOutput(x, y);
    if (output != null) {
      adapterIdx = output.adapterIndex;
      outputIdx = output.outputIndex;
      relX = x - output.bounds.x;
      relY = y - output.bounds.y;
      LOG.info("{} resolved DXGI output {}", this, output);
    }
    else if (cmd.contains("[output_idx]") && !GraphicsEnvironment.isHeadless()) {
      GraphicsDevice[] screens = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
      for (int i = 0; i < screens.length; i++) {
        Rectangle bounds = screens[i].getDefaultConfiguration().getBounds();
        if (bounds.contains(x, y)) {
          outputIdx = i;
          relX = x - bounds.x;
          relY = y - bounds.y;
          break;
        }
      }
    }
    return applyPlaceholders(cmd, width, height, relX, relY, duration, adapterIdx, outputIdx);
  }

  /**
   * Splits the command into arguments. Arguments are split at whitespace only (quotes are passed on as they are),
   * which works because the command is executed through cmd.exe that re-joins the arguments.
   */
  static List<String> toCommandList(@NonNull String command, @NonNull File target) {
    List<String> commandList = new ArrayList<>(Arrays.asList(command.trim().split("\\s+")));
    commandList.add("\"" + target.getAbsolutePath() + "\"");
    return commandList;
  }

  private void executeCommand(@NonNull String command, @NonNull RecordingResult result, long start) throws Exception {
    if (cancelled) {
      return;
    }
    List<String> commandList = toCommandList(command, temporaryTarget);

    File resources = new File(SystemService.RESOURCES);
    if (!resources.exists()) {
      resources = new File("../" + SystemService.RESOURCES);
    }

    result.setCommand(String.join(" ", commandList));
    SystemCommandExecutor commandExecutor = new SystemCommandExecutor(commandList);
    commandExecutor.setDir(resources);
    executor = commandExecutor;
    // the recorder may have been cancelled while the executor was created
    if (cancelled) {
      return;
    }
    int exitCode;
    capturing = true;
    try {
      exitCode = commandExecutor.executeCommand();
    }
    finally {
      capturing = false;
    }

    result.setExitCode(exitCode);
    result.setErrorLog(commandExecutor.getStandardErrorFromCommand().toString());
    result.setInfoLog(commandExecutor.getStandardOutputFromCommand().toString());
    result.setDuration(System.currentTimeMillis() - start);
  }

  private void stop() {
    try {
      SystemCommandExecutor commandExecutor = executor;
      if (commandExecutor != null) {
        // kills cmd.exe and the ffmpeg process started by it
        commandExecutor.killProcess();
      }
    }
    catch (Exception e) {
      LOG.error("Failed to kill ffmpeg recording process: {}", e.getMessage(), e);
    }
  }

  public boolean isCapturing() {
    return capturing;
  }

  /**
   * Stops the recording and deletes the partially generated temporary file.
   */
  public void cancel() {
    this.cancelled = true;
    stop();
    if (temporaryTarget.exists() && !deleteWithRetry(temporaryTarget)) {
      LOG.warn("Failed to delete temporary recording file {}", temporaryTarget.getAbsolutePath());
    }
    LOG.info("Finished cancellation of {}", this);
  }

  /**
   * The killed ffmpeg process may still hold the file for a moment.
   */
  private static boolean deleteWithRetry(File file) {
    for (int i = 0; i < 10; i++) {
      if (file.delete() || !file.exists()) {
        return true;
      }
      try {
        Thread.sleep(200);
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
      }
    }
    return false;
  }

  @Override
  public String toString() {
    return "Screen Recorder for '" + this.recordingScreen.getScreen().name() + "'";
  }
}
