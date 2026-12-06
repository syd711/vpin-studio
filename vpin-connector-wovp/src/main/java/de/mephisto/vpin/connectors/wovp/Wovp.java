package de.mephisto.vpin.connectors.wovp;

import de.mephisto.vpin.connectors.wovp.models.*;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.util.Timeout;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class Wovp {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static ObjectMapper objectMapper;

  private final static Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
  private final static Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

  public static final String URL = "https://worldofvirtualpinball.com/api/whsc/v1/";
  public static final String SCORE_PHOTO_URL = URL + "scores/submit-photo";
  public static final String SCORE_SUBMIT_URL = URL + "scores/submit";
  public static final String LOGS_URL = URL + "logs";
  public static final String VALIDATION_URL = URL + "validate-apikey";
  public static final String CHALLENGES_URL = URL + "challenges/search";

  public static final int TOO_MANY_REQUESTS = 429;

  /**
   * WOVP blocks an IP for 10 minutes after 20 rejected API keys within 10 minutes (anti brute-force protection).
   * Used if a 429 response does not come with a Retry-After header.
   */
  private static final Duration DEFAULT_BLOCK_DURATION = Duration.ofMinutes(10);
  private static final Duration MAX_BLOCK_DURATION = Duration.ofHours(1);

  /**
   * Rejected keys count towards the brute-force limit, so they are not sent again by automatic validations
   * (startup, settings changes, status checks) within this time. An explicit test of the key always sends it.
   */
  private static final Duration REJECTED_KEY_MEMO_DURATION = Duration.ofMinutes(30);

  private static Map<String, WovpPlayer> players = new LinkedHashMap<>();

  /**
   * No request is sent to WOVP until then, after WOVP has answered with "Too many requests".
   */
  private static volatile Instant blockedUntil;

  /**
   * API key → the rejection (time and HTTP status).
   */
  private static final Map<String, Rejection> rejectedKeys = new ConcurrentHashMap<>();

  private record Rejection(Instant time, int statusCode) {
  }

  static {
    objectMapper = JsonMapper.builder()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .configure(MapperFeature.ACCEPT_CASE_INSENSITIVE_PROPERTIES, true)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
        .enable(EnumFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL)
        .build();
  }

  private final String apiKey;
  private static Challenges challenges;
  private static Date refreshDate = null;

  public static Wovp create(@NonNull String apiKey) {
    return new Wovp(apiKey);
  }


  private Wovp(String apiKey) {
    this.apiKey = apiKey;
  }

  public static List<WovpPlayer> getPlayers() {
    return new ArrayList<>(players.values());
  }

  public static WovpPlayer getPlayer(@NonNull String id) {
    return players.get(id);
  }

  public static void clearCache() {
    players.clear();
  }

  /**
   * Removes the cached players whose API key is not one of the given keys anymore.
   */
  public static void retainPlayers(@NonNull Collection<String> apiKeys) {
    players.values().removeIf(player -> !apiKeys.contains(player.getApiKey()));
  }

  /**
   * The cached player of the given API key, null if the key has not been validated (yet).
   */
  @Nullable
  public static WovpPlayer getPlayerForApiKey(@Nullable String apiKey) {
    if (apiKey == null) {
      return null;
    }
    return players.values().stream().filter(player -> apiKey.equals(player.getApiKey())).findFirst().orElse(null);
  }

  /**
   * @return the time until no requests are sent to WOVP because it has answered with "Too many requests",
   * null if requests are not blocked.
   */
  @Nullable
  public static Instant getBlockedUntil() {
    Instant until = blockedUntil;
    if (until != null && until.isAfter(Instant.now())) {
      return until;
    }
    return null;
  }

  /**
   * @return true if WOVP has rejected the key recently, so automatic requests do not send it again.
   */
  public static boolean isRejected(@Nullable String apiKey) {
    return apiKey != null && getRejection(apiKey) != null;
  }

  /**
   * The HTTP status WOVP has rejected the key with recently, 0 if it has not been rejected.
   */
  public static int getRejectedStatusCode(@Nullable String apiKey) {
    Rejection rejection = apiKey != null ? getRejection(apiKey) : null;
    return rejection != null ? rejection.statusCode() : 0;
  }

  @Nullable
  private static Rejection getRejection(@NonNull String apiKey) {
    Rejection rejection = rejectedKeys.get(apiKey);
    if (rejection != null && rejection.time().plus(REJECTED_KEY_MEMO_DURATION).isBefore(Instant.now())) {
      rejectedKeys.remove(apiKey);
      return null;
    }
    return rejection;
  }

  private static void checkBlocked() throws WovpRequestException {
    Instant until = getBlockedUntil();
    if (until != null) {
      throw new WovpRequestException(TOO_MANY_REQUESTS, "WOVP answered \"Too many requests\", no requests are sent until " + until + ".", until);
    }
  }

  /**
   * Blocks all requests for the time given by the Retry-After header (seconds or HTTP date), 10 minutes without it.
   */
  static Instant block(@Nullable String retryAfter) {
    Duration duration = parseRetryAfter(retryAfter);
    Instant until = Instant.now().plus(duration);
    Instant current = blockedUntil;
    if (current == null || current.isBefore(until)) {
      blockedUntil = until;
    }
    LOG.warn("WOVP answered \"Too many requests\" (Retry-After: {}), all WOVP requests are paused until {}.", retryAfter, blockedUntil);
    return blockedUntil;
  }

  static Duration parseRetryAfter(@Nullable String retryAfter) {
    Duration duration = null;
    if (!StringUtils.isBlank(retryAfter)) {
      String value = retryAfter.trim();
      try {
        duration = Duration.ofSeconds(Long.parseLong(value));
      }
      catch (NumberFormatException e) {
        try {
          duration = Duration.between(Instant.now(), ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
        }
        catch (Exception ex) {
          LOG.warn("Invalid WOVP Retry-After header \"{}\"", value);
        }
      }
    }
    if (duration == null || duration.isNegative() || duration.isZero()) {
      return DEFAULT_BLOCK_DURATION;
    }
    return duration.compareTo(MAX_BLOCK_DURATION) > 0 ? MAX_BLOCK_DURATION : duration;
  }

  private void handleStatusCode(int statusCode) {
    if (statusCode == 401 || statusCode == 403) {
      rejectedKeys.put(apiKey, new Rejection(Instant.now(), statusCode));
    }
  }

  public Challenges getChallenges(boolean forceReload) throws Exception {
    if (challenges == null || forceReload || refreshDate == null || !DateUtils.isSameDay(new Date(), refreshDate)) {
      refreshDate = new Date();
      Search search = new Search();
      String json = objectMapper.writeValueAsString(search);
      challenges = doPost(json, Challenges.class, CHALLENGES_URL);
      if (challenges != null && challenges.getItems() != null) {
        // unknown (null) or not yet supported challenge types are hidden
        challenges.getItems().removeIf(c -> c.getChallengeTypeCode() == null || !c.getChallengeTypeCode().isSupported());
      }
    }
    return challenges;
  }

  /**
   * @throws IOException if WOVP has answered one of the requests with errors, no score has been submitted then.
   */
  public void submitScore(@NonNull File screenshots, @NonNull String challengeId, long score, @Nullable String message, @NonNull ScoreSubmitMetadata scoreSubmitMetadata) throws Exception {
    long start = System.currentTimeMillis();
    UploadResponse uploadResponse = submitPhoto(screenshots);
    if (uploadResponse == null || uploadResponse.getData() == null) {
      throw new IOException("WOVP returned no result for the screenshot upload.");
    }
    checkErrors(uploadResponse);

    LOG.info("Resolved temporary photo id {}", uploadResponse.getData().getPhotoTempId());
    ScoreSubmit scoreSubmit = new ScoreSubmit();
    scoreSubmit.setMetadata(scoreSubmitMetadata);
    scoreSubmit.setScore(score);
    scoreSubmit.setNote(message);
    scoreSubmit.setPlayingPlatform(0);
    scoreSubmit.setChallengeId(challengeId);
    scoreSubmit.setPlayingPlatform(scoreSubmitMetadata.getPlatform());
    scoreSubmit.setPhotoTempId(uploadResponse.getData().getPhotoTempId());

    String json = objectMapper.writeValueAsString(scoreSubmit);
    checkErrors(doPost(json, UploadResponse.class, SCORE_SUBMIT_URL));
    long duration = System.currentTimeMillis() - start;
    LOG.info("WOVP score submission finished, submitted score of {}, took {}ms.", score, duration);
  }

  /**
   * WOVP reports rejected submissions with HTTP 200 and a list of errors.
   */
  static void checkErrors(@Nullable UploadResponse response) throws IOException {
    if (response != null && response.getData() != null) {
      List<String> errors = response.getData().getErrors();
      if (errors != null && !errors.isEmpty()) {
        throw new IOException(String.join(", ", errors));
      }
    }
  }

  /**
   * Uploads the telemetry log of a patched table. WOVP links it to the player and the score submitted before.
   */
  public void submitLog(@NonNull String fileName, @NonNull String content, @NonNull String challengeId) throws Exception {
    checkBlocked();
    String json = objectMapper.writeValueAsString(Map.of("challengeId", challengeId, "fileName", fileName, "content", content));
    HttpResponse<String> response = send(json, LOGS_URL);
    //the key has just been accepted for the score, so a 401/403 does not mark it as rejected here
    if (response.statusCode() < 200 || response.statusCode() > 299) {
      throw new WovpRequestException(response.statusCode(), "WOVP log upload failed with code " + response.statusCode()
          + " [" + StringUtils.abbreviate(response.body(), 500) + "]");
    }
  }

  private UploadResponse submitPhoto(File screenshot) throws Exception {
    checkBlocked();
    RequestConfig requestConfig = RequestConfig.custom()
        .setConnectTimeout(Timeout.ofSeconds(CONNECT_TIMEOUT.toSeconds()))
        .setResponseTimeout(Timeout.ofSeconds(REQUEST_TIMEOUT.toSeconds()))
        .build();

    try (CloseableHttpClient httpclient = HttpClients.custom().setDefaultRequestConfig(requestConfig).build()) {
      HttpPost httppost = new HttpPost(SCORE_PHOTO_URL);

      HttpEntity entity = MultipartEntityBuilder.create()
          .addBinaryBody("file", screenshot, ContentType.APPLICATION_OCTET_STREAM, screenshot.getName())
          .build();

      httppost.setEntity(entity);
      httppost.setHeader("X-Client-ID", "vpin-studio");
      httppost.setHeader("Authorization", "Bearer " + apiKey);

        return httpclient.execute(httppost, response -> {
            HttpEntity responseEntity = response.getEntity();
            String body = EntityUtils.toString(responseEntity, "UTF-8");

            if (response.getCode() == TOO_MANY_REQUESTS) {
                org.apache.hc.core5.http.Header header = response.getFirstHeader("Retry-After");
                Instant until = block(header != null ? header.getValue() : null);
                throw new WovpRequestException(TOO_MANY_REQUESTS, "WOVP image upload failed, WOVP answered \"Too many requests\". No requests are sent until " + until + ".", until);
            }
            if (response.getCode() != 200) {
                handleStatusCode(response.getCode());
                throw new WovpRequestException(response.getCode(), "WOVP image upload failed with code " + response.getCode());
            }

            return objectMapper.readValue(body, UploadResponse.class);
        });
    }
    catch (Exception e) {
      LOG.error("Failed to post score image to wovp: {}", e.getMessage(), e);
      throw e;
    }
  }

  /**
   * Validates the key, unless WOVP has rejected it recently: rejected keys count towards WOVP's brute-force limit.
   */
  public ApiKeyValidationResponse validateKey() {
    return validateKey(false);
  }

  /**
   * @param force sends the key even if WOVP has rejected it recently, used for an explicit test by the user.
   *              Nothing is sent while WOVP blocks requests, see {@link #getBlockedUntil()}.
   */
  public ApiKeyValidationResponse validateKey(boolean force) {
    ApiKeyValidationResponse r = new ApiKeyValidationResponse();
    if (apiKey != null) {
      Instant until = getBlockedUntil();
      if (until != null) {
        LOG.info("Skipped WOVP API key validation, WOVP requests are paused until {}.", until);
        r.setSuccess(false);
        r.setStatusCode(TOO_MANY_REQUESTS);
        r.setBlockedUntil(Date.from(until));
        return r;
      }

      Rejection rejection = force ? null : getRejection(apiKey);
      if (rejection != null) {
        LOG.info("Skipped WOVP API key validation, the key has been rejected at {} (HTTP {}).", rejection.time(), rejection.statusCode());
        r.setSuccess(false);
        r.setStatusCode(rejection.statusCode());
        return r;
      }

      HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
      String json = "{\"apikey\": \"" + apiKey + "\"}";

      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(VALIDATION_URL))
          .header("Content-Type", "application/json")
          .header("X-Client-ID", "vpin-studio")
          .timeout(REQUEST_TIMEOUT)
          .POST(HttpRequest.BodyPublishers.ofString(json))
          .build();

      try {
        // Send the request and get the response
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        String responseJson = response.body();

        if (response.statusCode() != 200) {
          LOG.warn("WOVP API key validation failed with status code {}{}: {}", response.statusCode(),
              response.statusCode() == TOO_MANY_REQUESTS ? " (too many requests)" : "", StringUtils.abbreviate(responseJson, 500));
          r.setSuccess(false);
          r.setStatusCode(response.statusCode());
          if (response.statusCode() == TOO_MANY_REQUESTS) {
            r.setBlockedUntil(Date.from(block(response.headers().firstValue("Retry-After").orElse(null))));
          }
          else {
            handleStatusCode(response.statusCode());
          }
          return r;
        }
        rejectedKeys.remove(apiKey);

        r = objectMapper.readValue(responseJson, ApiKeyValidationResponse.class);

        WovpPlayer player = new WovpPlayer();
        player.setId(r.getUserId());
        player.setName(r.getName());
        player.setApiKey(apiKey);
        players.put(player.getId(), player);

        LOG.info("Validated WOVP player \"{}\"", player.getName());
        return r;
      }
      catch (Exception e) {
        LOG.error("Failed to validate WOVP API key: {}", e.getMessage(), e);
        r.setErrorMessage(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
      }
    }

    r.setSuccess(false);
    return r;
  }

  private <T> T doPost(String json, Class<T> clazz, String url) throws Exception {
    checkBlocked();
    try {
      HttpResponse<String> response = send(json, url);
      String responseJson = response.body();
      if (response.statusCode() != 200) {
        handleStatusCode(response.statusCode());
        throw new WovpRequestException(response.statusCode(), "WOVP return status code " + response.statusCode() + " [" + responseJson + "]");
      }

      return objectMapper.readValue(responseJson, clazz);
    }
    catch (WovpRequestException e) {
      LOG.warn("WOVP request to {} failed: {}", url, e.getMessage());
      throw e;
    }
    catch (Exception e) {
      LOG.error("Failed to send wovp request: {}", e.getMessage(), e);
      throw e;
    }
  }

  private HttpResponse<String> send(String json, String url) throws Exception {
    HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create(url))
        .header("Content-Type", "application/json")
        .header("X-Client-ID", "vpin-studio")
        .header("Authorization", "Bearer " + apiKey)
        .timeout(REQUEST_TIMEOUT)
        .POST(HttpRequest.BodyPublishers.ofString(json))
        .build();

    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() == TOO_MANY_REQUESTS) {
      Instant until = block(response.headers().firstValue("Retry-After").orElse(null));
      throw new WovpRequestException(TOO_MANY_REQUESTS, "WOVP answered \"Too many requests\", no requests are sent until " + until + ".", until);
    }
    return response;
  }
}
