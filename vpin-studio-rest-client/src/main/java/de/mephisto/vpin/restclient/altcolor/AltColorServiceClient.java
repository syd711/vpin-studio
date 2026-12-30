package de.mephisto.vpin.restclient.altcolor;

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
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;

/*********************************************************************************************************************
 * Alt Color
 ********************************************************************************************************************/
public class AltColorServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public AltColorServiceClient(VPinStudioClient client) {
    super(client);
  }

  public AltColor getAltColor(int gameId) {
    return getRestClient().get(API + "altcolor/" + gameId, AltColor.class);
  }

  public FileInfo getAltColorFolderInfo(int gameId) {
    return getRestClient().get(API + "altcolor/" + gameId + "/fileinfo", FileInfo.class);
  }

  public boolean delete(int gameId) {
    return getRestClient().delete(API + "altcolor/" + gameId);
  }

  /**
   * Unpacks the .pac file for the VNI plugin of VPX 10.9, the result has an error if this failed.
   */
  public JobDescriptor convertPacFile(int gameId) {
    return getRestClient().post(API + "altcolor/" + gameId + "/convertpac", new HashMap<>(), JobDescriptor.class);
  }

  /**
   * Converts the .cRZ file for the Serum plugin of VPX 10.9, the result has an error if this failed.
   */
  public JobDescriptor convertSerumFile(int gameId) {
    return getRestClient().post(API + "altcolor/" + gameId + "/convertcrz", new HashMap<>(), JobDescriptor.class);
  }

  public boolean restore(int gameId, String filename) throws Exception {
    return getRestClient().put(API + "altcolor/restore/" + gameId + "/" + filename, new HashMap<>(), Boolean.class);
  }

  public boolean deleteBackup(int gameId, String filename) {
    return getRestClient().delete(API + "altcolor/" + gameId + "/" + filename);
  }

  public UploadDescriptor uploadAltColor(File file, int gameId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "altcolor/upload";
      HttpEntity upload = createUpload(file, gameId, null, AssetType.ALT_COLOR, listener);
      ResponseEntity<UploadDescriptor> exchange = new RestTemplate().exchange(url, HttpMethod.POST, upload , UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    } catch (Exception e) {
      LOG.error("ALT color upload failed: " + e.getMessage(), e);
      throw e;
    }
  }
}
