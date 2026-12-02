package de.mephisto.vpin.restclient;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper; // Using JsonMapper for Jackson 3
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientErrorHandler;
import org.jspecify.annotations.Nullable;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.util.Timeout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.http.client.*;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.util.*;

/**
 *
 */
public class RestClient implements ClientHttpRequestInterceptor {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  public static final String SCHEME = "http";
  public static final String HOST = "localhost";
  public static final int PORT = 8089;

  public static final int TIMEOUT = 15000;

  private String host;
  private String baseUrl;
  private RestTemplate restTemplate;
  private ObjectCache cache = new ObjectCache();
  private VPinStudioClientErrorHandler errorHandler;

  public static RestClient createInstance(String host, int port) {
    return new RestClient(SCHEME, host, port);
  }

  public static RestClient createInstance(String baseUrl) {
    return new RestClient(baseUrl);
  }

  private RestClient(String baseUrl) {
    this.baseUrl = baseUrl;
    initRestClient();
  }

  private RestClient(String scheme, String host, int port) {
    this.host = host;
    this.baseUrl = scheme + "://" + host + ":" + port + "/";
    initRestClient();
  }

  private void initRestClient() {
    List<ClientHttpRequestInterceptor> interceptors = new ArrayList<>();
    interceptors.add(this);

    HttpComponentsClientHttpRequestFactory clientHttpRequestFactory = new HttpComponentsClientHttpRequestFactory(
        HttpClientBuilder.create().build());
    // Table post-processing can run for many minutes on the server, so it must not hit the default read timeout
    clientHttpRequestFactory.setHttpContextFactory((method, uri) -> {
      HttpClientContext context = HttpClientContext.create();
      if (uri.getPath() != null && (uri.getPath().endsWith("games/process") || uri.getPath().contains("download"))) {
        context.setRequestConfig(RequestConfig.custom().setResponseTimeout(Timeout.DISABLED).build());
      }
      else {
//        context.setRequestConfig(RequestConfig.custom().setResponseTimeout(Timeout.ofSeconds(60)).build());
      }
      return context;
    });
    restTemplate = new RestTemplate(clientHttpRequestFactory);
    restTemplate.setInterceptors(interceptors);

    JsonMapper mapper = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES) // Be lenient with older servers
        .defaultTimeZone(TimeZone.getDefault())
        .configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .enable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .enable(EnumFeature.READ_ENUMS_USING_TO_STRING)
        .build();

    List<HttpMessageConverter<?>> messageConverters = new ArrayList<HttpMessageConverter<?>>();
    JacksonJsonHttpMessageConverter converter = new JacksonJsonHttpMessageConverter(mapper);

