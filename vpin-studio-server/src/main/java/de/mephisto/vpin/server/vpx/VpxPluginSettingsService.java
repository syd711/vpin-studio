package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings.Setting;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.directb2s.B2SPluginSettings;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Reads and changes the plugin settings for all tables of a VPX 10.9 emulator, see {@link VpxPluginSettings}.
 */
@Service
public class VpxPluginSettingsService {
  private final static Logger LOG = LoggerFactory.getLogger(VpxPluginSettingsService.class);

  private static final String PINMAME_SECTION = "Plugin.PinMAME";
  private static final String CHEAT = "Cheat";

  private static final String DMDUTIL = "DMDUtil";
  private static final String DMDUTIL_SECTION = "Plugin." + DMDUTIL;
  private static final String STREAM = "DMDExtStream";
  private static final String STREAM_URL = "DMDExtStreamUrl";
  /** used by the plugin if there is no value */
  private static final String DEFAULT_STREAM_URL = "ws://127.0.0.1/dmd";

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private VpxPluginsService vpxPluginsService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private SystemService systemService;

  @NonNull
  public VpxPluginSettings getSettings(@NonNull GameEmulator emulator) throws IOException {
    checkSupported(emulator);
    File ini = findIni(emulator);
    Map<String, Map<String, String>> values = ini != null ? VpxIni.readValues(ini) : Map.of();

    VpxPluginSettings settings = new VpxPluginSettings();
    settings.setIniFile(ini != null ? ini.getAbsolutePath() : null);

    settings.setB2sEnabled(VpxPluginFolders.isPluginEnabled(values, VpxPlugins.B2S, true) 
        || VpxPlugins.EXTERNAL_BACKGLASS_PLUGINS.stream().anyMatch(id -> vpxSettingsService.isPluginEnabled(emulator, id)));
    String b2sSection = getB2SSection(emulator);
    DirectB2STableSettings b2s = new DirectB2STableSettings();
    B2SPluginSettings.apply(section(values, b2sSection), b2sSection, b2s, true);
    settings.setHideGrill(b2s.getHideGrill() == 1);
    settings.setDualMode(b2s.getDualMode());
    settings.setUsedLedType(b2s.getUsedLEDType());
    settings.setLedTypeSupported(b2s.isLedTypeSupported());

    settings.setPinMameEnabled(VpxPluginFolders.isPluginEnabled(values, "PinMAME", true));
    settings.setCheat(bool(section(values, PINMAME_SECTION), CHEAT));

    settings.setDmdUtilInstalled(vpxPluginsService.getPlugins(emulator).getPlugins().stream()
        .anyMatch(p -> p.isInstalled() && DMDUTIL.equalsIgnoreCase(p.getId())));
    Map<String, String> dmdUtil = section(values, DMDUTIL_SECTION);
    settings.setDmdStream(VpxPluginFolders.isPluginEnabled(values, DMDUTIL, false) && bool(dmdUtil, STREAM));
    String url = dmdUtil.get(STREAM_URL.toLowerCase(Locale.ROOT));
    settings.setDmdStreamUrl(url != null && !url.isBlank() ? url.strip() : DEFAULT_STREAM_URL);
    settings.setDmdStreamUrlInvalid(!dmdDeviceIniService.getWebSocketUrl().equals(settings.getDmdStreamUrl()));
    return settings;
  }

  /**
   * @param value see {@link Setting}
   * @throws IllegalArgumentException for values VPX does not support
   * @throws IllegalStateException    if VPX is running or has not created its ini yet
   */
  @NonNull
  public VpxPluginSettings update(@NonNull GameEmulator emulator, @NonNull Setting setting, int value) throws IOException {
    checkSupported(emulator);
    String b2sSection = getB2SSection(emulator);
    switch (setting) {
      case HideGrill -> write(emulator, b2sSection, B2SPluginSettings.toHideGrillValue(b2sSection, check(value, 0, 1) == 1));
      case DualMode -> write(emulator, b2sSection, B2SPluginSettings.toDualModeValue(b2sSection, check(value, 1, 2)));
      case UsedLedType -> {
        if (B2SPluginSettings.isLegacy(b2sSection)) {
          throw new IllegalArgumentException("The B2SLegacy plugin has no LED type setting.");
        }
        write(emulator, b2sSection, Map.of(B2SPluginSettings.USED_LED_TYPE, String.valueOf(check(value, 0, 2))));
      }
      case Cheat -> write(emulator, PINMAME_SECTION, Map.of(CHEAT, String.valueOf(check(value, 0, 1))));
      case DmdStream -> updateDmdStream(emulator, check(value, 0, 1) == 1);
    }
    return getSettings(emulator);
  }

  /**
   * The B2S Pro and the B2SLegacy plugin replace the B2S plugin of VPX and have their own sections.
   */
  @NonNull
  private String getB2SSection(@NonNull GameEmulator emulator) {
    return B2SPluginSettings.getSection(id -> vpxSettingsService.isPluginEnabled(emulator, id));
  }

  private void updateDmdStream(@NonNull GameEmulator emulator, boolean enabled) throws IOException {
    Map<String, String> values = new LinkedHashMap<>();
    if (enabled) {
      if (!getSettings(emulator).isDmdUtilInstalled()) {
        throw new IllegalStateException("The DMDUtil plugin is not installed for \"" + emulator.getName() + "\".");
      }
      values.put("Enable", "1");
      values.put(STREAM_URL, dmdDeviceIniService.getWebSocketUrl());
    }
    // the plugin stays enabled, it also drives the real DMDs
    values.put(STREAM, enabled ? "1" : "0");
    write(emulator, DMDUTIL_SECTION, values);
  }

  private void write(@NonNull GameEmulator emulator, @NonNull String section, @NonNull Map<String, String> values) throws IOException {
    File ini = findIni(emulator);
    if (ini == null) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\". Start VPX once to create it.");
    }
    if (vpxSettingsService.isVpxRunning()) {
      throw new IllegalStateException("VPX is running and overwrites its settings when it exits. Close it first.");
    }
    if (VpxIni.setValues(ini, section, values)) {
      LOG.info("Set [{}] {} in {}", section, values, ini.getAbsolutePath());
    }
  }

  /**
   * Like the B2S server settings of the Standalone mode: the ini set in the system properties, otherwise the one VPX reads.
   */
  @Nullable
  private File findIni(@NonNull GameEmulator emulator) {
    File ini = Features.IS_STANDALONE ? systemService.getStandaloneConfigFile() : null;
    if (ini == null) {
      ini = OSUtil.isWindows() ? vpxSettingsService.findIniFile(emulator) : vpxService.getVPXFile();
    }
    return ini != null && ini.isFile() ? ini : null;
  }

  @NonNull
  private static Map<String, String> section(@NonNull Map<String, Map<String, String>> values, @NonNull String section) {
    return values.getOrDefault(section.toLowerCase(Locale.ROOT), Map.of());
  }

  private static boolean bool(@NonNull Map<String, String> section, @NonNull String key) {
    return Boolean.TRUE.equals(VpxIni.parseBool(section.get(key.toLowerCase(Locale.ROOT))));
  }

  private static int check(int value, int min, int max) {
    if (value < min || value > max) {
      throw new IllegalArgumentException("Invalid value " + value + ".");
    }
    return value;
  }

  private static void checkSupported(@NonNull GameEmulator emulator) {
    if (!emulator.isVpxEmulator() || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalArgumentException("\"" + emulator.getName() + "\" is not a VPX 10.9 emulator.");
    }
  }
}
