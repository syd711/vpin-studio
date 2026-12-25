package de.mephisto.vpin.server.mania;

import de.mephisto.vpin.server.util.ServerMessages;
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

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

  private List<CabinetContact> contacts;
  private ManiaSettings maniaSettings;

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

    maniaServiceCache.preCache();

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

      List<ManiaTableSync> maniaTableSync = synchronizeHighscores(game, vpsTable);
      result.getResults().addAll(maniaTableSync);
    }

    return result;
  }

  @NonNull
  private List<ManiaTableSync> synchronizeHighscores(@NonNull Game game, @NonNull VpsTable vpsTable) {
    List<ManiaTableSync> result = new ArrayList<>();
    if (!maniaSettings.isSubmitAllScores()) {
      SLOG.info("Skipped VPin Mania highscore submission for \"" + game.getGameDisplayName() + "\", score submission is disabled.");
      return result;
    }

    LOG.info("Synchronizing mania table scores for \"{}\"", game);
    List<Account> cachedPlayerAccounts = maniaServiceCache.getCachedPlayerAccounts();
    LOG.info("Found {} eligable local players to synchronize.", cachedPlayerAccounts.size());

    ScoreSummary scores = gameService.getScores(game.getId());
    List<Score> scoreList = scores.getScores();
    if (scoreList.isEmpty()) {
      String msg = "No highscores found for \"" + game.getGameDisplayName() + "\", VPS ids: " + game.getExtTableId() + "/" + game.getExtTableVersionId();
      LOG.info(msg);
      return result;
    }

    List<String> submittedInitials = new ArrayList<>();
    List<DeniedScore> deniedScoresByTableId = maniaClient.getHighscoreClient().getDeniedScoresByTableId(vpsTable.getId());
    for (Score score : scoreList) {
      try {
        String playerInitials = score.getPlayerInitials();
        //we only synchronize the highest score of each table
        if (submittedInitials.contains(playerInitials)) {
          continue;
        }
        if (maniaServiceCache.containsAccountForInitials(playerInitials)) {
          ManiaTableSync tableSyncItem = new ManiaTableSync();
          tableSyncItem.setTableName(vpsTable.getDisplayName());
          tableSyncItem.setTableType(game.getEmulator().getType().shortName());
          tableSyncItem.setGameId(game.getId());

          Account account = maniaServiceCache.getAccountForInitials(playerInitials);

          TableScore tableScore = new TableScore();
          tableScore.setScoreText(score.getFormattedScore());
          tableScore.setScore(score.getScore());
          tableScore.setVpsTableId(game.getExtTableId());
          tableScore.setVpsVersionId(game.getExtTableVersionId());
          tableScore.setTableName(game.getGameDisplayName());
          tableScore.setAccountId(account.getId());
          tableScore.setCreationDate(Date.from(score.getCreatedAt()));
          tableScore.setScoreSource(game.getRom());

          if (isOnDenyList(deniedScoresByTableId, score, game)) {
            tableSyncItem.setTableScore(tableScore);
            tableSyncItem.setDenied(true);
            tableSyncItem.setResult(ServerMessages.msg("mania.sync.ignored", playerInitials));

            result.add(tableSyncItem);
            continue;
          }

          LOG.info("Found score match to synchronize for {}: {}", playerInitials, score);
          TableScore submitted = maniaClient.getHighscoreClient().submitOrUpdate(tableScore);
          SLOG.info("Submitted VPin Mania score " + score + " for \"" + game.getGameDisplayName() + "\" (player \"" + playerInitials + "\").");
          tableSyncItem.setTableScore(submitted != null ? submitted : tableScore);
          tableSyncItem.setResult(ServerMessages.msg("mania.sync.synchronized", playerInitials));
          submittedInitials.add(playerInitials);

          result.add(tableSyncItem);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to submit mania highscore during sync: {}", e.getMessage(), e);
        SLOG.error("Failed to submit VPin Mania score " + score + " for \"" + game.getGameDisplayName() + "\": " + e.getMessage());
      }
    }

    LOG.info("Highscore sync finished for \"{}\"/{}/{}.", vpsTable.getDisplayName(), game.getExtTableId(), game.getExtTableVersionId());
    return result;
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

  private Cabinet refreshDefaultCabinet() {
    try {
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

  public void setOffline() {
    if (Features.MANIA_ENABLED) {
      try {
        Cabinet cabinet = getClient().getCabinetClient().getDefaultCabinetCached();
        if (cabinet != null) {
          if (cabinet.getStatus() == null) {
            cabinet.setStatus(new CabinetStatus());
          }
          cabinet.getStatus().setStatus(CabinetOnlineStatus.offline);
          applyActiveGame(cabinet.getStatus(), null, null);
          getClient().getCabinetClient().update(cabinet);
        }
        LOG.info("Switched cabinet to modus: {}", CabinetOnlineStatus.offline);
      }
      catch (Exception e) {
        LOG.error("Error during tournament service shutdown: {}", e.getMessage(), e);
      }
    }
  }

  public void setOnline(@Nullable Cabinet cabinet) {
    if (Features.MANIA_ENABLED) {
      try {
        if (cabinet != null) {
          if (cabinet.getStatus() == null) {
            cabinet.setStatus(new CabinetStatus());
          }
          cabinet.getStatus().setStatus(CabinetOnlineStatus.online);
          applyActiveGame(cabinet.getStatus(), null, null);
          getClient().getCabinetClient().update(cabinet);
        }
        LOG.info("Switched cabinet to modus: {}", CabinetOnlineStatus.online);
      }
      catch (Exception e) {
        LOG.error("Error during tournament service shutdown: {}", e.getMessage(), e);
      }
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
      refreshDefaultCabinet();
      Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
      if (cabinet == null) {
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

        cabinet.getSettings().setInstalledTables(installedTables);
        new Thread(() -> {
          try {
            maniaClient.getCabinetClient().update(cabinet);
            long duration = System.currentTimeMillis() - start;
            LOG.info("VPin Mania table synchronization finished, {} tables synchronized in {}ms.", installedTables.size(), duration);
          }
          catch (Exception e) {
            LOG.error("Cabinet update for sync failed: {}", e.getMessage(), e);
          }
        }).start();
        return true;
      }
      else {
        if (!cabinet.getSettings().getInstalledTables().isEmpty()) {
          cabinet.getSettings().setInstalledTables(new ArrayList<>());
          new Thread(() -> {
            try {
              maniaClient.getCabinetClient().update(cabinet);
            }
            catch (Exception e) {
              LOG.error("Cabinet update for sync failed: {}", e.getMessage(), e);
            }
          }).start();

          LOG.info("VPin Mania table synchronization has been resetted.");
        }

        LOG.info("VPin Mania table synchronization not enabled.");
      }
    }
    catch (Exception e) {
      LOG.error("VPin Mania table synchronization failed: {}", e.getMessage(), e);
    }
    return false;
  }

  //-------------------- FrontendStatusChangeListener ------------------------------------------------------------------

  @Override
  public void frontendLaunched() {
    if (Features.MANIA_ENABLED) {
      this.setOnline(maniaClient.getCabinetClient().getDefaultCabinetCached());
    }
  }

  @Override
  public void frontendRestarted() {
    if (Features.MANIA_ENABLED) {
      this.setOnline(maniaClient.getCabinetClient().getDefaultCabinetCached());
    }
  }

  @Override
  public void frontendExited() {
    this.setOffline();
  }

  //-------------------- PreferenceChangedListener ---------------------------------------------------------------------

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (Features.MANIA_ENABLED && propertyName.equals(PreferenceNames.MANIA_SETTINGS)) {
      maniaSettings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);

      refreshDefaultCabinet();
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
        refreshDefaultCabinet();
        Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();

        if (cabinet != null) {
          LOG.info("Updating mania played counter for \"{}\"", game.getGameDisplayName());
          new Thread(() -> maniaClient.getVpsTableClient().updatePlayedCount(game.getExtTableId(), game.getExtTableVersionId())).start();
        }
      }

      if (maniaSettings.isShowActiveGameStatus() || maniaSettings.isShareDiscordActivity()) {
        updateActiveGame(game, maniaSettings);
      }
    }
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    if (Features.MANIA_ENABLED) {
      updateActiveGame(null, null);
    }
  }

  private void updateActiveGame(@Nullable Game game, @Nullable ManiaSettings settings) {
    new Thread(() -> {
      Thread.currentThread().setName("Mania Active Game Updater");
      try {
        Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
        if (cabinet != null) {
          if (cabinet.getStatus() == null) {
            cabinet.setStatus(new CabinetStatus());
          }
          //a running table means the cabinet is online, it may have been switched offline when the frontend exited
          if (game != null) {
            cabinet.getStatus().setStatus(CabinetOnlineStatus.online);
          }
          applyActiveGame(cabinet.getStatus(), game, settings);
          getClient().getCabinetClient().update(cabinet);
          LOG.info("Updated mania cabinet active game to \"{}\"", game != null ? game.getGameDisplayName() : null);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to update mania cabinet active game: {}", e.getMessage(), e);
      }
    }).start();
  }

  /**
   * The table name is only shared with friends when the activity status is enabled,
   * the Discord bot only posts the activity when the explicit Discord flag is set.
   */
  private static void applyActiveGame(@NonNull CabinetStatus status, @Nullable Game game, @Nullable ManiaSettings settings) {
    boolean shareActiveGame = game != null && settings != null && settings.isShowActiveGameStatus();
    boolean shareDiscordActivity = game != null && settings != null && settings.isShareDiscordActivity();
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
      synchronizeTables();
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
      synchronizeTables();
    }
  }

  private void invalidateCacheIfVpsMappingChanged(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game != null) {
      maniaServiceCache.invalidateIfVpsMappingChanged(game);
    }
  }

  public boolean deleteCabinet() {
    if (!Features.MANIA_ENABLED) {
      return false;
    }
    try {
      maniaSettings = preferencesService.getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);
      maniaSettings.setCabinetUuid(null);
      maniaSettings.setApiKey(null);
      preferencesService.savePreference(maniaSettings);

      return maniaClient.getCabinetClient().deleteCabinet();
    }
    catch (Exception e) {
      LOG.info("Failed to delete cabinet from VPin Mania: {}", e.getMessage(), e);
    }
    return false;
  }

  public void shutdown() {
    this.setOffline();
    LOG.info("Cabinet has been set into offline mode.");
  }

  @Override
  public void onApplicationEvent(ApplicationReadyEvent event) {
    try {
      if (Features.MANIA_ENABLED) {
        refreshDefaultCabinet();
        Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
        if (cabinet != null) {
          new Thread(() -> {
            Thread.currentThread().setName("VPin Mania Tables Synchronizer");
            LOG.info("Cabinet is registered on VPin-Mania");
            synchronizeTables();
          }).start();
        }
        else {
          LOG.info("Cabinet is not registered on VPin-Mania");
        }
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
      Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
      if (cabinet != null) {
        String extTableId = game.getExtTableId();
        if (!StringUtils.isEmpty(extTableId)) {
          synchronizeHighscore(extTableId);
        }
      }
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
        Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
        preferencesService.addChangeListener(this);

        new Thread(() -> {
          setOnline(cabinet);
        }).start();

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
