package de.mephisto.vpin.restclient.textedit;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;

import java.lang.invoke.MethodHandles;


public class TextEditorServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public TextEditorServiceClient(VPinStudioClient client) {
    super(client);
  }

  public TextEditorFile getText(TextEditorFile file) throws Exception {
    return getRestClient().post(API + "textedit/open", file, TextEditorFile.class);
  }

  /**
   * @throws TextEditorConflictException when the file has been changed since it was loaded and force is not set
   */
  public TextEditorFile save(TextEditorFile file) throws Exception {
    try {
      return getRestClient().post(API + "textedit/save", file, TextEditorFile.class);
    }
    catch (HttpClientErrorException e) {
      if (e.getStatusCode().value() == 409) {
        LOG.info("Saving {} rejected, the file has been changed in the meantime", file.getPath());
        throw new TextEditorConflictException(e.getMessage());
      }
      throw e;
    }
  }
}
