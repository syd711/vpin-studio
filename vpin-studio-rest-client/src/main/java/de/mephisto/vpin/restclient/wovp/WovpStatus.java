package de.mephisto.vpin.restclient.wovp;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * The connection state of the WOVP integration: the validation result of the configured API keys
 * and the error of the last challenge synchronization.
 */
public class WovpStatus {
  private boolean enabled;
  private boolean apiKeySet;
  private List<WovpApiKeyStatus> apiKeys = new ArrayList<>();

  /**
   * The error of the last synchronization, null if it succeeded or did not run yet.
   */
  private String syncError;
  /**
   * The HTTP status WOVP answered the last synchronization with, 0 if not answered.
   */
  private int syncErrorStatusCode;
  private Date syncDate;
  /**
   * Set while WOVP blocks requests ("Too many requests"): the server sends no requests to WOVP until then.
   */
  private Date blockedUntil;

  public Date getBlockedUntil() {
    return blockedUntil;
  }

  public void setBlockedUntil(Date blockedUntil) {
    this.blockedUntil = blockedUntil;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public boolean isApiKeySet() {
    return apiKeySet;
  }

  public void setApiKeySet(boolean apiKeySet) {
    this.apiKeySet = apiKeySet;
  }

  public List<WovpApiKeyStatus> getApiKeys() {
    return apiKeys;
  }

  public void setApiKeys(List<WovpApiKeyStatus> apiKeys) {
    this.apiKeys = apiKeys;
  }

  public String getSyncError() {
    return syncError;
  }

  public void setSyncError(String syncError) {
    this.syncError = syncError;
  }

  public int getSyncErrorStatusCode() {
    return syncErrorStatusCode;
  }

  public void setSyncErrorStatusCode(int syncErrorStatusCode) {
    this.syncErrorStatusCode = syncErrorStatusCode;
  }

  public Date getSyncDate() {
    return syncDate;
  }

  public void setSyncDate(Date syncDate) {
    this.syncDate = syncDate;
  }

  public boolean isSyncAuthorizationError() {
    return syncErrorStatusCode == 401 || syncErrorStatusCode == 403;
  }

  /**
   * The validation result of the API key in the given settings slot (1-5). The key itself is not exposed.
   */
  public static class WovpApiKeyStatus {
    private int index;
    private boolean valid;
    private String playerName;
    private String playerId;
    private int statusCode;
    private String errorMessage;

    public int getIndex() {
      return index;
    }

    public void setIndex(int index) {
      this.index = index;
    }

    public boolean isValid() {
      return valid;
    }

    public void setValid(boolean valid) {
      this.valid = valid;
    }

    public String getPlayerName() {
      return playerName;
    }

    public void setPlayerName(String playerName) {
      this.playerName = playerName;
    }

    public String getPlayerId() {
      return playerId;
    }

    public void setPlayerId(String playerId) {
      this.playerId = playerId;
    }

    public int getStatusCode() {
      return statusCode;
    }

    public void setStatusCode(int statusCode) {
      this.statusCode = statusCode;
    }

    public String getErrorMessage() {
      return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
      this.errorMessage = errorMessage;
    }
  }
}
