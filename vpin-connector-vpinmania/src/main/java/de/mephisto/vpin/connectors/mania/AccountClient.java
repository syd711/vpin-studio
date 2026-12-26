package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.RankedAccount;
import de.mephisto.vpin.connectors.mania.model.RankedAccountPagingResult;
import de.mephisto.vpin.connectors.mania.util.AvatarUtil;
import de.mephisto.vpin.connectors.mania.util.FileUploadProgressListener;
import de.mephisto.vpin.connectors.mania.util.ImageUtil;
import de.mephisto.vpin.connectors.mania.util.UploadUtil;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;

/**
 * Client for account management operations.
 * API endpoints: /api/account/*, /api/cabinet/{cabinetId}/account/*
 */
public class AccountClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(AccountClient.class);
  private final static int MAX_BADGE_SIZE = 300;

  public AccountClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Get all accounts for a cabinet.
   * GET /api/cabinet/{cabinetId}/accounts
   *
   * @param cabinetId cabinet ID
   * @return list of accounts
   */
  public List<Account> getAccounts(long cabinetId) {
    try {
      return Arrays.asList(getRestClient().get(API + "cabinet/" + cabinetId + "/accounts", Account[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Account request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Accounts request failed: " + e.getMessage());
    }
  }

  /**
   * Get account by ID.
   * GET /api/cabinet/{cabinetId}/account/{id}
   *
   * @param cabinetId cabinet ID
   * @param accountId account ID
   * @return account
   */
  public Account getAccount(long cabinetId, long accountId) {
    try {
      return getRestClient().get(API + "cabinet/" + cabinetId + "/account/" + accountId, Account.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Account request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Account request failed: " + e.getMessage());
    }
  }

  /**
   * Get limited account info by UUID.
   * GET /api/account/info/{uuid}
   * Returns limited info (id, uuid, displayName, initials, creationDate).
   *
   * @param uuid account UUID
   * @return account with limited info
   */
  @Nullable
  public Account getAccountInfo(@NonNull String uuid) {
    try {
      return getRestClient().get(API + "account/info/" + uuid, Account.class);
    }
    catch (HttpClientErrorException e) {
      if (e.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
        return null;
      }
      LOG.error("Account info request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Account info request failed: " + e.getMessage());
    }
  }

  /**
   * Get account avatar URL.
   * GET /api/account/avatar/{uuid}
   * Public endpoint - returns binary PNG image.
   *
   * @param uuid account UUID
   * @return avatar URL
   */
  public String getAvatarUrl(String uuid) {
    return getRestClient().getBaseUrl() + API + "account/avatar/" + uuid;
  }

  /**
   * Search accounts by term.
   * POST /api/account/search
   * Searches displayName, initials, UUID.
   *
   * @param term search term
   * @return list of matching accounts
   */
  public List<Account> searchAccounts(String term) {
    try {
      Map<String, Object> data = new HashMap<>();
      if (term == null) {
        term = "";
      }

      data.put("term", term);
      return Arrays.asList(getRestClient().post(API + "account/search", data, Account[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Account search failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Account search failed: " + e.getMessage());
    }
    catch (Exception e) {
      LOG.error("Account search failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Account search failed: " + e.getMessage());
    }
  }

  /**
   * Create a new account.
   * POST /api/cabinet/{cabinetId}/account/create
   *
   * @param cabinetId cabinet ID
   * @param account   account data
   * @return created account
   */
  public Account create(long cabinetId, @NonNull Account account) throws Exception {
    try {
      return getRestClient().post(API + "cabinet/" + cabinetId + "/account/create", account, Account.class);
    }
    catch (HttpClientErrorException e) {
      throw new ResponseStatusException(e.getStatusCode(), "Account creation failed: " + e.getMessage());
    }
  }

  /**
   * Create a new account with avatar file.
   * POST /api/cabinet/{cabinetId}/account/create + avatar upload
   *
   * @param cabinetId cabinet ID
   * @param account   account data
   * @param avatar    avatar file
   * @param listener  upload progress listener
   * @return created account
   */
  public Account create(long cabinetId, @NonNull Account account, File avatar, @Nullable FileUploadProgressListener listener) throws Exception {
    try {
      Account newAccount = getRestClient().post(API + "cabinet/" + cabinetId + "/account/create", account, Account.class);
      updateAvatar(cabinetId, newAccount, avatar, listener);
      return newAccount;
    }
    catch (HttpClientErrorException e) {
      throw new ResponseStatusException(e.getStatusCode(), "Account creation failed: " + e.getMessage());
    }
    catch (RestClientException e) {
      throw e;
    }
    catch (Exception e) {
      LOG.error("Failed to create account: " + RestClient.mask(e.getMessage()), e);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Account creation failed: " + e.getMessage());
    }
  }

  /**
   * Create a new account with avatar image.
   * POST /api/cabinet/{cabinetId}/account/create + avatar upload
   *
   * @param cabinetId cabinet ID
   * @param account   account data
   * @param avatar    avatar image
   * @param listener  upload progress listener
   * @return created account
   */
  public Account create(long cabinetId, @NonNull Account account, BufferedImage avatar, @Nullable FileUploadProgressListener listener) throws Exception {
    try {
      Account newAccount = getRestClient().post(API + "cabinet/" + cabinetId + "/account/create", account, Account.class);
      updateAvatar(cabinetId, newAccount, avatar, listener);
      return newAccount;
    }
    catch (HttpClientErrorException e) {
      throw new ResponseStatusException(e.getStatusCode(), "Account creation failed: " + e.getMessage());
    }
    catch (RestClientException e) {
      throw e;
    }
    catch (Exception e) {
      LOG.error("Failed to create account: " + RestClient.mask(e.getMessage()), e);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Account creation failed: " + e.getMessage());
    }
  }

  /**
   * Update an account.
   * POST /api/cabinet/{cabinetId}/account/update
   * Account must have uuid set.
   *
   * @param cabinetId cabinet ID
   * @param account   account data with uuid
   * @return updated account
   */
  public Account update(long cabinetId, @NonNull Account account) throws Exception {
    try {
      return getRestClient().post(API + "cabinet/" + cabinetId + "/account/update", account, Account.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Failed to update account: " + RestClient.mask(e.getMessage()), e);
      throw new ResponseStatusException(e.getStatusCode(), "Account update failed: " + e.getMessage());
    }
  }

  /**
   * Update account avatar with BufferedImage.
   * POST /api/cabinet/{cabinetId}/account/avatar
   *
   * @param cabinetId  cabinet ID
   * @param newAccount account
   * @param avatar     avatar image
   * @param listener   upload progress listener
   * @return true if successful
   */
  public boolean updateAvatar(long cabinetId, @NonNull Account newAccount, BufferedImage avatar, @Nullable FileUploadProgressListener listener) {
    try {
      if (avatar.getHeight() > MAX_BADGE_SIZE || avatar.getWidth() > MAX_BADGE_SIZE) {
        avatar = ImageUtil.resizeImage(avatar, MAX_BADGE_SIZE);
      }
      File avatarTemp = File.createTempFile("avatar", ".png");
      avatarTemp.deleteOnExit();
      AvatarUtil.write(avatar, avatarTemp);
      LOG.info("Written avatar temp file " + avatarTemp.getAbsolutePath() + ", " + avatarTemp.length() / 1024 + "kb.");

      return updateAvatar(cabinetId, newAccount, avatarTemp, listener);
    }
    catch (HttpClientErrorException e) {
      throw new ResponseStatusException(e.getStatusCode(), "Avatar update failed: " + e.getMessage());
    }
    catch (RestClientException e) {
      throw e;
    }
    catch (Exception e) {
      LOG.error("Failed to update avatar: " + RestClient.mask(e.getMessage()), e);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Avatar update failed: " + e.getMessage());
    }
  }

  /**
   * Update account avatar with File.
   * POST /api/cabinet/{cabinetId}/account/avatar
   *
   * @param cabinetId  cabinet ID
   * @param newAccount account
   * @param avatar     avatar file
   * @param listener   upload progress listener
   * @return true if successful
   */
  public boolean updateAvatar(long cabinetId, @NonNull Account newAccount, File avatar, @Nullable FileUploadProgressListener listener) {
    if (avatar == null || !avatar.exists()) {
      LOG.warn("Avatar upload canceled, file does not exist.");
      return false;
    }
    return UploadUtil.upload(getRestClient(), avatar, API + "cabinet/" + cabinetId + "/account/avatar", newAccount.getId());
  }

  /**
   * Delete an account.
   * DELETE /api/cabinet/{cabinetId}/account/delete/{id}
   *
   * @param cabinetId cabinet ID
   * @param accountId account ID
   * @return true if successful
   */
  public boolean deleteAccount(long cabinetId, long accountId) {
    try {
      return getRestClient().delete(API + "cabinet/" + cabinetId + "/account/delete/" + accountId);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Account deletion failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Account deletion failed: " + e.getMessage());
    }
  }

  /**
   * Get player rankings with pagination.
   * GET /api/players/ranks
   *
   * @param page     page number (0-based)
   * @param pageSize number of results per page
   * @return paginated ranked accounts
   */
  public RankedAccountPagingResult getRankedAccounts(int page, int pageSize) {
    try {
      String url = API + "players/ranks?page=" + page + "&pageSize=" + pageSize;
      return getRestClient().get(url, RankedAccountPagingResult.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Ranks request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Ranks request failed: " + e.getMessage());
    }
  }

  /**
   * Get player rankings with pagination and ordering.
   * GET /api/players/ranks
   *
   * @param page     page number (0-based)
   * @param pageSize number of results per page
   * @param order    sort order ("asc" or "desc")
   * @param orderBy  sort field ("0"=Ranking, "1"=Points, "2"=DisplayName)
   * @return paginated ranked accounts
   */
  public RankedAccountPagingResult getRankedAccounts(int page, int pageSize, String order, String orderBy) {
    try {
      String url = API + "players/ranks?page=" + page + "&pageSize=" + pageSize + "&order=" + order + "&orderBy=" + orderBy;
      return getRestClient().get(url, RankedAccountPagingResult.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Ranks request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Ranks request failed: " + e.getMessage());
    }
  }

  /**
   * Search player rankings.
   * GET /api/players/ranks
   *
   * @param page     page number (0-based)
   * @param pageSize number of results per page
   * @param term     search term for displayName
   * @return paginated ranked accounts matching search
   */
  public RankedAccountPagingResult searchRankedAccounts(int page, int pageSize, String term) {
    try {
      String url = API + "players/ranks?page=" + page + "&pageSize=" + pageSize + "&term=" + term;
      return getRestClient().get(url, RankedAccountPagingResult.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Ranks search failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Ranks search failed: " + e.getMessage());
    }
  }

  /**
   * Get single player rank by UUID.
   * GET /api/rank/{uuid}
   *
   * @param uuid account UUID
   * @return ranked account
   */
  public RankedAccount getRankedAccount(String uuid) {
    try {
      return getRestClient().get(API + "rank/" + uuid, RankedAccount.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Rank request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Rank request failed: " + e.getMessage());
    }
  }

  /**
   * Get account by UUID using search.
   *
   * @param uuid account UUID
   * @return account or null if not found
   */
  @Nullable
  public Account getAccountByUuid(@NonNull String uuid) {
    try {
      return findAccountByUuid(uuid);
    }
    catch (Exception e) {
      LOG.error("Account request '{}' failed: {}", "account/search", RestClient.mask(e.getMessage()));
      return null;
    }
  }

  /**
   * Same as {@link #getAccountByUuid(String)}, but a failed request can be distinguished from a missing account.
   *
   * @return account or null if not found
   * @throws ResponseStatusException if the request failed, e.g. because VPin Mania can not be reached
   */
  @Nullable
  public Account findAccountByUuid(@NonNull String uuid) {
    return searchAccounts(uuid).stream().filter(a -> uuid.equals(a.getUuid())).findFirst().orElse(null);
  }
}
