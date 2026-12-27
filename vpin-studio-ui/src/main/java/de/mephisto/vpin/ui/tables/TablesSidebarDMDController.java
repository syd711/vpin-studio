package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.validation.GameValidationTexts;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.DismissalUtil;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarDMDController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private Optional<GameRepresentation> game = Optional.empty();

  @FXML
  private Button uploadBtn;

  @FXML
  private Button flexDMDUIBtn;

  @FXML
  private Button dmdDeviceBtn;

  @FXML
  private Button dmdPositionBtn;

  @FXML
  private Button reloadBtn;

  @FXML
  private Label lastModifiedLabel;

  @FXML
  private Label bundleSizeLabel;

  @FXML
  private Label dmdFolderLabel;

  @FXML
  private Label bundleTypeLabel;

  @FXML
  private VBox emptyDataBox;

  @FXML
  private VBox dataBox;

  @FXML
  private VBox errorBox;

  @FXML
  private Label errorTitle;

  @FXML
  private Label errorText;

  @FXML
  private Pane pupRoot;


  private TablesSidebarController tablesSidebarController;
  private DMDPackage dmdPackage;
  private ValidationState validationState;
  /** the number of the latest request, only used on the FX thread */
  private int legacyButtonsRequest;

  // Add a public no-args constructor
  public TablesSidebarDMDController() {
  }

  @FXML
  private void onDmdDevice() {
    int emulatorId = game.map(GameRepresentation::getEmulatorId).orElse(0);
    if (client.getSystemService().isLocal()) {
      File ini = client.getMameService().getDmdDeviceIni(emulatorId);
      Dialogs.editFile(ini);
    }
    else {
      try {
        TextEditorFile textEditorFile = new TextEditorFile(TextEditorFileTypes.DmdDeviceIni);
        textEditorFile.setEmulatorId(emulatorId);
        boolean b = Dialogs.openTextEditor(textEditorFile, "DmdDevice.ini");
        if (b) {
          client.getMameService().clearCache();
          EventManager.getInstance().notifyTablesChanged();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to open DmdDeviceIni text file: " + e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_dmddeviceini_file", e.getMessage()));
      }
    }
  }

  @FXML
  private void onFlexDMDUI() {
    if (this.game.isPresent()) {
      if (!client.getMameService().runFlexSetup()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_flexdmd_ui"), Messages.get("dialog.the_flexdmdui_exe_file_was_not_found"));
      }
    }
  }

  @FXML
  private void onDMDPosition() {
    GameRepresentation g = game.get();
    TableDialogs.openDMDPositionDialog(g, tablesSidebarController.getTableOverviewController());
  }

  @FXML
  private void onReload() {
    this.reloadBtn.setDisable(true);

    new Thread(() -> {
      Studio.client.getGameService().scanGame(this.game.get().getId());
      this.game.ifPresent(gameRepresentation -> EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), gameRepresentation.getRom()));
    }).start();
  }

  @FXML
  private void onDismiss() {
    GameRepresentation g = game.get();
    DismissalUtil.dismissValidation(g, this.validationState);
  }

  @FXML
  private void onUpload() {
    if (game.isPresent()) {
      TableDialogs.openDMDUploadDialog(game.get(), null, null, null);
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    dataBox.managedProperty().bindBidirectional(dataBox.visibleProperty());
    emptyDataBox.managedProperty().bindBidirectional(emptyDataBox.visibleProperty());
    errorBox.managedProperty().bindBidirectional(errorBox.visibleProperty());
    errorBox.setVisible(false);
    dataBox.setVisible(false);
    emptyDataBox.setVisible(true);

    flexDMDUIBtn.managedProperty().bind(flexDMDUIBtn.visibleProperty());

    dmdDeviceBtn.managedProperty().bind(dmdDeviceBtn.visibleProperty());
    showLegacyButtons(true, true);
  }

  private void showLegacyButtons(boolean dmdDevice, boolean flexDmd) {
    dmdDeviceBtn.setVisible(dmdDevice && !Features.IS_STANDALONE);
    flexDMDUIBtn.setVisible(flexDmd && !Features.IS_STANDALONE);
  }

  /**
   * The plugins of VPX 10.9 ignore the DmdDevice.ini and the FlexDMD setup, only tables that still use the legacy
   * components need them.
   */
  private void refreshLegacyButtons(@Nullable GameRepresentation game) {
    int request = ++legacyButtonsRequest;
    GameEmulatorRepresentation emulator = game != null ? client.getEmulatorService().getGameEmulator(game.getEmulatorId()) : null;
    if (emulator == null || !emulator.isVpx109Emulator()) {
      showLegacyButtons(true, true);
      return;
    }
    showLegacyButtons(false, false);
    JFXFuture.supplyAsync(() -> client.getVpxService().getDmdWindows(emulator.getId(), game.getId()))
        .thenAcceptLater(windows -> {
          // another table has been selected meanwhile
          if (request == legacyButtonsRequest) {
            showLegacyButtons(windows.isDmdDeviceUsed(), windows.isLegacyFlexDmdUsed());
          }
        })
        .onErrorLater(e -> LOG.error("Failed to read the DMD windows of {}: {}", game.getGameDisplayName(), e.getMessage()));
  }

  public void setGame(Optional<GameRepresentation> game) {
    this.game = game;
    this.refreshView(game);
  }

  public void refreshView(Optional<GameRepresentation> g) {
    this.dmdPackage = null;
    this.validationState = null;
    refreshLegacyButtons(g.orElse(null));
    reloadBtn.setDisable(g.isEmpty());

    dataBox.setVisible(false);
    emptyDataBox.setVisible(true);
    uploadBtn.setDisable(true);
    bundleSizeLabel.setText("-");
    dmdFolderLabel.setText("-");
    lastModifiedLabel.setText("-");

    boolean directb2sAvailable = g.isPresent() && g.get().getDirectB2SPath() != null;
    dmdPositionBtn.setDisable(g.isEmpty() || !directb2sAvailable);

    errorBox.setVisible(false);

    if (g.isPresent()) {
      GameRepresentation game = g.get();
      dmdPackage = Studio.client.getDmdService().getDMDPackage(game.getId());
      boolean packageAvailable = dmdPackage != null;

      dataBox.setVisible(packageAvailable);
      emptyDataBox.setVisible(!packageAvailable);

      uploadBtn.setDisable(StringUtils.isEmpty(game.getRom()));

      if (packageAvailable) {
        dmdFolderLabel.setText(dmdPackage.getName());
        bundleTypeLabel.setText(dmdPackage.getDmdPackageTypes().name());
        if (dmdPackage.getSize() > 0) {
          bundleSizeLabel.setText(FileUtils.readableFileSize(dmdPackage.getSize()));
        }
        if (dmdPackage.getModificationDate() != null) {
          lastModifiedLabel.setText(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(dmdPackage.getModificationDate()));
        }

        List<ValidationState> validationStates = dmdPackage.getValidationStates();
        errorBox.setVisible(!validationStates.isEmpty());
        if (!validationStates.isEmpty()) {
          validationState = validationStates.getFirst();
          LocalizedValidation validationResult = GameValidationTexts.getValidationResult(game, validationState);
          errorTitle.setText(validationResult.getLabel());
          errorText.setText(validationResult.getText());
        }
      }
    }
  }

  public void setSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;
  }
}
