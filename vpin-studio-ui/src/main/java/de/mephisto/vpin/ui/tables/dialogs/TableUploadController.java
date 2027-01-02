package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.connectors.vps.matcher.TableMatcher;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.games.descriptors.TableFolderRenameResult;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.UploadFinalizer;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.TablesController;
import de.mephisto.vpin.ui.tables.UploadAnalysisDispatcher;
import de.mephisto.vpin.ui.tables.vps.VpsTableVersionCell;
import de.mephisto.vpin.ui.util.*;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableUploadController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final double MIN_DIALOG_WIDTH = 1000;
  public static final double MIN_DIALOG_HEIGHT = 400;
  public static final int MATCHING_PERCENTAGE = 90;

  @FXML
  private Node root;

  @FXML
  private TextField fileNameField;

  @FXML
  private RadioButton uploadAndImportRadio;

  @FXML
  private Label uploadAndImportDescription;

  @FXML
  private RadioButton uploadAndReplaceRadio;

  @FXML
  private Label uploadAndReplaceDescription;

  @FXML
  private RadioButton uploadAndCloneRadio;

  @FXML
  private Label uploadAndCloneDescription;

  @FXML
  private CheckBox keepNamesCheckbox;

  @FXML
  private CheckBox keepDisplayNamesCheckbox;

  @FXML
  private CheckBox renameFolderCheckbox;

  @FXML
  private CheckBox keepSettingsCheckbox;

  @FXML
  private Label keepSettingsHint;

  @FXML
  private CheckBox autofillCheckbox;

  /**
   * The same option in the box of the replace options.
   */
  @FXML
  private CheckBox autofillReplaceCheckbox;

  @FXML
  private CheckBox subfolderCheckbox;

  @FXML
  private Label subfolderHint;

  @FXML
  private Label renameFolderHint;

  @FXML
  private Label optionsTitle;

  @FXML
  private VBox newTableOptions;

  @FXML
  private VBox replaceOptions;

  @FXML
  private CheckBox backupTableOnOverwriteCheckbox;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private TextField subfolderText;

  @FXML
  private MenuButton subfolderSuggestionsBtn;

  @FXML
  private Label targetPathLabel;

  @FXML
  private VBox importMediasBox;

  @FXML
  private CheckBox importMediasCheckbox;

  @FXML
  private Label importMediasHint;

  @FXML
  private CheckBox copySharedRomFilesCheckbox;

  @FXML
  private Label copySharedRomFilesHint;

  /**
   * The choice of the user for this upload, the check box only shows it if the option applies.
   */
  private boolean copySharedRomFiles = true;

  /**
   * True if the selected table keeps its ROM, NVRAM, ... next to it, a table without them is not changed when it is replaced.
   */
  private boolean perTableGame = false;

  /**
   * True if the selected VPX table is the only one in its folder. A folder shared with other tables is not renamed after one of them.
   */
  private boolean renameFolderSupported = false;

  @FXML
  private CheckBox enablePluginsCheckbox;

  @FXML
  private Label enablePluginsHint;

  /**
   * Message key of the reason why no plugins can be enabled, null if {@link #disabledPlugins} has some.
   */
  @Nullable
  private String pluginsBlocker;

  /**
   * Whether the VPX plugins an archive needs are enabled, true if not set.
   */
  private static final String ENABLE_PLUGINS = EnablePluginsOption.ENABLE_PLUGINS;

  /**
   * The plugins the archive needs that are disabled in the VPinballX.ini of the selected emulator.
   */
  private List<String> disabledPlugins = List.of();

  /**
   * Incremented with every plugin lookup, so that a slow lookup does not overwrite the result of a newer selection.
   */
  private int pluginLookupId = 0;

  /**
   * Whether the medias folder of a table archive is imported into the frontend too, true if not set.
   */
  private static final String IMPORT_MEDIAS = "tableUploadImportMedias";

  /**
   * Message keys of reasons why an option is not available.
   */
  private static final String NO_FILE = "tables.table_upload.hint_no_file";
  private static final String ROM_CLONE = "tables.table_upload.hint_rom_clone";

  private static final String AUTO_MATCH = "tableUploadAutoMatch";

  /**
   * Whether the folder of a replaced table is renamed too, false if not set.
   */
  private static final String RENAME_FOLDER = "tableUploadRenameFolder";

  /**
   * Whether a replaced table keeps its .ini and .nix files, true if not set.
   */
  private static final String KEEP_SETTINGS = "tableUploadKeepSettings";

  /**
   * Characters that are not allowed in a folder name on Windows (the subfolder is a single folder, no path).
   */
  private static final Pattern INVALID_FOLDER_CHARS = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");

  /**
   * Whether tables uploaded to a VPX 10.8.1+ emulator are put into their own subfolder, true if not set.
   */
  private static final String PER_TABLE_SUBFOLDER = "tableUploadPerTableSubfolder";

  /**
   * False if the selection can't be put into a subfolder at all (no selection, Future Pinball table, …).
   */
  private boolean subfolderSupported = false;

  /**
   * Whether the subfolder is selected, the check box only shows it if a file is selected.
   */
  private boolean useSubfolder = false;

  /**
   * True once the selected file has been analyzed and can be uploaded.
   */
  private boolean selectionReady = false;

  /**
   * True while the check boxes are updated by the dialog, their changes are not made by the user then.
   */
  private boolean updatingOptions = false;

  /**
   * The VPS entry shown as match, offered as subfolder name.
   */
  @Nullable
  private VpsTable vpsMatchTable;

  /**
   * The VPS entry the user has selected instead of the guessed one, only used when adding a new table.
   */
  @Nullable
  private VpsTable selectedVpsTable;

  /**
   * Combo box entry to let the server match the version.
   */
  private static final VpsTableVersion AUTO_VERSION = new VpsTableVersion();

  /**
   * Shown in the disabled version combo box: no version available, or the one of the existing table is kept.
   */
  private static final VpsTableVersion NO_VERSION = createPlaceholderVersion("-none-");
  private static final VpsTableVersion KEPT_VERSION = createPlaceholderVersion("-kept-");

  /**
   * The version of the shown VPS entry the user has selected, null if the server should match it.
   */
  @Nullable
  private VpsTableVersion selectedVpsVersion;

  /**
   * True while the version combo box is filled, its changes are not made by the user then.
   */
  private boolean updatingVpsVersions = false;

  private AutoCompleteTextField vpsAutoComplete;

  /**
   * The subfolder name set by the dialog. It follows the default naming until the user changes it.
   */
  private String defaultSubfolderName = "";

  /**
   * The folders in the tables folder of the selected emulator, offered as subfolder for a new table.
   */
  private List<TableFolderMatcher.TableFolder> tableFolders = List.of();

  /**
   * Increased with every lookup, the result of an outdated one is ignored.
   */
  private int tableFoldersLookupId = 0;

  /**
   * The existing folder the user has selected, the table is added to it even if it is named like the VPS entry.
   */
  @Nullable
  private String existingSubfolder;

  private ServerSettings serverSettings;

  @FXML
  private Button uploadBtn;

  @FXML
  private Button fileBtn;

  @FXML
  private FontIcon fileBtnIcon;

  @FXML
  private Button assetFilterBtn;

  @FXML
  private Button cancelBtn;

  @FXML
  private VBox uploadImportBox;
  @FXML
  private VBox uploadReplaceBox;
  @FXML
  private VBox uploadCloneBox;

  @FXML
  private FlowPane assetsBox;

  @FXML
  private Label noAssetsLabel;

  @FXML
  private Region assetsSpacer;

  @FXML
  private Label tableNameLabel;

  @FXML
  private Label vpsMatchLabel;

  @FXML
  private Label vpsBadge;

  @FXML
  private Region vpsSpacer;

  @FXML
  private Button vpsEditBtn;

  @FXML
  private ComboBox<VpsTableVersion> vpsVersionCombo;

  @FXML
  private TextField vpsSearchField;

  @FXML
  private Label selectedTableCaption;

  @FXML
  private Label selectedTableLabel;

  @FXML
  private Label summaryLabel;

  @FXML
  private Label readmeLabel;

  @FXML
  private Button readmeBtn;

  private File selection;
  private Optional<UploadDescriptor> result = Optional.empty();

  private GameRepresentation game;
  private GameEmulatorRepresentation emulatorRepresentation;

  private UploadType uploadType = UploadType.uploadAndImport;
  private UploaderAnalysis uploaderAnalysis;
  private Stage stage;
  private UISettings uiSettings;
  private Runnable finalizer;

  /**
   * Incremented with every VPS lookup, so that a slow lookup does not overwrite the result of a newer selection.
   */
  private int vpsLookupId = 0;

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onReadme(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    String value = (String) ((Button) e.getSource()).getUserData();
    Dialogs.openTextEditor("readme", stage, TextEditorFile.readOnlyText(value), "README");
  }

  @FXML
  private void onUploadClick(ActionEvent event) {
    Stage s = (Stage) ((Button) event.getSource()).getScene().getWindow();
    if (selection != null) {
      if (!runPreChecks(s)) {
        return;
      }

      String subFolder = StringUtils.trimToEmpty(this.subfolderText.getText());
      boolean useSubFolder = isSubfolderUsed();
      boolean autoFill = isAutoMatch();
      boolean vpsSubfolder = isVpsSubfolderName(subFolder);
      boolean existingFolder = isExistingSubfolderSelected();
      String vpsTableId = getVpsTableIdToLink(useSubFolder && vpsSubfolder);
      String vpsVersionId = vpsTableId != null ? getShownVpsVersionId() : null;
      int gameId = getGameId();
      Boolean copyRomFiles = getCopySharedRomFilesBlocker() == null ? copySharedRomFiles : null;
      List<String> enablePlugins = pluginsBlocker == null && isEnablePlugins() ? disabledPlugins : List.of();
      String newFolderName = getNewFolderName();
      boolean keepSettings = uploadType == UploadType.uploadAndReplace && isKeepSettings();
      saveDefaultEmulator();

      uploadBtn.setDisable(true);
      Platform.runLater(() -> {
        onCancelClick(event);
      });

      result = UniversalUploadUtil.upload(selection, gameId, uploadType, emulatorRepresentation.getId());
      if (result.isPresent()) {
        UploadDescriptor uploadDescriptor = result.get();
        uploadDescriptor.setSubfolderName(subFolder);
        uploadDescriptor.setFolderBasedImport(useSubFolder);
        uploadDescriptor.setUniqueSubfolder(vpsSubfolder && !existingFolder);
        uploadDescriptor.setVpsTableId(vpsTableId);
        uploadDescriptor.setVpsVersionId(vpsVersionId);
        uploadDescriptor.setAutoFill(autoFill);
        uploadDescriptor.setEnablePlugins(enablePlugins);
        uploadDescriptor.setCopySharedRomFiles(copyRomFiles);
        uploadDescriptor.setKeepTableSettings(keepSettings);
        uploadDescriptor.setImportMedias(Features.IS_STANDALONE || getImportMediasBlocker() != null || isImportMedias());

        uploadDescriptor.setExcludedFiles(uploaderAnalysis.getExcludedFiles());
        uploadDescriptor.setExcludedFolders(uploaderAnalysis.getExcludedFolders());


        GameMediaUploadPostProcessingProgressModel progressModel = new GameMediaUploadPostProcessingProgressModel(Messages.get("dialog.importing_game_media"), uploadDescriptor);
        result = UniversalUploadUtil.postProcess(progressModel);

        if (result.isPresent()) {
          if (newFolderName != null) {
            renameTableFolder(newFolderName);
          }

          UploadFinalizer.run(finalizer, result.get());

          // notify listeners of table import done
          EventManager.getInstance().notifyTableUploaded(result.get());
        }
      }
    }
  }

  /**
   * The emulator of the last upload is preselected, if none is selected in the table overview.
   */
  private void saveDefaultEmulator() {
    if (emulatorRepresentation.isVpxEmulator() && emulatorRepresentation.getId() != uiSettings.getDefaultUploadVpxEmulatorId()) {
      uiSettings.setDefaultUploadVpxEmulatorId(emulatorRepresentation.getId());
      client.getPreferenceService().setJsonPreference(uiSettings);
    }
  }

  /**
   * Without a selected table, the new one belongs to the emulator the table overview is filtered by.
   */
  private void selectOverviewEmulator() {
    TablesController tablesController = TablesController.INSTANCE;
    GameEmulatorRepresentation selected = tablesController != null && tablesController.getTableOverviewController() != null
        ? tablesController.getTableOverviewController().getEmulatorSelection() : null;
    if (selected != null) {
      emulatorCombo.getItems().stream().filter(e -> e.getId() == selected.getId()).findFirst().ifPresent(emulatorCombo::setValue);
    }
  }

  /**
   * Renames the folder of the replaced table. The table has already been replaced, so a failure is only reported.
   */
  private void renameTableFolder(@NonNull String name) {
    int gameId = game.getId();
    ProgressResultModel progressResult = ProgressDialog.createProgressDialog(new WaitProgressModel<>(
        Messages.get("tables.table_folder_rename.title"), Messages.get("tables.table_upload.renaming_folder", name), () -> {
      try {
        return client.getGameService().renameTableFolder(gameId, name);
      }
      catch (Exception e) {
        LOG.error("Failed to rename the table folder of game {} to \"{}\": {}", gameId, name, e.getMessage(), e);
        TableFolderRenameResult failed = new TableFolderRenameResult();
        failed.setError(String.valueOf(e.getMessage()));
        return failed;
      }
    }));

    TableFolderRenameResult renameResult = progressResult.getFirstTypedResult();
    if (renameResult == null) {
      return;
    }
    if (renameResult.getError() != null) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"),
          Messages.get("tables.table_folder_rename.failed", TableDataController.getTableFolderName(game.getGameFileName())), renameResult.getError());
    }
    // the same table of another emulator, the replaced one is refreshed by the upload event
    for (Integer id : renameResult.getGameIds()) {
      if (id != gameId) {
        EventManager.getInstance().notifyTableChange(id, null);
      }
    }
  }

  @FXML
  private void onAssetFilter() {
    TableDialogs.openMediaUploadDialog(stage, this.game, selection, uploaderAnalysis, AssetType.TABLE, emulatorRepresentation.getId());
    updateAnalysis();
  }

  private boolean runPreChecks(Stage s) {
    //check accidental overwrite
    String fileName = FilenameUtils.getBaseName(selection.getName());
    if (game != null && uploadType.equals(UploadType.uploadAndReplace)) {
      TableMatcher matcher = new TableMatcher(null);
      boolean similar = false;
      if (StringUtils.isNotEmpty(game.getExtTableId())) {
        VpsTable vpsTable = client.getVpsService().getTableById(game.getExtTableId());
        similar = matcher.isClose(vpsTable, fileName);
      }
      else {
        similar = matcher.isClose(game.getGameDisplayName(), fileName);
      }

      if (!similar) {
        Optional<ButtonType> result = WidgetFactory.showConfirmation(s, Messages.get("common.warning"),
            Messages.get("msg.the_selected_file_doesn_t_seem_to", selection.getName(), game.getGameDisplayName()), Messages.get("dialog.proceed_anyway"), Messages.get("dialog.yes_replace_table"));
        if (result.isEmpty() || result.get().equals(ButtonType.CANCEL)) {
          return false;
        }
      }
    }

    //suggest table match
    if (uploadType.equals(UploadType.uploadAndImport)) {
      try {
        ProgressResultModel checkResult = ProgressDialog.createProgressDialog(s,
            new WaitProgressModel<>(Messages.get("dialog.pre_checks"), Messages.get("dialog.running_pre_checks_before_upload"), () -> {
              return client.getGameService().findMatch(fileName);
            }));
        if (checkResult.isCancelled()) {
          return false;
        }
        GameRepresentation game = checkResult.getFirstTypedResult();
        if (game != null) {
          Optional<ButtonType> result = WidgetFactory.showConfirmation(s, Messages.get("dialog.potential_table_match_found"), Messages.get("msg.the_selected_file_seems_to_match_with", selection.getName(), game.getGameDisplayName()),
              Messages.get("dialog.would_you_like_to_proceed_adding_a"), Messages.get("dialog.yes_upload_as_new_table"));
          if (result.isEmpty() || result.get().equals(ButtonType.CANCEL)) {
            return false;
          }
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to find matching table: " + e.getMessage(), e);
      }
    }
    return true;
  }

  private int getGameId() {
    int gameId = -1;
    if (game != null) {
      gameId = game.getId();
    }
    return gameId;
  }

  @FXML
  private void onFileSelect(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();

    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_table_file"));

    List<String> filters = Arrays.asList("*.vpx", "*.vpt", "*.zip", "*.rar", "*.7z");
    String description = Messages.get("dialog.filter_vpx_file");
    GameEmulatorRepresentation value = emulatorCombo.getValue();
    if (value != null && value.isFpEmulator()) {
      filters = Arrays.asList("*.fpt", "*.zip", "*.rar", "*.7z");
      description = Messages.get("dialog.filter_fp_file");
    }

    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(description, filters));

    this.selection = fileChooser.showOpenDialog(stage);
    setSelection(true);
  }

  private void setSelection(boolean rescan) {
    selectedVpsTable = null;
    selectedVpsVersion = null;
    subfolderSupported = false;
    setSelectionReady(false);
    this.fileNameField.setText("");
    this.subfolderText.setText("");
    uploadBtn.setDisable(true);

    if (this.selection != null) {
      String suffix = FilenameUtils.getExtension(this.selection.getName());
      if (PackageUtil.isSupportedArchive(suffix)) {
        this.fileBtn.setDisable(true);
        this.cancelBtn.setDisable(true);

        Platform.runLater(() -> {
          if (rescan) {
            this.uploaderAnalysis = UploadAnalysisDispatcher.analyzeArchive(selection);
          }
          this.fileBtn.setDisable(false);
          this.cancelBtn.setDisable(false);

          // If null the analysis was not successful.
          if (this.uploaderAnalysis != null) {
            if (!selectMatchingEmulator()) {
              return;
            }

            String analyzeVpx = uploaderAnalysis.validateAssetTypeInArchive(AssetType.VPX);
            String analyzeVpt = uploaderAnalysis.validateAssetTypeInArchive(AssetType.VPT);
            String _analyzeFpt = uploaderAnalysis.validateAssetTypeInArchive(AssetType.FPT);
            // If the analysis failed.
            if (analyzeVpx != null && analyzeVpt != null && _analyzeFpt != null) {
              WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.no_table_file_found_in_this_archive"));
              this.selection = null;
              this.uploaderAnalysis.reset();
            }
            else {
              this.fileNameField.setText(this.selection.getAbsolutePath());
              refreshSubfolderOptions(analyzeVpx == null);
              setSelectionReady(true);
              resetSubfolderName();
              this.uploadBtn.setDisable(false);
            }
          }
        });
      }
      else {
        this.uploaderAnalysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, this.selection);
        if (!selectMatchingEmulator()) {
          return;
        }
        EmulatorType emulatorType = this.uploaderAnalysis.getEmulatorType();
        refreshSubfolderOptions(emulatorType != null && emulatorType.isVpxEmulator());
        this.fileNameField.setText(this.selection.getAbsolutePath());
        setSelectionReady(true);
        resetSubfolderName();
        this.uploadBtn.setDisable(false);
      }
    }
  }

  /**
   * Shows what was found in the selection, or the empty dialog as long as there is no file that can be uploaded.
   */
  private void setSelectionReady(boolean ready) {
    selectionReady = ready;
    fileBtn.getStyleClass().removeAll("sm-button", "sm-accent-button");
    fileBtn.getStyleClass().add(ready ? "sm-button" : "sm-accent-button");
    fileBtnIcon.getStyleClass().removeAll("c-icon-white", "c-icon-on-warn");
    fileBtnIcon.getStyleClass().add(ready ? "c-icon-white" : "c-icon-on-warn");

    String tableFile = getUploadTableFileName();
    tableNameLabel.setText(tableFile != null ? tableFile : "–");

    String readmeText = ready && isArchiveSelected() ? uploaderAnalysis.getReadMeText() : null;
    boolean hasReadme = !StringUtils.isEmpty(readmeText);
    readmeBtn.setUserData(readmeText);
    readmeBtn.setVisible(hasReadme);
    readmeLabel.setVisible(!hasReadme);
    readmeLabel.setText(getNothingFoundText("tables.table_upload.no_readme_in_archive"));

    updateAnalysis();
    updateVpsMatch();
    updateSummary();
  }

  private boolean isArchiveSelected() {
    return selection != null && uploaderAnalysis != null && PackageUtil.isSupportedArchive(FilenameUtils.getExtension(selection.getName()));
  }

  private String getNothingFoundText(@NonNull String archiveKey) {
    if (!selectionReady) {
      return "–";
    }
    return Messages.get(isArchiveSelected() ? archiveKey : "tables.table_upload.not_an_archive");
  }

  /**
   * Emulators without a shared VPinMAME folder and archives packed in the VPX 10.8.1 file layout always need a subfolder
   * (the server enforces it too), only its name can be chosen.
   */
  private boolean isSubfolderRequired() {
    return isPerTableEmulator() && (emulatorRepresentation.isPerTableFileStructure() || (uploaderAnalysis != null && uploaderAnalysis.isPerTableLayout()));
  }

  private boolean isPerTableEmulator() {
    return emulatorRepresentation != null && emulatorRepresentation.isVpxEmulator() && emulatorRepresentation.isPerTableFileStructureSupported();
  }

  /**
   * VPX 10.8.1+ uses a subfolder unless the user has deselected it, stored separately from the option of older versions.
   */
  private boolean isSubfolderPreferred() {
    return isPerTableEmulator() ? !"false".equals(LocalUISettings.getString(PER_TABLE_SUBFOLDER)) : serverSettings.isUseSubfolders();
  }

  private void saveSubfolderPreference(boolean useSubfolder) {
    // a required subfolder is not the user's choice, it must not change the preference
    if (isSubfolderRequired() || useSubfolder == isSubfolderPreferred()) {
      return;
    }
    if (isPerTableEmulator()) {
      LocalUISettings.saveProperty(PER_TABLE_SUBFOLDER, String.valueOf(useSubfolder));
    }
    else {
      serverSettings.setUseSubfolders(useSubfolder);
      client.getPreferenceService().setJsonPreference(serverSettings);
    }
  }

  /**
   * @param enabled false if no subfolder can be used for the selection at all, e.g. for a Future Pinball table
   */
  private void refreshSubfolderOptions(boolean enabled) {
    subfolderSupported = enabled;
    useSubfolder = (enabled && isSubfolderRequired()) || isSubfolderPreferred();
    updateOptions();
  }

  /**
   * Shows the options of the selected action. A replaced table stays where the existing one is, so the subfolder options
   * only apply when adding or cloning. Options that do not apply are disabled, not selected and tell why.
   */
  private void updateOptions() {
    boolean replace = uploadType == UploadType.uploadAndReplace;
    newTableOptions.setVisible(!replace);
    replaceOptions.setVisible(replace);
    optionsTitle.setText(Messages.get(switch (uploadType) {
      case uploadAndReplace -> "tables.table_upload.options_replace";
      case uploadAndClone -> "tables.table_upload.options_clone";
      default -> "tables.table_upload.options_add";
    }));

    showOption(autofillCheckbox, selectionReady, isAutoMatch());
    showOption(autofillReplaceCheckbox, selectionReady, isAutoMatch());

    boolean subfolderAvailable = selectionReady && subfolderSupported;
    boolean subfolderRequired = subfolderAvailable && isSubfolderRequired();
    setOption(subfolderCheckbox, subfolderAvailable && !subfolderRequired, subfolderAvailable && useSubfolder);
    showHint(subfolderHint, subfolderRequired ? "tables.table_upload.hint_subfolder_required"
        : selectionReady && !subfolderSupported ? "tables.table_upload.hint_vpx_only" : null);
    boolean editable = subfolderAvailable && useSubfolder;
    subfolderText.setDisable(!editable);
    subfolderSuggestionsBtn.setDisable(!editable);

    showOption(keepNamesCheckbox, selectionReady, serverSettings.isVpxKeepFileNames());
    showOption(renameFolderCheckbox, selectionReady && renameFolderSupported, isRenameFolder());
    showHint(renameFolderHint, selectionReady && !renameFolderSupported ? "tables.table_upload.hint_rename_folder_shared" : null);
    showOption(keepDisplayNamesCheckbox, selectionReady, serverSettings.isVpxKeepDisplayNames());
    boolean settingsReplaced = selectionReady && isSettingsFileReplaced();
    showOption(keepSettingsCheckbox, settingsReplaced, isKeepSettings());
    showHint(keepSettingsHint, selectionReady && !settingsReplaced ? "tables.table_upload.hint_keep_settings_none" : null);
    showOption(backupTableOnOverwriteCheckbox, selectionReady, serverSettings.isBackupTableOnOverwrite());

    String romBlocker = getCopySharedRomFilesBlocker();
    setOption(copySharedRomFilesCheckbox, romBlocker == null, romBlocker == null ? copySharedRomFiles : ROM_CLONE.equals(romBlocker));
    showHint(copySharedRomFilesHint, romBlocker != null ? romBlocker : "tables.table_upload.copy_shared_rom_files_hint");

    String mediasBlocker = getImportMediasBlocker();
    showOption(importMediasCheckbox, mediasBlocker == null, isImportMedias());
    showHint(importMediasHint, mediasBlocker != null ? mediasBlocker : "tables.table_upload.import_medias_hint");

    showOption(enablePluginsCheckbox, pluginsBlocker == null, isEnablePlugins());
    enablePluginsCheckbox.setText(pluginsBlocker == null
        ? Messages.get("tables.table_upload.enable_plugins_named", String.join(", ", disabledPlugins)) : Messages.get("tables.table_upload.enable_plugins"));
    showHint(enablePluginsHint, pluginsBlocker != null ? pluginsBlocker : "tables.table_upload.enable_plugins_hint");

    updateTargetPath();
  }

  /**
   * @param preferred the choice of the user, only shown if the option is available
   */
  private void showOption(@NonNull CheckBox checkBox, boolean available, boolean preferred) {
    setOption(checkBox, available, available && preferred);
  }

  private void setOption(@NonNull CheckBox checkBox, boolean enabled, boolean selected) {
    updatingOptions = true;
    try {
      checkBox.setDisable(!enabled);
      checkBox.setSelected(selected);
    }
    finally {
      updatingOptions = false;
    }
  }

  private static void showHint(@NonNull Label label, @Nullable String key) {
    label.setText(key != null ? Messages.get(key) : "");
    label.setVisible(key != null);
  }

  private void onOptionChange(@NonNull CheckBox checkBox, @NonNull Consumer<Boolean> consumer) {
    checkBox.selectedProperty().addListener((obs, o, selected) -> {
      if (!updatingOptions) {
        consumer.accept(selected);
      }
    });
  }

  private static boolean isAutoMatch() {
    return !"false".equalsIgnoreCase(LocalUISettings.getString(AUTO_MATCH));
  }

  private static boolean isRenameFolder() {
    return "true".equalsIgnoreCase(LocalUISettings.getString(RENAME_FOLDER));
  }

  private static boolean isKeepSettings() {
    return !"false".equalsIgnoreCase(LocalUISettings.getString(KEEP_SETTINGS));
  }

  /**
   * @return true if the archive has an .ini or .nix file the selected table has too
   */
  private boolean isSettingsFileReplaced() {
    if (game == null || !isArchiveSelected()) {
      return false;
    }
    boolean ini = (game.getIniPath() != null || game.getVrIniPath() != null) && !uploaderAnalysis.getFileNamesForAssetType(AssetType.INI).isEmpty();
    return ini || (game.getNixPath() != null && !uploaderAnalysis.getFileNamesForAssetType(AssetType.NIX).isEmpty());
  }

  private static boolean isImportMedias() {
    return !"false".equalsIgnoreCase(LocalUISettings.getString(IMPORT_MEDIAS));
  }

  private static boolean isEnablePlugins() {
    return !"false".equalsIgnoreCase(LocalUISettings.getString(ENABLE_PLUGINS));
  }

  /**
   * Only for tables with files of their own on an emulator that has a shared VPinMAME folder too. Clones always get copies.
   *
   * @return message key of the reason why the ROM files can not be copied, null if the user can decide it
   */
  @Nullable
  private String getCopySharedRomFilesBlocker() {
    if (!selectionReady) {
      return NO_FILE;
    }
    if (!subfolderSupported) {
      return "tables.table_upload.hint_vpx_only";
    }
    if (!isPerTableEmulator()) {
      return "tables.table_upload.hint_rom_version";
    }
    if (uploadType == UploadType.uploadAndReplace) {
      if (emulatorRepresentation.isPerTableFileStructure()) {
        return "tables.table_upload.hint_rom_not_shared";
      }
      return perTableGame ? null : "tables.table_upload.hint_rom_replace";
    }
    if (!isSubfolderUsed()) {
      return "tables.table_upload.hint_rom_subfolder";
    }
    if (uploadType == UploadType.uploadAndClone) {
      return ROM_CLONE;
    }
    return emulatorRepresentation.isPerTableFileStructure() ? "tables.table_upload.hint_rom_not_shared" : null;
  }

  private void loadPerTableGame(@NonNull GameRepresentation game) {
    JFXFuture.supplyAsync(() -> client.getGameService().getUploadTargets(game.getId()))
        .thenAcceptLater(targets -> {
          perTableGame = targets != null && targets.getTableFolder() != null && targets.getRomFolder() != null
              && StringUtils.startsWithAny(targets.getRomFolder(), targets.getTableFolder() + "\\", targets.getTableFolder() + "/");
          updateOptions();
        })
        .onErrorLater(e -> LOG.warn("Failed to read the folders of the existing table: {}", e.getMessage(), e));
  }

  private void loadRenameFolderSupported(@NonNull GameRepresentation game) {
    String folder = getFolderPath(game.getGameFileName());
    if (folder.isEmpty() || !client.getEmulatorService().isVpxGame(game)) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getGameService().getVpxGamesCached().stream()
            .noneMatch(g -> isOtherTableOfFolder(g, game, folder)))
        .thenAcceptLater(supported -> {
          renameFolderSupported = supported;
          updateOptions();
        })
        .onErrorLater(e -> LOG.warn("Failed to read the tables of the folder \"{}\": {}", folder, e.getMessage(), e));
  }

  /**
   * Emulators may share the games folder, the same table file of another emulator is no other table.
   */
  private static boolean isOtherTableOfFolder(@NonNull GameRepresentation other, @NonNull GameRepresentation game, @NonNull String folder) {
    if (other.getId() == game.getId() || !StringUtils.startsWithIgnoreCase(getFolderPath(other.getGameFileName()), folder)
        || StringUtils.equalsIgnoreCase(other.getGameFileName(), game.getGameFileName())) {
      return false;
    }
    return other.getEmulatorId() == game.getEmulatorId() || StringUtils.equalsIgnoreCase(getGamesDirectory(other), getGamesDirectory(game));
  }

  @Nullable
  private static String getGamesDirectory(@NonNull GameRepresentation game) {
    GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
    return emulator != null ? emulator.getGamesDirectory() : null;
  }

  /**
   * @return the folder of the game file with "/" as separator and at the end, empty if the table has no folder of its own
   */
  @NonNull
  private static String getFolderPath(@Nullable String gameFileName) {
    return StringUtils.defaultString(FilenameUtils.getPath(gameFileName)).replace('\\', '/');
  }

  /**
   * @return the new name for the folder of the replaced table, null if it keeps its name
   */
  @Nullable
  private String getNewFolderName() {
    String tableName = getUploadTableName();
    if (tableName == null || game == null || uploadType != UploadType.uploadAndReplace || !renameFolderSupported || !isRenameFolder()) {
      return null;
    }
    String name = FileUtils.toFolderName(getDefaultFolderName(tableName));
    return name.isEmpty() || name.equals(TableDataController.getTableFolderName(game.getGameFileName())) ? null : name;
  }

  /**
   * Drops a name entered for the previous selection.
   */
  private void resetSubfolderName() {
    existingSubfolder = null;
    defaultSubfolderName = subfolderText.getText();
    updateDefaultSubfolderName();
  }

  /**
   * Applies the default naming (see {@link ServerSettings#getSubfolderNaming()}) unless the user has entered a name. A new
   * table has no other names than the one of its file, so only the VPS name differs from it.
   */
  private void updateDefaultSubfolderName() {
    String tableName = getUploadTableName();
    if (tableName == null || isExistingSubfolderSelected() || !StringUtils.equals(subfolderText.getText(), defaultSubfolderName)) {
      return;
    }
    subfolderText.setText(getDefaultFolderName(tableName));
    defaultSubfolderName = subfolderText.getText();
  }

  @NonNull
  private String getDefaultFolderName(@NonNull String tableName) {
    String vpsName = isVpsNaming() && vpsMatchTable != null ? FileUtils.toFolderName(vpsMatchTable.getDisplayName()) : "";
    return vpsName.isEmpty() ? tableName : vpsName;
  }

  private boolean isVpsNaming() {
    return serverSettings.getSubfolderNaming() == SubfolderNaming.VPS_NAME;
  }

  /**
   * Whether the subfolder is named after the VPS entry, other versions of the table would get the same folder then.
   */
  private boolean isVpsSubfolderName(@NonNull String name) {
    return vpsMatchTable != null && !name.isEmpty() && name.equals(FileUtils.toFolderName(vpsMatchTable.getDisplayName()));
  }

  /**
   * The VPS entry a new table has to be linked with: the one selected by the user (or whose version was selected) or the
   * one its folder is named after.
   * Otherwise the server matches it, as it also knows the ROM and script of the table. The same applies to archives in the
   * VPX 10.8.1 layout, their information file is more precise than the guess.
   */
  @Nullable
  private String getVpsTableIdToLink(boolean vpsSubfolder) {
    if (uploadType != UploadType.uploadAndImport || !isAutoMatch()) {
      return null;
    }
    if (selectedVpsTable != null) {
      return selectedVpsTable.getId();
    }
    if (selectedVpsVersion != null && vpsMatchTable != null) {
      return vpsMatchTable.getId();
    }
    boolean perTableArchive = uploaderAnalysis != null && uploaderAnalysis.isPerTableLayout();
    return vpsSubfolder && vpsMatchTable != null && !perTableArchive ? vpsMatchTable.getId() : null;
  }

  private boolean isExistingSubfolderSelected() {
    return uploadType == UploadType.uploadAndImport && existingSubfolder != null
        && existingSubfolder.equals(StringUtils.trimToEmpty(subfolderText.getText()));
  }

  private boolean isSubfolderUsed() {
    return subfolderSupported && useSubfolder;
  }

  /**
   * Shows the full path the table file is written to, resolved like the server does in GameMediaService
   * (uploadAndImport, uploadAndReplace, uploadAndClone). An existing file or folder of that name is not checked,
   * the server picks a unique name then.
   */
  private void updateTargetPath() {
    String path = resolveTargetPath();
    targetPathLabel.setText(path != null ? path : Messages.get("tables.table_upload.target_none"));
    targetPathLabel.setTooltip(path != null ? new Tooltip(path) : null);
  }

  @Nullable
  private String resolveTargetPath() {
    String tableFile = getUploadTableFileName();
    if (tableFile == null || emulatorRepresentation == null || StringUtils.isEmpty(emulatorRepresentation.getGamesDirectory())) {
      return null;
    }
    String gamesDir = emulatorRepresentation.getGamesDirectory();
    String subfolder = StringUtils.trimToNull(subfolderText.getText());
    boolean perTableEmulator = emulatorRepresentation.isPerTableFileStructure();

    switch (uploadType) {
      case uploadAndReplace: {
        if (game == null || StringUtils.isEmpty(game.getGameFileName())) {
          return null;
        }
        String existing = game.getGameFileName();
        String fileName = serverSettings.isVpxKeepFileNames() ? FilenameUtils.getName(existing) : tableFile;
        String folder = FilenameUtils.getPath(existing);
        String newFolderName = getNewFolderName();
        if (newFolderName != null) {
          return joinPath(gamesDir, FilenameUtils.getPath(StringUtils.stripEnd(folder, "\\/")), newFolderName, fileName);
        }
        return joinPath(gamesDir, folder, fileName);
      }
      case uploadAndClone: {
        if (game == null || StringUtils.isEmpty(game.getGameFileName())) {
          return null;
        }
        String existing = game.getGameFileName();
        String existingName = FilenameUtils.getName(existing);
        if (isSubfolderUsed() || perTableEmulator) {
          String folder = isSubfolderUsed() && subfolder != null ? subfolder : FilenameUtils.getBaseName(existingName);
          return joinPath(gamesDir, folder, existingName);
        }
        return joinPath(gamesDir, FilenameUtils.getPath(existing), existingName);
      }
      default: {
        if (isSubfolderUsed()) {
          String folder = subfolder != null ? subfolder : FilenameUtils.getBaseName(selection.getName());
          return joinPath(gamesDir, folder, tableFile);
        }
        boolean perTableArchive = uploaderAnalysis != null && uploaderAnalysis.isPerTableLayout() && isPerTableEmulator();
        if (perTableArchive) {
          String folder = StringUtils.defaultIfEmpty(uploaderAnalysis.getTableFolderName(), FilenameUtils.getBaseName(tableFile));
          return joinPath(gamesDir, folder, tableFile);
        }
        if (perTableEmulator) {
          return joinPath(gamesDir, FilenameUtils.getBaseName(tableFile), tableFile);
        }
        return joinPath(gamesDir, tableFile);
      }
    }
  }

  /**
   * Joins with the separator of the server's games folder, the client may run on another OS.
   */
  private static String joinPath(String root, String... parts) {
    String separator = root.contains("\\") || !root.contains("/") ? "\\" : "/";
    StringBuilder path = new StringBuilder(StringUtils.stripEnd(root, "\\/"));
    for (String part : parts) {
      String p = StringUtils.strip(part, "\\/");
      if (StringUtils.isNotEmpty(p)) {
        path.append(separator).append(p.replace("\\", separator).replace("/", separator));
      }
    }
    return path.toString();
  }

  /**
   * Fills the suggestion menu of the subfolder name: the table file, the archive and its table folder, the VPS match
   * and, when cloning, the existing table. A new table can also be added to an existing folder, a clone always gets a new one.
   */
  private void buildSubfolderSuggestions() {
    List<String[]> candidates = new ArrayList<>();
    String tableFile = getUploadTableFileName();
    if (tableFile != null) {
      candidates.add(new String[]{FilenameUtils.getBaseName(tableFile), Messages.get("tables.table_upload.subfolder_source_table_file")});
    }
    if (isArchiveSelected()) {
      candidates.add(new String[]{uploaderAnalysis.getTableFolderName(), Messages.get("tables.table_upload.subfolder_source_archive_folder")});
      candidates.add(new String[]{FilenameUtils.getBaseName(selection.getName()), Messages.get("tables.table_upload.subfolder_source_archive")});
    }
    if (vpsMatchTable != null) {
      candidates.add(new String[]{vpsMatchTable.getDisplayName(), Messages.get("tables.table_upload.subfolder_source_vps")});
      candidates.add(new String[]{vpsMatchTable.getName(), Messages.get("tables.table_upload.subfolder_source_vps")});
    }
    if (game != null && uploadType == UploadType.uploadAndClone) {
      candidates.add(new String[]{FilenameUtils.getBaseName(game.getGameFileName()), Messages.get("tables.table_upload.subfolder_source_existing_table")});
      candidates.add(new String[]{game.getGameDisplayName(), Messages.get("tables.table_upload.subfolder_source_existing_table")});
    }

    List<String> names = new ArrayList<>();
    subfolderSuggestionsBtn.getItems().clear();
    for (String[] candidate : candidates) {
      String name = FileUtils.toFolderName(candidate[0]);
      if (name.isEmpty() || names.stream().anyMatch(n -> n.equalsIgnoreCase(name))) {
        continue;
      }
      names.add(name);
      MenuItem item = new MenuItem(Messages.get("tables.table_upload.subfolder_suggestion", name, candidate[1]));
      item.setMnemonicParsing(false);
      item.setOnAction(e -> selectSubfolder(name, false));
      subfolderSuggestionsBtn.getItems().add(item);
    }

    if (uploadType == UploadType.uploadAndImport) {
      subfolderSuggestionsBtn.getItems().add(new SeparatorMenuItem());
      for (String name : TableFolderMatcher.findMatches(tableFolders, vpsMatchTable, getUploadTableName())) {
        MenuItem item = new MenuItem(Messages.get("tables.table_upload.subfolder_suggestion", name, Messages.get("tables.table_upload.subfolder_source_existing_folder")));
        item.setMnemonicParsing(false);
        item.setOnAction(e -> selectSubfolder(name, true));
        subfolderSuggestionsBtn.getItems().add(item);
      }
      MenuItem selectItem = new MenuItem(Messages.get("tables.table_upload.subfolder_select_folder"));
      selectItem.setOnAction(e -> onSelectExistingFolder());
      subfolderSuggestionsBtn.getItems().add(selectItem);
    }

    CheckMenuItem vpsNamingItem = new CheckMenuItem(Messages.get("tables.table_upload.subfolder_vps_default"));
    vpsNamingItem.setSelected(isVpsNaming());
    vpsNamingItem.setOnAction(e -> {
      serverSettings.setSubfolderNaming(vpsNamingItem.isSelected() ? SubfolderNaming.VPS_NAME : SubfolderNaming.TABLE_FILENAME);
      client.getPreferenceService().setJsonPreference(serverSettings);
      resetSubfolderName();
    });
    subfolderSuggestionsBtn.getItems().addAll(new SeparatorMenuItem(), vpsNamingItem);
  }

  private void selectSubfolder(@NonNull String name, boolean existing) {
    existingSubfolder = existing ? name : null;
    subfolderText.setText(name);
    subfolderText.requestFocus();
    subfolderText.end();
  }

  /**
   * The subfolder is a single folder, so only the ones directly inside the tables folder can be selected.
   */
  private void onSelectExistingFolder() {
    String gamesDir = emulatorRepresentation != null ? emulatorRepresentation.getGamesDirectory() : null;
    if (StringUtils.isEmpty(gamesDir)) {
      return;
    }
    Stage stage = (Stage) root.getScene().getWindow();
    FolderRepresentation folder = FolderChooserDialog.open(stage, Messages.get("tables.table_upload.subfolder_select_folder_title"), gamesDir, false);
    if (folder == null) {
      return;
    }
    String name = TableFolderMatcher.getTableFolderName(gamesDir, folder.getPath());
    if (name == null || INVALID_FOLDER_CHARS.matcher(name).find()) {
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("tables.table_upload.subfolder_select_folder_invalid", gamesDir));
      return;
    }
    selectSubfolder(name, true);
  }

  /**
   * Reads the folders of the selected emulator and the VPS entries of the tables in them.
   */
  private void loadTableFolders() {
    int lookupId = ++tableFoldersLookupId;
    tableFolders = List.of();
    GameEmulatorRepresentation emulator = emulatorRepresentation;
    if (emulator == null || !emulator.isVpxEmulator() || StringUtils.isEmpty(emulator.getGamesDirectory())) {
      return;
    }
    JFXFuture.supplyAsync(() -> readTableFolders(emulator.getGamesDirectory()))
        .thenAcceptLater(folders -> {
          if (lookupId == tableFoldersLookupId) {
            tableFolders = folders;
          }
        })
        .onErrorLater(e -> LOG.warn("Failed to read the table folders of \"{}\": {}", emulator.getName(), e.getMessage(), e));
  }

  @NonNull
  private static List<TableFolderMatcher.TableFolder> readTableFolders(@NonNull String gamesDir) {
    FolderRepresentation folder = client.getFolderChooserService().getFolder(gamesDir);
    if (folder == null) {
      return List.of();
    }
    // emulators may share the games folder
    Map<String, Set<String>> vpsTableIds = new HashMap<>();
    for (GameRepresentation g : client.getGameService().getVpxGamesCached()) {
      String name = StringUtils.removeEnd(getFolderPath(g.getGameFileName()), "/");
      if (!name.isEmpty() && !StringUtils.isEmpty(g.getExtTableId()) && gamesDir.equalsIgnoreCase(getGamesDirectory(g))) {
        vpsTableIds.computeIfAbsent(name.toLowerCase(), k -> new HashSet<>()).add(g.getExtTableId());
      }
    }
    return folder.getChildren().stream()
        .map(FolderRepresentation::getName)
        .filter(name -> !INVALID_FOLDER_CHARS.matcher(name).find())
        .map(name -> new TableFolderMatcher.TableFolder(name, vpsTableIds.getOrDefault(name.toLowerCase(), Set.of())))
        .toList();
  }

  private boolean selectMatchingEmulator() {
    EmulatorType emulatorType = this.uploaderAnalysis.getEmulatorType();
    GameEmulatorRepresentation value = emulatorCombo.getValue();

    if(emulatorType == null) {
      WidgetFactory.showAlert(stage, Messages.get("dialog.invalid_file"), Messages.get("dialog.no_matching_emulator_found_for_the_selected"));
      return false;
    }


    if (emulatorType != null && emulatorType.isVpxEmulator()) {
      if (value != null && value.isVpxEmulator()) {
        return true;
      }

      List<GameEmulatorRepresentation> vpxEmulators = this.emulatorCombo.getItems().stream().filter(GameEmulatorRepresentation::isVpxEmulator).collect(Collectors.toList());
      Optional<GameEmulatorRepresentation> saved = vpxEmulators.stream().filter(e -> e.getId() == uiSettings.getDefaultUploadVpxEmulatorId()).findFirst();
      Optional<GameEmulatorRepresentation> selected = saved.isPresent() ? saved : vpxEmulators.stream().findFirst();
      if (selected.isPresent()) {
        emulatorCombo.setValue(selected.get());
        uiSettings.setDefaultUploadVpxEmulatorId(selected.get().getId());
        client.getPreferenceService().setJsonPreference(uiSettings);
        return true;
      }
      else {
        WidgetFactory.showAlert(stage, Messages.get("dialog.invalid_file"), Messages.get("dialog.no_matching_emulator_found"));
        this.selection = null;
        setSelection(false);
      }
    }
    else if (emulatorType != null && emulatorType.isFpEmulator()) {
      if (value != null && value.isFpEmulator()) {
        return true;
      }

      Optional<GameEmulatorRepresentation> first = this.emulatorCombo.getItems().stream().filter(GameEmulatorRepresentation::isFpEmulator).findFirst();
      if (first.isPresent()) {
        emulatorCombo.setValue(first.get());
        return true;
      }
      else {
        WidgetFactory.showAlert(stage, Messages.get("dialog.invalid_file"), Messages.get("dialog.no_matching_future_pinball_emulator_found"));
        this.selection = null;
        setSelection(false);
      }
    }
    return false;
  }

  /**
   * Only for archives with a medias folder next to the table. Emulators without a media folder use this folder directly,
   * like the Standalone mode, where the option is hidden.
   *
   * @return message key of the reason why there is no media to import, null if there is some
   */
  @Nullable
  private String getImportMediasBlocker() {
    if (!selectionReady) {
      return NO_FILE;
    }
    if (!isArchiveSelected()) {
      return "tables.table_upload.hint_medias_archive";
    }
    if (uploaderAnalysis.getTableMediasFiles().isEmpty()) {
      return "tables.table_upload.hint_medias_missing";
    }
    if (emulatorRepresentation == null || StringUtils.isBlank(emulatorRepresentation.getMediaDirectory())) {
      return "tables.table_upload.hint_medias_emulator";
    }
    return null;
  }

  /**
   * Offers to enable the plugins the archive needs, if VPX 10.9 has them installed but disabled. A single table file does
   * not show which plugins it needs.
   */
  private void updateEnablePlugins() {
    int lookupId = ++pluginLookupId;
    disabledPlugins = List.of();
    pluginsBlocker = getEnablePluginsBlocker();
    if (pluginsBlocker == null) {
      pluginsBlocker = "tables.table_upload.hint_plugins_checking";
      int emulatorId = emulatorRepresentation.getId();
      List<String> required = uploaderAnalysis.getRequiredVpxPlugins();
      JFXFuture.supplyAsync(() -> client.getVpxService().getPlugins(emulatorId))
          .thenAcceptLater(plugins -> {
            if (lookupId != pluginLookupId) {
              return;
            }
            if (plugins == null || !plugins.isIniCreated()) {
              pluginsBlocker = "tables.table_upload.hint_plugins_unknown";
            }
            else {
              disabledPlugins = plugins.findDisabledPlugins(required);
              pluginsBlocker = disabledPlugins.isEmpty() ? "tables.table_upload.hint_plugins_none" : null;
            }
            updateOptions();
          })
          .onErrorLater(e -> {
            LOG.warn("Failed to read the VPX plugins: {}", e.getMessage(), e);
            if (lookupId == pluginLookupId) {
              pluginsBlocker = "tables.table_upload.hint_plugins_unknown";
              updateOptions();
            }
          });
    }
    updateOptions();
  }

  /**
   * @return message key of the reason why no plugins can be enabled, null if the ones of the emulator have to be checked
   */
  @Nullable
  private String getEnablePluginsBlocker() {
    if (!selectionReady) {
      return NO_FILE;
    }
    if (emulatorRepresentation == null || !emulatorRepresentation.isVpxEmulator() || !emulatorRepresentation.isVpx109Emulator()) {
      return "tables.table_upload.hint_plugins_version";
    }
    if (!isArchiveSelected()) {
      return "tables.table_upload.hint_plugins_archive";
    }
    return uploaderAnalysis.getRequiredVpxPlugins().isEmpty() ? "tables.table_upload.hint_plugins_none" : null;
  }

  private void updateAnalysis() {
    updateEnablePlugins();

    assetsBox.getChildren().clear();
    int exclusions = 0;
    if (selectionReady && isArchiveSelected()) {
      exclusions = uploaderAnalysis.getExclusions().size();
      addAssetPill(AssetType.DIRECTB2S, "backglass", null);
      addAssetPill(AssetType.ROM, "rom", uploaderAnalysis::getRomFromArchive);
      addAssetPill(AssetType.PUP_PACK, "pup_pack", uploaderAnalysis::getRomFromPupPack);
      addAssetPill(AssetType.ALT_COLOR, "alt_color", null);
      addAssetPill(AssetType.ALT_SOUND, "alt_sound", null);
      addAssetPill(AssetType.DMD_PACK, "dmd_pack", uploaderAnalysis::getDMDPath);
      addAssetPill(AssetType.MUSIC, "music_pack", null);
      addAssetPill(AssetType.FRONTEND_MEDIA, "media_pack_for_popper_screens", null);
      addAssetPill(AssetType.INI, "ini_file", () -> uploaderAnalysis.getFileNameForAssetType(AssetType.INI));
      addAssetPill(AssetType.VBS, "vbs_file", null);
      addAssetPill(AssetType.NIX, "nix_file", null);
      addAssetPill(AssetType.SCV, "scv_file", null);
      addAssetPill(AssetType.POV, "pov_file", null);
      addAssetPill(AssetType.RES, "res_file", () -> uploaderAnalysis.getFileNameForAssetType(AssetType.RES));
      addAssetPill(AssetType.CFG, "cfg_file", () -> uploaderAnalysis.getFileNameForAssetType(AssetType.CFG));
      addAssetPill(AssetType.NV, "nv_file", () -> uploaderAnalysis.getFileNameForAssetType(AssetType.NV));
    }

    boolean empty = assetsBox.getChildren().isEmpty();
    assetsBox.setVisible(!empty);
    noAssetsLabel.setVisible(empty);
    noAssetsLabel.setText(getNothingFoundText("tables.table_upload.no_assets_in_archive"));

    // keep the filter button reachable if all assets have been excluded
    assetFilterBtn.setDisable(empty && exclusions == 0);
    assetFilterBtn.getStyleClass().remove("sm-danger-button");
    assetFilterBtn.setText(Messages.get("tables.table_upload.filter"));
    if (exclusions > 0) {
      assetFilterBtn.getStyleClass().add("sm-danger-button");
      assetFilterBtn.setText(Messages.get("tables.table_upload.filter_excluded", exclusions));
    }
  }

  /**
   * @param name the name of the file, ROM, … shown as tooltip
   */
  private void addAssetPill(@NonNull AssetType assetType, @NonNull String key, @Nullable Supplier<String> name) {
    if (uploaderAnalysis.validateAssetTypeInArchive(assetType) != null) {
      return;
    }
    String text = pillText(Messages.get("tables.table_upload." + key));
    Label pill = new Label(FrontendUtil.replaceName(text, client.getFrontendService().getFrontendCached()));
    pill.getStyleClass().addAll("sm-pill", "sm-pill-unknown");
    String tooltip = name != null ? name.get() : null;
    if (!StringUtils.isEmpty(tooltip)) {
      pill.setTooltip(new Tooltip(tooltip));
    }
    assetsBox.getChildren().add(pill);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    for (Node node : List.of(subfolderHint, renameFolderHint, keepSettingsHint, importMediasBox, assetsBox, noAssetsLabel, assetsSpacer,
        readmeLabel, readmeBtn, vpsMatchLabel, vpsSearchField, vpsSpacer, vpsBadge, selectedTableCaption)) {
      node.managedProperty().bind(node.visibleProperty());
    }
    assetsSpacer.visibleProperty().bind(noAssetsLabel.visibleProperty());
    vpsSpacer.visibleProperty().bind(vpsSearchField.visibleProperty().not());
    // a FlowPane reports its height for prefWrapLength, so wrap at the real width (otherwise the row gets too tall)
    assetsBox.widthProperty().addListener((obs, o, n) -> {
      if (n.doubleValue() > 0) {
        assetsBox.setPrefWrapLength(n.doubleValue());
      }
    });
    uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);

    root.setOnDragOver(new FileSelectorDragEventHandler(root, "vpx", "vpt", PackageUtil.ARCHIVE_ZIP, PackageUtil.ARCHIVE_RAR, PackageUtil.ARCHIVE_7Z));
    root.setOnDragDropped(new FileSelectorDropEventHandler(fileNameField, file -> {
      selection = file;
      setSelection(true);
    }));

    serverSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    Frontend frontend = client.getFrontendService().getFrontendCached();

    // only a button that can be used is highlighted, without a file this is "Choose file…"
    this.uploadBtn.disabledProperty().addListener((obs, o, disabled) -> {
      uploadBtn.getStyleClass().removeAll("submit-button", "default-button");
      uploadBtn.getStyleClass().add(disabled ? "default-button" : "submit-button");
    });
    this.selection = null;
    this.uploadBtn.setDisable(true);
    this.fileNameField.textProperty().addListener((observableValue, s, t1) -> uploadBtn.setDisable(StringUtils.isEmpty(t1)));

    List<GameEmulatorRepresentation> gameEmulators = Studio.client.getEmulatorService().getValidatedGameEmulators().stream().filter(e -> e.isFpEmulator() || e.isVpxEmulator()).collect(Collectors.toList());
    emulatorRepresentation = gameEmulators.stream()
        .filter(e -> e.isVpxEmulator() && e.getId() == uiSettings.getDefaultUploadVpxEmulatorId())
        .findFirst()
        .orElse(gameEmulators.getFirst());
    ObservableList<GameEmulatorRepresentation> emulators = FXCollections.observableList(gameEmulators);
    emulatorCombo.setItems(emulators);
    emulatorCombo.setValue(emulatorRepresentation);
    emulatorCombo.valueProperty().addListener((observableValue, gameEmulatorRepresentation, t1) -> {
      emulatorRepresentation = t1;
      refreshSubfolderOptions(t1 != null && t1.isVpxEmulator() && selectionReady);
      if (this.game != null) {
        boolean sameEmulator = t1.getId() == game.getEmulatorId();
        uploadAndImportRadio.setSelected(true);
        setTableOptionsEnabled(sameEmulator);
      }
      existingSubfolder = null;
      loadTableFolders();
      updateVpsMatch();
      updateEnablePlugins();

      EmulatorType emulatorType = emulatorRepresentation.getType();
      this.uploadBtn.setDisable(!selectionReady || !emulatorType.equals(this.uploaderAnalysis.getEmulatorType()));
    });

    ToggleGroup toggleGroup = new ToggleGroup();
    uploadAndImportRadio.setToggleGroup(toggleGroup);
    uploadAndCloneRadio.setToggleGroup(toggleGroup);
    uploadAndReplaceRadio.setToggleGroup(toggleGroup);

    FrontendUtil.replaceName(uploadAndImportDescription, frontend);
    FrontendUtil.replaceName(uploadAndReplaceDescription, frontend);
    FrontendUtil.replaceName(uploadAndCloneDescription, frontend);

    onOptionChange(keepNamesCheckbox, selected -> {
      serverSettings.setVpxKeepFileNames(selected);
      client.getPreferenceService().setJsonPreference(serverSettings);
      updateTargetPath();
    });
    onOptionChange(keepDisplayNamesCheckbox, selected -> {
      serverSettings.setVpxKeepDisplayNames(selected);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });
    onOptionChange(renameFolderCheckbox, selected -> {
      LocalUISettings.saveProperty(RENAME_FOLDER, String.valueOf(selected));
      updateTargetPath();
    });
    onOptionChange(keepSettingsCheckbox, selected -> LocalUISettings.saveProperty(KEEP_SETTINGS, String.valueOf(selected)));
    onOptionChange(backupTableOnOverwriteCheckbox, selected -> {
      serverSettings.setBackupTableOnOverwrite(selected);
      client.getPreferenceService().setJsonPreference(serverSettings);
      updateSummary();
    });
    for (CheckBox checkBox : List.of(autofillCheckbox, autofillReplaceCheckbox)) {
      onOptionChange(checkBox, selected -> {
        LocalUISettings.saveProperty(AUTO_MATCH, String.valueOf(selected));
        updateOptions();
        updateVpsMatch();
      });
    }

    // the whole option card selects its radio button
    uploadImportBox.setOnMouseClicked(e -> selectOption(uploadAndImportRadio));
    uploadReplaceBox.setOnMouseClicked(e -> selectOption(uploadAndReplaceRadio));
    uploadCloneBox.setOnMouseClicked(e -> selectOption(uploadAndCloneRadio));

    importMediasBox.setVisible(!Features.IS_STANDALONE);
    importMediasCheckbox.setText(Messages.get("tables.table_upload.import_medias", frontend.getName()));
    onOptionChange(importMediasCheckbox, selected -> LocalUISettings.saveProperty(IMPORT_MEDIAS, String.valueOf(selected)));

    // only for this upload, the default is changed in the server settings
    copySharedRomFiles = serverSettings.isCopySharedRomFiles();
    onOptionChange(copySharedRomFilesCheckbox, selected -> copySharedRomFiles = selected);

    onOptionChange(enablePluginsCheckbox, selected -> LocalUISettings.saveProperty(ENABLE_PLUGINS, String.valueOf(selected)));

    useSubfolder = isSubfolderPreferred();
    onOptionChange(subfolderCheckbox, selected -> {
      useSubfolder = selected;
      saveSubfolderPreference(selected);
      updateOptions();
    });
    // a single folder: characters Windows does not allow in a folder name are dropped while typing
    subfolderText.setTextFormatter(new TextFormatter<String>(change -> {
      if (StringUtils.isNotEmpty(change.getText())) {
        change.setText(INVALID_FOLDER_CHARS.matcher(change.getText()).replaceAll(""));
      }
      return change;
    }));
    subfolderText.textProperty().addListener((obs, o, n) -> updateTargetPath());
    vpsSearchField.setVisible(false);
    vpsVersionCombo.setCellFactory(c -> new UploadVersionCell(vpsVersionCombo));
    vpsVersionCombo.setButtonCell(new UploadVersionCell());
    vpsVersionCombo.setVisibleRowCount(5);
    vpsVersionCombo.valueProperty().addListener((obs, o, version) -> {
      if (!updatingVpsVersions) {
        selectedVpsVersion = version == AUTO_VERSION ? null : version;
        updateVpsBadge();
      }
    });
    // the dialog would be closed otherwise
    vpsSearchField.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
      if (e.getCode() == KeyCode.ESCAPE) {
        e.consume();
        setVpsSearchVisible(false);
      }
    });
    vpsSearchField.focusedProperty().addListener((obs, o, focused) -> {
      if (!focused) {
        // later: a click on an entry of the suggestions must be handled first
        Platform.runLater(() -> {
          if (!vpsSearchField.isFocused()) {
            setVpsSearchVisible(false);
          }
        });
      }
    });

    subfolderSuggestionsBtn.setOnShowing(e -> buildSubfolderSuggestions());
    loadTableFolders();

    uploadAndCloneRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          uploadCloneBox.getStyleClass().add("sm-option-card-selected");
          uploadType = UploadType.uploadAndClone;
          uiSettings.setDefaultUploadMode(UploadType.uploadAndClone.name());
          updateSummary();
          updateVpsMatch();
        }
        else {
          uploadCloneBox.getStyleClass().remove("sm-option-card-selected");
        }
      }
    });

    uploadAndReplaceRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          uploadReplaceBox.getStyleClass().add("sm-option-card-selected");
          uploadType = UploadType.uploadAndReplace;
          uiSettings.setDefaultUploadMode(UploadType.uploadAndReplace.name());
          updateSummary();
          updateVpsMatch();
        }
        else {
          uploadReplaceBox.getStyleClass().remove("sm-option-card-selected");
        }
      }
    });

    uploadAndImportRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          uploadImportBox.getStyleClass().add("sm-option-card-selected");
          uploadType = UploadType.uploadAndImport;
          uiSettings.setDefaultUploadMode(UploadType.uploadAndImport.name());
          updateSummary();
          updateVpsMatch();
        }
        else {
          uploadImportBox.getStyleClass().remove("sm-option-card-selected");
        }
      }
    });

    uploadImportBox.getStyleClass().add("sm-option-card-selected");
    setSelectionReady(false);
  }

  public void setGame(@NonNull Stage stage, @Nullable GameRepresentation game, @Nullable UploadType uploadType, UploaderAnalysis analysis, @Nullable Runnable finalizer) {
    this.stage = stage;
    this.finalizer = finalizer;
    this.uploaderAnalysis = analysis;

    if (!StringUtils.isEmpty(uiSettings.getDefaultUploadMode()) && uploadType == null) {
      uploadType = UploadType.valueOf(uiSettings.getDefaultUploadMode());
    }

    if (game == null) {
      uploadType = UploadType.uploadAndImport;
    }

    this.game = game;

    if (game != null) {
      this.selectedTableLabel.setText(game.getGameDisplayName());

      GameEmulatorRepresentation gameEmulator = Studio.client.getEmulatorService().getGameEmulator(game.getEmulatorId());
      emulatorCombo.setValue(gameEmulator);
      loadPerTableGame(game);
      loadRenameFolderSupported(game);
    }
    else {
      selectOverviewEmulator();
      this.selectedTableCaption.setVisible(false);
      this.selectedTableLabel.setText(Messages.get("tables.table_upload.no_table_selected"));
      setTableOptionsEnabled(false);
    }

    switch (uploadType) {
      case uploadAndClone: {
        this.uploadAndCloneRadio.setSelected(true);
        break;
      }
      case uploadAndImport: {
        this.uploadAndImportRadio.setSelected(true);
        break;
      }
      case uploadAndReplace: {
        this.uploadAndReplaceRadio.setSelected(true);
        break;
      }
    }

    if (this.uploaderAnalysis != null) {
      this.selection = uploaderAnalysis.getFile();
      setSelection(false);
    }
    updateSummary();
  }

  private void selectOption(RadioButton radio) {
    if (!radio.isDisabled()) {
      radio.setSelected(true);
    }
  }

  /**
   * "Replace" and "Clone" need a selected table of the same emulator, the whole card is disabled otherwise.
   */
  private void setTableOptionsEnabled(boolean enabled) {
    uploadReplaceBox.setDisable(!enabled);
    uploadCloneBox.setDisable(!enabled);
    uploadAndReplaceRadio.setDisable(!enabled);
    uploadAndCloneRadio.setDisable(!enabled);
  }

  /**
   * The asset texts are shared with list views ("- ROM"), the pills show them without the list dash.
   */
  private static String pillText(String listEntry) {
    return StringUtils.removeStart(listEntry, "- ");
  }

  @Nullable
  private String getUploadTableFileName() {
    if (!selectionReady || selection == null) {
      return null;
    }
    return isArchiveSelected() ? uploaderAnalysis.getTableFileName(selection.getName()) : selection.getName();
  }

  @Nullable
  private String getUploadTableName() {
    String tableFile = getUploadTableFileName();
    return tableFile != null ? FilenameUtils.getBaseName(tableFile) : null;
  }

  /**
   * Replaces the VPS match by a search field to select another entry.
   */
  @FXML
  private void onVpsEdit() {
    if (vpsAutoComplete == null) {
      vpsAutoComplete = new AutoCompleteTextField(vpsSearchField, this::onVpsTableSelected, new VpsTableAutoCompleteMatcher(client.getVpsService().getTables()));
    }
    vpsAutoComplete.setText(vpsMatchTable != null ? vpsMatchTable.getDisplayName() : "");
    setVpsSearchVisible(true);
    vpsSearchField.requestFocus();
    vpsSearchField.selectAll();
  }

  private void onVpsTableSelected(@Nullable String vpsTableId) {
    VpsTable vpsTable = client.getVpsService().getTableById(vpsTableId);
    setVpsSearchVisible(false);
    if (vpsTable != null) {
      selectedVpsTable = vpsTable;
      selectedVpsVersion = null;
      updateVpsMatch();
    }
  }

  private void setVpsSearchVisible(boolean visible) {
    vpsSearchField.setVisible(visible);
    vpsMatchLabel.setVisible(!visible);
    updateVpsEditBtn();
    updateVpsBadge();
  }

  /**
   * Only the entry of a new table can be selected, a replaced or cloned one keeps the entry of the existing table.
   */
  private void updateVpsEditBtn() {
    vpsEditBtn.setDisable(vpsSearchField.isVisible() || !selectionReady || isExistingTableUpload() || !isAutoMatch());
  }

  private void showVpsMatch(@NonNull VpsTable vpsTable) {
    vpsMatchTable = vpsTable;
    vpsMatchLabel.setText(vpsTable.getDisplayName());
    vpsMatchLabel.getStyleClass().remove("sm-hint");
    vpsMatchLabel.getStyleClass().addAll("sm-text", "sm-version-ok");
    updateDefaultSubfolderName();
    // the new folder name of a replaced table may be the VPS name
    updateTargetPath();
    if (isExistingTableUpload()) {
      VpsTableVersion version = isAutoMatch() ? AUTO_VERSION : KEPT_VERSION;
      showVpsVersions(List.of(version), version);
    }
    else {
      showVpsVersions(vpsTable);
    }
    updateVpsBadge();
  }

  /**
   * Offers the versions of the VPS entry for the emulator. A version selected before is kept if the entry has it.
   * A single version is preselected, there is nothing to match then. It does not count as selection of the user
   * ({@link #selectedVpsVersion}), as this would also confirm a VPS entry that is only guessed.
   */
  private void showVpsVersions(@NonNull VpsTable vpsTable) {
    String[] formats = emulatorRepresentation != null ? emulatorRepresentation.getVpsEmulatorFeatures() : null;
    List<VpsTableVersion> versions = new ArrayList<>();
    if (vpsTable.getTableFiles() != null) {
      versions.addAll(formats != null ? vpsTable.getTableFilesForFormat(formats) : vpsTable.getTableFiles());
    }
    if (selectedVpsVersion != null && !versions.contains(selectedVpsVersion)) {
      selectedVpsVersion = null;
    }
    if (versions.isEmpty()) {
      showVpsVersions(List.of(NO_VERSION), NO_VERSION);
      return;
    }
    if (versions.size() == 1) {
      showVpsVersions(versions, versions.getFirst());
      return;
    }
    versions.addFirst(AUTO_VERSION);
    showVpsVersions(versions, selectedVpsVersion != null ? selectedVpsVersion : AUTO_VERSION);
  }

  /**
   * @return the id of the version selected by the user or preselected as the only one, null if the server should match it
   */
  @Nullable
  private String getShownVpsVersionId() {
    VpsTableVersion version = vpsVersionCombo.getValue();
    return version == null || version == AUTO_VERSION || version == NO_VERSION || version == KEPT_VERSION ? null : version.getId();
  }

  /**
   * The combo box is disabled if there is only a placeholder to show.
   */
  private void showVpsVersions(@NonNull List<VpsTableVersion> versions, @NonNull VpsTableVersion selected) {
    updatingVpsVersions = true;
    try {
      // copied: the combo box looks up null, which the lists of List.of() do not allow
      vpsVersionCombo.setItems(FXCollections.observableArrayList(versions));
      vpsVersionCombo.setValue(selected);
    }
    finally {
      updatingVpsVersions = false;
    }
    vpsVersionCombo.setDisable(selected == NO_VERSION || isExistingTableUpload());
  }

  private static VpsTableVersion createPlaceholderVersion(@NonNull String id) {
    VpsTableVersion version = new VpsTableVersion();
    version.setId(id);
    return version;
  }

  private boolean isExistingTableUpload() {
    return game != null && (uploadType == UploadType.uploadAndReplace || uploadType == UploadType.uploadAndClone);
  }

  /**
   * "Guessed" for the entry of a new table unless the user has selected it. The one of an existing table is only "Kept"
   * without auto-match, otherwise the server matches the table again and may change it.
   */
  private void updateVpsBadge() {
    boolean existingTable = isExistingTableUpload();
    boolean kept = existingTable && !isAutoMatch();
    String key = kept ? "tables.table_upload.vps_match_kept"
        : existingTable ? "tables.table_upload.vps_match_current" : "tables.table_upload.vps_match_guessed";
    vpsBadge.setText(Messages.get(key));
    Tooltip tooltip = null;
    if (!kept) {
      tooltip = new Tooltip(Messages.get(key + "_tooltip"));
      tooltip.setWrapText(true);
      tooltip.setMaxWidth(360);
    }
    vpsBadge.setTooltip(tooltip);
    vpsBadge.setVisible(vpsMatchTable != null && !vpsSearchField.isVisible() && (existingTable || (selectedVpsTable == null && selectedVpsVersion == null)));
  }

  /**
   * Shows the VPS entry the uploaded table will most likely be matched with by the auto-fill. A replaced or cloned
   * table keeps the VPS mapping of the existing table (the server confirms it if it still fits), so that one is shown
   * instead of a guess.
   */
  private void updateVpsMatch() {
    int lookupId = ++vpsLookupId;
    vpsMatchTable = null;
    vpsMatchLabel.getStyleClass().removeAll("sm-hint", "sm-text", "sm-version-ok");
    vpsMatchLabel.getStyleClass().add("sm-hint");

    boolean existingTable = isExistingTableUpload();
    showVpsVersions(List.of(NO_VERSION), NO_VERSION);

    // the name of the previous match does not apply anymore
    updateDefaultSubfolderName();

    String tableName = getUploadTableName();
    setVpsSearchVisible(false);
    if (tableName == null) {
      vpsMatchLabel.setText("–");
      return;
    }
    if (existingTable) {
      showOriginalVpsMapping(lookupId);
      return;
    }
    if (!isAutoMatch()) {
      vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_disabled"));
      return;
    }
    if (selectedVpsTable != null) {
      showVpsMatch(selectedVpsTable);
      return;
    }

    vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_searching"));
    String[] formats = emulatorRepresentation != null ? emulatorRepresentation.getVpsEmulatorFeatures() : null;
    JFXFuture.supplyAsync(() -> {
          List<VpsTable> tables = client.getVpsService().getTables();
          return new TableMatcher(null).findClosest(formats, tableName, null, null, null, 0, tables);
        })
        .thenAcceptLater(vpsTable -> {
          if (lookupId != vpsLookupId) {
            return;
          }
          if (vpsTable == null) {
            vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_none"));
            return;
          }
          showVpsMatch(vpsTable);
        })
        .onErrorLater(e -> {
          LOG.warn("VPS lookup for upload failed: {}", e.getMessage(), e);
          if (lookupId == vpsLookupId) {
            vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_none"));
          }
        });
  }

  private void showOriginalVpsMapping(int lookupId) {
    String extTableId = game.getExtTableId();
    if (StringUtils.isEmpty(extTableId)) {
      vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_unmapped"));
      return;
    }
    vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_searching"));
    JFXFuture.supplyAsync(() -> client.getVpsService().getTableById(extTableId))
        .thenAcceptLater(vpsTable -> {
          if (lookupId != vpsLookupId) {
            return;
          }
          if (vpsTable == null) {
            vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_unmapped"));
            return;
          }
          showVpsMatch(vpsTable);
        })
        .onErrorLater(e -> {
          LOG.warn("VPS lookup of the existing table failed: {}", e.getMessage(), e);
          if (lookupId == vpsLookupId) {
            vpsMatchLabel.setText(Messages.get("tables.table_upload.vps_match_unmapped"));
          }
        });
  }

  /**
   * Upload button text and the one line summary in the footer, both follow the selected option.
   */
  private void updateSummary() {
    String tableName = getUploadTableName();
    String gameName = game != null ? game.getGameDisplayName() : "";
    switch (uploadType) {
      case uploadAndReplace: {
        uploadBtn.setText(Messages.get("tables.table_upload.upload_and_replace"));
        if (tableName != null) {
          String key = serverSettings.isBackupTableOnOverwrite() ? "tables.table_upload.summary_replace_backup" : "tables.table_upload.summary_replace";
          summaryLabel.setText(Messages.get(key, gameName, tableName));
        }
        break;
      }
      case uploadAndClone: {
        uploadBtn.setText(Messages.get("tables.table_upload.upload_and_clone_short"));
        if (tableName != null) {
          summaryLabel.setText(Messages.get("tables.table_upload.summary_clone", gameName, tableName));
        }
        break;
      }
      default: {
        uploadBtn.setText(Messages.get("tables.table_upload.upload_and_add"));
        if (tableName != null) {
          summaryLabel.setText(Messages.get("tables.table_upload.summary_add", tableName));
        }
      }
    }
    if (tableName == null) {
      summaryLabel.setText(Messages.get("tables.table_upload.summary_empty"));
    }
    updateOptions();
  }

  @Override
  public void onDialogCancel() {
  }

  public Optional<UploadDescriptor> uploadFinished() {
    return result;
  }

  private static class UploadVersionCell extends VpsTableVersionCell {
    private UploadVersionCell() {
    }

    private UploadVersionCell(ComboBox<?> popupOwner) {
      super(popupOwner);
    }

    @Override
    protected void updateItem(VpsTableVersion item, boolean empty) {
      super.updateItem(item, empty);
      if (item == AUTO_VERSION && !empty) {
        setGraphic(null);
        setText(Messages.get("tables.table_upload.vps_version_auto"));
      }
      else if (item == KEPT_VERSION && !empty) {
        setGraphic(null);
        setText(Messages.get("tables.table_upload.vps_version_kept"));
      }
      else if (item == NO_VERSION && !empty) {
        setGraphic(null);
        setText("–");
      }
    }
  }
}
