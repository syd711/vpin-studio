package de.mephisto.vpin.server.components;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.ReleaseArtifact;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentProgressRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.components.NewVpxFolder;
import de.mephisto.vpin.server.components.facades.*;
import de.mephisto.vpin.restclient.vpx.VpxBuild;
import de.mephisto.vpin.restclient.vpx.VpxEmulatorUpdate;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.File;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static de.mephisto.vpin.restclient.components.ComponentProgressRepresentation.*;
import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class ComponentService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(ComponentService.class);

  @Autowired
  private ComponentRepository componentRepository;

  @Autowired
  private DOFLinxService dofLinxService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VPinMAMEComponent vPinMAMEComponent;

  @Autowired
  private VpxComponent vpxComponent;

  @Autowired
  private BackglassComponent backglassComponent;

  @Autowired
  private FlexDMDComponent flexDMDComponent;

  @Autowired
  private FreezyComponent freezyComponent;

  @Autowired
  private SerumComponent serumComponent;

  @Autowired
  private DOFLinxComponent dofLinxComponent;

  @Autowired
  private DOFComponent dofComponent;

  @Autowired
  private VpmuComponent vpmuComponent;

  @Autowired
  private Rom2AltSoundComponent rom2AltSoundComponent;

  @Autowired
  private DataSource dataSource;

  @Autowired
  private ComponentArchiveCache archiveCache;

  private final Map<ComponentType, List<GithubRelease>> releaseCache = new ConcurrentHashMap<>();

  /** the releases are not loaded again at once if GitHub is not reachable */
  private static final long EMULATOR_UPDATES_RETRY_MS = 2 * 60 * 1000;
  private volatile long emulatorUpdatesFailed;

  private final ComponentProgressTracker progressTracker = new ComponentProgressTracker();

  /**
   * The progress of the running check, simulation or installation of the given component.
   */
  @NonNull
  public ComponentProgressRepresentation getProgress(@NonNull ComponentType type) {
    return progressTracker.getProgress(type);
  }

  public List<Component> getComponents() {
    List<Component> result = new ArrayList<>();
    ComponentType[] values = ComponentType.getValues(Features);
    // sort by visibility order
    Arrays.sort(values, (a, b) -> a.getOrder() - b.getOrder());

    for (ComponentType value : values) {
      result.add(getComponent(value));
    }
    return result;
  }

  public Component getComponent(ComponentType type) {
    Component component = componentRepository.findByType(type).get();
    if (refreshInstallation(component)) {
      componentRepository.saveAndFlush(component);
    }
    return component;
  }

  /**
   * Offers the releases of the given variant, they are loaded with the next check.
   */
  public boolean setVariant(@NonNull ComponentType type, @NonNull B2SServerVariant variant) {
    getComponentFacade(type).setVariant(variant);
    getComponent(type);
    LOG.info("Selected variant {} for {}", variant, type);
    return true;
  }

  /**
   * @return true if the component has been changed
   */
  private synchronized boolean refreshInstallation(@NonNull Component component) {
    boolean changed = refreshVariant(component);
    ComponentFacade facade = getComponentFacade(component.getType());
    String installedTag = facade.getInstalledReleaseTag();
    if (installedTag != null && !installedTag.equals(component.getInstalledVersion())) {
      component.setInstalledVersion(installedTag);
      refreshLatestVersion(component);
      changed = true;
    }
    else if (installedTag == null && component.getType() != ComponentType.vpinball && hasInstalledVersion(component) && !facade.isInstalled()) {
      LOG.info("{} is not installed anymore, resetting the installed version {}.", component.getType(), component.getInstalledVersion());
      component.setInstalledVersion("?");
      refreshLatestVersion(component);
      changed = true;
    }
    return changed;
  }

  private static boolean hasInstalledVersion(@NonNull Component component) {
    return !StringUtils.isEmpty(component.getInstalledVersion()) && !"?".equals(component.getInstalledVersion());
  }

  /**
   * The versions and releases of the B2S server variants are not comparable: the installed version is dropped when the
   * server has been replaced with the other variant, the releases when the other variant is selected.
   *
   * @return true if the component has been changed
   */
  private boolean refreshVariant(@NonNull Component component) {
    ComponentFacade facade = getComponentFacade(component.getType());
    B2SServerVariant variant = facade.getVariant();
    if (variant == null) {
      return false;
    }

    boolean changed = false;
    B2SServerVariant installed = facade.getInstalledVariant();
    if (installed != null && installed != component.getVariant()) {
      // only the standard server has been supported before the variant was stored
      if (component.getVariant() != null || installed != B2SServerVariant.STANDARD) {
        LOG.info("The B2S server has been replaced with the variant {}, resetting the installed version.", installed);
        component.setInstalledVersion("?");
        component.setIgnoredVersions(null);
      }
      component.setVariant(installed);
      changed = true;
    }

    String releasesUrl = facade.getReleasesUrl();
    if (!releasesUrl.equals(component.getReleasesUrl())) {
      if (component.getReleasesUrl() != null || variant != B2SServerVariant.STANDARD) {
        component.setLatestReleaseVersion(null);
        releaseCache.put(component.getType(), new ArrayList<>());
      }
      component.setReleasesUrl(releasesUrl);
      changed = true;
    }
    return changed;
  }

  public List<GithubRelease> getReleases(ComponentType type) {
    return releaseCache.get(type);
  }

  public boolean setVersion(@NonNull ComponentType type, @NonNull String version) {
    Optional<Component> byType = componentRepository.findByType(type);
    if (byType.isPresent()) {
      if (StringUtils.isEmpty(version) || version.equals("-")) {
        version = null;
      }
      Component component = byType.get();
      component.setInstalledVersion(version);
      refreshLatestVersion(component);
      componentRepository.saveAndFlush(component);
      getComponent(type).setInstalledVersion(version);
      LOG.info("Applied version {} for {}", version, type.name());
      return true;
    }
    return false;
  }

  public boolean setTargetFolder(@NonNull ComponentType type, @Nullable String targetFolder) {
    Optional<Component> byType = componentRepository.findByType(type);
    if (byType.isPresent()) {
      Component component = byType.get();
      component.setTargetFolder(StringUtils.isEmpty(targetFolder) ? null : targetFolder);
      componentRepository.saveAndFlush(component);
      LOG.info("Set target folder override for {}: {}", type, targetFolder);
      return true;
    }
    return false;
  }

  /**
   * The folder to use for this component: the user-configured override when set, else the auto-detected one.
   */
  @Nullable
  public File getEffectiveTargetFolder(@NonNull ComponentType type) {
    Component component = getComponent(type);
    if (!StringUtils.isEmpty(component.getTargetFolder())) {
      return new File(component.getTargetFolder());
    }
    return getComponentFacade(type).getTargetFolder();
  }

  /**
   * Components like VPX can be installed into other folders than the component folder, e.g. for multiple VPX emulators.
   */
  private boolean isEffectiveTargetFolder(@NonNull ComponentType type, @NonNull File folder) {
    File effective = getEffectiveTargetFolder(type);
    if (effective == null) {
      return true;
    }
    return effective.getAbsoluteFile().toPath().normalize().equals(folder.getAbsoluteFile().toPath().normalize());
  }

  public boolean ignoreVersion(@NonNull ComponentType type, @NonNull String version) {
    Optional<Component> byType = componentRepository.findByType(type);
    if (byType.isPresent()) {
      Component component = byType.get();
      String ignored = component.getIgnoredVersions();
      List<String> values = new ArrayList<>();
      if (ignored != null) {
        values.addAll(Arrays.asList(ignored.split(",")));
      }
      values.add(version);
      List<String> listWithoutDuplicates = new ArrayList<>(new HashSet<>(values));
      component.setIgnoredVersions(String.join(",", listWithoutDuplicates));
      componentRepository.saveAndFlush(component);
      LOG.info("Ignored version {} for {}", version, type.name());
      loadReleases(component);
      return true;
    }
    return false;
  }

  /**
   * Offers all ignored versions as update again.
   */
  public boolean resetIgnoredVersions(@NonNull ComponentType type) {
    Optional<Component> byType = componentRepository.findByType(type);
    if (byType.isPresent()) {
      Component component = byType.get();
      component.setIgnoredVersions(null);
      componentRepository.saveAndFlush(component);
      LOG.info("Reset ignored versions of {}", type.name());
      loadReleases(component);
      return true;
    }
    return false;
  }

  /**
   * Target folder value for checks that only refresh the release information, without comparing an installation.
   */
  public static final String ANY_TARGET_FOLDER = "-any-";

  /**
   * Compares the given release artifact with the installation in the target folder.
   *
   * @param refresh reloads the release information from GitHub first. The downloaded archives are cached per
   *                release, so they are not downloaded again.
   */
  public ReleaseArtifactActionLog check(@NonNull ComponentType type, @NonNull String tag, @NonNull String artifact,
                                        String targetDirectory, boolean refresh) {
    ComponentProgressTracker.Operation operation = ANY_TARGET_FOLDER.equals(targetDirectory)
        ? progressTracker.start(type, PHASE_FETCH)
        : refresh ? progressTracker.start(type, PHASE_FETCH, PHASE_DOWNLOAD, PHASE_COMPARE)
        : progressTracker.start(type, PHASE_DOWNLOAD, PHASE_COMPARE);
    try {
      return check(type, tag, artifact, targetDirectory, refresh, operation);
    }
    finally {
      progressTracker.finish(type, operation);
    }
  }

  private ReleaseArtifactActionLog check(@NonNull ComponentType type, @NonNull String tag, @NonNull String artifact,
                                         String targetDirectory, boolean refresh, ComponentProgressTracker.Operation operation) {
    Component component = getComponent(type);
    ComponentFacade componentFacade = getComponentFacade(type);
    if (targetDirectory == null) {
      return new ReleaseArtifactActionLog(false, true);
    }

    // release check only, e.g. "check for updates" of the overview
    if (ANY_TARGET_FOLDER.equals(targetDirectory)) {
      if (refresh || StringUtils.isEmpty(component.getLatestReleaseVersion())) {
        operation.phase(PHASE_FETCH);
        loadReleases(component);
        component.setLastCheck(Instant.now());
        componentRepository.saveAndFlush(component);
      }
      return new ReleaseArtifactActionLog(false, true);
    }

    boolean reloadAllowed = true;
    if (refresh) {
      operation.phase(PHASE_FETCH);
      loadReleases(component);
      // a failed refresh (e.g. offline) must not be retried within the same check
      reloadAllowed = false;
    }

    GithubRelease githubRelease = findRelease(component, tag, new File(targetDirectory), reloadAllowed);
    if (githubRelease == null) {
      ReleaseArtifactActionLog log = new ReleaseArtifactActionLog(false, true);
      log.setStatus("No release information available for " + type + ", the GitHub release page could not be loaded.");
      return log;
    }
    if (!loadDetails(githubRelease)) {
      ReleaseArtifactActionLog log = new ReleaseArtifactActionLog(false, true);
      log.setStatus("No release artifacts available for " + type + " " + githubRelease.getTag() + ", the GitHub release could not be loaded.");
      return log;
    }

    ReleaseArtifact releaseArtifact = getReleaseArtifact(type, artifact, githubRelease, new File(targetDirectory));
    if (releaseArtifact == null) {
      throw new UnsupportedOperationException(type + " release artifact \"" + artifact + "\" not found for " + githubRelease.getTag() + ".");
    }

    File targetFolder = new File(targetDirectory);
    ReleaseArtifactActionLog install = releaseArtifact.diff(archiveCache.supplier(type, githubRelease, releaseArtifact), operation, targetFolder,
        componentFacade.getRootFolderInArchiveIndicators(), componentFacade.getExcludedFilenames(), componentFacade.getIncludedFilenames(), componentFacade.getDiffList());
    if (install.getStatus() != null) {
      archiveCache.invalidate(type, githubRelease, releaseArtifact);
    }
    else if (!install.isDiffering() && isEffectiveTargetFolder(type, targetFolder)) {
      component.setInstalledVersion(githubRelease.getTag());
      refreshLatestVersion(component);
      LOG.info("Applied current version \"{}\" for {}", githubRelease.getTag(), component.getType());
    }

    component.setLastCheck(Instant.now());
    componentRepository.saveAndFlush(component);
    return install;
  }

  /**
   * The release with the given tag, "-latest-" or an unknown tag resolve to the latest release.
   * An unknown tag reloads the releases once, the tag may have been published after the last check.
   */
  @Nullable
  private GithubRelease findRelease(@NonNull Component component, @NonNull String tag, @NonNull File targetFolder, boolean reloadAllowed) {
    List<GithubRelease> githubReleases = reloadAllowed ? getCached(component) : releaseCache.getOrDefault(component.getType(), List.of());
    Optional<GithubRelease> match = githubReleases.stream().filter(r -> r.getTag().equals(tag)).findFirst();
    if (match.isEmpty() && !"-latest-".equals(tag) && reloadAllowed) {
      loadReleases(component);
      githubReleases = releaseCache.getOrDefault(component.getType(), List.of());
      match = githubReleases.stream().filter(r -> r.getTag().equals(tag)).findFirst();
    }
    if (match.isPresent()) {
      return match.get();
    }
    String installed = component.getType() != ComponentType.vpinball || isEffectiveTargetFolder(component.getType(), targetFolder)
        ? resolveInstalledVersion(component) : resolveVpxVersion(targetFolder);
    return getLatestRelease(component, installed, githubReleases);
  }

  /**
   * The newest release that is not ignored. The ones of VPX and VPinMAME include pre-releases of the next version, see {@link VpxVersions#getLatestRelease}.
   */
  @Nullable
  private static GithubRelease getLatestRelease(@NonNull Component component, @Nullable String installed, @NonNull List<GithubRelease> allReleases) {
    List<GithubRelease> releases = allReleases.stream().filter(r -> !component.isVersionIgnored(r.getTag())).toList();
    if (hasPreReleases(component.getType())) {
      return VpxVersions.getLatestRelease(installed, releases, GithubRelease::getTag, GithubRelease::isPreRelease);
    }
    return releases.isEmpty() ? null : releases.getFirst();
  }

  /**
   * Pre-releases of these components are only offered to installations newer than the latest stable release.
   */
  private static boolean hasPreReleases(@NonNull ComponentType type) {
    return type == ComponentType.vpinball || type == ComponentType.vpinmame;
  }

  /**
   * The latest version of VPX and VPinMAME depends on the installed one.
   */
  private void refreshLatestVersion(@NonNull Component component) {
    List<GithubRelease> releases = releaseCache.getOrDefault(component.getType(), List.of());
    if (hasPreReleases(component.getType()) && !releases.isEmpty()) {
      GithubRelease latest = getLatestRelease(component, resolveInstalledVersion(component), releases);
      component.setLatestReleaseVersion(latest != null ? latest.getTag() : null);
    }
  }

  /**
   * The version of the component folder. It may contain several VPX versions, so the newer one of the executable and
   * the last installed release is used.
   */
  @Nullable
  private String resolveInstalledVersion(@NonNull Component component) {
    if (component.getType() != ComponentType.vpinball) {
      return component.getInstalledVersion();
    }
    File folder = getEffectiveTargetFolder(component.getType());
    String fileVersion = folder != null ? resolveVpxVersion(folder) : null;
    Integer c = VpxVersions.compare(fileVersion, component.getInstalledVersion());
    if (c != null) {
      return c > 0 ? fileVersion : component.getInstalledVersion();
    }
    return fileVersion != null ? fileVersion : component.getInstalledVersion();
  }

  @Nullable
  private String resolveVpxVersion(@NonNull File folder) {
    GameEmulator emulator = findVpxEmulator(folder);
    return emulator != null && emulator.getEmulatorVersion() != null ? emulator.getEmulatorVersion() : EmulatorVersion.resolve(folder);
  }

  @Nullable
  private VpxBuild resolveVpxBuild(@NonNull File folder) {
    GameEmulator emulator = findVpxEmulator(folder);
    if (emulator != null && emulator.getVpxBuild() != null) {
      return emulator.getVpxBuild();
    }
    File exe = EmulatorVersion.findVpxExe(folder);
    return exe != null ? EmulatorVersion.getBuild(exe) : null;
  }

  /**
   * The component only tracks the version of its folder, but there may be more VPX installations, e.g. 10.8 and 10.9 side
   * by side. Loads the releases if that has not been done since the start of the server.
   *
   * @return the available updates of the VPX emulators in other folders, one per folder
   */
  @NonNull
  public List<VpxEmulatorUpdate> getEmulatorUpdates() {
    // always: without them the latest version is the stored one, which may be older than an installation changed since then
    Component component = getComponent(ComponentType.vpinball);
    List<GithubRelease> releases = releaseCache.getOrDefault(ComponentType.vpinball, List.of());
    if (releases.isEmpty() && System.currentTimeMillis() - emulatorUpdatesFailed > EMULATOR_UPDATES_RETRY_MS) {
      releases = getCached(component);
      if (releases.isEmpty()) {
        emulatorUpdatesFailed = System.currentTimeMillis();
      }
    }

    File componentFolder = getEffectiveTargetFolder(ComponentType.vpinball);
    Map<Path, GameEmulator> emulators = new LinkedHashMap<>();
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      if (emulator.getInstallationFolder() != null && emulator.getEmulatorVersion() != null) {
        emulators.putIfAbsent(emulator.getInstallationFolder().getAbsoluteFile().toPath().normalize(), emulator);
      }
    }
    if (componentFolder != null) {
      emulators.remove(componentFolder.getAbsoluteFile().toPath().normalize());
    }

    List<VpxEmulatorUpdate> updates = new ArrayList<>();
    for (GameEmulator emulator : emulators.values()) {
      GithubRelease latest = getLatestRelease(component, emulator.getEmulatorVersion(), releases);
      Integer c = latest != null ? VpxVersions.compare(emulator.getEmulatorVersion(), latest.getTag()) : null;
      if (c != null && c < 0) {
        VpxEmulatorUpdate update = new VpxEmulatorUpdate();
        update.setEmulatorName(emulator.getName());
        update.setInstalledVersion(emulator.getEmulatorVersion());
        update.setLatestVersion(latest.getTag());
        updates.add(update);
      }
    }
    return updates;
  }

  @Nullable
  private GameEmulator findVpxEmulator(@NonNull File folder) {
    Path path = folder.getAbsoluteFile().toPath().normalize();
    return emulatorService.getVpxGameEmulators().stream()
        .filter(e -> e.getInstallationFolder() != null && path.equals(e.getInstallationFolder().getAbsoluteFile().toPath().normalize()))
        .findFirst().orElse(null);
  }

  /**
   * The release with the given tag including its artifacts and complete release notes, which are loaded from GitHub
   * on first access. Null if the tag is unknown.
   */
  @Nullable
  public GithubRelease getReleaseDetails(@NonNull ComponentType type, @NonNull String tag) {
    List<GithubRelease> releases = releaseCache.getOrDefault(type, List.of());
    GithubRelease release = releases.stream().filter(r -> r.getTag().equals(tag)).findFirst().orElse(null);
    if (release != null) {
      loadDetails(release);
    }
    return release;
  }

  /**
   * Loads the artifacts of the release, false if they could not be loaded.
   */
  private boolean loadDetails(@NonNull GithubRelease release) {
    try {
      release.loadDetails();
      return true;
    }
    catch (UnknownHostException | ConnectException | SocketTimeoutException e) {
      LOG.warn("Failed to load release details of {}, GitHub is not reachable: {}", release.getUrl(), e.toString());
    }
    catch (IOException e) {
      LOG.error("Failed to load release details of {}: {}", release.getUrl(), e.getMessage(), e);
    }
    return false;
  }

  @Nullable
  private ReleaseArtifact getReleaseArtifact(@NonNull ComponentType type, @NonNull String artifact, @NonNull GithubRelease githubRelease, @NonNull File targetFolder) {
    ReleaseArtifact releaseArtifact = null;
    if (artifact.equals("-latest-")) {
      // the build that is installed, e.g. the OpenGL one
      String name = type == ComponentType.vpinball
          ? VpxBuild.selectArtifact(resolveVpxBuild(targetFolder), githubRelease.getArtifacts().stream().map(ReleaseArtifact::getName).toList()) : null;
      if (name != null) {
        releaseArtifact = githubRelease.getArtifacts().stream().filter(a -> a.getName().equals(name)).findFirst().orElse(null);
      }
      else if (githubRelease.getArtifacts().size() == 1) {
        releaseArtifact = githubRelease.getLatestArtifact();
      }
      else {
        releaseArtifact = githubRelease.getArtifacts().stream().filter(r -> r.getName().contains("x64")).findFirst().orElse(null);
      }
    }

    if (releaseArtifact == null) {
      releaseArtifact = githubRelease.getArtifacts().stream().filter(a -> a.getName().equals(artifact)).findFirst().orElse(null);
    }

    if (releaseArtifact == null) {
      releaseArtifact = githubRelease.getArtifacts().stream().filter(a -> a.getName().toLowerCase().contains("release")).findFirst().orElse(null);
    }
    return releaseArtifact;
  }

  @NonNull
  public ReleaseArtifactActionLog install(@NonNull ComponentType type, @NonNull String tag, @NonNull String artifact,
                                          String targetDirectory, boolean simulate) {
    ComponentProgressTracker.Operation operation = progressTracker.start(type, PHASE_DOWNLOAD, simulate ? PHASE_SIMULATE : PHASE_EXTRACT);
    try {
      return install(type, tag, artifact, targetDirectory, simulate, operation);
    }
    finally {
      progressTracker.finish(type, operation);
    }
  }

  /**
   * @param emulator the created emulator, null if the installation failed
   */
  public record VpxEmulatorInstallation(@NonNull ReleaseArtifactActionLog log, @Nullable GameEmulator emulator) {
  }

  /**
   * Installs a VPX release side by side: into its own folder, so that the given installation is not changed, and
   * creates an emulator for it.
   *
   * @param sourceDirectory the existing VPX installation, its emulator is the template of the new one
   * @param newFolder       the folder to install into, empty for a new folder next to the existing installation
   */
  @NonNull
  public VpxEmulatorInstallation installVpxEmulator(@NonNull String tag, @NonNull String artifact, @NonNull String sourceDirectory,
                                                    @Nullable String newFolder) {
    String version = getRequiredMinorVersion(tag);
    NewVpxFolder check = checkNewVpxFolder(tag, sourceDirectory, newFolder);
    if (check.getError() != null) {
      ReleaseArtifactActionLog log = new ReleaseArtifactActionLog(false, false);
      log.setStatus(switch (check.getError()) {
        case INVALID -> "The folder \"" + check.getFolder() + "\" is invalid.";
        case NOT_EMPTY -> "The folder \"" + check.getFolder() + "\" is not empty.";
        case INSIDE_INSTALLATION -> "The folder \"" + check.getFolder() + "\" belongs to an existing VPX emulator.";
      });
      return new VpxEmulatorInstallation(log, null);
    }

    File sourceFolder = new File(sourceDirectory).getAbsoluteFile();
    File targetFolder = new File(check.getFolder());
    boolean existed = targetFolder.exists();
    LOG.info("Installing VPX {} as new emulator into {}", tag, targetFolder.getAbsolutePath());

    boolean installed = false;
    try {
      ReleaseArtifactActionLog log = install(ComponentType.vpinball, tag, artifact, targetFolder.getAbsolutePath(), false);
      if (log.getStatus() != null) {
        return new VpxEmulatorInstallation(log, null);
      }
      File exe = EmulatorVersion.findVpxExe(targetFolder);
      if (exe == null) {
        log.setStatus("The artifact \"" + artifact + "\" contains no VPX executable, no emulator was created.");
        return new VpxEmulatorInstallation(log, null);
      }

      // the files are complete from here on, so they are kept if only the emulator can't be created
      installed = true;
      try {
        GameEmulator emulator = emulatorService.createVpxEmulator(version, exe, sourceFolder);
        log.log("Created emulator \"" + emulator.getName() + "\" for \"" + targetFolder.getAbsolutePath() + "\"");
        return new VpxEmulatorInstallation(log, emulator);
      }
      catch (Exception e) {
        LOG.error("Failed to create the emulator for {}: {}", targetFolder.getAbsolutePath(), e.getMessage(), e);
        log.setStatus("VPX was installed into \"" + targetFolder.getAbsolutePath() + "\", but the emulator could not be created: " + e.getMessage());
        return new VpxEmulatorInstallation(log, null);
      }
    }
    finally {
      if (!installed) {
        deleteFailedInstallation(targetFolder, existed);
      }
    }
  }

  @NonNull
  private static String getRequiredMinorVersion(@NonNull String tag) {
    String version = VpxVersions.getMinorVersion(tag);
    if (version == null) {
      throw new UnsupportedOperationException("The VPX version of the release \"" + tag + "\" is unknown.");
    }
    return version;
  }

  /**
   * Checks if a VPX release can be installed side by side into the given folder.
   *
   * @param newFolder empty for the default folder next to the existing installation
   */
  @NonNull
  public NewVpxFolder checkNewVpxFolder(@NonNull String tag, @NonNull String sourceDirectory, @Nullable String newFolder) {
    String version = getRequiredMinorVersion(tag);
    File sourceFolder = new File(sourceDirectory).getAbsoluteFile();
    NewVpxFolder result = new NewVpxFolder();
    if (StringUtils.isBlank(newFolder)) {
      result.setFolder(resolveNewVpxFolder(sourceFolder, version).getAbsolutePath());
    }
    else {
      result.setFolder(newFolder.trim());
    }

    Path path;
    try {
      path = Path.of(result.getFolder());
    }
    catch (InvalidPathException e) {
      result.setError(NewVpxFolder.Error.INVALID);
      return result;
    }
    if (!path.isAbsolute()) {
      result.setError(NewVpxFolder.Error.INVALID);
      return result;
    }
    path = path.normalize();
    result.setFolder(path.toString());

    File folder = path.toFile();
    File existing = folder;
    while (existing != null && !existing.exists()) {
      existing = existing.getParentFile();
    }
    if (existing == null || !existing.isDirectory()) {
      result.setError(NewVpxFolder.Error.INVALID);
    }
    else if (isInsideVpxInstallation(path, sourceFolder)) {
      result.setError(NewVpxFolder.Error.INSIDE_INSTALLATION);
    }
    else if (folder.exists() && !isEmptyFolder(folder)) {
      result.setError(NewVpxFolder.Error.NOT_EMPTY);
      result.setSuggestion(resolveUnusedVpxFolder(folder, version).getAbsolutePath());
    }
    return result;
  }

  private boolean isInsideVpxInstallation(@NonNull Path path, @NonNull File sourceFolder) {
    List<File> installations = new ArrayList<>();
    installations.add(sourceFolder);
    // invalid emulators too: the new emulator could not be told apart from one with the same folder
    emulatorService.getGameEmulators().stream()
        .filter(e -> e.isVpxEmulator() && !StringUtils.isEmpty(e.getInstallationDirectory()))
        .forEach(e -> installations.add(e.getInstallationFolder()));
    return installations.stream()
        .map(f -> f.getAbsoluteFile().toPath().normalize())
        // an installation in the root of a drive would block the whole drive
        .anyMatch(p -> p.getParent() != null ? path.startsWith(p) : path.equals(p));
  }

  /**
   * An unused folder next to the given installation, e.g. "VisualPinball109". Existing files are never overwritten.
   */
  @NonNull
  static File resolveNewVpxFolder(@NonNull File sourceFolder, @NonNull String version) {
    File parent = sourceFolder.getParentFile() != null ? sourceFolder.getParentFile() : sourceFolder;
    return resolveUnusedVpxFolder(parent, version);
  }

  @NonNull
  private static File resolveUnusedVpxFolder(@NonNull File parent, @NonNull String version) {
    String name = "VisualPinball" + version.replace(".", "");
    File folder = new File(parent, name);
    for (int i = 2; folder.exists() && !isEmptyFolder(folder); i++) {
      folder = new File(parent, name + "_" + i);
    }
    return folder;
  }

  private static boolean isEmptyFolder(@NonNull File folder) {
    String[] files = folder.list();
    return files != null && files.length == 0;
  }

  /**
   * Only called for a folder that did not exist or was empty before the installation.
   */
  private static void deleteFailedInstallation(@NonNull File folder, boolean existed) {
    if (!folder.exists()) {
      return;
    }
    try {
      if (existed) {
        FileUtils.cleanDirectory(folder);
      }
      else {
        FileUtils.deleteDirectory(folder);
      }
    }
    catch (IOException e) {
      LOG.warn("Failed to delete the incomplete installation {}: {}", folder.getAbsolutePath(), e.getMessage());
    }
  }

  @NonNull
  private ReleaseArtifactActionLog install(@NonNull ComponentType type, @NonNull String tag, @NonNull String artifact,
                                           String targetDirectory, boolean simulate, ComponentProgressTracker.Operation operation) {
    if (!type.isEnabled(Features)) {
      LOG.warn("The installation of {} was refused, it is not supported on this system.", type);
      ReleaseArtifactActionLog log = new ReleaseArtifactActionLog(simulate, false, operation);
      log.setStatus(ServerMessages.msg("component.error.not_supported", type));
      return log;
    }

    Component component = getComponent(type);
    List<GithubRelease> githubReleases = getCached(component);
    Optional<GithubRelease> first = githubReleases.stream().filter(g -> g.getTag().equals(tag)).findFirst();
    if (first.isEmpty()) {
      throw new UnsupportedOperationException(type + " release for tag \"" + tag + "\" not found.");
    }

    GithubRelease githubRelease = first.get();
    if (!loadDetails(githubRelease)) {
      throw new UnsupportedOperationException(type + " release artifacts of \"" + tag + "\" could not be loaded from GitHub.");
    }
    ReleaseArtifact releaseArtifact = githubRelease.getArtifacts().stream().filter(a -> a.getName().equals(artifact)).findFirst().orElse(null);
    if (releaseArtifact == null) {
      throw new UnsupportedOperationException(type + " release artifact \"" + artifact + "\" not found for " + tag + ".");
    }

    ComponentFacade componentFacade = getComponentFacade(type);
    File targetFolder = new File(targetDirectory);
    File extractionFolder = componentFacade.getExtractionFolder(targetFolder, artifact);
    ReleaseArtifact.ArchiveSupplier archive = archiveCache.supplier(type, githubRelease, releaseArtifact);
    if (simulate) {
      ReleaseArtifactActionLog log = releaseArtifact.simulateInstall(archive, operation, extractionFolder, componentFacade.getRootFolderInArchiveIndicators(), componentFacade.getExcludedFilenames(), componentFacade.getIncludedFilenames());
      if (log.getStatus() != null) {
        archiveCache.invalidate(type, githubRelease, releaseArtifact);
      }
      return log;
    }

    String blocker = componentFacade.getInstallBlocker(targetFolder);
    if (blocker != null) {
      ReleaseArtifactActionLog log = new ReleaseArtifactActionLog(false, false, operation);
      log.setStatus(blocker);
      return log;
    }

    // download before stopping running processes, so they are not stopped during the download
    ReleaseArtifactActionLog download = new ReleaseArtifactActionLog(false, false, operation);
    File archiveFile;
    try {
      archiveFile = archive.get(download);
    }
    catch (Exception e) {
      LOG.error("Failed to download {} for {}: {}", artifact, type, e.getMessage(), e);
      if (download.getStatus() == null) {
        download.setStatus(e.getMessage());
      }
      return download;
    }

    // the download may have taken minutes
    blocker = componentFacade.getInstallBlocker(targetFolder);
    if (blocker != null) {
      download.setStatus(blocker);
      return download;
    }

    // DOFLinx uses the backglass server, so it must not run while the files are replaced
    boolean restartDOFLinx = type.equals(ComponentType.b2sbackglass) && dofLinxService.isValid() && dofLinxService.isRunning();
    if (restartDOFLinx) {
      dofLinxService.killDOFLinx();
    }

    componentFacade.preProcess(releaseArtifact, download);

    //we have a real installation from here on
    ReleaseArtifactActionLog install = releaseArtifact.install(log -> {
      log.getLogs().addAll(download.getLogs());
      return archiveFile;
    }, operation, extractionFolder, componentFacade.getRootFolderInArchiveIndicators(), componentFacade.getExcludedFilenames(), componentFacade.getIncludedFilenames());
    if (restartDOFLinx) {
      dofLinxService.startDOFLinx();
    }
    if (install.getStatus() == null) {
      // the component read above is outdated: this one has the changes caused by the new files, e.g. reset versions
      component = getComponent(type);
      //unzipping was successful, the version is only tracked for the component folder, not for other VPX emulators
      if (isEffectiveTargetFolder(type, targetFolder)) {
        component.setInstalledVersion(githubRelease.getTag());
        // the version belongs to the new variant, if the variant has been changed
        component.setVariant(componentFacade.getInstalledVariant());
        refreshLatestVersion(component);
        componentRepository.saveAndFlush(component);
      }
      if (type.equals(ComponentType.vpinball)) {
        emulatorService.refreshVpxVersions();
        refreshLatestVersion(component);
        componentRepository.saveAndFlush(component);
      }
      componentFacade.cleanUp(targetFolder, archiveFile, install);

      //execute optional post processing
      componentFacade.postProcess(releaseArtifact, install);
    }
    else {
      archiveCache.invalidate(type, githubRelease, releaseArtifact);
    }

    return install;
  }

  private void loadReleases(Component component) {
    try {
      ComponentFacade componentFacade = getComponentFacade(component.getType());
      String releasesUrl = componentFacade.getReleasesUrl();
      List<GithubRelease> githubReleases = componentFacade.loadReleases();
      if (componentFacade.getVariant() != null && !Objects.equals(releasesUrl, componentFacade.getReleasesUrl())) {
        LOG.info("The variant of {} has been changed while its releases were loaded, ignoring them.", component);
        return;
      }
      GithubRelease latest = getLatestRelease(component, resolveInstalledVersion(component), githubReleases);
      if (latest != null) {
        component.setLatestReleaseVersion(latest.getTag());
        // the latest release is the one usually installed, the others are loaded when they are selected
        loadDetails(latest);
      }
      componentRepository.saveAndFlush(component);
      this.releaseCache.put(component.getType(), githubReleases);
    }
    catch (UnknownHostException | ConnectException | SocketTimeoutException e) {
      LOG.warn("Failed to load releases for {}, GitHub is not reachable: {}", component, e.toString());
    }
    catch (IOException e) {
      LOG.error("Failed to initialize release for {}: {}", component, e.getMessage(), e);
    }
  }

  public boolean clearCache() {
    List<Component> all = componentRepository.findAll();
    for (Component component : all) {
      if (component.getType().isEnabled(Features)) {
        loadReleases(component);
      }
    }
    return true;
  }

  public List<GithubRelease> getCached(Component component) {
    if (this.releaseCache.containsKey(component.getType())) {
      List<GithubRelease> releases = this.releaseCache.get(component.getType());
      if (releases.isEmpty()) {
        loadReleases(component);
      }
    }
    else {
      loadReleases(component);
    }

    return this.releaseCache.getOrDefault(component.getType(), List.of());
  }

  public ComponentFacade getComponentFacade(ComponentType type) {
    return switch (type) {
      case vpinmame -> vPinMAMEComponent;
      case vpinball -> vpxComponent;
      case b2sbackglass -> backglassComponent;
      case flexdmd -> flexDMDComponent;
      case freezy -> freezyComponent;
      case serum -> serumComponent;
      case doflinx -> dofLinxComponent;
      case dof -> dofComponent;
      case vpmu -> vpmuComponent;
      case rom2altsound -> rom2AltSoundComponent;
      default -> throw new UnsupportedOperationException("Invalid component type " + type);
    };
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    // the types of a table created by an older version are limited to the ones it knew
    if (Arrays.stream(ComponentType.getValues()).anyMatch(type -> componentRepository.findByType(type).isEmpty())) {
      try (Connection connection = dataSource.getConnection()) {
        ComponentTableMigration.removeTypeCheck(connection);
      }
      catch (SQLException e) {
        LOG.error("Failed to migrate the Components table: {}", e.getMessage(), e);
      }
    }

    // also the disabled ones, so that they can be enabled again
    ComponentType[] values = ComponentType.getValues();
    for (ComponentType value : values) {
      this.releaseCache.put(value, new ArrayList<>());
      Optional<Component> byName = componentRepository.findByType(value);
      if (byName.isEmpty()) {
        Component component = new Component();
        component.setType(value);
        component.setInstalledVersion("?");
        try {
          componentRepository.saveAndFlush(component);
        }
        catch (RuntimeException e) {
          // the migration above failed, the server has to start anyway
          switch (value) {
            case vpmu -> Features.VPMU_ENABLED = false;
            case rom2altsound -> Features.ROM2ALTSOUND_ENABLED = false;
            default -> throw e;
          }
          LOG.error("Failed to create the component {}, it is disabled: {}", value, e.getMessage(), e);
        }
      }
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
