package de.mephisto.vpin.restclient.altsound;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.system.FileInfo;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/*********************************************************************************************************************
 * Alt Sound
 ********************************************************************************************************************/
public class AltSoundServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public AltSoundServiceClient(VPinStudioClient client) {
    super(client);
  }

  public AltSound saveAltSound(int gameId, AltSound altSound) throws Exception {
    return getRestClient().post(API + "altsound/save/" + gameId, altSound, AltSound.class);
  }

  public AltSound getAltSound(int gameId) {
    return getRestClient().get(API + "altsound/" + gameId, AltSound.class);
  }

  public FileInfo getAltSoundFolderInfo(int gameId) {
    return getRestClient().get(API + "altsound/" + gameId + "/fileinfo", FileInfo.class);
  }

  public boolean restoreAltSound(int gameId) {
    return getRestClient().get(API + "altsound/restore/" + gameId, Boolean.class);
  }

  public boolean clearCache() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "altsound/clearcache", Boolean.class);
  }

  public boolean delete(int gameId) {
    return getRestClient().delete(API + "altsound/" + gameId);
  }

  public UploadDescriptor uploadAltSound(File file, int emulatorId, int gameId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "altsound/upload";
      HttpEntity upload = createUpload(file, emulatorId, null, AssetType.ALT_SOUND, listener);
      LinkedMultiValueMap<String, Object> map = (LinkedMultiValueMap<String, Object>) upload.getBody();
      map.add("gameId", gameId);
      ResponseEntity<UploadDescriptor> exchange = new RestTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    } catch (Exception e) {
      LOG.error("ALT sound upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * Renames an audio file of the ALT sound package, the CSV entries referencing it are updated by the server.
   */
  public boolean renameAudioFile(int gameId, String filename, String newFilename) throws Exception {
    return getRestClient().post(API + "altsound/rename/" + gameId, Map.of("filename", filename, "newFilename", newFilename), Boolean.class);
  }

  /**
   * Removes the lines of the CSV file that VPX can not read, the original file is kept as .bak file.
   */
  public JobDescriptor removeInvalidRows(int gameId) {
    return getRestClient().post(API + "altsound/" + gameId + "/removeinvalidrows", Map.of(), JobDescriptor.class);
  }

  /**
   * @param filename the filename as stored in the ALT sound csv, relative to the ALT sound folder
   */
  public String getAudioUrl(int gameId, String filename) {
    return getRestClient().getBaseUrl() + API + "altsound/stream/" + gameId + "?file=" + URLEncoder.encode(filename, StandardCharsets.UTF_8);
  }

  //------------------------------------------------- rom2altsound

  public boolean isRom2AltSoundAvailable() {
    return getRestClient().get(API + "rom2altsound/available", Boolean.class);
  }

  public Rom2AltSoundVersion getRom2AltSoundVersion(boolean refresh) {
    return getRestClient().get(API + "rom2altsound/version?refresh=" + refresh, Rom2AltSoundVersion.class);
  }

  /**
   * Installs or updates rom2altsound with the latest GitHub release.
   */
  public Rom2AltSoundVersion installRom2AltSound() throws Exception {
    return getRestClient().post(API + "rom2altsound/install", null, Rom2AltSoundVersion.class);
  }

  public Rom2AltSoundInfo getRom2AltSoundInfo(int gameId) {
    return getRestClient().get(API + "rom2altsound/" + gameId, Rom2AltSoundInfo.class);
  }

  public JobDescriptor generateAltSound(int gameId, Rom2AltSoundOptions options) throws Exception {
    return getRestClient().post(API + "rom2altsound/" + gameId, options, JobDescriptor.class);
  }

  /**
   * The sound names of the game's ALT sound that would be shared with the rom2altsound community naming.
   */
  public Rom2AltSoundNames getRom2AltSoundNames(int gameId) {
    return getRestClient().get(API + "rom2altsound/" + gameId + "/names", Rom2AltSoundNames.class);
  }

  /**
   * Uploads the sound names of the game's ALT sound to the rom2altsound community naming, names are shared as CC0.
   */
  public Rom2AltSoundNames uploadRom2AltSoundNames(int gameId) throws Exception {
    return getRestClient().put(API + "rom2altsound/" + gameId + "/names", Map.of(), Rom2AltSoundNames.class);
  }
}
