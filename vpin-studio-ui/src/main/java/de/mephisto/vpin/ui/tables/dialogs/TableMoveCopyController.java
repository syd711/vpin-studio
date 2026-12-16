package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyHint;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.ui.tables.TableOverviewController;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;

public class TableMoveCopyController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * The last used subfolder naming pattern, so that it does not have to be selected again for every move/copy.
   */
  private static final String SUBFOLDER_NAMING = "tableMoveCopySubfolderNaming";
  /**
   * The last state of the "skip VPinMAME files" checkbox (VPX 10.8.1 targets only).
   */
  private static final String SKIP_VPINMAME_FILES = "tableMoveCopySkipVPinMAMEFiles";
  /**
   * The last state of the "copy media into the medias folder" checkbox (VPX 10.8.1 targets only).
   */
  private static final String EXPORT_MEDIAS = "tableMoveCopyExportMedias";

  public static final double MIN_DIALOG_WIDTH = 520;
  public static final double MIN_DIALOG_HEIGHT = 300;

  @FXML
  private RadioButton moveRadio;
  @FXML
  private ToggleGroup operationGroup;

  @FXML
  private Label descriptionLabel1;
  @FXML
  private Label descriptionLabel2;

  @FXML
  private ComboBox<GameEmulatorRepresentation> targetEmulatorCombo;

  @FXML
  private Label emulatorVersionLabel;

  @FXML
  private Label layoutHintLabel;

  @FXML
  private CheckBox subfolderCheckBox;

  @FXML
  private VBox subfolderNamingBox;

  @FXML
  private VBox skipVPinMAMEBox;

  @FXML
  private CheckBox skipVPinMAMECheckBox;

  @FXML
  private VBox exportMediasBox;

  @FXML
  private CheckBox exportMediasCheckBox;

  @FXML
  private VBox coinDoorBox;

  @FXML
  private CheckBox coinDoorCheckBox;

  @FXML
  private VBox hintsBox;

  @FXML
  private VBox hintsList;

  @FXML
  private RadioButton tableNameRadio;
  @FXML
  private RadioButton tableDisplayNameRadio;
  @FXML
  private RadioButton tableFilenameRadio;
  @FXML
  private ToggleGroup subfolderNamingGroup;

  @FXML
  private Button okBtn;

  private Stage stage;
  /**
   * Set once the dialog has a size of its own (restored from the last session or resized by the user): from then on
   * the height no longer follows the content (options and hints shown for the selected emulator), the content scrolls.
   */
  private boolean userSized = false;
  /**
   * True while the dialog sizes itself, so these height changes are not taken as a user resize.
   */
  private boolean autoSizing = false;

  private TableOverviewController tableOverviewController;
  private List<GameRepresentation> games;

  /**
   * The subfolder selection of the user, restored when switching back from a VPX 10.8.1 emulator that enforces it.
   */
  private boolean userSubfolderSelection;

  @FXML
  private void onSubfolderToggle(ActionEvent e) {
    userSubfolderSelection = subfolderCheckBox.isSelected();
    subfolderNamingBox.setDisable(!subfolderCheckBox.isSelected());
  }

  /**
   * VPX 10.8.1 keeps the ROM, NVRAM, ... next to the table, so the table always needs its own subfolder there.
   * Older versions use the shared folders of the installation, the subfolder is optional then.
   */
  private void onTargetEmulatorChange(GameEmulatorRepresentation target) {
    if (target == null) {
      emulatorVersionLabel.setText("");
      layoutHintLabel.setText("");
      setSkipVPinMAMEVisible(false);
      setCheckResult(null);
      return;
    }

    boolean perTable = target.isPerTableFileStructureSupported();
    String version = target.getEmulatorVersion();
    emulatorVersionLabel.setText(StringUtils.isEmpty(version) ? "" : Messages.get("tables.table_move_copy.emulator_version", version));
    emulatorVersionLabel.setVisible(!StringUtils.isEmpty(version));
    emulatorVersionLabel.setManaged(!StringUtils.isEmpty(version));
    layoutHintLabel.setText(perTable ? Messages.get("tables.table_move_copy.layout_per_table_hint") : Messages.get("tables.table_move_copy.layout_shared_hint"));

    subfolderCheckBox.setSelected(perTable || userSubfolderSelection);
    subfolderCheckBox.setDisable(perTable);
    subfolderNamingBox.setDisable(!subfolderCheckBox.isSelected());

    //only the VPX 10.8.1 layout keeps the VPinMAME files next to the table, so skipping them is optional there only
    setSkipVPinMAMEVisible(perTable);
    setVisible(exportMediasBox, perTable);

    //plugins, PUP packs, coin door settings, ... that need attention at the target
    setCheckResult(null);
    List<Integer> gameIds = games.stream().map(GameRepresentation::getId).toList();
    int targetId = target.getId();
    JFXFuture.supplyAsync(() -> client.getGameService().checkMoveOrCopy(gameIds, targetId))
        .thenAcceptLater(check -> {
          GameEmulatorRepresentation selected = targetEmulatorCombo.getValue();
          if (selected != null && selected.getId() == targetId) {
            setCheckResult(check);
          }
        });
  }

  private void setCheckResult(MoveCopyCheck check) {
    boolean coinDoor = check != null && check.isCoinDoorSettingsDiffer();
    setVisible(coinDoorBox, coinDoor);
    if (!coinDoor) {
      coinDoorCheckBox.setSelected(false);
    }

    hintsList.getChildren().clear();
    if (check != null) {
      for (MoveCopyHint hint : check.getHints()) {
        Label label = new Label("• " + Messages.get("tables.table_move_copy.hint." + hint.getCode(), hint.getArgs().toArray()));
        label.getStyleClass().add("sm-small");
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        hintsList.getChildren().add(label);
      }
    }
    setVisible(hintsBox, !hintsList.getChildren().isEmpty());
  }

  private void setSkipVPinMAMEVisible(boolean visible) {
    setVisible(skipVPinMAMEBox, visible);
  }

  private void setVisible(VBox box, boolean visible) {
    box.setVisible(visible);
    box.setManaged(visible);
    sizeToContent();
  }

  /**
   * Fits the dialog to its content, unless the user has given it a size of its own.
   */
  private void sizeToContent() {
    if (stage == null || userSized) {
      return;
    }
    Platform.runLater(() -> {
      if (!userSized) {
        autoSizing = true;
        try {
          stage.sizeToScene();
        }
        finally {
          autoSizing = false;
        }
      }
    });
  }

  @FXML
  private void onOk(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    GameEmulatorRepresentation targetEmulator = targetEmulatorCombo.getValue();
    if (targetEmulator == null) {
      return;
    }

    //VPX 10.8.1/10.9: an existing table folder is only used when the user confirms to overwrite its files, otherwise
    //the dialog stays open, so that another folder naming can be selected
    if (!targetEmulator.isPerTableFileStructureSupported()) {
      startMoveOrCopy(stage, targetEmulator, Collections.emptySet());
      return;
    }
    SubfolderNaming subfolderNaming = getSelectedSubfolderNaming();
    List<Integer> gameIds = games.stream().map(GameRepresentation::getId).toList();
    okBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getGameService().checkMoveOrCopy(gameIds, targetEmulator.getId(), subfolderNaming))
        .thenAcceptLater(check -> {
          okBtn.setDisable(false);
          List<String> existingFolders = check.getExistingFolders();
          if (existingFolders.isEmpty()) {
            startMoveOrCopy(stage, targetEmulator, Collections.emptySet());
            return;
          }
          String folders = existingFolders.stream().map(f -> "\"" + f + "\"").collect(Collectors.joining(", "));
          Optional<ButtonType> result = WidgetFactory.showConfirmation(stage,
              Messages.get(existingFolders.size() == 1 ? "tables.table_move_copy.folder_exists" : "tables.table_move_copy.folders_exist", targetEmulator.getName()),
              folders, Messages.get("tables.table_move_copy.folder_exists_hint"), Messages.get("tables.table_move_copy.overwrite_button"));
          if (result.isPresent() && result.get().equals(ButtonType.OK)) {
            startMoveOrCopy(stage, targetEmulator, new HashSet<>(check.getExistingFolderGameIds()));
          }
        });
  }

  private void startMoveOrCopy(Stage stage, GameEmulatorRepresentation targetEmulator, Set<Integer> overwriteGameIds) {
    boolean createSubfolder = subfolderCheckBox.isSelected();
    SubfolderNaming subfolderNaming = getSelectedSubfolderNaming();
    boolean skipVPinMAMEFiles = targetEmulator.isPerTableFileStructureSupported() && skipVPinMAMECheckBox.isSelected();
    boolean exportMedias = targetEmulator.isPerTableFileStructureSupported() && exportMediasCheckBox.isSelected();
    boolean copyCoinDoorSettings = coinDoorBox.isVisible() && coinDoorCheckBox.isSelected();

    Platform.runLater(()-> {
      stage.close();
    });

    ProgressDialog.createProgressDialog(new TableMoveCopyProgressModel(games, targetEmulator, isMove(), createSubfolder, subfolderNaming, skipVPinMAMEFiles,
        exportMedias, copyCoinDoorSettings, overwriteGameIds));
    if (tableOverviewController != null) {
      tableOverviewController.doReload();
    }
  }

  private boolean isMove() {
    return moveRadio.isSelected();
  }

  /**
   * Updates the descriptions and the OK button for the selected operation (move or copy).
   */
  private void onOperationChange() {
    if (games == null || games.isEmpty()) {
      return;
    }

    boolean move = isMove();
    okBtn.setText(move ? Messages.get("dialog.move_button") : Messages.get("dialog.copy_button"));
    if (games.size() > 1) {
      descriptionLabel1.setText(move ? Messages.get("dialog.move_tables_desc", games.size()) : Messages.get("dialog.copy_tables_desc", games.size()));
      descriptionLabel2.setText(move ? Messages.get("dialog.move_tables_removed_hint") : "");
    }
    else {
      GameRepresentation game = games.get(0);
      descriptionLabel1.setText(move ? Messages.get("dialog.move_table_desc", game.getGameDisplayName()) : Messages.get("dialog.copy_table_desc", game.getGameDisplayName()));
      descriptionLabel2.setText(move ? Messages.get("dialog.move_table_removed_hint") : "");
    }
    descriptionLabel2.setVisible(move);
    descriptionLabel2.setManaged(move);
  }

  private SubfolderNaming getSelectedSubfolderNaming() {
    if (tableDisplayNameRadio.isSelected()) {
      return SubfolderNaming.TABLE_DISPLAY_NAME;
    }
    if (tableFilenameRadio.isSelected()) {
      return SubfolderNaming.TABLE_FILENAME;
    }
    return SubfolderNaming.TABLE_NAME;
  }

  private void selectSubfolderNaming(SubfolderNaming naming) {
    switch (naming) {
      case TABLE_DISPLAY_NAME -> tableDisplayNameRadio.setSelected(true);
      case TABLE_FILENAME -> tableFilenameRadio.setSelected(true);
      default -> tableNameRadio.setSelected(true);
    }
  }

  private static SubfolderNaming loadSubfolderNaming() {
    String value = LocalUISettings.getString(SUBFOLDER_NAMING);
    if (!StringUtils.isEmpty(value)) {
      try {
        return SubfolderNaming.valueOf(value);
      }
      catch (IllegalArgumentException e) {
        LOG.warn("Invalid stored subfolder naming \"{}\", using default.", value);
      }
    }
    return SubfolderNaming.TABLE_NAME;
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    //populated in setData(), the emulator list depends on the game(s) being moved/copied
    subfolderNamingBox.setDisable(true);
    setSkipVPinMAMEVisible(false);
    setVisible(exportMediasBox, false);
    setCheckResult(null);
    selectSubfolderNaming(loadSubfolderNaming());
    exportMediasCheckBox.setSelected(Boolean.parseBoolean(LocalUISettings.getString(EXPORT_MEDIAS)));
    exportMediasCheckBox.selectedProperty().addListener((obs, oldValue, newValue) -> LocalUISettings.saveProperty(EXPORT_MEDIAS, String.valueOf(newValue)));
    skipVPinMAMECheckBox.setSelected(Boolean.parseBoolean(LocalUISettings.getString(SKIP_VPINMAME_FILES)));
    skipVPinMAMECheckBox.selectedProperty().addListener((obs, oldValue, newValue) -> LocalUISettings.saveProperty(SKIP_VPINMAME_FILES, String.valueOf(newValue)));
    subfolderNamingGroup.selectedToggleProperty().addListener((obs, oldValue, newValue) -> {
      if (newValue != null) {
        LocalUISettings.saveProperty(SUBFOLDER_NAMING, getSelectedSubfolderNaming().name());
      }
    });
    targetEmulatorCombo.valueProperty().addListener((obs, oldValue, newValue) -> onTargetEmulatorChange(newValue));
    operationGroup.selectedToggleProperty().addListener((obs, oldValue, newValue) -> {
      // keep one operation selected at all times
      if (newValue == null) {
        operationGroup.selectToggle(oldValue);
        return;
      }
      onOperationChange();
    });
  }

  public void setData(TableOverviewController tableOverviewController, GameRepresentation game) {
    setData(tableOverviewController, Collections.singletonList(game));
  }

  public void setStage(Stage stage) {
    this.stage = stage;
    // a size restored from the last session is kept, otherwise the height follows the content until the user resizes
    userSized = stage.getWidth() > 0 && stage.getHeight() > 0;
    stage.heightProperty().addListener((obs, o, n) -> {
      if (stage.isShowing() && !autoSizing && o.doubleValue() > 0 && stage.getScene() != null
          && Math.abs(n.doubleValue() - stage.getScene().getRoot().prefHeight(stage.getScene().getWidth())) > 2) {
        userSized = true;
      }
    });
  }

  public void setData(TableOverviewController tableOverviewController, List<GameRepresentation> games) {
    this.tableOverviewController = tableOverviewController;
    this.games = games;

    onOperationChange();

    //tables of different emulators can't be moved/copied together, the target must differ from the source emulator
    if (!isSingleSourceEmulator(games)) {
      disableOperation(Messages.get("tables.table_move_copy.mixed_emulators"));
      return;
    }

    int sourceEmulatorId = games.get(0).getEmulatorId();
    List<GameEmulatorRepresentation> targets = client.getEmulatorService().getVpxGameEmulators().stream()
        .filter(emu -> emu.getId() != sourceEmulatorId)
        .toList();
    targetEmulatorCombo.getItems().setAll(targets);
    if (targets.isEmpty()) {
      disableOperation(Messages.get("tables.table_move_copy.no_target_emulator"));
      return;
    }
    targetEmulatorCombo.getSelectionModel().selectFirst();
  }

  /**
   * Returns true if all given games belong to the same emulator.
   */
  public static boolean isSingleSourceEmulator(List<GameRepresentation> games) {
    return !games.isEmpty() && games.stream().map(GameRepresentation::getEmulatorId).distinct().count() == 1;
  }

  private void disableOperation(String reason) {
    targetEmulatorCombo.getItems().clear();
    targetEmulatorCombo.setDisable(true);
    subfolderCheckBox.setDisable(true);
    subfolderNamingBox.setDisable(true);
    setSkipVPinMAMEVisible(false);
    setVisible(exportMediasBox, false);
    setCheckResult(null);
    okBtn.setDisable(true);
    layoutHintLabel.setText(reason);
  }

  @Override
  public void onDialogCancel() {

  }
}
