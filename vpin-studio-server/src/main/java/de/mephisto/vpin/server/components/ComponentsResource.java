package de.mephisto.vpin.server.components;

import de.mephisto.vpin.connectors.github.DiffEntry;
import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.ReleaseArtifactActionLog;
import de.mephisto.vpin.restclient.components.*;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxEmulatorUpdate;
import de.mephisto.vpin.server.components.facades.ComponentFacade;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.BackglassPluginInstaller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "components")
public class ComponentsResource {
  private final static Logger LOG = LoggerFactory.getLogger(ComponentsResource.class);

  @Autowired
  private ComponentService componentService;

  @Autowired
  private VpxPluginReplacementService vpxPluginReplacementService;

  @Autowired
  private BackglassPluginInstaller backglassPluginInstaller;

  @GetMapping
  public List<ComponentRepresentation> getComponents() {
    return componentService.getComponents().stream().map(c -> toComponentRepresentation(c)).collect(Collectors.toList());
  }

  @GetMapping("/{type}")
  public ComponentRepresentation getComponent(@PathVariable("type") ComponentType type) {
    return toComponentRepresentation(componentService.getComponent(type));
  }

  /**
   * The release with its artifacts, they are loaded from GitHub when the release is requested the first time.
   */
  @GetMapping("/release/{type}")
  public GithubReleaseRepresentation getRelease(@PathVariable("type") ComponentType type, @RequestParam("tag") String tag) {
    GithubRelease release = componentService.getReleaseDetails(type, tag);
    return release != null ? toReleaseRepresentation(release) : null;
  }

  @GetMapping("/progress/{type}")
  public ComponentProgressRepresentation getProgress(@PathVariable("type") ComponentType type) {
    return componentService.getProgress(type);
  }

  @GetMapping("/clearcache")
  public boolean clearCache() {
    return componentService.clearCache();
  }

  @PutMapping("/setversion/{type}/{version}")
  public boolean setVersion(@PathVariable("type") ComponentType type, @PathVariable("version") String version) {
    return componentService.setVersion(type, version);
  }

  @PutMapping("/ignoreversion/{type}/{version}")
  public boolean ignoreVersion(@PathVariable("type") ComponentType type, @PathVariable("version") String version) {
    return componentService.ignoreVersion(type, version);
  }

  @PutMapping("/resetignoredversions/{type}")
  public boolean resetIgnoredVersions(@PathVariable("type") ComponentType type) {
    return componentService.resetIgnoredVersions(type);
  }

  @PutMapping("/targetfolder/{type}")
  public boolean setTargetFolder(@PathVariable("type") ComponentType type, @RequestBody Map<String, String> body) {
    return componentService.setTargetFolder(type, body.get("targetFolder"));
  }

  @PutMapping("/variant/{type}/{variant}")
  public boolean setVariant(@PathVariable("type") ComponentType type, @PathVariable("variant") B2SServerVariant variant) {
    return componentService.setVariant(type, variant);
  }

  @PostMapping("/check/{refresh}")
  public ComponentActionLogRepresentation check(@RequestBody ComponentInstallation installation,
                                                @PathVariable("refresh") boolean refresh) {
    if (refresh && installation.getComponent() == ComponentType.vpinball) {
      backglassPluginInstaller.clearReleaseCache();
    }
    ReleaseArtifactActionLog log = componentService.check(installation.getComponent(), installation.getReleaseTag(),
        installation.getArtifactName(), installation.getTargetFolder(), refresh);
    return toActionLog(log);
  }

  @PostMapping("/install")
  public ComponentActionLogRepresentation install(@RequestBody ComponentInstallation installation) {
    boolean installed = componentService.getComponentFacade(installation.getComponent()).isInstalled();
    ReleaseArtifactActionLog log = componentService.install(installation.getComponent(), installation.getReleaseTag(), 
        installation.getArtifactName(), installation.getTargetFolder(), false);
    if (installation.getComponent() == ComponentType.vpmu && log.getStatus() == null) {
      // the emulators have their own copy of the plugin
      backglassPluginInstaller.updateVpmuPlugins(!installed).forEach(log::log);
    }
    return toActionLog(log);
  }

  @PostMapping("/install/vpxemulator/folder")
  public NewVpxFolder checkNewVpxFolder(@RequestBody ComponentInstallation installation) {
    return componentService.checkNewVpxFolder(installation.getReleaseTag(), installation.getTargetFolder(), installation.getNewEmulatorFolder());
  }

  /**
   * Installs the VPX release into the new emulator folder, by default one next to the given target folder, and creates
   * an emulator for it.
   */
  @PostMapping("/install/vpxemulator")
  public ComponentActionLogRepresentation installVpxEmulator(@RequestBody ComponentInstallation installation) {
    ComponentService.VpxEmulatorInstallation result = componentService.installVpxEmulator(installation.getReleaseTag(),
        installation.getArtifactName(), installation.getTargetFolder(), installation.getNewEmulatorFolder());
    ComponentActionLogRepresentation representation = toActionLog(result.log());
    GameEmulator emulator = result.emulator();
    if (emulator != null) {
      GameEmulatorRepresentation emulatorRepresentation = new GameEmulatorRepresentation();
      emulatorRepresentation.setId(emulator.getId());
      emulatorRepresentation.setType(emulator.getType());
      emulatorRepresentation.setName(emulator.getName());
      emulatorRepresentation.setInstallationDirectory(emulator.getInstallationDirectory());
      emulatorRepresentation.setEmulatorVersion(emulator.getEmulatorVersion());
      emulatorRepresentation.setVpxBuild(emulator.getVpxBuild());
      representation.setEmulator(emulatorRepresentation);
    }
    return representation;
  }

