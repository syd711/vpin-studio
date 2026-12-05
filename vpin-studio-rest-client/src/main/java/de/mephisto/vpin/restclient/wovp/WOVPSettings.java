package de.mephisto.vpin.restclient.wovp;

import de.mephisto.vpin.restclient.Secret;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;

public class WOVPSettings extends JsonSettings {
  /*
   * The API keys are stored on the VPin Studio players. These slots hold the keys of older versions that are not
   * assigned to a player yet: the server assigns them automatically if it can, the rest is assigned in the preferences.
   */
  @Secret
  private String apiKey1;
  @Secret
  private String apiKey2;
  @Secret
  private String apiKey3;
  @Secret
  private String apiKey4;
  @Secret
  private String apiKey5;
  private boolean badgeEnabled;
  private boolean enabled;

  private boolean apiKey1Enabled = true;
  private boolean apiKey2Enabled = true;
  private boolean apiKey3Enabled = true;
  private boolean apiKey4Enabled = true;
  private boolean apiKey5Enabled = true;

  private boolean taggingEnabled;
  private boolean resetHighscores = true;
  private boolean autoPatchTables = true;
  private boolean useScoreSubmitter = true;
  private boolean allowAdditionalInput = false;
  /**
   * Set once the server has tried to assign the keys of the slots to the VPin Studio players.
   */
  private boolean legacyKeysMigrated = false;

  public boolean isLegacyKeysMigrated() {
    return legacyKeysMigrated;
  }

  public void setLegacyKeysMigrated(boolean legacyKeysMigrated) {
    this.legacyKeysMigrated = legacyKeysMigrated;
  }
  private List<String> tags = new ArrayList<>();

  @JsonIgnore
  public String getApiKey(int activeUser) {
      return switch (activeUser) {
          case 1 -> getApiKey1();
          case 2 -> getApiKey2();
          case 3 -> getApiKey3();
          case 4 -> getApiKey4();
          case 5 -> getApiKey5();
          default -> throw new UnsupportedOperationException("No valid user id set.");
      };
  }

  @JsonIgnore
  public boolean isApiKeyEnabled(int activeUser) {
      return switch (activeUser) {
          case 1 -> isApiKey1Enabled();
          case 2 -> isApiKey2Enabled();
          case 3 -> isApiKey3Enabled();
          case 4 -> isApiKey4Enabled();
          case 5 -> isApiKey5Enabled();
          default -> throw new UnsupportedOperationException("No valid user id set.");
      };
  }

  @JsonIgnore
  public void setApiKey(int index, String apiKey) {
    switch (index) {
      case 1 -> setApiKey1(apiKey);
      case 2 -> setApiKey2(apiKey);
      case 3 -> setApiKey3(apiKey);
      case 4 -> setApiKey4(apiKey);
      case 5 -> setApiKey5(apiKey);
      default -> throw new UnsupportedOperationException("No valid user id set.");
    }
  }

  @JsonIgnore
  public void setApiKeyEnabled(int index, boolean enabled) {
    switch (index) {
      case 1 -> setApiKey1Enabled(enabled);
      case 2 -> setApiKey2Enabled(enabled);
      case 3 -> setApiKey3Enabled(enabled);
      case 4 -> setApiKey4Enabled(enabled);
      case 5 -> setApiKey5Enabled(enabled);
      default -> throw new UnsupportedOperationException("No valid user id set.");
    }
  }

  @JsonIgnore
  public List<String> getApiKeys() {
    List<String> result = new ArrayList<>();
    int index = 1;
    while (index <= 5) {
      String apiKey = getApiKey(index);
      if (!StringUtils.isEmpty(apiKey) && isApiKeyEnabled(index)) {
        result.add(apiKey);
      }
      index++;
    }
    return result;
  }

  public boolean isAllowAdditionalInput() {
    return allowAdditionalInput;
  }

  public void setAllowAdditionalInput(boolean allowAdditionalInput) {
    this.allowAdditionalInput = allowAdditionalInput;
  }

  public boolean isApiKey1Enabled() {
    return apiKey1Enabled;
  }

  public void setApiKey1Enabled(boolean apiKey1Enabled) {
    this.apiKey1Enabled = apiKey1Enabled;
  }

  public boolean isApiKey2Enabled() {
    return apiKey2Enabled;
  }

  public void setApiKey2Enabled(boolean apiKey2Enabled) {
    this.apiKey2Enabled = apiKey2Enabled;
  }

  public boolean isApiKey3Enabled() {
    return apiKey3Enabled;
  }

  public void setApiKey3Enabled(boolean apiKey3Enabled) {
    this.apiKey3Enabled = apiKey3Enabled;
  }

  public boolean isApiKey4Enabled() {
    return apiKey4Enabled;
  }

  public void setApiKey4Enabled(boolean apiKey4Enabled) {
    this.apiKey4Enabled = apiKey4Enabled;
  }

  public boolean isApiKey5Enabled() {
    return apiKey5Enabled;
  }

  public void setApiKey5Enabled(boolean apiKey5Enabled) {
    this.apiKey5Enabled = apiKey5Enabled;
  }

  public boolean isUseScoreSubmitter() {
    return useScoreSubmitter;
  }

  public void setUseScoreSubmitter(boolean useScoreSubmitter) {
    this.useScoreSubmitter = useScoreSubmitter;
  }

  public boolean isAutoPatchTables() {
    return autoPatchTables;
  }

  public void setAutoPatchTables(boolean autoPatchTables) {
    this.autoPatchTables = autoPatchTables;
  }

  public boolean isResetHighscores() {
    return resetHighscores;
  }

  public void setResetHighscores(boolean resetHighscores) {
    this.resetHighscores = resetHighscores;
  }

  public boolean isTaggingEnabled() {
    return taggingEnabled;
  }

  public void setTaggingEnabled(boolean taggingEnabled) {
    this.taggingEnabled = taggingEnabled;
  }

  public List<String> getTags() {
    return tags;
  }

  public void setTags(List<String> tags) {
    this.tags = tags;
  }

  public String getApiKey1() {
    return apiKey1;
  }

  public void setApiKey1(String apiKey1) {
    this.apiKey1 = apiKey1;
  }

  public String getApiKey2() {
    return apiKey2;
  }

  public void setApiKey2(String apiKey2) {
    this.apiKey2 = apiKey2;
  }

  public String getApiKey3() {
    return apiKey3;
  }

  public void setApiKey3(String apiKey3) {
    this.apiKey3 = apiKey3;
  }

  public String getApiKey4() {
    return apiKey4;
  }

  public void setApiKey4(String apiKey4) {
    this.apiKey4 = apiKey4;
  }

  public String getApiKey5() {
    return apiKey5;
  }

  public void setApiKey5(String apiKey5) {
    this.apiKey5 = apiKey5;
  }

  public boolean isBadgeEnabled() {
    return badgeEnabled;
  }

  public void setBadgeEnabled(boolean badgeEnabled) {
    this.badgeEnabled = badgeEnabled;
  }

  public boolean isEnabled() {
    return enabled;
  }

  @JsonIgnore
  public boolean isApiKeySet() {
    return !StringUtils.isEmpty(apiKey1) ||
        !StringUtils.isEmpty(apiKey2) ||
        !StringUtils.isEmpty(apiKey3) ||
        !StringUtils.isEmpty(apiKey4) ||
        !StringUtils.isEmpty(apiKey5);
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.WOVP_SETTINGS;
  }
}
