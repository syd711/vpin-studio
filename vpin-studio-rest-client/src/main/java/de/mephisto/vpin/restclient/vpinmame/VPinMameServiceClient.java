package de.mephisto.vpin.restclient.vpinmame;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/*********************************************************************************************************************
 * Mame
 ********************************************************************************************************************/
public class VPinMameServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public VPinMameServiceClient(VPinStudioClient client) {
    super(client);
  }

  public VPinMameOptions getOptions(String name) {
    return getRestClient().get(API + "mame/options/" + name, VPinMameOptions.class);
  }

  public PinMamePluginInfo getPluginInfo(int gameId) {
    return getRestClient().get(API + "mame/plugin/" + gameId, PinMamePluginInfo.class);
  }

  /**
   * @return the names of the other tables that use the same ROM file
   */
  public List<String> getRomFileUsages(int gameId) {
    return Arrays.asList(getRestClient().get(API + "mame/rom/usages/" + gameId, String[].class));
  }

  /**
   * Deletes the ROM file of the table, throws an exception if it could not be deleted.
   */
  public void deleteRomFile(int gameId) {
    getRestClient().delete(API + "mame/rom/" + gameId);
  }

  /**
   * @return the names of the other tables that use the same ROM alias
   */
  public List<String> getAliasUsages(int gameId) {
    return Arrays.asList(getRestClient().get(API + "mame/alias/usages/" + gameId, String[].class));
  }

  /**
   * Removes the ROM alias of the table from the alias files, throws an exception if it could not be removed.
   */
  public void deleteAlias(int gameId) {
    getRestClient().delete(API + "mame/alias/" + gameId);
  }

  /**
   * Searches the missing files of the ROM of the table in the other ROM folders and copies them.
   */
  public RomRepairResult repairRom(int gameId) {
    return getRestClient().post(API + "mame/rom/repair/" + gameId, new HashMap<>(), RomRepairResult.class);
  }

  /**
   * Sets the PinSound mode of the ROM of the table back to the standard sound mode.
   */
  public void resetSoundMode(int gameId) {
    getRestClient().delete(API + "mame/soundmode/" + gameId);
  }

  public File getDmdDeviceIni() {
    return getDmdDeviceIni(0);
  }

  /**
   * @param emulatorId the emulator whose file is used, 0 for the one of the shared VPinMAME folder
   */
  public File getDmdDeviceIni(int emulatorId) {
    return getRestClient().get(API + "mame/dmddevice.ini?emulatorId=" + emulatorId, File.class);
  }

  public boolean runSetup() {
    return getRestClient().get(API + "mame/setup", Boolean.class);
  }

  public boolean runFlexSetup() {
    return getRestClient().get(API + "mame/flexsetup", Boolean.class);
  }

  public boolean clearCache() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "mame/clearcache", Boolean.class);
  }

  public boolean clearCacheFor(@Nullable String rom) {
    if (!StringUtils.isEmpty(rom)) {
      final RestTemplate restTemplate = new RestTemplate();
      return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "mame/clearcachefor/" + rom, Boolean.class);
    }
    return false;
  }

  /**
   * @param gameId the table to install into, required for emulators that keep these files next to each table, else -1
   */
  public UploadDescriptor uploadRom(int emuId, int gameId, File file, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "mame/upload/rom/" + emuId;
      LinkedMultiValueMap<String, Object> map = new LinkedMultiValueMap<>();
      map.add("emuId", emuId);
      HttpEntity<MultiValueMap<String, Object>> upload = createUpload(map, file, gameId, null, AssetType.TABLE, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Rom upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * @param gameId the table to install into, required for emulators that keep these files next to each table, else -1
   */
  public UploadDescriptor uploadCfg(int emuId, int gameId, File file, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "mame/upload/cfg/" + emuId;
      LinkedMultiValueMap<String, Object> map = new LinkedMultiValueMap<>();
      map.add("emuId", emuId);
      HttpEntity<MultiValueMap<String, Object>> upload = createUpload(map, file, gameId, null, AssetType.CFG, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Rom upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * @param gameId the table to install into, required for emulators that keep these files next to each table, else -1
   */
  public UploadDescriptor uploadNvRam(int emuId, int gameId, File file, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "mame/upload/nvram/" + emuId;
      LinkedMultiValueMap<String, Object> map = new LinkedMultiValueMap<>();
      map.add("emuId", emuId);
      HttpEntity<MultiValueMap<String, Object>> upload = createUpload(map, file, gameId, null, AssetType.NV, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Rom upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  public Boolean deleteSettings(@NonNull String rom) {
    return getRestClient().delete(API + "mame/options/" + rom);
  }

  public VPinMameOptions saveOptions(VPinMameOptions options) throws Exception {
    return getRestClient().post(API + "mame/options", options, VPinMameOptions.class);
  }
}
