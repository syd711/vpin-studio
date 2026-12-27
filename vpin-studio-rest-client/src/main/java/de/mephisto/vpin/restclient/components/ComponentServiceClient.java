package de.mephisto.vpin.restclient.components;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/*********************************************************************************************************************
 * Components
 ********************************************************************************************************************/
public class ComponentServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public ComponentServiceClient(VPinStudioClient client) {
    super(client);
  }

  public ComponentRepresentation getComponent(ComponentType type) {
    return getRestClient().get(API + "components/" + type.name(), ComponentRepresentation.class);
  }

  /**
   * The release with its artifacts, the server loads them from GitHub if not done yet. Null for an unknown tag.
   */
  public GithubReleaseRepresentation getRelease(ComponentType type, String tag) {
    return getRestClient().get(API + "components/release/" + type.name() + "?tag=" + URLEncoder.encode(tag, StandardCharsets.UTF_8), GithubReleaseRepresentation.class);
  }

  public List<ComponentRepresentation> getComponents() {
    return Arrays.asList(getRestClient().get(API + "components", ComponentRepresentation[].class));
  }

  public boolean setVersion(ComponentType type, String version) throws Exception {
    return getRestClient().put(API + "components/setversion/" + type.name() + "/" + version, new HashMap<>(), Boolean.class);
  }

  public boolean ignoreVersion(ComponentType type, String version) throws Exception {
    return getRestClient().put(API + "components/ignoreversion/" + type.name() + "/" + version, new HashMap<>(), Boolean.class);
  }

  /**
   * Offers all ignored versions as update again.
   */
  public boolean resetIgnoredVersions(ComponentType type) throws Exception {
    return getRestClient().put(API + "components/resetignoredversions/" + type.name(), new HashMap<>(), Boolean.class);
  }

  public boolean setTargetFolder(ComponentType type, String targetFolder) throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("targetFolder", targetFolder);
    return getRestClient().put(API + "components/targetfolder/" + type.name(), body, Boolean.class);
  }

  /**
   * Selects the B2S server variant whose releases are offered. The releases have to be fetched afterwards.
   */
  public boolean setVariant(ComponentType type, B2SServerVariant variant) throws Exception {
    return getRestClient().put(API + "components/variant/" + type.name() + "/" + variant.name(), new HashMap<>(), Boolean.class);
  }

  public ComponentActionLogRepresentation install(ComponentInstallation installation) throws Exception {
    try {
      return getRestClient().post(API + "components/install", installation, ComponentActionLogRepresentation.class);
    } catch (Exception e) {
      LOG.error("Failed execute update installation: " + e.getMessage(), e);
      throw new Exception("Installation failed");
    }
  }

  /**
   * Checks the new emulator folder of a side by side VPX installation, the default folder is returned if none is set.
   */
  public NewVpxFolder checkNewVpxFolder(ComponentInstallation installation) {
    return getRestClient().post(API + "components/install/vpxemulator/folder", installation, NewVpxFolder.class);
  }

  /**
   * Installs the VPX release into the new emulator folder, by default one next to the target folder, and creates an emulator for it.
   * The installation in the target folder is not changed.
   */
  public ComponentActionLogRepresentation installVpxEmulator(ComponentInstallation installation) throws Exception {
    try {
      return getRestClient().post(API + "components/install/vpxemulator", installation, ComponentActionLogRepresentation.class);
    } catch (Exception e) {
      LOG.error("Failed to install a new VPX emulator: " + e.getMessage(), e);
      throw new Exception("Installation failed");
    }
  }

  /**
   * Compares the release artifact with the installation, a target folder "-any-" only checks for new releases.
   *
   * @param refresh reloads the release information from GitHub first
   */
  public ComponentActionLogRepresentation check(ComponentInstallation installation, boolean refresh) throws Exception {
    try {
      return getRestClient().post(API + "components/check/" + refresh, installation, ComponentActionLogRepresentation.class);
    } catch (Exception e) {
      LOG.error("Failed execute update diff: " + e.getMessage(), e);
      throw new Exception("Diff failed");
    }
  }

  public ComponentActionLogRepresentation simulate(ComponentInstallation installation) throws Exception {
    try {
      return getRestClient().post(API + "components/simulate", installation, ComponentActionLogRepresentation.class);
    } catch (Exception e) {
      LOG.error("Failed execute update installation: " + e.getMessage(), e);
      throw new Exception("Installation failed");
    }
  }

  /**
   * The progress of the running check, simulation or installation of the given component.
   */
  public ComponentProgressRepresentation getProgress(ComponentType type) {
    return getRestClient().get(API + "components/progress/" + type.name(), ComponentProgressRepresentation.class);
  }

  public boolean clearCache() {
    return getRestClient().get(API + "components/clearcache", Boolean.class);
  }
}
