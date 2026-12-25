package de.mephisto.vpin.ui.launcher;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.VpxInstallation;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.ui.Studio;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.Function;

public class InstallationDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(InstallationDialogController.class);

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

  @FXML
  private Label launchScriptHint;

  @FXML
  private Label installationFolderLabel;

  @FXML
  private VBox detectedBox;

  @FXML
  private ComboBox<VpxInstallation> detectedCombo;

  @FXML
  private VBox vpxBox;

  @FXML
  private ComboBox<VpxInstallation.Executable> executableCombo;

  @FXML
  private Label vpx109Hint;

  @FXML
  private TextField tablesFolderField;

  @FXML
  private Label tablesHint;

  private boolean result = false;

  private Stage stage;
  private PropertiesStore store;
  private File installationFolder;

  /** The VPX installation of the selected folder, null if it has none or another frontend is selected */
  private VpxInstallation vpxInstallation;
  /** null until Standalone has been selected */
  private List<VpxInstallation> detectedInstallations;
  private File tablesFolder;
  /** Only the result of the latest table count is shown, FX thread only */
  private int tableCountRun = 0;
  private boolean updatingInstallation = false;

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

    // the server uses the first frontend it finds, so the values of a previous installation must not be left
    store.removeAll(List.of(SystemInfo.PINUP_SYSTEM_INSTALLATION_DIR, SystemInfo.PINBALLX_INSTALLATION_DIR, SystemInfo.PINBALLY_INSTALLATION_DIR,
        SystemInfo.STANDALONE_INSTALLATION_DIR, SystemInfo.STANDALONE_EXECUTABLE, SystemInfo.STANDALONE_TABLES_DIR, SystemInfo.STANDALONE_INSTALLED_AT));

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
      storeStandaloneInstallation();
    }

    result = true;

    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  /**
   * The executable and the tables folder are only stored if the server would not use them anyway.
   */
  private void storeStandaloneInstallation() {
    Map<String, Object> values = new HashMap<>();
    values.put(SystemInfo.STANDALONE_INSTALLATION_DIR, installationFolder.getAbsolutePath());
    values.put(SystemInfo.STANDALONE_INSTALLED_AT, String.valueOf(System.currentTimeMillis()));
    VpxInstallation.Executable executable = executableCombo.getValue();
    if (executable != null && !executable.equals(vpxInstallation.getDefaultExecutable())) {
      values.put(SystemInfo.STANDALONE_EXECUTABLE, executable.name());
    }
    if (tablesFolder != null && !tablesFolder.equals(vpxInstallation.getDefaultTablesFolder())) {
      values.put(SystemInfo.STANDALONE_TABLES_DIR, tablesFolder.getAbsolutePath());
    }
    LOG.info("Standalone installation: {}", values);
    store.set(values);
  }

  @FXML
  private void onTablesFolderBtn() {
    DirectoryChooser directoryChooser = new DirectoryChooser();
    File initial = tablesFolder != null && tablesFolder.isDirectory() ? tablesFolder : installationFolder;
    if (initial != null && initial.isDirectory()) {
      directoryChooser.setInitialDirectory(initial);
    }
    directoryChooser.setTitle(Messages.get("launcher.installer.select_tables_folder"));
    File selectedDirectory = directoryChooser.showDialog(stage);
    if (selectedDirectory != null) {
      setTablesFolder(selectedDirectory);
    }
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
    directoryChooser.setTitle(Messages.get(radioD.isSelected() ? "launcher.installer.select_vpx_folder" : "dialog.select_frontend_system_folder"));
    File selectedDirectory = directoryChooser.showDialog(stage);

    if (selectedDirectory != null) {
      setInstallationFolder(selectedDirectory);
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.installBtn.setDisable(true);
    this.validationError.managedProperty().bind(this.validationError.visibleProperty());
    this.validationError.setVisible(false);
    for (Region region : List.of(launchScriptHint, detectedBox, vpxBox, vpx109Hint)) {
      region.managedProperty().bind(region.visibleProperty());
    }
    initStandaloneCombos();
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
        boolean standalone = radioD.isSelected();
        launchScriptHint.setVisible(!standalone);
        installationFolderLabel.setText(Messages.get(standalone
            ? "launcher.installer.vpx_installation_folder" : "launcher.installer.frontend_installation_folder"));

        if (radioA.isSelected()) {
          setInstallationFolder(systemInfo.resolvePinUPSystemInstallationFolder());
        }
        else if (radioB.isSelected()) {
          setInstallationFolder(systemInfo.resolvePinballXInstallationFolder());
        }
        else if (radioC.isSelected()) {
          setInstallationFolder(systemInfo.resolvePinballYInstallationFolder());
        }
        else if (standalone) {
          if (detectedInstallations == null) {
            detectedInstallations = systemInfo.findVpxInstallations();
            detectedCombo.getItems().setAll(detectedInstallations);
          }
          setInstallationFolder(detectedInstallations.isEmpty()
              ? systemInfo.resolveVpx64InstallFolder() : detectedInstallations.getFirst().folder());
        }
      }
    });
    // selects the folder and validates it
    toggleGroup.selectToggle(radioA);
  }

  private void initStandaloneCombos() {
    detectedBox.setVisible(false);
    vpxBox.setVisible(false);
    detectedCombo.setConverter(toStringConverter(i -> {
      String version = VpxVersions.getMinorVersion(i.executables().getFirst().version());
      return i.folder().getAbsolutePath() + (version != null ? " (" + version + ")" : "");
    }));
    detectedCombo.valueProperty().addListener((obs, o, installation) -> {
      if (installation != null && !updatingInstallation) {
        setInstallationFolder(installation.folder());
      }
    });
    executableCombo.setConverter(toStringConverter(e -> e.name() + (e.version() != null ? " (" + e.version() + ")" : "")));
    executableCombo.valueProperty().addListener((obs, o, executable) -> {
      vpx109Hint.setVisible(executable != null && executable.version() != null && !VpxVersions.isVpx109(executable.version()));
      resizeToContent();
    });
  }

  private static <T> StringConverter<T> toStringConverter(Function<T, String> text) {
    return new StringConverter<>() {
      @Override
      public String toString(T value) {
        return value != null ? text.apply(value) : "";
      }

      @Override
      public T fromString(String s) {
        return null;
      }
    };
  }

  private void setInstallationFolder(File folder) {
    installationFolder = folder;
    installationFolderField.setText(folder != null ? folder.getAbsolutePath() : "");
    updateStandaloneInstallation();
    validateFolders();
    resizeToContent();
  }

  private void updateStandaloneInstallation() {
    boolean standalone = radioD.isSelected();
    vpxInstallation = standalone ? VpxInstallation.of(installationFolder) : null;
    detectedBox.setVisible(standalone && detectedInstallations.size() > 1);
    vpxBox.setVisible(vpxInstallation != null);

    if (standalone) {
      updatingInstallation = true;
      detectedCombo.setValue(detectedInstallations.stream().filter(i -> i.folder().equals(installationFolder)).findFirst().orElse(null));
      updatingInstallation = false;
    }
    if (vpxInstallation != null) {
      executableCombo.getItems().setAll(vpxInstallation.executables());
      executableCombo.setValue(vpxInstallation.executables().getFirst());
      setTablesFolder(vpxInstallation.getDefaultTablesFolder());
    }
  }

  /**
   * The tables are counted in the background, large collections with media have a lot of files.
   */
  private void setTablesFolder(File folder) {
    tablesFolder = folder;
    tablesFolderField.setText(folder.getAbsolutePath());
    tablesHint.setText(" ");
    int run = ++tableCountRun;
    Thread thread = new Thread(() -> {
      int count = 0;
      try {
        count = folder.isDirectory() ? FileUtils.listFiles(folder, new String[]{"vpx"}, true).size() : 0;
      }
      catch (Exception e) {
        LOG.error("Failed to count the tables of {}: {}", folder.getAbsolutePath(), e.getMessage(), e);
      }
      int result = count;
      Platform.runLater(() -> {
        if (run == tableCountRun) {
          tablesHint.setText(result > 0
              ? Messages.get("components.emulators.new_emulator.tables_found", result)
              : Messages.get("launcher.installer.no_tables_found"));
          resizeToContent();
        }
      });
    }, "Installer Table Count");
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * The fields depend on the selected frontend and the texts have a different number of lines.
   */
  private void resizeToContent() {
    Platform.runLater(() -> {
      if (stage != null) {
        stage.sizeToScene();
      }
    });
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
      validationErrorLabel.setText(Messages.get(radioD.isSelected()
          ? "launcher.installer.vpx_installation_folder_does_not_exist" : "launcher.installer.frontend_installation_folder_does_not_exist"));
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
    return vpxInstallation != null ? null : Messages.get("dialog.no_vpx_installation");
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
