package de.mephisto.vpin.commons;


import de.mephisto.vpin.commons.utils.LogFolderMigration;
import de.mephisto.vpin.commons.utils.WinRegistry;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class SystemInfo {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  public static String RESOURCES = "./resources/";
  /** Folder of all log files (server, UI and app), relative to the working directory, see the logback.xml files */
  public static String LOGS = LogFolderMigration.LOGS_FOLDER;
  public final static String SERVER_LOG_FILE = "vpin-studio-server.log";

  public final static String PINUP_SYSTEM_INSTALLATION_DIR = "pinupSystem.installationDir";
  public final static String PINBALLX_INSTALLATION_DIR = "pinballX.installationDir";
  public final static String PINBALLY_INSTALLATION_DIR = "pinballY.installationDir";
  public final static String VPX_INSTALLATION_DIR = "vpx.installationDir";

  public final static String STANDALONE_INSTALLATION_DIR = "visualPinball.installationDir";
  public final static String STANDALONE_CONFIG_FILE = "visualPinball.configFile";
  public final static String STANDALONE_TABLES_DIR = "visualPinball.tablesFolder";
  /** Optional launcher for standalone VPX, absolute or relative to the installation dir, e.g. a wrapper script */
  public final static String STANDALONE_EXECUTABLE = "visualPinball.executable";
  /** Set by every run of the installer, so that the server applies the values above once, see StandaloneEmulatorStore */
  public final static String STANDALONE_INSTALLED_AT = "visualPinball.installedAt";

  public final static String B2SSERVER_INSTALLATION_DIR = "B2SServer.installationDir";

  public final static String SYSTEM_FEATURES_ON = "system.featuresOn";
  public final static String SYSTEM_FEATURES_OFF = "system.featuresOff";

  /** The default value of the {@code system.properties} Spring property, i.e. no profile-specific override. */
  public final static String DEFAULT_SYSTEM_PROPERTIES_NAME = "system";
  /** On Linux, {@link #DEFAULT_SYSTEM_PROPERTIES_NAME} is always resolved to this file instead. */
  public final static String LINUX_SYSTEM_PROPERTIES_NAME = "system-linux";


  /**
   * The executables of a VPX installation, 64 bit first. VPX 10.9 has no VPinballX64.exe anymore.
   */
  public final static String[] VPX_EXES = {"VPinballX64.exe", "VPinballX_BGFX64.exe", "VPinballX_GL64.exe", "VPinballX.exe", "VPinballX_BGFX.exe", "VPinballX_GL.exe"};

  public final static String DOT_NET = "SOFTWARE\\Microsoft\\NET Framework Setup\\NDP";

  public File resolvePinUPSystemInstallationFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolvePinUPSystemInstallationFolder();
    }
    return null;
  }

  public File resolvePinupPlayerFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolvePinupPlayerFolder();
    }
    return null;
  }

  public File resolvePinballXInstallationFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolvePinballXInstallationFolder();
    }
    return null;
  }

  public File resolvePinballYInstallationFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolvePinballYInstallationFolder();
    }
    return null;
  }

  public File resolveVpx64InstallFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveVpx64InstallFolder();
    }
    return null;
  }

  /**
   * @return all VPX installations found on this system, the ones with the newest version first
   */
  @NonNull
  public List<VpxInstallation> findVpxInstallations() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.findVpxInstallations();
    }
    return Collections.emptyList();
  }

  public File resolveVpx64Exe() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveVpx64Exe();
    }
    return null;
  }

  public File resolveVpxExe() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveVpxExe();
    }
    return null;
  }

  public File resolveVptInstallFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveVptInstallFolder();
    }
    return null;
  }

  public File resolveVptExe() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveVptExe();
    }
    return null;
  }

  public File resolveFpInstallFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveFpInstallFolder();
    }
    return null;
  }

  public File resolveFpExe() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveFpExe();
    }
    return null;
  }


  public File resolveBackglassServerFolder() {
    if (OSUtil.isWindows()) {
      return SystemInfoWindows.INSTANCE.resolveBackglassServerFolder();
    }
    return null;
  }

  //----------------------------------------------------------------------

  public boolean isDotNetInstalled() throws Exception {
    if (OSUtil.isWindows()) {
      List<String> localMachineKeys = WinRegistry.getLocalMachineKeys(DOT_NET);
      for (String localMachineKey : localMachineKeys) {
        if (localMachineKey.startsWith("v")) {
          if (isValidDotNetVersion(localMachineKey)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  public boolean isValidDotNetVersion(String localMachineKey) {
    if (OSUtil.isWindows()) {
      String formatted = localMachineKey.replaceAll("\\.", "");
      String versionId = formatted.substring(1);
      if (versionId.length() == 1) {
        versionId = versionId + "0";
      }
      else if (versionId.length() > 2) {
        versionId = versionId.substring(0, 2);
      }

      int i = Integer.parseInt(versionId);
      return (i > 30);
    }
    return false;
  }

  public boolean isStickyKeysEnabled() {
    if (OSUtil.isWindows()) {
      Map<String, Object> currentUserValues = WinRegistry.getCurrentUserValues("Control Panel\\Accessibility\\StickyKeys\\");
      return currentUserValues.containsKey("Flags") && !currentUserValues.get("Flags").equals("506");
    }
    return false;
  }


  public void setStickyKeysEnabled(boolean b) {
    if (OSUtil.isWindows()) {
      //Map<String, Object> currentUserValues = getCurrentUserValues("Control Panel\\Accessibility\\StickyKeys\\");
      if (b) {
        WinRegistry.setUserValue("Control Panel\\Accessibility\\StickyKeys\\", "Flags", "510");
      }
      else {
        WinRegistry.setUserValue("Control Panel\\Accessibility\\StickyKeys\\", "Flags", "506");
      }
    }
  }

  //----------------------------------------------------------------------
  private final boolean logRegistry = false;

  @NonNull
  public List<String> getCurrentUserKeys(String path) {
    if (OSUtil.isWindows()) {
      long start = System.currentTimeMillis();
      List<String> currentUserKeys = WinRegistry.getCurrentUserKeys(path);
      if (logRegistry) {
        LOG.info("Current user keys fetch for {} took {}ms", path, System.currentTimeMillis() - start);
      }

      return currentUserKeys;
    }
    return Collections.emptyList();
  }

  @NonNull
  public Map<String, Object> getCurrentUserValues(String path) {
    if (OSUtil.isWindows()) {
      long start = System.currentTimeMillis();
      if (WinRegistry.hasCurrentUserValues(path)) {
        Map<String, Object> currentUserValues = WinRegistry.getCurrentUserValues(path);
        if (logRegistry) {
          LOG.info("Current user value fetch for {} took {}ms", path, System.currentTimeMillis() - start);
        }
        return currentUserValues;
      }
    }
    return Collections.emptyMap();
  }

  public String readUserValue(String path, String key) {
    if (OSUtil.isWindows()) {
      return WinRegistry.readUserValue(path, key);
    }
    return null;
  }

  public void setUserIntValue(String path, String key, int value) {
    if (OSUtil.isWindows()) {
      WinRegistry.setUserIntValue(path, key, value);
    }
  }

  public void setUserValue(String path, String key, String value) {
    if (OSUtil.isWindows()) {
      WinRegistry.setUserValue(path, key, value);
    }
  }

  public void createUserKey(@NonNull String key) {
    if (OSUtil.isWindows()) {
      WinRegistry.createUserKey(key);
    }
  }

  public void deleteUserKey(@NonNull String key) {
    if (OSUtil.isWindows()) {
      WinRegistry.deleteUserKey(key);
    }
  }

  public void deleteUserValue(@NonNull String path, @NonNull String key) {
    if (OSUtil.isWindows()) {
      WinRegistry.deleteUserValue(path, key);
    }
  }
}
