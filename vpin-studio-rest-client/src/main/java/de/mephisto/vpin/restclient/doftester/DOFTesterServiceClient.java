package de.mephisto.vpin.restclient.doftester;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.util.ReturnMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/*********************************************************************************************************************
 * DOF Tester
 ********************************************************************************************************************/
public class DOFTesterServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public DOFTesterServiceClient(VPinStudioClient client) {
    super(client);
  }

  public ToySummaries getGamesDofStatus() {
    try {
      return getRestClient().get(API + "doftester/games/status", ToySummaries.class);
    }
    catch (Exception e) {
      LOG.error("Failed to get DOF games status: {}", e.getMessage(), e);
      return new ToySummaries();
    }
  }

  public ToySummary getToys(int gameId) {
    try {
      return getRestClient().get(API + "doftester/toys/" + gameId, ToySummary.class);
    }
    catch (Exception e) {
      LOG.error("Failed to get DOF toys for gameId {}: {}", gameId, e.getMessage(), e);
      ToySummary result = new ToySummary();
      result.setError("Failed to get DOF toys: " + e.getMessage());
      return result;
    }
  }

  public ReturnMessage testToy(int gameId, String toyName, int durationMs) {
    try {
      return getRestClient().post(API + "doftester/test/" + gameId, new DOFToyTest(toyName, durationMs), ReturnMessage.class);
    }
    catch (Exception e) {
      LOG.error("Failed to test DOF toy '{}' for gameId {}: {}", toyName, gameId, e.getMessage(), e);
      return ReturnMessage.error(e);
    }
  }

  public List<String> getRomNames() {
    try {
      return Arrays.asList(getRestClient().get(API + "doftester/roms", String[].class));
    }
    catch (Exception e) {
      LOG.error("Failed to get DOF config ROM names: {}", e.getMessage(), e);
      return Collections.emptyList();
    }
  }

  public List<DOFToy> getRomToys(String romName) {
    try {
      String encoded = URLEncoder.encode(romName, StandardCharsets.UTF_8).replace("+", "%20");
      return Arrays.asList(getRestClient().get(API + "doftester/roms/" + encoded + "/toys", DOFToy[].class));
    }
    catch (Exception e) {
      LOG.error("Failed to get DOF toys of ROM '{}': {}", romName, e.getMessage(), e);
      return Collections.emptyList();
    }
  }

  public ReturnMessage testCustomEvent(DOFCustomEvent event) {
    try {
      return getRestClient().post(API + "doftester/events/test", event, ReturnMessage.class);
    }
    catch (Exception e) {
      LOG.error("Failed to test {}: {}", event, e.getMessage(), e);
      return ReturnMessage.error(e);
    }
  }
}
