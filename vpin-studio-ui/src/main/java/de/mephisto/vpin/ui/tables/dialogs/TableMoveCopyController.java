package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheckDescriptor;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.Studio;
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
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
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
  private VBox sqlPlaylistsBox;

  @FXML
  private CheckBox sqlPlaylistsCheckBox;

  @FXML
  private VBox enablePluginsBox;

  @FXML
  private CheckBox enablePluginsCheckBox;

  @FXML
  private Label enablePluginsHintLabel;

  @FXML
  private Label noMediaFolderLabel;

  @FXML
  private Label exportMediasNoteLabel;

  @FXML
  private Label skippedAssetsLabel;

  @FXML
  private RadioButton tableNameRadio;
  @FXML
  private RadioButton tableDisplayNameRadio;
  @FXML
  private RadioButton tableFilenameRadio;
  @FXML
  private RadioButton vpsNameRadio;
  @FXML
  private ToggleGroup subfolderNamingGroup;

  /**
   * The preview of the table file at the target, only shown for a single table.
   */
  @FXML
  private HBox targetPathBox;
  @FXML
  private Label targetPathLabel;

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
   * The check of the selected target emulator, null while it is running.
   */
  private MoveCopyCheck checkResult;

  /**
   * The subfolder selection of the user, restored when switching back from a VPX 10.8.1 emulator that enforces it.
   */
  private boolean userSubfolderSelection;

  @FXML
  private void onSubfolderToggle(ActionEvent e) {
    userSubfolderSelection = subfolderCheckBox.isSelected();
    subfolderNamingBox.setDisable(!subfolderCheckBox.isSelected());
    updateTargetPath();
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

    //disabled plugins, missing media folder, coin door settings, ... of the target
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
    checkResult = check;
    boolean coinDoor = check != null && check.isCoinDoorSettingsDiffer();
    setVisible(coinDoorBox, coinDoor);
    if (!coinDoor) {
      coinDoorCheckBox.setSelected(false);
    }

    refreshSqlPlaylists();

    setVisible(enablePluginsBox, check != null && !check.getDisabledPlugins().isEmpty());
    updateEnablePlugins(check, enablePluginsCheckBox, enablePluginsHintLabel);

    //the frontend media would only be left behind or kept at the original without the medias folder of the table; the
    //preselection is not stored, see initialize(..)
    boolean perTable = exportMediasBox.isManaged();
    boolean mediaFolderMissing = check != null && check.isMediaFolderMissing();
    setVisible(noMediaFolderLabel, mediaFolderMissing && !perTable);
    setVisible(exportMediasNoteLabel, mediaFolderMissing && perTable);
    exportMediasCheckBox.setSelected(mediaFolderMissing || isExportMediasSetting());
    refreshSkippedAssets();
    updateTargetPath();
  }

  /**
   * Tables that are moved would disappear from the playlists that select the tables of the source emulator.
   */
  private void refreshSqlPlaylists() {
    List<String> playlists = checkResult != null ? checkResult.getSqlPlaylists() : Collections.emptyList();
    boolean visible = isMove() && !playlists.isEmpty();
    sqlPlaylistsCheckBox.setText(visible ? Messages.get("tables.table_move_copy.sql_playlists", joinNames(playlists)) : "");
    setVisible(sqlPlaylistsBox, visible);
  }

  /**
   * Shows where the table file is placed with the selected folder naming, the paths are resolved by the server.
   */
  private void updateTargetPath() {
    String path = null;
    if (checkResult != null) {
      path = subfolderCheckBox.isSelected() ? checkResult.getTargetFiles().get(getSelectedSubfolderNaming()) : checkResult.getTargetFileWithoutSubfolder();
    }
    targetPathLabel.setText(path != null ? path : "–");
    targetPathLabel.setTooltip(path != null ? new Tooltip(path) : null);
  }

  /**
   * The option to enable the plugins the tables need, preselected unless the VPinballX.ini of the target does not exist
   * yet. Also used for restoring backups.
   */
  public static void updateEnablePlugins(MoveCopyCheck check, CheckBox checkBox, Label hintLabel) {
    boolean available = check != null && !check.getDisabledPlugins().isEmpty();
    checkBox.setText(available ? Messages.get("tables.table_move_copy.enable_plugins", String.join(", ", check.getDisabledPlugins())) : "");
    checkBox.setSelected(available && !check.isVpxIniMissing());
    checkBox.setDisable(!available || check.isVpxIniMissing());
    hintLabel.setText(available ? Messages.get(check.isVpxIniMissing() ? "tables.table_move_copy.enable_plugins_no_ini" : "tables.table_move_copy.enable_plugins_hint") : "");
  }

  /**
   * The ALT sound and colorizations the plugins of VPX 10.9 would not find, only relevant if the VPinMAME files are skipped.
   */
  private void refreshSkippedAssets() {
    List<String> tables = checkResult != null ? checkResult.getSkippedAssetTables() : Collections.emptyList();
    boolean visible = skipVPinMAMECheckBox.isSelected() && !tables.isEmpty();
    skippedAssetsLabel.setText(visible ? Messages.get("tables.table_move_copy.skipped_assets", joinNames(tables)) : "");
    setVisible(skippedAssetsLabel, visible);
  }

  private static boolean isExportMediasSetting() {
    return Boolean.parseBoolean(LocalUISettings.getString(EXPORT_MEDIAS));
  }

  /**
   * Joins table names for a message, long lists are cut.
   */
  private static String joinNames(List<String> names) {
    int max = 5;
    return names.size() <= max ? String.join(", ", names)
        : String.join(", ", names.subList(0, max)) + ", … (+" + (names.size() - max) + ")";
  }

  private void setSkipVPinMAMEVisible(boolean visible) {
    setVisible(skipVPinMAMEBox, visible);
  }

  private void setVisible(Region node, boolean visible) {
    node.setVisible(visible);
    node.setManaged(visible);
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

    boolean perTable = targetEmulator.isPerTableFileStructureSupported();
    MoveCopyCheckDescriptor descriptor = new MoveCopyCheckDescriptor();
    descriptor.setGameIds(games.stream().map(GameRepresentation::getId).toList());
    descriptor.setTargetEmulatorId(targetEmulator.getId());
    descriptor.setSubfolderNaming(getSelectedSubfolderNaming());
    descriptor.setCheckSpace(true);
    descriptor.setMove(isMove());
    descriptor.setSkipVPinMAMEFiles(perTable && skipVPinMAMECheckBox.isSelected());
    descriptor.setExportMediasFolder(perTable && exportMediasCheckBox.isSelected());
    okBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getGameService().checkMoveOrCopy(descriptor))
        .thenAcceptLater(check -> {
          okBtn.setDisable(false);
          onChecked(stage, targetEmulator, check);
        })
        .onErrorLater(ex -> {
          LOG.error("Failed to check the move/copy to {}: {}", targetEmulator.getName(), ex.getMessage(), ex);
          okBtn.setDisable(false);
          WidgetFactory.showAlert(stage, Messages.get("common.error"), ex.getMessage());
        });
  }

  /**
   * VPX 10.8.1/10.9: an existing table folder is only used when the user confirms to overwrite its files or to copy only
   * the changed ones. If a question is cancelled, the dialog stays open, so that another folder naming can be selected.
   */
  private void onChecked(Stage stage, GameEmulatorRepresentation targetEmulator, MoveCopyCheck check) {
    //checked again here: the length depends on the selected folder naming
    if (!check.getLongPathTables().isEmpty() && !isConfirmed(WidgetFactory.showConfirmation(stage,
        Messages.get("tables.table_move_copy.path_too_long", String.valueOf(check.getMaxPathLength())),
        joinNames(check.getLongPathTables()), Messages.get("tables.table_move_copy.path_too_long_hint"), okBtn.getText()))) {
      return;
    }

    Set<Integer> overwriteGameIds = Collections.emptySet();
    Set<Integer> updateGameIds = Collections.emptySet();
    List<String> existingFolders = check.getExistingFolders();
    if (!existingFolders.isEmpty()) {
      String folders = existingFolders.stream().map(f -> "\"" + f + "\"").collect(Collectors.joining(", "));
      String text = Messages.get(existingFolders.size() == 1 ? "tables.table_move_copy.folder_exists" : "tables.table_move_copy.folders_exist", targetEmulator.getName());
      String overwrite = Messages.get("tables.table_move_copy.overwrite_button");
      boolean updatable = !isMove() && new HashSet<>(check.getUpdatableGameIds()).containsAll(check.getExistingFolderGameIds());
      Optional<ButtonType> result = updatable
          ? WidgetFactory.showConfirmationWithOption(stage, text, folders, Messages.get("tables.table_move_copy.folder_exists_update_hint"), overwrite, Messages.get("tables.table_move_copy.update_button"))
          : WidgetFactory.showConfirmation(stage, text, folders, Messages.get("tables.table_move_copy.folder_exists_hint"), overwrite);
      if (isConfirmed(result)) {
        overwriteGameIds = new HashSet<>(check.getExistingFolderGameIds());
      }
      else if (result.isPresent() && result.get().equals(ButtonType.APPLY)) {
        updateGameIds = new HashSet<>(check.getExistingFolderGameIds());
      }
      else {
        return;
      }
    }

    //an update only needs the space of the changed files
    if (!check.getMissingSpace().isEmpty() && updateGameIds.size() < games.size()) {
      String drives = check.getMissingSpace().stream().map(s -> Messages.get("tables.table_move_copy.space_missing_drive",
          s.drive(), FileUtils.readableFileSize(s.required()), FileUtils.readableFileSize(s.free()))).collect(Collectors.joining("\n"));
      if (!isConfirmed(WidgetFactory.showConfirmation(stage, Messages.get("tables.table_move_copy.space_missing"), drives,
          Messages.get("tables.table_move_copy.space_missing_hint"), okBtn.getText()))) {
        return;
      }
    }
    startMoveOrCopy(stage, targetEmulator, overwriteGameIds, updateGameIds);
  }

  private static boolean isConfirmed(Optional<ButtonType> result) {
    return result.isPresent() && result.get().equals(ButtonType.OK);
  }

  private void startMoveOrCopy(Stage stage, GameEmulatorRepresentation targetEmulator, Set<Integer> overwriteGameIds, Set<Integer> updateGameIds) {
    boolean createSubfolder = subfolderCheckBox.isSelected();
    SubfolderNaming subfolderNaming = getSelectedSubfolderNaming();
    boolean skipVPinMAMEFiles = targetEmulator.isPerTableFileStructureSupported() && skipVPinMAMECheckBox.isSelected();
    boolean exportMedias = targetEmulator.isPerTableFileStructureSupported() && exportMediasCheckBox.isSelected();
    boolean copyCoinDoorSettings = coinDoorBox.isVisible() && coinDoorCheckBox.isSelected();
    List<String> enablePlugins = checkResult != null && enablePluginsCheckBox.isSelected() ? checkResult.getDisabledPlugins() : Collections.emptyList();

    Platform.runLater(()-> {
      stage.close();
    });

    boolean extendSqlPlaylists = sqlPlaylistsBox.isVisible() && sqlPlaylistsCheckBox.isSelected();
    TableMoveCopyProgressModel model = new TableMoveCopyProgressModel(games, targetEmulator, isMove(), createSubfolder, subfolderNaming, skipVPinMAMEFiles,
        exportMedias, copyCoinDoorSettings, enablePlugins, overwriteGameIds, updateGameIds, extendSqlPlaylists);
    ProgressDialog.createProgressDialog(model);
    if (tableOverviewController != null) {
      tableOverviewController.doReload();
    }
    if (!updateGameIds.isEmpty()) {
      WidgetFactory.showInformation(Studio.stage, Messages.get("tables.table_move_copy.updated", model.getUpdatedFiles().size()),
          model.getKeptFiles().isEmpty() ? null : Messages.get("tables.table_move_copy.updated_kept", joinNames(model.getKeptFiles())));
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
    refreshSqlPlaylists();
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
    if (vpsNameRadio.isSelected()) {
      return SubfolderNaming.VPS_NAME;
    }
    return SubfolderNaming.TABLE_NAME;
  }

  private void selectSubfolderNaming(SubfolderNaming naming) {
    switch (naming) {
      case TABLE_DISPLAY_NAME -> tableDisplayNameRadio.setSelected(true);
      case TABLE_FILENAME -> tableFilenameRadio.setSelected(true);
      case VPS_NAME -> vpsNameRadio.setSelected(true);
      default -> tableNameRadio.setSelected(true);
    }
  }

  /**
   * The default naming is shared with the table upload, see the server settings in the preferences.
   */
  private static ServerSettings loadServerSettings() {
    return client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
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
    selectSubfolderNaming(loadServerSettings().getSubfolderNaming());
    //only a selection of the user is stored, not the preselection for targets without media folder
    exportMediasCheckBox.setOnAction(e -> {
      if (checkResult == null || !checkResult.isMediaFolderMissing()) {
        LocalUISettings.saveProperty(EXPORT_MEDIAS, String.valueOf(exportMediasCheckBox.isSelected()));
      }
    });
    skipVPinMAMECheckBox.setSelected(Boolean.parseBoolean(LocalUISettings.getString(SKIP_VPINMAME_FILES)));
    skipVPinMAMECheckBox.selectedProperty().addListener((obs, oldValue, newValue) -> LocalUISettings.saveProperty(SKIP_VPINMAME_FILES, String.valueOf(newValue)));
    skipVPinMAMECheckBox.selectedProperty().addListener((obs, oldValue, newValue) -> refreshSkippedAssets());
    subfolderNamingGroup.selectedToggleProperty().addListener((obs, oldValue, newValue) -> {
      if (newValue != null) {
        updateTargetPath();
        ServerSettings serverSettings = loadServerSettings();
        serverSettings.setSubfolderNaming(getSelectedSubfolderNaming());
        client.getPreferenceService().setJsonPreference(serverSettings);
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

    setVisible(targetPathBox, games.size() == 1);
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
    setVisible(targetPathBox, false);
    okBtn.setDisable(true);
    layoutHintLabel.setText(reason);
  }

  @Override
  public void onDialogCancel() {

  }
}
