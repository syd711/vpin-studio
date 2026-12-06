package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;

import java.util.ArrayList;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class DismissalUtil {
  public static void dismissValidation(GameRepresentation game, ValidationState validationState) {
    dismissValidations(game, List.of(validationState.getCode()));
  }

  /**
   * Dismisses the given validation codes for the game after the (optional) confirmation.
   *
   * @return true if the codes have been dismissed
   */
  public static boolean dismissValidations(GameRepresentation game, List<Integer> codes) {
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    if (uiSettings.isHideDismissConfirmations()) {
      dismiss(game, codes);
      return true;
    }

    ConfirmationResult confirmationResult = WidgetFactory.showConfirmationWithCheckbox(Studio.stage, Messages.get("msg.ignore_this_warning_for_future_validations_of", game.getGameDisplayName()), Messages.get("dialog.dismiss"),
      Messages.get("dialog.warning_reenable_hint"), null, Messages.get("dialog.do_not_show_again"), false);
    if (confirmationResult.isApplyClicked()) {
      return false;
    }

    dismiss(game, codes);
    if (confirmationResult.isChecked()) {
      uiSettings.setHideDismissConfirmations(true);
      client.getPreferenceService().setJsonPreference(uiSettings);
    }
    return true;
  }

  private static void dismiss(GameRepresentation game, List<Integer> codes) {
    List<Integer> ignoredValidations = game.getIgnoredValidations();
    if (ignoredValidations == null) {
      ignoredValidations = new ArrayList<>();
    }
    else {
      ignoredValidations = new ArrayList<>(ignoredValidations);
    }

    for (Integer code : codes) {
      if (!ignoredValidations.contains(code)) {
        ignoredValidations.add(code);
      }
    }

    game.setIgnoredValidations(ignoredValidations);

    try {
      client.getGameService().saveGame(game);
    } catch (Exception e) {
      WidgetFactory.showAlert(Studio.stage, e.getMessage());
    }
    EventManager.getInstance().notifyTableChange(game.getId(), null);
  }

  public static void dismissSelection(GameRepresentation game, List<Integer> codes) {
    List<Integer> ignoredValidations = new ArrayList<>(game.getIgnoredValidations());
    for (Integer code : codes) {
      if (!ignoredValidations.contains(code)) {
        ignoredValidations.add(code);
      }
    }

    game.setIgnoredValidations(ignoredValidations);
    try {
      client.getGameService().saveGame(game);
    } catch (Exception e) {
      WidgetFactory.showAlert(Studio.stage, e.getMessage());
    }
  }
}
