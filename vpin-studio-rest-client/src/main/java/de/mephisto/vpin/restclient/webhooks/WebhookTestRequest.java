package de.mephisto.vpin.restclient.webhooks;

/**
 * Sends a sample call for the given (possibly unsaved) webhook.
 */
public class WebhookTestRequest {
  private String setUuid;
  private String setName;
  private WebhookType type;
  private WebhookEventType eventType = WebhookEventType.update;
  private Webhook webhook;

  public String getSetUuid() {
    return setUuid;
  }

  public void setSetUuid(String setUuid) {
    this.setUuid = setUuid;
  }

  public String getSetName() {
    return setName;
  }

  public void setSetName(String setName) {
    this.setName = setName;
  }

  public WebhookType getType() {
    return type;
  }

  public void setType(WebhookType type) {
    this.type = type;
  }

  public WebhookEventType getEventType() {
    return eventType;
  }

  public void setEventType(WebhookEventType eventType) {
    this.eventType = eventType;
  }

  public Webhook getWebhook() {
    return webhook;
  }

  public void setWebhook(Webhook webhook) {
    this.webhook = webhook;
  }
}
