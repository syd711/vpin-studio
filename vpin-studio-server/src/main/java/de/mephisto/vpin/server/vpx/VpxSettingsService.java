package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni.Location;
import de.mephisto.vpin.server.vpx.VpxLaunchOptions.LaunchLine;
import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a VPX emulator keeps its settings: the VPinballX.ini it reads (also with {@code -PrefPath} / {@code -Ini} in
 * its launch line) and the plugin folders set in it, see {@link VpxLaunchOptions} and {@link VpxPluginFolders}.
 */
@Service
public class VpxSettingsService {
  private final static Logger LOG = LoggerFactory.getLogger(VpxSettingsService.class);

  private final Map<String, CachedFolders> folderCache = new ConcurrentHashMap<>();
  private final Map<String, CachedValues> valuesCache = new ConcurrentHashMap<>();

  @NonNull
  public VpxLaunchOptions getLaunchOptions(@Nullable GameEmulator emulator) {
    return VpxLaunchOptions.of(emulator);
  }

  /**
   * @return the existing VPinballX.ini VPX reads for the given emulator, null if there is none (yet)
   */
  @Nullable
  public File findIniFile(@NonNull GameEmulator emulator) {
    return VpxIni.find(appData(), emulator.getInstallationFolder(), emulator.getEmulatorVersion(), getLaunchOptions(emulator));
  }

  /**
   * @return the VPinballX.ini the launch line of the emulator points to, whether it exists or not (VPX creates it on
   * its first start), null if the launch line does not set the settings location
   */
  @Nullable
  public File getLaunchLineIniFile(@NonNull GameEmulator emulator) {
    VpxLaunchOptions options = getLaunchOptions(emulator);
    if (options.iniFile() != null) {
      return options.iniFile();
    }
    if (options.prefPath() != null) {
      return new File(options.prefPath(), VpxIni.INI);
    }
    return null;
  }

  /**
   * @return the launch line options with their raw text and unresolved values
   */
  @NonNull
  public LaunchLine getLaunchLine(@Nullable GameEmulator emulator) {
    return VpxLaunchOptions.inspect(emulator);
  }

  /**
   * @return the VPinballX.ini VPX reads for the given emulator and where it comes from, null if there is none (yet)
   */
  @Nullable
  public Location locateIniFile(@NonNull GameEmulator emulator) {
    return VpxIni.locate(appData(), emulator.getInstallationFolder(), emulator.getEmulatorVersion(), getLaunchOptions(emulator));
  }

  /**
   * @return the VPinballX.ini VPX creates on its first start, null if the version is unknown and the launch line does
   * not set the location
   */
  @Nullable
  public Location getExpectedIniFile(@NonNull GameEmulator emulator) {
    return VpxIni.expected(appData(), emulator.getEmulatorVersion(), getLaunchOptions(emulator));
  }

  /**
   * @return the other existing VPinballX.ini files VPX does not read for this emulator (e.g. the one of 10.8 in
   * AppData after an update to 10.9)
   */
  @NonNull
  public List<File> getIgnoredIniFiles(@NonNull GameEmulator emulator) {
    File used = findIniFile(emulator);
    File usedAbsolute = used != null ? used.getAbsoluteFile() : null;
    return VpxIni.existingInis(appData(), emulator.getInstallationFolder(), getLaunchOptions(emulator)).stream()
        .filter(f -> !f.equals(usedAbsolute))
        .toList();
  }

  /**
   * @return all values of the VPinballX.ini of the emulator (lowercase section and key), empty if there is no ini
   */
  @NonNull
  public Map<String, Map<String, String>> getIniValues(@NonNull GameEmulator emulator) {
    File ini = findIniFile(emulator);
    if (ini == null) {
      return Map.of();
    }
    try {
      return VpxIni.readValues(ini);
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
      return Map.of();
    }
  }

  /**
   * @return the plugin folders set in the VPinballX.ini of the given emulator, {@link VpxPluginFolders#NONE} for
   * other emulators or if there is no ini
   */
  @NonNull
  public VpxPluginFolders getPluginFolders(@Nullable GameEmulator emulator) {
    if (emulator == null || !emulator.isVpxEmulator()) {
      return VpxPluginFolders.NONE;
    }
    File ini = findIniFile(emulator);
    if (ini == null) {
      return VpxPluginFolders.NONE;
    }
    String key = emulator.getId() + "|" + ini.getAbsolutePath();
    long lastModified = ini.lastModified();
    CachedFolders cached = folderCache.get(key);
    if (cached != null && cached.lastModified == lastModified && Objects.equals(cached.version, emulator.getEmulatorVersion())) {
      return cached.folders;
    }

    VpxPluginFolders folders = VpxPluginFolders.NONE;
    try {
      folders = VpxPluginFolders.of(VpxIni.readValues(ini), emulator.getEmulatorVersion(), emulator.getInstallationFolder());
      if (!folders.isEmpty()) {
        LOG.info("VPX plugin folders of \"{}\" ({}): {}", emulator.getName(), ini.getAbsolutePath(), folders);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read the plugin folders of {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
    }
    folderCache.put(key, new CachedFolders(lastModified, emulator.getEmulatorVersion(), folders));
    return folders;
  }

  /**
   * @return true if the given plugin is enabled in the VPinballX.ini of the emulator, see
   * {@link VpxPluginFolders#isPluginEnabled(Map, String, String)} (VPX 10.9 enables its core plugins by default, also
   * without an ini). The values are cached until the ini changes.
   */
  public boolean isPluginEnabled(@NonNull GameEmulator emulator, @NonNull String pluginId) {
    Map<String, Map<String, String>> values = Map.of();
    File ini = findIniFile(emulator);
    if (ini != null) {
      String key = ini.getAbsolutePath();
      long lastModified = ini.lastModified();
      CachedValues cached = valuesCache.get(key);
      if (cached != null && cached.lastModified == lastModified) {
        values = cached.values;
      }
      else {
        try {
          values = VpxIni.readValues(ini);
        }
        catch (Exception e) {
          LOG.error("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
        }
        valuesCache.put(key, new CachedValues(lastModified, values));
      }
    }
    return VpxPluginFolders.isPluginEnabled(values, pluginId, emulator.getEmulatorVersion());
  }

  @NonNull
  File appData() {
    String appData = System.getenv("APPDATA");
    return appData != null ? new File(appData) : new File(System.getProperty("user.home"), "AppData/Roaming");
  }

  private record CachedFolders(long lastModified, @Nullable String version, @NonNull VpxPluginFolders folders) {
  }

  private record CachedValues(long lastModified, @NonNull Map<String, Map<String, String>> values) {
  }
}
