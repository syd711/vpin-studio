package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.system.ScoringDBMapping;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegFile;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegIni;
import de.mephisto.vpin.server.music.MusicFiles;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpmu.RomFileCopy;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * check VPX-10.8.1-FileLayout.md
 */
@Service
public class FolderLookupService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String PINMAME_FOLDER = "pinmame";

  @Autowired
  private SystemService systemService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private VpxSettingsService vpxSettingsService;


  /*
  public Stream<File> getAltSoundFolders(List<GameEmulator> emulators) {
    return emulators.stream().parallel().filter(e -> e.isVpxEmulator()).flatMap(e -> {
      if (isPreferLegacyFileStructure(e)) {
        File altSoundFolder = new File(e.getMameFolder(), "altsound/");
        if (altSoundFolder.exists()) {
          try {
            return Files.list(altSoundFolder.toPath()).filter(p -> Files.isDirectory(p)).map(p -> p.toFile());
          }
          catch(IOException ioe) {
            LOG.warn("Cannot list files from {}", altSoundFolder.getAbsolutePath());
          }
        }
      } else {
        try {
          // list all directories from the emulator games folder
          return Files.list(e.getGamesFolder().toPath()).parallel().filter(p -> Files.isDirectory(p))
            .flatMap(p -> Files.list(p.resolve("altsound"))).filter(p -> Files.isDirectory(p))
            .map(p -> p.toFile());
        }
        catch(IOException ioe) {
          LOG.warn("Cannot list files from {}", e.getGamesFolder().getAbsolutePath());
        }
      }
      return Stream.empty();
    });
  }
  */

  @NonNull
  public File getAltSoundFolder(@NonNull Game game, String subfolder) {
    return new File(getAltSoundRootFolder(game, subfolder), subfolder);
  }

  /**
   * The "altsound" folder that has (or will have) the given ALT sound subfolder of the table.
   */
  @NonNull
  public File getAltSoundRootFolder(@NonNull Game game, String subfolder) {
    GameEmulator emulator = game.getEmulator();
    File folder = new File(game.getGameFolder(), "altsound");
    // the ALT sound plugin prefers altsound next to the table, pinmame/altsound is a (deprecated) fallback
    File pinmameFolder = new File(game.getGameFolder(), PINMAME_FOLDER + "/altsound");
    if (!isPerTableFileStructure(game)) {
      if (game.getGameFolder() != null && isAltSoundPluginUsed(emulator)) {
        // the plugin does not need a pinmame folder next to the table
        for (File tableFolder : List.of(folder, pinmameFolder)) {
          if (new File(tableFolder, subfolder).isDirectory()) {
            return tableFolder;
          }
        }
      }
      File pluginFolder = getPluginFolders(emulator).altSoundFolder();
      return pluginFolder != null ? pluginFolder : new File(emulator.getMameFolder(), "altsound");
    }

    if (!new File(folder, subfolder).exists() && new File(pinmameFolder, subfolder).isDirectory()) {
      return pinmameFolder;
    }
    return folder;
  }

  /**
   * The folder a new ALT sound is installed to. The AltSound plugin of VPX 10.9 does not read the VPinMAME folder, so for
   * the tables that use the plugin it is altsound/&lt;rom&gt; next to the table, unless the plugin has a folder of its own.
   */
  @NonNull
  public File getAltSoundInstallFolder(@NonNull Game game, String subfolder) {
    File folder = getAltSoundFolder(game, subfolder);
    GameEmulator emulator = game.getEmulator();
    if (game.getGameFolder() == null || isPerTableFileStructure(game) || !isAltSoundPluginUsed(emulator)
        || FileUtils.isStrictlyBelow(game.getGameFolder(), folder) || !isPinMamePluginUsed(game, emulator)) {
      return folder;
    }
    File pluginFolder = getPluginFolders(emulator).altSoundFolder();
    if (pluginFolder != null && VpxPluginFolders.isAltSoundFolderName(pluginFolder)) {
      return folder;
    }
    return new File(game.getGameFolder(), "altsound/" + subfolder);
  }

  /**
   * False if the table uses the legacy VPinMAME: the plugin is disabled in the ini of the table, or the legacy B2S server
   * shows its backglass.
   */
  private boolean isPinMamePluginUsed(@NonNull Game game, @NonNull GameEmulator emulator) {
    File backglass = game.getDirectB2SFile();
    return isTablePluginEnabled(game, emulator, "PinMAME")
        && (backglass == null || !backglass.isFile() || VpxPlugins.BACKGLASS_PLUGINS.stream().anyMatch(id -> isTablePluginEnabled(game, emulator, id)));
  }

  /**
   * @return true if the table is played with the PinMAME plugin of VPX, false if it uses VPinMAME
   */
  public boolean isPinMamePluginUsed(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    return emulator != null && vpxSettingsService != null && isPinMamePluginUsed(game, emulator);
  }

  /**
   * @return true if the VNI plugin of VPX 10.9 colorizes the table, it reads .pal and .vni but no .pac files
   */
  public boolean isVniPluginUsed(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    return isPluginUsed(emulator, "PinMAME") && isPinMamePluginUsed(game, emulator) && isTablePluginEnabled(game, emulator, "VNI");
  }

  /**
   * @return true if the Serum plugin of VPX 10.9 colorizes the table, it reads .cROMc but no .cRZ files
   */
  public boolean isSerumPluginUsed(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    return isPluginUsed(emulator, "PinMAME") && isPinMamePluginUsed(game, emulator) && isTablePluginEnabled(game, emulator, "Serum");
  }

  private boolean isTablePluginEnabled(@NonNull Game game, @NonNull GameEmulator emulator, @NonNull String pluginId) {
    Boolean enabled = VpxIni.parseBool(vpxSettingsService.getTableIniValue(game, "Plugin." + pluginId, "Enable"));
    return enabled != null ? vpxSettingsService.isTablePluginEnabled(emulator, pluginId, enabled) : vpxSettingsService.isPluginEnabled(emulator, pluginId);
  }

  private boolean isAltSoundPluginUsed(@Nullable GameEmulator emulator) {
    return isPluginUsed(emulator, "PinMAME") && isPluginUsed(emulator, "AltSound");
  }

  /**
   * Whether VPX 10.9 is used and the plugin is enabled for the emulator, the table may still disable it.
   */
  private boolean isPluginUsed(@Nullable GameEmulator emulator, @NonNull String pluginId) {
    return emulator != null && vpxSettingsService != null && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())
        && vpxSettingsService.isPluginEnabled(emulator, pluginId);
  }

  /**
   * The folder of the Serum files (.cRZ, .cROMc). VPX 10.8.1 reads them from serum/&lt;rom&gt; next to the table.
   */
  @NonNull
  public File getSerumFolder(@NonNull Game game, String subfolder) {
    return getColorizationFolder(game, subfolder, "serum", "vni", "Serum", getPluginFolders(game.getEmulator()).serumPath());
  }

  /**
   * The folder of the VNI, PAL and PAC files. VPX 10.8.1 reads them from vni/&lt;rom&gt; next to the table.
   */
  @NonNull
  public File getVniFolder(@NonNull Game game, String subfolder) {
    return getColorizationFolder(game, subfolder, "vni", "serum", "VNI", getPluginFolders(game.getEmulator()).vniPath());
  }

  /**
   * The folder new Serum files are installed to. The plugins of VPX 10.9 do not read the VPinMAME folder, so for the
   * tables that use them it is the folder next to the table, unless a folder is set for the plugin.
   */
  @NonNull
  public File getSerumInstallFolder(@NonNull Game game, String subfolder) {
    return getColorizationInstallFolder(game, subfolder, getSerumFolder(game, subfolder), "serum", "Serum",
        getPluginFolders(game.getEmulator()).serumPath());
  }

  /**
   * The folder new VNI, PAL and PAC files are installed to, see {@link #getSerumInstallFolder(Game, String)}.
   */
  @NonNull
  public File getVniInstallFolder(@NonNull Game game, String subfolder) {
    return getColorizationInstallFolder(game, subfolder, getVniFolder(game, subfolder), "vni", "VNI",
        getPluginFolders(game.getEmulator()).vniPath());
  }

  /**
   * Whether the table is colorized by the Serum and VNI plugins, which only find a colorization in a folder with the name
   * of the running game, i.e. the alias if there is one.
   */
  public boolean isColorizationPluginUsed(@NonNull Game game) {
    if (game.getEmulator() == null || game.getGameFolder() == null) {
      return false;
    }
    return isPerTableFileStructure(game)
        || (isPluginUsed(game.getEmulator(), "PinMAME") && isPinMamePluginUsed(game, game.getEmulator()));
  }

  @NonNull
  private File getColorizationFolder(@NonNull Game game, String subfolder, @NonNull String kind, @NonNull String otherKind,
                                     @NonNull String pluginId, @Nullable File pluginPath) {
    GameEmulator emulator = game.getEmulator();
    File pluginFolder = pluginPath != null
        ? findColorizationFolder(new File(pluginPath, subfolder), new File(pluginPath, "pinmame/" + subfolder)) : null;

    if (isPerTableFileStructure(game)) {
      File folder = findTableColorizationFolder(game, subfolder, kind);
      // the plugins fall back to the folder of the ini
      return pluginFolder != null && !containsFiles(folder) && containsFiles(pluginFolder) ? pluginFolder : folder;
    }

    boolean tableFolders = game.getGameFolder() != null && isPluginUsed(emulator, "PinMAME");
    if (tableFolders && isPluginUsed(emulator, pluginId)) {
      // the plugins do not need a pinmame folder next to the table
      File folder = findTableColorizationFolder(game, subfolder, kind);
      if (containsFiles(folder)) {
        return folder;
      }
    }
    if (pluginFolder != null) {
      return pluginFolder;
    }
    // the table has its own colorization of the other kind, the shared one is not used then
    if (tableFolders && containsFiles(findTableColorizationFolder(game, subfolder, otherKind))) {
      return new File(game.getGameFolder(), kind + "/" + subfolder);
    }
    return getLegacyAltColorFolder(emulator, subfolder);
  }

  @NonNull
  private File getColorizationInstallFolder(@NonNull Game game, String subfolder, @NonNull File folder, @NonNull String kind,
                                            @NonNull String pluginId, @Nullable File pluginPath) {
    if (game.getGameFolder() == null || FileUtils.isStrictlyBelow(game.getGameFolder(), folder)) {
      return folder;
    }
    if (!isPerTableFileStructure(game)) {
      GameEmulator emulator = game.getEmulator();
      if (pluginPath != null || !isPluginUsed(emulator, "PinMAME") || !isPluginUsed(emulator, pluginId)
          || !isPinMamePluginUsed(game, emulator)) {
        return folder;
      }
    }
    return new File(game.getGameFolder(), kind + "/" + subfolder);
  }

  @NonNull
  private static File findTableColorizationFolder(@NonNull Game game, String subfolder, @NonNull String kind) {
    File tableFolder = game.getGameFolder();
    return findColorizationFolder(new File(tableFolder, kind + "/" + subfolder),
        new File(tableFolder, kind + "/pinmame/" + subfolder),
        new File(tableFolder, PINMAME_FOLDER + "/altcolor/" + subfolder));
  }

  /**
   * The Serum and VNI plugins of VPX 10.9 search a namespace folder first (serum/pinmame/&lt;rom&gt;), then the folder of
   * the ROM (serum/&lt;rom&gt;), then the legacy pinmame/altcolor/&lt;rom&gt; next to the table (vpinball
   * {@code serum.cpp GetColorization}, {@code vni.cpp}).
   *
   * @param defaultFolder the folder used when none of them exists, e.g. for a new colorization
   * @param others        the other folders in the order VPX searches them after the namespace folder
   * @return the first existing folder in the order of VPX, the default folder if none exists
   */
  @NonNull
  static File findColorizationFolder(@NonNull File defaultFolder, @NonNull File... others) {
    // the namespace folder (first of the others) comes before the default folder
    List<File> order = new ArrayList<>();
    if (others.length > 0) {
      order.add(others[0]);
    }
    order.add(defaultFolder);
    for (int i = 1; i < others.length; i++) {
      order.add(others[i]);
    }
    for (File folder : order) {
      if (containsFiles(folder)) {
        return folder;
      }
    }
    return defaultFolder;
  }

  /**
   * All folders that may hold the colorization of a ROM: one folder in the legacy layout,
   * the Serum and the VNI folder next to the table otherwise. Tables in the per table layout on a
   * Windows installation may also be colorized from the shared VPinMAME altcolor folder, since VPX only
   * reads the folders next to the table when the colorization runs through its plugins, while
   * VPinMAME/DmdDevice keeps using the shared folder.
   */
  @NonNull
  public List<File> getAltColorFolders(@NonNull Game game, String subfolder) {
    File serum = getSerumFolder(game, subfolder);
    File vni = getVniFolder(game, subfolder);
    if (serum.equals(vni)) {
      return List.of(serum);
    }

    GameEmulator emulator = game.getEmulator();
    // the plugins of VPX 10.9 never read the shared folder, it must not mix with (or be deleted together with) the files of the table
    boolean ownFiles = isPluginUsed(emulator, "PinMAME") && (containsFiles(serum) || containsFiles(vni));
    if (!ownFiles && emulator != null && isPreferLegacyFileStructure(emulator) && getConfiguredMameFolder(emulator) != null) {
      // distinct: with only one of SerumPath / VniPath set in VPinballX.ini, the other one is the shared folder
      return java.util.stream.Stream.of(serum, vni, getLegacyAltColorFolder(emulator, subfolder)).distinct().toList();
    }
    return List.of(serum, vni);
  }

  /**
   * The folder to open for the colorization of the table. The plugins of VPX 10.9 never read the shared VPinMAME altcolor
   * folder, so for the tables that use them it is the folder next to the table (or the one set for the plugin), even if
   * there are only shared files. It does not have to exist.
   *
   * @param folder the folder that shows the colorization, see {@link #getAltColorFolders(Game, String)}
   */
  @NonNull
  public File getAltColorOpenFolder(@NonNull Game game, @NonNull File folder) {
    GameEmulator emulator = game.getEmulator();
    String subfolder = folder.getName();
    if (emulator == null || !isPluginUsed(emulator, "PinMAME") || !isPinMamePluginUsed(game, emulator)) {
      return folder;
    }
    File shared = getLegacyAltColorFolder(emulator, subfolder);
    if (!folder.equals(shared)) {
      return folder;
    }
    // the install folder is still the shared one if the plugin is disabled
    List<File> candidates = java.util.stream.Stream.of(getSerumInstallFolder(game, subfolder), getVniInstallFolder(game, subfolder))
        .filter(f -> !f.equals(shared))
        .toList();
    return candidates.stream().filter(File::exists).findFirst().orElse(candidates.isEmpty() ? folder : candidates.getFirst());
  }

  /**
   * The shared VPinMAME folder is preferably the one derived from the emulator's own installation directory
   * (as configured in the frontend), since that reflects the table's actual VPinMAME folder even when Windows
   * has no ".vpx" file association to detect it from, e.g. for a portable or non-default installation.
   */
  private File getLegacyAltColorFolder(@NonNull GameEmulator emulator, String subfolder) {
    return new File(new File(getConfiguredMameFolder(emulator), "altcolor"), subfolder);
  }

  /**
   * The configured shared VPinMAME folder, which does not have to exist, see {@link #getLegacyMameFolder(GameEmulator)}.
   */
  @Nullable
  private File getConfiguredMameFolder(@NonNull GameEmulator emulator) {
    return !StringUtils.isEmpty(emulator.getMameDirectory()) ? emulator.getMameFolder() : vPinMameService.getMameFolder();
  }

  @NonNull
  public File getNvRamFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!isPerTableFileStructure(game)) {
      File folder = getPluginPinMameFolder(emulator, "nvram");
      if (folder == null) {
        folder = vPinMameService.getNvRamFolder();
      }
      if (folder == null) {
        folder = new File(emulator.getMameFolder(), "nvram");
      }
      return folder;
    }

    return new File(game.getGameFolder(), "pinmame/nvram/");
  }

  /**
   * The shared nvram folder of VPinMAME, or null if there is none, e.g. for a standalone installation.
   */
  @Nullable
  private File getLegacyNvRamFolder(@NonNull GameEmulator emulator) {
    File pluginFolder = getPluginPinMameFolder(emulator, "nvram");
    if (pluginFolder != null) {
      return pluginFolder;
    }
    File folder = vPinMameService.getNvRamFolder();
    if (folder == null && !StringUtils.isEmpty(emulator.getMameDirectory())) {
      folder = new File(emulator.getMameFolder(), "nvram");
    }
    return folder;
  }

  @NonNull
  public File getRomFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!isPerTableFileStructure(game)) {
      File folder = getPluginPinMameFolder(emulator, "roms");
      if (folder == null) {
        folder = vPinMameService.getRomsFolder();
      }
      if (folder == null) {
        folder = new File(emulator.getMameFolder(), "roms");
      }
      return folder;
    }

    return new File(game.getGameFolder(), "pinmame/roms/");
  }

  @NonNull
  public File getScriptsFolder(@NonNull Game game) {
    // the core scripts ship with VPX in both layouts; VPX searches the table folder before this one
    GameEmulator emulator = game.getEmulator();
    return new File(emulator.getInstallationFolder(), "scripts");
  }

  @Nullable
  public File getCfgFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!isPerTableFileStructure(game)) {
      File folder = getPluginPinMameFolder(emulator, "cfg");
      if (folder == null) {
        folder = vPinMameService.getCfgFolder();
      }
      if (folder == null) {
        folder = new File(emulator.getMameFolder(), "cfg");
      }
      return folder;
    }

    return new File(game.getGameFolder(), "pinmame/cfg/");
  }

  /**
   * The samples folder of PinMAME (the sample zips of a ROM, e.g. s3250u3.zip of the Gottlieb System 80 tables). In
   * the per table layout the PinMAME plugin of VPX 10.9 uses the pinmame folder next to the table for all its files,
   * the shared VPinMAME samples folder is not searched then.
   */
  @Nullable
  public File getSamplesFolder(@NonNull Game game) {
    if (isPerTableFileStructure(game)) {
      return new File(game.getGameFolder(), PINMAME_FOLDER + "/samples/");
    }
    GameEmulator emulator = game.getEmulator();
    return emulator != null ? getLegacySamplesFolder(emulator) : null;
  }

  /**
   * Finds a PinMAME file of the table by its name, in the pinmame folder next to the table (per table layout) first,
   * in the shared VPinMAME folder next.
   *
   * @param subfolder roms, nvram, cfg or samples
   * @return the existing file, or null if there is none
   */
  @Nullable
  public File findPinMameFile(@NonNull Game game, @NonNull String subfolder, @NonNull String fileName) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null) {
      return null;
    }
    List<File> folders = new ArrayList<>();
    if (isPerTableFileStructure(game)) {
      folders.add(new File(game.getGameFolder(), PINMAME_FOLDER + "/" + subfolder));
    }
    File legacyFolder = getSharedPinMameFolder(emulator, subfolder);
    if (legacyFolder != null) {
      folders.add(legacyFolder);
    }
    for (File folder : folders) {
      if (folder.isDirectory()) {
        File file = findIgnoreCase(folder, fileName);
        if (file.isFile()) {
          return file;
        }
      }
    }
    return null;
  }

  /**
   * @param subfolder roms, nvram, cfg or samples
   * @return the shared VPinMAME folder, null if there is none
   */
  @Nullable
  public File getSharedPinMameFolder(@NonNull GameEmulator emulator, @NonNull String subfolder) {
    return switch (subfolder) {
      case "roms" -> getLegacyRomFolder(emulator);
      case "nvram" -> getLegacyNvRamFolder(emulator);
      case "cfg" -> getLegacyCfgFolder(emulator);
      case "samples" -> getLegacySamplesFolder(emulator);
      default -> null;
    };
  }

  /**
   * The existing shared VPinMAME folder of the emulator, null if there is none.
   */
  @Nullable
  public File getSharedMameFolder(@NonNull GameEmulator emulator) {
    return getLegacyMameFolder(emulator);
  }

  /**
   * Finds a script the table loads with {@code ExecuteGlobal GetTextFile(..)} the way VPX searches it
   * (FileLocator::SearchScript): next to the table, for VPX 10.8.1+ also in its user and scripts folder, then in the
   * installation folder and its user, scripts and tables folder, last in the preference folder of VPX 10.8.1+ and its
   * user and scripts folder.
   *
   * @return the existing file, or null if VPX would not find it
   */
  @Nullable
  public File findScriptFile(@NonNull Game game, @NonNull String script) {
    String name = script.trim().replace('\\', '/');
    if (name.isEmpty() || game.getGameFile() == null) {
      return null;
    }
    List<File> folders = new ArrayList<>();
    File tableFolder = game.getGameFile().getParentFile();
    folders.add(tableFolder);
    GameEmulator emulator = game.getEmulator();
    if (emulator != null && emulator.isPerTableFileStructureSupported()) {
      folders.add(new File(tableFolder, "user"));
      folders.add(new File(tableFolder, "scripts"));
    }
    File installationFolder = emulator != null ? emulator.getInstallationFolder() : null;
    if (installationFolder != null) {
      folders.add(installationFolder);
      folders.add(getUserFolder(emulator));
      folders.add(new File(installationFolder, "scripts"));
      folders.add(new File(installationFolder, "tables"));
    }
    // then the preference folder of VPX 10.8.1+, e.g. %APPDATA%/VPinballX/10.9
    File prefFolder = emulator != null && vpxSettingsService != null ? vpxSettingsService.getPrefFolder(emulator) : null;
    if (prefFolder != null) {
      folders.add(prefFolder);
      folders.add(new File(prefFolder, "user"));
      folders.add(new File(prefFolder, "scripts"));
    }
    for (File folder : folders) {
      File file = findIgnoreCase(folder, name);
      if (file.isFile()) {
        return file;
      }
    }
    return null;
  }

  /**
   * The folder with the music of the table inside the music folder that is used for it, see {@link #getUsedMusicFolder(Game)}.
   */
  @Nullable
  public File getGameMusicFolder(@NonNull Game game) {
    File musicRoot = getUsedMusicFolder(game);
    return musicRoot != null ? getGameMusicFolder(game, musicRoot) : null;
  }

  @NonNull
  public File getGameMusicFolder(@NonNull Game game, @NonNull File musicRoot) {
    String effectiveRom = game.getRom();
    String assetsStr = game.getAssets();

    if (StringUtils.isEmpty(assetsStr)) {
      // No assets scanned — fall back to music root + ROM name as subfolder
      return StringUtils.isEmpty(effectiveRom) ? musicRoot : new File(musicRoot, effectiveRom);
    }

    // Collect distinct folder paths from the asset paths (e.g. "MFDOOM" from "MFDOOM/Attract*.mp3")
    Set<String> folders = new LinkedHashSet<>();
    for (String asset : assetsStr.split("\\|")) {
      if (StringUtils.isEmpty(asset)) {
        continue;
      }
      String folder = StringUtils.strip(FilenameUtils.getPath(asset), "/");
      if (!StringUtils.isEmpty(folder)) {
        folders.add(folder);
      }
    }

    if (folders.isEmpty()) {
      // All assets sit at the root level — return the root
      return musicRoot;
    }

    if (folders.size() == 1) {
      return new File(musicRoot, folders.iterator().next());
    }

    // Multiple folders: prefer the one whose last component matches the ROM name
    if (!StringUtils.isEmpty(effectiveRom)) {
      for (String folder : folders) {
        if (FilenameUtils.getName(folder).equalsIgnoreCase(effectiveRom)) {
          return new File(musicRoot, folder);
        }
      }
    }

    // No ROM match: pick the deepest folder (most path components)
    String deepest = folders.stream()
        .max(Comparator.comparingInt(f -> StringUtils.countMatches(f, '/') + 1))
        .orElseThrow();
    return new File(musicRoot, deepest);
  }


  /**
   * The music folder new files of the table are installed to.
   */
  @Nullable
  public File getMusicFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!isPerTableFileStructure(game)) {
      if (isVpx109(emulator) && game.getGameFolder() != null) {
        // VPX 10.9 prefers the music folder next to the table, it does not depend on the pinmame folder
        File tableMusicFolder = new File(game.getGameFolder(), "music/");
        if (tableMusicFolder.isDirectory()) {
          return tableMusicFolder;
        }
      }
      return getMusicFolder(emulator);
    }
    // VPX resolves PlayMusic() against the music folder next to the table
    return new File(game.getGameFolder(), "music/");
  }


  /**
   * The folders VPX searches the music of the table in, in this order. VPX 10.9 ({@code ScriptGlobalTable::PlayMusic}):
   * the music folder next to the table, then the ones of older versions, e.g. the music folder of the installation.
   */
  @NonNull
  public List<File> getMusicFolders(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!isVpx109(emulator) || game.getGameFolder() == null) {
      File musicFolder = getMusicFolder(game);
      return musicFolder != null ? List.of(musicFolder) : List.of();
    }
    Set<File> folders = new LinkedHashSet<>();
    folders.add(new File(game.getGameFolder(), "music"));
    if (emulator.getInstallationFolder() != null) {
      folders.add(new File(emulator.getInstallationFolder(), "Music"));
    }
    folders.add(game.getGameFolder());
    if (OSUtil.isWindows()) {
      folders.add(new File("C:\\Visual Pinball\\music"));
      String appData = System.getenv("APPDATA");
      if (!StringUtils.isEmpty(appData)) {
        folders.add(new File(appData, "VPinballX/music"));
      }
    }
    return new ArrayList<>(folders);
  }

  /**
   * The first music folder that has music of the table, {@link #getMusicFolder(Game)} if there is none.
   */
  @Nullable
  public File getUsedMusicFolder(@NonNull Game game) {
    for (File folder : getMusicFolders(game)) {
      if (MusicFiles.containsAny(folder, game.getAssets())) {
        return folder;
      }
    }
    return getMusicFolder(game);
  }

  private static boolean isVpx109(@Nullable GameEmulator emulator) {
    return emulator != null && emulator.isVpxEmulator() && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion());
  }

  @Nullable
  public File getMusicFolder(@NonNull GameEmulator emulator) {
    if (isPreferLegacyFileStructure(emulator)) {
      return new File(emulator.getInstallationFolder(), "Music/");
    }

    // without a table, there is no table folder to put the music next to
    return new File(emulator.getGamesFolder(), "music/");
  }

  /**
   * The user folder VPX writes the files of the table into (highscore text files via {@code UserDirectory}, VPReg):
   * <ul>
   *   <li>the user folder next to the table for the per table layout, and for every table of VPX 10.9 (vpinball
   *   {@code FileLocator::GetTablePath}, "AppPrefData" layout): it does not depend on the pinmame folder, a table in the
   *   tables folder itself uses {@code <tables>/user}</li>
   *   <li>the user folder of the installation otherwise, also for VPX 10.9 in its "AppOnly" layout, see
   *   {@link VpxSettingsService#isAppOnlyFileLayout(GameEmulator)}</li>
   * </ul>
   * VPX 10.9 still reads the user folder of the installation as long as the table has none, see
   * {@link #getLegacyUserFolder(Game)}.
   */
  @NonNull
  public File getUserFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (isPerTableFileStructure(game) || isVpx109TableUserFolder(game)) {
      return new File(game.getGameFolder(), "user/");
    }
    return new File(emulator.getInstallationFolder(), "User");
  }

  /**
   * The user folder of the installation, if VPX 10.9 still reads it for the given table: only as long as the table has
   * no user folder of its own (vpinball {@code FileLocator::GetTablePath}, read access).
   *
   * @return null if the table uses its own user folder only
   */
  @Nullable
  public File getLegacyUserFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !isVpx109TableUserFolder(game) || isPerTableFileStructure(game)) {
      return null;
    }
    File tableUserFolder = getUserFolder(game);
    // VPX only falls back to the installation folder while the table folder has no user folder (FileLocator::GetTablePath)
    if (tableUserFolder.isDirectory()) {
      return null;
    }
    File installationUserFolder = getUserFolder(emulator);
    return installationUserFolder.getAbsoluteFile().equals(tableUserFolder.getAbsoluteFile()) ? null : installationUserFolder;
  }

  /**
   * VPX 10.9 ignores the user folder of the installation as soon as the table has its own one.
   */
  private boolean isSharedUserFolderRead(@NonNull Game game) {
    return !isVpx109TableUserFolder(game) || !new File(game.getGameFile().getParentFile(), "user").isDirectory();
  }

  /**
   * @return true if VPX 10.9 keeps the user files of this table next to it, although it is not in the per table layout
   */
  private boolean isVpx109TableUserFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || game.getGameFile() == null || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())
        || !emulator.isVpxEmulator()) {
      return false;
    }
    return vpxSettingsService == null || !vpxSettingsService.isAppOnlyFileLayout(emulator);
  }

  public File getHighscoreTextFile(Game game) {
    if (!StringUtils.isEmpty(game.getHsFileName())) {
      File userFolder = getUserFolder(game);
      File f = findHighscoreTextFile(game, userFolder);
      if (f != null) {
        return f;
      }

      // tables in the per table layout may still be played by a VPX that writes into the shared user folder, VPX 10.9
      // reads it as long as the table has no user folder (files of 10.8 that were not migrated)
      if ((isPerTableFileStructure(game) || getLegacyUserFolder(game) != null) && game.getEmulator() != null) {
        f = findHighscoreTextFile(game, getUserFolder(game.getEmulator()));
        if (f != null) {
          return f;
        }
      }

      // VPX 10.9 writes into the user folder of the table's folder, the 10.9 transition guide also tells users to
      // copy their whole user folder into the tables folder
      for (File folder : getVpx109UserFolders(game)) {
        f = findHighscoreTextFile(game, folder);
        if (f != null) {
          return f;
        }
      }

      return new File(userFolder, game.getHsFileName());
    }
    return null;
  }

  /**
   * The user folders VPX 10.9 may use for a table that is not in the per table layout: the one in the folder of the
   * table and the one in the tables folder.
   */
  @NonNull
  private List<File> getVpx109UserFolders(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !emulator.isVpxEmulator()) {
      return List.of();
    }
    Set<File> folders = new LinkedHashSet<>();
    File gameFolder = game.getGameFile().getParentFile();
    if (gameFolder != null) {
      folders.add(new File(gameFolder, "user").getAbsoluteFile());
    }
    if (emulator.getGamesFolder() != null) {
      folders.add(new File(emulator.getGamesFolder(), "user").getAbsoluteFile());
    }
    folders.remove(getUserFolder(game).getAbsoluteFile());
    return List.copyOf(folders);
  }

  @Nullable
  private File findHighscoreTextFile(@NonNull Game game, @NonNull File userFolder) {
    File f = new File(userFolder, game.getHsFileName());
    if (f.exists()) {
      return f;
    }

    if (!StringUtils.isEmpty(game.getScannedHsFileName())) {
      f = new File(userFolder, game.getScannedHsFileName());
      if (f.exists()) {
        return f;
      }
    }
    return null;
  }

  /**
   * Lookup the game VPReg.stg file based on the game file first.
   * Check the emulator next.
   *
   * @param game the game to retrieve the VPReg.stg file for
   * @return the VPReg.stg file or null
   */
  @NonNull
  public VPRegFile getVPRegFileForGame(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    String tableName = game.getTableName();
    ScoringDBMapping highscoreMapping = systemService.getScoringDatabase().getHighscoreMapping(game.getRom());
    if (highscoreMapping == null) {
      highscoreMapping = systemService.getScoringDatabase().getHighscoreMapping(game.getScannedRom());
    }

    if (StringUtils.isEmpty(tableName) && highscoreMapping != null) {
      tableName = highscoreMapping.getTableName();
    }

    // VPX 10.9 writes user/VPReg.ini next to the table and only reads a legacy VPReg.stg if a value is missing there
    VPRegFile iniReg = findVPRegIni(game, tableName);
    if (iniReg != null) {
      return iniReg;
    }

    // with the per table layout, VPX writes it next to the table, so the shared one is only a fallback
    boolean sharedStgRead = isSharedUserFolderRead(game);
    File stgFile = new File(getUserFolder(emulator), "VPReg.stg");
    if (sharedStgRead && !isPerTableFileStructure(game) && stgFile.exists()) {
      VPRegFile reg = new VPRegFile(stgFile, game.getRom(), tableName);
      if (reg.isValid()) {
        return reg;
      }
    }

    // the user folder next to the table, where VPX 10.8.1 writes it
    File gameFileParent = game.getGameFile().getParentFile();
    File tableStgFile = new File(gameFileParent, "user/VPReg.stg");
    stgFile = tableStgFile;
    if (!stgFile.exists() && gameFileParent != null) {
      File grandparent = gameFileParent.getParentFile();
      if (grandparent != null) {
        File parentStgFile = new File(grandparent, "user/VPReg.stg");
        if (parentStgFile.exists()) {
          stgFile = parentStgFile;
        }
      }
    }

    VPRegFile reg = new VPRegFile(stgFile, game.getRom(), tableName);
    if (reg.isValid()) {
      return reg;
    }

    if (!StringUtils.isEmpty(game.getScannedRom())) {
      VPRegFile regScanned = new VPRegFile(stgFile, game.getScannedRom(), tableName);
      if (regScanned.isValid()) {
        return regScanned;
      }
    }

    // tables in the per table layout may still be played by a VPX that writes into the shared VPReg.stg
    File sharedStgFile = new File(getUserFolder(emulator), "VPReg.stg");
    if (sharedStgRead && isPerTableFileStructure(game) && sharedStgFile.exists()) {
      VPRegFile sharedReg = new VPRegFile(sharedStgFile, game.getRom(), tableName);
      if (sharedReg.isValid()) {
        return sharedReg;
      }
      if (!StringUtils.isEmpty(game.getScannedRom())) {
        VPRegFile sharedRegScanned = new VPRegFile(sharedStgFile, game.getScannedRom(), tableName);
        if (sharedRegScanned.isValid()) {
          return sharedRegScanned;
        }
      }
    }

    // nothing found: return the file where VPX writes it, the table's user folder in the per table layout
    if (isVPRegIniEmulator(emulator) && gameFileParent != null) {
      return new VPRegFile(new File(gameFileParent, "user/" + VPRegIni.FILE_NAME), game.getRom(), tableName);
    }
    if (!stgFile.exists()) {
      File expectedStgFile = isPerTableFileStructure(game) ? tableStgFile : new File(getUserFolder(emulator), "VPReg.stg");
      return new VPRegFile(expectedStgFile, game.getRom(), tableName);
    }
    return reg;
  }

  /**
   * VPX 10.9 stores the script values in user/VPReg.ini of the table's folder (or of the application folder when it
   * runs in its "app only" mode).
   *
   * @return the ini that holds an entry of the given game, or null if there is none
   */
  @Nullable
  private VPRegFile findVPRegIni(@NonNull Game game, @Nullable String tableName) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !emulator.isVpxEmulator()) {
      return null;
    }
    Set<File> candidates = new LinkedHashSet<>();
    File gameFolder = game.getGameFile().getParentFile();
    if (gameFolder != null) {
      candidates.add(new File(gameFolder, "user/" + VPRegIni.FILE_NAME).getAbsoluteFile());
    }
    candidates.add(new File(getUserFolder(emulator), VPRegIni.FILE_NAME).getAbsoluteFile());
    for (File candidate : candidates) {
      if (!candidate.isFile()) {
        continue;
      }
      VPRegFile reg = new VPRegFile(candidate, game.getRom(), tableName);
      if (reg.isValid()) {
        return reg;
      }
      if (!StringUtils.isEmpty(game.getScannedRom())) {
        reg = new VPRegFile(candidate, game.getScannedRom(), tableName);
        if (reg.isValid()) {
          return reg;
        }
      }
    }
    return null;
  }

  private static boolean isVPRegIniEmulator(@Nullable GameEmulator emulator) {
    return emulator != null && emulator.isVpxEmulator() && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion());
  }

  @Nullable
  public File getRomFile(@NonNull Game game) {
    return getRomFile(game, game.getRom());
  }

  /**
   * @param rom the ROM name to search for the table, e.g. one that is not saved yet
   */
  @Nullable
  public File getRomFile(@NonNull Game game, @Nullable String rom) {
    if (StringUtils.isEmpty(rom)) {
      return null;
    }

    // VPMU plays some ROMs from the file of another one
    File file = null;
    for (String name : VpmuRomSets.getRomFileNames(rom)) {
      File candidate = findRomFile(game, name);
      if (candidate != null && candidate.exists()) {
        return candidate;
      }
      file = file != null ? file : candidate;
    }
    return file;
  }

  @Nullable
  private File findRomFile(@NonNull Game game, @NonNull String rom) {
    File romFolder = getRomFolder(game);
    File romFile = romFolder.exists() ? findIgnoreCase(romFolder, rom + ".zip") : null;
    if (romFile != null && romFile.exists()) {
      return romFile;
    }

    // tables in the per table layout may still use the ROM from the shared VPinMAME roms folder
    if (isPerTableFileStructure(game)) {
      File legacyRomFolder = getLegacyRomFolder(game.getEmulator());
      if (legacyRomFolder != null && legacyRomFolder.exists()) {
        File legacyRomFile = findIgnoreCase(legacyRomFolder, rom + ".zip");
        if (legacyRomFile.exists()) {
          return legacyRomFile;
        }
      }
    }
    return romFile;
  }

  /**
   * VPX 10.8.1 and newer look for the ROM in the pinmame/roms folder next to a table in the per table layout. When
   * such a table is installed without its ROM, the matching ROM of the shared VPinMAME roms folder is copied next to
   * the table, so that the table folder is complete. The shared ROM is kept, other tables may still use it.
   *
   * @return the copied ROM file, or null if nothing has been copied: the table is not in the per table layout,
   * needs no ROM, already has one next to it, or no matching ROM exists in the shared VPinMAME roms folder
   */
  @Nullable
  public File copySharedRomToTableFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !emulator.isVpxEmulator() || !isPerTableFileStructure(game)) {
      return null;
    }

    String rom = !StringUtils.isEmpty(game.getRom()) ? game.getRom() : game.getScannedRom();
    if (StringUtils.isEmpty(rom)) {
      return null;
    }

    File romFolder = getRomFolder(game);
    File legacyRomFolder = getLegacyRomFolder(emulator);
    if (legacyRomFolder == null || !legacyRomFolder.exists()) {
      return null;
    }
    for (String name : VpmuRomSets.getRomFileNames(rom)) {
      rom = name;
      if (findIgnoreCase(legacyRomFolder, name + ".zip").isFile()) {
        break;
      }
    }
    File sharedRom = findIgnoreCase(legacyRomFolder, rom + ".zip");
    if (!sharedRom.isFile() || legacyRomFolder.getAbsoluteFile().equals(romFolder.getAbsoluteFile())) {
      return null;
    }
    if (romFolder.exists() && findIgnoreCase(romFolder, rom + ".zip").exists()) {
      // e.g. restored from a backup or uploaded without its parent
      copySharedParentRom(game, sharedRom, romFolder);
      return null;
    }

    File target = new File(romFolder, sharedRom.getName());
    try {
      if (!romFolder.exists() && !romFolder.mkdirs()) {
        LOG.error("Failed to create ROM folder \"{}\"", romFolder.getAbsolutePath());
        return null;
      }
      RomFileCopy.copy(sharedRom, target);
      LOG.info("Copied ROM \"{}\" next to table \"{}\": {}", sharedRom.getAbsolutePath(), game.getGameDisplayName(), target.getAbsolutePath());

      copySharedParentRom(game, sharedRom, romFolder);
      return target;
    }
    catch (Exception e) {
      LOG.error("Failed to copy ROM \"{}\" to \"{}\": {}", sharedRom.getAbsolutePath(), target.getAbsolutePath(), e.getMessage(), e);
      return null;
    }
  }

  /**
   * A split clone ROM does not start without its parent, which must be next to it. The same applies to the settings of a Godot
   * game of VPMU.
   */
  private void copySharedParentRom(@NonNull Game game, @NonNull File sharedRom, @NonNull File romFolder) {
    List<File> files = new ArrayList<>(vPinMameService.getParentRomFiles(sharedRom));
    File godotOverride = RomFileCopy.findGodotOverride(sharedRom);
    if (godotOverride != null) {
      files.add(godotOverride);
    }
    for (File parentRom : files) {
      File parentTarget = new File(romFolder, parentRom.getName());
      if (parentTarget.exists()) {
        continue;
      }
      try {
        org.apache.commons.io.FileUtils.copyFile(parentRom, parentTarget);
        LOG.info("Copied parent ROM \"{}\" next to table \"{}\": {}", parentRom.getAbsolutePath(), game.getGameDisplayName(), parentTarget.getAbsolutePath());
      }
      catch (Exception e) {
        LOG.error("Failed to copy parent ROM \"{}\" to \"{}\": {}", parentRom.getAbsolutePath(), parentTarget.getAbsolutePath(), e.getMessage(), e);
      }
    }
  }

  /**
   * VPX 10.8.1 and newer look for the ALT sound in the altsound/&lt;rom&gt; folder next to a table in the per table
   * layout. When such a table is installed without an ALT sound, the one of the shared VPinMAME altsound folder is
   * copied next to the table. The shared ALT sound is kept, other tables may still use it.
   *
   * @return the folder the ALT sound has been copied to, or null if nothing has been copied: the table is not in the
   * per table layout, has no ROM, already has an ALT sound next to it, or there is none in the shared VPinMAME folder
   */
  @Nullable
  public File copySharedAltSoundToTableFolder(@NonNull Game game) {
    String rom = getPerTableRom(game);
    File mameFolder = rom != null ? getLegacyMameFolder(game.getEmulator()) : null;
    if (mameFolder == null) {
      return null;
    }

    File sharedFolder = findIgnoreCase(new File(mameFolder, "altsound"), rom);
    File target = getAltSoundFolder(game, sharedFolder.getName());
    if (!containsFiles(sharedFolder) || containsFiles(target) || isSameFolder(sharedFolder, target)) {
      return null;
    }

    try {
      org.apache.commons.io.FileUtils.copyDirectory(sharedFolder, target);
      LOG.info("Copied ALT sound \"{}\" next to table \"{}\": {}", sharedFolder.getAbsolutePath(), game.getGameDisplayName(), target.getAbsolutePath());
      return target;
    }
    catch (Exception e) {
      LOG.error("Failed to copy ALT sound \"{}\" to \"{}\": {}", sharedFolder.getAbsolutePath(), target.getAbsolutePath(), e.getMessage(), e);
      return null;
    }
  }

  /**
   * VPX 10.8.1 and newer look for the colorization in the serum/&lt;rom&gt; (.cRZ, .cROMc) and vni/&lt;rom&gt; (.vni,
   * .pal, .pac) folders next to a table in the per table layout. When such a table is installed without one, the files
   * of the shared VPinMAME altcolor/&lt;rom&gt; folder are copied into these folders, split by their type. The shared
   * files are kept, other tables may still use them.
   *
   * @return the folders files have been copied to, empty if nothing has been copied: the table is not in the per table
   * layout, has no ROM, already has a colorization next to it, or there is none in the shared VPinMAME folder
   */
  @NonNull
  public List<File> copySharedAltColorToTableFolder(@NonNull Game game) {
    String rom = getPerTableRom(game);
    File mameFolder = rom != null ? getLegacyMameFolder(game.getEmulator()) : null;
    if (mameFolder == null) {
      return List.of();
    }

    File sharedFolder = findIgnoreCase(new File(mameFolder, "altcolor"), rom);
    File[] sharedFiles = sharedFolder.listFiles(File::isFile);
    if (sharedFiles == null || sharedFiles.length == 0) {
      return List.of();
    }
    // only the folders next to the table, getAltColorFolders() also lists the shared folder for legacy emulators
    List<File> targetFolders = List.of(getSerumFolder(game, sharedFolder.getName()), getVniFolder(game, sharedFolder.getName()));
    if (targetFolders.stream().anyMatch(f -> containsFiles(f) || isSameFolder(sharedFolder, f))) {
      return List.of();
    }

    Set<File> copiedTo = new LinkedHashSet<>();
    for (File sharedFile : sharedFiles) {
      String suffix = FilenameUtils.getExtension(sharedFile.getName());
      boolean serum = UploaderAnalysis.SERUM_SUFFIX.equalsIgnoreCase(suffix) || UploaderAnalysis.CROMC_SUFFIX.equalsIgnoreCase(suffix);
      File targetFolder = serum ? getSerumFolder(game, sharedFolder.getName()) : getVniFolder(game, sharedFolder.getName());
      File target = new File(targetFolder, sharedFile.getName());
      try {
        org.apache.commons.io.FileUtils.copyFile(sharedFile, target);
        copiedTo.add(targetFolder);
      }
      catch (Exception e) {
        LOG.error("Failed to copy ALT color file \"{}\" to \"{}\": {}", sharedFile.getAbsolutePath(), target.getAbsolutePath(), e.getMessage(), e);
      }
    }
    if (!copiedTo.isEmpty()) {
      LOG.info("Copied ALT color \"{}\" next to table \"{}\": {}", sharedFolder.getAbsolutePath(), game.getGameDisplayName(), copiedTo);
    }
    return List.copyOf(copiedTo);
  }

  /**
   * The ROM of a VPX table in the per table layout, or null if it is no such table or has no ROM.
   */
  @Nullable
  private String getPerTableRom(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !emulator.isVpxEmulator() || !isPerTableFileStructure(game)) {
      return null;
    }
    String rom = !StringUtils.isEmpty(game.getRom()) ? game.getRom() : game.getScannedRom();
    return StringUtils.isEmpty(rom) ? null : rom;
  }

  /**
   * The shared VPinMAME folder, or null if there is none, e.g. for a standalone installation.
   */
  @Nullable
  private File getLegacyMameFolder(@NonNull GameEmulator emulator) {
    File folder = getConfiguredMameFolder(emulator);
    return folder != null && folder.isDirectory() ? folder : null;
  }

  /**
   * The folder the PinMAME plugin of VPX 10.9 uses for the tables without a pinmame/roms folder next to them (vpinball
   * {@code PinMAMEPlugin.cpp}): {@code [Plugin.PinMAME] PinMAMEPath}, otherwise the VPinMAME installation. libpinmame
   * reads the alias file {@code alias.txt} from it, not VPMAlias.txt.
   *
   * @return null for other VPX versions or if there is no such folder
   */
  @Nullable
  public File getPinMamePluginFolder(@Nullable GameEmulator emulator) {
    if (emulator == null || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion()) || !emulator.isVpxEmulator()) {
      return null;
    }
    File pinMamePath = getPluginFolders(emulator).pinMamePath();
    if (pinMamePath != null) {
      return pinMamePath;
    }
    File mameFolder = getConfiguredMameFolder(emulator);
    return mameFolder != null && mameFolder.isDirectory() ? mameFolder : null;
  }

  /**
   * The folders set in the VPinballX.ini of the emulator for its plugins, see {@link VpxPluginFolders}.
   */
  @NonNull
  private VpxPluginFolders getPluginFolders(@Nullable GameEmulator emulator) {
    VpxPluginFolders folders = vpxSettingsService != null ? vpxSettingsService.getPluginFolders(emulator) : null;
    return folders != null ? folders : VpxPluginFolders.NONE;
  }

  /**
   * A subfolder (roms, nvram, cfg) of the PinMAME folder set in the VPinballX.ini ({@code [Plugin.PinMAME] PinMAMEPath}).
   * The PinMAME plugin uses it instead of the VPinMAME folders for the tables without pinmame/roms next to them.
   *
   * @return null if no PinMAME folder is set
   */
  @Nullable
  private File getPluginPinMameFolder(@NonNull GameEmulator emulator, @NonNull String subfolder) {
    File pinMamePath = getPluginFolders(emulator).pinMamePath();
    return pinMamePath != null ? new File(pinMamePath, subfolder) : null;
  }

  private static boolean containsFiles(@NonNull File folder) {
    String[] names = folder.list();
    return names != null && names.length > 0;
  }

  private static boolean isSameFolder(@NonNull File a, @NonNull File b) {
    return a.getAbsoluteFile().equals(b.getAbsoluteFile());
  }

  /**
   * The shared cfg folder of VPinMAME, or null if there is none, e.g. for a standalone installation.
   */
  @Nullable
  private File getLegacyCfgFolder(@NonNull GameEmulator emulator) {
    File pluginFolder = getPluginPinMameFolder(emulator, "cfg");
    if (pluginFolder != null) {
      return pluginFolder;
    }
    File folder = vPinMameService.getCfgFolder();
    if (folder == null && !StringUtils.isEmpty(emulator.getMameDirectory())) {
      folder = new File(emulator.getMameFolder(), "cfg");
    }
    return folder;
  }

  /**
   * The shared samples folder of VPinMAME, or null if there is none.
   */
  @Nullable
  private File getLegacySamplesFolder(@NonNull GameEmulator emulator) {
    File pluginFolder = getPluginPinMameFolder(emulator, "samples");
    if (pluginFolder != null) {
      return pluginFolder;
    }
    File folder = vPinMameService.getSamplesFolder();
    if (folder == null) {
      File mameFolder = getConfiguredMameFolder(emulator);
      folder = mameFolder != null ? new File(mameFolder, "samples") : null;
    }
    return folder;
  }

  /**
   * The shared roms folder of VPinMAME, or null if there is none, e.g. for a standalone installation.
   */
  @Nullable
  private File getLegacyRomFolder(@NonNull GameEmulator emulator) {
    File pluginFolder = getPluginPinMameFolder(emulator, "roms");
    if (pluginFolder != null) {
      return pluginFolder;
    }
    File folder = vPinMameService.getRomsFolder();
    if (folder == null && !StringUtils.isEmpty(emulator.getMameDirectory())) {
      folder = new File(emulator.getMameFolder(), "roms");
    }
    return folder;
  }

  @Nullable
  public File getFpRamFile(@NonNull Game game) {
    if (game.getEmulator() == null) {
      return null;
    }

    File fpRamFolder = new File(game.getEmulator().getInstallationFolder(), "fpRAM");
    if (!fpRamFolder.exists()) {
      LOG.warn("Invalid fpRAM folder: {}", fpRamFolder);

      File installationFolder = game.getEmulator().getInstallationFolder();
      if (installationFolder.exists()) {
        fpRamFolder = new File(game.getEmulator().getInstallationFolder().getParentFile(), "fpRAM");
        if (!fpRamFolder.exists()) {
          LOG.warn("Fallback fpRAM folder also not found: {}", fpRamFolder);
          return null;
        }
      }
    }

    String name = FilenameUtils.getBaseName(game.getGameFileName()) + ".fpRAM";
    File fpRamFile = new File(fpRamFolder, name);
    if (fpRamFile.exists()) {
      return fpRamFile;
    }
    return null;
  }

  @Nullable
  public File getNvRamFile(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null) {
      return null;
    }

    if (!isPerTableFileStructure(game)) {
      // the registry folder of VPinMAME first, since the emulator has no mame directory when VPinMAME is not
      // installed in the VPX installation folder, e.g. for a separate VPX 10.8.1 installation
      File legacyNvRamFolder = getLegacyNvRamFolder(emulator);
      if (legacyNvRamFolder == null) {
        return null;
      }
      return resolveNvRamFile(game, legacyNvRamFolder);
    }

    File nvRamFile = resolveNvRamFile(game, getNvRamFolder(game));
    if (isTableNvRamFolderUsed(game, emulator)) {
      return nvRamFile;
    }
    // VPinMAME may still write the nvram of a table in the per table layout into its shared nvram folder,
    // so use the shared one if there is no table specific one or the shared one has been written more recently
    File legacyNvRamFolder = getLegacyNvRamFolder(emulator);
    if (legacyNvRamFolder != null && legacyNvRamFolder.exists()) {
      File legacyNvRamFile = resolveNvRamFile(game, legacyNvRamFolder);
      if (legacyNvRamFile.exists() && (!nvRamFile.exists() || legacyNvRamFile.lastModified() > nvRamFile.lastModified())) {
        return legacyNvRamFile;
      }
    }
    return nvRamFile;
  }

  /**
   * All existing nvram files {@link #getNvRamFile(Game)} chooses from. For tables in the per table layout, there may be one
   * next to the table and one in the shared folder of VPinMAME.
   */
  @NonNull
  public List<File> getNvRamFiles(@NonNull Game game) {
    List<File> result = new ArrayList<>();
    GameEmulator emulator = game.getEmulator();
    File current = getNvRamFile(game);
    if (emulator == null || current == null) {
      return result;
    }
    if (current.exists()) {
      result.add(current);
    }
    if (isPerTableFileStructure(game)) {
      File tableNvRam = resolveNvRamFile(game, getNvRamFolder(game));
      if (tableNvRam.exists() && !result.contains(tableNvRam)) {
        result.add(tableNvRam);
      }
      File legacyNvRamFolder = isTableNvRamFolderUsed(game, emulator) ? null : getLegacyNvRamFolder(emulator);
      if (legacyNvRamFolder != null && legacyNvRamFolder.exists()) {
        File legacyNvRam = resolveNvRamFile(game, legacyNvRamFolder);
        if (legacyNvRam.exists() && !result.contains(legacyNvRam)) {
          result.add(legacyNvRam);
        }
      }
    }
    return result;
  }

  /**
   * The PinMAME plugin of VPX 10.9 only uses the pinmame folder next to the table if it contains a roms folder. The shared
   * folder of VPinMAME is not read or written then.
   */
  private boolean isTableNvRamFolderUsed(@NonNull Game game, @NonNull GameEmulator emulator) {
    return isPluginUsed(emulator, "PinMAME")
        && new File(game.getGameFolder(), PINMAME_FOLDER + "/roms").isDirectory()
        && isPinMamePluginUsed(game, emulator);
  }

  @NonNull
  private File resolveNvRamFile(@NonNull Game game, @NonNull File nvRamFolder) {
    String rom = game.getRom();
    File defaultNvRam = findIgnoreCase(nvRamFolder, rom + ".nv");
    // the PinMAME plugin of VPX 10.9 ignores the NVOffset and always writes <rom>.nv
    GameEmulator emulator = game.getEmulator();
    int nvOffset = game.getNvOffset();
    boolean offsetIgnored = nvOffset != 0 && isPluginUsed(emulator, "PinMAME") && isPinMamePluginUsed(game, emulator);
    if (offsetIgnored) {
      nvOffset = 0;
    }
    if (defaultNvRam.exists() && nvOffset == 0) {
      return defaultNvRam;
    }

    if (!StringUtils.isEmpty(game.getScannedRom())) {
      File defaultNvRam2 = findIgnoreCase(nvRamFolder, game.getScannedRom() + ".nv");
      if (defaultNvRam2.exists() && nvOffset == 0) {
        return defaultNvRam2;
      }
    }
    if (offsetIgnored) {
      return defaultNvRam;
    }

    //if the text file exists, the version matches with the current table, so this one was played last and the default nvram has the latest score
    File versionTextFile = findIgnoreCase(nvRamFolder, game.getRom() + " v" + game.getNvOffset() + ".txt");
    if (versionTextFile.exists()) {
      return defaultNvRam;
    }

    if (!StringUtils.isEmpty(game.getScannedRom())) {
      File versionTextFile2 = findIgnoreCase(nvRamFolder, game.getScannedRom() + " v" + game.getNvOffset() + ".txt");
      if (versionTextFile2.exists()) {
        return findIgnoreCase(nvRamFolder, game.getScannedRom() + ".nv");
      }
    }

    //else, we can check if a nv file with the alias and version exists which means the another table with the same rom has been played after this table
    File nvOffsettedNvRam = findIgnoreCase(nvRamFolder, rom + " v" + game.getNvOffset() + ".nv");
    if (nvOffsettedNvRam.exists()) {
      return nvOffsettedNvRam;
    }

    return defaultNvRam;
  }

  @Nullable
  public File getCfgFile(@NonNull Game game) {
    File folder = getCfgFolder(game);
    if (!StringUtils.isEmpty(game.getRom()) && folder != null) {
      File f = findIgnoreCase(folder, game.getRom() + ".cfg");
      if (f.exists()) {
        return f;
      }
    }

    if (!StringUtils.isEmpty(game.getScannedRom())) {
      File scannedRom = findIgnoreCase(folder, game.getScannedRom() + ".cfg");
      if (scannedRom.exists()) {
        return scannedRom;
      }
    }
    return null;
  }

  /**
   * PinMAME names its files after the lowercase ROM name, while table scripts may spell the ROM in any case
   * (cGameName = "SS_15"). Finds the existing file regardless of case, for case-sensitive file systems.
   *
   * @return the existing file, or the file with the given name if there is none
   */
  @NonNull
  public static File findIgnoreCase(@NonNull File folder, @NonNull String name) {
    File file = new File(folder, name);
    if (!file.exists()) {
      File[] matches = folder.listFiles((dir, candidate) -> candidate.equalsIgnoreCase(name));
      if (matches != null && matches.length > 0) {
        return matches[0];
      }
    }
    return file;
  }

  /**
   * The user folder of the installation, "User" on Windows but "user" in the standalone builds.
   */
  @NonNull
  private File getUserFolder(@NonNull GameEmulator emulator) {
    File installationFolder = emulator.getInstallationFolder();
    File userFolder = new File(installationFolder, "User");
    File lowerCase = new File(installationFolder, "user");
    return !userFolder.exists() && lowerCase.exists() ? lowerCase : userFolder;
  }

  /**
   * Whether the files of the given table are kept next to it, in the VPX 10.8.1 layout (pinmame/roms, pinmame/nvram,
   * altsound, serum, vni, music, user, ...), instead of the shared folders of the installation.
   * <p>
   * This is the case for all tables of an emulator without the legacy file structure, see
   * {@link #isPreferLegacyFileStructure(GameEmulator, boolean)}. Other tables use it when they live in their own
   * subfolder of the games folder that contains a {@value #PINMAME_FOLDER} folder, e.g. after they have been
   * moved to a VPX 10.8.1 installation, see {@link #createPerTableFileStructure(File)}.
   */
  public boolean isPerTableFileStructure(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null) {
      return false;
    }
    if (!isPreferLegacyFileStructure(emulator)) {
      return true;
    }
    return isPerTableFolder(game.getGameFolder(), emulator.getGamesFolder());
  }

  /**
   * The PUP pack in the pupvideos folder next to a table that lives in a folder of its own, which VPX 10.8.1 and newer
   * prefer over the PUPVideos folder of the PinUP Player installation. Packs of PinMAME games may be in a "pinmame"
   * subfolder, which VPX searches first.
   *
   * @return the existing PUP pack folder, or null if the table has none next to it
   */
  @Nullable
  public File getTablePupPackFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!game.isVpxGame() || emulator == null || game.getGameFile() == null
        || !isOwnTableFolder(game.getGameFolder(), emulator.getGamesFolder())) {
      return null;
    }
    File pupVideos = new File(game.getGameFolder(), "pupvideos");
    if (!pupVideos.isDirectory()) {
      return null;
    }
    for (String name : new String[]{game.getPupPackName(), game.getScannedPupPackName(), game.getRomAlias(), game.getRom()}) {
      if (!StringUtils.isEmpty(name)) {
        File pinMameFolder = findIgnoreCase(findIgnoreCase(pupVideos, PINMAME_FOLDER), name);
        if (pinMameFolder.isDirectory()) {
          return pinMameFolder;
        }
        File folder = findIgnoreCase(pupVideos, name);
        if (folder.isDirectory()) {
          return folder;
        }
      }
    }
    return null;
  }

  public static boolean isPerTableFolder(@Nullable File tableFolder, @Nullable File gamesFolder) {
    return isOwnTableFolder(tableFolder, gamesFolder) && new File(tableFolder, PINMAME_FOLDER).isDirectory();
  }

  /**
   * Whether the table folder is a subfolder of the tables folder, not the tables folder itself.
   */
  public static boolean isOwnTableFolder(@Nullable File tableFolder, @Nullable File gamesFolder) {
    return tableFolder != null && (gamesFolder == null || !tableFolder.getAbsoluteFile().equals(gamesFolder.getAbsoluteFile()));
  }

  /**
   * Marks the given table folder to use the VPX 10.8.1 layout by creating its {@value #PINMAME_FOLDER} folder
   * with the roms and nvram subfolders, see {@link #isPerTableFileStructure(Game)}.
   */
  public void createPerTableFileStructure(@NonNull File tableFolder) {
    File pinmameFolder = new File(tableFolder, PINMAME_FOLDER);
    for (String name : List.of("roms", "nvram")) {
      File folder = new File(pinmameFolder, name);
      if (!folder.exists() && !folder.mkdirs()) {
        LOG.error("Failed to create \"{}\"", folder.getAbsolutePath());
      }
    }
  }

  /**
   * Lets a table without a ROM of its own use the shared VPinMAME folder. The empty folders below {@value #PINMAME_FOLDER}
   * are deleted: with an (empty) roms folder next to the table, the PinMAME plugin of VPX 10.9 does not read the shared
   * folder. Existing files next to the table are kept.
   *
   * @return true if the table uses the shared folder now, false if it has files in its own roms folder or if there is no
   * shared folder. The table needs all its PinMAME files next to it then.
   */
  public boolean useSharedPinMameFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    File sharedRomFolder = emulator != null ? getLegacyRomFolder(emulator) : null;
    if (sharedRomFolder == null || !sharedRomFolder.isDirectory() || game.getGameFolder() == null) {
      return false;
    }
    File pinmameFolder = new File(game.getGameFolder(), PINMAME_FOLDER);
    File romFolder = new File(pinmameFolder, "roms");
    // delete() only deletes empty folders
    if (romFolder.exists() && !romFolder.delete()) {
      return false;
    }
    File[] folders = pinmameFolder.listFiles(File::isDirectory);
    for (File folder : folders != null ? folders : new File[0]) {
      folder.delete();
    }
    pinmameFolder.delete();
    LOG.info("\"{}\" uses the shared PinMAME folder \"{}\"", game.getGameDisplayName(), sharedRomFolder.getParent());
    return true;
  }

  private boolean isPreferLegacyFileStructure(@NonNull GameEmulator emulator) {
    return isPreferLegacyFileStructure(emulator, OSUtil.isWindows());
  }

  /**
   * Windows installs keep PinMAME files in the shared VPinMAME folder. A standalone install without that folder
   * keeps them next to each table, e.g. Tables/Twister/pinmame/roms, as VPX 10.8.1 does.
   */
  public static boolean isPreferLegacyFileStructure(@NonNull GameEmulator emulator, boolean windows) {
    return windows || emulator.getMameDirectory() != null;
  }
}
