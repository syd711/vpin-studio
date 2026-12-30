package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.BackglassPluginInstaller;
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
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.ZipFile;

@Service
public class VpxComponent implements ComponentFacade {

  private final static Logger LOG = LoggerFactory.getLogger(VpxComponent.class);

  // only the Windows builds are packed as .zip
  private static final List<String> ARTIFACT_ALLOW_LIST = List.of(".zip");
  private static final List<String> ARTIFACT_IGNORE_LIST = List.of("Debug", "Source", "linux", "sc-", "macos", "ios", "android", "wasm");

  /**
   * Plugins of older 10.9 builds and the ones that replaced them. A separately installed B2SLegacy plugin is kept. VPX still finds the old ones as long as their folder exists.
   */
  private static final Map<String, String> SUPERSEDED_PLUGINS = Map.of("b2slegacy", "b2s", "scoreview", "nixie");

  @Autowired
  protected SystemService systemService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private ComponentRepository componentRepository;

  @NonNull
  @Override
  public String[] getDiffList() {
    return new String[]{".vbs", ".dll", ".exe"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return "https://github.com/vpinball/vpinball/releases";
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    return GithubReleaseFactory.loadReleasesWithStable(getReleasesUrl(), ARTIFACT_ALLOW_LIST, ARTIFACT_IGNORE_LIST);
  }

  @NonNull
  @Override
  public File getTargetFolder() {
    File override = resolveOverrideFolder();
    if (override != null) {
      return override;
    }
    File exe = resolveExe();
    return exe != null ? exe.getParentFile() : systemService.resolveVpx64InstallFolder();
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    File exe = resolveExe();
    return exe != null ? OffsetDateTime.ofInstant(Instant.ofEpochMilli(exe.lastModified()), ZoneId.systemDefault()) : null;
  }

  /**
   * The executable of the override folder, else (Standalone) the one of the default emulator, else the one registered in
   * Windows, else the one of the first VPX emulator:
   * VPX 10.9 does not have to be registered.
   */
  @Nullable
  private File resolveExe() {
    File override = resolveOverrideFolder();
    if (override != null) {
      return findExe(null, override);
    }
    File standaloneExe = resolveStandaloneExe();
    if (standaloneExe != null) {
      return standaloneExe;
    }
    File exe = systemService.resolveVpx64Exe();
    if (exe != null && exe.exists()) {
      return exe;
    }
    return emulatorService.getVpxGameEmulators().stream()
        .filter(e -> e.getInstallationFolder() != null)
        .map(e -> findExe(e.getExe(), e.getInstallationFolder()))
        .filter(Objects::nonNull)
        .findFirst().orElse(null);
  }

  /**
   * Standalone mode: the installation selected in the installer, Windows may have another version registered.
   */
  @Nullable
  private File resolveStandaloneExe() {
    if (systemService.getFrontendType() != FrontendType.Standalone) {
      return null;
    }
    GameEmulator emulator = emulatorService.getVpxGameEmulators().stream()
        .filter(e -> e.getId() == GameEmulatorRepresentation.STANDALONE_DEFAULT_ID)
        .findFirst().orElse(null);
    File exe = emulator != null ? emulator.getExe() : null;
    // may be a launcher script
    if (exe != null && exe.isFile() && exe.getName().toLowerCase(Locale.ROOT).matches("vpinballx.*\\.exe")) {
      return exe;
    }
    File folder = emulator != null ? emulator.getInstallationFolder() : systemService.getStandaloneInstallationFolder();
    return folder != null ? findExe(exe, folder) : null;
  }

  /**
   * @param configured the executable of the emulator, only used on Linux, null if there is none
   */
  @Nullable
  private static File findExe(@Nullable File configured, @NonNull File folder) {
    File exe = EmulatorVersion.findVpxExe(folder);
    return exe == null && OSUtil.isLinux() ? EmulatorVersion.findLinuxVpxExe(configured, folder) : exe;
  }

  /**
   * The files of a running VPX are locked, the extraction would stop in the middle. Only the archives for Windows are
   * offered, so nothing is installed on other systems.
   */
  @Nullable
  @Override
  public String getInstallBlocker(@NonNull File targetFolder) {
    if (OSUtil.isLinux()) {
      return ServerMessages.msg("vpx.error.install_linux");
    }
    if (!OSUtil.isWindows()) {
      return ServerMessages.msg("component.error.not_supported", ComponentType.vpinball);
    }
    if (EmulatorVersion.findVpxExe(targetFolder) == null) {
      return null;
    }
    List<File> running = ProcessHandle.allProcesses()
        .flatMap(p -> p.info().command().stream())
        .map(File::new)
        .filter(f -> f.getName().toLowerCase(Locale.ROOT).startsWith("vpinballx"))
        .toList();
    Path folder = targetFolder.getAbsoluteFile().toPath().normalize();
    // the path of a VPX running as administrator can't be read, only its window is found then
    boolean blocked = running.isEmpty() ? SystemService.isVPXRunning()
        : running.stream().anyMatch(f -> folder.equals(f.getAbsoluteFile().toPath().normalize().getParent()));
    return blocked ? "Visual Pinball X is running. Close it and start the installation again, no files have been changed." : null;
  }

  /**
   * Moves the superseded plugins to "plugins.old", if the archive has their successor and not them.
   */
  @Override
  public void cleanUp(@NonNull File targetFolder, @NonNull File archive, @NonNull ReleaseArtifactActionLog install) {
    File plugins = new File(targetFolder, "plugins");
    if (SUPERSEDED_PLUGINS.keySet().stream().noneMatch(name -> new File(plugins, name).isDirectory())) {
      return;
    }
    try (ZipFile zip = new ZipFile(archive)) {
      Set<String> released = zip.stream()
          .map(e -> ("/" + e.getName().replace('\\', '/')).toLowerCase(Locale.ROOT))
          .filter(n -> n.endsWith("/plugin.cfg"))
          .collect(Collectors.toSet());
      for (Map.Entry<String, String> entry : SUPERSEDED_PLUGINS.entrySet()) {
        File old = new File(plugins, entry.getKey());
        if (!old.isDirectory() || BackglassPluginInstaller.isLegacyRelease(old) || isReleased(released, entry.getKey()) || !isReleased(released, entry.getValue())) {
          continue;
        }
        File backup = new File(targetFolder, "plugins.old/" + entry.getKey());
        for (int i = 2; backup.exists(); i++) {
          backup = new File(targetFolder, "plugins.old/" + entry.getKey() + "_" + i);
        }
        Files.createDirectories(backup.getParentFile().toPath());
        Files.move(old.toPath(), backup.toPath());
        LOG.info("Moved superseded plugin {} to {}", old.getAbsolutePath(), backup.getAbsolutePath());
        install.log("Moved the plugin \"" + entry.getKey() + "\", which was replaced by \"" + entry.getValue() + "\", to \"" + backup.getAbsolutePath() + "\"");
      }
    }
    catch (IOException e) {
      LOG.warn("Failed to move superseded plugins of {}: {}", targetFolder.getAbsolutePath(), e.getMessage(), e);
      install.log("Failed to move old plugins out of \"" + plugins.getAbsolutePath() + "\": " + e.getMessage());
    }
  }

  private static boolean isReleased(@NonNull Set<String> released, @NonNull String plugin) {
    return released.stream().anyMatch(n -> n.endsWith("/plugins/" + plugin + "/plugin.cfg"));
  }

  /**
   * A user-configured override (System Manager > Visual Pinball > target folder) always wins over the
   * Windows file-association-based auto-detection, which finds nothing for a portable or custom install.
   */
  @Nullable
  private File resolveOverrideFolder() {
    return componentRepository.findByType(ComponentType.vpinball)
        .map(Component::getTargetFolder)
        .filter(dir -> !StringUtils.isEmpty(dir))
        .map(File::new)
        .filter(File::exists)
        .orElse(null);
  }

  @NonNull
  @Override
  public List<String> getExcludedFilenames() {
    return Collections.emptyList();
  }

  @Override
  public List<String> getRootFolderInArchiveIndicators() {
    return Arrays.asList(SystemInfo.VPX_EXES);
  }
}
