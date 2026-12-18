package de.mephisto.vpin.connectors.mania.util;

import de.mephisto.vpin.connectors.mania.RestClient;
import org.jspecify.annotations.NonNull;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class UploadUtil {
  private final static Logger LOG = LoggerFactory.getLogger(UploadUtil.class);

  public static boolean upload(@NonNull RestClient restClient, @NonNull File file, @NonNull String path) {
    return upload(restClient, file, path, -1);
  }

  public static boolean upload(@NonNull RestClient restClient, @NonNull File file, @NonNull String path, long id) {
//    try {
//      String url = getRestClient().getBaseUrl() + API + "cabinet/avatar";
//      LinkedMultiValueMap<String, Object> map = new LinkedMultiValueMap<>();
//      HttpHeaders headers = new HttpHeaders();
//      headers.set("VPin-Token", getRestClient().getSystemId());
//      String boundary = Long.toHexString(System.currentTimeMillis());
//      headers.set("Content-Type", "multipart/form-data; boundary=" + boundary);
//      ProgressableFileSystemResource rsr = new ProgressableFileSystemResource(avatar, listener);
//
//      map.add("avatar", rsr);
//      HttpEntity<LinkedMultiValueMap<String, Object>> upload = new HttpEntity<>(map, headers);
//      ResponseEntity<String> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, String.class);
//    } catch (Exception e) {
//      LOG.error("Failed to update cabinet avatar: " + e.getMessage(), e);
//      throw e;
//    }

    try {
      Map<String, Object> data = new HashMap<>();
      byte[] encoded = java.util.Base64.getEncoder().encode(FileUtils.readFileToByteArray(file));
      data.put("image", new String(encoded, StandardCharsets.UTF_8));

      if(id != -1) {
        data.put("id", id);
      }
      return restClient.post(path, data, Boolean.class);
    }
    catch (Exception e) {
      LOG.error("Upload to '" + path + "' failed: " + e.getMessage(), e);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Cabinet update failed: " + e.getMessage());
    }
  }
}
