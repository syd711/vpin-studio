package de.mephisto.vpin.restclient.webhooks;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/*********************************************************************************************************************
 * Webhooks
 ********************************************************************************************************************/
public class WebhooksServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public WebhooksServiceClient(VPinStudioClient client) {
    super(client);
  }

  /**
   * Sends a sample call for the given webhook and waits for the result.
   */
  public WebhookDeliveryResult test(WebhookTestRequest request) {
    return getRestClient().post(API + "webhooks/test", request, WebhookDeliveryResult.class);
  }

  /**
   * The results of the last call of every webhook since the server start.
   */
  public List<WebhookDeliveryResult> getStatus() {
    WebhookDeliveryResult[] results = getRestClient().get(API + "webhooks/status", WebhookDeliveryResult[].class);
    return results != null ? Arrays.asList(results) : new ArrayList<>();
  }
}