    // Note: here we are making this converter to process any kind of response,
    // not only application/*json, which is the default behaviour
    converter.setSupportedMediaTypes(Collections.singletonList(MediaType.ALL));
    messageConverters.add(converter);
    restTemplate.setMessageConverters(messageConverters);
  }

  public void initRestClientWithTimeoutMs(int ms) {
    List<ClientHttpRequestInterceptor> interceptors = new ArrayList<>();
    interceptors.add(this);

    SimpleClientHttpRequestFactory httpRequestFactory = new SimpleClientHttpRequestFactory();
    httpRequestFactory.setConnectTimeout(Duration.ofMillis(ms));
    httpRequestFactory.setReadTimeout(Duration.ofMillis(ms));
    restTemplate = new RestTemplate(httpRequestFactory);
    restTemplate.setInterceptors(interceptors);

    JsonMapper mapper = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES) // Be lenient with older servers
        .defaultTimeZone(TimeZone.getDefault())
        .configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .enable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .enable(EnumFeature.READ_ENUMS_USING_TO_STRING)
        .build();

    List<HttpMessageConverter<?>> messageConverters = new ArrayList<HttpMessageConverter<?>>();
    JacksonJsonHttpMessageConverter converter = new JacksonJsonHttpMessageConverter(mapper);

    // Note: here we are making this converter to process any kind of response,
    // not only application/*json, which is the default behaviour
    converter.setSupportedMediaTypes(Collections.singletonList(MediaType.ALL));
    messageConverters.add(converter);
    restTemplate.setMessageConverters(messageConverters);
  }

  public void setErrorHandler(VPinStudioClientErrorHandler errorHandler) {
//    this.errorHandler = errorHandler;
  }

  public static RestTemplate createTimeoutBasedTemplate(int timeoutMs) {
    SimpleClientHttpRequestFactory httpRequestFactory = new SimpleClientHttpRequestFactory();
    httpRequestFactory.setConnectTimeout(Duration.ofMillis(timeoutMs));
    httpRequestFactory.setReadTimeout(Duration.ofMillis(timeoutMs));
    return new RestTemplate(httpRequestFactory);
  }

  public String getBaseUrl() {
    return baseUrl;
  }

  public void clearCache() {
    this.cache.invalidateAll();
  }

  public void clearCache(String urlPrefix) {
    cache.invalidateMatching(urlPrefix);
  }

  public <T> T get(String path, Class<T> entityType) {
    return get(path, entityType, new HashMap<>());
  }

  public <T> T getCached(String path, Class<T> entityType) {
    return getCached(path, entityType, false);
  }

  @SuppressWarnings("unchecked")
  public <T> T getCached(String path, Class<T> entityType, boolean forceReload) {
    if (!forceReload && cache.contains(path)) {
      return (T) cache.get(path);
    }
    T t = get(path, entityType, new HashMap<>());
    if (t != null) {
      cache.put(path, t);
    }
    return t;
  }

  /**
   * GET for frequent polling: neither logged nor passed to the error handler.
   */
  @Nullable
  public <T> T getQuietly(String path, Class<T> entityType) {
    try {
      return restTemplate.getForObject(baseUrl + path, entityType);
    }
    catch (Exception e) {
      LOG.debug("GET request failed: " + e.getMessage());
      return null;
    }
  }

  public <T> T get(String path, Class<T> entityType, Map<String, ?> urlVariables) {
    String url = baseUrl + path;
    try {
      long start = System.currentTimeMillis();

      T forObject;
      if (String.class.equals(entityType)) {
        final RestTemplate _restTemplate = new RestTemplate();
        @SuppressWarnings("unchecked")
        T ret = (T) _restTemplate.getForObject(url, String.class, urlVariables);
        forObject = ret;
      }
      else {
        forObject = restTemplate.getForObject(url, entityType, urlVariables);
      }
      LOG.info("HTTP GET " + url + " (" + (System.currentTimeMillis() - start) + "ms)");
      return forObject;
    }
    catch (ResourceAccessException e) {
      LOG.error("GET request failed: " + e.getMessage());
      if (errorHandler != null) {
        errorHandler.onError(e);
      }
    }


    return null;
  }

  public Boolean delete(String path) {
    String url = baseUrl + path;
    LOG.info("HTTP DELETE " + url);
    restTemplate.delete(url);
    return true;
  }

  public Boolean delete(String path, Map<String, Object> values) {
    long start = System.currentTimeMillis();
    String url = baseUrl + path;
    restTemplate.delete(url, values);
    LOG.info("HTTP DELETE " + path + " (" + (System.currentTimeMillis() - start) + "ms)");
    return true;
  }

  public <T> T post(String path, Object model, Class<T> entityType) {
    long start = System.currentTimeMillis();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    HttpEntity entity = new HttpEntity<>(model, headers);
    T exchange = exchange(path, HttpMethod.POST, entity, entityType);
    LOG.info("HTTP POST " + path + " (" + (System.currentTimeMillis() - start) + "ms)");
    return exchange;
  }

  public Boolean put(String url, Map<String, Object> model) {
    long start = System.currentTimeMillis();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    HttpEntity<Map> entity = new HttpEntity<>(model, headers);
    Boolean exchange = exchange(url, HttpMethod.PUT, entity, Boolean.class);
    LOG.info("HTTP PUT " + url + " (" + (System.currentTimeMillis() - start) + "ms)");
    return exchange;
  }

  public <T> T put(String url, Map<String, Object> model, Class<T> entityType) {
    long start = System.currentTimeMillis();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    HttpEntity<Map> entity = new HttpEntity<>(model, headers);
    T exchange = exchange(url, HttpMethod.PUT, entity, entityType);
    LOG.info("HTTP PUT " + url + " (" + (System.currentTimeMillis() - start) + "ms)");
    return exchange;
  }

  public <T> T exchange(String path, HttpMethod method, HttpEntity requestEntity, Class<T> entityClass) {
    String url = baseUrl + path;
    ResponseEntity<T> response = restTemplate.exchange(url, method, requestEntity, entityClass);
    return response.getBody();
  }


  /**
   * The locale language tag to include in every HTTP request as {@code Accept-Language}.
   * Set this once at startup via {@link #setLocale(java.util.Locale)}.
   */
  private static String acceptLanguage = "en";

  /**
   * Updates the {@code Accept-Language} header value sent with every request.
   * Call this once at startup after loading the local language preference.
   */
  public static void setLocale(java.util.Locale locale) {
    acceptLanguage = (locale != null) ? locale.getLanguage() : "en";
  }

  @Override
  public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
    request.getHeaders().add(HttpHeaders.ACCEPT_ENCODING, "gzip, deflate, br");
    request.getHeaders().set(HttpHeaders.ACCEPT_LANGUAGE, acceptLanguage);
//    logRequest(request);
    ClientHttpResponse response = execution.execute(request, body);
//    logResponse(response);
    return response;
  }

  private void logResponse(ClientHttpResponse response) {
    LOG.info("--------- Response ---------------");
    response.getHeaders().forEach((key, value) -> LOG.info(key + " => " + value));
  }

  private void logRequest(HttpRequest request) {
    LOG.info("--------- Request ---------------");
    request.getHeaders().forEach((key, value) -> LOG.info(key + " => " + value));
  }

  public byte[] readBinary(String resource) {
    if (!resource.contains("api/") && !resource.startsWith("http")) {
      resource = VPinStudioClient.API + resource;
    }

    if (!resource.startsWith(baseUrl) && !resource.startsWith("http")) {
      resource = baseUrl + resource;
    }

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    InputStream is = null;
    try {
      long start = System.currentTimeMillis();
      URL url = URI.create(resource).toURL();

      HttpURLConnection con = (HttpURLConnection) url.openConnection();
      int responseCode = con.getResponseCode();
      if (responseCode == 404) {
        LOG.warn("URL not found: " + url);
        return null;
      }

      is = con.getInputStream();
      byte[] byteChunk = new byte[4096]; // Or whatever size you want to read in at a time.
      int n;

      while ((n = is.read(byteChunk)) > 0) {
        baos.write(byteChunk, 0, n);
      }

      LOG.info("HTTP GET Binary: " + url + " (" + (System.currentTimeMillis() - start) + "ms)");
      return baos.toByteArray();
    }
    catch (Exception e) {
      LOG.error("Failed while reading bytes from {}: {}", resource, e.getMessage(), e);
    }
    return null;
  }

  public String getHost() {
    return this.host;
  }
}
