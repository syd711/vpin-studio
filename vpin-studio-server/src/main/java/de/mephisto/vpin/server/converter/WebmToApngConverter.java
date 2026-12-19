package de.mephisto.vpin.server.converter;

import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts WebM videos into looping APNG images with ffmpeg, used for wheel and logo media, which the frontends only
 * support as images.
 */
public class WebmToApngConverter {
  private final static Logger LOG = LoggerFactory.getLogger(WebmToApngConverter.class);

  /**
   * APNG frames are stored losslessly, so larger videos are scaled down to keep the file size reasonable.
   */
  final static int MAX_SIZE = 512;
  final static double MAX_FPS = 30;
  private final static int TIMEOUT_MINUTES = 5;

  private final static byte[] EBML_MAGIC = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3};
  private final static Pattern VIDEO_STREAM = Pattern.compile("Video: (\\w+)[^\\r\\n]*");
  private final static Pattern FPS = Pattern.compile("([\\d.]+) fps");

  private WebmToApngConverter() {
  }

  /**
   * @return true if the file starts with the EBML header of a WebM or Matroska container
   */
  public static boolean isWebm(@NonNull File file) {
    byte[] header = new byte[EBML_MAGIC.length];
    try (InputStream in = new FileInputStream(file)) {
      return in.readNBytes(header, 0, header.length) == header.length && Arrays.equals(header, EBML_MAGIC);
    }
    catch (IOException e) {
      LOG.warn("Failed to read the header of {}: {}", file.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  /**
   * Converts the video into an endlessly looping APNG. The transparency of VP8 and VP9 videos is only decoded by
   * libvpx, the native ffmpeg decoders drop the alpha channel.
   *
   * @throws IOException if ffmpeg failed or did not create the target file
   */
  public static void convert(@NonNull File webm, @NonNull File target) throws Exception {
    String probe = runFfmpeg(List.of("-hide_banner", "-i", webm.getAbsolutePath())).output;
    Matcher stream = VIDEO_STREAM.matcher(probe);
    if (!stream.find()) {
      throw new IOException("\"" + webm.getName() + "\" contains no video stream.");
    }

    List<String> args = new ArrayList<>();
    args.add("-hide_banner");
    args.add("-y");
    String decoder = getAlphaDecoder(stream.group(1));
    if (decoder != null) {
      args.add("-c:v");
      args.add(decoder);
    }
    args.add("-i");
    args.add(webm.getAbsolutePath());
    args.add("-an");
    args.add("-vf");
    args.add(getFilter(stream.group()));
    args.add("-plays");
    args.add("0");
    args.add("-f");
    args.add("apng");
    args.add(target.getAbsolutePath());

    FfmpegResult result = runFfmpeg(args);
    if (result.exitCode != 0 || !target.exists() || target.length() == 0) {
      LOG.error("APNG conversion of {} failed with exit code {}: {}", webm.getAbsolutePath(), result.exitCode, StringUtils.right(result.output, 2000));
      throw new IOException("The video \"" + webm.getName() + "\" could not be converted into an animated PNG.");
    }
    LOG.info("Converted WebM \"{}\" into APNG \"{}\" ({} bytes)", webm.getName(), target.getAbsolutePath(), target.length());
  }

  @Nullable
  static String getAlphaDecoder(@NonNull String codec) {
    return switch (codec.toLowerCase(Locale.ROOT)) {
      case "vp8" -> "libvpx";
      case "vp9" -> "libvpx-vp9";
      default -> null;
    };
  }

  /**
   * @param streamInfo the video stream line of the ffmpeg output, e.g. "Video: vp9 (Profile 0), yuv420p(tv), 200x200, 25 fps, …"
   */
  @NonNull
  static String getFilter(@NonNull String streamInfo) {
    String filter = "scale=w='min(" + MAX_SIZE + ",iw)':h='min(" + MAX_SIZE + ",ih)':force_original_aspect_ratio=decrease:flags=lanczos";
    Matcher fps = FPS.matcher(streamInfo);
    if (fps.find()) {
      try {
        if (Double.parseDouble(fps.group(1)) > MAX_FPS) {
          filter = "fps=" + (int) MAX_FPS + "," + filter;
        }
      }
      catch (NumberFormatException e) {
        // keep the frame rate
      }
    }
    return filter;
  }

  private static FfmpegResult runFfmpeg(List<String> args) throws Exception {
    List<String> commandList = new ArrayList<>();
    // run directly, without cmd.exe, so the filter quotes are passed unchanged
    commandList.add(getFfmpegCommand());
    commandList.addAll(args);

    ProcessBuilder pb = new ProcessBuilder(commandList);
    pb.redirectErrorStream(true);
    pb.redirectInput(ProcessBuilder.Redirect.from(new File(OSUtil.isWindows() ? "NUL" : "/dev/null")));
    Process process = pb.start();
    // the output is read on a separate thread, so the timeout also applies when ffmpeg hangs without output
    CompletableFuture<String> output = CompletableFuture.supplyAsync(() -> {
      try (InputStream in = process.getInputStream()) {
        return new String(in.readAllBytes(), StandardCharsets.UTF_8);
      }
      catch (IOException e) {
        return e.getMessage();
      }
    });
    if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
      process.destroyForcibly();
      throw new IOException("ffmpeg did not finish within " + TIMEOUT_MINUTES + " minutes.");
    }
    return new FfmpegResult(process.exitValue(), output.get(10, TimeUnit.SECONDS));
  }

  /**
   * @return the bundled ffmpeg.exe on Windows (in the development setup it is located in the parent folder), else the
   * ffmpeg installed on the system
   */
  private static String getFfmpegCommand() {
    if (!OSUtil.isWindows()) {
      return "ffmpeg";
    }
    File ffmpeg = new File(SystemService.RESOURCES, "ffmpeg.exe");
    if (!ffmpeg.exists()) {
      ffmpeg = new File("../" + SystemService.RESOURCES, "ffmpeg.exe");
    }
    return ffmpeg.getAbsolutePath();
  }

  private record FfmpegResult(int exitCode, String output) {
  }
}
