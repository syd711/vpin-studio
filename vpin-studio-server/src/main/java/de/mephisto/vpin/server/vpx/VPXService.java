package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.textedit.TextFileContent;
import de.mephisto.vpin.commons.POV;
import de.mephisto.vpin.commons.utils.FileVersion;
import de.mephisto.vpin.commons.utils.VPXKeyManager;
import de.mephisto.vpin.commons.utils.WinRegistry;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.restclient.vpx.TableInfo;
import de.mephisto.vpin.server.VPinStudioException;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.configuration2.Configuration;
import org.apache.commons.configuration2.INIConfiguration;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;

@Service
public class VPXService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(VPXService.class);

  private static final String VPX_INI = "VPinballX.ini";

  @Autowired
  private SystemService systemService;

  @Autowired
  private VPXCommandLineService vpxCommandLineService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  /**
   * The cached information in vPïnballX.ini file
   */
  private INIConfiguration iniConfiguration;

  private VPXKeyManager keyManager;

  private Map<String, Object> vpxControllerValues = new HashMap<>();

  /** controller.vbs reads its settings from the registry before this version, then only from the VPinballX.ini */
  private static final String CONTROLLER_INI_VERSION = "10.7.4";

  /**
   * Whether controller.vbs is set to not start the B2S server for the tables of the given emulator. It does not apply to
   * backglasses that are shown by the B2S plugin of VPX 10.9.
   */
  public boolean isForceDisableB2S(@Nullable GameEmulator emulator) {
    String version = emulator != null ? emulator.getEmulatorVersion() : null;
    boolean versionKnown = version != null && !version.isBlank();
    boolean usesRegistry = versionKnown && VpxIni.compareVersion(version, CONTROLLER_INI_VERSION) < 0;
    if (!usesRegistry) {
      String value = getControllerIniValue(emulator, "ForceDisableB2S");
      if (value != null && !value.isBlank()) {
        return Boolean.TRUE.equals(VpxIni.parseBool(value));
      }
      if (versionKnown) {
        return false;
      }
    }

    if (vpxControllerValues.containsKey("ForceDisableB2S")) {
      Object o = vpxControllerValues.get("ForceDisableB2S");
      if (o instanceof Integer) {
        return ((Integer) o) == 1;
      }
    }
    return false;
  }

  @Nullable
  private String getControllerIniValue(@Nullable GameEmulator emulator, @NonNull String key) {
    if (emulator != null && OSUtil.isWindows()) {
      return vpxSettingsService.getCachedIniValues(emulator).getOrDefault("controller", Map.of()).get(key.toLowerCase(Locale.ROOT));
    }
    Configuration section = getControllerConfiguration(false);
    return section != null ? section.getString(key) : null;
  }

  /**
   * @return the VPinballX.ini the given VPX emulator uses (it depends on its version, folder and the -PrefPath / -Ini
   * option of its launch line), the default ini if the emulator has none (yet) or on other platforms than Windows
   */
  public File getVPXFile(@Nullable GameEmulator emulator) {
    if (emulator != null && emulator.isVpxEmulator() && OSUtil.isWindows()) {
      File ini = vpxSettingsService.findIniFile(emulator);
      if (ini != null) {
        return ini;
      }
      // not created yet: VPX creates it in the location its launch line sets
      File launchLineIni = vpxSettingsService.getLaunchLineIniFile(emulator);
      if (launchLineIni != null) {
        return launchLineIni;
      }
    }
    return getVPXFile();
  }

  public File getVPXFile() {
    if (!OSUtil.isWindows() && systemService.getStandaloneConfigFile() != null) {
      return systemService.getStandaloneConfigFile();
    }
    return defaultIniFile(OSUtil.isWindows(), OSUtil.isMac(), new File(System.getProperty("user.home")));
  }

  /**
   * Standalone builds keep their settings in the SDL preference folder, in a subfolder per minor version,
   * e.g. ~/.local/share/VPinballX/10.8/VPinballX.ini. Older builds wrote the ini into the preference folder itself.
   */
  static File defaultIniFile(boolean windows, boolean mac, File userHome) {
    if (windows) {
      return new File(userHome, "AppData/Roaming/VPinballX/VPinballX.ini");
    }
    File prefFolder = mac ? new File(userHome, "Library/Application Support/VPinballX") : new File(userHome, ".local/share/VPinballX");
    File[] versionFolders = prefFolder.listFiles(f -> f.isDirectory() && f.getName().matches("\\d+\\.\\d+") && new File(f, VPX_INI).exists());
    if (versionFolders != null && versionFolders.length > 0) {
      File newest = Collections.max(Arrays.asList(versionFolders), Comparator
          .comparingInt((File f) -> Integer.parseInt(f.getName().split("\\.")[0]))
          .thenComparingInt(f -> Integer.parseInt(f.getName().split("\\.")[1])));
      return new File(newest, VPX_INI);
    }
    return new File(prefFolder, VPX_INI);
  }

  public @Nullable Configuration getPlayerConfiguration(boolean forceReload) {
    if (forceReload) {
      loadIni();
    }
    return iniConfiguration != null ? iniConfiguration.getSection("Player") : null;
  }

  public @Nullable Configuration getControllerConfiguration(boolean forceReload) {
    if (forceReload) {
      loadIni();
    }
    return iniConfiguration != null ? iniConfiguration.getSection("Controller") : null;
  }

  public VPXKeyManager getKeyManager() {
    return keyManager;
  }

  //---------------------------------------------------- POV Management ---

  public POV getPOV(Game game) {
    try {
      if (game != null) {
        File povFile = game.getPOVFile();
        if (povFile.exists()) {
          return POVParser.parse(povFile, game.getId());
        }
      }
      return null;
    }
    catch (VPinStudioException e) {
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }

  public boolean savePOVPreference(Game game, Map<String, Object> values) {
    POV pov = getPOV(game);
    if (pov != null) {
      BeanWrapper bean = new BeanWrapperImpl(pov);
      String property = (String) values.get("property");
      Object value = values.get("value");
      bean.setPropertyValue(property, value);
      save(game, pov);
      return true;
    }
    return false;
  }

  /**
   * Exports the view settings of the table into a new .pov file. The existing file is only replaced if the export
   * succeeds.
   */
  @Nullable
  public POV create(Game game) {
    if (game == null) {
      return null;
    }
    checkPOVExportSupported(game);

    File povFile = game.getPOVFile();
    File backup = new File(povFile.getParentFile(), povFile.getName() + ".studio.tmp");
    boolean existing = povFile.exists();
    try {
      if (existing) {
        Files.move(povFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
    }
    catch (IOException e) {
      throw new UnsupportedOperationException("Failed to replace " + povFile.getAbsolutePath() + ": " + e.getMessage());
    }

    try {
      createPOV(game);
    }
    finally {
      if (existing) {
        restorePOV(povFile, backup);
      }
    }
    return getPOV(game);
  }

  private static void restorePOV(@NonNull File povFile, @NonNull File backup) {
    try {
      if (povFile.exists()) {
        Files.deleteIfExists(backup.toPath());
      }
      else {
        Files.move(backup.toPath(), povFile.toPath());
        LOG.info("No POV has been exported, kept the existing file {}", povFile.getAbsolutePath());
      }
    }
    catch (IOException e) {
      LOG.error("Failed to restore {} from {}: {}", povFile.getAbsolutePath(), backup.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * Since VPX 10.8, "-Pov" writes the view settings into the ini of the table (10.8 even asks for the file with a
   * dialog), a .pov file is never created.
   */
  static boolean isPOVExportSupported(@NonNull Game game) {
    String version = game.getEmulator() != null ? game.getEmulator().getEmulatorVersion() : null;
    return StringUtils.isEmpty(version) || VpxIni.compareVersion(version, "10.8") < 0;
  }

  private static void checkPOVExportSupported(@NonNull Game game) {
    if (!isPOVExportSupported(game)) {
      throw new ResponseStatusException(BAD_REQUEST, "VPX " + game.getEmulator().getEmulatorVersion() + " stores the view settings in the ini of the table, it does not export .pov files.");
    }
  }

  public POV save(Game game, POV pov) {
    try {
      if (game != null) {
        if (!game.getPOVFile().exists()) {
          checkPOVExportSupported(game);
          createPOV(game);
          return getPOV(game);
        }

        POVSerializer.serialize(pov, game);
      }
      return pov;
    }
    catch (VPinStudioException e) {
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }

  public boolean delete(Game game) {
    if (game != null) {
      File povFile = game.getPOVFile();
      if (povFile.exists()) {
        LOG.info("Deleting {}", povFile.getAbsolutePath());
        return povFile.delete();
      }
      else {
        LOG.info("POV file {} does not exist for deletion", povFile.getAbsolutePath());
      }
    }
    else {
      LOG.error("No game found for pov deletion");
    }
    return false;
  }

  public POV createPOV(Game game) {
    if (game != null) {
      try {
        File target = vpxCommandLineService.export(game, "-Pov", "pov");
        if (target.exists()) {
          return getPOV(game);
        }
      }
      catch (Exception e) {
        LOG.error("Error executing shutdown: {}", e.getMessage(), e);
      }
    }
    else {
      LOG.error("No game found for pov creation");
    }
    return null;
  }

  //---------------------------------------------------- GAME Management ---

  /**
   * @return the script VPX runs, i.e. the one of a .vbs override if there is one
   */
  public String getScript(Game game) {
    if (game != null && game.getGameFile().exists()) {
      return VPXUtil.readEffectiveScript(game);
    }
    else {
      LOG.error("No game or game file found for script extraction");
    }
    return null;
  }

  @Nullable
  public TableInfo getTableInfo(Game game) {
    if (game != null && game.isVpxGame()) {
      File gameFile = game.getGameFile();
      if (gameFile.exists()) {
        try {
          Map<String, Object> values = VPXUtil.readTableInfo(gameFile);
          return new TableInfo(values);
        }
        catch (Exception e) {
          LOG.error("Failed to read table info: {}", e.getMessage());
        }
      }
    }
    return null;
  }

  public String getSources(Game game) {
    if (game != null) {
      File gameFile = game.getGameFile();
      if (gameFile.exists()) {
        String sources = VPXUtil.readScript(gameFile);
        return Base64.getEncoder().encodeToString(sources.getBytes());
      }
    }
    else {
      LOG.error("No game found for table sources extraction");
    }
    return null;
  }

  public boolean importVBS(Game game, String vbs, boolean useTempFile) {
    if (game != null) {
      File gameFile = game.getGameFile();
      if (gameFile.exists()) {
        try {
          VPXUtil.importVBS(gameFile, vbs, useTempFile);
          LOG.info("Written table sources {}", gameFile.getAbsolutePath());
          return true;
        }
        catch (IOException e) {
          //already logged
        }
      }
    }
    return false;
  }

  /**
   * @return the executable the game would be launched with, or null if no VPX executable exists
   */
  @Nullable
  public File getLaunchExe(@NonNull Game game, @Nullable String altExe) {
    return vpxCommandLineService.getLaunchExe(game, altExe);
  }

  public boolean play(@Nullable Game game, @Nullable String altExe, @Nullable String option) {
    if (game != null) {
      boolean windows = OSUtil.isWindows();
      String version = windows ? getLaunchExeVersion(game, altExe) : null;
      boolean minimized = windows && !EmulatorVersion.isVpxPerTableFileLayoutSupported(version);
      boolean primarySupported = windows && !EmulatorVersion.isVpx109CommandLine(version);
      return vpxCommandLineService.execute(game, altExe, launchParameters(option, windows, minimized, primarySupported));
    }
    return false;
  }

  /**
   * @return the file version of the executable the game is launched with, the version of the emulator if it can't be read
   */
  @Nullable
  private String getLaunchExeVersion(@NonNull Game game, @Nullable String altExe) {
    File exe = vpxCommandLineService.getLaunchExe(game, altExe);
    if (exe != null && exe.isFile()) {
      try {
        String version = FileVersion.fetch(exe);
        if (!StringUtils.isEmpty(version) && !version.startsWith("0.")) {
          return version;
        }
      }
      catch (Throwable e) {
        LOG.warn("Failed to read the version of \"{}\": {}", exe.getAbsolutePath(), e.getMessage());
      }
    }
    return game.getEmulator() != null ? game.getEmulator().getEmulatorVersion() : null;
  }

  /**
   * Standalone builds have no editor window, so they do not know -Minimized (nor -Primary)
   * and exit with "Invalid Parameter" when they get one.
   * VPX 10.8.1+ is launched without -Minimized, VPX 10.9+ rejects it together with -Play.
   * VPX 10.9+ does not know -Primary anymore.
   */
  static String[] launchParameters(@Nullable String option, boolean windows, boolean minimized, boolean primarySupported) {
    String command = "cameraMode".equals(option) ? "-PovEdit" : "-Play";
    if (!windows) {
      return new String[]{command};
    }
    List<String> params = new ArrayList<>();
    if (minimized) {
      params.add("-Minimized");
    }
    if (primarySupported && "primary".equals(option)) {
      params.add("-Primary");
    }
    params.add(command);
    return params.toArray(new String[0]);
  }

  public boolean waitForPlayer() {
    return systemService.waitFor(SystemService::isVPXRunning, "VPX player", 60, 2000);
  }

  public String getChecksum(Game game) {
    if (game != null) {
      File gameFile = game.getGameFile();
      if (gameFile.exists()) {
        return VPXUtil.getChecksum(gameFile);
      }
      else {
        LOG.info("Game file {} does not exist for reading the checksum.", gameFile.getAbsolutePath());
      }
    }
    else {
      LOG.error("No game found reading checksum");
    }
    return null;
  }

  public boolean isFullscreenEnabled() {
    Configuration playerConfiguration = getPlayerConfiguration(true);
    return playerConfiguration.getBoolean("PlayfieldFullScreen", true);
  }

  public boolean setNvOffset(Game game, int nvOffset, boolean keepVbsFiles) throws Exception {
    if (game.isVpxGame() && game.getNvOffset() != nvOffset) {
      TextFileContent exported = VPXUtil.exportVBSContent(game.getGameFile());
      String script = applyNvOffset(exported.text(), nvOffset);
      if (script != null) {
        //VPX runs the script override instead of the table script, so it needs the offset too
        File vbsFile = game.getEffectiveVBSFile();
        TextFileContent override = vbsFile != null && vbsFile.isFile() ? TextFileContent.read(vbsFile) : null;
        if (override != null && VPXUtil.isSameScript(exported, override) && vbsFile.equals(game.getVBSFile())) {
          override = null; //only a copy, it is written by the import
        }

        VPXUtil.importVBS(game.getGameFile(), script, exported.charset(), keepVbsFiles);
        if (override != null) {
          String overrideScript = applyNvOffset(override.text(), nvOffset);
          if (overrideScript != null) {
            TextFileContent.write(vbsFile, overrideScript, true);
          }
          else {
            LOG.warn("The NVOffset could not be set in the script override {}", vbsFile.getAbsolutePath());
          }
        }
        return true;
      }
    }
    return false;
  }

  /**
   * @return the script with the given NVOffset, 0 removes it, null if the script has no line it can be added to
   */
  @Nullable
  static String applyNvOffset(@NonNull String script, int nvOffset) {
    List<String> lines = Arrays.stream(script.split("\n")).filter(l -> !l.contains("NVOffset(") && !l.contains("NVOffset (")).toList();

    boolean replaced = nvOffset == 0;
    StringBuilder builder = new StringBuilder();
    for (String line : lines) {
      if (nvOffset > 0 && line.trim().matches("^\\s*\\.GameName\\s*=\\s*cGameName")) {
        builder.append(line);
        builder.append("\n");
        builder.append("\t\tNVOffset (" + nvOffset + ")");
        builder.append("\n");

        replaced = true;
      }
      else {
        builder.append(line);
        builder.append("\n");
      }
    }

    return replaced ? builder.toString() : null;
  }

  //-------------- Config Loading -------------------------------------

  private void loadIni() {
    File vpxInFile = getVPXFile();
    if (vpxInFile.exists()) {
      try (FileReader fileReader = new FileReader(vpxInFile)) {
        this.iniConfiguration = new INIConfiguration();
        iniConfiguration.setCommentLeadingCharsUsedInInput(";");
        iniConfiguration.setSeparatorUsedInOutput("=");
        iniConfiguration.setSeparatorUsedInInput("=");
        iniConfiguration.read(fileReader);
        LOG.info("loaded VPX ini file {}", vpxInFile.getAbsolutePath());

        this.keyManager = new VPXKeyManager(getPlayerConfiguration(false));
      }
      catch (Exception e) {
        LOG.error("Failed to read VPX ini file: {}", e.getMessage(), e);
      }
    }
  }

  private void loadRegistration() {
    try {
      vpxControllerValues = WinRegistry.getCurrentUserValues("Software\\Visual Pinball\\Controller");
    }
    catch (Exception e) {
      LOG.warn("Failed to read VPX registry values: {}", e.getMessage());
    }
  }

  //------------------------------------------

  public void clearCache() {
    loadIni();
    loadRegistration();
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    clearCache();
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
