package de.mephisto.vpin.restclient.webhooks;

import de.mephisto.vpin.restclient.Secret;

import org.apache.commons.lang3.StringUtils;

import java.util.*;

public class Webhook {
  @Secret
  private String endpoint;
  private List<WebhookEventType> subscribe = new ArrayList<>(Arrays.asList(WebhookEventType.create, WebhookEventType.update, WebhookEventType.delete));
  @Secret
  private Map<String, Object> parameters = new HashMap<>();
  /**
   * Additional HTTP headers sent with every call of this hook, e.g. "Authorization".
   */
  @Secret
  private Map<String, String> headers = new LinkedHashMap<>();
  /**
   * The HTTP method of "update" events. "create" events are always sent as POST, "delete" events as DELETE.
   */
  private WebhookHttpMethod updateMethod = WebhookHttpMethod.PUT;

  public Map<String, Object> getParameters() {
    return parameters;
  }

  public void setParameters(Map<String, Object> parameters) {
    this.parameters = parameters != null ? parameters : new HashMap<>();
  }

  public Map<String, String> getHeaders() {
    return headers;
  }

  public void setHeaders(Map<String, String> headers) {
    this.headers = headers != null ? headers : new LinkedHashMap<>();
  }

  public WebhookHttpMethod getUpdateMethod() {
    return updateMethod;
  }

  public void setUpdateMethod(WebhookHttpMethod updateMethod) {
    this.updateMethod = updateMethod != null ? updateMethod : WebhookHttpMethod.PUT;
  }

  public String getEndpoint() {
    return endpoint;
  }

  public void setEndpoint(String endpoint) {
    this.endpoint = endpoint;
  }

  public List<WebhookEventType> getSubscribe() {
    return subscribe;
  }

  public void setSubscribe(List<WebhookEventType> subscribe) {
    this.subscribe = subscribe != null ? subscribe : new ArrayList<>();
  }

  public boolean isSubscribed(WebhookEventType eventType) {
    return subscribe != null && subscribe.contains(eventType);
  }

  public String toParameterString() {
    return toKeyValueString(parameters);
  }

  public void applyParameterString(String text) {
    parameters.clear();
    parameters.putAll(parseKeyValueString(text));
  }

  public String toHeaderString() {
    return toKeyValueString(headers);
  }

  public void applyHeaderString(String text) {
    headers.clear();
    headers.putAll(parseKeyValueString(text));
  }

  public Webhook copy() {
    Webhook copy = new Webhook();
    copy.setEndpoint(endpoint);
    copy.setSubscribe(new ArrayList<>(subscribe));
    copy.setParameters(new HashMap<>(parameters));
    copy.setHeaders(new LinkedHashMap<>(headers));
    copy.setUpdateMethod(updateMethod);
    return copy;
  }

  private static String toKeyValueString(Map<String, ?> values) {
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<String, ?> entry : values.entrySet()) {
      builder.append(entry.getKey());
      builder.append("=");
      builder.append(entry.getValue());
      builder.append(";");
    }
    return builder.toString();
  }

  /**
   * Parses "key=value;key=value". Only the first "=" separates key and value, so values may contain "="
   * (e.g. base64 tokens).
   */
  static Map<String, String> parseKeyValueString(String text) {
    Map<String, String> result = new LinkedHashMap<>();
    if (!StringUtils.isEmpty(text)) {
      for (String entry : text.split(";")) {
        int index = entry.indexOf('=');
        if (index > 0) {
          String key = entry.substring(0, index).trim();
          String value = entry.substring(index + 1).trim();
          if (!key.isEmpty()) {
            result.put(key, value);
          }
        }
      }
    }
    return result;
  }
}
