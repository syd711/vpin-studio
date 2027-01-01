package de.mephisto.vpin.restclient.vpmu;

import de.mephisto.vpin.restclient.RestClient;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import de.mephisto.vpin.restclient.util.ProgressableFileSystemResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.File;
import java.net.URI;
import java.util.List;
import java.util.Map;

/*********************************************************************************************************************
 * VPMU
 ********************************************************************************************************************/
public class VpmuServiceClient extends VPinStudioClientService {

  public VpmuServiceClient(VPinStudioClient client) {
    super(client);
  }

  public VpmuRomInfo getRomInfo(int gameId) {
    return getRestClient().get(API + "vpmu/" + gameId, VpmuRomInfo.class);
  }

  /**
   * Takes over the ROM sets the VPMU version of the server knows, see {@link VpmuRomSets#setInstalledSets}.
   */
  public void loadRomSets() {
    VpmuRomSet[] sets = getRestClient().get(API + "vpmu/romsets", VpmuRomSet[].class);
    VpmuRomSets.setInstalledSets(sets != null ? List.of(sets) : List.of());
  }

  /**
   * Installs the VPMU plugin for the emulator of the table if it is missing, and enables it.
   */
  public void enablePlugin(int gameId) throws Exception {
    getRestClient().post(API + "vpmu/" + gameId + "/plugin", Map.of(), Boolean.class);
  }

  /**
   * Replaces the old start of the script (spike2.vbs, cgc.vbs) in the .vbs file of the table.
   */
  public VpmuScriptUpdate updateScript(int gameId) throws Exception {
    return getRestClient().post(API + "vpmu/" + gameId + "/script", Map.of(), VpmuScriptUpdate.class);
  }

  public JobDescriptor createRom(int gameId, VpmuRomOptions options) throws Exception {
    return getRestClient().post(API + "vpmu/" + gameId, options, JobDescriptor.class);
  }

  /**
   * Uploads a file with the software of the machine. It is sent as body and not as multipart request: the files can have several
   * GB and the server would save them twice.
   *
   * @param listener an exception thrown by the listener ends the upload
   */
  public VpmuUpload upload(File file, FileUploadProgressListener listener) throws Exception {
    // the name can contain characters like "+"
    URI uri = UriComponentsBuilder.fromUriString(getRestClient().getBaseUrl() + API + "vpmu/uploads").queryParam("name", "{name}")
        .encode().buildAndExpand(file.getName()).toUri();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
    headers.setContentLength(file.length());
    headers.set(HttpHeaders.ACCEPT_LANGUAGE, RestClient.getAcceptLanguage());
    ProgressableFileSystemResource resource = new ProgressableFileSystemResource(file, listener);
    try {
      return createUploadTemplate().exchange(uri, HttpMethod.POST, new HttpEntity<>(resource, headers), VpmuUpload.class).getBody();
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
    finally {
      resource.close();
    }
  }

  public void deleteUpload(String id) {
    getRestClient().delete(API + "vpmu/uploads/" + id);
  }
}
