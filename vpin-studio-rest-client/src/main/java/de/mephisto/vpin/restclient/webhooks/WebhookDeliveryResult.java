package de.mephisto.vpin.restclient.webhooks;

/**
 * The result of the last call of a webhook (or of a test call).
 */
public class WebhookDeliveryResult {
  private String setUuid;
  private WebhookType type;
  private WebhookEventType eventType;
  private boolean success;
  private int httpStatus;
  private String message;
  private long timestamp;
  private long durationMs;
  private boolean test;

  public String getSetUuid() {
    return setUuid;
  }

  public void setSetUuid(String setUuid) {
    this.setUuid = setUuid;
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

  public boolean isSuccess() {
    return success;
  }

  public void setSuccess(boolean success) {
    this.success = success;
  }

  /**
   * The HTTP status code, 0 when no response was received.
   */
  public int getHttpStatus() {
    return httpStatus;
  }

  public void setHttpStatus(int httpStatus) {
    this.httpStatus = httpStatus;
  }

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = message;
  }

  public long getTimestamp() {
    return timestamp;
  }

  public void setTimestamp(long timestamp) {
    this.timestamp = timestamp;
  }

  public long getDurationMs() {
    return durationMs;
  }

  public void setDurationMs(long durationMs) {
    this.durationMs = durationMs;
  }

  public boolean isTest() {
    return test;
  }

  public void setTest(boolean test) {
    this.test = test;
  }

  @Override
  public String toString() {
    return type + "/" + eventType + ": " + (success ? "OK" : "FAILED") + " (" + httpStatus + ") " + message;
  }
}