  @PostMapping("/simulate")
  public ComponentActionLogRepresentation simulate(@RequestBody ComponentInstallation installation) {
    ReleaseArtifactActionLog log = componentService.install(installation.getComponent(), installation.getReleaseTag(), 
        installation.getArtifactName(), installation.getTargetFolder(), true);
    return toActionLog(log);
  }

  private static GithubReleaseRepresentation toReleaseRepresentation(GithubRelease release) {
    GithubReleaseRepresentation rep = new GithubReleaseRepresentation();
    rep.setName(release.getName());
    rep.setReleaseNotes(release.getReleaseNotes());
    rep.setTag(release.getTag());
    rep.setPreRelease(release.isPreRelease());
    rep.setReleasesUrl(release.getReleasesUrl());
    rep.setUrl(release.getUrl());
    rep.setDetailsLoaded(release.isDetailsLoaded());
    rep.setArtifacts(release.getArtifacts().stream().map(artifact -> artifact.getName()).collect(Collectors.toList()));
    return rep;
  }

  private ComponentRepresentation toComponentRepresentation(Component component) {
    ComponentType componentType = component.getType();

    // first, it may load the releases
    List<VpxEmulatorUpdate> emulatorUpdates = List.of();
    if (componentType == ComponentType.vpinball) {
      try {
        emulatorUpdates = componentService.getEmulatorUpdates();
        component = componentService.getComponent(componentType);
      }
      catch (Exception e) {
        LOG.error("Failed to check the VPX emulators for updates: {}", e.getMessage(), e);
      }
    }

    ComponentFacade componentFacade = componentService.getComponentFacade(componentType);
    List<GithubRelease> releases = componentService.getReleases(componentType);

    List<GithubReleaseRepresentation> artifacts = new ArrayList<>();
    for (GithubRelease release : releases) {
      GithubReleaseRepresentation releaseRepresentation = toReleaseRepresentation(release);
      releaseRepresentation.setIgnored(component.isVersionIgnored(release.getTag()));
      artifacts.add(releaseRepresentation);
    }

    ComponentRepresentation representation = new ComponentRepresentation();
    representation.setReleases(artifacts);
    representation.setEmulatorUpdates(emulatorUpdates);
    representation.setUrl(componentFacade.getReleasesUrl());
    representation.setType(componentType);
    representation.setInstalledVersion(component.getInstalledVersion());
    representation.setLatestReleaseVersion(component.getLatestReleaseVersion());
    representation.setLastCheck(component.getLastCheck() != null ? OffsetDateTime.ofInstant(component.getLastCheck(), ZoneId.systemDefault()) : null);
    representation.setExclusions(componentFacade.getExcludedFilenames());
    representation.setInstalled(componentFacade.isInstalled());

    representation.setVariant(componentFacade.getVariant());
    representation.setInstalledVariant(componentFacade.getInstalledVariant());
    representation.setReplacedByVpxPlugin(vpxPluginReplacementService.isReplaced(componentType, representation.getInstalledVariant()));
    representation.setInstalledFileVersion(componentFacade.getInstalledFileVersion());
    representation.setInstalledVersionDetected(componentFacade.getInstalledReleaseTag() != null);
    representation.setDifferingVersion32Bit(componentFacade.getDifferingReleaseTag32Bit());

    representation.setTargetFolderOverride(component.getTargetFolder());

    try {
      representation.setLastModified(componentFacade.getModificationDate());
      File targetFolder = componentService.getEffectiveTargetFolder(componentType);
      if (targetFolder != null) {
        representation.setTargetFolder(targetFolder.getAbsolutePath());
      }
      else {
        LOG.warn("No target folder resolved for {}", component);
      }
    }
    catch (Exception e) {
      LOG.error("Error returning component data for {}: {}", component, e.getMessage(), e);
    }

    if (componentType == ComponentType.vpinball) {
      try {
        representation.setPluginUpdates(backglassPluginInstaller.getUpdates());
        representation.setPluginUpdateErrors(backglassPluginInstaller.getUpdateErrors());
      }
      catch (Exception e) {
        LOG.error("Failed to check the VPX plugins for updates: {}", e.getMessage(), e);
      }
    }
    return representation;
  }

  private ComponentActionLogRepresentation toActionLog(ReleaseArtifactActionLog log) {
    ComponentActionLogRepresentation representation = new ComponentActionLogRepresentation();
    representation.setLogsSummary(log.toLogString());
    representation.setStatus(log.getStatus());
    representation.setSimulated(log.isSimulated());
    representation.setDiff(log.isDiff());
    representation.setDiffSummary(log.toDiffString());
    representation.setSummary(log.getSummary());
    representation.setDiffering(log.isDiffering());
    for (DiffEntry diffEntry : log.getDiffEntries()) {
      ComponentDiffEntryRepresentation entry = new ComponentDiffEntryRepresentation();
      entry.setFile(diffEntry.getFile());
      entry.setState(diffEntry.getState().name());
      entry.setInstalledSize(diffEntry.getSourceSize());
      entry.setReleaseSize(diffEntry.getTargetSize());
      representation.getDiffEntries().add(entry);
    }
    return representation;
  }
}
