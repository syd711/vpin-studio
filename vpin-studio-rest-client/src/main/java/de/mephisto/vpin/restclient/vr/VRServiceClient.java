package de.mephisto.vpin.restclient.vr;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/*********************************************************************************************************************
 * VR
 ********************************************************************************************************************/
public class VRServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public VRServiceClient(VPinStudioClient client) {
    super(client);
  }

  /**
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public boolean toggleVR() {
    try {
      return getRestClient().get(API + "vr/toggle", Boolean.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Creates a profile with a copy of the files of the active one and activates it.
   *
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VRSettings createProfile(String name) {
    return profileRequest(() -> getRestClient().post(API + "vr/profiles", Map.of("name", name), VRSettings.class));
  }

  public VRSettings renameProfile(String id, String name) {
    return profileRequest(() -> getRestClient().put(API + "vr/profiles/" + id, Map.of("name", name), VRSettings.class));
  }

  /**
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VRSettings activateProfile(String id) {
    return profileRequest(() -> getRestClient().put(API + "vr/profiles/" + id + "/active", new HashMap<>(), VRSettings.class));
  }

  public VRSettings deleteProfile(String id) {
    return profileRequest(() -> getRestClient().post(API + "vr/profiles/" + id + "/delete", new HashMap<>(), VRSettings.class));
  }

  private VRSettings profileRequest(Supplier<VRSettings> request) {
    try {
      return request.get();
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
    finally {
      client.getPreferenceService().clearCache(PreferenceNames.VR_SETTINGS);
    }
  }

  /**
   * Makes the current config file of the emulator the VR version of the active profile.
   *
   * @param vpxIni true for the VPinballX.ini, false for the DMDDevice.ini
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public boolean useCurrentFile(int emulatorId, boolean vpxIni) {
    try {
      return getRestClient().put(API + "vr/files/" + emulatorId + "/current/" + (vpxIni ? "vpinballx" : "dmddevice"), new HashMap<>(), Boolean.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  public GameEmulatorScript getVrLaunchScript(int emulatorId) {
    return getRestClient().get(API + "vr/launchscript/" + emulatorId, GameEmulatorScript.class);
  }

  public VRFilesInfo getVRFiles(int emulatorId) {
    return getRestClient().get(API + "vr/files/" + emulatorId, VRFilesInfo.class);
  }

  public boolean createTableVRIni(int gameId) {
    return getRestClient().post(API + "vr/tableini/" + gameId, null, Boolean.class);
  }

  public boolean isTableVRIniActive(int gameId) {
    return getRestClient().get(API + "vr/tableini/" + gameId + "/active", Boolean.class);
  }

  public boolean toggleTableVRIni(int gameId) {
    return getRestClient().put(API + "vr/tableini/" + gameId + "/toggle", new HashMap<>(), Boolean.class);
  }

  public boolean deleteTableVRIni(int gameId) {
    return getRestClient().delete(API + "vr/tableini/" + gameId);
  }

  public GameEmulatorScript saveVrEmulatorLaunchScript(int emulatorId, GameEmulatorScript script) {
    try {
      return getRestClient().post(API + "vr/save/" + emulatorId, script, GameEmulatorScript.class);
    }
    catch (Exception e) {
      LOG.error("Failed to save GameEmulatorScript: {}", e.getMessage(), e);
      throw e;
    }
  }

  public boolean uploadFile(File file, int emulatorId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "vr/files/" + emulatorId;
      HttpEntity upload = createUpload(file, emulatorId, null, AssetType.INI, listener);
      ResponseEntity<Boolean> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, Boolean.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("VR file upload failed: {}", e.getMessage(), e);
      throw e;
    }
  }
}
