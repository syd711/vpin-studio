package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.backups.BackupMameData;
import de.mephisto.vpin.restclient.dmd.DMDInfoZone;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * See https://www.vpforums.org/index.php?showtopic=37182
 * for a description about all mame options.
 */
@Service
public class VPinMameService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static String KEY_SKIP_STARTUP_TEST = "cheat";
  private final static String KEY_USE_SOUND = "sound";
  private final static String KEY_USE_SAMPLES = "samples";
  private final static String KEY_DMD_COMPACT = "dmd_compact";
  private final static String KEY_DMD_DOUBLE_SIZE = "dmd_doublesize";
  private final static String KEY_IGNORE_ROM_ERRORS = "ignore_rom_crc";
  private final static String KEY_CABINET_MODE = "cabinet_mode";
  private final static String KEY_SHOW_DMD = "showwindmd";
  private final static String KEY_USER_EXTERNAL_DMD = "showpindmd";
  private final static String KEY_COLORIZE_DMD = "dmd_colorize";
  private final static String KEY_SOUND_MODE = "sound_mode";
  private final static String KEY_FORCE_STEREO = "force_stereo";
  private final static String KEY_VOLUME = "volume";

  public final static String MAME_REG_FOLDER_KEY = "SOFTWARE\\Freeware\\Visual PinMame\\";

  /** the names of bad ROMs → the VPinMAME folders they have been found in */
  private final Map<String, Set<File>> romValidationCache = new ConcurrentHashMap<>();

  /** see {@link #getCloneParents()} */
  private volatile Map<String, String> cloneParents;

  @Autowired
  protected SystemService systemService;

  @Lazy
  @Autowired
  private FolderLookupService folderLookupService;

  @Lazy
  @Autowired
  private EmulatorService emulatorService;

  @Lazy
  @Autowired
  private ComponentRepository componentRepository;

  @Lazy
  @Autowired
  private RomSetService romSetService;

  private File mameFolder;


  public boolean clearGamesCache(List<Game> knownGames) {
    return true;
  }

  public void clearValidationsCache(List<GameEmulator> gameEmulators) {
    long l = System.currentTimeMillis();
    romValidationCache.clear();
    List<File> folders = new ArrayList<>();
    for (GameEmulator gameEmulator : gameEmulators) {
      if (gameEmulator.isVpxEmulator() && !folders.contains(gameEmulator.getMameFolder())) {
        folders.add(gameEmulator.getMameFolder());
      }
    }

    for (File folder : folders) {
      LOG.info("validate Roms folder '{}'...", folder.getAbsolutePath());
      validateRoms(folder);
    }

    // the PinMAME plugin of VPX 10.9 reads the ROMs of its own folder if one is set
    for (GameEmulator gameEmulator : gameEmulators) {
      File pluginFolder = gameEmulator.isVpxEmulator() ? folderLookupService.getPinMamePluginFolder(gameEmulator) : null;
      if (pluginFolder != null && folders.stream().noneMatch(folder -> isSameFolder(pluginFolder, folder))) {
        LOG.info("validate Roms folder '{}'...", pluginFolder.getAbsolutePath());
        validateRoms(getMameExe(pluginFolder) != null ? pluginFolder : gameEmulator.getMameFolder(), pluginFolder);
        folders.add(pluginFolder);
      }
    }
    LOG.info("ROM validation took {}ms.", (System.currentTimeMillis() - l));
  }

  public boolean clearCacheFor(@Nullable String rom) {
    return false;
  }

  @Nullable
  public Map<String, Object> getOptionsRaw(@Nullable String rom) {
    if (rom == null) {
      return null;
    }

    List<String> romFolders = getMameEntries(false);
    if (romFolders.contains(rom.toLowerCase()) || romFolders.contains(rom)) {
      return systemService.getCurrentUserValues(MAME_REG_FOLDER_KEY + rom);
    }
    return null;
  }


  /**
   * The raw registry values of the given ROM key, empty when the key does not exist.
   * Unlike {@link #getOptions(String)} there is no fallback to the default key.
   */
  @NonNull
  public Map<String, Object> getRegistryValues(@NonNull String rom) {
    Map<String, Object> values = systemService.getCurrentUserValues(MAME_REG_FOLDER_KEY + rom);
    return values != null ? values : Collections.emptyMap();
  }

  @NonNull
  public VPinMameOptions getOptions(@NonNull String rom) {
    VPinMameOptions options = new VPinMameOptions();
    options.setRom(rom);

    Map<String, Object> values = systemService.getCurrentUserValues(MAME_REG_FOLDER_KEY + rom);
    options.setExistInRegistry(!values.isEmpty());
    if (values.isEmpty()) {
      values = systemService.getCurrentUserValues(MAME_REG_FOLDER_KEY + VPinMameOptions.DEFAULT_KEY);
    }

    options.setSkipPinballStartupTest(getBoolean(values, KEY_SKIP_STARTUP_TEST));
    options.setUseSound(getBoolean(values, KEY_USE_SOUND));
    options.setUseSamples(getBoolean(values, KEY_USE_SAMPLES));
    options.setCompactDisplay(getBoolean(values, KEY_DMD_COMPACT));
    options.setDoubleDisplaySize(getBoolean(values, KEY_DMD_DOUBLE_SIZE));
    options.setUseSamples(getBoolean(values, KEY_USE_SAMPLES));
    options.setIgnoreRomCrcError(getBoolean(values, KEY_IGNORE_ROM_ERRORS));
    options.setCabinetMode(getBoolean(values, KEY_CABINET_MODE));
    options.setShowDmd(getBoolean(values, KEY_SHOW_DMD));
    options.setUseExternalDmd(getBoolean(values, KEY_USER_EXTERNAL_DMD));
    options.setColorizeDmd(getBoolean(values, KEY_COLORIZE_DMD));
    options.setSoundMode(getInteger(values, KEY_SOUND_MODE));
    options.setForceStereo(getBoolean(values, KEY_FORCE_STEREO));
    options.setVolume(getHex(values, KEY_VOLUME));
    return options;
  }


  public void saveRegistryData(@NonNull BackupMameData mameData) {
    String rom = mameData.getRom();
    Set<Map.Entry<String, Object>> entries = mameData.getRegistryData().entrySet();
    if (!entries.isEmpty()) {
      systemService.createUserKey(MAME_REG_FOLDER_KEY + rom);

      for (Map.Entry<String, Object> entry : entries) {
        String key = entry.getKey();
        Object value = entry.getValue();

        if (value instanceof Integer) {
          systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, key, (Integer) value);
        }
      }
    }
  }

  public VPinMameOptions saveOptions(@NonNull VPinMameOptions options) {
    String rom = options.getRom();

    if (!options.isExistInRegistry()) {
      systemService.createUserKey(MAME_REG_FOLDER_KEY + rom);
    }
    options.setExistInRegistry(true);

    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_SKIP_STARTUP_TEST, options.isSkipPinballStartupTest() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_USE_SOUND, options.isUseSound() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_USE_SAMPLES, options.isUseSamples() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_DMD_COMPACT, options.isCompactDisplay() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_DMD_DOUBLE_SIZE, options.isDoubleDisplaySize() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_IGNORE_ROM_ERRORS, options.isIgnoreRomCrcError() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_CABINET_MODE, options.isCabinetMode() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_SHOW_DMD, options.isShowDmd() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_USER_EXTERNAL_DMD, options.isUseExternalDmd() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_COLORIZE_DMD, options.isColorizeDmd() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_SOUND_MODE, options.getSoundMode());
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_FORCE_STEREO, options.isForceStereo() ? 1 : 0);
    systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom, KEY_VOLUME, options.getVolume());

    getMameEntries(true);
    return getOptions(rom);
  }

  public boolean deleteOptions(String rom) {
    systemService.deleteUserKey(MAME_REG_FOLDER_KEY + rom);
    return true;
  }

  /**
   * Fill the zone with info form registry
   *
   * @return true if the DmdPosition is rom specific or false if this is default
   */
  public boolean fillDmdPosition(String rom, DMDInfoZone dmdinfo) {
    List<String> romFolders = getMameEntries(false);
    boolean existInRegistry = romFolders.stream().anyMatch(rom::equalsIgnoreCase);

    Map<String, Object> values = systemService.getCurrentUserValues(MAME_REG_FOLDER_KEY +
        (existInRegistry ? rom : VPinMameOptions.DEFAULT_KEY));
    dmdinfo.setX(getInteger(values, "dmd_pos_x"));
    dmdinfo.setY(getInteger(values, "dmd_pos_y"));
    dmdinfo.setWidth(getInteger(values, "dmd_width"));
    dmdinfo.setHeight(getInteger(values, "dmd_height"));
    return existInRegistry;
  }

  public boolean saveDmdPosition(String rom, DMDInfoZone dmdinfo) {
    List<String> romFolders = getMameEntries(true);
    if (romFolders.stream().noneMatch(rom::equalsIgnoreCase)) {
      systemService.createUserKey(MAME_REG_FOLDER_KEY + rom);
      getMameEntries(true);
    }
    String regkey = MAME_REG_FOLDER_KEY + rom;
    systemService.setUserIntValue(regkey, "dmd_pos_x", dmdinfo.getX());
    systemService.setUserIntValue(regkey, "dmd_pos_y", dmdinfo.getY());
    systemService.setUserIntValue(regkey, "dmd_width", dmdinfo.getWidth());
    systemService.setUserIntValue(regkey, "dmd_height", dmdinfo.getHeight());
    return true;
  }


  /**
   * @return true if the cheat option (skip the startup test) is set in the registry key of the first given ROM name
   * that has one, there is no fallback to the default key
   */
  public boolean isCheat(String... roms) {
    Map<String, Object> values = getFirstRegistryValues(roms);
    return getBoolean(values, KEY_SKIP_STARTUP_TEST);
  }

  /**
   * @param values the registry values of a ROM, e.g. of a backup ({@code BackupMameData#getRegistryData()})
   * @return the sound mode in them (0 = standard, 1 = ALT sound, 2/3 = PinSound)
   */
  public static int getSoundMode(@Nullable Map<String, Object> values) {
    return values != null && values.get(KEY_SOUND_MODE) instanceof Number number ? number.intValue() : 0;
  }

  /**
   * @param values the registry values of a ROM, e.g. of a backup ({@code BackupMameData#getRegistryData()})
   * @return true if the cheat option (skip the startup test) is set in them
   */
  public static boolean isCheatEnabled(@Nullable Map<String, Object> values) {
    return values != null && values.get(KEY_SKIP_STARTUP_TEST) instanceof Number number && number.intValue() == 1;
  }

  /**
   * @return the sound mode (0 = standard, 1 = ALT sound, 2/3 = PinSound) of the registry key of the first given ROM
   * name that has one, 0 if none has; there is no fallback to the default key
   */
  public int getSoundMode(String... roms) {
    Map<String, Object> values = getFirstRegistryValues(roms);
    return getInteger(values, KEY_SOUND_MODE);
  }

  /**
   * Sets the PinSound mode found by {@link #getSoundMode(String...)} back to 0 (standard), the other options are kept.
   *
   * @return the ROM name whose registry key has been changed, null if it does not use PinSound
   */
  @Nullable
  public String resetPinSoundMode(String... roms) {
    for (String rom : roms) {
      if (StringUtils.isEmpty(rom)) {
        continue;
      }
      Map<String, Object> values = getRegistryValues(rom.trim());
      if (values.isEmpty()) {
        continue;
      }
      if (getInteger(values, KEY_SOUND_MODE) < 2) {
        return null;
      }
      systemService.setUserIntValue(MAME_REG_FOLDER_KEY + rom.trim(), KEY_SOUND_MODE, 0);
      LOG.info("Reset the sound mode of {}", rom.trim());
      return rom.trim();
    }
    return null;
  }

  @NonNull
  private Map<String, Object> getFirstRegistryValues(String... roms) {
    for (String rom : roms) {
      if (!StringUtils.isEmpty(rom)) {
        Map<String, Object> values = getRegistryValues(rom.trim());
        if (!values.isEmpty()) {
          return values;
        }
      }
    }
    return Collections.emptyMap();
  }

  private boolean getBoolean(Map<String, Object> values, String key) {
    return values.containsKey(key) && values.get(key) instanceof Integer && (((Integer) values.get(key)) == 1);
  }

  private int getHex(Map<String, Object> values, String key) {
    int volume = 0;
    if (values.containsKey(key)) {
      String v = String.valueOf(values.get(key));
      try {
        volume = Integer.decode(v);
      }
      catch (NumberFormatException e) {
        //ignore
      }
    }
    return volume;
  }

  private String toHex(int value) {
    return String.format("0x%08x", value);
  }

  private int getInteger(Map<String, Object> values, String key) {
    if (values.containsKey(key) && values.get(key) instanceof Integer) {
      return (int) values.get(key);
    }
    return 0;
  }

  //---------------------------------

  /**
   * @return true if the file is gone afterwards, also if there was none
   */
  public boolean deleteCfg(@NonNull Game game) {
    return SystemUtil.deleteFileOrFolder(folderLookupService.getCfgFile(game));
  }

  /**
   * @return true if the file is gone afterwards, also if there was none, e.g. deleted with a table of the same folder before
   */
  /**
   * @return the ROM file the table uses: next to the table, or in the shared roms folder of VPinMAME
   */
  @Nullable
  public File getRomFile(@NonNull Game game) {
    return folderLookupService.getRomFile(game);
  }

  public boolean deleteRom(@NonNull Game game) {
    return SystemUtil.deleteFileOrFolder(folderLookupService.getRomFile(game));
  }

  //--------------------------------

  public void installRom(UploadDescriptor uploadDescriptor, Game game, GameEmulator emulator, File tempFile, UploaderAnalysis analysis) throws IOException {
    installRom(uploadDescriptor, game, emulator, tempFile, AssetType.ZIP, analysis);
  }

  private void installRom(UploadDescriptor uploadDescriptor, Game game, GameEmulator emulator, File tempFile, AssetType assetType,
                          UploaderAnalysis analysis) throws IOException {
    File romFolder = game != null ? folderLookupService.getRomFolder(game) : getSharedFolder(emulator, getRomsFolder(), "roms");
    installMameFile(uploadDescriptor, tempFile, analysis, assetType, romFolder, game);
  }

  public void installNvRam(UploadDescriptor uploadDescriptor, Game game, GameEmulator emulator, File tempFile, UploaderAnalysis analysis) throws IOException {
    File nvramFolder = game != null ? folderLookupService.getNvRamFolder(game) : getSharedFolder(emulator, getNvRamFolder(), "nvram");
    installMameFile(uploadDescriptor, tempFile, analysis, AssetType.NV, nvramFolder, game);
  }

  public boolean isRomExists(@NonNull Game game) {
    return isRomExists(game, game.getRom());
  }

  /**
   * @param rom the ROM name to check for the table, it may differ from the saved one
   */
  public boolean isRomExists(@NonNull Game game, @Nullable String rom) {
    File romFile = folderLookupService.getRomFile(game, rom);
    return romFile != null && romFile.exists();
  }

  /**
   * @return the files the ROM of the table does not have, null if the ROM is complete, missing or unknown,
   * see {@link RomSetService}
   */
  public RomSetService.@Nullable RomCheck checkRomFiles(@NonNull Game game) {
    return romSetService != null ? romSetService.check(game) : null;
  }

  /**
   * Forgets the result of the last ROM validation, e.g. because the files of the ROM have been completed.
   */
  public void clearValidation(@NonNull String rom) {
    romValidationCache.keySet().removeIf(rom::equalsIgnoreCase);
  }

  /**
   * PinMAME only verifies the ROMs of the shared VPinMAME folder (see {@link #validateRoms(File)}), so its result does not
   * apply to a table with an own file, e.g. in the pinmame/roms folder next to it.
   */
  public boolean isValidRom(@NonNull Game game) {
    Set<File> badIn = game.getRom() != null ? romValidationCache.get(game.getRom()) : null;
    if (badIn == null) {
      return true;
    }
    File romFile = folderLookupService.getRomFile(game);
    if (romFile == null || !romFile.isFile()) {
      return false;
    }
    File folder = romFile.getParentFile();
    // the shared folder of the registry may be another one than the "roms" folder of PinMAME
    return !isSameFolder(folder, getRomsFolder())
        && badIn.stream().noneMatch(mameFolder -> isSameFolder(folder, new File(mameFolder, "roms")));
  }

  private static boolean isSameFolder(@NonNull File folder, @Nullable File other) {
    return other != null && folder.getAbsoluteFile().equals(other.getAbsoluteFile());
  }

  public Map<String, String> getRomnames(@NonNull File mameFolder) {
    return listroms(mameFolder, "-listfull");
  }

  public Map<String, String> getClones(@NonNull File mameFolder) {
    return listroms(mameFolder, "-listclones");
  }

  /**
   * The clones of PinMAME with their parent ROM, both lowercase: the list of {@link RomSets}, completed by
   * {@code PinMAME.exe -listclones} if there is a PinMAME.exe in the VPinMAME folder. Loaded once.
   */
  @NonNull
  public Map<String, String> getCloneParents() {
    Map<String, String> result = cloneParents;
    if (result == null) {
      synchronized (this) {
        result = cloneParents;
        if (result == null) {
          result = loadCloneParents();
          cloneParents = result;
        }
      }
    }
    return result;
  }

  @NonNull
  private Map<String, String> loadCloneParents() {
    Map<String, String> result = new HashMap<>(RomSets.getParents());
    File folder = getMameFolder();
    if (folder == null || getMameExe(folder) == null) {
      return Collections.unmodifiableMap(result);
    }
    for (Map.Entry<String, String> entry : getClones(folder).entrySet()) {
      String clone = entry.getKey().trim().toLowerCase(Locale.ROOT);
      String parent = entry.getValue().trim().toLowerCase(Locale.ROOT);
      // header line "Name: Clone of:"
      if (clone.endsWith(":") || parent.isEmpty() || parent.contains(" ") || parent.endsWith(":")) {
        continue;
      }
      result.put(clone, parent);
    }
    LOG.info("Loaded {} PinMAME clones", result.size());
    return Collections.unmodifiableMap(result);
  }

  /**
   * The ROM zips a split clone ROM needs next to it: its parent, the parent of the parent, e.g. the base set of the
   * system. See {@link ParentRomResolver} for the ROMs PinMAME does not know.
   *
   * @return the existing zips in the folder of the given ROM
   */
  @NonNull
  public List<File> getParentRomFiles(@Nullable File romFile) {
    if (romFile == null || !romFile.isFile()) {
      return List.of();
    }
    Map<String, String> parents = getCloneParents();
    Set<File> result = new LinkedHashSet<>();
    File parent = ParentRomResolver.findParentRom(romFile, parents);
    if (parent != null) {
      result.add(parent);
    }
    String name = parents.get(FilenameUtils.getBaseName(romFile.getName()).toLowerCase(Locale.ROOT));
    for (int i = 0; i < 8 && name != null; i++) {
      File file = ParentRomResolver.findZip(romFile.getAbsoluteFile().getParentFile(), name);
      if (file != null && !file.getName().equalsIgnoreCase(romFile.getName()) && result.stream().noneMatch(f -> f.getName().equalsIgnoreCase(file.getName()))) {
        result.add(file);
      }
      name = parents.get(name);
    }
    return new ArrayList<>(result);
  }

  private Map<String, String> listroms(@NonNull File mameFolder, String option) {
    TreeMap<String, String> roms = new TreeMap<>();
    try {
      File mameExe = getMameExe(mameFolder);
      if (mameExe != null) {
        List<String> cmds = Arrays.asList(mameExe.getName(), option);
        LOG.info("Executing ROM validation: {}", String.join(" ", cmds));
        SystemCommandExecutor executor = new SystemCommandExecutor(cmds);
        executor.setDir(mameExe.getParentFile());
        executor.executeCommand();
        StringBuilder out = executor.getStandardOutputFromCommand();
        if (out != null) {
          String result = out.toString();
          String[] split = result.split("\n");
          for (String s : split) {
            int pos1 = s.indexOf('"');
            int pos2 = s.indexOf(' ');
            int pos = pos1 < 0 ? pos2 : pos2 < 0 ? pos1 : Math.min(pos1, pos2);
            if (pos > 0) {
              roms.put(s.substring(0, pos).trim(), s.substring(pos).trim());
            }
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Cannot list roms: {}", e.getMessage(), e);
    }
    return roms;
  }

  public void validateRoms(@NonNull File mameFolder) {
    validateRoms(mameFolder, null);
  }

  /**
   * @param mameFolder   the folder of the PinMAME.exe
   * @param pluginFolder the PinMAME folder whose "roms" folder is checked, null to check the ROM folder PinMAME is configured for
   */
  private void validateRoms(@NonNull File mameFolder, @Nullable File pluginFolder) {
    try {
      File mameExe = getMameExe(mameFolder);
      File validatedFolder = pluginFolder != null ? pluginFolder : mameFolder;
      if (mameExe != null) {
        List<String> cmds = new ArrayList<>();
        cmds.add(mameExe.getName());
        if (pluginFolder != null) {
          cmds.addAll(List.of("-rompath", new File(pluginFolder, "roms").getAbsolutePath()));
        }
        cmds.add("-verifyroms");
        LOG.info("Executing ROM validation: {}", String.join(" ", cmds));
        SystemCommandExecutor executor = new SystemCommandExecutor(cmds);
        executor.setDir(mameExe.getParentFile());
        executor.executeCommand();
        StringBuilder out = executor.getStandardOutputFromCommand();
        if (out != null) {
          String result = out.toString();
          String[] split = result.split("\n");
          for (String s : split) {
            if (s.contains("romset") && s.contains("is bad") && s.contains("[")) {
              String rom = s.substring("romset".length() + 1, s.lastIndexOf("[") - 2);
              romValidationCache.computeIfAbsent(rom, k -> ConcurrentHashMap.newKeySet()).add(validatedFolder);
            }
          }
          List<String> sorted = new ArrayList<>(romValidationCache.keySet());
          sorted.sort(String::compareTo);
          LOG.info("MAME rom validation finished: {} invalid ROMs found: {}", romValidationCache.size(), String.join(",", sorted));
        }
      }
    }
    catch (Exception e) {
      LOG.error("ROM validation failed: {}", e.getMessage(), e);
    }
  }

  public void installCfg(UploadDescriptor uploadDescriptor, Game game, GameEmulator emulator, File tempFile, UploaderAnalysis analysis) throws IOException {
    // VPMU reads the settings of Godot games next to the ROM
    if (UploaderAnalysis.GODOT_OVERRIDE_CFG.equalsIgnoreCase(uploadDescriptor.getOriginalUploadFileName())) {
      installRom(uploadDescriptor, game, emulator, tempFile, AssetType.CFG, analysis);
      return;
    }
    String godotOverride = analysis.getGodotOverrideCfg();
    if (godotOverride != null) {
      File romFolder = game != null ? folderLookupService.getRomFolder(game) : getSharedFolder(emulator, getRomsFolder(), "roms");
      File out = new File(romFolder, UploaderAnalysis.GODOT_OVERRIDE_CFG);
      if (out.exists() && !out.delete()) {
        throw new IOException("Failed to delete existing file " + out.getAbsolutePath());
      }
      if (PackageUtil.unpackTargetFile(tempFile, out, godotOverride)) {
        LOG.info("Installed {}", out.getAbsolutePath());
      }
      else {
        LOG.warn("Installing {} failed", out.getAbsolutePath());
      }
      String rom = game != null ? (StringUtils.isNotEmpty(game.getRom()) ? game.getRom() : game.getScannedRom()) : null;
      if (godotOverride.equals(analysis.getFileNameWithPathForAssetType(AssetType.CFG, rom))) {
        return;
      }
    }

    File cfgFolder = game != null ? folderLookupService.getCfgFolder(game) : getSharedFolder(emulator, getCfgFolder(), "cfg");
    installMameFile(uploadDescriptor, tempFile, analysis, AssetType.CFG, cfgFolder, game);
  }

  /**
   * Without a table, files can only go into the shared VPinMAME folder. The registry knows it on Windows, on Linux it is
   * the VPinMAME folder of the installation. An installation without one keeps these files next to each table.
   */
  private File getSharedFolder(@Nullable GameEmulator emulator, @Nullable File registryFolder, String name) throws IOException {
    if (registryFolder != null) {
      return registryFolder;
    }
    if (emulator != null && !StringUtils.isEmpty(emulator.getMameDirectory())) {
      return new File(emulator.getMameDirectory(), name);
    }
    throw new IOException("Cannot install into the \"" + name + "\" folder without a table, there is no shared VPinMAME folder. Select a table for this upload.");
  }

  private void installMameFile(UploadDescriptor uploadDescriptor, File tempFile, UploaderAnalysis analysis, AssetType assetType, File folder,
                               @Nullable Game game) throws IOException {
    File out = new File(folder, uploadDescriptor.getOriginalUploadFileName());
    // the file of the ROM of the table first, an archive may hold several (parent and alternate ROMs, their nvram/cfg)
    String rom = game != null ? (StringUtils.isNotEmpty(game.getRom()) ? game.getRom() : game.getScannedRom()) : null;
    String entry = analysis.getFileNameWithPathForAssetType(assetType, rom);
    if (entry != null) {
      out = new File(folder, FilenameUtils.getName(entry));
      // the highscores and settings of a replaced, patched or cloned table are kept
      boolean state = AssetType.NV.equals(assetType) || AssetType.CFG.equals(assetType);
      if (state && out.exists() && uploadDescriptor.isKeepTableState() && (analysis.isVpxTable() || analysis.isPatch())) {
        LOG.info("Skipped {} of the archive, the existing one is kept: {}", assetType.name(), out.getAbsolutePath());
        return;
      }
      if (out.exists() && !out.delete()) {
        throw new IOException("Failed to delete existing " + assetType.name() + " file " + out.getAbsolutePath());
      }
      if (PackageUtil.unpackTargetFile(tempFile, out, entry)) {
        LOG.info("Installed {}: {}", assetType.name(), out.getAbsolutePath());
      }
      else {
        LOG.warn("Installing mame asset {} failed: {}", assetType.name(), out.getAbsolutePath());
      }
    }
    else {
      if (out.exists() && !out.delete()) {
        throw new IOException("Failed to delete existing " + assetType.name() + " file " + out.getAbsolutePath());
      }
      org.apache.commons.io.FileUtils.copyFile(tempFile, out);
      LOG.info("Installed MAME asset {}: {}", assetType.name(), out.getAbsolutePath());
    }
  }

  public File getMameFolder() {
    if (mameFolder == null) {
      // a user-configured override (System Manager > VPinMAME > target folder) always wins
      File overrideFolder = resolveOverrideMameFolder();
      if (overrideFolder != null) {
        mameFolder = overrideFolder;
      }
      else {
        File vpxFolder = systemService.resolveVpx64InstallFolder();
        if (vpxFolder != null && vpxFolder.exists()) {
          mameFolder = new File(vpxFolder, "VPinMAME");
        }

        if (mameFolder == null || !mameFolder.exists()) {
          // Windows has no ".vpx" file association to detect a portable or non-default install from;
          // fall back to the VPinMAME folder of a VPX emulator configured in the frontend instead.
          File configuredMameFolder = resolveConfiguredMameFolder();
          if (configuredMameFolder != null) {
            mameFolder = configuredMameFolder;
          }
        }
      }
    }
    return mameFolder;
  }

  @Nullable
  private File resolveOverrideMameFolder() {
    return componentRepository.findByType(ComponentType.vpinmame)
        .map(Component::getTargetFolder)
        .filter(dir -> !StringUtils.isEmpty(dir))
        .map(File::new)
        .filter(File::exists)
        .orElse(null);
  }

  @Nullable
  private File resolveConfiguredMameFolder() {
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      String dir = emulator.getMameDirectory();
      if (!StringUtils.isEmpty(dir)) {
        File folder = new File(dir);
        if (folder.exists()) {
          return folder;
        }
      }
    }
    return null;
  }

  public static final String NVRAM_DIRECTORY = "nvram_directory";
  public static final String ROMS_DIRECTORY = "rompath";
  public static final String CFG_DIRECTORY = "cfg_directory";
  public static final String SAMPLES_DIRECTORY = "samplepath";

  private File nvRamFolder = null;
  private File romsFolder = null;
  private File cfgFolder = null;
  private File samplesFolder = null;

  @Nullable
  private File getVpinMameSetupFolder(String directoryType) {
    Map<String, Object> values = systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + VPinMameOptions.GLOBALS_KEY);
    return values.containsKey(directoryType) ? new File((String) values.get(directoryType)) : null;
  }

  @Nullable
  public File getNvRamFolder() {
    if (nvRamFolder == null) {
      nvRamFolder = getVpinMameSetupFolder(NVRAM_DIRECTORY);
      LOG.info("Resolved registry PinMAME nvram folder: {}", nvRamFolder);
    }
    return nvRamFolder;
  }

  @Nullable
  public File getCfgFolder() {
    if (cfgFolder == null) {
      cfgFolder = getVpinMameSetupFolder(CFG_DIRECTORY);
      LOG.info("Resolved registry PinMAME cfg folder: {}", cfgFolder);
    }
    return cfgFolder;
  }

  @Nullable
  public File getSamplesFolder() {
    if (samplesFolder == null) {
      samplesFolder = getVpinMameSetupFolder(SAMPLES_DIRECTORY);
      LOG.info("Resolved registry PinMAME samples folder: {}", samplesFolder);
    }
    return samplesFolder;
  }

  public File getAltColorFolder() {
    return new File(getMameFolder(), "altcolor");
  }

  @Nullable
  public File getRomsFolder() {
    if (romsFolder == null) {
      romsFolder = getVpinMameSetupFolder(ROMS_DIRECTORY);
      LOG.info("Resolved registry PinMAME roms folder: {}", romsFolder);
    }
    return romsFolder;
  }

  @Nullable
  private File getMameExe(@NonNull File mameFolder) {
    File exe = new File(mameFolder, "PinMAME.exe");
    return exe.exists() ? exe : null;
  }

  @Nullable
  public Boolean runSetupExe() {
    File mameFolder = getMameFolder();
    File exe = new File(mameFolder, "Setup64.exe");
    if (!exe.exists()) {
      exe = new File(mameFolder, "Setup.exe");
    }
    // not run it
    return runExe(exe);
  }

  @Nullable
  public Boolean runFlexSetupExe() {
    File mameFolder = getMameFolder();
    File exe = new File(mameFolder, "FlexDMDUI.exe");
    // not run it
    return runExe(exe);
  }

  private Boolean runExe(File exe) {
    if (!exe.exists()) {
      return false;
    }
    Desktop desktop = Desktop.isDesktopSupported() ? Desktop.getDesktop() : null;
    if (desktop != null && desktop.isSupported(Desktop.Action.OPEN)) {
      try {
        new ProcessBuilder("cmd", "/c", "start", "", exe.getAbsolutePath()).start();
      }
      catch (IOException e) {
        LOG.error("Open failed: {}", e.getMessage());
      }
    }
    return true;
  }

  /**
   * The DmdDevice.ini that is not bound to an emulator, the environment variable wins like in dmdext.
   */
  public File getDmdDeviceIni() {
    String config = System.getenv("DMDDEVICE_CONFIG");
    if (!StringUtils.isEmpty(config) && new File(config).exists()) {
      return new File(config);
    }
    return new File(getMameFolder(), "DmdDevice.ini");
  }

  private List<String> getMameEntries(boolean forceReload) {
    return systemService.getCurrentUserKeys(MAME_REG_FOLDER_KEY);
  }

  @Override
  public void afterPropertiesSet() {
    getRomsFolder();
    getNvRamFolder();
    getNvRamFolder();
    LOG.info("Initialized {}", this.getClass().getSimpleName());
  }
}
