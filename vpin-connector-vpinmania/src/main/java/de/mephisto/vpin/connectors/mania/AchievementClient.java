package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.AchievementAccountData;
import de.mephisto.vpin.connectors.mania.model.AchievementBoard;
import de.mephisto.vpin.connectors.mania.model.AchievementImportRequest;
import de.mephisto.vpin.connectors.mania.model.AchievementLeaderboard;
import de.mephisto.vpin.connectors.mania.model.AchievementRarity;
import de.mephisto.vpin.connectors.mania.model.AchievementSync;
import de.mephisto.vpin.connectors.mania.model.AchievementSyncResponse;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Client for the achievements (ported VPX Achievement Watcher).
 * API endpoints: /api/cabinet/{cabinetId}/achievements/*, /api/achievements/*
 */
public class AchievementClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(AchievementClient.class);

  public AchievementClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Stores unlocks (idempotent), progress and summary of an account of the cabinet.
   * POST /api/cabinet/{cabinetId}/achievements/{accountUuid}/sync
   */
  public AchievementSyncResponse sync(long cabinetId, @NonNull String accountUuid, @NonNull AchievementSync sync) throws Exception {
    return getRestClient().post(API + "cabinet/" + cabinetId + "/achievements/" + accountUuid + "/sync", sync, AchievementSyncResponse.class);
  }

  /**
   * Imports migrated Firebase data, a Firebase Player ID can only be imported once.
   * POST /api/cabinet/{cabinetId}/achievements/{accountUuid}/import
   */
  public AchievementSyncResponse importFirebase(long cabinetId, @NonNull String accountUuid, @NonNull AchievementImportRequest request) throws Exception {
    return getRestClient().post(API + "cabinet/" + cabinetId + "/achievements/" + accountUuid + "/import", request, AchievementSyncResponse.class);
  }

  /**
   * GET /api/achievements/account/{accountUuid}
   */
  @Nullable
  public AchievementAccountData getAccountData(@NonNull String accountUuid) {
    try {
      return getRestClient().get(API + "achievements/account/" + accountUuid, AchievementAccountData.class);
    }
    catch (Exception e) {
      LOG.warn("Failed to read achievements of account {}: {}", accountUuid, RestClient.mask(e.getMessage()));
      return null;
    }
  }

  /**
   * GET /api/achievements/leaderboard/global?top=&account=
   */
  @Nullable
  public AchievementLeaderboard getGlobalLeaderboard(int top, @Nullable String accountUuid) {
    try {
      String url = API + "achievements/leaderboard/global?top=" + top + (accountUuid != null ? "&account=" + accountUuid : "");
      return getRestClient().get(url, AchievementLeaderboard.class);
    }
    catch (Exception e) {
      LOG.warn("Failed to read global achievement leaderboard: {}", RestClient.mask(e.getMessage()));
      return null;
    }
  }

  /**
   * GET /api/achievements/leaderboard/rom/{rom}?top=&account=
   */
  @Nullable
  public AchievementLeaderboard getRomLeaderboard(@NonNull String rom, int top, @Nullable String accountUuid) {
    try {
      String url = API + "achievements/leaderboard/rom/" + encode(rom) + "?top=" + top + (accountUuid != null ? "&account=" + accountUuid : "");
      return getRestClient().get(url, AchievementLeaderboard.class);
    }
    catch (Exception e) {
      LOG.warn("Failed to read achievement leaderboard of {}: {}", rom, RestClient.mask(e.getMessage()));
      return null;
    }
  }

  /**
   * GET /api/achievements/leaderboard/search?term=
   */
  @NonNull
  public List<AchievementBoard> searchBoards(@NonNull String term) {
    try {
      AchievementBoard[] boards = getRestClient().get(API + "achievements/leaderboard/search?term=" + encode(term), AchievementBoard[].class);
      return boards != null ? Arrays.asList(boards) : Collections.emptyList();
    }
    catch (Exception e) {
      LOG.warn("Failed to search achievement leaderboards: {}", RestClient.mask(e.getMessage()));
      return Collections.emptyList();
    }
  }

  /**
   * GET /api/achievements/rarity/{rom}
   */
  @Nullable
  public AchievementRarity getRarity(@NonNull String rom) {
    try {
      return getRestClient().get(API + "achievements/rarity/" + encode(rom), AchievementRarity.class);
    }
    catch (Exception e) {
      LOG.warn("Failed to read achievement rarity of {}: {}", rom, RestClient.mask(e.getMessage()));
      return null;
    }
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
