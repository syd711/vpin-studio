package de.mephisto.vpin.restclient.vpxz;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.VPXZExportDescriptor;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import de.mephisto.vpin.restclient.vpxz.models.Tables;
import de.mephisto.vpin.restclient.vpxz.models.Version;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/*********************************************************************************************************************
 * Archiving
 ********************************************************************************************************************/
public class VPXZServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final ExecutorService executor = Executors.newSingleThreadExecutor();

  public VPXZServiceClient(VPinStudioClient client) {
    super(client);
  }

  public List<VPXZDescriptorRepresentation> getVPXZForSource(long sourceId) {
    return Arrays.asList(getRestClient().get(API + "vpxz/" + sourceId, VPXZDescriptorRepresentation[].class));
  }

  public List<VPXZSourceRepresentation> getVPXZSources() {
    return Arrays.asList(getRestClient().get(API + "vpxz/sources", VPXZSourceRepresentation[].class));
  }

  public boolean deleteVPXZ(long sourceId, String filename) {
    // as URI variables, so that the filename is fully encoded, e.g. a '#' does not end the path
    Map<String, Object> values = new HashMap<>();
    values.put("sourceId", sourceId);
    values.put("filename", filename);
    return getRestClient().delete(API + "vpxz/{sourceId}/{filename}", values);
  }

  public boolean deleteVPXZSource(long id) {
    return getRestClient().delete(API + "vpxz/source/" + id);
  }

  public VPXZSourceRepresentation saveVPXZSource(VPXZSourceRepresentation source) throws Exception {
    try {
      return getRestClient().post(API + "vpxz/save", source, VPXZSourceRepresentation.class);
    }
    catch (Exception e) {
      LOG.error("Failed to save archive source: " + e.getMessage(), e);
      throw e;
    }
  }

  public List<VPXZDescriptorRepresentation> getVPXZForGame(int gameId) {
    return Arrays.asList(getRestClient().get(API + "vpxz/game/" + gameId, VPXZDescriptorRepresentation[].class));
  }

  public boolean invalidateVPXZCache() {
    return getRestClient().get(API + "vpxz/invalidate", Boolean.class);
  }

  public JobDescriptor uploadVPXZ(File file, int repositoryId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "vpxz/upload/";
      HttpEntity upload = createUpload(file, repositoryId, null, AssetType.ARCHIVE, listener);
      JobDescriptor body = createUploadTemplate().exchange(url, HttpMethod.POST, upload, JobDescriptor.class).getBody();
      finalizeUpload(upload);
      return body;
    }
    catch (Exception e) {
      LOG.error("VPXZ upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  public Future<JobDescriptor> uploadVPXZFuture(File file, int repositoryId, FileUploadProgressListener listener) {
    Callable<JobDescriptor> task = () -> {
      return this.uploadVPXZ(file, repositoryId, listener);
    };

    return executor.submit(task);
  }

  /**
   * @return a descriptor carrying the error when the export job could not be started
   */
  public JobDescriptor createVpxzFile(VPXZExportDescriptor exportDescriptor) {
    return getRestClient().post(API + "vpxz/create", exportDescriptor, JobDescriptor.class);
  }

  public Version ping() {
    return getRestClient().get(API + "vpxz/device/ping", Version.class);
  }

  public Tables getTables() {
    return getRestClient().get(API + "vpxz/device/tables", Tables.class);
  }

  public VPXZInstallStatus install(VPXZDescriptorRepresentation descriptor) {
    return getRestClient().post(API + "vpxz/device/install", descriptor, VPXZInstallStatus.class);
  }

  public VPXZInstallStatus getInstallStatus() {
    return getRestClient().get(API + "vpxz/device/installstatus", VPXZInstallStatus.class);
  }

  public boolean cancelInstall() {
    return getRestClient().get(API + "vpxz/device/cancelinstall", Boolean.class);
  }

  /**
   * @return false when the table was not found on the device or the deletion failed
   */
  public boolean deleteFromDevice(@NonNull String uuid) {
    Boolean result = getRestClient().exchange(API + "vpxz/device/" + uuid, HttpMethod.DELETE, null, Boolean.class);
    return Boolean.TRUE.equals(result);
  }

  public List<String> getVpxStandaloneFiles(boolean forceReload) {
    return Arrays.asList(getRestClient().get(API + "vpxz/vpxfiles/" + forceReload, String[].class));
  }
}
