package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.BugReport;
import de.mephisto.vpin.connectors.mania.model.BugReportStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.io.File;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Sends the bug reports of the Studio, no VPin Mania account required.
 * API endpoints: /api/bugreports
 */
public class BugReportClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(BugReportClient.class);
  private static final int UPLOAD_TIMEOUT = 5 * 60 * 1000;

  public BugReportClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * GET /api/bugreports/status
   *
   * @throws org.springframework.web.client.RestClientException if VPin Mania can not be reached
   */
  public BugReportStatus getStatus() {
    return getRestClient().getOrThrow(API + "bugreports/status", BugReportStatus.class);
  }

  /**
   * POST /api/bugreports
   *
   * @return the number of the report, e.g. "BR-12"
   * @throws org.springframework.web.client.RestClientException if the report was not accepted
   */
  public String submit(BugReport report, File zipFile) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.MULTIPART_FORM_DATA);
    MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
    // the part needs a charset, otherwise umlauts are lost
    HttpHeaders jsonHeaders = new HttpHeaders();
    jsonHeaders.setContentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8));
    form.add("report", new HttpEntity<>(JsonMapper.builder().build().writeValueAsString(report), jsonHeaders));
    form.add("file", new FileSystemResource(zipFile));

    Map<?, ?> result;
    // An own HTTP client, so that the upload always uses a new connection: the one of the status request is idle while the
    // zip file is created. The live server closes it after 5 seconds, just when it may be reused, and uploads are not retried
    // ("Unexpected end of file from server").
    try (HttpClient httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofMillis(RestClient.TIMEOUT))
        .build()) {
      JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
      requestFactory.setReadTimeout(Duration.ofMillis(UPLOAD_TIMEOUT));
      // buffered, so that a Content-Length is sent: the live server loses the body of chunked requests
      RestTemplate restTemplate = new RestTemplate(new BufferingClientHttpRequestFactory(requestFactory));
      result = restTemplate.postForObject(getRestClient().getBaseUrl() + API + "bugreports", new HttpEntity<>(form, headers), Map.class);
    }
    if (result == null || result.get("number") == null) {
      throw new IllegalStateException("The bug report was not confirmed by VPin Mania.");
    }
    String number = String.valueOf(result.get("number"));
    LOG.info("Sent bug report {} ({} bytes)", number, zipFile.length());
    return number;
  }
}
