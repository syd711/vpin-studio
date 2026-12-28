package de.mephisto.vpin.restclient.frontend;

import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The file names of the {@code medias} folder next to a table ({@code medias/(Type) <name>.ext}), see the "Zero install
 * table deployment guidelines" of VPX-10.8.1-FileLayout.md.
 */
public class VpxMediaFiles {
  public static final String FOLDER = "medias";

  /**
   * The media type of the single score window of VPX 10.9 ("Visual Pinball Score View"). The built-in frontend of VPX
   * shows only this type there: the "(DMD)" and "(FullDMD)" types of the 10.8.1 layout were replaced by it
   * (vpinball commit 2501b8a18) and are ignored by VPX since. In the Studio the score view is the DMD screen,
   * the frontends with a FullDMD screen copy its media to the score view first, see {@link #getScoreViewScreen(boolean)}.
   */
  public static final String TYPE_SCORE_VIEW = "ScoreView";
  public static final String TYPE_DMD = "DMD";
  public static final String TYPE_FULL_DMD = "FullDMD";

  /**
   * The names vpx_migrator uses for the "(GameInfo)" and "(GameHelp)" media. They are only read, VPX does not know them.
   */
  public static final String TYPE_FLYER = "Flyer";
  public static final String TYPE_HELP = "Help";

  private static final Pattern FILE_PATTERN = Pattern.compile("\\(([^)]+)\\)\\s*(.*)");

  /**
   * The formats the frontend of VPX 10.9 reads (TableCatalog.cpp). All types except the audio ones accept images and
   * videos. The image formats without a preview in the Studio (tga, dds, exr, ...) are left out.
   */
  public static final List<String> IMAGE_SUFFIXES = List.of("png", "apng", "jpg", "jpeg", "gif", "webp");
  public static final List<String> VIDEO_SUFFIXES = List.of("mp4", "mkv", "webm", "avi", "mov", "mpg", "mpeg", "m4v", "f4v", "wmv", "flv");
  public static final List<String> AUDIO_SUFFIXES = List.of("mp3", "ogg", "opus", "wav", "flac");

  /**
   * The screens of the media types. "ScoreView" replaced the "DMD" and "FullDMD" types of the 10.8.1 layout, all are read.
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
    SCREENS.put("help", VPinScreen.GameHelp);
    SCREENS.put("flyer", VPinScreen.GameInfo);
    SCREENS.put("loading", VPinScreen.Loading);
    SCREENS.put("logo", VPinScreen.Logo);
    SCREENS.put("audio", VPinScreen.Audio);
    SCREENS.put("audiolaunch", VPinScreen.AudioLaunch);
  }

  private VpxMediaFiles() {
  }

  /**
   * The frontend screen whose media is shown on the score view of VPX: the FullDMD screen (the third monitor of a
   * cabinet) if it has media, otherwise the DMD screen.
   *
   * @param hasFullDmdMedia true if the FullDMD screen ({@link VPinScreen#Menu}) of the frontend has media
   */
  @NonNull
  public static VPinScreen getScoreViewScreen(boolean hasFullDmdMedia) {
    return hasFullDmdMedia ? VPinScreen.Menu : VPinScreen.DMD;
  }

  /**
   * @return the suffixes VPX reads for the media of the screen, without a dot
   */
  @NonNull
  public static List<String> getSuffixes(@NonNull VPinScreen screen) {
    if (VPinScreen.Audio.equals(screen) || VPinScreen.AudioLaunch.equals(screen)) {
      return AUDIO_SUFFIXES;
    }
    return Stream.concat(IMAGE_SUFFIXES.stream(), VIDEO_SUFFIXES.stream()).toList();
  }

  /**
   * @return the screen that has the media of the given screen in Standalone mode: there is no FullDMD screen, its media
   * (e.g. highscore cards) is written as "(ScoreView)" media of the DMD screen
   */
  @NonNull
  public static VPinScreen getStandaloneScreen(@NonNull VPinScreen screen) {
    return VPinScreen.Menu.equals(screen) ? VPinScreen.DMD : screen;
  }

  /**
   * @param screen   the screen in Standalone mode
   * @param fileName the name of a media file of this screen
   * @return false for the "(DMD)" and "(FullDMD)" media of the DMD screen: the Studio still lists it, but VPX 10.9 only
   * shows "(ScoreView)" media there. The same applies to "(Flyer)" and "(Help)" media.
   */
  public static boolean isShownByVpx(@NonNull VPinScreen screen, @NonNull String fileName) {
    MediaFile file = parse(fileName);
    if (!VPinScreen.DMD.equals(screen)) {
      return file == null || !isForeignType(file.type());
    }
    return file != null && TYPE_SCORE_VIEW.equalsIgnoreCase(file.type());
  }

  /**
   * @return true for the media types of other tools, see {@link #TYPE_FLYER} and {@link #TYPE_HELP}
   */
  public static boolean isForeignType(@NonNull String type) {
    return TYPE_FLYER.equalsIgnoreCase(type) || TYPE_HELP.equalsIgnoreCase(type);
  }

  /**
   * @param type the media type as written in the file name, e.g. "ScoreView"
   * @param name the name behind the type, e.g. of the table or its folder, may be empty
   */
  public record MediaFile(@NonNull VPinScreen screen, @NonNull String type, @NonNull String name) {
  }

  /**
   * @param fileName the file name without a path
   * @return the screen and the name of a media file, or null if it has another name or an unknown type or suffix
   */
  @Nullable
  public static MediaFile parse(@NonNull String fileName) {
    String suffix = FilenameUtils.getExtension(fileName).toLowerCase(Locale.ROOT);
    if (!IMAGE_SUFFIXES.contains(suffix) && !VIDEO_SUFFIXES.contains(suffix) && !AUDIO_SUFFIXES.contains(suffix)) {
      return null;
    }
    Matcher matcher = FILE_PATTERN.matcher(FilenameUtils.getBaseName(fileName));
    if (!matcher.matches()) {
      return null;
    }
    String type = matcher.group(1).trim();
    VPinScreen screen = SCREENS.get(type.toLowerCase(Locale.ROOT));
    return screen != null ? new MediaFile(screen, type, matcher.group(2).trim()) : null;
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
