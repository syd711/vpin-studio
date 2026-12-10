package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.doflinx.B2SMapping;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static de.mephisto.vpin.commons.SystemInfo.RESOURCES;

public class BackglassNamingHelper {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final List<B2SMapping> b2sFx3Mapping;
  private static final List<B2SMapping> b2sFxMapping;
  private static final List<B2SMapping> b2sMMapping;

  static {
    b2sFxMapping = readB2SMapping("pinball_fx_b2s_mapping.json");
    b2sFx3Mapping = readB2SMapping("pinball_fx3_b2s_mapping.json");
    b2sMMapping = readB2SMapping("pinball_m_b2s_mapping.json");
  }

  public static String getBackglassFileName(@NonNull Game game) {
    String baseName = FilenameUtils.getBaseName(game.getGameFileName());
    String fileName = baseName + BackglassFileType.DIRECTB2S.getSuffix();
    if (game.isZenGame()) {
      B2SMapping backglassName = findBackglassName(game);
      if (backglassName != null) {
        return backglassName.getDirectb2s();
      }
      return fileName;
    }

    // VPX 10.8.1 looks for the backglass named after the table file first, then named after the table's folder
    File gameFile = game.getGameFile();
    File folder = gameFile != null ? gameFile.getParentFile() : null;
    if (folder != null) {
      String existing = findExistingBackglassFileName(folder, baseName);
      if (existing != null) {
        return existing;
      }
      if (!folder.getName().isEmpty()) {
        existing = findExistingBackglassFileName(folder, folder.getName());
        if (existing != null) {
          return existing;
        }
      }
    }
    return fileName;
  }

  /**
   * The backglass file name relative to the emulator's backglass folder, including the subfolder of the table,
   * e.g. "Twister (1996)/Twister v1.1.directb2s". Versions, cache keys and the file name based REST calls are
   * relative to that folder too.
   */
  public static String getRelativeBackglassFileName(@NonNull Game game) {
    String relativeFolder = game.isZenGame() ? "" : FilenameUtils.getPath(game.getGameFileName());
    return relativeFolder + getBackglassFileName(game);
  }

  /**
   * Returns the table files, relative to the games folder, that use the backglass with the given relative base name
   * (no extension, no version suffix):
   * <ul>
   *   <li>the table named like the backglass</li>
   *   <li>else, for a backglass named after its folder (VPX 10.8.1 fallback), the tables of that folder
   *   that do not have a backglass of their own</li>
   * </ul>
   */
  public static List<String> findGameFileNames(@Nullable String gamesDirectory, @NonNull String relativeBaseName, @NonNull List<String> gameExtensions) {
    List<String> result = new ArrayList<>();
    for (String gameExt : gameExtensions) {
      String direct = relativeBaseName + "." + gameExt;
      if (new File(gamesDirectory, direct).exists()) {
        result.add(direct);
        return result;
      }
    }

    File base = new File(gamesDirectory, relativeBaseName);
    File folder = base.getParentFile();
    String relativeFolder = FilenameUtils.getPath(relativeBaseName);
    if (folder != null && !relativeFolder.isEmpty() && folder.getName().equalsIgnoreCase(base.getName())) {
      File[] tables = folder.listFiles(f -> f.isFile() && gameExtensions.stream().anyMatch(ext -> FilenameUtils.isExtension(f.getName().toLowerCase(), ext.toLowerCase())));
      if (tables != null) {
        for (File table : tables) {
          if (findExistingBackglassFileName(folder, FilenameUtils.getBaseName(table.getName())) == null) {
            result.add(relativeFolder + table.getName());
          }
        }
      }
    }
    return result;
  }

  /**
   * Returns the name of the existing backglass file for the given base name, checking all backglass types by priority.
   */
  @Nullable
  public static String findExistingBackglassFileName(@NonNull File folder, @NonNull String baseName) {
    for (BackglassFileType type : BackglassFileType.values()) {
      String name = baseName + type.getSuffix();
      if (new File(folder, name).exists()) {
        return name;
      }
    }
    return null;
  }

