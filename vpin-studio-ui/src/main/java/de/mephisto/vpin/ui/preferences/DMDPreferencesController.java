package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.dmd.DMDDeviceIniConfiguration;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.Pane;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;

public class DMDPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(DMDPreferencesController.class);

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private TextField networkUrlText;

  @FXML
  private CheckBox networkStreamCheckbox;

  @FXML
  private Label networkStreamErrorLabel;

  @FXML
  private Button networkUrlUpdateBtn;

  @FXML
  private CheckBox virtualdmdEnabledCheckbox;
  @FXML
  private CheckBox virtualdmdStayOnTopCheckbox;
  @FXML
  private CheckBox virtualdmdIgnoreAspectRatioCheckbox;
  @FXML
  private CheckBox virtualdmdUseRegistryCheckbox;

  @FXML
  private Label dmdDeviceDescription1;
  @FXML
  private Label dmdDeviceDescription2;
  @FXML
  private Label noDmdDeviceIni;
  @FXML
  private Pane networkCard;
  @FXML
  private Pane virtualDmdCard;

  @FXML
  private Pane vpxCard;
  @FXML
  private Label vpxHint;
  @FXML
  private CheckBox vpxStream;
  @FXML
  private Pane vpxUrlBox;
  @FXML
  private Label vpxUrlError;
  @FXML
  private Button vpxUrlUpdateBtn;

  private VpxPluginSettingsCard vpxPluginSettingsCard;

  private DMDDeviceIniConfiguration dmdDeviceIni;

  private boolean inInitialize;


  @FXML
  private void onNetworkUrlUpdate(ActionEvent event) {
    if (dmdDeviceIni == null) {
      return;
    }
    // empty the url so that server put the correct one
    dmdDeviceIni.setWebSocketUrl(null);
    saveDmdDeviceIni();
  }  

  @FXML
  private void onVpxUrlUpdate() {
    // enabling the stream also sets the URL
    vpxPluginSettingsCard.save(VpxPluginSettings.Setting.DmdStream, 1);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.inInitialize = true;

    VpxPluginSettingsCard vpxSettingsCard = new VpxPluginSettingsCard(vpxCard, vpxHint, List.of(vpxStream, vpxUrlUpdateBtn), this::showVpxSettings,
        settings -> settings.isDmdUtilInstalled() ? null : Messages.get("pref.dmd.vpx_plugin_missing"));
    vpxStream.selectedProperty().addListener((observable, oldValue, newValue) -> vpxSettingsCard.save(VpxPluginSettings.Setting.DmdStream, newValue ? 1 : 0));
    this.vpxPluginSettingsCard = vpxSettingsCard;

    for (Node node : List.of(dmdDeviceDescription1, dmdDeviceDescription2, networkCard, virtualDmdCard)) {
      VpxPluginSettingsCard.setVisible(node, Features.DMD_DEVICE_INI);
    }

    List<GameEmulatorRepresentation> filtered = Features.DMD_DEVICE_INI ? new ArrayList<>(client.getEmulatorService().getVpxGameEmulators())
        : new ArrayList<>(VpxPluginSettingsCard.getEmulators());
    this.emulatorCombo.setItems(FXCollections.observableList(filtered));

    this.emulatorCombo.valueProperty().addListener(new ChangeListener<GameEmulatorRepresentation>() {
      @Override
      public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
        dmdDeviceIni = null;
        if (newValue != null && Features.DMD_DEVICE_INI) {
          dmdDeviceIni = client.getDmdService().getDMDDeviceIniConfiguration(newValue.getId());
        }
        refresUI();
        vpxPluginSettingsCard.show(newValue);
      }
    });

    networkStreamCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      if (!inInitialize && dmdDeviceIni != null) {
        dmdDeviceIni.setNetworkStreamEnabled(t1);
        saveDmdDeviceIni();
      }
    });


    virtualdmdEnabledCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      if (!inInitialize && dmdDeviceIni != null) {
        dmdDeviceIni.setEnabled(t1);
        saveDmdDeviceIni();
      }
    });

    virtualdmdStayOnTopCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      if (!inInitialize && dmdDeviceIni != null) {
        dmdDeviceIni.setStayOnTop(t1);
        saveDmdDeviceIni();
      }
    });

    virtualdmdIgnoreAspectRatioCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      if (!inInitialize && dmdDeviceIni != null) {
        dmdDeviceIni.setIgnoreAspectRatio(t1);
        saveDmdDeviceIni();
      }
    });

    virtualdmdUseRegistryCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      if (!inInitialize && dmdDeviceIni != null) {
        dmdDeviceIni.setUseRegistry(t1);
        saveDmdDeviceIni();
      }
    });

    networkUrlText.setDisable(true);
    networkStreamCheckbox.setDisable(true);
    virtualdmdEnabledCheckbox.setDisable(true);
    virtualdmdStayOnTopCheckbox.setDisable(true);
    virtualdmdIgnoreAspectRatioCheckbox.setDisable(true);
    virtualdmdUseRegistryCheckbox.setDisable(true);

    if (!filtered.isEmpty()) {
      emulatorCombo.getSelectionModel().select(0);
    }

    this.inInitialize = false;
  }

  private void saveDmdDeviceIni() {
    this.dmdDeviceIni = client.getDmdService().saveDmdDeviceIni(dmdDeviceIni);
    refresUI();
  }

  private void refresUI() {
    // showing the values must not trigger the save listeners
    boolean initializing = inInitialize;
    inInitialize = true;
    try {
      showValues();
    }
    finally {
      inInitialize = initializing;
    }
  }

  private void showValues() {
    networkStreamCheckbox.setDisable(dmdDeviceIni == null);
    virtualdmdEnabledCheckbox.setDisable(dmdDeviceIni == null);
    virtualdmdStayOnTopCheckbox.setDisable(dmdDeviceIni == null);
    virtualdmdIgnoreAspectRatioCheckbox.setDisable(dmdDeviceIni == null);
    virtualdmdUseRegistryCheckbox.setDisable(dmdDeviceIni == null);

    VpxPluginSettingsCard.setVisible(noDmdDeviceIni, Features.DMD_DEVICE_INI && dmdDeviceIni == null);
    boolean available = dmdDeviceIni != null;
    networkStreamCheckbox.setSelected(available && dmdDeviceIni.isNetworkStreamEnabled());
    networkUrlText.setText(available ? dmdDeviceIni.getWebSocketUrl() : "");

    boolean warningVisible = available && dmdDeviceIni.isNetworkStreamEnabled() && dmdDeviceIni.isWebSocketUrlInvalid();
    networkStreamErrorLabel.setVisible(warningVisible);
    networkUrlUpdateBtn.setVisible(warningVisible);

    virtualdmdEnabledCheckbox.setSelected(available && dmdDeviceIni.isEnabled());
    virtualdmdStayOnTopCheckbox.setSelected(available && dmdDeviceIni.isStayOnTop());
    virtualdmdIgnoreAspectRatioCheckbox.setSelected(available && dmdDeviceIni.isIgnoreAspectRatio());
    virtualdmdUseRegistryCheckbox.setSelected(available && dmdDeviceIni.isUseRegistry());
  }

  private void showVpxSettings(VpxPluginSettings settings) {
    vpxStream.setSelected(settings.isDmdStream());
    vpxStream.setDisable(settings.getIniFile() == null || (!settings.isDmdUtilInstalled() && !settings.isDmdStream()));
    vpxUrlError.setText(Messages.get("pref.dmd.vpx_url_invalid", settings.getDmdStreamUrl()));
    VpxPluginSettingsCard.setVisible(vpxUrlBox, settings.isDmdStream() && settings.isDmdStreamUrlInvalid());
  }
}
