package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.representations.PreferenceEntryRepresentation;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.PreferenceBindingUtil;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class CabinetSettingsPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(CabinetSettingsPreferencesController.class);

  @FXML
  private BorderPane avatarBorderPane;

  @FXML
  private Button avatarDownloadBtn;

  @FXML
  private VBox avatarDetails;

  @FXML
  private Label avatarResolutionLabel;

  @FXML
  private Label avatarTypeLabel;

  @FXML
  private Label avatarSizeLabel;

  @FXML
  private TextField vpinNameText;

  @FXML
  private CheckBox stickyKeysCheckbox;

  @FXML
  private Label stickyKeysDescriptionLabel;

  @FXML
  private Spinner<Integer> idleSpinner;

  @FXML
  private Button shutdownBtn;

  public static Debouncer debouncer = new Debouncer();
  private Cabinet cabinet;
  private byte[] originalAvatar;
  private AvatarImageInfo originalAvatarInfo;

  @FXML
  private void onShutdown() {
    Optional<ButtonType> result = WidgetFactory.showAlertOption(Studio.stage, Messages.get("dialog.remote_system_shutdown"), Messages.get("common.cancel"), Messages.get("dialog.shutdown_system"), Messages.get("dialog.are_you_sure_you_want_to_shutdown"), null);
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      client.getSystemService().systemShutdown();
      WidgetFactory.showInformation(Studio.stage, Messages.get("dialog.remote_system_shutdown"), Messages.get("dialog.the_remote_system_will_shutdown_in_less"));
    }
  }

  @FXML
  private void onFileSelect(ActionEvent e) {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_image"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("dialog.filter_image"), "*.png", "*.jpg", "*.jpeg"));

    File selection = fileChooser.showOpenDialog(stage);
    if (selection != null) {
      ProgressDialog.createProgressDialog(new AvatarUploadProgressModel(selection));
      refreshAvatar(true);
    }
  }

  @FXML
  private void onAvatarDownload() {
    if (originalAvatar == null || originalAvatarInfo == null) {
      return;
    }
    byte[] data = originalAvatar;
    String extension = originalAvatarInfo.fileExtension();

    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("pref.settings_cabinet.avatar_download"));
    fileChooser.setInitialFileName("avatar." + extension);
    fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(Messages.get("dialog.filter_image"), "*." + extension));

    File target = fileChooser.showSaveDialog(stage);
    if (target != null) {
      try {
        Files.write(target.toPath(), data);
      }
      catch (Exception e) {
        LOG.error("Failed to save avatar to {}: {}", target.getAbsolutePath(), e.getMessage(), e);
        WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("pref.settings_cabinet.avatar_download_failed", e.getMessage()));
      }
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    if (Features.MANIA_ENABLED) {
      try {
        cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
      }
      catch (Exception e) {
        LOG.error("Failed to read cabinet info: {}", e.getMessage());
      }
      if (cabinet != null) {
        vpinNameText.textProperty().addListener((observableValue, s, t1) -> debouncer.debounce("cabinetName", () -> {
          try {
            maniaClient.getCabinetClient().modifyDefaultCabinet(c -> {
              c.setDisplayName(StringUtils.isEmpty(t1) ? UIDefaults.VPIN_NAME : t1);
              return true;
            });
          }
          catch (Exception e) {
            LOG.error("Failed to update cabinet name for VPin Mania: " + e.getMessage(), e);
            Platform.runLater(() -> WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_update_cabinet_name_for_vpin", e.getMessage())));
          }
        }, 500)); 
      }
    }

    PreferenceBindingUtil.bindTextField(vpinNameText, PreferenceNames.SYSTEM_NAME, UIDefaults.VPIN_NAME);
    refreshAvatar(false);

    shutdownBtn.setDisable(client.getSystemService().isLocal());

    ServerSettings serverSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);

    PreferenceEntryRepresentation idle = ServerFX.client.getPreferenceService().getPreference(PreferenceNames.IDLE_TIMEOUT);
    int timeout = idle.getIntValue();
    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 5000, timeout);
    idleSpinner.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> debouncer.debounce(PreferenceNames.IDLE_TIMEOUT, () -> {
      int value1 = Integer.parseInt(String.valueOf(t1));
      client.getPreferenceService().setPreference(PreferenceNames.IDLE_TIMEOUT, String.valueOf(value1));
    }, 800));

    stickyKeysCheckbox.managedProperty().bindBidirectional(stickyKeysCheckbox.visibleProperty());
    stickyKeysDescriptionLabel.managedProperty().bindBidirectional(stickyKeysDescriptionLabel.visibleProperty());
    stickyKeysCheckbox.setVisible(isServerWindows());
    stickyKeysDescriptionLabel.setVisible(isServerWindows());

    stickyKeysCheckbox.setSelected(!serverSettings.isStickyKeysEnabled());
    stickyKeysCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      serverSettings.setStickyKeysEnabled(!t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });
  }

  private void refreshAvatar(boolean forceRefresh) {
    InputStream av = client.getAssetService().getAvatar(forceRefresh);
    if (av == null) {
      av = ServerFX.class.getResourceAsStream("avatar-default.png");
    }
    Image image = new Image(av);
    ImageView avatar = new ImageView();
    avatar.setImage(image);
    avatar.setFitWidth(200);
    avatar.setFitHeight(200);

    avatarBorderPane.setCenter(null);
    avatarBorderPane.setCenter(avatar);
    NavigationController.refreshAvatar();
    refreshAvatarDetails();
  }

  private void refreshAvatarDetails() {
    showAvatarDetails(null, null);
    JFXFuture.supplyAsync(() -> client.getAssetService().getOriginalAvatar())
        .thenAcceptLater(data -> showAvatarDetails(data, AvatarImageInfo.read(data)));
  }

  /**
   * Without details there is no uploaded avatar, or the server is too old to deliver it.
   */
  private void showAvatarDetails(byte[] data, AvatarImageInfo info) {
    originalAvatar = data;
    originalAvatarInfo = info;
    avatarDownloadBtn.setDisable(info == null);
    avatarDetails.setVisible(info != null);
    if (info != null) {
      avatarResolutionLabel.setText(Messages.get("pref.settings_cabinet.avatar_resolution", String.valueOf(info.width()), String.valueOf(info.height())));
      avatarTypeLabel.setText(Messages.get("pref.settings_cabinet.avatar_type", info.format()));
      avatarSizeLabel.setText(Messages.get("pref.settings_cabinet.avatar_size", FileUtils.readableFileSize(info.size())));
    }
  }
}
