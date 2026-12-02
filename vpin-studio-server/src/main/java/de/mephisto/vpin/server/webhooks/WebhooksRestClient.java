package de.mephisto.vpin.server.webhooks;

import de.mephisto.vpin.restclient.webhooks.WebhookDeliveryResult;
import de.mephisto.vpin.restclient.webhooks.WebhookUtil;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Sends the webhook HTTP calls. Only the status code decides about success, the response body is ignored.
 */
public class WebhooksRestClient {
  private final static Logger LOG = LoggerFactory.getLogger(WebhooksRestClient.class);

  static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
  static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
  private static final long RETRY_DELAY_MS = 2000;
  private static final String USER_AGENT = "VPin Studio Webhooks";

  private final HttpClient httpClient;
  private final ObjectMapper mapper = JsonMapper.builder().build();

  public WebhooksRestClient() {
    this.httpClient = HttpClient.newBuilder()
        // HTTP/1.1 like the previous implementation, no h2c upgrade attempts on plain http endpoints
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(CONNECT_TIMEOUT)
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();
  }

  /**
   * Sends one call. A connection failure (receiver not reachable) is retried once, a timeout or an error status is not
   * retried because the receiver may already have processed the call.
   *
   * @param body JSON body, null for no body
   */
  @NonNull
  public WebhookDeliveryResult send(@NonNull String method, @NonNull String url, @Nullable Map<String, Object> body, @NonNull Map<String, String> headers) {
    WebhookDeliveryResult result = new WebhookDeliveryResult();
    result.setTimestamp(System.currentTimeMillis());
    long start = System.currentTimeMillis();
    try {
      HttpRequest request = buildRequest(method, url, body, headers);
      HttpResponse<Void> response;
      try {
        response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
      }
      catch (ConnectException e) {
        LOG.info("Webhook {} {} not reachable, retrying once: {}", method, WebhookUtil.maskUrl(url), e.getMessage());
        Thread.sleep(RETRY_DELAY_MS);
        response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
      }
      int status = response.statusCode();
      result.setHttpStatus(status);
      result.setSuccess(status >= 200 && status < 300);
      result.setMessage(result.isSuccess() ? "OK" : "HTTP " + status);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      result.setSuccess(false);
      result.setMessage("Interrupted");
    }
    catch (Exception e) {
      result.setSuccess(false);
      String message = StringUtils.defaultIfBlank(e.getMessage(), e.getClass().getSimpleName());
      // never expose the full URL, it may contain a token
      result.setMessage(message.replace(url, WebhookUtil.maskUrl(url)));
    }
    result.setDurationMs(System.currentTimeMillis() - start);
    return result;
  }

  private HttpRequest buildRequest(String method, String url, @Nullable Map<String, Object> body, Map<String, String> headers) throws Exception {
    HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url.trim()))
        .timeout(REQUEST_TIMEOUT)
        .header("User-Agent", USER_AGENT)
        .header("Accept", "application/json, */*");

    if (body != null) {
      builder.header("Content-Type", "application/json");
      builder.method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8));
    }
    else {
      builder.method(method, HttpRequest.BodyPublishers.noBody());
    }

    for (Map.Entry<String, String> header : headers.entrySet()) {
      if (!StringUtils.isBlank(header.getKey())) {
        // restricted headers (Host, Content-Length, ...) throw an IllegalArgumentException, reported as failure
        builder.setHeader(header.getKey().trim(), StringUtils.defaultString(header.getValue()));
      }
    }
    return builder.build();
  }

  /**
   * The URL of a delete call: the entity id is appended to the path of the endpoint, the given parameters are added as
   * query parameters.
   */
  @NonNull
  static String buildDeleteUrl(@NonNull String endpoint, long entityId, @NonNull Map<String, Object> parameters) {
    String base = endpoint.trim();
    String query = null;
    int queryIndex = base.indexOf('?');
    if (queryIndex >= 0) {
      query = base.substring(queryIndex + 1);
      base = base.substring(0, queryIndex);
    }
    if (!base.endsWith("/")) {
      base = base + "/";
    }
    StringBuilder url = new StringBuilder(base).append(entityId);

    StringBuilder params = new StringBuilder(StringUtils.defaultString(query));
    for (Map.Entry<String, Object> entry : parameters.entrySet()) {
      if (!params.isEmpty()) {
        params.append('&');
      }
      params.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
      params.append('=');
      params.append(URLEncoder.encode(String.valueOf(entry.getValue()), StandardCharsets.UTF_8));
    }
    if (!params.isEmpty()) {
      url.append('?').append(params);
    }
    return url.toString();
  }
}
