package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the {@code medias} folder next to a table ({@code medias/(Type) <name>.ext}), see the "Zero install table
 * deployment guidelines" of VPX-10.8.1-FileLayout.md.
 */
public class VpxMediasFolder {
  public static final String NAME = "medias";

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

  private VpxMediasFolder() {
  }

  /**
   * Returns the media files of the given table per screen. Like in VPX, media named after the table file wins over
   * media named after the table folder, which wins over media with any other name. The latter is only used if the
   * folder holds a single table, otherwise it may belong to another one.
   */
  @NonNull
  public static Map<VPinScreen, List<File>> findMedias(@NonNull File tableFile) {
    Map<VPinScreen, List<File>> result = new EnumMap<>(VPinScreen.class);
    File tableFolder = tableFile.getAbsoluteFile().getParentFile();
    File[] files = new File(tableFolder, NAME).listFiles(File::isFile);
    if (files == null || files.length == 0) {
      return result;
    }
    Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));

    File[] tables = tableFolder.listFiles(f -> f.isFile() && FilenameUtils.isExtension(f.getName().toLowerCase(Locale.ROOT), "vpx", "vpt"));
    int minRank = tables != null && tables.length == 1 ? 0 : 1;
    String tableName = FilenameUtils.getBaseName(tableFile.getName());

    Map<VPinScreen, Integer> ranks = new EnumMap<>(VPinScreen.class);
    for (File file : files) {
      Matcher matcher = FILE_PATTERN.matcher(FilenameUtils.getBaseName(file.getName()));
      if (!matcher.matches() || !MEDIA_SUFFIXES.contains(FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT))) {
        continue;
      }
      VPinScreen screen = SCREENS.get(matcher.group(1).trim().toLowerCase(Locale.ROOT));
      if (screen == null) {
        continue;
      }

      String mediaName = matcher.group(2).trim();
      int rank = isNamedAfter(mediaName, tableName) ? 2 : isNamedAfter(mediaName, tableFolder.getName()) ? 1 : 0;
      int bestRank = ranks.getOrDefault(screen, minRank);
      if (rank < bestRank) {
        continue;
      }
      if (rank > bestRank) {
        result.remove(screen);
      }
      ranks.put(screen, rank);
      result.computeIfAbsent(screen, key -> new ArrayList<>()).add(file);
    }
    return result;
  }

  /**
   * True for "name" and its numbered variants "name01", "name02", ...
   */
  private static boolean isNamedAfter(String mediaName, String name) {
    return mediaName.regionMatches(true, 0, name, 0, name.length()) && mediaName.substring(name.length()).matches("(\\d{2,})?");
  }
}
