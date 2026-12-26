package de.mephisto.vpin.server.mania;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.connectors.mania.VPinManiaClient;
import de.mephisto.vpin.connectors.mania.model.*;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.mania.*;
import de.mephisto.vpin.server.assets.Asset;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.*;
import de.mephisto.vpin.server.highscores.*;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.resources.ResourceLoader;
import de.mephisto.vpin.server.vps.VpsService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class ManiaService implements InitializingBean, FrontendStatusChangeListener, PreferenceChangedListener, TableStatusChangeListener, GameDataChangedListener, GameLifecycleListener, HighscoreChangeListener, ApplicationListener<ApplicationReadyEvent> {
  private final static Logger LOG = LoggerFactory.getLogger(ManiaService.class);

  @Value("${vpinmania.server.host}")
  private String maniaHost;

  private VPinManiaClient maniaClient;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private PlayerService playerService;

  @Autowired
  private ManiaServiceCache maniaServiceCache;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private GameDetailsRepositoryService gameDetailsRepositoryService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private HighscoreService highscoreService;

  /** wait time between two attempts to load the cabinet, a request blocks up to 15 seconds if VPin Mania is offline */
  private static final long CABINET_RETRY_MS = 60 * 1000;
  private static final int RETRY_INTERVAL_MINUTES = 5;
  private static final int TABLES_SYNC_DELAY_SECONDS = 10;

  private List<CabinetContact> contacts;
  private volatile ManiaSettings maniaSettings;

  /** all updates run on one thread: they stay in order and never block the table launch or the highscore scan */
  private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread thread = new Thread(r, "VPin Mania Updater");
    thread.setDaemon(true);
    return thread;
  });
  private final PendingScoreSubmissions pendingScores = new PendingScoreSubmissions(new File(SystemInfo.RESOURCES, "mania-pending-scores.txt"));
  private volatile boolean tablesSyncPending = false;
  private ScheduledFuture<?> scheduledTablesSync;

  private volatile long lastCabinetRequest = 0;
  private volatile boolean online = false;
  private volatile Game activeGame;

  /**
   * Submits the highscores of all games with the given VPS table id.
   * If VPin Mania is not available, the submission is repeated later.
   */
  public ManiaTableSyncResult synchronizeHighscore(String vpsTableId) {
    ManiaTableSyncResult result = new ManiaTableSyncResult();
    result.setVpsTableId(vpsTableId);
    if (!Features.MANIA_ENABLED) {
      result.setError(ServerMessages.msg("mania.error.disabled"));
      return result;
    }

    VpsTable vpsTable = vpsService.getTableById(vpsTableId);
    if (vpsTable == null) {
      result.setError(ServerMessages.msg("mania.error.no_vps_table"));
      return result;
    }

    try {
      maniaServiceCache.preCache();
    }
    catch (Exception e) {
      LOG.error("Failed to load the VPin Mania accounts for the synchronization of \"{}\": {}", vpsTable.getDisplayName(), e.getMessage());
      result.setError(ServerMessages.msg("mania.error.unavailable"));
      addPendingScores(vpsTableId, e);
      return result;
    }

    boolean complete = true;
    List<Game> games = maniaServiceCache.getGamesByVpsId(vpsTableId);
    for (Game game : games) {
      //the mania cache may hold an outdated status, so the status is re-checked
      Game currentGame = gameService.getGame(game.getId());
      if (currentGame == null || currentGame.isDisabled()) {
        LOG.info("Skipped VPin Mania synchronization for \"{}\", the table is disabled.", game.getGameDisplayName());
        SLOG.info("Skipped VPin Mania synchronization for \"" + game.getGameDisplayName() + "\", the table is disabled.");
        continue;
      }

      if (StringUtils.isEmpty(game.getExtTableId()) || StringUtils.isEmpty(game.getExtTableVersionId())) {
        String msg = "Skipped VPin Mania synchronization for \"" + vpsTable.getDisplayName() + "\", no matching game found.";
        LOG.info(msg);
        SLOG.info(msg);
        result.setError(ServerMessages.msg("mania.error.sync_skipped", vpsTable.getDisplayName()));
        continue;
      }

      complete &= synchronizeHighscores(game, vpsTable, result);
    }

    if (complete) {
      pendingScores.remove(vpsTableId);
    }
    return result;
  }

  private void addPendingScores(@NonNull String vpsTableId, @NonNull Exception e) {
    if (isRetryable(e) && maniaSettings.isSubmitAllScores()) {
      LOG.info("The highscore submission for VPS table {} will be repeated, VPin Mania is not available.", vpsTableId);
      pendingScores.add(vpsTableId);
    }
  }

  /**
   * Requests that have been rejected by VPin Mania (HTTP 4xx) would be rejected again.
   */
  static boolean isRetryable(@NonNull Exception e) {
    return !(e instanceof ResponseStatusException statusException) || !statusException.getStatusCode().is4xxClientError();
  }

  /**
   * Submits the best score of each player. Lower scores are only submitted if they are newer than the best one:
   * VPin Mania keeps the best score as highscore, but the newer one may be the first one of a running challenge.
   *
   * @return false if a score could not be submitted and the submission must be repeated
   */
  private boolean synchronizeHighscores(@NonNull Game game, @NonNull VpsTable vpsTable, @NonNull ManiaTableSyncResult syncResult) {
    boolean complete = true;
    List<ManiaTableSync> result = syncResult.getResults();
    if (!maniaSettings.isSubmitAllScores()) {
      SLOG.info("Skipped VPin Mania highscore submission for \"" + game.getGameDisplayName() + "\", score submission is disabled.");
      return true;
    }

    LOG.info("Synchronizing mania table scores for \"{}\"", game);
    List<Account> cachedPlayerAccounts = maniaServiceCache.getCachedPlayerAccounts();
    LOG.info("Found {} eligable local players to synchronize.", cachedPlayerAccounts.size());

    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    //scores that already existed with the first scan have no date, these must not count for challenges
    ScoreSummary scores = highscoreService.getScoreSummaryWithDates(serverId, game, true);
    List<Score> scoreList = scores.getScores();
    if (scoreList.isEmpty()) {
      String msg = "No highscores found for \"" + game.getGameDisplayName() + "\", VPS ids: " + game.getExtTableId() + "/" + game.getExtTableVersionId();
      LOG.info(msg);
      return true;
    }

    List<DeniedScore> deniedScoresByTableId;
    try {
      deniedScoresByTableId = maniaClient.getHighscoreClient().getDeniedScoresByTableId(vpsTable.getId());
    }
    catch (Exception e) {
      LOG.error("Failed to load the ignored VPin Mania scores for \"{}\": {}", game.getGameDisplayName(), e.getMessage());
      syncResult.setError(ServerMessages.msg("mania.error.unavailable"));
      addPendingScores(vpsTable.getId(), e);
      return !isRetryable(e);
    }

    //the last submitted score of each player
    Map<String, Score> submittedScores = new HashMap<>();
    for (Score score : scoreList) {
      try {
        String playerInitials = score.getPlayerInitials();
        Account account = maniaServiceCache.getAccountForInitials(playerInitials);
        Score betterScore = submittedScores.get(playerInitials);
        if (betterScore != null && !isNewerLowerScore(betterScore, score)) {
          continue;
        }
        if (account != null) {
          ManiaTableSync tableSyncItem = new ManiaTableSync();
          tableSyncItem.setTableName(vpsTable.getDisplayName());
          tableSyncItem.setTableType(game.getEmulator().getType().shortName());
          tableSyncItem.setGameId(game.getId());

          TableScore tableScore = new TableScore();
          tableScore.setScoreText(score.getFormattedScore());
          tableScore.setScore(score.getScore());
          tableScore.setVpsTableId(game.getExtTableId());
          tableScore.setVpsVersionId(game.getExtTableVersionId());
          tableScore.setTableName(game.getGameDisplayName());
          tableScore.setAccountId(account.getId());
          tableScore.setCreationDate(score.getCreatedAt() != null ? Date.from(score.getCreatedAt()) : getFirstScanDate(game));
          tableScore.setCreationDateUnknown(score.getCreatedAt() == null);
          tableScore.setScoreSource(game.getRom());

          if (isOnDenyList(deniedScoresByTableId, score, game)) {
            tableSyncItem.setTableScore(tableScore);
            tableSyncItem.setDenied(true);
            tableSyncItem.setResult(ServerMessages.msg("mania.sync.ignored", playerInitials));

            if (betterScore == null) {
              result.add(tableSyncItem);
            }
            continue;
          }

          LOG.info("Found score match to synchronize for {}: {}", playerInitials, score);
          TableScore submitted = maniaClient.getHighscoreClient().submitOrUpdate(tableScore);
          SLOG.info("Submitted VPin Mania score " + score + " for \"" + game.getGameDisplayName() + "\" (player \"" + playerInitials + "\").");
          tableSyncItem.setTableScore(submitted != null ? submitted : tableScore);
          tableSyncItem.setResult(ServerMessages.msg("mania.sync.synchronized", playerInitials));
          submittedScores.put(playerInitials, score);

          //the lower scores are not the highscore of the player, so they are not part of the result
          if (betterScore == null) {
            result.add(tableSyncItem);
          }
        }
      }
      catch (Exception e) {
        LOG.error("Failed to submit mania highscore during sync: {}", e.getMessage(), e);
        SLOG.error("Failed to submit VPin Mania score " + score + " for \"" + game.getGameDisplayName() + "\": " + e.getMessage());
        if (isRetryable(e)) {
          syncResult.setError(ServerMessages.msg("mania.error.unavailable"));
          addPendingScores(vpsTable.getId(), e);
          //don't wait for the timeout of every other score
          complete = false;
          break;
        }
      }
    }

    LOG.info("Highscore sync finished for \"{}\"/{}/{}.", vpsTable.getDisplayName(), game.getExtTableId(), game.getExtTableVersionId());
    return complete;
  }

  static boolean isNewerLowerScore(@NonNull Score submitted, @NonNull Score score) {
    return score.getScore() < submitted.getScore() && score.getCreatedAt() != null
        && (submitted.getCreatedAt() == null || score.getCreatedAt().isAfter(submitted.getCreatedAt()));
  }

  @NonNull
  private Date getFirstScanDate(@NonNull Game game) {
    return highscoreService.getHighscore(game, false, EventOrigin.USER_INITIATED)
        .map(Highscore::getCreatedAt).map(Date::from).orElseGet(Date::new);
  }

  public VPinManiaClient getClient() {
    return maniaClient;
  }

  public ManiaConfig getConfig() throws Exception {
    ManiaConfig config = new ManiaConfig();
    config.setUrl(maniaHost);
    return config;
  }

  public boolean clearCache() {
    if (!Features.MANIA_ENABLED) {
      return false;
    }
    refreshDefaultCabinet();
    this.contacts = null;
    this.getContacts();
    maniaServiceCache.clear();
    LOG.info("Invalidated Mania Caches");
    return true;
  }

  private boolean isRegistered() {
    return !StringUtils.isEmpty(maniaSettings.getApiKey()) && !StringUtils.isEmpty(maniaSettings.getCabinetUuid());
  }

  /**
   * Returns the cached cabinet. If it could not be loaded before (e.g. the server was started offline), it is requested again.
   */
  @Nullable
  private Cabinet getCabinet() {
    Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
    if (cabinet == null && isRegistered() && System.currentTimeMillis() - lastCabinetRequest > CABINET_RETRY_MS) {
      cabinet = refreshDefaultCabinet();
      if (cabinet != null) {
        LOG.info("VPin Mania is available again, updating the cabinet.");
        publishStatus();
        synchronizeTablesDelayed();
      }
    }
    return cabinet;
  }

  private Cabinet refreshDefaultCabinet() {
    try {
      lastCabinetRequest = System.currentTimeMillis();
      if (!StringUtils.isEmpty(maniaSettings.getApiKey()) && !StringUtils.isEmpty(maniaSettings.getCabinetUuid())) {
        this.maniaClient.getRestClient().setApiKey(maniaSettings.getApiKey());
        return maniaClient.getCabinetClient().getDefaultCabinetCached(maniaSettings.getCabinetUuid());
      }
      else {
        LOG.info("Mania cabinet refresh failed, no API key set or API key invalid.");
      }
    }
    catch (Exception e) {
      LOG.error("Failed to refresh default cabinet: {}", e.getMessage());
    }
    return null;
  }

  public boolean isOnDenyList(@NonNull Game game, @NonNull Score score) {
    if (!Features.MANIA_ENABLED) {
      return false;
    }
    Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
    if (cabinet != null) {
      String vpsTableId = game.getExtTableId();
      if (!StringUtils.isEmpty(vpsTableId)) {
        List<DeniedScore> deniedScoresByTableId = maniaClient.getHighscoreClient().getDeniedScoresByTableId(vpsTableId);
        return isOnDenyList(deniedScoresByTableId, score, game);
      }
    }
    return false;
  }

  private boolean isOnDenyList(@NonNull List<DeniedScore> deniedScores, @NonNull Score score, @NonNull Game game) {
    for (DeniedScore deniedScore : deniedScores) {
      if (score.isDenied(deniedScore)) {
        LOG.info("Skipped submitting VPinMania score {} for {}, the score is on the deny list.", score, game.getGameDisplayName());
        SLOG.info("Skipped submitting VPinMania score " + score + " for \"" + game.getGameDisplayName() + "\", the score is on the deny list.");
        return true;
      }
    }
    return false;
  }

  public List<Score> getFriendsScoresFor(Game game) {
    List<Score> result = new ArrayList<>();
    if (!Features.MANIA_ENABLED || !Features.MANIA_SOCIAL_ENABLED) {
      return result;
    }

    String vpsTableId = game.getExtTableId();
    String vpsVersionId = game.getExtTableVersionId();

    if (StringUtils.isEmpty(vpsTableId) || StringUtils.isEmpty(vpsVersionId)) {
      return Collections.emptyList();
    }


    Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
    if (cabinet != null) {
      List<CabinetContact> contacts = getContacts();

      for (CabinetContact contact : contacts) {
        Cabinet contactCabinet = maniaClient.getCabinetClient().getCabinet(contact.getUuid());
        if (contactCabinet != null) {
          List<Account> accounts = maniaClient.getCabinetClient().getAccounts(contactCabinet.getId());
          for (Account account : accounts) {
            List<TableScore> highscoresByAccount = maniaClient.getHighscoreClient().getHighscoresByAccountAndTable(account.getUuid(), vpsTableId, vpsVersionId);
            List<Score> scores = highscoresByAccount.stream().map(h -> toScores(game, account, h)).toList();
            result.addAll(scores);
          }
        }
      }
    }
    return result;
  }

  private List<CabinetContact> getContacts() {
    if (this.contacts == null) {
      Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
      if (cabinet != null) {
        contacts = maniaClient.getContactClient().getContacts(cabinet.getId());
      }
    }
    return contacts;
  }

  private Score toScores(Game game, Account account, TableScore accountScore) {
    Instant createdAt = accountScore.getCreationDate().toInstant();
    Score score = new Score(createdAt, game.getId(), account.getInitials(), null, accountScore.getScoreText(), accountScore.getScore(), -1);
    score.setExternal(true);
    return score;
  }

  private void setStatus(boolean online, @Nullable Game activeGame) {
    this.online = online;
    this.activeGame = activeGame;
    publishStatus();
  }

  private void publishStatus() {
    executor.execute(this::doPublishStatus);
  }

  /**
   * Sends the current state of the cabinet, as far as the user shares it.
   */
  private void doPublishStatus() {
    try {
      ManiaSettings settings = maniaSettings;
      boolean online = this.online;
      Game game = this.activeGame;
      Cabinet updated = maniaClient.getCabinetClient().modifyDefaultCabinet(cabinet -> {
        if (cabinet.getStatus() == null) {
          cabinet.setStatus(new CabinetStatus());
        }
        applyStatus(cabinet.getStatus(), online, game, settings);
        return true;
      });
      if (updated != null) {
        LOG.info("Updated VPin Mania cabinet status to \"{}\", active game: \"{}\"", updated.getStatus() != null ? updated.getStatus().getStatus() : null, game != null ? game.getGameDisplayName() : null);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to update the VPin Mania cabinet status: {}", e.getMessage());
    }
  }

  /**
   * Only register here or register players, do not sync because this is triggered by the UI.
   */
  public ManiaRegistration register(ManiaRegistration registration) {
    if (!Features.MANIA_ENABLED) {
      registration.setResult(ServerMessages.msg("mania.error.disabled"));
      return registration;
    }
    try {
      Asset avatarEntry = (Asset) preferencesService.getPreferenceValue(PreferenceNames.AVATAR);
      String systemName = (String) preferencesService.getPreferenceValue(PreferenceNames.SYSTEM_NAME);

      ManiaSettings maniaSettings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);
      maniaSettings.setSubmitPlayed(registration.isSubmitPlayCount());
      maniaSettings.setSubmitRatings(registration.isSubmitRatings());
      maniaSettings.setSubmitTables(registration.isSubmitTables());
      maniaSettings.setSubmitAllScores(registration.isSubmitAllScores());
      maniaSettings.setApiKey(registration.getApiKey());
      preferencesService.savePreference(maniaSettings);

      maniaClient.getRestClient().setApiKey(registration.getApiKey());

      BufferedImage avatar = ResourceLoader.getResource("avatar-default.png");
      if (avatarEntry != null && avatarEntry.getData() != null) {
        avatar = ImageIO.read(new ByteArrayInputStream(avatarEntry.getData()));
      }

      Cabinet newCab = new Cabinet();
      newCab.setCreationDate(new Date());
      newCab.setSettings(new CabinetSettings());
      newCab.setUuid(registration.getCabinetUuid());
      newCab.setDisplayName(systemName != null ? systemName : "My VPin");
      Cabinet registeredCabinet = maniaClient.getCabinetClient().register(newCab, avatar, null);
      if (registeredCabinet == null) {
        LOG.error("Mania registration failed, no cabinet created.");
        registration.setResult(ServerMessages.msg("mania.error.registration_failed"));
        return registration;
      }

      //refresh instance
      Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached(registeredCabinet.getUuid());

      //save cabinet id
      maniaSettings.setCabinetUuid(registeredCabinet.getUuid());
      preferencesService.savePreference(maniaSettings);

      List<Long> playerIds = registration.getPlayerIds();
      for (Long playerId : playerIds) {
        Player buildInPlayer = playerService.getBuildInPlayer(playerId);
        if (buildInPlayer == null) {
          continue;
        }

        Account account = new Account();
        account.setInitials(buildInPlayer.getInitials());
        account.setDisplayName(buildInPlayer.getName());
        account.setUuid(buildInPlayer.getManiaAccountUuid());

        Asset playerAvatarAsset = buildInPlayer.getAvatar();
        BufferedImage playerAvatar = avatar;
        if (playerAvatarAsset != null) {
          playerAvatar = ImageIO.read(new ByteArrayInputStream(playerAvatarAsset.getData()));
        }


        Account register = maniaClient.getAccountClient().create(cabinet.getId(), account, playerAvatar, null);
        buildInPlayer.setManiaAccountUuid(register.getUuid());
        Player save = playerService.save(buildInPlayer);
        LOG.info("Registered VPin Mania account for {}", save);
      }

      maniaServiceCache.clear();
      preferencesService.savePreference(maniaSettings);
    }
    catch (Exception e) {
      LOG.error("Mania Registration failed: {}", e.getMessage(), e);
      registration.setResult(String.valueOf(e.getMessage()).replaceAll("500", "").replaceAll("INTERNAL_SERVER_ERROR", ""));
    }
    return registration;
  }

  /**
   * Pushes the list of all local VPX and Future Pinball tables to VPin Mania
   */
  public boolean synchronizeTables() {
    if (!Features.MANIA_ENABLED) {
      return false;
    }
    try {
      if (getCabinet() == null) {
        return false;
      }

      // The check is made for re-installation of servers that are already registered on mania
      // If the database for the GameDetails is empty, this is the initial installation boot up.
      List<GameDetails> rawGames = gameDetailsRepositoryService.findAll();
      if (rawGames.isEmpty()) {
        LOG.info("Skipped table synchronization, no games have been imported yet.");
        return false;
      }

      ManiaSettings maniaSettings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);
      if (maniaSettings.isSubmitTables()) {
        long start = System.currentTimeMillis();
        List<Game> knownGames = new ArrayList<>(gameService.getKnownGames(-1));
        knownGames.addAll(gameService.getKnownFpGames(-1));
        List<InstalledTable> installedTables = new ArrayList<>();
        for (Game game : knownGames) {
          if (game.isDisabled()) {
            continue;
          }
          if (!StringUtils.isEmpty(game.getExtTableId()) && !StringUtils.isEmpty(game.getExtTableVersionId())) {
            InstalledTable installedTable = new InstalledTable();
            installedTable.setVpsTableId(game.getExtTableId());
            installedTable.setVpsVersionId(game.getExtTableVersionId());

            if (maniaSettings.isSubmitRatings()) {
              installedTable.setRating(game.getRating());
            }
            installedTables.add(installedTable);
          }
        }

        executor.execute(() -> updateInstalledTables(installedTables, start));
        return true;
      }
      else {
        LOG.info("VPin Mania table synchronization not enabled.");
        executor.execute(() -> updateInstalledTables(new ArrayList<>(), System.currentTimeMillis()));
      }
    }
    catch (Exception e) {
      LOG.error("VPin Mania table synchronization failed: {}", e.getMessage(), e);
    }
    return false;
  }

  private void updateInstalledTables(@NonNull List<InstalledTable> installedTables, long start) {
    try {
      maniaClient.getCabinetClient().modifyDefaultCabinet(cabinet -> {
        List<InstalledTable> existing = cabinet.getSettings().getInstalledTables();
        if (installedTables.isEmpty() && (existing == null || existing.isEmpty())) {
          return false;
        }
        cabinet.getSettings().setInstalledTables(installedTables);
        return true;
      });
      tablesSyncPending = false;
      LOG.info("VPin Mania table synchronization finished, {} tables synchronized in {}ms.", installedTables.size(), System.currentTimeMillis() - start);
    }
    catch (Exception e) {
      tablesSyncPending = isRetryable(e);
      LOG.error("Cabinet update for sync failed: {}", e.getMessage(), e);
    }
  }

  /**
   * The complete list is sent with every synchronization, so the changes of an import or a bulk deletion are collected.
   */
  private synchronized void synchronizeTablesDelayed() {
    if (scheduledTablesSync != null) {
      scheduledTablesSync.cancel(false);
    }
    scheduledTablesSync = executor.schedule(this::synchronizeTables, TABLES_SYNC_DELAY_SECONDS, TimeUnit.SECONDS);
  }

  /**
   * Repeats everything that failed because VPin Mania was not available.
   */
  private void retryFailedUpdates() {
    try {
      if (!isRegistered() || getCabinet() == null) {
        return;
      }
      if (tablesSyncPending) {
        synchronizeTables();
      }
      for (String vpsTableId : pendingScores.getAll()) {
        if (!maniaSettings.isSubmitAllScores()) {
          pendingScores.clear();
          return;
        }
        LOG.info("Repeating the highscore submission for VPS table {}", vpsTableId);
        ManiaTableSyncResult result = synchronizeHighscore(vpsTableId);
        if (ServerMessages.msg("mania.error.unavailable").equals(result.getError())) {
          //still not available
          return;
        }
        pendingScores.remove(vpsTableId);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to repeat the VPin Mania updates: {}", e.getMessage(), e);
    }
  }

  //-------------------- FrontendStatusChangeListener ------------------------------------------------------------------

  @Override
  public void frontendLaunched() {
    if (Features.MANIA_ENABLED) {
      setStatus(true, null);
    }
  }

  @Override
  public void frontendRestarted() {
    if (Features.MANIA_ENABLED) {
      setStatus(true, null);
    }
  }

  @Override
  public void frontendExited() {
    if (Features.MANIA_ENABLED) {
      setStatus(false, null);
    }
  }

  //-------------------- PreferenceChangedListener ---------------------------------------------------------------------

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (Features.MANIA_ENABLED && propertyName.equals(PreferenceNames.MANIA_SETTINGS)) {
      ManiaSettings oldSettings = maniaSettings;
      ManiaSettings settings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);
      maniaSettings = settings;

      boolean cabinetChanged = !StringUtils.equals(oldSettings.getApiKey(), settings.getApiKey())
          || !StringUtils.equals(oldSettings.getCabinetUuid(), settings.getCabinetUuid());
      boolean statusChanged = oldSettings.isShowOnlineStatus() != settings.isShowOnlineStatus()
          || oldSettings.isShowActiveGameStatus() != settings.isShowActiveGameStatus()
          || oldSettings.isShareDiscordActivity() != settings.isShareDiscordActivity();
      boolean tablesChanged = oldSettings.isSubmitTables() != settings.isSubmitTables()
          || oldSettings.isSubmitRatings() != settings.isSubmitRatings();

      if (cabinetChanged) {
        refreshDefaultCabinet();
      }
      if (isRegistered()) {
        //what is not shared anymore is removed from VPin Mania right away
        if (cabinetChanged || statusChanged) {
          publishStatus();
        }
        if (tablesChanged) {
          executor.execute(this::synchronizeTables);
        }
      }
    }
  }

  //-------------------- TableStatusChangeListener ---------------------------------------------------------------------

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    if (Features.MANIA_ENABLED) {
      ManiaSettings maniaSettings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);
      Game game = event.getGame();
      //launches from the Studio are mostly test runs, so they are not counted as plays, unless there is no other frontend
      boolean studioLaunch = !Features.IS_STANDALONE && TableStatusChangedOrigin.ORIGIN_STUDIO.equals(event.getOrigin());
      if (!studioLaunch && maniaSettings.isSubmitPlayed() && !game.isDisabled() && !StringUtils.isEmpty(game.getExtTableId()) && !StringUtils.isEmpty(game.getExtTableVersionId())) {
        executor.execute(() -> updatePlayedCount(game));
      }

      //a running table means the cabinet is online, it may have been switched offline when the frontend exited
      setStatus(true, game);
    }
  }

  private void updatePlayedCount(@NonNull Game game) {
    try {
      if (getCabinet() != null) {
        LOG.info("Updating mania played counter for \"{}\"", game.getGameDisplayName());
        maniaClient.getVpsTableClient().updatePlayedCount(game.getExtTableId(), game.getExtTableVersionId());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to update the VPin Mania played counter for \"{}\": {}", game.getGameDisplayName(), e.getMessage());
    }
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    if (Features.MANIA_ENABLED) {
      setStatus(online, null);
    }
  }

  /**
   * The table name is only shared with friends when the activity status is enabled,
   * the Discord bot only posts the activity when the explicit Discord flag is set.
   * If the online status is not shared, the cabinet always looks offline. Only for a game that is shared with Discord
   * the status is "invisible", because VPin Mania ignores the games of offline cabinets.
   */
  static void applyStatus(@NonNull CabinetStatus status, boolean online, @Nullable Game game, @NonNull ManiaSettings settings) {
    boolean shareActiveGame = game != null && settings.isShowOnlineStatus() && settings.isShowActiveGameStatus();
    boolean shareDiscordActivity = game != null && settings.isShareDiscordActivity();
    if (online && settings.isShowOnlineStatus()) {
      status.setStatus(CabinetOnlineStatus.online);
    }
    else {
      status.setStatus(online && shareDiscordActivity ? CabinetOnlineStatus.invisible : CabinetOnlineStatus.offline);
    }
    boolean shareVpsIds = shareActiveGame || shareDiscordActivity;
    status.setActiveGame(shareActiveGame ? game.getGameDisplayName() : null);
    status.setActiveGameVpsTableId(shareVpsIds ? game.getExtTableId() : null);
    status.setActiveGameVpsVersionId(shareVpsIds ? game.getExtTableVersionId() : null);
    status.setShareDiscordActivity(shareDiscordActivity);
  }

  //-------------------- GameDataChangedListener -----------------------------------------------------------------------

  @Override
  public void gameDataChanged(@NonNull GameDataChangedEvent event) {
    if (Features.MANIA_ENABLED) {
      //do not sync for games updates as this may be an action for a lot of tables
      //the VPS mapping may be stored in a frontend field, so the cache must be checked
      invalidateCacheIfVpsMappingChanged(event.getGameId());
    }
  }

  @Override
  public void gameAssetChanged(@NonNull GameAssetChangedEvent changedEvent) {
    //not of interest
  }


  //------------------------ GameLifecycleListener ---------------------------------------------------------------------
  @Override
  public void gameCreated(int gameId) {
    if (Features.MANIA_ENABLED) {
      maniaServiceCache.clearGames();
      synchronizeTablesDelayed();
    }
  }

  @Override
  public void gameUpdated(int gameId) {
    if (Features.MANIA_ENABLED) {
      //do not sync for games updates as this may be an action for all tables
      invalidateCacheIfVpsMappingChanged(gameId);
    }
  }

  @Override
  public void gameDeleted(int gameId) {
    if (Features.MANIA_ENABLED) {
      maniaServiceCache.clearGames();
      synchronizeTablesDelayed();
    }
  }

  private void invalidateCacheIfVpsMappingChanged(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game != null) {
      maniaServiceCache.invalidateIfVpsMappingChanged(game);
    }
  }

  /**
   * The id and the API key are only removed after the cabinet has been deleted on VPin Mania, so that a failed
   * deletion can be repeated.
   */
  public boolean deleteCabinet() {
    if (!Features.MANIA_ENABLED) {
      return false;
    }
    try {
      ManiaSettings settings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);
      if (!StringUtils.isEmpty(settings.getCabinetUuid())) {
        maniaClient.getRestClient().setApiKey(settings.getApiKey());
        if (!maniaClient.getCabinetClient().deleteCabinet(settings.getCabinetUuid())) {
          return false;
        }
      }

      settings.setCabinetUuid(null);
      settings.setApiKey(null);
      preferencesService.savePreference(settings);
      maniaClient.getCabinetClient().clearCache();
      pendingScores.clear();
      return true;
    }
    catch (Exception e) {
      LOG.info("Failed to delete cabinet from VPin Mania: {}", e.getMessage(), e);
    }
    return false;
  }

  public void shutdown() {
    executor.shutdownNow();
    if (Features.MANIA_ENABLED && maniaClient != null) {
      online = false;
      activeGame = null;
      doPublishStatus();
      LOG.info("Cabinet has been set into offline mode.");
    }
  }

  @Override
  public void onApplicationEvent(ApplicationReadyEvent event) {
    try {
      if (Features.MANIA_ENABLED) {
        if (isRegistered()) {
          LOG.info("Cabinet is registered on VPin-Mania");
          executor.execute(this::synchronizeTables);
        }
        else {
          LOG.info("Cabinet is not registered on VPin-Mania");
        }
        executor.scheduleWithFixedDelay(this::retryFailedUpdates, 1, RETRY_INTERVAL_MINUTES, TimeUnit.MINUTES);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to initialize mania service after startup: {}", e.getMessage(), e);
    }
  }

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {

  }

  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {
    if (Features.MANIA_ENABLED) {
      String extTableId = game.getExtTableId();
      if (!StringUtils.isEmpty(extTableId) && isRegistered() && maniaSettings.isSubmitAllScores()) {
        executor.execute(() -> submitHighscores(extTableId));
      }
    }
  }

  private void submitHighscores(@NonNull String vpsTableId) {
    try {
      if (getCabinet() != null) {
        synchronizeHighscore(vpsTableId);
      }
      else {
        LOG.info("The highscore submission for VPS table {} will be repeated, the VPin Mania cabinet is not available.", vpsTableId);
        pendingScores.add(vpsTableId);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to submit the highscores of VPS table {}: {}", vpsTableId, e.getMessage(), e);
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    if (Features.MANIA_ENABLED) {
      try {
        LOG.info("Initializing VPin Mania Service");
        frontendStatusService.addFrontendStatusChangeListener(this);
        frontendStatusService.addTableStatusChangeListener(this);
        gameLifecycleService.addGameDataChangedListener(this);
        gameLifecycleService.addGameLifecycleListener(this);

        maniaSettings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);

        ManiaConfig config = getConfig();
        maniaClient = new VPinManiaClient(config.getUrl(), maniaSettings.getApiKey());
        maniaServiceCache.setManiaService(this);
        ServerFX.maniaClient = maniaClient;


        maniaSettings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);

        refreshDefaultCabinet();
        preferencesService.addChangeListener(this);
        setStatus(true, null);

        highscoreService.addHighscoreChangeListener(this);
      }
      catch (Exception e) {
        LOG.error("Failed to init mania services: {}", e.getMessage(), e);
//        Features.MANIA_ENABLED = false;
      }
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
