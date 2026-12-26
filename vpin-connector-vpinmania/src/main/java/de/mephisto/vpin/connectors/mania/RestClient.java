package de.mephisto.vpin.connectors.mania;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.http.*;
import org.springframework.http.client.*;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;


import java.io.IOException;
import java.time.Duration;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;

/**
 * HTTP client wrapper with authentication support.
 */
public class RestClient implements ClientHttpRequestInterceptor {
  private final static Logger LOG = LoggerFactory.getLogger(RestClient.class);
  public static final String SCHEME = "http";
  public static final String HOST = "localhost";

  public static final int TIMEOUT = 15000;

  /** Cabinet ids (32 hex chars) must not end up in the logs. */
  private static final Pattern ID_PATTERN = Pattern.compile("[0-9a-fA-F]{32}");

  private String baseUrl;
  private String apiKey;
  private RestTemplate restTemplate;

  public static RestClient createInstance(String host, String apiKey) {
    return new RestClient(host, apiKey);
  }

  private RestClient(String host, String apiKey) {
    this.apiKey = apiKey;
    baseUrl = host;
    SimpleClientHttpRequestFactory httpRequestFactory = new SimpleClientHttpRequestFactory();
    httpRequestFactory.setConnectTimeout(Duration.ofMillis(TIMEOUT));
    httpRequestFactory.setReadTimeout(Duration.ofMillis(TIMEOUT));
    restTemplate = new RestTemplate(httpRequestFactory);
    restTemplate.setInterceptors(Collections.singletonList(this));

    List<HttpMessageConverter<?>> messageConverters = new ArrayList<HttpMessageConverter<?>>();

    // the VPin Mania server stores and returns all dates in UTC (without zone information)
    SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    dateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
    JsonMapper mapper = JsonMapper.builder()
              .configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false)
              .defaultDateFormat(dateFormat)
              .build();
      JacksonJsonHttpMessageConverter converter = new JacksonJsonHttpMessageConverter(mapper);

    // Note: here we are making this converter to process any kind of response,
    // not only application/*json, which is the default behaviour
    converter.setSupportedMediaTypes(Collections.singletonList(MediaType.ALL));
    messageConverters.add(converter);
    restTemplate.setMessageConverters(messageConverters);
  }

  public String getBaseUrl() {
    return baseUrl;
  }

  @Override
  public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
    HttpHeaders headers = request.getHeaders();
    if (apiKey != null && !apiKey.isEmpty()) {
      headers.add("VPin-Token", apiKey);
    }
    return execution.execute(request, body);
  }

  public <T> T get(String path, Class<T> entityType) {
    return get(path, entityType, new HashMap<>());
  }

  /**
   * Same as {@link #get(String, Class)}, but an unreachable server can be distinguished from an empty result.
   *
   * @throws ResourceAccessException if VPin Mania can not be reached
   */
  public <T> T getOrThrow(String path, Class<T> entityType) {
    return doGet(path, entityType, new HashMap<>());
  }

  private <T> T doGet(String path, Class<T> entityType, Map<String, ?> urlVariables) {
    String url = baseUrl + path;
    long start = System.currentTimeMillis();
    T forObject = restTemplate.getForObject(url, entityType, urlVariables);
    LOG.info("HTTP GET " + mask(url) + " (" + (System.currentTimeMillis() - start) + "ms)");
    return forObject;
  }

  /**
   * @return null if VPin Mania can not be reached
   */
  public <T> T get(String path, Class<T> entityType, Map<String, ?> urlVariables) {
    try {
      return doGet(path, entityType, urlVariables);
    }
    catch (ResourceAccessException e) {
      LOG.error("GET request failed: " + mask(e.getMessage()));
    }
    return null;
  }

  public Boolean delete(String path) {
    String url = baseUrl + path;
    LOG.info("HTTP DELETE " + mask(url));
    restTemplate.delete(url);
    return true;
  }

  public Boolean delete(String path, Map<String, Object> values) {
    String url = baseUrl + path;
    restTemplate.delete(url, values);
    return true;
  }

  public <T> T post(String path, Object model, Class<T> entityType) throws Exception {
    long start = System.currentTimeMillis();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    HttpEntity entity = new HttpEntity<>(model, headers);
    T exchange = exchange(path, HttpMethod.POST, entity, entityType);
    LOG.info("HTTP POST " + mask(path) + " (" + (System.currentTimeMillis() - start) + "ms)");
    return exchange;
  }

  public Boolean put(String url, Map<String, Object> model) throws Exception {
    long start = System.currentTimeMillis();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    HttpEntity<Map> entity = new HttpEntity<>(model, headers);
    Boolean exchange = exchange(url, HttpMethod.PUT, entity, Boolean.class);
    LOG.info("HTTP PUT " + mask(url) + " (" + (System.currentTimeMillis() - start) + "ms)");
    return exchange;
  }

  public <T> T put(String url, Map<String, Object> model, Class<T> entityType) throws Exception {
    long start = System.currentTimeMillis();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    HttpEntity<Map> entity = new HttpEntity<>(model, headers);
    T exchange = exchange(url, HttpMethod.PUT, entity, entityType);
    LOG.info("HTTP PUT " + mask(url) + " (" + (System.currentTimeMillis() - start) + "ms)");
    return exchange;
  }

  public <T> T exchange(String path, HttpMethod method, HttpEntity requestEntity, Class<T> entityClass) throws Exception {
    String url = baseUrl + path;
    ResponseEntity<T> response = restTemplate.exchange(url, method, requestEntity, entityClass);
    return response.getBody();
  }

  /**
   * Replaces ids like the cabinet uuid in the given url or message, e.g. "cabinet/1e9a…" becomes "cabinet/***".
   */
  public static String mask(String text) {
    if (text == null) {
      return null;
    }
    return ID_PATTERN.matcher(text).replaceAll("***");
  }

  public void setApiKey(String apiKey) {
    this.apiKey = apiKey;
  }

  public String getApiKey() {
    return this.apiKey;
  }
}
