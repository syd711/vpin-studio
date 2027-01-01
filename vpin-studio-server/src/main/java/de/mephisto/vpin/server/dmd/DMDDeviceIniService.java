package de.mephisto.vpin.server.dmd;

import de.mephisto.vpin.restclient.dmd.*;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

@Service
public class DMDDeviceIniService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String DMD_DEVICE_INI = "DmdDevice.ini";

  private static final String NETWORK_STREAM = "networkstream";
  private static final String VIRTUAL_DMD = "virtualdmd";
  private static final String ALPHANUMERIC = "alphanumeric";
  private static final String[] POSITION_KEYS = {"left", "top", "width", "height"};

  @Autowired
  private EmulatorService emulatorService;

  @Lazy
  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private SystemService systemService;

  @NonNull
  public File getDmdDeviceIniFile(@NonNull GameEmulator gameEmulator) {
    // 1) explicit override via environment, as supported by DmdDevice itself
    String dmddeviceConfig = System.getenv("DMDDEVICE_CONFIG");
    if (!StringUtils.isEmpty(dmddeviceConfig)) {
      File altIniFile = new File(dmddeviceConfig);
      if (altIniFile.exists()) {
        return altIniFile;
      }
    }

    // 2) VPinMAME folder of the emulator installation (VPX <= 10.8.0 layout)
    File iniFile = new File(gameEmulator.getMameFolder(), DMD_DEVICE_INI);
    if (iniFile.exists()) {
      return iniFile;
    }

    // 3) VPX 10.8.1+ installs ship without a VPinMAME folder, fall back to the resolved VPinMAME installation
    File mameFolder = vPinMameService.getMameFolder();
    if (mameFolder != null) {
      File mameIniFile = new File(mameFolder, DMD_DEVICE_INI);
      if (mameIniFile.exists()) {
        return mameIniFile;
      }
    }
    return iniFile;
  }

  /**
   * @return the ini of the emulator, or the one of the shared VPinMAME folder if there is no such emulator
   */
  @NonNull
  public File getDmdDeviceIniFile(int emulatorId) {
    GameEmulator gameEmulator = emulatorId > 0 ? emulatorService.getGameEmulator(emulatorId) : null;
    return gameEmulator != null ? getDmdDeviceIniFile(gameEmulator) : vPinMameService.getDmdDeviceIni();
  }

  /**
   * @return all existing inis: the one of the shared VPinMAME folder and those of emulators that have their own one
   */
  @NonNull
  public Set<File> getDmdDeviceIniFiles() {
    Set<File> files = new LinkedHashSet<>();
    files.add(vPinMameService.getDmdDeviceIni().getAbsoluteFile());
    for (GameEmulator gameEmulator : emulatorService.getVpxGameEmulators()) {
      files.add(getDmdDeviceIniFile(gameEmulator).getAbsoluteFile());
    }
    files.removeIf(f -> !f.exists());
    return files;
  }

  @Nullable
  public DMDDeviceIniConfiguration getDmdDeviceIni(@NonNull GameEmulator gameEmulator) {
    DmdDeviceIni ini = load(gameEmulator);
    if (ini == null) {
      LOG.warn("No dmddevice.ini found for {}", gameEmulator.getName());
      return null;
    }

    DMDDeviceIniConfiguration config = new DMDDeviceIniConfiguration();
    config.setEmulatorId(gameEmulator.getId());

    config.setNetworkStreamEnabled(ini.getBoolean(NETWORK_STREAM, "enabled", false));
    String existingWebSocketUrl = StringUtils.defaultString(ini.get(NETWORK_STREAM, "url"));
    config.setWebSocketUrl(existingWebSocketUrl);
    config.setWebSocketUrlInvalid(!getWebSocketUrl().equals(existingWebSocketUrl));

    config.setUseRegistry(isUseRegistry(ini));
    config.setStayOnTop(ini.getBoolean(VIRTUAL_DMD, "stayontop", false));
    config.setIgnoreAspectRatio(ini.getBoolean(VIRTUAL_DMD, "ignorear", false));
    config.setEnabled(ini.getBoolean(VIRTUAL_DMD, "enabled", true));
    return config;
  }

  @Nullable
  public DMDDeviceIniConfiguration save(@NonNull DMDDeviceIniConfiguration config) {
    GameEmulator gameEmulator = emulatorService.getGameEmulator(config.getEmulatorId());
    if (gameEmulator == null) {
      return null;
    }
    update(gameEmulator, ini -> {
      setFlag(ini, NETWORK_STREAM, "enabled", config.isNetworkStreamEnabled(), false);
      // update the url only if the stream is enabled and the url change confirmed
      if (config.isNetworkStreamEnabled() && config.getWebSocketUrl() == null) {
        ini.set(NETWORK_STREAM, "url", getWebSocketUrl());
      }
      setFlag(ini, VIRTUAL_DMD, "useregistry", config.isUseRegistry(), false);
      setFlag(ini, VIRTUAL_DMD, "stayontop", config.isStayOnTop(), false);
      setFlag(ini, VIRTUAL_DMD, "ignorear", config.isIgnoreAspectRatio(), false);
      setFlag(ini, VIRTUAL_DMD, "enabled", config.isEnabled(), true);
    });
    return getDmdDeviceIni(gameEmulator);
  }

  /**
   * @param locallySaved true to store the position for this table, false to change the global position
   */
  public boolean saveVirtualDMDInfoInIni(@NonNull Game game, @NonNull DMDInfo dmdinfo, @NonNull DMDInfoZone zone, boolean locallySaved) {
    String section = getStoreName(game);
    if (locallySaved && section == null) {
      LOG.warn("The DMD position of {} cannot be stored for the table, it has no ROM or DMD name", game.getGameDisplayName());
      return false;
    }

    return update(game.getEmulator(), ini -> {
      if (section != null) {
        enableDisplay(ini, section, true, false);
        saveScalingOptions(ini, section, dmdinfo);
        // the position of the table would win over the global one
        removePosition(ini, section);
      }
      if (locallySaved) {
        setPosition(ini, section, "virtualdmd ", zone.getX(), zone.getY(), zone.getWidth(), zone.getHeight());
      }
      else {
        setPosition(ini, VIRTUAL_DMD, "", zone.getX(), zone.getY(), zone.getWidth(), zone.getHeight());
      }
    });
  }

  public boolean saveAlphaNumericDMDInfoInIni(@NonNull Game game, @NonNull DMDInfo dmdinfo) {
    String section = getStoreName(game);
    return section != null && update(game.getEmulator(), ini -> {
      enableDisplay(ini, section, false, true);
      int pos = 0;
      for (DMDInfoZone score : dmdinfo.getZones()) {
        // width is not used by external dmd but persisted by studio
        setPosition(ini, section, "alphanumeric pos." + pos + ".", score.getX(), score.getY(), score.getWidth(), score.getHeight());
        pos++;
      }
    });
  }

  public boolean disableDMDInIni(@NonNull Game game) {
    String section = getStoreName(game);
    return section != null && update(game.getEmulator(), ini -> enableDisplay(ini, section, false, false));
  }

  /**
   * @return true if the virtual DMD is shown for the table, null if there is no DmdDevice.ini or the table has no ROM or
   * DMD name
   */
  @Nullable
  public Boolean getVirtualDmdEnabled(@NonNull Game game) {
    String section = getStoreName(game);
    DmdDeviceIni ini = section != null ? load(game.getEmulator()) : null;
    if (ini == null) {
      return null;
    }
    Boolean enabled = ini.getBoolean(section, "virtualdmd enabled");
    return enabled != null ? enabled : ini.getBoolean(VIRTUAL_DMD, "enabled", true);
  }

  /**
   * Shows or hides the virtual DMD for the table, its other displays and its position are kept.
   */
  public boolean setVirtualDmdEnabled(@NonNull Game game, boolean enabled) {
    String section = getStoreName(game);
    return section != null && update(game.getEmulator(), ini ->
        ini.setOrRemove(section, "virtualdmd enabled", enabled == ini.getBoolean(VIRTUAL_DMD, "enabled", true) ? null : enabled));
  }

  /**
   * Stores the position where dmdext reads it with "useregistry = true". Positions in the ini would win, so they are removed.
   */
  public boolean saveDMDInfoInRegistry(@NonNull Game game, @NonNull DMDInfo info, @NonNull DMDInfoZone zone) {
    String section = getStoreName(game);
    return section != null && update(game.getEmulator(), ini -> {
      enableDisplay(ini, section, true, false);
      removePosition(ini, section);
      // scaling options are not stored in registry, keep them in the section of the table
      saveScalingOptions(ini, section, info);
    }) && vPinMameService.saveDmdPosition(section, zone);
  }

  /**
   * @return the position of the virtual DMD of the table on the desktop, its own one or the global one. Without a
   * DmdDevice.ini the one of the VPinMAME window. Null if there is none or the virtual DMD is disabled for the table
   */
  @Nullable
  public DMDInfoZone findVirtualDmdPosition(@NonNull Game game) {
    DMDInfoZone zone = new DMDInfoZone();
    String section = getStoreName(game);
    DmdDeviceIni ini = load(game.getEmulator());
    if (ini != null) {
      Boolean enabled = section != null ? ini.getBoolean(section, "virtualdmd enabled") : null;
      if (!(enabled != null ? enabled : ini.getBoolean(VIRTUAL_DMD, "enabled", true))) {
        return null;
      }
      //the position of the table in the ini wins over the registry
      if (hasPosition(ini, section) || !isUseRegistry(ini)) {
        fillPosition(ini, section, zone);
        return zone.getWidth() > 0 && zone.getHeight() > 0 ? zone : null;
      }
    }
    String name = ini != null ? section : getRom(game);
    if (name == null || !OSUtil.isWindows()) {
      return null;
    }
    vPinMameService.fillDmdPosition(name, zone);
    return zone.getWidth() > 0 && zone.getHeight() > 0 ? zone : null;
  }

  /**
   * @return the position stored for the table, null if it uses the global one
   */
  @Nullable
  public DMDBackupData getBackupData(@NonNull Game game) {
    DmdDeviceIni ini = load(game.getEmulator());
    String section = getStoreName(game);
    if (ini == null || !hasPosition(ini, section)) {
      return null;
    }
    DMDInfoZone zone = new DMDInfoZone();
    fillPosition(ini, section, zone);
    DMDBackupData data = new DMDBackupData();
    data.setX(zone.getX());
    data.setY(zone.getY());
    data.setWidth(zone.getWidth());
    data.setHeight(zone.getHeight());
    return data;
  }

  public void restore(@NonNull Game game, @NonNull DMDBackupData data) {
    // older backups contain an empty position for tables that use the global one
    if (data.getWidth() <= 0 || data.getHeight() <= 0) {
      LOG.info("Skipped restoring DMDDevice.ini settings for {}, the backup contains no position.", game.getGameDisplayName());
      return;
    }

    String section = getStoreName(game);
    DmdDeviceIni current = load(game.getEmulator());
    if (section == null || current == null) {
      return;
    }
    if (isUseRegistry(current)) {
      LOG.info("Skipped restoring DMDDevice.ini settings for {}, because the registry storage is used.", game.getGameDisplayName());
      return;
    }
    LOG.info("Restoring DMDDevice.ini entry [{}]", section);
    update(game.getEmulator(), ini -> setPosition(ini, section, "virtualdmd ", data.getX(), data.getY(), data.getWidth(), data.getHeight()));
  }

  /**
   * @return true if there is no entry for the table afterwards, also if there was none
   */
  public boolean deleteEntry(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !getDmdDeviceIniFile(emulator).exists()) {
      return true;
    }
    return update(emulator, ini -> {
      for (String section : new String[]{getStoreName(game), game.getRom(), game.getTableName()}) {
        if (!StringUtils.isBlank(section)) {
          ini.removeSection(section);
        }
      }
    });
  }

  /**
   * @return the ROM name (alias) the table is started with, null if there is none
   */
  @Nullable
  public String getRom(@NonNull Game game) {
    return StringUtils.firstNonBlank(game.getRomAlias(), game.getRom());
  }

  /**
   * @return the name dmdext knows the table by, used for its section in the DmdDevice.ini and its registry key, null if there is none
   */
  @Nullable
  public String getStoreName(@NonNull Game game) {
    String storeName = getRom(game);
    if (DMDPackageTypes.UltraDMD.equals(game.getDMDType())) {
      storeName = FilenameUtils.getBaseName(game.getGameFileName());
      // cf https://github.com/vbousquet/flexdmd/blob/6357c1874e896777a53348094eafa86f386dd8fe/FlexDMD/FlexDMD.cs#L188
      storeName = storeName.replaceAll("[\\s_vV][\\d_\\.]+[a-z]?(-DOF)?\\*?$", "").trim();
    }
    else if (DMDPackageTypes.FlexDMD.equals(game.getDMDType())) {
      storeName = !StringUtils.isEmpty(game.getDMDGameName()) ? game.getDMDGameName() : FilenameUtils.getBaseName(game.getGameFileName());
      // cf https://github.com/vbousquet/flexdmd/blob/6357c1874e896777a53348094eafa86f386dd8fe/FlexDMD/FlexDMD.cs#L188
      storeName = storeName.replaceAll("[\\s_vV][\\d_\\.]+[a-z]?(-DOF)?\\*?$", "").trim();
    }
    return StringUtils.trimToNull(storeName);
  }

  //---------------------------------------------- ini access

  /**
   * Always reads the file, it is also changed by dmdext, the text editor, the VR mode and other emulators.
   */
  @Nullable
  DmdDeviceIni load(@Nullable GameEmulator gameEmulator) {
    if (gameEmulator == null) {
      return null;
    }
    File iniFile = getDmdDeviceIniFile(gameEmulator);
    if (!iniFile.exists()) {
      return null;
    }
    try {
      return DmdDeviceIni.read(iniFile);
    }
    catch (IOException e) {
      LOG.error("Cannot read {}: {}", iniFile.getAbsolutePath(), e.getMessage(), e);
      return null;
    }
  }

  private synchronized boolean update(@Nullable GameEmulator gameEmulator, @NonNull Consumer<DmdDeviceIni> changes) {
    DmdDeviceIni ini = load(gameEmulator);
    if (ini == null) {
      return false;
    }
    try {
      changes.accept(ini);
      ini.save();
      return true;
    }
    catch (IOException e) {
      LOG.error("Failed to write dmddevice.ini: {}", e.getMessage(), e);
      return false;
    }
  }

  boolean isUseRegistry(@NonNull DmdDeviceIni ini) {
    return ini.getBoolean(VIRTUAL_DMD, "useregistry", false);
  }

  /**
   * @return true if the table has its own position. Empty sizes were written by older versions and are ignored.
   */
  boolean hasPosition(@NonNull DmdDeviceIni ini, @Nullable String section) {
    boolean found = false;
    for (String key : POSITION_KEYS) {
      Integer value = getPositionValue(ini, section, key);
      if (value != null && value <= 0 && (key.equals("width") || key.equals("height"))) {
        return false;
      }
      found |= value != null;
    }
    return found;
  }

  /**
   * Fills the zone with the position of the table, or the global one if it has none.
   */
  void fillPosition(@NonNull DmdDeviceIni ini, @Nullable String section, @NonNull DMDInfoZone zone) {
    String source = hasPosition(ini, section) ? section : null;
    int[] values = new int[POSITION_KEYS.length];
    for (int i = 0; i < values.length; i++) {
      Integer value = getPositionValue(ini, source, POSITION_KEYS[i]);
      values[i] = value != null ? value : ini.getInt(VIRTUAL_DMD, POSITION_KEYS[i], 0);
    }
    zone.setX(values[0]);
    zone.setY(values[1]);
    zone.setWidth(values[2]);
    zone.setHeight(values[3]);
  }

  @Nullable
  private Integer getPositionValue(@NonNull DmdDeviceIni ini, @Nullable String section, @NonNull String key) {
    Integer value = ini.getInt(section, "virtualdmd " + key);
    return value != null ? value : ini.getInt(section, key);
  }

  private void removePosition(@NonNull DmdDeviceIni ini, @NonNull String section) {
    for (String key : POSITION_KEYS) {
      ini.remove(section, "virtualdmd " + key, key);
    }
  }

  private void setPosition(@NonNull DmdDeviceIni ini, @NonNull String section, @NonNull String prefix, int x, int y, int width, int height) {
    ini.set(section, prefix + "left", x);
    ini.set(section, prefix + "top", y);
    ini.set(section, prefix + "width", width);
    ini.set(section, prefix + "height", height);
  }

  /**
   * Turns the displays on or off for the table, keys are only written where the global setting differs.
   */
  private void enableDisplay(@NonNull DmdDeviceIni ini, @NonNull String section, boolean virtualDmd, boolean alphaNumeric) {
    ini.setOrRemove(section, "virtualdmd enabled", Boolean.valueOf(virtualDmd).equals(ini.getBoolean(VIRTUAL_DMD, "enabled")) ? null : virtualDmd);
    ini.setOrRemove(section, "alphanumeric enabled", Boolean.valueOf(alphaNumeric).equals(ini.getBoolean(ALPHANUMERIC, "enabled")) ? null : alphaNumeric);
  }

  /**
   * Writes the table specific scaling options, keys are only written when a value is set
   */
  private void saveScalingOptions(@NonNull DmdDeviceIni ini, @NonNull String section, @NonNull DMDInfo dmdinfo) {
    ini.setOrRemove(section, "scaletohd", dmdinfo.getScaleToHd());
    ini.setOrRemove(section, "scalermode", dmdinfo.getScalerMode());
  }

  private void setFlag(@NonNull DmdDeviceIni ini, @NonNull String section, @NonNull String key, boolean value, boolean defaultValue) {
    if (ini.getBoolean(section, key, defaultValue) != value) {
      ini.set(section, key, value);
    }
  }

  /**
   * @return the URL of the receiver of this server, see {@link de.mephisto.vpin.server.dmdscore.DMDScoreWebSocketHandler}
   */
  @NonNull
  public String getWebSocketUrl() {
    return "ws://127.0.0.1:" + systemService.getServerPort() + DMDDeviceIniConfiguration.WEBSOCKET_DMD_PATH;
  }
}
