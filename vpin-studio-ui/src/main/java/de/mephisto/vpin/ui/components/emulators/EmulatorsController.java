package de.mephisto.vpin.ui.components.emulators;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.restclient.preferences.MediasFolderSettings;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.StudioFXController;
import de.mephisto.vpin.ui.components.emulators.dialogs.EmulatorDialogs;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.validation.GameEmulatorValidationTexts;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FolderChooserDialog;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.SystemUtil;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.function.Consumer;

import static de.mephisto.vpin.restclient.validation.GameEmulatorValidationCode.*;
import static de.mephisto.vpin.ui.Studio.*;

/**
 * Emulators view of the library: emulator list on the left, the settings of the selected emulator in the
 * middle and its launch and exit scripts on the right.
 */
public class EmulatorsController implements Initializable, StudioFXController, PreferenceChangeListener, StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(EmulatorsController.class);

  private final static String COLOR_OK = ThemeColors.OK;
  private final static String COLOR_DISABLED = ThemeColors.DISABLED;
  private final static String COLOR_ERROR = ThemeColors.ERROR;

  @FXML
  private BorderPane emulatorRoot;

  // list
  @FXML
  private Label countLabel;
  @FXML
  private VBox listBox;
  @FXML
  private Label listStatusLabel;
  @FXML
  private Button reloadBtn;
  @FXML
  private Button createBtn;

  // settings
  @FXML
  private Label emulatorNameLabel;
  @FXML
  private Label emulatorIdLabel;
  @FXML
  private Label statusPill;
  @FXML
  private Button componentBtn;
  @FXML
  private Button editIniBtn;
  @FXML
  private Button duplicateBtn;
  @FXML
  private Button deleteBtn;
  @FXML
  private Button saveBtn;

  @FXML
  private HBox validationBox;
  @FXML
  private Label validationTitle;
  @FXML
  private Label validationText;
  @FXML
  private FlowPane validationActions;

  @FXML
  private VBox generalSection;
  @FXML
  private VBox foldersSection;

  @FXML
  private CheckBox enabledCheckbox;
  @FXML
  private TextField safeNameField;
  @FXML
  private VBox safeNameBox;
  @FXML
  private TextField nameField;
  @FXML
  private TextField descriptionField;
  @FXML
  private VBox descriptionBox;
  @FXML
  private TextField launchFolderField;
  @FXML
  private TextField gamesFolderField;
  @FXML
  private TextField customField2;
  @FXML
  private Label customField2Label;
  @FXML
  private TextField customField1;
  @FXML
  private Label customField1Label;
  @FXML
  private VBox customField1Box;
  @FXML
  private TextField romsFolderField;
  @FXML
  private VBox romsFolderBox;
  @FXML
  private VBox mediasFolderBox;
  @FXML
  private CheckBox mediasFolderCheckbox;
  @FXML
  private Label mediasFolderHint;

  @FXML
  private Button openFolderButtonLaunch;
  @FXML
  private Button openFolderButtonGames;
  @FXML
  private Button openFolderButtonRoms;
  @FXML
  private Button openFolderButtonMedia;
  @FXML
  private Button selectFolderButtonLaunch;
  @FXML
  private Button selectFolderButtonGames;
  @FXML
  private Button selectFolderButtonRoms;
  @FXML
  private Button selectFolderButtonMedia;

  // scripts
  @FXML
  private VBox scriptsPanel;
  @FXML
  private TabPane tabPane;
  @FXML
  private Tab startScriptTab;
  @FXML
  private Tab vrStartScriptTab;
  @FXML
  private Tab exitScriptTab;

  private Optional<GameEmulatorRepresentation> emulator = Optional.empty();
  private List<GameEmulatorRepresentation> emulators = new ArrayList<>();

  /**
   * The emulator to select once the running reload is finished, matched by id or, for new emulators, by name
   */
  @Nullable
  private GameEmulatorRepresentation pendingSelection;
  private boolean loading = false;

  private IEmulatorScriptPanel startScriptController;
  private IEmulatorScriptPanel vrStartScriptController;
  private IEmulatorScriptPanel exitScriptController;

  //------------------------------------------- folder actions

  @FXML
  private void onFolderLaunch() {
    openFolder(launchFolderField);
  }

  @FXML
  private void onSelectFolderLaunch() {
    onFolderSelect(launchFolderField);
    updateTablesFolderFromLaunchFolder();
  }

  /**
   * VPX, FP and MAME emulators: when the launch folder changes and the tables folder does not exist (anymore),
   * the "Tables" (MAME: "roms") subfolder of the new launch folder is used. Folders are checked on the server.
   */
  private void updateTablesFolderFromLaunchFolder() {
    if (emulator.isEmpty() || !(emulator.get().isVpxEmulator() || emulator.get().isFpEmulator() || emulator.get().isMameEmulator())) {
      return;
    }
    String tablesFolderName = emulator.get().isMameEmulator() ? "roms" : "Tables";
    String launchFolder = launchFolderField.getText();
    if (StringUtils.isBlank(launchFolder) || folderExists(gamesFolderField.getText())) {
      return;
    }
    try {
      FolderRepresentation folder = client.getFolderChooserService().getFolder(launchFolder);
      if (folder == null) {
        return;
      }
      folder.getChildren().stream()
          .filter(child -> tablesFolderName.equalsIgnoreCase(child.getName()))
          .findFirst()
          .ifPresent(tables -> gamesFolderField.setText(tables.getPath()));
    }
    catch (Exception e) {
      LOG.warn("Failed to look up tables folder in {}: {}", launchFolder, e.getMessage());
    }
  }

  /**
   * Checks on the server whether the given folder exists, by listing its parent folder.
   * FilenameUtils handles both separators, the server may run on another OS than the client.
   */
  private boolean folderExists(@Nullable String path) {
    if (StringUtils.isBlank(path)) {
      return false;
    }
    String trimmed = StringUtils.stripEnd(path.trim(), "/\\");
    String parent = FilenameUtils.getFullPathNoEndSeparator(trimmed);
    String name = FilenameUtils.getName(trimmed);
    if (StringUtils.isEmpty(parent) || StringUtils.isEmpty(name)) {
      return true; // root folder, nothing to fix
    }
    try {
      FolderRepresentation parentFolder = client.getFolderChooserService().getFolder(parent);
      return parentFolder != null && parentFolder.getChildren().stream().anyMatch(child -> name.equalsIgnoreCase(child.getName()));
    }
    catch (Exception e) {
      LOG.warn("Failed to check folder {}: {}", path, e.getMessage());
      return true; // unknown, leave the field untouched
    }
  }

  @FXML
  private void onFolderGames() {
    openFolder(gamesFolderField);
  }

  @FXML
  private void onSelectFolderGames() {
    onFolderSelect(gamesFolderField);
  }

  @FXML
  private void onFolderRoms() {
    if (StringUtils.isEmpty(romsFolderField.getText()) && !StringUtils.isEmpty(romsFolderField.getPromptText())) {
      SystemUtil.openFolder(new File(romsFolderField.getPromptText()));
      return;
    }
    openFolder(romsFolderField);
  }

  @FXML
  private void onSelectFolderRoms() {
    onFolderSelect(romsFolderField);
  }

  @FXML
  private void onFolderMedia() {
    openFolder(customField1);
  }

  @FXML
  private void onSelectFolderMedia() {
    onFolderSelect(customField1);
  }

  private void openFolder(TextField field) {
    if (!StringUtils.isEmpty(field.getText())) {
      SystemUtil.openFolder(new File(field.getText()));
    }
  }

  private void onFolderSelect(TextField field) {
    FolderRepresentation folder = FolderChooserDialog.open(field.getText());
    if (folder != null) {
      field.setText(folder.getPath());
    }
  }

  //------------------------------------------- emulator actions

  @FXML
  private void onSave() {
    if (emulator.isEmpty()) {
      return;
    }
    // Standalone mode has no folder safe name
    if (!Features.IS_STANDALONE && !FileUtils.isValidFilename(safeNameField.getText())) {
      WidgetFactory.showAlert(stage, Messages.get("dialog.invalid_name"), Messages.get("dialog.the_specified_name_contains_invalid_characters"));
      return;
    }

    FrontendType frontendType = client.getFrontendService().getFrontendType();

    GameEmulatorRepresentation emu = emulator.get();
    if (frontendType.equals(FrontendType.Standalone) && !validateStandaloneFolders(emu)) {
      return;
    }
    boolean gamesFolderChanged = !StringUtils.equalsIgnoreCase(StringUtils.trimToEmpty(emu.getGamesDirectory()), StringUtils.trimToEmpty(gamesFolderField.getText()));
    emu.setEnabled(enabledCheckbox.isSelected());
    emu.setSafeName(safeNameField.getText());
    emu.setName(nameField.getText());
    emu.setDescription(descriptionField.getText());
    emu.setGamesDirectory(gamesFolderField.getText());
    emu.setRomDirectory(romsFolderField.getText());
    emu.setInstallationDirectory(launchFolderField.getText());

    if (frontendType.equals(FrontendType.Popper)) {
      emu.setGameExt(customField2.getText());
      emu.setMediaDirectory(customField1.getText());
    }
    else if (frontendType.equals(FrontendType.PinballX)) {
      emu.setExeName(customField2.getText());
      emu.setExeParameters(customField1.getText());
    }
    else if (frontendType.equals(FrontendType.Standalone)) {
      emu.setExeName(customField2.getText());
    }

    if (startScriptController != null) {
      startScriptController.applyValues();
    }
    if (exitScriptController != null) {
      exitScriptController.applyValues();
    }
    if (vrStartScriptController != null) {
      vrStartScriptController.applyValues();
      if (emu.isVpxEmulator() && vrStartScriptController.getScript().isPresent()) {
        GameEmulatorScript vrScript = vrStartScriptController.getScript().get();
        client.getVRService().saveVrEmulatorLaunchScript(emu.getId(), vrScript);
        //while the VR mode is active, the VR launch script is the active launch script of the emulator
        if (isVRModeActive()) {
          emu.setLaunchScript(vrScript);
        }
      }
    }

    pendingSelection = emu;
    ProgressDialog.createProgressDialog(new EmulatorSaveProgressModel(emu, this, gamesFolderChanged));
  }

  /**
   * The server rejects changed folders that do not exist, the default emulator always needs its VPX installation.
   */
  private boolean validateStandaloneFolders(GameEmulatorRepresentation emu) {
    String launchFolder = StringUtils.trimToEmpty(launchFolderField.getText());
    String gamesFolder = StringUtils.trimToEmpty(gamesFolderField.getText());
    String invalid = null;
    if (launchFolder.isEmpty() ? emu.getId() == GameEmulatorRepresentation.STANDALONE_DEFAULT_ID : isMissingFolder(launchFolder, emu.getInstallationDirectory())) {
      invalid = launchFolder;
    }
    else if (!gamesFolder.isEmpty() && isMissingFolder(gamesFolder, emu.getGamesDirectory())) {
      invalid = gamesFolder;
    }
    if (invalid == null) {
      return true;
    }
    WidgetFactory.showAlert(stage, Messages.get("dialog.invalid_emulator_folder"), Messages.get("msg.emulator_folder_not_found", invalid));
    return false;
  }

  private boolean isMissingFolder(String folder, @Nullable String savedFolder) {
    return !folder.equals(savedFolder) && !folderExists(folder);
  }

  /**
   * Without a media folder there is nothing to copy: the server uses the medias folder of the tables directly.
   */
  private void updateMediasFolderHint() {
    boolean noMediaFolder = client.getFrontendService().getFrontendType().equals(FrontendType.Popper)
        && StringUtils.isBlank(customField1.getText());
    mediasFolderCheckbox.setDisable(noMediaFolder);
    mediasFolderHint.setText(Messages.get(noMediaFolder ? "components.emulators.copy_medias_no_media_folder" : "components.emulators.copy_medias_hint"));
  }

  /**
   * Saved immediately and not with the form, which is reset whenever the view is opened.
   */
  private void saveMediasFolderSetting() {
    if (emulator.isEmpty()) {
      return;
    }
    int emulatorId = emulator.get().getId();
    boolean selected = mediasFolderCheckbox.isSelected();
    MediasFolderSettings settings = loadMediasFolderSettings();
    boolean saved = false;
    if (settings != null) {
      List<Integer> emulatorIds = new ArrayList<>(settings.getEmulatorIds());
      emulatorIds.remove(Integer.valueOf(emulatorId));
      if (selected) {
        emulatorIds.add(emulatorId);
      }
      settings.setEmulatorIds(emulatorIds);
      saved = client.getPreferenceService().setJsonPreference(settings);
    }
    if (!saved) {
      mediasFolderCheckbox.setSelected(!selected);
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("components.emulators.copy_medias_save_failed"));
    }
  }

  /**
   * Never cached, another client may have changed the settings.
   */
  private static MediasFolderSettings loadMediasFolderSettings() {
    client.getPreferenceService().clearCache(PreferenceNames.MEDIAS_FOLDER_SETTINGS);
    return client.getPreferenceService().getJsonPreference(PreferenceNames.MEDIAS_FOLDER_SETTINGS, MediasFolderSettings.class);
  }

  /**
   * Opens the table import dialog for a created VPX or FP emulator, or one whose games folder was changed,
   * if its games folder contains tables that are not imported yet.
   */
  public void openTableImportIfTablesFound(GameEmulatorRepresentation emu) {
    if (!emu.isVpxEmulator() && !emu.isFpEmulator()) {
      return;
    }
    if (client.getFrontendService().getFrontendType().equals(FrontendType.Standalone)) {
      return;
    }

    JFXFuture
        .supplyAsync(() -> client.getFrontendService().getImportableTables(emu.getId()))
        .thenAcceptLater(importableTables -> {
          if (importableTables == null || importableTables.getItems().isEmpty()) {
            return;
          }
          if (client.getFrontendService().isFrontendRunning() && !Dialogs.openFrontendRunningWarning(Studio.stage)) {
            return;
          }
          GameEmulatorRepresentation reloaded = client.getEmulatorService().getGameEmulator(emu.getId());
          TableDialogs.openTableImportDialog(reloaded != null ? reloaded : emu);
        })
        .onErrorLater(e -> LOG.warn("Failed to read the importable tables of emulator \"{}\": {}", emu.getName(), e.getMessage()));
  }

  /**
   * Opens the Visual Pinball tab of the component manager with the installation of the selected emulator.
   */
  @FXML
  private void onComponent() {
    emulator.ifPresent(emu -> NavigationController.navigateTo(NavigationItem.Updates, new NavigationOptions(emu)));
  }

  @FXML
  private void onEditIni() {
    emulator.ifPresent(this::editIni);
  }

  @FXML
  private void onDuplicate() {
    if (emulator.isEmpty()) {
      return;
    }
    GameEmulatorRepresentation template = emulator.get();
    String s = WidgetFactory.showInputDialog(Studio.stage, Messages.get("dialog.clone_emulator"), Messages.get("msg.enter_the_folder_save_name_for_the", template.getName()), Messages.get("dialog.you_can_edit_the_additional_emulator_parameters"), null, Messages.get("msg.copy_of", template.getName()));
    if (!StringUtils.isEmpty(s)) {
      if (!FileUtils.isValidFilename(s)) {
        WidgetFactory.showAlert(stage, Messages.get("dialog.invalid_name"), Messages.get("dialog.the_specified_name_contains_invalid_characters"));
        return;
      }

      GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
      emu.setSafeName(s);
      emu.setName(s);
      emu.setId(-1);
      emu.setType(template.getType());
      emu.setDescription(template.getDescription());
      emu.setMediaDirectory(template.getMediaDirectory());
      emu.setRomDirectory(template.getRomDirectory());
      emu.setGameExt(template.getGameExt());
      emu.setGamesDirectory(template.getGamesDirectory());
      emu.setLaunchScript(template.getLaunchScript());
      emu.setExitScript(template.getExitScript());
      emu.setExeName(template.getExeName());
      emu.setInstallationDirectory(template.getInstallationDirectory());
      emu.setExeParameters(template.getExeParameters());

      GameEmulatorRepresentation saved = client.getEmulatorService().saveGameEmulator(emu);
      select(saved);
      if (saved != null) {
        reloadAfterCreation(saved);
      }
      else {
        onReload();
      }
    }
  }

  @FXML
  private void onDelete() {
    if (emulator.isPresent()) {
      GameEmulatorRepresentation emu = emulator.get();
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_game_emulator"), Messages.get("msg.delete_game_emulator", emu.getName()));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        pendingSelection = null;
        ProgressDialog.createProgressDialog(new EmulatorDeletionProgressModel(emu, this));
      }
    }
  }

  @FXML
  private void onCreate() {
    GameEmulatorRepresentation emulatorRepresentation = EmulatorDialogs.openNewEmulatorDialog();
    if (emulatorRepresentation != null) {
      ProgressDialog.createProgressDialog(new EmulatorCreateProgressModel(emulatorRepresentation, this));
    }
  }

  @FXML
  public void onReload() {
    reload(null);
  }

  /**
   * Selects the created emulator and notifies the other views, after the reload for the same reason as
   * {@link #reloadAfterDeletion(int)}.
   */
  public void reloadAfterCreation(GameEmulatorRepresentation created) {
    reload(() -> EventManager.getInstance().notifyEmulatorCreated(created.getId()));
    select(created);
  }

  /**
   * Notifies the other views about the saved emulator, after the reload for the same reason as
   * {@link #reloadAfterDeletion(int)}.
   */
  public void reloadAfterChange(GameEmulatorRepresentation changed) {
    reload(() -> EventManager.getInstance().notifyEmulatorChanged(changed));
  }

  /**
   * The other views are notified after the reload: it also reloads the emulators on the server, so they would
   * read an incomplete emulator list meanwhile.
   */
  public void reloadAfterDeletion(int emulatorId) {
    reload(() -> EventManager.getInstance().notifyEmulatorDeleted(emulatorId));
  }

  private void reload(@Nullable Runnable onFinished) {
    if (pendingSelection == null) {
      pendingSelection = emulator.orElse(null);
    }
    loading = true;
    reloadBtn.setDisable(true);
    if (emulators.isEmpty()) {
      listStatusLabel.setText(Messages.get("components.emulators.emulators.loading_emulators"));
      listStatusLabel.setVisible(true);
    }

    JFXFuture
        .supplyAsync(() -> {
          client.getEmulatorService().clearCache();
          return client.getEmulatorService().getValidatedGameEmulators();
        })
        .thenAcceptLater(result -> {
          loading = false;
          reloadBtn.setDisable(false);
          emulators = new ArrayList<>(result);
          emulators.sort(Comparator.comparing(e -> StringUtils.defaultString(e.getName()).toLowerCase()));

          GameEmulatorRepresentation toSelect = pendingSelection;
          pendingSelection = null;
          Optional<GameEmulatorRepresentation> match = find(toSelect);
          if (match.isEmpty() && !emulators.isEmpty()) {
            match = Optional.of(emulators.getFirst());
          }
          showEmulator(match);
          if (onFinished != null) {
            onFinished.run();
          }
        })
        .onErrorLater(e -> {
          loading = false;
          reloadBtn.setDisable(false);
          LOG.error("Emulator refresh failed: {}", e.getMessage(), e);
          listStatusLabel.setText(e.getMessage());
          listStatusLabel.setVisible(true);
        });
  }

  //------------------------------------------- selection

  /**
   * Selects the given emulator, used by the navigation and the progress models.
   * When the emulator list is still loading, the selection is applied afterwards.
   */
  public void select(GameEmulatorRepresentation gameEmulator) {
    Optional<GameEmulatorRepresentation> match = find(gameEmulator);
    if (match.isPresent() && !loading) {
      showEmulator(match);
    }
    else {
      pendingSelection = gameEmulator;
    }
  }

  public void setSelection(Optional<GameEmulatorRepresentation> model) {
    if (model.isPresent()) {
      select(model.get());
    }
    else {
      showEmulator(Optional.empty());
    }
  }

  private Optional<GameEmulatorRepresentation> find(@Nullable GameEmulatorRepresentation emu) {
    if (emu == null) {
      return Optional.empty();
    }
    if (emu.getId() >= 0) {
      Optional<GameEmulatorRepresentation> byId = emulators.stream().filter(e -> e.getId() == emu.getId()).findFirst();
      if (byId.isPresent()) {
        return byId;
      }
    }
    return emulators.stream().filter(e -> StringUtils.equals(e.getSafeName(), emu.getSafeName()) || StringUtils.equals(e.getName(), emu.getName())).findFirst();
  }

  private void showEmulator(Optional<GameEmulatorRepresentation> model) {
    this.emulator = model;
    refreshList();
    refreshDetails(model);
  }

  //------------------------------------------- list

  private void refreshList() {
    listBox.getChildren().clear();
    countLabel.setText(emulators.isEmpty() ? "" : String.valueOf(emulators.size()));
    for (GameEmulatorRepresentation emu : emulators) {
      listBox.getChildren().add(createListRow(emu));
    }
    if (emulators.isEmpty() && !loading) {
      listStatusLabel.setText(Messages.get("components.emulators.no_emulators"));
    }
    listStatusLabel.setVisible(emulators.isEmpty());
  }

  private HBox createListRow(GameEmulatorRepresentation emu) {
    boolean selected = emulator.isPresent() && emulator.get().getId() == emu.getId();
    boolean valid = emu.getValidationStates().isEmpty();

    HBox row = new HBox(10);
    row.setAlignment(Pos.CENTER_LEFT);
    row.setPadding(new Insets(7, 10, 7, 10));
    row.getStyleClass().add("sm-list-row");
    if (selected) {
      row.getStyleClass().add("sm-list-row-selected");
    }

    Node status;
    if (!valid) {
      FontIcon icon = new FontIcon("mdi2a-alert-circle");
      icon.setIconSize(16);
      ThemeColors.setIconColor(icon, emu.isEnabled() ? COLOR_ERROR : COLOR_DISABLED);
      status = icon;
    }
    else {
      Region dot = new Region();
      dot.setMinSize(8, 8);
      dot.setMaxSize(8, 8);
      dot.setStyle("-fx-background-radius: 4; -fx-background-color: " + (emu.isEnabled() ? COLOR_OK : COLOR_DISABLED) + ";");
      StackPane box = new StackPane(dot);
      box.setMinWidth(16);
      status = box;
    }

    Label name = new Label(emu.getName());
    name.setStyle("-fx-font-size: 1em; -fx-text-fill: " + (emu.isEnabled() ? ThemeColors.WHITE : COLOR_DISABLED) + ";" + (selected ? " -fx-font-weight: bold;" : ""));
    Label meta = new Label(getListMeta(emu));
    meta.getStyleClass().add("sm-small");
    VBox texts = new VBox(1, name, meta);
    texts.setMinWidth(0);
    HBox.setHgrow(texts, Priority.ALWAYS);

    row.getChildren().addAll(status, texts);

    if (emu.getType() != null && !StringUtils.isEmpty(emu.getType().shortName())) {
      Label type = new Label(emu.getType().shortName());
      type.getStyleClass().addAll("sm-pill", "sm-pill-unknown");
      type.setMinWidth(Region.USE_PREF_SIZE);
      row.getChildren().add(type);
    }

    if (!valid) {
      LocalizedValidation validation = GameEmulatorValidationTexts.validate(emu);
      if (validation != null) {
        Tooltip.install(row, new Tooltip(validation.getLabel()));
      }
    }

    row.setOnMouseClicked(e -> showEmulator(Optional.of(emu)));
    return row;
  }

  private String getListMeta(GameEmulatorRepresentation emu) {
    List<String> parts = new ArrayList<>();
    if (!emu.isEnabled()) {
      parts.add(Messages.get("components.emulators.status_disabled"));
    }
    if (!StringUtils.isEmpty(emu.getGameExt())) {
      parts.add("." + emu.getGameExt());
    }
    if (!StringUtils.isEmpty(emu.getGamesDirectory())) {
      parts.add(emu.getGamesDirectory());
    }
    return String.join(" · ", parts);
  }

  //------------------------------------------- details

  private void refreshDetails(Optional<GameEmulatorRepresentation> model) {
    int tabIndex = tabPane.getSelectionModel().getSelectedIndex();
    boolean empty = model.isEmpty();

    emulatorNameLabel.setText(Messages.get("components.emulators.no_selection"));
    emulatorIdLabel.setText("");
    statusPill.setVisible(false);
    validationBox.setVisible(false);

    enabledCheckbox.setSelected(false);
    safeNameField.setText("");
    nameField.setText("");
    descriptionField.setText("");
    launchFolderField.setText("");
    gamesFolderField.setText("");
    customField2.setText("");
    customField1.setText("");
    romsFolderField.setText("");
    romsFolderField.setPromptText("");
    mediasFolderBox.setVisible(false);
    mediasFolderCheckbox.setSelected(false);

    generalSection.setDisable(empty);
    foldersSection.setDisable(empty);
    safeNameField.setDisable(empty || !Features.EMULATORS_CRUD);
    // Visual Pinball 9 has no VPinballX.ini and is not updated by the VPX component
    boolean vpx = model.isPresent() && EmulatorType.VisualPinball.equals(model.get().getType());
    editIniBtn.setVisible(vpx);
    componentBtn.setVisible(vpx);
    componentBtn.setDisable(!vpx || !model.get().isManagedByComponentManager());
    duplicateBtn.setDisable(empty);
    deleteBtn.setDisable(empty || (Features.IS_STANDALONE && model.get().getId() == GameEmulatorRepresentation.STANDALONE_DEFAULT_ID));
    saveBtn.setDisable(empty);

    boolean vrEnabled = false;
    boolean vrModeActive = false;
    if (model.isPresent()) {
      GameEmulatorRepresentation emu = model.get();

      emulatorNameLabel.setText(emu.getName());
      List<String> meta = new ArrayList<>();
      if (emu.getType() != null && !StringUtils.isEmpty(emu.getType().shortName())) {
        meta.add(emu.getType().shortName());
      }
      meta.add(Messages.get("components.emulators.id", emu.getId()));
      if (!StringUtils.isEmpty(emu.getEmulatorVersion())) {
        meta.add(emu.getEmulatorVersion());
      }
      emulatorIdLabel.setText(String.join(" · ", meta));

      refreshValidation(emu);

      enabledCheckbox.setSelected(emu.isEnabled());
      safeNameField.setText(emu.getSafeName());
      nameField.setText(emu.getName());
      descriptionField.setText(emu.getDescription());
      launchFolderField.setText(emu.getInstallationDirectory());
      gamesFolderField.setText(emu.getGamesDirectory());
      romsFolderField.setText(emu.getRomDirectory());
      romsFolderField.setPromptText(emu.getDefaultRomDirectory());

      // only VPX 10.8.1 and newer use the medias folder next to the tables
      if (emu.isVpxEmulator() && emu.isPerTableFileStructureSupported() && !Features.IS_STANDALONE) {
        MediasFolderSettings mediasFolderSettings = loadMediasFolderSettings();
        mediasFolderCheckbox.setSelected(mediasFolderSettings != null && mediasFolderSettings.getEmulatorIds().contains(emu.getId()));
        mediasFolderBox.setVisible(true);
      }

      FrontendType frontendType = client.getFrontendService().getFrontendType();
      if (frontendType.equals(FrontendType.Popper)) {
        customField2.setText(emu.getGameExt());
        customField1.setText(emu.getMediaDirectory());
      }
      else if (frontendType.equals(FrontendType.PinballX)) {
        customField2.setText(emu.getExeName());
        customField1.setText(emu.getExeParameters());
      }
      else if (frontendType.equals(FrontendType.Standalone)) {
        customField2.setText(emu.getExeName());
        // the other types are started via Steam or have a fixed executable
        customField2.setDisable(!emu.isVpxEmulator() && !emu.isFpEmulator());
      }

      if (emu.isVpxEmulator()) {
        client.getPreferenceService().clearCache(PreferenceNames.VR_SETTINGS);
        VRSettings vrSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
        vrEnabled = vrSettings.isEnabled();
        vrModeActive = vrSettings.isEnabled() && vrSettings.isVrEnabled();

        if (vrStartScriptController != null) {
          GameEmulatorScript vrLaunchScript = client.getVRService().getVrLaunchScript(emu.getId());
          vrStartScriptController.setData(model, Optional.of(vrLaunchScript != null ? vrLaunchScript : new GameEmulatorScript()));
        }
      }
    }

    if (startScriptController != null) {
      startScriptController.setData(model, model.map(GameEmulatorRepresentation::getLaunchScript));
      startScriptTab.setDisable(empty);
      //the desktop launch script is restored when the VR mode is left, changes would be lost
      startScriptController.setDisabled(empty || vrModeActive);
      startScriptTab.setTooltip(vrModeActive ? new Tooltip(Messages.get("components.emulators.start_script_vr_active")) : null);
    }
    if (vrStartScriptController != null) {
      vrStartScriptTab.setDisable(empty || !vrEnabled);
      vrStartScriptController.setDisabled(empty || !vrEnabled);
    }
    if (exitScriptController != null) {
      exitScriptController.setData(model, model.map(GameEmulatorRepresentation::getExitScript));
      exitScriptTab.setDisable(empty);
      exitScriptController.setDisabled(empty);
    }

    // keep the selected script tab unless it got disabled
    if (tabIndex >= 0 && !tabPane.getTabs().get(tabIndex).isDisable()) {
      tabPane.getSelectionModel().select(tabIndex);
    }
    else {
      tabPane.getSelectionModel().select(0);
    }
  }

  //------------------------------------------- validation

  /**
   * Shows the status and the first validation issue of the selected emulator.
   */
  private void refreshValidation(GameEmulatorRepresentation emu) {
    boolean valid = emu.getValidationStates().isEmpty();
    statusPill.getStyleClass().removeAll("sm-pill-ok", "sm-pill-warn", "sm-pill-unknown", "sm-pill-error");
    if (!emu.isEnabled()) {
      statusPill.setText(Messages.get("components.emulators.status_disabled"));
      statusPill.getStyleClass().add("sm-pill-unknown");
    }
    else if (!valid) {
      statusPill.setText(Messages.get("components.emulators.status_invalid"));
      statusPill.getStyleClass().add("sm-pill-error");
    }
    else {
      statusPill.setText(Messages.get("components.emulators.status_active"));
      statusPill.getStyleClass().add("sm-pill-ok");
    }
    statusPill.setVisible(true);

    validationBox.setVisible(false);
    LocalizedValidation validation = GameEmulatorValidationTexts.validate(emu);
    if (validation != null) {
      validationTitle.setText(validation.getLabel());
      validationText.setText(validation.getText());
      validationText.setVisible(!StringUtils.isEmpty(validation.getText()));
      List<Button> actions = createValidationActions(emu, emu.getValidationStates().getFirst());
      validationActions.getChildren().setAll(actions);
      validationActions.setVisible(!actions.isEmpty());
      validationBox.setVisible(true);
    }
  }

  /**
   * The actions of an issue: "Edit VPinballX.ini" for the issues of this file and "Fix issue" if the correct value is
   * known. The settings options of the launch line are part of the launch script, so they have none.
   */
  private List<Button> createValidationActions(GameEmulatorRepresentation emu, ValidationState state) {
    List<Button> actions = new ArrayList<>();
    List<String> options = state.getOptions() != null ? state.getOptions() : List.of();
    switch (state.getCode()) {
      case CODE_VPX_PUP_FOLDER_UNSET -> addIniActions(actions, emu, Code.PUP_FOLDER_UNSET, options);
      case CODE_VPX_PUP_FOLDER_MISMATCH -> addIniActions(actions, emu, Code.PUP_FOLDER_MISMATCH, options);
      case CODE_VPX_PINMAME_PATH_MISSING -> addIniActions(actions, emu, Code.PINMAME_PATH_MISSING, options);
      case CODE_INVALID_ROMS_FOLDER -> {
        String romsFolder = emu.getDefaultRomDirectory();
        if (!StringUtils.equalsIgnoreCase(romsFolder, emu.getRomDirectory()) && folderExists(romsFolder)) {
          actions.add(createFixButton(emu, Messages.get("validation.emulator.action.fix_roms_folder", romsFolder), null,
              () -> saveFix(emu, emu.getRomDirectory(), romsFolder, emu::setRomDirectory), () -> romsFolderField.setText(romsFolder)));
        }
      }
      case CODE_NO_GAME_EXTENSION -> {
        String extension = emu.getType() != null ? emu.getType().getExtension() : null;
        if (extension != null) {
          // only reported for PinUP Popper, where this field is the extension
          actions.add(createFixButton(emu, Messages.get("validation.emulator.action.fix_game_extension", extension), null,
              () -> saveFix(emu, emu.getGameExt(), extension, emu::setGameExt), () -> customField2.setText(extension)));
        }
      }
      default -> {
        // the user has to select a folder in the form
      }
    }
    return actions;
  }

  private Button createEditIniButton(GameEmulatorRepresentation emu) {
    return createAlertButton(Messages.get("validation.emulator.action.edit_ini"), "mdi2f-file-document-edit-outline", () -> editIni(emu));
  }

  /**
   * Opens the VPinballX.ini the given VPX emulator uses, the emulators are validated again if it has been saved.
   */
  private void editIni(GameEmulatorRepresentation emu) {
    TextEditorFile file = new TextEditorFile(TextEditorFileTypes.VPinballXIni);
    file.setEmulatorId(emu.getId());
    if (Dialogs.openTextEditor(file, "VPinballX.ini - " + emu.getName())) {
      reloadValidation(emu);
    }
  }

  private void addIniActions(List<Button> actions, GameEmulatorRepresentation emu, Code code, List<String> options) {
    actions.add(createEditIniButton(emu));
    String change = VpxSettingsCheck.getFixDescription(code, options);
    if (change != null) {
      // the hint on closing VPX and the backup of the ini
      actions.add(createFixButton(emu, change, Messages.get("components.vpx.check.apply_priorities_text"),
          () -> client.getVpxService().fixSetting(emu.getId(), code), null));
    }
  }

  /**
   * @param emu       the emulator to fix
   * @param change    the new value, shown in the confirmation
   * @param fix       runs in the background
   * @param onSuccess updates the form, runs in the FX thread
   */
  private Button createFixButton(GameEmulatorRepresentation emu, String change, @Nullable String hint, Runnable fix, @Nullable Runnable onSuccess) {
    return createAlertButton(Messages.get("validation.emulator.action.fix"), "mdi2a-auto-fix", () -> {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("validation.emulator.action.fix_title"),
          change, hint, Messages.get("validation.emulator.action.fix"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
      validationActions.setDisable(true);
      JFXFuture
          .supplyAsync(() -> {
            fix.run();
            return true;
          })
          .thenAcceptLater(done -> {
            validationActions.setDisable(false);
            if (onSuccess != null) {
              onSuccess.run();
            }
            reloadValidation(emu);
          })
          .onErrorLater(e -> {
            validationActions.setDisable(false);
            LOG.error("Failed to fix the emulator issue: {}", e.getMessage(), e);
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("validation.emulator.action.fix_failed", e.getMessage()));
          });
    });
  }

  /**
   * Saves one changed value, the unsaved values of the form are not part of it.
   */
  private static void saveFix(GameEmulatorRepresentation emu, String oldValue, String newValue, Consumer<String> setter) {
    setter.accept(newValue);
    try {
      client.getEmulatorService().saveGameEmulator(emu);
      client.getGameService().clearCache(emu.getId());
    }
    catch (RuntimeException e) {
      setter.accept(oldValue);
      throw e;
    }
  }

  /**
   * Validates the emulators again without touching the unsaved values of the form.
   *
   * @param changed the emulator whose configuration or VPinballX.ini has been changed
   */
  private void reloadValidation(GameEmulatorRepresentation changed) {
    JFXFuture
        .supplyAsync(() -> {
          client.getEmulatorService().clearCache();
          return client.getEmulatorService().getValidatedGameEmulators();
        })
        .thenAcceptLater(result -> {
          for (GameEmulatorRepresentation validated : result) {
            emulators.stream().filter(e -> e.getId() == validated.getId()).findFirst()
                .ifPresent(e -> e.setValidationStates(validated.getValidationStates()));
          }
          refreshList();
          emulator.ifPresent(this::refreshValidation);
          EventManager.getInstance().notifyEmulatorChanged(changed);
        })
        .onErrorLater(e -> LOG.error("Emulator validation failed: {}", e.getMessage(), e));
  }

  private static Button createAlertButton(String text, String iconLiteral, Runnable action) {
    FontIcon icon = new FontIcon(iconLiteral);
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-error-text-light");
    Button button = new Button(text);
    button.getStyleClass().add("sm-alert-button");
    button.setGraphic(icon);
    button.setMnemonicParsing(false);
    button.setOnAction(e -> action.run());
    return button;
  }

  //------------------------------------------- view lifecycle

  @Override
  public void onViewActivated(@Nullable NavigationOptions options) {
    NavigationController.setBreadCrumb(List.of(Messages.get("components.components.emulators")));
    client.getPreferenceService().notifyPreferenceChange(PreferenceNames.VR_SETTINGS, null);
    if (options != null && options.getModel() instanceof GameEmulatorRepresentation emulator) {
      setSelection(Optional.of(emulator));
    }
  }

  private IEmulatorScriptPanel loadScriptPanel(String fxml, Tab tab) {
    try {
      FXMLLoader loader = new FXMLLoader(EmulatorsController.class.getResource(fxml));
      loader.setResources(Messages.getBundle());
      Parent root = loader.load();
      tab.setContent(root);
      return loader.getController();
    }
    catch (IOException e) {
      LOG.error("Failed to load emulator script panel {}: {}", fxml, e.getMessage(), e);
      return null;
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    for (Node node : List.of(createBtn, componentBtn, editIniBtn, duplicateBtn, deleteBtn, statusPill, validationBox, validationText, validationActions, descriptionBox, safeNameBox, romsFolderBox, mediasFolderBox, customField1Box,
        selectFolderButtonMedia, openFolderButtonMedia, scriptsPanel)) {
      node.managedProperty().bind(node.visibleProperty());
    }

    FrontendType frontendType = client.getFrontendService().getFrontendType();
    if (frontendType.equals(FrontendType.Popper)) {
      startScriptController = loadScriptPanel("panel-emulator-script.fxml", startScriptTab);
      vrStartScriptController = loadScriptPanel("panel-emulator-script.fxml", vrStartScriptTab);
      exitScriptController = loadScriptPanel("panel-emulator-script.fxml", exitScriptTab);
    }
    else if (frontendType.equals(FrontendType.PinballX)) {
      descriptionBox.setVisible(false);
      romsFolderBox.setVisible(false);

      // PinballX has executable and parameters instead of file extension and media folder
      customField2Label.setText(Messages.get("components.emulators.executable"));
      customField1Label.setText(Messages.get("components.emulators.parameters"));
      selectFolderButtonMedia.setVisible(false);
      openFolderButtonMedia.setVisible(false);
      foldersSection.getChildren().remove(customField1Box);
      generalSection.getChildren().add(customField1Box);

      startScriptController = loadScriptPanel("panel-emulator-batscript.fxml", startScriptTab);
      vrStartScriptController = loadScriptPanel("panel-emulator-batscript.fxml", vrStartScriptTab);
      exitScriptController = loadScriptPanel("panel-emulator-batscript.fxml", exitScriptTab);
    }
    else {
      scriptsPanel.setVisible(false);
    }

    if (frontendType.equals(FrontendType.Standalone)) {
      // the emulator is started by the Studio, the media is stored next to the tables
      customField2Label.setText(Messages.get("components.emulators.executable"));
      safeNameBox.setVisible(false);
      romsFolderBox.setVisible(false);
      customField1Box.setVisible(false);
    }

    launchFolderField.focusedProperty().addListener((obs, wasFocused, focused) -> {
      if (!focused) {
        updateTablesFolderFromLaunchFolder();
      }
    });
    launchFolderField.setOnAction(e -> updateTablesFolderFromLaunchFolder());
    mediasFolderCheckbox.setOnAction(e -> saveMediasFolderSetting());
    customField1.textProperty().addListener((obs, oldText, text) -> updateMediasFolderHint());
    updateMediasFolderHint();

    createBtn.setVisible(Features.EMULATORS_CRUD);
    deleteBtn.setVisible(Features.EMULATORS_CRUD);
    duplicateBtn.setVisible(Features.EMULATORS_CRUD);

    showEmulator(Optional.empty());
    onReload();

    client.getPreferenceService().addListener(this);
    EventManager.getInstance().addListener(this);
  }

  private boolean isVRModeActive() {
    VRSettings vrSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
    return vrSettings.isEnabled() && vrSettings.isVrEnabled();
  }

  @Override
  public void emulatorCreated(int emulatorId) {
    Platform.runLater(() -> {
      // already loaded if it has been created in this view
      if (emulators.stream().noneMatch(e -> e.getId() == emulatorId)) {
        onReload();
      }
    });
  }

  @Override
  public void vrModeEnabled(boolean b) {
    Platform.runLater(() -> refreshDetails(this.emulator));
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    if (PreferenceNames.VR_SETTINGS.equals(key)) {
      Platform.runLater(() -> refreshDetails(this.emulator));
    }
  }
}
