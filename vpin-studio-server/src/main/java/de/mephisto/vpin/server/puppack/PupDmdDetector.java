package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.directb2s.B2SDmdAreaDetector;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Finds the cutout for the DMD in the background video or image a PUP pack shows on a screen.
 */
public class PupDmdDetector {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg");
  private static final Set<String> VIDEOS = Set.of("mp4", "m4v", "mov", "avi", "mkv", "webm", "f4v", "flv", "wmv", "gif");

  /** the media is measured with this width */
  static final int WIDTH = 640;
  /** one frame per second */
  private static final int FRAMES = 6;
  private static final int TIMEOUT_SECONDS = 30;
  /** frames with a lower average luminance are skipped, videos are often faded in */
  private static final double MIN_LUMINANCE = 4;

  private PupDmdDetector() {
  }

  /**
   * @return the video or image the pack shows on the screen when the table starts, null if there is none
   */
  @Nullable
  static File findMedia(@NonNull PupPack pupPack, @NonNull VPinScreen screen) {
    List<TriggerEntry> triggers = pupPack.getTriggersPup() != null ? pupPack.getTriggersPup().getEntries().stream()
        .filter(entry -> entry.getScreenNum() == screen.getCode() && entry.isActive() && entry.isTableStart()).toList() : List.of();

    //the table start replaces the background of the screens.pup, other videos only hide it for a while
    for (TriggerEntry trigger : triggers) {
      File media = trigger.isBackground() ? resolve(pupPack, trigger.getPlayList(), trigger.getPlayFile()) : null;
      if (media != null) {
        return media;
      }
    }
    for (ScreenEntry entry : pupPack.getScreensPup().getEntries()) {
      File media = entry.getScreenNum() == screen.getCode() ? resolve(pupPack, entry.getPlayList(), entry.getPlayFile()) : null;
      if (media != null) {
        return media;
      }
    }
    for (TriggerEntry trigger : triggers) {
      File media = resolve(pupPack, trigger.getPlayList(), trigger.getPlayFile());
      if (media != null) {
        return media;
      }
    }
    return null;
  }

  /**
   * @return the file of the playlist folder, the first one if the pack does not name one
   */
  @Nullable
  private static File resolve(@NonNull PupPack pupPack, @Nullable String playList, @Nullable String playFile) {
    if (StringUtils.isBlank(playList)) {
      return null;
    }
    File folder = new File(pupPack.getPupPackFolder(), playList.trim());
    if (!StringUtils.isBlank(playFile)) {
      File file = new File(folder, playFile.trim());
      return file.isFile() && isMedia(file) ? file : null;
    }
    File[] files = folder.listFiles(file -> file.isFile() && isMedia(file));
    return files == null ? null : Arrays.stream(files).min(Comparator.comparing(file -> file.getName().toLowerCase(Locale.ROOT))).orElse(null);
  }

