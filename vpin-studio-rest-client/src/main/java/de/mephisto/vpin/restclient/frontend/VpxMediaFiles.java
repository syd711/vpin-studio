package de.mephisto.vpin.restclient.frontend;

import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The file names of the {@code medias} folder next to a table ({@code medias/(Type) <name>.ext}), see the "Zero install
 * table deployment guidelines" of VPX-10.8.1-FileLayout.md.
 */
public class VpxMediaFiles {
  public static final String FOLDER = "medias";

  private static final Pattern FILE_PATTERN = Pattern.compile("\\(([^)]+)\\)\\s*(.*)");

  private static final Set<String> MEDIA_SUFFIXES = Set.of(
      "png", "apng", "jpg", "jpeg", "gif", "webp",
      "mp4", "mkv", "webm", "avi", "mov", "mpg", "mpeg", "m4v", "f4v", "wmv", "flv",
      "mp3", "ogg", "opus", "wav", "flac");

  /**
   * The screens of the media types. "ScoreView" replaced the "DMD" type of the 10.8.1 Beta layout, both are read.
   */
  private static final Map<String, VPinScreen> SCREENS = new HashMap<>();

  static {
    SCREENS.put("playfield", VPinScreen.PlayField);
    SCREENS.put("backglass", VPinScreen.BackGlass);
    SCREENS.put("scoreview", VPinScreen.DMD);
    SCREENS.put("dmd", VPinScreen.DMD);
    SCREENS.put("fulldmd", VPinScreen.Menu);
    SCREENS.put("topper", VPinScreen.Topper);
    SCREENS.put("other", VPinScreen.Other2);
    SCREENS.put("wheel", VPinScreen.Wheel);
    SCREENS.put("gamehelp", VPinScreen.GameHelp);
    SCREENS.put("gameinfo", VPinScreen.GameInfo);
    SCREENS.put("loading", VPinScreen.Loading);
    SCREENS.put("logo", VPinScreen.Logo);
    SCREENS.put("audio", VPinScreen.Audio);
    SCREENS.put("audiolaunch", VPinScreen.AudioLaunch);
  }

  private VpxMediaFiles() {
  }

  /**
   * @param name the name behind the type, e.g. of the table or its folder, may be empty
   */
  public record MediaFile(@NonNull VPinScreen screen, @NonNull String name) {
  }

  /**
   * @param fileName the file name without a path
   * @return the screen and the name of a media file, or null if it has another name or an unknown type or suffix
   */
  @Nullable
  public static MediaFile parse(@NonNull String fileName) {
    if (!MEDIA_SUFFIXES.contains(FilenameUtils.getExtension(fileName).toLowerCase(Locale.ROOT))) {
      return null;
    }
    Matcher matcher = FILE_PATTERN.matcher(FilenameUtils.getBaseName(fileName));
    if (!matcher.matches()) {
      return null;
    }
    VPinScreen screen = SCREENS.get(matcher.group(1).trim().toLowerCase(Locale.ROOT));
    return screen != null ? new MediaFile(screen, matcher.group(2).trim()) : null;
  }

  /**
   * @return true for a "(Type) name.ext" file located directly in a medias folder, also if the type is unknown
   */
  public static boolean isMediasFolderEntry(@NonNull String path) {
    String[] segments = path.replace('\\', '/').split("/");
    return segments.length > 1 && segments[segments.length - 2].equalsIgnoreCase(FOLDER)
        && FILE_PATTERN.matcher(segments[segments.length - 1]).matches();
  }
}
