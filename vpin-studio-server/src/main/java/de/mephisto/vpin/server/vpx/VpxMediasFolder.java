package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the {@code medias} folder next to a table ({@code medias/(Type) <name>.ext}), see the "Zero install table
 * deployment guidelines" of VPX-10.8.1-FileLayout.md.
 */
public class VpxMediasFolder {
  public static final String NAME = VpxMediaFiles.FOLDER;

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
      VpxMediaFiles.MediaFile media = VpxMediaFiles.parse(file.getName());
      if (media == null) {
        continue;
      }

      VPinScreen screen = media.screen();
      String mediaName = media.name();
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
    // the media of other tools is only used without media of the VPX type
    for (List<File> screenFiles : result.values()) {
      if (screenFiles.stream().anyMatch(f -> !isForeignType(f))) {
        screenFiles.removeIf(VpxMediasFolder::isForeignType);
      }
    }
    return result;
  }

  private static boolean isForeignType(@NonNull File file) {
    VpxMediaFiles.MediaFile media = VpxMediaFiles.parse(file.getName());
    return media != null && VpxMediaFiles.isForeignType(media.type());
  }

  /**
   * True for "name" and its numbered variants "name01", "name02", ...
   */
  private static boolean isNamedAfter(String mediaName, String name) {
    return mediaName.regionMatches(true, 0, name, 0, name.length()) && mediaName.substring(name.length()).matches("(\\d{2,})?");
  }
}
