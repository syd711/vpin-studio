package de.mephisto.vpin.restclient.system;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.restclient.RestClient;
import de.mephisto.vpin.restclient.backups.StudioBackupDescriptor;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/*********************************************************************************************************************
 * System
 ********************************************************************************************************************/
public class SystemServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public SystemServiceClient(VPinStudioClient client) {
    super(client);
  }

  private final static ObjectMapper objectMapper;

  static {
    objectMapper = JsonMapper.builder()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
        .build();
  }

  public String backupSystem() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.postForObject(getRestClient().getBaseUrl() + API + "system/backup/create", new HashMap<>(), String.class);
  }

  public boolean restoreSystemBackup(@NonNull File file, @NonNull StudioBackupDescriptor backupDescriptor) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "system/backup/restore";
      HttpEntity upload = createUpload(file, -1, null, null, null);
      LinkedMultiValueMap<String, Object> map = (LinkedMultiValueMap<String, Object>) upload.getBody();

      String backupDescriptorJson = objectMapper.writeValueAsString(backupDescriptor);
      map.add("backupDescriptor", backupDescriptorJson);
      new RestTemplate().exchange(url, HttpMethod.POST, upload, Boolean.class);
      finalizeUpload(upload);
      return true;
    }
    catch (Exception e) {
      LOG.error("Backup upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  public OffsetDateTime getStartupTime() {
    return getRestClient().get(API + "system/startupTime", OffsetDateTime.class);
  }

  public String logs() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/logs", String.class);
  }

  /**
   * Development switch (-Dstudio.forceRemote=true): the client behaves as if the server runs on another machine,
   * see the run configuration "Studio (Remote)".
   */
  private static final boolean FORCE_REMOTE = Boolean.getBoolean("studio.forceRemote");

  /**
   * the base url the local check below was made for and its result, the check may need a name lookup
   */
  private volatile String localCheckedUrl;
  private volatile boolean local;

  /**
   * @return true if the server runs on this machine. This includes connections through one of the machine's own
   * network addresses (e.g. a client on the cabinet connected via 192.168.x.y), not only localhost.
   */
  public boolean isLocal() {
    if (FORCE_REMOTE) {
      return false;
    }
    String url = getRestClient().getBaseUrl();
    if (!url.equals(localCheckedUrl)) {
      local = isLocalUrl(url);
      localCheckedUrl = url;
    }
    return local;
  }

  static boolean isLocalUrl(String url) {
    if (url.contains("localhost") || url.contains("127.0.0.1")) {
      return true;
    }
    try {
      String host = URI.create(url).getHost();
      if (host == null) {
        return false;
      }
      InetAddress address = InetAddress.getByName(host);
      return address.isLoopbackAddress() || address.isAnyLocalAddress() || NetworkInterface.getByInetAddress(address) != null;
    }
    catch (Exception e) {
      LOG.info("Could not check whether {} is a local address: {}", url, e.getMessage());
      return false;
    }
  }

  public void shutdown() {
    final RestTemplate restTemplate = new RestTemplate();
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/shutdown", Boolean.class);
  }

  public void restart() {
    final RestTemplate restTemplate = new RestTemplate();
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/restart", Boolean.class);
  }

  public void mute(boolean mute) {
    final RestTemplate restTemplate = new RestTemplate();
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/mute/" + (mute ? "1" : "0"), Boolean.class);
  }

  public boolean isMuted() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/muted", Boolean.class);
  }

  public void systemShutdown() {
    final RestTemplate restTemplate = new RestTemplate();
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/systemshutdown", Boolean.class);
  }

  public void startServerUpdate(String version) {
    final RestTemplate restTemplate = new RestTemplate();
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/update/" + version + "/download/start", Boolean.class);
  }

  public int getServerUpdateProgress() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/update/download/status", Integer.class);
  }

  public boolean installServerUpdate() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/update/install", Boolean.class);
  }

  /**
   * The Java runtime of the server, compared against the latest release's runtime manifest.
   */
  public RuntimeInfo getRuntimeInfo(boolean reload) {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/runtime?reload=" + reload, RuntimeInfo.class);
  }

  public boolean startRuntimeUpdate() {
    final RestTemplate restTemplate = new RestTemplate();
    return Boolean.TRUE.equals(restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/runtime/download/start", Boolean.class));
  }

  public RuntimeUpdateStatus getRuntimeUpdateStatus() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/runtime/download/status", RuntimeUpdateStatus.class);
  }

  public boolean installRuntimeUpdate() {
    final RestTemplate restTemplate = new RestTemplate();
    return Boolean.TRUE.equals(restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/runtime/install", Boolean.class));
  }

  public int getRemoteClientProgress() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/clientupdate/download/status", Integer.class);
  }

  public void startRemoteClientUpdate(String version) {
    final RestTemplate restTemplate = new RestTemplate();
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/clientupdate/" + version + "/download/start", Boolean.class);
  }

  public boolean installRemoteClientUpdate() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/clientupdate/install", Boolean.class);
  }

  public String getVersion() {
    try {
      final RestTemplate restTemplate = RestClient.createTimeoutBasedTemplate(3000);
      return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/version", String.class);
    } catch (Exception e) {
      LOG.info("Get version failed for {} ({})", getRestClient().getBaseUrl(), e.getMessage());
    }
    return null;
  }

  public FeaturesInfo getFeatures() {
    return getRestClient().get(API + "system/features", FeaturesInfo.class);
  }

  public SystemId getSystemId() {
    try {
      return getRestClient().getCached(API + "system", SystemId.class);
    } catch (Exception e) {
      // legacy system, no system id available so build a dummy one
      SystemId id = new SystemId();
      id.setVersion(getVersion());
      id.setSystemName("-need upgrade-");
      return id;
    }
  }

  public SystemSummary getSystemSummary() {
    return getSystemSummary(false);
  }

  public SystemSummary getSystemSummary(boolean reloadData) {
    return getRestClient().getCached(API + "system/info", SystemSummary.class, reloadData);
  }

  public MonitorInfo getScreenInfo(int screenId) {
    if (screenId == -1) {
      return getSystemSummary().getPrimaryMonitor();
    }
    else {
      return getSystemSummary().getMonitorInfo(screenId);
    }
  }

  public ScoringDB getScoringDatabase() {
    return getRestClient().getCached(API + "system/scoringdb", ScoringDB.class);
  }

  public NVRamsInfo resetNvRams() {
    return getRestClient().get(API + "system/resetnvrams", NVRamsInfo.class);
  }

  public List<String> getNvRamIndex() {
    return Arrays.asList(getRestClient().get(API + "system/nvramindex", String[].class));
  }

  public boolean resetNvRam(String name) {
    return getRestClient().get(API + "system/resetnvram/" + name, Boolean.class);
  }

  public void setMaintenanceMode(boolean maintenanceMode) {
    final RestTemplate restTemplate = new RestTemplate();
    String url = getRestClient().getBaseUrl() + API + "system/maintenance/" + maintenanceMode;
    LOG.info("HTTP GET " + url);
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/maintenance/" + maintenanceMode, Boolean.class);
  }

  public SystemData getSystemData(String filename) {
    try {
      SystemData data = new SystemData();
      data.setPath(filename);
      return getRestClient().post(API + "system/text", data, SystemData.class);
    } catch (Exception e) {
      LOG.error("Failed to read system file: " + e.getMessage(), e);
    }
    return null;
  }

  public void clearCache() {
    getRestClient().clearCache(API + "system/info");
  }

  /**
   * Shows the overlay on the cabinet for the given number of seconds.
   *
   * @return false if the server has no overlay, e.g. because it runs headless
   */
  public boolean testOverlay(int seconds) {
    Boolean result = getRestClient().get(API + "system/overlay/test/" + seconds, Boolean.class);
    return result != null && result;
  }

  public void testPauseMenu(GameRepresentation game, Integer value) {
    final RestTemplate restTemplate = new RestTemplate();
    restTemplate.getForObject(getRestClient().getBaseUrl() + API + "system/pausemenu/test/" + game.getId() + "/" + value, Boolean.class);
  }
}
