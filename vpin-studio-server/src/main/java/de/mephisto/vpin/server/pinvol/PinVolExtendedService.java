package de.mephisto.vpin.server.pinvol;

import de.mephisto.vpin.commons.utils.FileVersion;
import de.mephisto.vpin.restclient.pinvol.PinVolExtendedStatus;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.vpx.BackglassPluginStatus;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.BackglassPluginInstaller;
import de.mephisto.vpin.server.vpx.VpxPluginsService;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Installs and updates the experimental PinVol (Ltek) and its VPX plugin PinVolLink, which are released together. It gets
 * its own folder: the PinVol.exe in the resources folder is the original one and is replaced by every update of the server.
 */
@Service
public class PinVolExtendedService {
  private final static Logger LOG = LoggerFactory.getLogger(PinVolExtendedService.class);

  private static final String FOLDER = "PinVol-Ltek";

  @Autowired
  private PinVolService pinVolService;

  @Autowired
  private BackglassPluginInstaller pluginInstaller;

  @Autowired
  private VpxPluginsService vpxPluginsService;

  @Autowired
  private EmulatorService emulatorService;

  /**
   * May wait for GitHub.
   */
  @NonNull
  public PinVolExtendedStatus getStatus() {
    PinVolExtendedStatus status = new PinVolExtendedStatus();
    status.setSupported(isSupported());
    status.setFolder(pinVolService.getPinVolFolder().getAbsolutePath());
    status.setActive(pinVolService.isExtended());
    if (!status.isSupported()) {
      return status;
    }
    if (status.isActive()) {
      status.setInstalledVersion(getVersion(pinVolService.getPinVolFolder()));
      status.setSettings(pinVolService.getExtendedSettings());
    }
    try {
      status.setLatestVersion(pluginInstaller.getLatestVersion(VpxPlugins.PINVOL_LINK));
      status.setUpdateAvailable(status.isActive() && (status.getInstalledVersion() == null
          || PinVolReleases.compareVersions(status.getLatestVersion(), status.getInstalledVersion()) > 0));
    }
    catch (IOException e) {
      status.setLatestVersionError(e.getMessage());
    }
    return status;
  }

  /**
   * Installs the latest release and lets the Studio use it, or updates it. The plugin is installed and enabled for all
   * emulators that support it, an update only replaces the installed ones.
   *
   * @throws IOException if PinVol could not be installed. Problems with the plugin are part of the returned status.
   */
  @NonNull
  public synchronized PinVolExtendedStatus install() throws IOException {
    if (!isSupported()) {
      throw new IllegalStateException("PinVol is only available on Windows.");
    }
    byte[] zip = pluginInstaller.downloadArchive(VpxPlugins.PINVOL_LINK);
    boolean update = pinVolService.isExtended();
    File target = update ? pinVolService.getPinVolFolder() : getDefaultFolder();
    File staging = new File(getDefaultFolder().getParentFile(), FOLDER + ".studio-new");
    FileUtils.deleteDirectory(staging);
    try {
      unzip(zip, staging);
      if (!PinVolService.isExtended(new File(staging, PinVolService.PIN_VOL_EXE))) {
        throw new IOException("The release does not contain PinVol (Ltek).");
      }
      pinVolService.installExtended(staging, target);
    }
    finally {
      FileUtils.deleteQuietly(staging);
    }
    LOG.info("Installed PinVol (Ltek) into {}", target.getAbsolutePath());

    List<String> errors = installPlugins(update);
    PinVolExtendedStatus status = getStatus();
    status.setPluginErrors(errors);
    return status;
  }

  @NonNull
  private List<String> installPlugins(boolean update) {
    List<String> errors = new ArrayList<>();
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      try {
        BackglassPluginStatus plugin = pluginInstaller.getStatus(emulator, VpxPlugins.PINVOL_LINK);
        if (!plugin.isSupported()) {
          continue;
        }
        if (plugin.isInstalled() ? plugin.isUpdateAvailable() : !update) {
          pluginInstaller.install(emulator, VpxPlugins.PINVOL_LINK);
        }
        if (!update) {
          vpxPluginsService.setPluginEnabled(emulator, VpxPlugins.PINVOL_LINK, true);
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to install the PinVolLink plugin for \"{}\": {}", emulator.getName(), e.getMessage(), e);
        errors.add(emulator.getName() + ": " + e.getMessage());
      }
    }
    return errors;
  }

  /**
   * The files are put into the folder like the installation script of PinVol does it: the content of the "PinVol" folder
   * and all others next to it. PinVol runs the scripts for its own update button.
   */
  static void unzip(byte @NonNull [] zip, @NonNull File target) throws IOException {
    String root = target.getCanonicalPath() + File.separator;
    try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
      ZipEntry entry;
      while ((entry = in.getNextEntry()) != null) {
        String name = entry.getName().replace('\\', '/');
        if (entry.isDirectory()) {
          continue;
        }
        File file = new File(target, name.startsWith("PinVol/") ? name.substring("PinVol/".length()) : name);
        if (!file.getCanonicalPath().startsWith(root)) {
          throw new IOException("Invalid path in the archive: " + entry.getName());
        }
        Files.createDirectories(file.getParentFile().toPath());
        Files.copy(in, file.toPath());
      }
    }
  }

  /** package visible for tests */
  boolean isSupported() {
    return OSUtil.isWindows();
  }

  /** package visible for tests */
  File getDefaultFolder() {
    return new File(SystemService.RESOURCES, FOLDER).toPath().toAbsolutePath().normalize().toFile();
  }

  /** package visible for tests */
  String getVersion(@NonNull File folder) {
    try {
      return FileVersion.fetch(new File(folder, PinVolService.PIN_VOL_EXE));
    }
    catch (Exception | LinkageError e) {
      LOG.warn("Failed to read the version of PinVol: {}", e.getMessage());
      return null;
    }
  }
}
