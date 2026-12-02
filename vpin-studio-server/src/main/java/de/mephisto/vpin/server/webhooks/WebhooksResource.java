package de.mephisto.vpin.server.webhooks;

import de.mephisto.vpin.restclient.webhooks.WebhookDeliveryResult;
import de.mephisto.vpin.restclient.webhooks.WebhookSet;
import de.mephisto.vpin.restclient.webhooks.WebhookTestRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping(API_SEGMENT + "webhooks")
public class WebhooksResource {

  @Autowired
  private WebhooksService webhooksService;

  /**
   * Lists all webhook sets. Used by external integrations.
   */
  @GetMapping
  public List<WebhookSet> getSets() {
    return webhooksService.getSets();
  }

  /**
   * Creates or replaces a webhook set (matched by uuid, a uuid is generated when missing).
   * Note that this endpoint is not used within the Studio, but for external integrations.
   */
  @PostMapping
  public WebhookSet save(@RequestBody WebhookSet webhookSet) throws Exception {
    try {
      return webhooksService.save(webhookSet);
    }
    catch (IllegalArgumentException e) {
      throw new ResponseStatusException(BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Delete the given webhook set, false if no set with this uuid exists.
   */
  @DeleteMapping("/{uuid}")
  public boolean delete(@PathVariable("uuid") String uuid) throws Exception {
    return webhooksService.delete(uuid);
  }

  /**
   * Sends a sample call for the given webhook and returns the result.
   */
  @PostMapping("/test")
  public WebhookDeliveryResult test(@RequestBody WebhookTestRequest request) {
    return webhooksService.test(request);
  }

  /**
   * The results of the last call of every webhook since the server start.
   */
  @GetMapping("/status")
  public List<WebhookDeliveryResult> getStatus() {
    return webhooksService.getStatus();
  }
}
