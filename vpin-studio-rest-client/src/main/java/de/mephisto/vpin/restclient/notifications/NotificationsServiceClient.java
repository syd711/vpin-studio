package de.mephisto.vpin.restclient.notifications;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;


/*********************************************************************************************************************
 * Notifications
 ********************************************************************************************************************/
public class NotificationsServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public NotificationsServiceClient(VPinStudioClient client) {
    super(client);
  }


  public NotificationTestResult test() {
    try {
      return getRestClient().get(API + "notifications/test", NotificationTestResult.class);
    }
    catch (Exception e) {
      LOG.error("Failed to emit test notification: {}", e.getMessage(), e);
    }
    return NotificationTestResult.FAILED;
  }
}