  private static boolean isMedia(@NonNull File file) {
    String extension = FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT);
    return IMAGES.contains(extension) || VIDEOS.contains(extension);
  }

  /**
   * @param windowWidth    the size of the window, the PUP plugin stretches the media to it
   * @param dmdAspectRatio the aspect ratio of the DMD
   * @return the area in pixels of the window, null if none was found
   */
  public static B2SDmdAreaDetector.@Nullable Detection detect(@NonNull File media, int windowWidth, int windowHeight, float dmdAspectRatio) {
    if (windowWidth <= 0 || windowHeight <= 0) {
      return null;
    }
    int height = Math.max(2, Math.round((float) WIDTH * windowHeight / windowWidth / 2) * 2);
    try {
      BufferedImage image = combine(readFrames(media, height));
      B2SDmdAreaDetector.Detection detection = image != null ? B2SDmdAreaDetector.detectArea(image, dmdAspectRatio) : null;
      if (detection == null) {
        LOG.info("No DMD area found in {}", media.getAbsolutePath());
        return null;
      }
      LOG.info("Found a DMD area with {} closed sides in {}", detection.closedSides(), media.getAbsolutePath());
      return new B2SDmdAreaDetector.Detection(scale(detection.area(), (double) windowWidth / WIDTH, (double) windowHeight / height), detection.closedSides());
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
    catch (Exception e) {
      LOG.warn("Failed to search the DMD area in {}: {}", media.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  @NonNull
  private static Rectangle scale(@NonNull Rectangle area, double scaleX, double scaleY) {
    return new Rectangle((int) Math.round(area.x * scaleX), (int) Math.round(area.y * scaleY),
        Math.max(1, (int) Math.round(area.width * scaleX)), Math.max(1, (int) Math.round(area.height * scaleY)));
  }

  @NonNull
  static List<BufferedImage> readFrames(@NonNull File media, int height) throws IOException, InterruptedException {
    if (IMAGES.contains(FilenameUtils.getExtension(media.getName()).toLowerCase(Locale.ROOT))) {
      BufferedImage image = ImageIO.read(media);
      if (image == null) {
        throw new IOException("Unsupported image format");
      }
      //transparent parts are black, like the window
      BufferedImage scaled = new BufferedImage(WIDTH, height, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = scaled.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(image, 0, 0, WIDTH, height, null);
      g.dispose();
      return List.of(scaled);
    }

    File folder = Files.createTempDirectory("vpin-pup-dmd").toFile();
    try {
      Process process = new ProcessBuilder(getFfmpegCommand(), "-hide_banner", "-nostdin", "-loglevel", "error", "-threads", "2",
          "-i", media.getAbsolutePath(), "-an", "-t", String.valueOf(FRAMES), "-vf", "fps=1,scale=" + WIDTH + ":" + height,
          "-frames:v", String.valueOf(FRAMES), new File(folder, "%02d.png").getAbsolutePath())
          .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
      try {
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
          throw new IOException("ffmpeg did not finish within " + TIMEOUT_SECONDS + " seconds");
        }
      }
      finally {
        process.destroyForcibly();
      }
      List<BufferedImage> frames = new ArrayList<>();
      File[] files = folder.listFiles((dir, name) -> name.endsWith(".png"));
      for (File file : files != null ? files : new File[0]) {
        BufferedImage frame = ImageIO.read(file);
        if (frame != null) {
          frames.add(frame);
        }
      }
      if (frames.isEmpty()) {
        throw new IOException("ffmpeg could not read the video, exit code " + process.exitValue());
      }
      return frames;
    }
    finally {
      FileUtils.deleteQuietly(folder);
    }
  }

  /**
   * The darkest value of each pixel: something that moves through the cutout does not split it.
   *
   * @return null if all frames are black
   */
  @Nullable
  static BufferedImage combine(@NonNull List<BufferedImage> frames) {
    BufferedImage result = null;
    for (BufferedImage frame : frames) {
      int width = frame.getWidth();
      int height = frame.getHeight();
      int[] lums = new int[width * height];
      long sum = 0;
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          int p = frame.getRGB(x, y);
          int lum = Math.round(0.299f * ((p >> 16) & 0xFF) + 0.587f * ((p >> 8) & 0xFF) + 0.114f * (p & 0xFF));
          lums[y * width + x] = lum;
          sum += lum;
        }
      }
      if (sum < MIN_LUMINANCE * lums.length) {
        continue;
      }
      boolean first = result == null;
      if (first) {
        result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      }
      for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
          int lum = lums[y * width + x];
          if (first || lum < (result.getRGB(x, y) & 0xFF)) {
            result.setRGB(x, y, lum << 16 | lum << 8 | lum);
          }
        }
      }
    }
    return result;
  }

  @NonNull
  private static String getFfmpegCommand() {
    if (!OSUtil.isWindows()) {
      return "ffmpeg";
    }
    File ffmpeg = new File(SystemService.RESOURCES, "ffmpeg.exe");
    if (!ffmpeg.exists()) {
      // development setup
      ffmpeg = new File("../" + SystemService.RESOURCES, "ffmpeg.exe");
    }
    return ffmpeg.getAbsolutePath();
  }
}
