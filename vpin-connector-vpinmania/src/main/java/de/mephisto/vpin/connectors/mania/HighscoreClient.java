package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.DeniedScore;
import de.mephisto.vpin.connectors.mania.model.PaginatedTableScoreDetails;
import de.mephisto.vpin.connectors.mania.model.TableScore;
import de.mephisto.vpin.connectors.mania.model.TableScoreDetails;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client for highscore operations.
 * API endpoints: /api/highscore/*, /api/highscores/*, /api/denylist/*
 */
public class HighscoreClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreClient.class);

  /** the table highscores are shown in the pause menu, so they must be fast but not outdated for the next game */
  private static final long TABLE_HIGHSCORES_CACHE_MS = 5 * 60 * 1000;

  private final Map<String, CachedTableHighscores> tableHighscoresCache = new ConcurrentHashMap<>();

  private record CachedTableHighscores(PaginatedTableScoreDetails highscores, long loadedAt) {
    boolean isValid() {
      return System.currentTimeMillis() - loadedAt < TABLE_HIGHSCORES_CACHE_MS;
    }
  }

  public HighscoreClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Submit or update a highscore.
   * POST /api/highscore/submit
   * Only updates if new score is higher. Ignores scores on deny list.
   *
   * @param highscore highscore data
   * @return submitted highscore with position
   */
  public TableScore submitOrUpdate(TableScore highscore) throws Exception {
    if (StringUtils.isEmpty(highscore.getVpsTableId())) {
      throw new UnsupportedOperationException("Highscore has no VPS table id.");
    }
    if (StringUtils.isEmpty(highscore.getVpsVersionId())) {
      throw new UnsupportedOperationException("Highscore has no VPS version id.");
    }

    try {
      if (highscore.getCreationDate() == null) {
        highscore.setCreationDate(new Date());
      }
      TableScore submitted = getRestClient().post(API + "highscore/submit", highscore, TableScore.class);
      tableHighscoresCache.remove(highscore.getVpsTableId());
      return submitted;
    }
    catch (HttpClientErrorException e) {
      throw new ResponseStatusException(e.getStatusCode(), "Highscore submission failed: " + e.getMessage());
    }
  }

  /**
   * Get recent highscores (limit 30).
   * GET /api/highscores/recent
   * Public endpoint - no authentication required.
   *
   * @return list of recent highscores
   */
  public List<TableScoreDetails> getRecentHighscores() {
    try {
      return Arrays.asList(getRestClient().get(API + "highscores/recent", TableScoreDetails[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Recent highscores request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Recent highscores request failed: " + e.getMessage());
    }
  }

  /**
   * Get highscores for a table.
   * GET /api/highscores/table/{vpsTableId}
   * Public endpoint - no authentication required.
   *
   * @param vpsTableId VPS table ID
   * @return paginated highscores or null if VPin Mania can not be reached and nothing has been loaded before
   */
  @Nullable
  public PaginatedTableScoreDetails getHighscoresByTable(String vpsTableId) {
    try {
      CachedTableHighscores cached = tableHighscoresCache.get(vpsTableId);
      if (cached != null && cached.isValid()) {
        return cached.highscores();
      }
      PaginatedTableScoreDetails result = getRestClient().get(API + "highscores/table/" + vpsTableId, PaginatedTableScoreDetails.class);
      if (result != null) {
        tableHighscoresCache.put(vpsTableId, new CachedTableHighscores(result, System.currentTimeMillis()));
        return result;
      }
      return cached != null ? cached.highscores() : null;
    }
    catch (HttpClientErrorException e) {
      LOG.error("Table highscores request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Table highscores request failed: " + e.getMessage());
    }
  }

  /**
   * Get highscores for a table with pagination.
   * GET /api/highscores/table/{vpsTableId}
   *
   * @param vpsTableId   VPS table ID
   * @param page         page number (0-based)
   * @param pageSize     results per page
   * @param vpsVersionId optional version filter
   * @return paginated highscores
   */
  public PaginatedTableScoreDetails getHighscoresByTable(String vpsTableId, int page, int pageSize, String vpsVersionId) {
    try {
      StringBuilder url = new StringBuilder(API + "highscores/table/" + vpsTableId);
      url.append("?page=").append(page).append("&pageSize=").append(pageSize);
      if (vpsVersionId != null && !vpsVersionId.isEmpty()) {
        url.append("&vpsVersionId=").append(vpsVersionId);
      }
      return getRestClient().get(url.toString(), PaginatedTableScoreDetails.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Table highscores request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Table highscores request failed: " + e.getMessage());
    }
  }

  /**
   * Get highscores for an account.
   * GET /api/highscores/account/{accountUuid}
   *
   * @param accountUuid account UUID
   * @return list of highscores with position
   */
  public List<TableScore> getHighscoresByAccount(String accountUuid) {
    try {
      return Arrays.asList(getRestClient().get(API + "highscores/account/" + accountUuid, TableScore[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Account highscores request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Account highscores request failed: " + e.getMessage());
    }
  }

  /**
   * Get highscores for an account on a specific table version.
   * GET /api/highscores/account/{accountUuid}/{vpsTableId}/{vpsVersionId}
   *
   * @param accountUuid  account UUID
   * @param vpsTableId   VPS table ID
   * @param vpsVersionId VPS version ID
   * @return list of highscores
   */
  public List<TableScore> getHighscoresByAccountAndTable(String accountUuid, String vpsTableId, String vpsVersionId) {
    try {
      return Arrays.asList(getRestClient().get(API + "highscores/account/" + accountUuid + "/" + vpsTableId + "/" + vpsVersionId, TableScore[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Account table highscores request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Account table highscores request failed: " + e.getMessage());
    }
  }

  /**
   * Delete a highscore by ID.
   * DELETE /api/highscore/delete/{id}/{accountId}
   *
   * @param highscoreId highscore ID
   * @param accountId   account ID
   * @return true if successful
   */
  public boolean deleteHighscore(long highscoreId, long accountId) {
    try {
      return getRestClient().delete(API + "highscore/delete/" + highscoreId + "/" + accountId);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Highscore deletion failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Highscore deletion failed: " + e.getMessage());
    }
  }

  /**
   * Delete a highscore by VPS IDs.
   * DELETE /api/highscore/deleteByVps/{accountId}/{vpsTableId}/{vpsVersionId}
   *
   * @param accountId    account ID
   * @param vpsTableId   VPS table ID
   * @param vpsVersionId VPS version ID
   * @return true if successful
   */
  public boolean deleteHighscore(long accountId, String vpsTableId, String vpsVersionId) {
    try {
      return getRestClient().delete(API + "highscore/deleteByVps/" + accountId + "/" + vpsTableId + "/" + vpsVersionId);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Highscore deletion failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Highscore deletion failed: " + e.getMessage());
    }
  }

  /**
   * Delete all highscores for an account.
   * DELETE /api/highscores/delete/{accountId}
   *
   * @param accountId account ID
   * @return true if successful
   */
  public boolean deleteHighscores(long accountId) {
    try {
      return getRestClient().delete(API + "highscores/delete/" + accountId);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Highscores deletion failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Highscores deletion failed: " + e.getMessage());
    }
  }

  /**
   * Clear the table highscores cache.
   */
  public void clearTableHighscoresCache() {
    this.tableHighscoresCache.clear();
  }

  // ============== Deny List Operations ==============

  /**
   * Get denied scores for a table.
   * GET /api/denylist/{vpsTableId}
   *
   * @param vpsTableId VPS table ID
   * @return list of denied scores
   * @throws org.springframework.web.client.ResourceAccessException if VPin Mania can not be reached
   */
  public List<DeniedScore> getDeniedScoresByTableId(String vpsTableId) {
    try {
      return Arrays.asList(getRestClient().getOrThrow(API + "denylist/" + vpsTableId, DeniedScore[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Denied scores request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Denied scores request failed: " + e.getMessage());
    }
  }

  /**
   * Add a score to the deny list.
   * POST /api/denylist/add
   *
   * @param score denied score data
   */
  public void addToDenyList(DeniedScore score) throws Exception {
    try {
      getRestClient().post(API + "denylist/add", score, Object.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Add to deny list failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Add to deny list failed: " + e.getMessage());
    }
  }

  /**
   * Remove a score from the deny list.
   * POST /api/denylist/remove
   *
   * @param score denied score data
   */
  public void removeFromDenyList(DeniedScore score) throws Exception {
    try {
      getRestClient().post(API + "denylist/remove", score, Object.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Remove from deny list failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Remove from deny list failed: " + e.getMessage());
    }
  }
}
