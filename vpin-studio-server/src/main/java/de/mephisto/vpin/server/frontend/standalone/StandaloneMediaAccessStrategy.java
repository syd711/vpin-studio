package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.server.frontend.DefaultMediaAccessStrategy;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.playlists.Playlist;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Media access for Standalone mode, following the "zero install" table layout of VPX 10.8.1 (also used by VPX 10.9),
 * see VPX-10.8.1-FileLayout.md: all media of a table lives in the {@code medias} folder next to the table file,
 * named {@code (Type) <name>.ext}, e.g. {@code medias/(Playfield) Medieval Madness (Williams 1997).mp4}.
 * <p>
 * {@code <name>} is the name of the table folder, the same name
 * {@link de.mephisto.vpin.server.games.GameMoveCopyService#exportMediasFolder} writes. For a table that sits directly
 * in the tables folder, the table file name without extension is used instead. Media named after the table file is read
 * too, the built-in frontend of VPX names the media it captures this way.
 * <p>
 * Standalone mode has no emulator or playlist media.
 */
public class StandaloneMediaAccessStrategy extends DefaultMediaAccessStrategy {
  private final static Logger LOG = LoggerFactory.getLogger(StandaloneMediaAccessStrategy.class);

  public static final String MEDIAS_FOLDER = "medias";

  /**
   * The media types per screen. The first one is written, all of them are read. VPX 10.9 has a single score window and
   * shows only "(ScoreView)" media there, so the DMD screen is the score view: it also reads the "(DMD)" and "(FullDMD)"
   * types of the 10.8.1 layout, which VPX ignores. There is no FullDMD screen, see {@link #getMediaScreen(VPinScreen)}.
   */
  static final Map<VPinScreen, String[]> MEDIA_TYPES = new LinkedHashMap<>();

  static {
    MEDIA_TYPES.put(VPinScreen.PlayField, new String[]{"Playfield"});
    MEDIA_TYPES.put(VPinScreen.BackGlass, new String[]{"Backglass"});
    MEDIA_TYPES.put(VPinScreen.DMD, new String[]{VpxMediaFiles.TYPE_SCORE_VIEW, VpxMediaFiles.TYPE_FULL_DMD, VpxMediaFiles.TYPE_DMD});
    MEDIA_TYPES.put(VPinScreen.Topper, new String[]{"Topper"});
    MEDIA_TYPES.put(VPinScreen.Other2, new String[]{"Other"});
    MEDIA_TYPES.put(VPinScreen.Wheel, new String[]{"Wheel"});
    MEDIA_TYPES.put(VPinScreen.GameHelp, new String[]{"GameHelp"});
    MEDIA_TYPES.put(VPinScreen.GameInfo, new String[]{"GameInfo"});
    MEDIA_TYPES.put(VPinScreen.Loading, new String[]{"Loading"});
    MEDIA_TYPES.put(VPinScreen.Audio, new String[]{"Audio"});
    MEDIA_TYPES.put(VPinScreen.AudioLaunch, new String[]{"AudioLaunch"});
  }

  public static List<VPinScreen> getSupportedScreens() {
    return new ArrayList<>(MEDIA_TYPES.keySet());
  }

  /**
   * @return the screen the media of the given screen is written to: the FullDMD screen of the other frontends (e.g. of a
   * backup or a screenres.txt recording) is the score view of VPX, so its media becomes "(ScoreView)" media of the DMD
   * screen. The FullDMD screen itself lists no media, otherwise the same files would show up twice.
   */
  @NonNull
  public static VPinScreen getMediaScreen(@NonNull VPinScreen screen) {
    return VPinScreen.Menu.equals(screen) ? VPinScreen.DMD : screen;
  }

  @Override
  public File getEmulatorMediaFolder(@NonNull EmulatorType emulatorType) {
    return null;
  }

  @Override
  public File getEmulatorMediaFolder(@NonNull GameEmulator emulator, @NonNull VPinScreen screen) {
    return null;
  }

  @Override
  public File getPlaylistMediaFolder(@NonNull Playlist playlist, @NonNull VPinScreen screen, boolean create) {
    // the playlists of the Standalone mode have no media, there is no frontend that shows it
    return null;
  }

  /**
   * All screens share the medias folder of the table.
   */
  @Override
  public File getGameMediaFolder(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String extension, boolean create) {
    return ensureDirExist(new File(game.getGameFolder(), MEDIAS_FOLDER), create && isMediaSupported(game));
  }

  /**
   * Tables without a table file (Pinball FX, Pinball M, Zaccaria) have no folder their media could be stored in, and
   * nothing would show it.
   */
  private static boolean isMediaSupported(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    return emulator == null || emulator.getType() == null || StandaloneEmulatorLayout.isTableFileSupported(emulator.getType());
  }

  @Override
  public List<File> getScreenMediaFiles(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String mediaSearchTerm) {
    String[] types = MEDIA_TYPES.get(screen);
    if (types == null || !isMediaSupported(game)) {
      return Collections.emptyList();
    }
    // the built-in frontend of VPX names the media it captures after the table file, not after the table folder
    Pattern pattern = mediaPattern(types, getMediaName(game), getTableFileName(game));
    // listed directly: the inherited getMediaFiles() would start a folder monitor (a WatchService and a thread) for
    // every table, as there is one medias folder per table
    File[] files = getGameMediaFolder(game, screen, null, false)
        .listFiles(f -> f.isFile() && pattern.matcher(f.getName()).matches());
    return files != null ? Arrays.asList(files) : Collections.emptyList();
  }

  /**
   * Games share their media when they resolve to the same files: same medias folder and same media name, e.g. two
   * versions of a table in the same table folder.
   */
  @Override
  public boolean isSharingMedia(@NonNull Game game, @NonNull Game other) {
    return getGameMediaFolder(game, VPinScreen.PlayField, null, false).getAbsoluteFile()
        .equals(getGameMediaFolder(other, VPinScreen.PlayField, null, false).getAbsoluteFile())
        && getMediaName(game).equalsIgnoreCase(getMediaName(other));
  }

  @Override
  public boolean deleteMedia(@NonNull Game game, @NonNull VPinScreen screen) {
    // the medias folder is shared by all screens, so only the files of this screen are deleted
    boolean result = true;
    for (File file : getScreenMediaFiles(game, screen, null)) {
      if (!file.delete()) {
        LOG.warn("Failed to delete media file {}", file.getAbsolutePath());
        result = false;
      }
    }
    return result;
  }

  @Override
  public boolean deleteMedia(@NonNull Playlist playlist, @NonNull VPinScreen screen) {
    return false;
  }

  @Override
  public File createMedia(@NonNull Game game, @NonNull VPinScreen screen, String suffix, boolean append) {
    String[] types = MEDIA_TYPES.get(getMediaScreen(screen));
    if (types == null) {
      throw new UnsupportedOperationException("Screen " + screen + " has no media type in Standalone mode");
    }
    if (!isMediaSupported(game)) {
      throw new UnsupportedOperationException("\"" + game.getGameDisplayName() + "\" has no table folder for media in Standalone mode");
    }
    File mediasFolder = getGameMediaFolder(game, screen, suffix, true);
    String baseName = "(" + types[0] + ") " + getMediaName(game);
    File out = new File(mediasFolder, baseName + "." + suffix);
    if (append) {
      int index = 1;
      while (out.exists()) {
        String nameIndex = index <= 9 ? "0" + index : String.valueOf(index);
        out = new File(mediasFolder, baseName + nameIndex + "." + suffix);
        index++;
      }
    }
    return out;
  }

  @Override
  public File createMedia(@NonNull Playlist playlist, @NonNull VPinScreen screen, String suffix, boolean append) {
    throw new UnsupportedOperationException("Playlists have no media in Standalone mode");
  }

  /**
   * @return the name used in the media file names: the table folder name, or the table file name without extension
   * for a table directly in the tables folder
   */
  @NonNull
  public static String getMediaName(@NonNull Game game) {
    File gameFolder = game.getGameFolder();
    GameEmulator emulator = game.getEmulator();
    File tablesFolder = emulator != null ? emulator.getGamesFolder() : null;
    if (gameFolder == null || (tablesFolder != null && gameFolder.getAbsoluteFile().equals(tablesFolder.getAbsoluteFile()))) {
      return game.getGameName();
    }
    return gameFolder.getName();
  }

  /**
   * @return the table file name without extension, VPX prefers media with this name over media named after the folder
   */
  @NonNull
  public static String getTableFileName(@NonNull Game game) {
    File gameFile = game.getGameFile();
    return gameFile != null ? FilenameUtils.getBaseName(gameFile.getName()) : getMediaName(game);
  }

  /**
   * Renames the media named after the table file, e.g. captured by the built-in frontend of VPX, after the table file
   * has been renamed. Media named after the table folder is kept, the folder keeps its name.
   *
   * @return the number of renamed files
   */
  public static int renameTableMedia(@NonNull File tableFolder, @NonNull String oldTableName, @NonNull String newTableName) {
    File[] files = new File(tableFolder, MEDIAS_FOLDER).listFiles(File::isFile);
    if (files == null || tableFolder.getName().equalsIgnoreCase(oldTableName)) {
      return 0;
    }
    int count = 0;
    for (File file : files) {
      String name = renameMediaFileName(file.getName(), oldTableName, newTableName);
      if (name == null) {
        continue;
      }
      File target = new File(file.getParentFile(), name);
      if (target.exists() && !name.equalsIgnoreCase(file.getName())) {
        LOG.warn("Kept media file {}, \"{}\" already exists.", file.getAbsolutePath(), name);
      }
      else if (file.renameTo(target)) {
        count++;
      }
      else {
        LOG.warn("Failed to rename media file {} to \"{}\"", file.getAbsolutePath(), name);
      }
    }
    return count;
  }

  /**
   * Renames a file of the medias folder for another table name: {@code (Type) <oldName>[index].ext} becomes
   * {@code (Type) <newName>[index].ext}, type, index and extension are kept.
   *
   * @return the new file name or null if the file is no media of {@code oldName}
   */
  @Nullable
  public static String renameMediaFileName(@NonNull String fileName, @NonNull String oldName, @NonNull String newName) {
    Matcher matcher = Pattern.compile("(\\([^)]+\\) )" + Pattern.quote(oldName) + "(\\d{2,})?(\\.[a-zA-Z0-9]+)",
        Pattern.CASE_INSENSITIVE).matcher(fileName);
    if (!matcher.matches()) {
      return null;
    }
    return matcher.group(1) + newName + (matcher.group(2) != null ? matcher.group(2) : "") + matcher.group(3);
  }

  /**
   * Matches {@code (Type) <name>.ext} for any of the names and the numbered variants {@code (Type) <name>01.ext} written in append mode,
   * case-insensitive. The index has at least two digits, as written by createMedia, so that the media of "Table" does
   * not match "(Playfield) Table2.mp4".
   */
  static Pattern mediaPattern(String[] types, String... names) {
    return Pattern.compile("\\((?:" + alternatives(types) + ")\\) (?:" + alternatives(names) + ")(?:\\d{2,})?\\.[a-zA-Z0-9]+",
        Pattern.CASE_INSENSITIVE);
  }

  private static String alternatives(String[] values) {
    return Arrays.stream(values).map(Pattern::quote).collect(Collectors.joining("|"));
  }
}
