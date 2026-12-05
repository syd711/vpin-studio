package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.connectors.wovp.models.ApiKeyValidationResponse;
import de.mephisto.vpin.restclient.wovp.WovpStatus;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;

import java.text.DateFormat;

/**
 * The WOVP account of an API key as status pill, used by the WOVP preferences and the player dialog.
 */
public class WovpAccountUI {

  private WovpAccountUI() {
  }

  public static Label createPill() {
    Label pill = new Label();
    pill.setMinWidth(0);
    pill.setMaxWidth(220);
    return pill;
  }

  /**
   * Shows the account of the key as known by the server, nothing if there is no key.
   */
  public static void showStatus(Label pill, WovpStatus.@Nullable WovpApiKeyStatus status) {
    if (status == null) {
      clear(pill);
    }
    else if (status.isValid()) {
      showAccount(pill, status.getPlayerName(), status.getPlayerId());
    }
    else if (status.getStatusCode() > 0) {
      showError(pill, Messages.get("pref.wovp.player.rejected"), Messages.get("dialog.api_key_validation_failed.rejected", String.valueOf(status.getStatusCode())));
    }
    else {
      showUnknown(pill, Messages.get(status.isDisabled() ? "pref.wovp.player.disabled" : "pref.wovp.player.not_validated"));
    }
  }

  /**
   * Shows the result of an explicit test of a key.
   */
  public static void showValidation(Label pill, @Nullable ApiKeyValidationResponse response) {
    if (response != null && response.isSuccess()) {
      showAccount(pill, response.getName(), response.getUserId());
    }
    else if (response != null && response.getStatusCode() >= 400 && response.getStatusCode() < 500 && response.getStatusCode() != 429) {
      showError(pill, Messages.get("pref.wovp.player.rejected"), getValidationFailure(response));
    }
    else {
      //not reachable or rate limited: the key itself may be fine
      showUnknown(pill, Messages.get("pref.wovp.player.not_validated"));
      String failure = getValidationFailure(response);
      pill.setTooltip(StringUtils.isEmpty(failure) ? null : new Tooltip(failure));
    }
  }

  public static void clear(Label pill) {
    setStyle(pill, null);
    pill.setText(null);
    pill.setGraphic(null);
    pill.setTooltip(null);
  }

  private static void showAccount(Label pill, String name, String id) {
    setStyle(pill, "sm-pill-ok");
    pill.setText(name);
    FontIcon icon = new FontIcon("bi-person-check");
    icon.setIconSize(14);
    icon.getStyleClass().add("c-icon-ok");
    pill.setGraphic(icon);
    pill.setTooltip(new Tooltip(Messages.get("pref.wovp.player.tooltip", name, id)));
  }

  private static void showError(Label pill, String text, @Nullable String tooltip) {
    setStyle(pill, "sm-pill-error");
    pill.setText(text);
    pill.setGraphic(null);
    pill.setTooltip(StringUtils.isEmpty(tooltip) ? null : new Tooltip(tooltip));
  }

  private static void showUnknown(Label pill, String text) {
    setStyle(pill, "sm-pill-unknown");
    pill.setText(text);
    pill.setGraphic(null);
    pill.setTooltip(null);
  }

  private static void setStyle(Label pill, @Nullable String style) {
    pill.getStyleClass().removeAll("sm-pill", "sm-pill-ok", "sm-pill-error", "sm-pill-unknown");
    if (style != null) {
      pill.getStyleClass().addAll("sm-pill", style);
    }
  }

  /**
   * Explains why WOVP did not accept the key: unreachable, rate limited, rejected or another HTTP status.
   */
  @Nullable
  public static String getValidationFailure(@Nullable ApiKeyValidationResponse test) {
    if (test == null) {
      return null;
    }
    if (!StringUtils.isEmpty(test.getErrorMessage())) {
      return Messages.get("dialog.api_key_validation_failed.unreachable", test.getErrorMessage());
    }
    int statusCode = test.getStatusCode();
    if (statusCode == 429 && test.getBlockedUntil() != null) {
      return Messages.get("dialog.api_key_validation_failed.blocked", DateFormat.getTimeInstance(DateFormat.SHORT).format(test.getBlockedUntil()));
    }
    if (statusCode == 429) {
      return Messages.get("dialog.api_key_validation_failed.too_many_requests");
    }
    if (statusCode == 400 || statusCode == 401 || statusCode == 403 || statusCode == 404) {
      return Messages.get("dialog.api_key_validation_failed.rejected", String.valueOf(statusCode));
    }
    if (statusCode > 0) {
      return Messages.get("dialog.api_key_validation_failed.status", String.valueOf(statusCode));
    }
    return null;
  }
}
