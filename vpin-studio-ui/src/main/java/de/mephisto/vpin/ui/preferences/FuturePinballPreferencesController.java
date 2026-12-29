package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.fp.FuturePinballSettings;
import de.mephisto.vpin.restclient.fp.FuturePinballSettings.DmdExtMode;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.util.StringConverter;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class FuturePinballPreferencesController implements Initializable {

  @FXML
  private Label tableOptionLabel;

  @FXML
  private ComboBox<DmdExtMode> dmdExtCombo;

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    boolean popper = FrontendType.Popper.equals(client.getFrontendService().getFrontendCached().getFrontendType());
    tableOptionLabel.setText(Messages.get(popper ? "pref.future_pinball.table_option_popper" : "pref.future_pinball.table_option"));

    FuturePinballSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.FUTURE_PINBALL_SETTINGS, FuturePinballSettings.class);
    dmdExtCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(DmdExtMode mode) {
        return mode != null ? Messages.get("pref.future_pinball.dmdext_mode_" + mode.name().toLowerCase()) : "";
      }

      @Override
      public DmdExtMode fromString(String s) {
        return null;
      }
    });
    dmdExtCombo.getItems().setAll(DmdExtMode.values());
    dmdExtCombo.setValue(settings.getDmdExtMode());
    dmdExtCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      settings.setDmdExtMode(newValue);
      client.getPreferenceService().setJsonPreference(settings);
    });
  }
}
