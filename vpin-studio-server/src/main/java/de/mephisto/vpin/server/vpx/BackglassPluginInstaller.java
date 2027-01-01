package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.vpx.BackglassPluginStatus;
import de.mephisto.vpin.restclient.vpx.VpxPluginUpdate;
import de.mephisto.vpin.restclient.vpx.VpxPluginUpdateError;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.components.facades.VpmuComponent;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.pinvol.PinVolReleases;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Installs, updates and removes the plugins of a VPX 10.9 emulator that are not part of VPX: the backglass plugins B2S Pro
 * and B2SLegacy, PinVolLink and VPMU. They are no components of the component management: every VPX installation has its own
 * plugins folder. VPMU is both, its plugin is copied from the installed component.
 */
@Service
public class BackglassPluginInstaller {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassPluginInstaller.class);

  /** a plugin with its releases on GitHub, the archives contain its folder */
  enum ExternalPlugin {
    /** the latest release, never a pre-release */
    PRO(VpxPlugins.B2S_PRO, "B2S Pro", "https://api.github.com/repos/KWildman69/B2S-Pro-Plugin/releases/latest"),
    /** all releases: until the first version is released, there is only the pre-release "latest" of the last build */
    LEGACY(VpxPlugins.B2S_LEGACY, "B2SLegacy", "https://api.github.com/repos/vpinball/vpx-b2slegacy-plugin/releases?per_page=20"),
    /** released together with PinVol (Ltek) */
    PINVOL_LINK(VpxPlugins.PINVOL_LINK, "PinVolLink", PinVolReleases.URL),
    /** part of the VPMU component, never downloaded here */
    VPMU(VpxPlugins.VPMU, "VPMU", "");

    final String id;
    final String title;
    final String releasesUrl;
    final String folder;
    /** the library VPX loads */
    final String library;

    ExternalPlugin(@NonNull String id, @NonNull String title, @NonNull String releasesUrl) {
      this.id = id;
      this.title = title;
      this.releasesUrl = releasesUrl;
      this.folder = id.toLowerCase(Locale.ROOT);
      this.library = "plugin-" + folder + (OSUtil.isLinux() ? ".so" : "64.dll");
    }

    @NonNull
    static ExternalPlugin of(@NonNull String id) {
      return Stream.of(values()).filter(p -> p.id.equalsIgnoreCase(id)).findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Unknown plugin \"" + id + "\"."));
    }
  }

  /** in the "link" of the plugin.cfg, the plugin that was part of older VPX 10.9 builds (version 1.0) has none */
  private static final String LEGACY_REPOSITORY = "vpx-b2slegacy-plugin";
  private static final Pattern LEGACY_ARCHIVE = Pattern.compile("vpx-b2slegacy-plugin-(\\d+(?:\\.\\d+)*)-.*windows-x64\\.zip");

  private static final String PLUGIN_CFG = "plugin.cfg";
  /** in the scripts of VPMU that only load the ones of its plugin */
  private static final String VPMU_SCRIPT_MARKER = "VPMUSystemScript";

  private static final Duration CACHE_TIME = Duration.ofHours(1);
  /** GitHub limits the requests, so a failed one is not repeated at once */
  private static final Duration ERROR_CACHE_TIME = Duration.ofMinutes(2);

  /**
   * @param checksum the SHA-256 checksum of the archive, the URL of the file with it, or the git hash of the archive
   */
  record Release(@NonNull String version, @NonNull String zipUrl, @NonNull String checksum) {
  }

  private record CachedRelease(@Nullable Release release, @Nullable String error, long time) {
  }

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private VpxPluginsService vpxPluginsService;

  @Autowired
  private VpmuComponent vpmuComponent;

  private final ObjectMapper mapper = JsonMapper.builder().build();
  private final HttpClient http = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NORMAL)
      .build();

  private final Map<ExternalPlugin, CachedRelease> cachedReleases = new EnumMap<>(ExternalPlugin.class);

  /**
   * @return the status of all plugins that are not part of VPX
   */
  @NonNull
  public List<BackglassPluginStatus> getStatus(@NonNull GameEmulator emulator) {
    return Stream.of(ExternalPlugin.values()).filter(p -> p != ExternalPlugin.VPMU || Features.VPMU_ENABLED).map(p -> getStatus(emulator, p.id)).toList();
  }

  /**
   * The releases are only loaded for installed plugins.
   *
   * @return the available updates of all VPX emulators, one per plugin folder
   */
  @NonNull
  public List<VpxPluginUpdate> getUpdates() {
    Map<String, VpxPluginUpdate> updates = new LinkedHashMap<>();
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      for (ExternalPlugin plugin : ExternalPlugin.values()) {
        if ((plugin == ExternalPlugin.VPMU && !Features.VPMU_ENABLED) || findPluginFolder(emulator, plugin) == null) {
          continue;
        }
        BackglassPluginStatus status = getStatus(emulator, plugin.id);
        if (status.isUpdateAvailable()) {
          VpxPluginUpdate update = updates.computeIfAbsent(status.getFolder(), folder -> new VpxPluginUpdate());
          update.setPluginId(plugin.id);
          update.getEmulatorIds().add(emulator.getId());
        }
      }
    }
    return new ArrayList<>(updates.values());
  }

  /**
   * The VPMU plugin is not included, its version is checked with the VPMU component.
   *
   * @return the installed plugins whose latest release could not be loaded
   */
  @NonNull
  public List<VpxPluginUpdateError> getUpdateErrors() {
    Map<ExternalPlugin, VpxPluginUpdateError> errors = new LinkedHashMap<>();
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      for (ExternalPlugin plugin : ExternalPlugin.values()) {
        if (plugin == ExternalPlugin.VPMU || findPluginFolder(emulator, plugin) == null) {
          continue;
        }
        String error = getStatus(emulator, plugin.id).getLatestVersionError();
        if (error != null) {
          VpxPluginUpdateError updateError = errors.computeIfAbsent(plugin, p -> new VpxPluginUpdateError());
          updateError.setPluginId(plugin.id);
          updateError.setError(error);
          updateError.getEmulatorIds().add(emulator.getId());
        }
      }
    }
    return new ArrayList<>(errors.values());
  }

  /**
   * The latest releases are loaded again with the next status.
   */
  public synchronized void clearReleaseCache() {
    cachedReleases.clear();
  }

  /**
   * @throws IllegalArgumentException if the plugin is part of VPX or unknown, see {@link VpxPlugins#isExternalPlugin(String)}
   */
  @NonNull
  public synchronized BackglassPluginStatus getStatus(@NonNull GameEmulator emulator, @NonNull String pluginId) {
    ExternalPlugin plugin = ExternalPlugin.of(pluginId);
    BackglassPluginStatus status = new BackglassPluginStatus();
    status.setPluginId(plugin.id);
    status.setSupported(isSupported(emulator, plugin));
    File installed = findPluginFolder(emulator, plugin);
    status.setInstalled(installed != null);
    File pointerTarget = installed != null ? getPointerTarget(installed) : null;
    status.setFolder((pointerTarget != null ? pointerTarget : installed != null ? installed : getDefaultFolder(emulator, plugin)).getAbsolutePath());
    if (installed != null) {
      status.setInstalledVersion(readConfiguration(pointerTarget != null ? pointerTarget : installed).get("version"));
    }
    if (status.isSupported()) {
      CachedRelease latest = getLatestRelease(plugin);
      status.setLatestVersionError(latest.error());
      if (latest.release() != null) {
        String version = latest.release().version();
        status.setLatestVersion(version);
        // an unknown installed version can be replaced too, and the B2SLegacy plugin of an older VPX build
        // the plugin of an own installation of VPMU is updated by its setup
        status.setUpdateAvailable(installed != null && pointerTarget == null && (status.getInstalledVersion() == null
            || (plugin == ExternalPlugin.LEGACY && !isLegacyRelease(installed))
            || VpxIni.compareVersion(version, status.getInstalledVersion()) > 0));
      }
    }
    return status;
  }

  /**
   * Installs the latest release or replaces the installed one. The VPMU plugin is enabled if it has not been installed
   * before, it does not replace another plugin. The state of all others in the VPinballX.ini is not changed, see
   * {@link VpxPluginsService#setPluginEnabled(GameEmulator, String, boolean)}.
   *
   * @throws IllegalStateException if the emulator is not supported or VPX is running
   * @throws IOException           if the release can not be downloaded or its files can not be written, the installed
   *                               version is kept then
   */
  public synchronized void install(@NonNull GameEmulator emulator, @NonNull String pluginId) throws IOException {
    ExternalPlugin plugin = ExternalPlugin.of(pluginId);
    if (!isSupported(emulator, plugin)) {
      throw new IllegalStateException("The " + plugin.title + " plugin needs the 64-bit version of VPX 10.9 on Windows"
          + (plugin == ExternalPlugin.VPMU ? " or Linux." : "."));
    }
    checkVpxNotRunning();
    File installed = findPluginFolder(emulator, plugin);
    File pointerTarget = installed != null ? getPointerTarget(installed) : null;
    if (pointerTarget != null) {
      throw new IllegalStateException("The " + plugin.title + " plugin belongs to the installation in " + pointerTarget.getAbsolutePath()
          + ". Update it with the setup of " + plugin.title + ", or remove the plugin first.");
    }
    Release release = requireLatestRelease(plugin);
    byte[] zip = plugin != ExternalPlugin.VPMU ? download(plugin, release) : null;

    File target = installed != null ? installed : getDefaultFolder(emulator, plugin);
    // next to the plugins folder: on the same drive, but VPX does not find a second plugin if the server is stopped
    File base = target.getParentFile().getParentFile();
    File staging = new File(base, plugin.folder + ".studio-new");
    File backup = new File(base, plugin.folder + ".studio-old");
    // an interrupted update
    if (backup.exists() && !target.exists()) {
      Files.move(backup.toPath(), target.toPath());
    }
    FileUtils.deleteDirectory(staging);
    FileUtils.deleteDirectory(backup);
    try {
      if (zip != null) {
        unzip(zip, plugin.folder, staging);
      }
      else {
        FileUtils.copyDirectory(vpmuComponent.getPluginFolder(), staging);
      }
      if (!plugin.id.equalsIgnoreCase(readConfiguration(staging).get("id")) || !new File(staging, plugin.library).isFile()) {
        throw new IOException("The release " + release.version() + " does not contain the " + plugin.title + " plugin.");
      }
      // may have been started during the download
      checkVpxNotRunning();
      if (target.exists()) {
        keepAdditionalFiles(target, staging);
        Files.move(target.toPath(), backup.toPath());
      }
      else {
        Files.createDirectories(target.getParentFile().toPath());
      }
      try {
        Files.move(staging.toPath(), target.toPath());
      }
      catch (IOException e) {
        if (backup.exists()) {
          Files.move(backup.toPath(), target.toPath());
        }
        throw e;
      }
      if (!FileUtils.deleteQuietly(backup) && backup.exists()) {
        LOG.warn("Failed to delete {}", backup.getAbsolutePath());
      }
      if (plugin == ExternalPlugin.VPMU) {
        installVpmuScripts(new File(base, "scripts"));
      }
    }
    finally {
      FileUtils.deleteQuietly(staging);
    }
    LOG.info("Installed the {} plugin {} into {}", plugin.title, release.version(), target.getAbsolutePath());
    if (plugin == ExternalPlugin.VPMU && installed == null) {
      enableVpmu(emulator);
    }
  }

  /**
   * The installation does not fail if this is not possible, the plugin can still be enabled by the user.
   */
  private void enableVpmu(@NonNull GameEmulator emulator) {
    if (!vpxSettingsService.isIniCreated(emulator)) {
      LOG.info("The VPMU plugin of \"{}\" is not enabled, VPX has not created its VPinballX.ini yet.", emulator.getName());
      return;
    }
    try {
      vpxPluginsService.setPluginEnabled(emulator, VpxPlugins.VPMU, true);
      LOG.info("Enabled the VPMU plugin of \"{}\"", emulator.getName());
    }
    catch (IOException | RuntimeException e) {
      LOG.warn("Failed to enable the VPMU plugin of \"{}\": {}", emulator.getName(), e.getMessage(), e);
    }
  }

  /**
   * Updates the installed VPMU plugins of all emulators to the version of the VPMU component, disabled ones stay disabled.
   *
   * @param installMissing true to install and enable the plugin for the supported emulators that do not have it. Only
   *                       for the first installation of the component: the user may have removed a plugin afterwards
   * @return a message for each installed or updated plugin and each failure, e.g. because VPX is running
   */
  @NonNull
  public synchronized List<String> updateVpmuPlugins(boolean installMissing) {
    List<String> messages = new ArrayList<>();
    if (!Features.VPMU_ENABLED) {
      return messages;
    }
    vpmuComponent.loadRomSets();
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      try {
        BackglassPluginStatus status = getStatus(emulator, VpxPlugins.VPMU);
        if (!status.isInstalled()) {
          if (installMissing && status.isSupported()) {
            install(emulator, VpxPlugins.VPMU);
            messages.add("Installed the VPMU plugin for \"" + emulator.getName() + "\""
                + (vpxSettingsService.isIniCreated(emulator) ? "" : ", it has to be enabled after the first start of VPX"));
          }
        }
        else if (status.isUpdateAvailable()) {
          install(emulator, VpxPlugins.VPMU);
          messages.add("Updated the VPMU plugin of \"" + emulator.getName() + "\" to version " + status.getLatestVersion());
        }
      }
      catch (IOException | RuntimeException e) {
        LOG.warn("Failed to install the VPMU plugin of \"{}\": {}", emulator.getName(), e.getMessage(), e);
        messages.add("The VPMU plugin of \"" + emulator.getName() + "\" was not installed or updated: " + e.getMessage());
      }
    }
    return messages;
  }

  /**
   * Catches up on updates that were not possible when VPMU was updated, e.g. because VPX was running.
   */
  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    Thread thread = new Thread(() -> updateVpmuPlugins(false), "VPMU Plugin Update");
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * @throws IOException if the release could not be loaded
   */
  @NonNull
  public synchronized String getLatestVersion(@NonNull String pluginId) throws IOException {
    return requireLatestRelease(ExternalPlugin.of(pluginId)).version();
  }

  /**
   * @return the verified archive of the latest release, the one of PinVolLink also contains PinVol (Ltek)
   */
  public synchronized byte @NonNull [] downloadArchive(@NonNull String pluginId) throws IOException {
    ExternalPlugin plugin = ExternalPlugin.of(pluginId);
    return download(plugin, requireLatestRelease(plugin));
  }

  @NonNull
  private Release requireLatestRelease(@NonNull ExternalPlugin plugin) throws IOException {
    CachedRelease latest = getLatestRelease(plugin);
    if (latest.release() == null) {
      throw new IOException("The latest release of the " + plugin.title + " plugin could not be loaded: " + latest.error());
    }
    return latest.release();
  }

  private byte @NonNull [] download(@NonNull ExternalPlugin plugin, @NonNull Release release) throws IOException {
    LOG.info("Downloading the {} plugin {}", plugin.title, release.version());
    byte[] zip = get(release.zipUrl());
    String checksum = release.checksum();
    boolean valid;
    if (plugin == ExternalPlugin.PINVOL_LINK) {
      valid = PinVolReleases.gitSha(zip).equalsIgnoreCase(checksum);
    }
    else {
      String expected = checksum.matches("[0-9a-fA-F]{64}") ? checksum : new String(get(checksum), StandardCharsets.UTF_8).strip().split("\\s+")[0];
      valid = sha256(zip).equalsIgnoreCase(expected);
    }
    if (!valid) {
      throw new IOException("The download of the " + plugin.title + " plugin " + release.version() + " is damaged, its checksum is wrong.");
    }
    return zip;
  }

  /**
   * Deletes the plugin. If a backglass plugin is used, the B2S plugin of VPX is enabled again first, for all emulators that load the
   * plugin from this folder. The tables it has been selected for use the plugin of their emulator again.
   *
   * @throws IllegalStateException if VPX is running
   */
  public synchronized void uninstall(@NonNull GameEmulator emulator, @NonNull String pluginId) throws IOException {
    ExternalPlugin plugin = ExternalPlugin.of(pluginId);
    checkVpxNotRunning();
    File folder = findPluginFolder(emulator, plugin);
    if (folder == null) {
      return;
    }
    for (GameEmulator e : emulatorService.getVpxGameEmulators()) {
      if (e.getId() != emulator.getId() && isVpx109(e) && folder.equals(findPluginFolder(e, plugin))) {
        disable(e, plugin);
      }
    }
    disable(emulator, plugin);

    // fails without deleting single files if one is locked
    File removed = new File(folder.getParentFile().getParentFile(), plugin.folder + ".studio-old");
    FileUtils.deleteDirectory(removed);
    Files.move(folder.toPath(), removed.toPath());
    if (!FileUtils.deleteQuietly(removed) && removed.exists()) {
      LOG.warn("Failed to delete {}", removed.getAbsolutePath());
    }
    if (plugin == ExternalPlugin.VPMU) {
      deleteVpmuScripts(new File(folder.getParentFile().getParentFile(), "scripts"));
    }
    LOG.info("Removed the {} plugin from {}", plugin.title, folder.getAbsolutePath());
  }

  /**
   * Tables that load the system script of a machine need a script with its name, scripts of the user are not replaced.
   */
  private void installVpmuScripts(@NonNull File folder) throws IOException {
    File[] scripts = vpmuComponent.getScriptsFolder().listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".vbs"));
    if (scripts == null) {
      return;
    }
    for (File script : scripts) {
      File target = new File(folder, script.getName());
      if (!target.exists() || isVpmuScript(target)) {
        FileUtils.copyFile(script, target);
      }
    }
  }

  private static void deleteVpmuScripts(@NonNull File folder) throws IOException {
    for (String name : List.of("spike2.vbs", "cgc.vbs")) {
      File script = new File(folder, name);
      if (script.isFile() && isVpmuScript(script) && !script.delete()) {
        LOG.warn("Failed to delete {}", script.getAbsolutePath());
      }
    }
  }

  private static boolean isVpmuScript(@NonNull File script) throws IOException {
    return Files.readString(script.toPath(), StandardCharsets.ISO_8859_1).contains(VPMU_SCRIPT_MARKER);
  }

  /**
   * @return the folder with the files of the plugin the emulator uses, null if it is not installed
   */
  @Nullable
  public File getInstalledPluginFolder(@NonNull GameEmulator emulator, @NonNull String pluginId) {
    File folder = findPluginFolder(emulator, ExternalPlugin.of(pluginId));
    File pointerTarget = folder != null ? getPointerTarget(folder) : null;
    return pointerTarget != null ? pointerTarget : folder;
  }

  /**
   * The setup of VPMU 1.4.8 and newer does not copy the plugin: the folder VPX reads only has a plugin.cfg with the full path of the
   * library.
   *
   * @return the folder with the library, null if it is the one of the plugin itself
   */
  @Nullable
  private static File getPointerTarget(@NonNull File pluginFolder) {
    try {
      for (String library : VpxIni.readValues(new File(pluginFolder, PLUGIN_CFG)).getOrDefault("libraries", Map.of()).values()) {
        File file = new File(library);
        if (file.isAbsolute() && file.isFile() && !file.getParentFile().equals(pluginFolder.getAbsoluteFile())
            && new File(file.getParentFile(), PLUGIN_CFG).isFile()) {
          return file.getParentFile();
        }
      }
    }
    catch (IOException e) {
      LOG.warn("Failed to read the {} of {}: {}", PLUGIN_CFG, pluginFolder.getAbsolutePath(), e.getMessage());
    }
    return null;
  }

  private void disable(@NonNull GameEmulator emulator, @NonNull ExternalPlugin plugin) throws IOException {
    disableInIni(emulator, plugin);
    if (VpxPlugins.isBackglassPlugin(plugin.id)) {
      vpxSettingsService.resetTableBackglassPlugin(emulator, plugin.id);
    }
  }

  private void disableInIni(@NonNull GameEmulator emulator, @NonNull ExternalPlugin plugin) throws IOException {
    // the ini of an older VPX version is not changed, the plugin is not in use then
    if (!vpxSettingsService.isIniCreated(emulator) || !vpxSettingsService.isPluginEnabled(emulator, plugin.id)) {
      return;
    }
    boolean b2sInstalled = VpxPlugins.isBackglassPlugin(plugin.id) && vpxPluginsService.getPlugins(emulator).getPlugins().stream()
        .anyMatch(p -> p.isInstalled() && VpxPlugins.B2S.equalsIgnoreCase(p.getId()));
    if (b2sInstalled) {
      // disables the plugin
      vpxPluginsService.setPluginEnabled(emulator, VpxPlugins.B2S, true);
    }
    else {
      vpxPluginsService.setPluginEnabled(emulator, plugin.id, false);
    }
  }

  private void checkVpxNotRunning() {
    if (vpxSettingsService.isVpxRunning()) {
      throw new IllegalStateException("VPX is running and uses the plugin. Close it first.");
    }
  }

  /** package visible for tests */
  boolean isSupported(@NonNull GameEmulator emulator, @NonNull ExternalPlugin plugin) {
    if (!isVpx109(emulator) || emulator.getInstallationFolder() == null) {
      return false;
    }
    if (OSUtil.isLinux()) {
      // the other plugins are only released for Windows
      return plugin == ExternalPlugin.VPMU;
    }
    return OSUtil.isWindows() && !EmulatorVersion.getInstalled64BitVersions(emulator.getInstallationFolder()).isEmpty();
  }

  private static boolean isVpx109(@NonNull GameEmulator emulator) {
    return emulator.isVpxEmulator() && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion());
  }

  @NonNull
  private static File getDefaultFolder(@NonNull GameEmulator emulator, @NonNull ExternalPlugin plugin) {
    return new File(emulator.getInstallationFolder(), "plugins/" + plugin.folder);
  }

  /**
   * @return the folder VPX loads the plugin from: next to the executable, then in its preference folder
   */
  @Nullable
  private File findPluginFolder(@NonNull GameEmulator emulator, @NonNull ExternalPlugin plugin) {
    return Stream.of(emulator.getInstallationFolder(), vpxSettingsService.getPrefFolder(emulator))
        .filter(Objects::nonNull)
        .map(folder -> new File(folder, "plugins/" + plugin.folder))
        .filter(folder -> new File(folder, PLUGIN_CFG).isFile())
        .findFirst().orElse(null);
  }

  /**
   * @return true if the folder contains a release of the B2SLegacy plugin, false for the one of an older VPX build
   */
  public static boolean isLegacyRelease(@NonNull File pluginFolder) {
    return new File(pluginFolder, PLUGIN_CFG).isFile() && readConfiguration(pluginFolder).getOrDefault("link", "").contains(LEGACY_REPOSITORY);
  }

  @NonNull
  private static Map<String, String> readConfiguration(@NonNull File pluginFolder) {
    try {
      return VpxIni.readValues(new File(pluginFolder, PLUGIN_CFG)).getOrDefault("configuration", Map.of());
    }
    catch (IOException e) {
      LOG.warn("Failed to read the {} of {}: {}", PLUGIN_CFG, pluginFolder.getAbsolutePath(), e.getMessage());
      return Map.of();
    }
  }

  /**
   * Files that are not part of the release, e.g. notes of the user.
   */
  private static void keepAdditionalFiles(@NonNull File installed, @NonNull File staging) throws IOException {
    for (File file : FileUtils.listFiles(installed, null, true)) {
      File copy = new File(staging, installed.toPath().relativize(file.toPath()).toString());
      if (!copy.exists()) {
        FileUtils.copyFile(file, copy);
      }
    }
  }

  /**
   * Extracts the folder of the plugin.
   */
  private static void unzip(byte @NonNull [] zip, @NonNull String folder, @NonNull File target) throws IOException {
    String root = target.getCanonicalPath() + File.separator;
    try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
      ZipEntry entry;
      while ((entry = in.getNextEntry()) != null) {
        String name = entry.getName().replace('\\', '/');
        if (entry.isDirectory() || !name.startsWith(folder + "/")) {
          continue;
        }
        File file = new File(target, name.substring(folder.length() + 1));
        if (!file.getCanonicalPath().startsWith(root)) {
          throw new IOException("Invalid path in the archive: " + entry.getName());
        }
        Files.createDirectories(file.getParentFile().toPath());
        Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
    }
  }

  //------------------------------------------- GitHub ----------------------------------------------------------------

  @NonNull
  private CachedRelease getLatestRelease(@NonNull ExternalPlugin plugin) {
    long now = System.currentTimeMillis();
    if (plugin == ExternalPlugin.VPMU) {
      String version = vpmuComponent.getInstalledVersion();
      return version != null ? new CachedRelease(new Release(version, "", ""), null, now)
          : new CachedRelease(null, "VPMU is not installed.", now);
    }
    CachedRelease cached = cachedReleases.get(plugin);
    if (cached != null && now - cached.time() < (cached.release() != null ? CACHE_TIME : ERROR_CACHE_TIME).toMillis()) {
      return cached;
    }
    try {
      cached = new CachedRelease(parseRelease(plugin, mapper.readTree(get(plugin.releasesUrl))), null, now);
    }
    catch (Exception e) {
      LOG.warn("Failed to load the latest release of the {} plugin: {}", plugin.title, e.toString());
      String error = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
      cached = new CachedRelease(null, error, now);
    }
    cachedReleases.put(plugin, cached);
    return cached;
  }

  @NonNull
  private static Release parseRelease(@NonNull ExternalPlugin plugin, @NonNull JsonNode json) throws IOException {
    return switch (plugin) {
      case PRO -> parseProRelease(json);
      case LEGACY -> parseLegacyRelease(json);
      case PINVOL_LINK -> {
        PinVolReleases.Release release = PinVolReleases.findLatest(json);
        if (release == null) {
          throw new IOException("There is no release of PinVol (Ltek).");
        }
        yield new Release(release.version(), release.zipUrl(), release.gitSha());
      }
      case VPMU -> throw new IOException("VPMU is installed as component.");
    };
  }

  /**
   * The newest release (the API lists them first), or the newest pre-release if there is none.
   */
  @NonNull
  private static Release parseLegacyRelease(@NonNull JsonNode releases) throws IOException {
    Release preRelease = null;
    for (JsonNode json : releases) {
      if (json.path("draft").asBoolean(false)) {
        continue;
      }
      for (JsonNode asset : json.path("assets")) {
        Matcher matcher = LEGACY_ARCHIVE.matcher(asset.path("name").asString(""));
        String url = asset.path("browser_download_url").asString("");
        String digest = asset.path("digest").asString("");
        if (!matcher.matches() || url.isEmpty() || !digest.startsWith("sha256:")) {
          continue;
        }
        Release release = new Release(matcher.group(1), url, digest.substring("sha256:".length()));
        if (!json.path("prerelease").asBoolean(false)) {
          return release;
        }
        if (preRelease == null) {
          preRelease = release;
        }
      }
    }
    if (preRelease == null) {
      throw new IOException("There is no release with an archive for Windows and a checksum.");
    }
    return preRelease;
  }

  @NonNull
  private static Release parseProRelease(@NonNull JsonNode json) throws IOException {
    String tag = json.path("tag_name").asString("");
    String zip = null;
    String sha256 = null;
    for (JsonNode asset : json.path("assets")) {
      String name = asset.path("name").asString("");
      if (name.startsWith("B2S-Pro-Plugin-") && name.endsWith(".zip")) {
        zip = asset.path("browser_download_url").asString(null);
      }
      else if (name.startsWith("B2S-Pro-Plugin-") && name.endsWith(".zip.sha256")) {
        sha256 = asset.path("browser_download_url").asString(null);
      }
    }
    if (tag.isEmpty() || zip == null || sha256 == null) {
      throw new IOException("The release \"" + tag + "\" has no plugin archive with a checksum.");
    }
    return new Release(tag.startsWith("v") ? tag.substring(1) : tag, zip, sha256);
  }

  /** package visible for tests */
  byte[] get(@NonNull String url) throws IOException {
    HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).header("User-Agent", "VPin-Studio").GET().build();
    try {
      HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() != 200) {
        throw new IOException("HTTP " + response.statusCode() + " for " + url);
      }
      return response.body();
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("The download was interrupted.", e);
    }
  }

  @NonNull
  private static String sha256(byte @NonNull [] data) throws IOException {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
    catch (NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
  }
}
