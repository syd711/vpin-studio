package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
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
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * Client for cabinet management operations.
 * API endpoints: /api/cabinet/*
 */
public class CabinetClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(CabinetClient.class);
  private final static int MAX_BADGE_SIZE = 300;

  private volatile Cabinet cabinet;

  public CabinetClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Get cabinet by ID.
   * GET /api/cabinet/{cabinetId}
   *
   * @param cabinetId cabinet ID
   * @return cabinet or null if not found
   */
  @Nullable
  public Cabinet getCabinet(long cabinetId) {
    try {
      return getRestClient().get(API + "cabinet/" + cabinetId, Cabinet.class);
    }
    catch (HttpClientErrorException e) {
      if (e.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
        return null;
      }
      LOG.error("Cabinet request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet request failed: " + e.getMessage());
    }
  }

  /**
   * Get cabinet by ID.
   * GET /api/cabinet/{cabinetId}
   *
   * @param cabinetUuid cabinet ID
   * @return cabinet or null if not found
   */
  @Nullable
  public Cabinet getCabinet(String cabinetUuid) {
    try {
      return getRestClient().get(API + "cabinet/" + cabinetUuid, Cabinet.class);
    }
    catch (HttpClientErrorException e) {
      if (e.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
        return null;
      }
      LOG.error("Cabinet request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet request failed: " + e.getMessage());
    }
  }

  /**
   * Loads the default cabinet and caches it.
   * GET /api/cabinet/{cabinetId}
   * If VPin Mania can not be reached, the cabinet that is already cached is kept.
   *
   * @param uuid cabinet UUID
   * @return cabinet or null if not found
   */
  @Nullable
  public synchronized Cabinet getDefaultCabinetCached(@NonNull String uuid) {
    try {
      cabinet = getRestClient().getOrThrow(API + "cabinet/" + uuid, Cabinet.class);
      return cabinet;
    }
    catch (ResourceAccessException e) {
      LOG.error("Cabinet request failed, VPin Mania can not be reached: " + RestClient.mask(e.getMessage()));
      if (cabinet != null && !uuid.equals(cabinet.getUuid())) {
        cabinet = null;
      }
      return cabinet;
    }
    catch (HttpClientErrorException e) {
      if (e.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
        cabinet = null;
        return null;
      }
      LOG.error("Cabinet request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet request failed: " + e.getMessage());
    }
  }

  /**
   * Get cached cabinet or fetch if not cached.
   *
   * @return cached cabinet
   */
  @Nullable
  public Cabinet getDefaultCabinetCached() {
    return this.cabinet;
  }

  /**
   * Get cabinets by user UUID.
   * GET /api/cabinets/user/{userUuid}
   * Public endpoint - no authentication required.
   *
   * @param userUuid user's UUID
   * @return list of cabinets belonging to the user
   */
  public List<Cabinet> getCabinetsByUserUuid(@NonNull String userUuid) {
    try {
      return Arrays.asList(getRestClient().get(API + "cabinets/user/" + userUuid, Cabinet[].class));
    }
    catch (HttpClientErrorException e) {
      if (e.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
        return Arrays.asList();
      }
      LOG.error("Get cabinets by user UUID failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Get cabinets by user UUID failed: " + e.getMessage());
    }
  }

  /**
   * Search cabinets by term.
   * GET /api/cabinet/search/{term}
   * Public endpoint - no authentication required.
   *
   * @param term search term (UUID or display name)
   * @return list of cabinet UUIDs
   */
  public List<String> search(String term) {
    try {
      return Arrays.asList(getRestClient().get(API + "cabinet/search/" + term, String[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Failed to search cabinet: " + RestClient.mask(e.getMessage()), e);
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet search failed: " + e.getMessage());
    }
  }

  /**
   * Get cabinet avatar URL.
   * GET /api/cabinet/avatar/{uuid}
   * Public endpoint - returns binary PNG image.
   *
   * @param uuid cabinet UUID
   * @return avatar URL
   */
  public String getAvatarUrl(String uuid) {
    return getRestClient().getBaseUrl() + API + "cabinet/avatar/" + uuid;
  }

  /**
   * Get accounts for a cabinet.
   * GET /api/cabinet/{cabinetId}/accounts/{uuid}
   *
   * @param cabinetId requesting cabinet ID (for permission check)
   * @param uuid      target cabinet UUID
   * @return list of accounts
   */
  public List<Account> getAccounts(long cabinetId, String uuid) {
    try {
      return Arrays.asList(getRestClient().get(API + "cabinet/" + cabinetId + "/accounts/" + uuid, Account[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Cabinet accounts request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet accounts request failed: " + e.getMessage());
    }
  }

  /**
   * Get all accounts for own cabinet.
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
      LOG.error("Cabinet accounts request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet accounts request failed: " + e.getMessage());
    }
  }

  /**
   * Create a new cabinet.
   * POST /api/cabinet/create
   * Authentication optional (links to user if authenticated).
   *
   * @param cabinet  cabinet data
   * @param avatar   avatar image
   * @param listener upload progress listener
   * @return created cabinet
   */
  public Cabinet register(Cabinet cabinet, BufferedImage avatar, FileUploadProgressListener listener) throws Exception {
    try {
      if (avatar.getHeight() > MAX_BADGE_SIZE || avatar.getWidth() > MAX_BADGE_SIZE) {
        avatar = ImageUtil.resizeImage(avatar, MAX_BADGE_SIZE);
      }

      File avatarTemp = File.createTempFile("avatar", ".png");
      avatarTemp.deleteOnExit();
      AvatarUtil.write(avatar, avatarTemp);
      LOG.info("Written avatar temp file " + avatarTemp.getAbsolutePath() + ", " + avatarTemp.length() / 1024 + "kb.");

      Cabinet newCabinet = getRestClient().post(API + "cabinet/register", cabinet, Cabinet.class);
      this.cabinet = newCabinet;
      updateAvatar(newCabinet.getId(), avatarTemp, listener, false);
      avatarTemp.delete();

      return newCabinet;
    }
    catch (HttpClientErrorException e) {
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet creation failed: " + e.getMessage());
    }
    catch (RestClientException e) {
      throw e;
    }
    catch (Exception e) {
      LOG.error("Failed to create cabinet: " + RestClient.mask(e.getMessage()), e);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Cabinet creation failed: " + e.getMessage());
    }
  }

  /**
   * Update cabinet.
   * POST /api/cabinet/{cabinetId}/update
   *
   * @param cabinetId cabinet ID
   * @param cabinet   cabinet data
   * @return updated cabinet
   */
  public Cabinet update(long cabinetId, Cabinet cabinet) throws Exception {
    try {
      this.cabinet = getRestClient().post(API + "cabinet/" + cabinetId + "/update", cabinet, Cabinet.class);
      return this.cabinet;
    }
    catch (HttpClientErrorException e) {
      LOG.error("Failed to update cabinet: " + RestClient.mask(e.getMessage()), e);
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet update failed: " + e.getMessage());
    }
  }

  /**
   * Changes the default cabinet: the update request always contains the name, the status and the settings, and these are
   * changed by the Studio client, the Studio server and the website. So the change is applied to the current state of
   * VPin Mania and never to the cached cabinet, which would revert the changes of the others.
   *
   * @param change applies the change, returns false if there is nothing to update
   * @return the current cabinet or null if there is no (existing) default cabinet
   */
  @Nullable
  public synchronized Cabinet modifyDefaultCabinet(@NonNull Predicate<Cabinet> change) throws Exception {
    Cabinet cached = this.cabinet;
    if (cached == null) {
      return null;
    }

    try {
      Cabinet current = getRestClient().getOrThrow(API + "cabinet/" + cached.getUuid(), Cabinet.class);
      this.cabinet = current;
      if (current != null && change.test(current)) {
        return update(current);
      }
      return current;
    }
    catch (HttpClientErrorException e) {
      LOG.error("Cabinet request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet request failed: " + e.getMessage());
    }
  }

  /**
   * Update cabinet (uses cabinet's own ID).
   * POST /api/cabinet/{cabinetId}/update
   *
   * @param cabinet cabinet data (must have ID set)
   * @return updated cabinet
   */
  public Cabinet update(Cabinet cabinet) throws Exception {
    return update(cabinet.getId(), cabinet);
  }

  /**
   * Update cabinet avatar.
   * POST /api/cabinet/{cabinetId}/avatar
   *
   * @param cabinetId cabinet ID
   * @param avatar    avatar file
   * @param listener  upload progress listener
   * @param downscale whether to downscale large images
   * @return true if successful
   */
  public boolean updateAvatar(long cabinetId, File avatar, FileUploadProgressListener listener, boolean downscale) throws IOException {
    if (avatar == null || !avatar.exists()) {
      LOG.warn("Avatar upload canceled, file does not exist.");
      return false;
    }

    if (downscale) {
      BufferedImage avtr = ImageIO.read(avatar);
      if (avtr.getHeight() > MAX_BADGE_SIZE || avtr.getWidth() > MAX_BADGE_SIZE) {
        avtr = ImageUtil.resizeImage(avtr, MAX_BADGE_SIZE);
      }

      avatar = File.createTempFile("avatar", ".png");
      avatar.deleteOnExit();
      AvatarUtil.write(avtr, avatar);
    }

    return UploadUtil.upload(getRestClient(), avatar, API + "cabinet/" + cabinetId + "/avatar");
  }

  /**
   * Deletes the cabinet with the given UUID.
   *
   * @return true if the cabinet was deleted or does not exist anymore
   * @throws RuntimeException if the cabinet could not be deleted, e.g. because VPin Mania can not be reached
   */
  public boolean deleteCabinet(@NonNull String uuid) {
    Cabinet existing;
    try {
      existing = getRestClient().getOrThrow(API + "cabinet/" + uuid, Cabinet.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("Cabinet request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet request failed: " + e.getMessage());
    }
    if (existing == null) {
      LOG.info("The cabinet does not exist on VPin Mania anymore.");
      this.cabinet = null;
      return true;
    }
    return deleteCabinet(existing.getId());
  }

  /**
   * Delete cabinet.
   * DELETE /api/cabinet/{cabinetId}
   * Cascades delete to accounts, highscores, contacts.
   *
   * @param cabinetId cabinet ID
   * @return true if successful
   */
  public boolean deleteCabinet(long cabinetId) {
    try {
      boolean deleted = getRestClient().delete(API + "cabinet/" + cabinetId);
      this.cabinet = null;
      return deleted;
    }
    catch (HttpClientErrorException e) {
      LOG.error("Cabinet deletion failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Cabinet deletion failed: " + e.getMessage());
    }
  }

  /**
   * Clear cached cabinet.
   */
  public void clearCache() {
    this.cabinet = null;
  }
}
