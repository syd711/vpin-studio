package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.dof.DOFSettings;
import de.mephisto.vpin.restclient.dof.DOFVpxConfigFolder;
import de.mephisto.vpin.restclient.dof.DOFVpxStatus;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.FolderChooserDialog;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class DOFPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(DOFPreferencesController.class);

  private final Debouncer debouncer = new Debouncer();

  @FXML
  private TextField apiKeyText;

  @FXML
  private TextField installationFolderText;

  @FXML
  private Button downloadBtn;

  @FXML
  private Button folderBtn;

  @FXML
  private Label dofFolderErrorLabel;

  @FXML
  private Label dofConfigHintLabel;

  @FXML
  private Spinner<Integer> syncInterval;

  @FXML
  private CheckBox syncCheckbox;

  @FXML
  private VBox vpxFoldersCard;

  @FXML
  private VBox vpxFoldersBox;

  @FXML
  private Label b2sDofWarning;

  @FXML
  private Label vpxDofOffHint;

  private DOFSettings settings;

  @FXML
  private void onFolder(ActionEvent event) {
    FolderRepresentation folder = FolderChooserDialog.open(installationFolderText.getText());
    if (folder != null) {
      this.installationFolderText.setText(folder.getPath());
    }
  }

  @FXML
  private void onLink() {
    Studio.browse("http://configtool.vpuniverse.com");
  }

  @FXML
  private void onDownload() {
    try {
      ProgressResultModel resultModel = ProgressDialog.createProgressDialog(new DOFSyncProgressModel());
      List<Object> results = resultModel.getResults();
      if (!results.isEmpty()) {
        Object o = results.getFirst();
        if (o instanceof String) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.dof_config_download_failed", String.valueOf(o)));
        }
        else {
          JobDescriptor result = (JobDescriptor) resultModel.getResults().getFirst();
          if (result.getError() != null) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.dof_configuration_download_failed"), result.getError());
          }
          else {
            PreferencesController.markDirty(PreferenceType.dofSettings);
            WidgetFactory.showInformation(Studio.stage, Messages.get("dialog.dof_configuration_download_finished_successfully"), null);
          }
          refresh();
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to sync dof: " + e.getMessage());
    }
  }

  /**
   * Called from the debouncer thread too: the server is read here, the controls are updated on the FX thread.
   */
  private void refresh() {
    DOFSettings loaded = client.getDofService().getSettings();
    DOFVpxStatus vpxStatus = loadVpxStatus();
    List<DOFVpxConfigFolder> vpxFolders = vpxStatus.getFolders();
    Runnable update = () -> {
      settings = loaded;
      boolean installationValid = !StringUtils.isEmpty(settings.getInstallationPath()) && settings.isValidDOFFolder();
      // VPX 10.9 reads its own config copy, so a cabinet without a DOF installation can be synchronized too
      downloadBtn.setDisable(StringUtils.isEmpty(apiKeyText.getText()) || (!installationValid && vpxFolders.isEmpty()));
      // servers before 6.2.1 only send "validDOFFolder"
      dofFolderErrorLabel.setVisible(settings.isBinariesMissing() || !settings.isValidDOFFolder());
      dofConfigHintLabel.setVisible(settings.isConfigFolderMissing());
      showVpxFolders(vpxFolders);
      showDisabledEmulators(vpxStatus.getDisabledEmulators());
      showB2SDofWarning(vpxStatus.getB2sDofPlugin());
    };
    if (Platform.isFxApplicationThread()) {
      update.run();
    }
    else {
      Platform.runLater(update);
    }

    client.getPreferenceService().notifyPreferenceChange(PreferenceNames.DOF_SETTINGS, null);
  }

  private static DOFVpxStatus loadVpxStatus() {
    try {
      return client.getDofService().getVpxStatus();
    }
    catch (Exception e) {
      LOG.error("Failed to load the VPX DOF config folders: {}", e.getMessage(), e);
      return new DOFVpxStatus();
    }
  }

  /**
   * VPX drives DOF with its plugin and the B2S server with its DirectOutput plugin: both open the same controllers.
   */
  private void showB2SDofWarning(@Nullable String b2sDofPlugin) {
    boolean show = b2sDofPlugin != null;
    if (show) {
      b2sDofWarning.setText(Messages.get("pref.dof.vpx_b2s_dof_warning", b2sDofPlugin));
    }
    b2sDofWarning.setVisible(show);
    b2sDofWarning.setManaged(show);
  }

  /**
   * The VPX 10.9 emulators without DOF effects, because their DOF plugin is off. Called after {@link #showVpxFolders(List)}.
   */
  private void showDisabledEmulators(List<String> emulators) {
    boolean show = emulators != null && !emulators.isEmpty();
    if (show) {
      vpxDofOffHint.setText(Messages.get("pref.dof.vpx_plugin_off", String.join(", ", emulators)));
      vpxFoldersCard.setVisible(true);
      vpxFoldersCard.setManaged(true);
    }
    vpxDofOffHint.setVisible(show);
    vpxDofOffHint.setManaged(show);
  }

  /**
   * One row per VPX emulator with the DOF plugin enabled, the card is hidden without one.
   */
  private void showVpxFolders(List<DOFVpxConfigFolder> folders) {
    vpxFoldersBox.getChildren().clear();
    for (DOFVpxConfigFolder folder : folders) {
      Label name = new Label(folder.getEmulatorName());
      name.getStyleClass().add("sm-text-bold");

      Label path = new Label(folder.getFolder());
      path.getStyleClass().addAll("sm-small", "sm-mono");
      path.setTextOverrun(OverrunStyle.LEADING_ELLIPSIS);
      path.setTooltip(new Tooltip(folder.getFolder()));

      Label source = new Label(Messages.get(folder.isDofPathSet() ? "pref.dof.vpx_set_by_dofpath" : "pref.dof.vpx_set_by_settings_folder"));
      source.getStyleClass().add("sm-small");

      VBox text = new VBox(2, name, path, source);
      HBox.setHgrow(text, Priority.ALWAYS);
      text.setMinWidth(0);

      DOFVpxConfigFolder.Status status = folder.getStatus() != null ? folder.getStatus() : DOFVpxConfigFolder.Status.MISSING;
      String statusKey = status.name().toLowerCase();
      Label pill = new Label(Messages.get("pref.dof.vpx_status." + statusKey));
      pill.getStyleClass().addAll("sm-pill", switch (status) {
        case OK -> "sm-pill-ok";
        case BASE_FOLDER_MISSING -> "sm-pill-error";
        default -> "sm-pill-warn";
      });
      pill.setMinWidth(Region.USE_PREF_SIZE);

      HBox header = new HBox(12, text, pill);
      header.setAlignment(Pos.TOP_LEFT);

      VBox row = new VBox(4, header);
      if (status != DOFVpxConfigFolder.Status.OK) {
        Label hint = new Label(Messages.get("pref.dof.vpx_hint." + statusKey));
        hint.getStyleClass().addAll("sm-text", "sm-version-warn");
        hint.setWrapText(true);
        row.getChildren().add(hint);
      }
      vpxFoldersBox.getChildren().add(row);
    }
    vpxFoldersCard.setVisible(!folders.isEmpty());
    vpxFoldersCard.setManaged(!folders.isEmpty());
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    settings = client.getDofService().getSettings();

    SpinnerValueFactory.IntegerSpinnerValueFactory factory1 = new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 30, 7);
    syncInterval.setValueFactory(factory1);
    syncInterval.getValueFactory().setValue(settings.getInterval());
    syncInterval.getValueFactory().valueProperty().addListener((observable, oldValue, newValue) -> {
      settings.setInterval(newValue);
      try {
        client.getDofService().saveSettings(settings);
        refresh();
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    });
    syncInterval.setDisable(!settings.getSyncEnabled());

    syncCheckbox.setSelected(settings.getSyncEnabled());
    syncCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      syncInterval.setDisable(!newValue);
      settings.setSyncEnabled(newValue);
      try {
        client.getDofService().saveSettings(settings);
        refresh();
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      }
    });

    installationFolderText.setText(settings.getInstallationPath());

    apiKeyText.setText(settings.getApiKey());
    apiKeyText.textProperty().addListener((observableValue, integer, t1) -> {
      debouncer.debounce("apiKeyText", () -> {
        try {
          settings.setApiKey(t1);
          client.getDofService().saveSettings(settings);
          refresh();
        }
        catch (Exception e) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        }
      }, 300);
    });

    installationFolderText.setText(settings.getInstallationPath());
    installationFolderText.textProperty().addListener((observableValue, integer, t1) -> {
      debouncer.debounce("installationFolderText", () -> {
        try {
          settings.setInstallationPath(t1);
          String savedPath = client.getDofService().saveSettings(settings).getInstallationPath();
          if (!StringUtils.equals(savedPath, t1)) {
            // the server uses the parent of the "x64" and "x86" folders
            Platform.runLater(() -> {
              if (StringUtils.equals(installationFolderText.getText(), t1)) {
                installationFolderText.setText(savedPath);
              }
            });
          }
          PreferencesController.markDirty(PreferenceType.dofSettings);
          refresh();
        }
        catch (Exception e) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        }
      }, 300);
    });


    downloadBtn.setDisable(StringUtils.isEmpty(apiKeyText.getText()));
    refresh();
  }
}
