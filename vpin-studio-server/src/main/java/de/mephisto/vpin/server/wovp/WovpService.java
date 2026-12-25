package de.mephisto.vpin.server.wovp;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.connectors.wovp.Wovp;
import de.mephisto.vpin.connectors.wovp.WovpRequestException;
import de.mephisto.vpin.connectors.wovp.models.*;
import de.mephisto.vpin.connectors.wovp.patcher.WovpTelemetryLog;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionScore;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.restclient.wovp.ScoreSubmit;
import de.mephisto.vpin.restclient.wovp.WOVPSettings;
import de.mephisto.vpin.restclient.wovp.WovpStatus;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.competitions.wovp.WOVPCompetitionSynchronizer;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerLifecycleListener;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.recorder.ScreenshotService;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class WovpService implements InitializingBean, PreferenceChangedListener, PlayerLifecycleListener {
  private final static Logger LOG = LoggerFactory.getLogger(WovpService.class);

  private static final Duration SYNC_INTERVAL = Duration.ofMinutes(60);

  @Autowired
  private ThreadPoolTaskScheduler scheduler;

  @Autowired
  private GameCachingService gameCachingService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private WOVPCompetitionSynchronizer wovpCompetitionSynchronizer;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameStatusService gameStatusService;

  @Autowired
  private ScreenshotService screenshotService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private PlayerService playerService;

  private WOVPSettings wovpSettings;

  /**
   * The enabled API keys at the last check, see {@link #onApiKeysChanged()}.
   */
  private Set<String> knownApiKeys = new HashSet<>();

  /**
   * An API key and its owner: a VPin Studio player or, for a key of an older version that is not assigned to a
   * player yet, the slot (1-5) of the WOVP settings.
   */
  record ApiKeyEntry(@NonNull String apiKey, @Nullable Player player, int index, boolean enabled) {
  }

  /**
   * The API keys of the players (the default player first, then by name), followed by the keys of the WOVP settings
   * that are not assigned to a player.
   *
   * @param includeDisabled includes the disabled keys of the settings
   */
  List<ApiKeyEntry> getApiKeyEntries(boolean includeDisabled) {
    List<ApiKeyEntry> entries = new ArrayList<>();
    Set<String> playerKeys = new HashSet<>();
    List<Player> players = new ArrayList<>(playerService.getBuildInPlayers());
    //stable sort, the players are sorted by name
    players.sort(Comparator.comparing(player -> !player.isAdministrative()));
    for (Player player : players) {
      String apiKey = StringUtils.trimToNull(player.getWovpApiKey());
      if (apiKey != null) {
        entries.add(new ApiKeyEntry(apiKey, player, 0, true));
        playerKeys.add(apiKey);
      }
    }

    for (int index = 1; index <= 5; index++) {
      String apiKey = StringUtils.trimToNull(wovpSettings.getApiKey(index));
      boolean enabled = wovpSettings.isApiKeyEnabled(index);
      if (apiKey != null && !playerKeys.contains(apiKey) && (enabled || includeDisabled)) {
        entries.add(new ApiKeyEntry(apiKey, null, index, enabled));
      }
    }
    return entries;
  }

  private Set<String> getEnabledApiKeys() {
    return getApiKeyEntries(false).stream().map(ApiKeyEntry::apiKey).collect(Collectors.toCollection(HashSet::new));
  }

  /**
   * Validates the key, a key that WOVP has rejected recently is not sent again.
   */
  public ApiKeyValidationResponse validateKey(@Nullable String apiKey) {
    return validateKey(apiKey, false);
  }

  /**
   * @param force sends the key even if WOVP has rejected it recently (explicit test by the user)
   */
  public ApiKeyValidationResponse validateKey(@Nullable String apiKey, boolean force) {
    if (StringUtils.isEmpty(apiKey)) {
      ApiKeyValidationResponse response = new ApiKeyValidationResponse();
      response.setSuccess(false);
      return response;
    }

    Wovp wovp = Wovp.create(apiKey);
    return wovp.validateKey(force);
  }

  /**
   * The first enabled API key that WOVP has not rejected recently: rejected keys count towards WOVP's brute-force
   * protection, which blocks all requests of this IP for 10 minutes.
   */
  @Nullable
  private String getRequestApiKey() {
    List<ApiKeyEntry> entries = getApiKeyEntries(false);
    for (ApiKeyEntry entry : entries) {
      if (!Wovp.isRejected(entry.apiKey())) {
        return entry.apiKey();
      }
    }
    return entries.isEmpty() ? null : entries.getFirst().apiKey();
  }

  /**
   * The localized error message of a failed request, explains the pause of all requests after a "Too many requests".
   */
  private static String getRequestErrorMessage(@NonNull Exception e, @NonNull String messageKey) {
    if (e instanceof WovpRequestException wovpException && wovpException.isTooManyRequests() && wovpException.getBlockedUntil() != null) {
      LocalTime time = LocalTime.ofInstant(wovpException.getBlockedUntil(), ZoneId.systemDefault()).truncatedTo(ChronoUnit.MINUTES);
      return ServerMessages.msg("wovp.error.too_many_requests", time.format(DateTimeFormatter.ofPattern("HH:mm")));
    }
    return ServerMessages.msg(messageKey, e.getMessage());
  }

  /**
   * @param validate validates all enabled API keys against WOVP, this refreshes the player cache too
   */
  public WovpStatus getStatus(boolean validate) {
    WOVPSettings settings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
    wovpSettings = settings;
    List<ApiKeyEntry> entries = getApiKeyEntries(false);
    WovpStatus status = new WovpStatus();
    status.setEnabled(settings.isEnabled());
    status.setApiKeySet(!entries.isEmpty());

    if (validate && settings.isEnabled()) {
      for (ApiKeyEntry entry : entries) {
        ApiKeyValidationResponse response = validateKey(entry.apiKey());
        WovpStatus.WovpApiKeyStatus keyStatus = createKeyStatus(entry);
        keyStatus.setValid(response.isSuccess());
        keyStatus.setPlayerName(response.getName());
        keyStatus.setPlayerId(response.getUserId());
        keyStatus.setStatusCode(response.getStatusCode());
        keyStatus.setErrorMessage(response.getErrorMessage());
        status.getApiKeys().add(keyStatus);
      }
    }

    status.setSyncError(wovpCompetitionSynchronizer.getLastSyncError());
    status.setSyncErrorStatusCode(wovpCompetitionSynchronizer.getLastSyncErrorStatusCode());
    status.setSyncDate(wovpCompetitionSynchronizer.getLastSyncDate());
    Instant blockedUntil = Wovp.getBlockedUntil();
    status.setBlockedUntil(blockedUntil != null ? Date.from(blockedUntil) : null);
    return status;
  }

  /**
   * The WOVP accounts of all API keys (of the players and the unassigned ones of the settings, disabled ones included)
   * as known from the last validation: no request is sent to WOVP.
   * A key that has neither been validated nor rejected yet is returned as not valid with status code 0.
   */
  public List<WovpStatus.WovpApiKeyStatus> getApiKeyPlayers() {
    List<WovpStatus.WovpApiKeyStatus> result = new ArrayList<>();
    for (ApiKeyEntry entry : getApiKeyEntries(true)) {
      WovpStatus.WovpApiKeyStatus keyStatus = createKeyStatus(entry);
      WovpPlayer account = Wovp.getPlayerForApiKey(entry.apiKey());
      if (account != null) {
        keyStatus.setValid(true);
        keyStatus.setPlayerName(account.getName());
        keyStatus.setPlayerId(account.getId());
      }
      else {
        keyStatus.setStatusCode(Wovp.getRejectedStatusCode(entry.apiKey()));
      }
      result.add(keyStatus);
    }
    return result;
  }

  private static WovpStatus.WovpApiKeyStatus createKeyStatus(ApiKeyEntry entry) {
    WovpStatus.WovpApiKeyStatus keyStatus = new WovpStatus.WovpApiKeyStatus();
    keyStatus.setIndex(entry.index());
    keyStatus.setDisabled(!entry.enabled());
    if (entry.player() != null) {
      keyStatus.setStudioPlayerId(entry.player().getId());
      keyStatus.setStudioPlayerName(entry.player().getName());
    }
    return keyStatus;
  }

  /**
   * Assigns the API key of a slot of the WOVP settings to a VPin Studio player and removes it from the settings.
   */
  public boolean assignApiKey(int index, long playerId) throws Exception {
    WOVPSettings settings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
    String apiKey = StringUtils.trimToNull(settings.getApiKey(index));
    Player player = playerService.getBuildInPlayer(playerId);
    if (apiKey == null || player == null) {
      return false;
    }
    player.setWovpApiKey(apiKey);
    playerService.save(player);
    settings.setApiKey(index, null);
    settings.setApiKeyEnabled(index, true);
    preferencesService.savePreference(settings);
    LOG.info("Assigned the WOVP API key of slot {} to {}", index, player);
    return true;
  }

  @Nullable
  public WovpPlayer getPlayer(@Nullable String userId) {
    return userId != null ? Wovp.getPlayer(userId) : null;
  }

  /**
   * The API key to submit with: the key of the VPin Studio player, otherwise the key of the WOVP account
   * (a key that is not assigned to a player). A player sent by a client does not carry the key.
   */
  @Nullable
  private String getApiKey(@NonNull WovpPlayer wovpPlayer) {
    if (!StringUtils.isEmpty(wovpPlayer.getApiKey())) {
      return wovpPlayer.getApiKey();
    }
    if (wovpPlayer.getStudioPlayerId() != null) {
      Player player = playerService.getBuildInPlayer(wovpPlayer.getStudioPlayerId());
      return player != null ? StringUtils.trimToNull(player.getWovpApiKey()) : null;
    }
    WovpPlayer account = getPlayer(wovpPlayer.getId());
    return account != null ? account.getApiKey() : null;
  }

  /**
   * The challenge of the game. The matched table wins, but the same table version may be installed for other emulators too.
   */
  static Optional<Competition> findCompetition(@NonNull List<Competition> weeklyCompetitions, @NonNull Game game) {
    Optional<Competition> competition = weeklyCompetitions.stream().filter(c -> c.getGameId() == game.getId()).findFirst();
    if (competition.isPresent() || StringUtils.isEmpty(game.getExtTableId()) || StringUtils.isEmpty(game.getExtTableVersionId())) {
      return competition;
    }
    return weeklyCompetitions.stream()
        .filter(c -> c.getGameId() > 0 && game.getExtTableId().equals(c.getVpsTableId()) && game.getExtTableVersionId().equals(c.getVpsTableVersionId()))
        .findFirst();
  }

  public ScoreSubmit submitScore(@NonNull WovpPlayer wovpPlayer, @Nullable String message, boolean simulate) {
    return submitScore(wovpPlayer, message, simulate, -1);
  }

  /**
   * @param gameId the game to simulate the submit for, used instead of the active game when it is set and the submit
   *               is only simulated (e.g. for the pause menu test, where no game is running).
   *               A real submit always requires an active game.
   */
  public ScoreSubmit submitScore(@NonNull WovpPlayer wovpPlayer, @Nullable String message, boolean simulate, int gameId) {
    ScoreSubmit result = new ScoreSubmit();
    if (!wovpSettings.isEnabled()) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "WOVP not enabled");
      result.setErrorMessage(ServerMessages.msg("wovp.error.disabled"));
      return result;
    }

    if (!wovpSettings.isUseScoreSubmitter()) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "Score submitter not enabled");
      result.setErrorMessage(ServerMessages.msg("wovp.error.submitter_disabled"));
      return result;
    }

    String apiKey = getApiKey(wovpPlayer);
    if (StringUtils.isEmpty(apiKey)) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "No API key set.");
      result.setErrorMessage(ServerMessages.msg("wovp.error.no_api_key"));
      return result;
    }

    int submitGameId = -1;
    if (simulate && gameId > 0) {
      submitGameId = gameId;
    }
    else {
      GameStatus status = gameStatusService.getStatus();
      if (status != null) {
        submitGameId = status.getGameId();
      }
    }

    Game game = submitGameId >= 0 ? gameService.getGame(submitGameId) : null;
    if (game == null) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "No active game found.");
      result.setErrorMessage(ServerMessages.msg("wovp.error.no_active_game"));
      return result;
    }

    List<Competition> weeklyCompetitions = competitionService.getWeeklyCompetitions();
    Optional<Competition> competition = findCompetition(weeklyCompetitions, game);
    if (competition.isEmpty()) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "No matching challenge found for this game.");
      result.setErrorMessage(ServerMessages.msg("wovp.error.no_challenge"));
      return result;
    }


    Wovp wovp = Wovp.create(apiKey);
    Challenges challenges = null;
    try {
      challenges = wovp.getChallenges(!simulate);
    }
    catch (Exception e) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "Fetching challenges failed: " + e.getMessage());
      result.setErrorMessage(getRequestErrorMessage(e, "wovp.error.fetch_failed"));
      return result;
    }

    if (challenges == null) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "Fetching challenges failed.");
      result.setErrorMessage(ServerMessages.msg("wovp.error.sync_failed"));
      return result;
    }

    Optional<Challenge> challenge = challenges.getItems().stream().filter(c -> c.getId().equals(competition.get().getUuid())).findFirst();
    if (challenge.isEmpty()) {
      SLOG.info("[WOVP simulate=" + simulate + "] " + "Challenge synchronization failed.");
      result.setErrorMessage(ServerMessages.msg("wovp.error.sync_failed"));
      return result;
    }

    Optional<ScoreBoardItem> first = challenge.get().getScoreBoard().getItems().stream().filter(s -> s.getValues().getUserId().equals(wovpPlayer.getId())).findFirst();
    if (first.isPresent()) {
      ScoreBoardItemPositionValues item = first.get().getValues();
      result.setLatestScore((long) item.getScore());
      result.setPlayerName(item.getParticipantName());
    }

    if (!simulate) {
      File screenshotFile = screenshotService.getScreenshotFile(null);
      if (screenshotFile == null || !screenshotFile.exists()) {
        SLOG.info("[WOVP simulate=" + simulate + "] " + "No matching screenshot found.");
        result.setErrorMessage(ServerMessages.msg("wovp.error.no_screenshot"));
        return result;
      }

      try {
        wovp.submitScore(screenshotFile, challenge.get().getId(), 0, message, getMetadata(game));
        submitTelemetryLog(wovp, challenge.get().getId());
        LOG.info("[WOVP simulate={}] WOVP score submit finished. Submitted a score for {}", simulate, wovpPlayer.getName());
        SLOG.info("[WOVP simulate=" + simulate + "] " + "WOVP score submit finished. Submitted a score for " + wovpPlayer.getName());
      }
      catch (Exception e) {
        SLOG.info("[WOVP simulate=" + simulate + "] " + "Failed to submit WOVP highscore: " + e.getMessage());
        LOG.error("Failed to submit WOVP highscore: {}", e.getMessage(), e);
        result.setErrorMessage(getRequestErrorMessage(e, "wovp.error.submit_failed"));
        return result;
      }
    }

    return result;
  }

  /**
   * Sends the telemetry log of the active game after its score has been submitted.
   * The upload runs in the background and never affects the result of the score submission.
   */
  private void submitTelemetryLog(@NonNull Wovp wovp, @NonNull String challengeId) {
    try {
      OffsetDateTime started = gameStatusService.getStatus().getStarted();
      File logFile = started != null ? WovpTelemetryLog.find(WovpTelemetryLog.LOG_FOLDER, started.toInstant()) : null;
      if (logFile == null) {
        SLOG.info("[WOVP] No telemetry log found for the active game.");
        return;
      }

      //the script only writes base64 encoded lines
      String content = Files.readString(logFile.toPath(), StandardCharsets.ISO_8859_1);
      Thread.ofVirtual().name("WOVP Log Upload").start(() -> {
        try {
          wovp.submitLog(logFile.getName(), content, challengeId);
          LOG.info("Submitted WOVP telemetry log {}", logFile.getAbsolutePath());
        }
        catch (Exception e) {
          LOG.warn("Failed to submit WOVP telemetry log {}: {}", logFile.getAbsolutePath(), e.getMessage());
        }
      });
    }
    catch (Exception e) {
      LOG.warn("Failed to read the WOVP telemetry log: {}", e.getMessage(), e);
    }
  }

  private ScoreSubmitMetadata getMetadata(@NonNull Game game) {
    PauseMenuSettings pauseMenuSettings = preferencesService.getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);

    ScoreSubmitMetadata metadata = new ScoreSubmitMetadata();
    metadata.setVpinStudioVersion(systemService.getVersion());
    metadata.setVpxFile(game.getGameFileName());
    metadata.setRom(game.getRom());
    metadata.setPlatform(pauseMenuSettings.getMultiScreenIds().size() == 1 ? 1 : 0);
    return metadata;
  }

  public List<CompetitionScore> getWeeklyScores(@NonNull String uuid) {
    try {
      String anyApiKey = getRequestApiKey();
      if (anyApiKey != null) {
        Wovp wovp = Wovp.create(anyApiKey);
        //while WOVP blocks requests, the cached challenges are shown
        Challenges challenges = wovp.getChallenges(Wovp.getBlockedUntil() == null);
        if (challenges == null) {
          LOG.warn("No WOVP challenges returned, the scores of challenge {} are not available.", uuid);
          return Collections.emptyList();
        }
        Optional<Challenge> first = challenges.getItems().stream().filter(c -> c.getId().equals(uuid)).findFirst();
        if (first.isPresent()) {
          Challenge challenge = first.get();
          List<ScoreBoardItem> items = challenge.getScoreBoard().getItems();
          return items.stream().map(item -> toCompetitionScore(challenge, item)).collect(Collectors.toList());
        }
        LOG.warn("WOVP challenge {} not found in the {} active challenges.", uuid, challenges.getItems().size());
      }
      else {
        LOG.warn("No valid WOVP API key, the scores of challenge {} are not available.", uuid);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to load weekly scores: {}", e.getMessage(), e);
    }
    return Collections.emptyList();
  }

  private CompetitionScore toCompetitionScore(Challenge challenge, ScoreBoardItem item) {
    ScoreBoardItemPositionValues values = item.getValues();
    BackglassImage backglassImage = challenge.getPinballTable().getBackglassImage();
    String backgroundImageUrl = null;
    if (backglassImage != null) {
      backgroundImageUrl = backglassImage.getMediumVariant().getUrl();
    }

    CompetitionScore score = new CompetitionScore();
    score.setChallengeImageUrl(backgroundImageUrl);
    //WOVP does not return a country for every participant
    if (!StringUtils.isEmpty(values.getParticipantCountryCode())) {
      score.setFlagUrl("https://www.vpin-mania.net/flags/" + values.getParticipantCountryCode().toLowerCase() + ".png");
    }
    score.setAvatarUrl(values.getParticipantProfilePicture());
    score.setLeague(values.getParticipantDivision());
    score.setRank(values.getPosition());
    score.setParticipantName(values.getParticipantName());
    score.setUserId(values.getUserId());
    score.setScore(values.getScore());
    score.setParticipantCountryCode(values.getParticipantCountryCode());
    score.setPlatform(values.getParticipantPlayingPlatform());
    score.setParticipantId(values.getParticipantId());
    score.setPending(values.isPending());
    score.setNote(values.getApprovalNote());
    score.setMyScore(getPlayer(values.getUserId()) != null);
    return score;
  }

  public boolean isScoreSubmitEnabled() {
    return isScoreSubmitEnabled(-1);
  }

  /**
   * @param gameId the game to check, the active game is used if not set.
   */
  public boolean isScoreSubmitEnabled(int gameId) {
    wovpSettings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
    List<WovpPlayer> players = getPlayers();
    if (!players.isEmpty()) {
      ScoreSubmit scoreSubmit = submitScore(players.getFirst(), null, true, gameId);
      return scoreSubmit.getErrorMessage() == null;
    }
    return false;
  }

  /**
   * The WOVP service does not need to return a specific value for the sync result.
   * The weekly competitions should remain abstract from the specific competition organizer.
   */
  public boolean synchronize(boolean forceReload) {
    return wovpCompetitionSynchronizer.synchronizeWovp(getRequestApiKey(), forceReload);
  }

  /**
   * The players that can submit scores: the VPin Studio players with a validated API key (named after the Studio
   * player, the default player first), followed by the WOVP accounts of the keys that are not assigned to a player.
   */
  public List<WovpPlayer> getPlayers() {
    List<WovpPlayer> players = new ArrayList<>();
    for (ApiKeyEntry entry : getApiKeyEntries(false)) {
      WovpPlayer account = Wovp.getPlayerForApiKey(entry.apiKey());
      if (account == null) {
        continue;
      }
      WovpPlayer player = new WovpPlayer();
      player.setId(account.getId());
      player.setApiKey(entry.apiKey());
      player.setAccountName(account.getName());
      if (entry.player() != null) {
        player.setStudioPlayerId(entry.player().getId());
        player.setName(entry.player().getName());
      }
      else {
        player.setName(account.getName());
      }
      players.add(player);
    }
    return players;
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.WOVP_SETTINGS.equals(propertyName)) {
      wovpSettings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
      onApiKeysChanged();
      new Thread(() -> {
        synchronize(false);
      }).start();
    }
  }

  @Override
  public void playerCreated(@NonNull Player player) {
    if (!wovpSettings.isLegacyKeysMigrated()) {
      //the legacy keys could not be assigned while there was no player, the validation may need a request to WOVP
      Thread.ofVirtual().name("WOVP Key Migration").start(() -> {
        migrateLegacyApiKeys();
        onApiKeysChanged();
      });
      return;
    }
    onApiKeysChanged();
  }

  @Override
  public void playerUpdated(@NonNull Player player) {
    onApiKeysChanged();
  }

  @Override
  public void playerDeleted(@NonNull Player player) {
    onApiKeysChanged();
  }

  /**
   * Only new API keys are validated with WOVP, since every validation counts towards WOVP's request limits.
   * The accounts of removed keys are dropped.
   */
  synchronized void onApiKeysChanged() {
    Set<String> apiKeys = getEnabledApiKeys();
    if (apiKeys.equals(knownApiKeys)) {
      return;
    }
    knownApiKeys = apiKeys;
    Wovp.retainPlayers(apiKeys);
    validateUnresolvedKeys();
  }

  /**
   * The tables of the weekly competitions and the tables that still carry a weekly competition id.
   */
  private Set<Integer> getWeeklyCompetitionGameIds() {
    Set<Integer> gameIds = new HashSet<>();
    try {
      for (Competition competition : competitionService.getWeeklyCompetitions()) {
        if (competition.getGameId() > 0) {
          gameIds.add(competition.getGameId());
        }
      }
      gameIds.addAll(frontendService.getCompetedGamesIds(CompetitionType.WEEKLY));
    }
    catch (Exception e) {
      LOG.error("Failed to determine the WOVP competition tables: {}", e.getMessage(), e);
    }
    return gameIds;
  }

  /**
   * Validates the keys without a player yet, e.g. because WOVP blocked the requests when the settings were saved.
   * Keys rejected by WOVP are not sent again, see {@link Wovp#isRejected(String)}.
   */
  private void validateUnresolvedKeys() {
    Set<String> resolvedKeys = Wovp.getPlayers().stream().map(WovpPlayer::getApiKey).collect(Collectors.toSet());
    for (String apiKey : getEnabledApiKeys()) {
      if (!resolvedKeys.contains(apiKey)) {
        validateKey(apiKey);
      }
    }
  }

  /**
   * Older versions stored up to five API keys in the WOVP settings, without a player. A single key is assigned to the
   * default player (or to the only player), several keys to the VPin Studio players whose names match the WOVP
   * accounts: keys that can not be matched stay in the settings until they are assigned in the preferences.
   * Runs until all keys could be checked once.
   */
  void migrateLegacyApiKeys() {
    try {
      WOVPSettings settings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
      if (settings.isLegacyKeysMigrated()) {
        return;
      }

      List<Player> players = playerService.getBuildInPlayers();
      List<Integer> slots = new ArrayList<>();
      for (int index = 1; index <= 5; index++) {
        if (!StringUtils.isBlank(settings.getApiKey(index))) {
          slots.add(index);
        }
      }

      //without a player nothing can be assigned yet: the migration is repeated when the first player is created
      boolean complete = !players.isEmpty() || slots.isEmpty();
      for (int index : slots) {
        String apiKey = settings.getApiKey(index).trim();
        boolean assigned = players.stream().anyMatch(player -> apiKey.equals(StringUtils.trimToNull(player.getWovpApiKey())));
        if (assigned) {
          settings.setApiKey(index, null);
          settings.setApiKeyEnabled(index, true);
          continue;
        }
        //a disabled key is not assigned automatically, assigning it enables it
        if (!settings.isApiKeyEnabled(index)) {
          continue;
        }

        List<Player> candidates = players.stream().filter(player -> StringUtils.isBlank(player.getWovpApiKey())).toList();
        Player match = null;
        if (slots.size() == 1) {
          //the only key belongs to the default player, or to the only player if there is no default player
          match = candidates.stream().filter(Player::isAdministrative).findFirst()
              .orElse(players.size() == 1 && !candidates.isEmpty() ? candidates.getFirst() : null);
        }
        if (match == null && !candidates.isEmpty() && !(slots.size() == 1 && players.size() == 1)) {
          ApiKeyValidationResponse response = validateKey(apiKey);
          if (response.isSuccess()) {
            match = WovpPlayerMatcher.match(response.getFirstName(), response.getLastName(), candidates);
          }
          else if (response.getStatusCode() == 0 || response.getStatusCode() == 429) {
            //WOVP not reachable or blocking: try again on the next start
            complete = false;
          }
        }

        if (match != null) {
          match.setWovpApiKey(apiKey);
          playerService.save(match);
          settings.setApiKey(index, null);
          settings.setApiKeyEnabled(index, true);
          LOG.info("Assigned the WOVP API key of slot {} to {}", index, match);
        }
        else {
          LOG.info("The WOVP API key of slot {} could not be assigned to a player, it has to be assigned in the preferences.", index);
        }
      }

      settings.setLegacyKeysMigrated(complete);
      preferencesService.savePreference(settings, true);
      wovpSettings = settings;
    }
    catch (Exception e) {
      LOG.error("Failed to assign the WOVP API keys to the players: {}", e.getMessage(), e);
    }
  }

  public boolean clearCache() {
    Wovp.clearCache();
    wovpSettings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
    knownApiKeys = getEnabledApiKeys();
    for (String apiKey : knownApiKeys) {
      validateKey(apiKey);
    }
    return true;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    wovpSettings = preferencesService.getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
    preferencesService.addChangeListener(this);
    playerService.addPlayerLifecycleListener(this);
    LOG.info("Initialized {}", this.getClass().getSimpleName());
  }

  /**
   * The initial sync re-matches all tables (forced), afterwards new challenges are picked up periodically.
   */
  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    new Thread(() -> {
      Thread.currentThread().setName("WOVP Synchronizer");
      long start = System.currentTimeMillis();
      migrateLegacyApiKeys();
      onApiKeysChanged();
      if (wovpSettings.isEnabled()) {
        //only the tables of weekly competitions are touched by the sync (competition ids, wheel badges, telemetry
        //patches), so these are invalidated before and after instead of rebuilding the complete game cache
        Set<Integer> affectedGameIds = getWeeklyCompetitionGameIds();
        synchronize(true);
        affectedGameIds.addAll(getWeeklyCompetitionGameIds());
        for (Integer gameId : affectedGameIds) {
          gameCachingService.invalidate(gameId);
        }
        LOG.info("Initial WOVP sync finished, invalidated {} tables, took {}ms", affectedGameIds.size(), (System.currentTimeMillis() - start));
      }
    }).start();

    scheduler.scheduleAtFixedRate(this::runPeriodicSync, Instant.now().plus(SYNC_INTERVAL), SYNC_INTERVAL);
  }

  /**
   * Picks up challenges that have been replaced by new ones. Never runs while a table is played,
   * since the sync may reset highscores and patch or re-tag tables.
   */
  private void runPeriodicSync() {
    try {
      if (!wovpSettings.isEnabled()) {
        return;
      }
      if (SystemService.isPinballEmulatorRunning()) {
        LOG.info("Skipped periodic WOVP sync, an emulator is running.");
        return;
      }
      if (Wovp.getBlockedUntil() != null) {
        LOG.info("Skipped periodic WOVP sync, WOVP requests are paused until {}.", Wovp.getBlockedUntil());
        return;
      }
      validateUnresolvedKeys();
      synchronize(false);
    }
    catch (Exception e) {
      LOG.error("Periodic WOVP sync failed: {}", e.getMessage(), e);
    }
  }
}
