package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSet;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * VPMU (https://github.com/VPMUnleashed/vpmu): the package with the program that creates ROMs and the VPMU plugin of VPX.
 * It is extracted into the resources folder, the plugin is installed from there for each VPX emulator, see
 * {@link de.mephisto.vpin.server.vpx.BackglassPluginInstaller}.
 */
@Service
public class VpmuComponent implements ComponentFacade {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuComponent.class);

  private static final String FOLDER_NAME = "vpmu";
  private static final String EXE_NAME = "VPMU.exe";
  private static final String LINUX_EXE_NAME = "vpmu";

  @Autowired
  private ComponentRepository componentRepository;

  private final AtomicInteger runningBuilds = new AtomicInteger();

  @NonNull
  @Override
  public String[] getDiffList() {
    return OSUtil.isLinux() ? new String[]{LINUX_EXE_NAME, ".so", ".cfg"} : new String[]{".exe", ".dll", ".cfg"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return "https://github.com/VPMUnleashed/vpmu/releases";
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    // the repository also has releases of the Python versions VPMU uses, e.g. "python-3.14.11-linux-1"
    return GithubReleaseFactory.loadReleases(getReleasesUrl(), getArtifactFilter(OSUtil.isLinux(), System.getProperty("os.arch", "")), List.of("setup")).stream()
        .filter(release -> isVpmuRelease(release.getTag())).toList();
  }

  /**
   * @return the name parts of the archive for the platform of the server
   */
  @NonNull
  static List<String> getArtifactFilter(boolean linux, @NonNull String arch) {
    if (linux) {
      return List.of(arch.equals("aarch64") || arch.equals("arm64") ? "linux-aarch64" : "linux-x64", ".tar.gz");
    }
    return List.of("windows-x64", ".zip");
  }

  static boolean isVpmuRelease(@NonNull String tag) {
    return tag.matches("v\\d+(\\..*)?");
  }

  @NonNull
  @Override
  public File getTargetFolder() {
    return new File(SystemService.RESOURCES, FOLDER_NAME);
  }

  /**
   * @return the folder of the installation, which can be changed by the user
   */
  @NonNull
  public File getInstallationFolder() {
    String folder = componentRepository.findByType(ComponentType.vpmu).map(Component::getTargetFolder).orElse(null);
    return StringUtils.isEmpty(folder) ? getTargetFolder() : new File(folder);
  }

  /**
   * @return the program, it does not exist if VPMU is not installed
   */
  @NonNull
  public File getExecutable() {
    return new File(getInstallationFolder(), OSUtil.isLinux() ? LINUX_EXE_NAME : EXE_NAME);
  }

  /**
   * @return the folder with the plugin of VPX, it does not exist if VPMU is not installed
   */
  @NonNull
  public File getPluginFolder() {
    return new File(getInstallationFolder(), "plugins/vpmu");
  }

  /**
   * @return the folder with the scripts older tables load, they only start the plugin
   */
  @NonNull
  public File getScriptsFolder() {
    return new File(getInstallationFolder(), "scripts");
  }

  @Override
  public boolean isInstalled() {
    return getExecutable().isFile();
  }

  /**
   * @return the installed version, e.g. "1.4.6", null if VPMU is not installed
   */
  @Nullable
  public String getInstalledVersion() {
    File config = new File(getPluginFolder(), "plugin.cfg");
    if (!isInstalled() || !config.isFile()) {
      return null;
    }
    try {
      return StringUtils.trimToNull(VpxIni.readValues(config).getOrDefault("configuration", Map.of()).get("version"));
    }
    catch (IOException e) {
      LOG.warn("Failed to read the VPMU version from {}: {}", config.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  /**
   * Takes over the ROM sets of the installed version from its README, so that new machines do not need a new Studio version.
   */
  public void loadRomSets() {
    List<VpmuRomSet> sets = List.of();
    File readme = new File(getInstallationFolder(), "README.md");
    if (isInstalled() && readme.isFile()) {
      try {
        sets = VpmuRomSets.parseReadme(Files.readString(readme.toPath()));
        List<String> names = sets.stream().map(VpmuRomSet::name).filter(name -> VpmuRomSets.get(name) == null).toList();
        LOG.info("VPMU {} lists {} ROM sets, new ones: {}", getInstalledVersion(), sets.size(), names);
      }
      catch (IOException | RuntimeException e) {
        LOG.warn("Failed to read the ROM sets of {}: {}", readme.getAbsolutePath(), e.getMessage());
      }
    }
    VpmuRomSets.setInstalledSets(sets);
  }

  @Nullable
  @Override
  public String getInstalledReleaseTag() {
    String version = getInstalledVersion();
    return version != null ? "v" + version : null;
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    File exe = getExecutable();
    return exe.isFile() ? OffsetDateTime.ofInstant(Instant.ofEpochMilli(exe.lastModified()), ZoneId.systemDefault()) : null;
  }

  @NonNull
  @Override
  public List<String> getExcludedFilenames() {
    return Collections.emptyList();
  }

  @Override
  public List<String> getRootFolderInArchiveIndicators() {
    // the plugin folder has the name of the Linux program, so it is no indicator
    return List.of(EXE_NAME, "/install.sh");
  }

  @Nullable
  @Override
  public String getInstallBlocker(@NonNull File targetFolder) {
    return runningBuilds.get() > 0 ? ServerMessages.msg("vpmu.error.build_running") : null;
  }

  public void buildStarted() {
    runningBuilds.incrementAndGet();
  }

  public void buildFinished() {
    runningBuilds.decrementAndGet();
  }
}
