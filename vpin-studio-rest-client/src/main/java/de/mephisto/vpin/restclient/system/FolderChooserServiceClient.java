package de.mephisto.vpin.restclient.system;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/*********************************************************************************************************************
 * Folder selection
 ********************************************************************************************************************/
public class FolderChooserServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public FolderChooserServiceClient(VPinStudioClient client) {
    super(client);
  }

  public List<FolderRepresentation> getRoots() {
    return Arrays.asList(getRestClient().get(API + "folder/roots", FolderRepresentation[].class));
  }

  public FolderRepresentation getFolder(@Nullable String path) {
    if (path == null) {
      return getRestClient().get(API + "folder", FolderRepresentation.class);
    }
    return getRestClient().get(API + "folder?path=" + URLEncoder.encode(path, StandardCharsets.UTF_8), FolderRepresentation.class);
  }

  /**
   * Creates a subfolder on the server, an existing one is returned too. Fails if it can't be created.
   */
  public FolderRepresentation createFolder(String parent, String name) {
    return getRestClient().post(API + "folder", Map.of("parent", parent, "name", name), FolderRepresentation.class);
  }
}