  /**
   * Same as FileUtils.uniqueFile() but checks all backglass types, so that "Twister (1).B2SPro" is returned
   * when "Twister.directb2s" exists.
   */
  public static File uniqueBackglassFile(@NonNull File target) {
    File folder = target.getParentFile();
    String baseName = FilenameUtils.getBaseName(target.getName());
    String suffix = "." + FilenameUtils.getExtension(target.getName());
    String candidate = baseName;
    int index = 1;
    while (findExistingBackglassFileName(folder, candidate) != null) {
      candidate = baseName + " (" + index + ")";
      index++;
    }
    return new File(folder, candidate + suffix);
  }

  /**
   * The name of a backglass version for another table, keeping its version marker and type:
   * "Twister (1).B2SPro" for "Twister VPW" becomes "Twister VPW (1).B2SPro", "Twister.directb2s" becomes
   * "Twister VPW.directb2s".
   */
  public static String toVersionFileName(@NonNull String versionFileName, @NonNull String targetBaseName) {
    String name = FilenameUtils.getName(versionFileName);
    String baseName = FilenameUtils.getBaseName(name).trim();
    String versionMarker = baseName.substring(FileUtils.baseUniqueFile(name).length());
    return targetBaseName + versionMarker + "." + FilenameUtils.getExtension(name);
  }

  /**
   * Returns the backglass file of the other backglass type(s) that exist next to the given backglass file,
   * e.g. "Twister.directb2s" for "Twister.B2SPro".
   */
  public static List<File> getSiblingBackglassFiles(@NonNull File backglassFile) {
    List<File> result = new ArrayList<>();
    String baseName = FilenameUtils.getBaseName(backglassFile.getName());
    for (BackglassFileType type : BackglassFileType.values()) {
      File sibling = new File(backglassFile.getParentFile(), baseName + type.getSuffix());
      if (!sibling.getName().equalsIgnoreCase(backglassFile.getName()) && sibling.exists()) {
        result.add(sibling);
      }
    }
    return result;
  }

  public static File getBackglassFile(@NonNull Game game) {
    String fileName = getBackglassFileName(game);
    if (game.isZenGame() && game.getEmulator().getBackglassDirectory() != null) {
      return new File(game.getEmulator().getBackglassDirectory(), fileName);
    }
    return new File(game.getGameFile().getParentFile(), fileName);
  }

  @Nullable
  public static B2SMapping findBackglassName(Game game) {
    GameEmulator emulator = game.getEmulator();
    List<B2SMapping> mapping = null;
    switch (emulator.getType()) {
      case ZenFX3: {
        mapping = b2sFx3Mapping;
        break;
      }
      case ZenFX: {
        mapping = b2sFxMapping;
        break;
      }
      case PinballM: {
        mapping = b2sMMapping;
        break;
      }
    }

    if (mapping != null) {
      // exact matches first, the contains() fallback is only used for a meaningful display name
      String gameName = game.getGameName();
      if (StringUtils.isNotEmpty(gameName)) {
        Optional<B2SMapping> byName = mapping.stream().filter(m -> gameName.equals(m.getGameName())).findFirst();
        if (byName.isPresent()) {
          return byName.get();
        }
      }
      String displayName = StringUtils.trimToEmpty(game.getGameDisplayName());
      if (!displayName.isEmpty()) {
        Optional<B2SMapping> byDisplayName = mapping.stream().filter(m -> displayName.equalsIgnoreCase(m.getGameDisplayName())).findFirst();
        if (byDisplayName.isPresent()) {
          return byDisplayName.get();
        }
        if (displayName.length() >= 4) {
          return mapping.stream().filter(m -> m.getGameDisplayName() != null && m.getGameDisplayName().contains(displayName)).findFirst().orElse(null);
        }
      }
    }
    return null;
  }

  public static List<B2SMapping> readB2SMapping(String s) {
    try {
      List<B2SMapping> list = Arrays.asList(JsonSettings.objectMapper.readValue(new File(RESOURCES, "pupgames/" + s), B2SMapping[].class));
      LOG.info("Loaded .directb2s mapping {}", s);
      return list;
    }
    catch (Exception e) {
      LOG.error("Failed to load b2s mapping: {}", e.getMessage(), e);
    }
    return Collections.emptyList();
  }
}
