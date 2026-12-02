package de.mephisto.vpin.ui.launcher;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.ui.Studio;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.ResourceBundle;

public class InstallationDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(InstallationDialogController.class);

  /** VPX 10.8.1+ may only ship the BGFX or GL build, keep in sync with the server's StandaloneConnector */
  private static final String[] VPX_EXES = {"VPinballX64.exe", "VPinballX_BGFX64.exe", "VPinballX_GL64.exe",
      "VPinballX.exe", "VPinballX_BGFX.exe", "VPinballX_GL.exe", "VPinball995.exe"};

  private static final String SELECTED_CARD = "sm-option-card-selected";

  @FXML
  private Label studioLabel;

  @FXML
  private Label versionLabel;

  @FXML
  private Label validationErrorLabel;

  @FXML
  private Button installBtn;

  @FXML
  private TextField installationFolderField;

  @FXML
  private RadioButton radioA;

  @FXML
  private RadioButton radioB;

  @FXML
  private RadioButton radioC;

  @FXML
  private RadioButton radioD;

  @FXML
  private VBox cardA;

  @FXML
  private VBox cardB;

  @FXML
  private VBox cardC;

  @FXML
  private VBox cardD;

  @FXML
  private VBox validationError;

  private boolean result = false;

  private Stage stage;
  private PropertiesStore store;
  private File installationFolder;

  private SystemInfo systemInfo = new SystemInfo();

  @FXML
  private void onCancel(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onInstall(ActionEvent e) {
    LOG.info("********************************* Installation Overview ***********************************************");
    LOG.info("Frontend System Folder: " + installationFolder.getAbsolutePath());
    LOG.info("*******************************************************************************************************");

    if (radioA.isSelected()) {
      store.set(SystemInfo.PINUP_SYSTEM_INSTALLATION_DIR, installationFolder.getAbsolutePath());
    }
    else if (radioB.isSelected()) {
      store.set(SystemInfo.PINBALLX_INSTALLATION_DIR, installationFolder.getAbsolutePath());
    }
    else if (radioC.isSelected()) {
      store.set(SystemInfo.PINBALLY_INSTALLATION_DIR, installationFolder.getAbsolutePath());
    }
    else if (radioD.isSelected()) {
      store.set(SystemInfo.STANDALONE_INSTALLATION_DIR, installationFolder.getAbsolutePath());
    }

    result = true;

    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onInstallationFolderBtn() {
    DirectoryChooser directoryChooser = new DirectoryChooser();
    if (installationFolder != null && installationFolder.exists()) {
      if (!installationFolder.isDirectory()) {
        installationFolder = installationFolder.getParentFile();
      }
      directoryChooser.setInitialDirectory(this.installationFolder);
    }
    directoryChooser.setTitle(Messages.get("dialog.select_frontend_system_folder"));
    File selectedDirectory = directoryChooser.showDialog(stage);

    if (selectedDirectory != null) {
      this.installationFolder = selectedDirectory;
      this.installationFolderField.setText(this.installationFolder.getAbsolutePath());
      validateFolders();
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.installBtn.setDisable(true);
    this.validationError.managedProperty().bind(this.validationError.visibleProperty());
    this.validationError.setVisible(false);
    Font font = Font.font("Impact", FontPosture.findByName("regular"), 28);
    studioLabel.setFont(font);
    versionLabel.setText(Studio.getVersion());

    File propertiesFile = new File(SystemInfo.RESOURCES + "system.properties");
    propertiesFile.getParentFile().mkdirs();
    store = PropertiesStore.create(propertiesFile);

    ToggleGroup toggleGroup = new ToggleGroup();
    radioA.setToggleGroup(toggleGroup);
    radioB.setToggleGroup(toggleGroup);
    radioC.setToggleGroup(toggleGroup);
    radioD.setToggleGroup(toggleGroup);

    Map<RadioButton, VBox> cards = Map.of(radioA, cardA, radioB, cardB, radioC, cardC, radioD, cardD);
    cards.forEach((radio, card) -> {
      card.setOnMouseClicked(e -> radio.setSelected(true));
      radio.selectedProperty().addListener((obs, o, selected) -> {
        card.getStyleClass().remove(SELECTED_CARD);
        if (selected) {
          card.getStyleClass().add(SELECTED_CARD);
        }
      });
    });

    toggleGroup.selectedToggleProperty().addListener(new ChangeListener<Toggle>() {
      @Override
      public void changed(ObservableValue<? extends Toggle> observable, Toggle oldValue, Toggle newValue) {
        if (radioA.isSelected()) {
          installationFolder = systemInfo.resolvePinUPSystemInstallationFolder();
          installationFolderField.setText(installationFolder.getAbsolutePath());
        }

        if (radioB.isSelected()) {
          installationFolder = systemInfo.resolvePinballXInstallationFolder();
          installationFolderField.setText(installationFolder.getAbsolutePath());
        }

        if (radioC.isSelected()) {
          installationFolder = systemInfo.resolvePinballYInstallationFolder();
          installationFolderField.setText(installationFolder.getAbsolutePath());
        }

        if (radioD.isSelected()) {
          installationFolder = systemInfo.resolveVpx64InstallFolder();
          installationFolderField.setText(installationFolder.getAbsolutePath());
        }

        validateFolders();
      }
    });
    toggleGroup.selectToggle(radioA);
    installationFolder = systemInfo.resolvePinUPSystemInstallationFolder();
    installationFolderField.setText(installationFolder.getAbsolutePath());

    installBtn.setDisable(!installationFolder.exists());
  }

  private void validateFolders() {
    installBtn.setDisable(true);
    validationError.setVisible(false);

    if (installationFolder == null) {
      validationError.setVisible(true);
      validationErrorLabel.setText(Messages.get("launcher.installer.no_frontend_installation_folder_set"));
      return;
    }

    if (!installationFolder.exists()) {
      validationError.setVisible(true);
      validationErrorLabel.setText(Messages.get("launcher.installer.frontend_installation_folder_does_not_exist"));
      return;
    }

    String error = null;

    if (radioA.isSelected()) {
      error = validatePopperInstallation();
    }
    else if (radioB.isSelected()) {
      error = validatePinballXInstallation();
    }
    else if (radioC.isSelected()) {
      error = validatePinballYInstallation();
    }
    else if (radioD.isSelected()) {
      error = validateStandaloneInstallation();
    }

    if (error != null) {
      validationError.setVisible(true);
      validationErrorLabel.setText(error);
      return;
    }

    installBtn.setDisable(false);
  }

  private String validatePopperInstallation() {
    if (hasValidExe("PinUpMenu.exe")) {
      // check database version
      File db = new File(this.installationFolderField.getText(), "PUPDatabase.db");
      String dbFilePath = db.getAbsolutePath().replaceAll("\\\\", "/");
      String url = "jdbc:sqlite:" + dbFilePath;
      try (Connection c = DriverManager.getConnection(url)) {
        try (Statement statement = c.createStatement()) {
          try (ResultSet rs = statement.executeQuery("SELECT * FROM GlobalSettings;")) {
            int version = rs.next() ? rs.getInt("SQLVersion") : -1;
            if (version < 64) {
              return Messages.get("dialog.invalid_popper_version");
            }
            // no problem detected, at least for the moment...
            return null;
          }
        }
      }
      catch (Exception e) {
        LOG.error("Error while connecting to PinUp Popper database", e);
        return Messages.get("dialog.popper_db_connect_failed");
      }
    }
    return Messages.get("dialog.no_popper_installation");
  }

  private String validatePinballXInstallation() {
    return hasValidExe("PinballX.exe") ? null :
        Messages.get("dialog.no_pinballx_installation");
  }

  private String validatePinballYInstallation() {
    return hasValidExe("PinballY.exe") ? null :
        Messages.get("dialog.no_pinbally_installation");
  }

  private String validateStandaloneInstallation() {
    for (String exe : VPX_EXES) {
      if (hasValidExe(exe)) {
        return null;
      }
    }
    return Messages.get("dialog.no_vpx_installation");
  }

  private boolean hasValidExe(String s) {
    if (!StringUtils.isEmpty(this.installationFolderField.getText())) {
      return new File(this.installationFolderField.getText(), s).exists();
    }
    return false;
  }

  @Override
  public void onDialogCancel() {

  }

  public boolean install() {
    return this.result;
  }

  public void setStage(Stage stage) {
    this.stage = stage;
  }
}
