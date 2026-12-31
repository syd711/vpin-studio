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
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.UploadFinalizer;
import de.mephisto.vpin.ui.tables.TableDialogs;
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
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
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
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableUploadController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final double MAX_DIALOG_HEIGHT = 720;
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
  private CheckBox autofillCheckbox;

  @FXML
  private CheckBox subfolderCheckbox;

  @FXML
  private Label subfolderHint;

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
  private VBox copySharedRomFilesBox;

  @FXML
  private CheckBox copySharedRomFilesCheckbox;

  /**
   * True if the selected table keeps its ROM, NVRAM, ... next to it, a table without them is not changed when it is replaced.
   */
  private boolean perTableGame = false;

  /**
   * True if the selected VPX table is the only one in its folder. A folder shared with other tables is not renamed after one of them.
   */
  private boolean renameFolderSupported = false;

  @FXML
  private VBox enablePluginsBox;

  @FXML
  private CheckBox enablePluginsCheckbox;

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
  private static final String AUTO_MATCH = "tableUploadAutoMatch";

  /**
   * Whether the folder of a replaced table is renamed too, false if not set.
   */
  private static final String RENAME_FOLDER = "tableUploadRenameFolder";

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

  private ServerSettings serverSettings;

  @FXML
  private Button uploadBtn;

  @FXML
  private Button fileBtn;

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
  private Label assetPupPackLabel;
  @FXML
  private Label assetAltSoundLabel;
  @FXML
  private Label assetAltColorLabel;
  @FXML
  private Label assetMediaLabel;
  @FXML
  private Label assetMusicLabel;
  @FXML
  private Label assetBackglassLabel;
  @FXML
  private Label assetRomLabel;
  @FXML
  private Label assetPovLabel;
  @FXML
  private Label assetIniLabel;
  @FXML
  private Label assetVbsLabel;
  @FXML
  private Label assetNixLabel;
  @FXML
  private Label assetScvLabel;
  @FXML
  private Label assetResLabel;
  @FXML
  private Label assetCfgLabel;
  @FXML
  private Label assetNvRamLabel;
  @FXML
  private Label assetDmdLabel;

  @FXML
  private HBox assetsView;

  @FXML
  private FlowPane assetsBox;

  @FXML
  private ScrollPane contentScroll;

  @FXML
  private VBox contentBox;


  @FXML
  private Label tableNameLabel;

  @FXML
  private Label vpsMatchLabel;

  @FXML
  private FontIcon vpsMatchIcon;

  @FXML
  private Label vpsGuessedBadge;

  @FXML
  private Button vpsEditBtn;

  @FXML
  private ComboBox<VpsTableVersion> vpsVersionCombo;

  @FXML
  private TextField vpsSearchField;

  @FXML
  private Label replaceTargetLabel;

  @FXML
  private Label cloneTargetLabel;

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
  /**
   * Set once the dialog has a size of its own (restored from the last session or resized by the user): from then on
   * the height no longer follows the content.
   */
  private boolean userSized = false;
  /**
   * True while the dialog sizes itself, so these height changes are not taken as a user resize.
   */
  private boolean autoSizing = false;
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
      boolean autoFill = this.autofillCheckbox.isSelected();
      boolean vpsSubfolder = isVpsSubfolderName(subFolder);
      String vpsTableId = getVpsTableIdToLink(useSubFolder && vpsSubfolder);
      String vpsVersionId = vpsTableId != null && selectedVpsVersion != null ? selectedVpsVersion.getId() : null;
      int gameId = getGameId();
      Boolean copySharedRomFiles = copySharedRomFilesBox.isVisible() ? copySharedRomFilesCheckbox.isSelected() : null;
      List<String> enablePlugins = enablePluginsBox.isVisible() && enablePluginsCheckbox.isSelected() ? disabledPlugins : List.of();
      String newFolderName = getNewFolderName();

      uploadBtn.setDisable(true);
      Platform.runLater(() -> {
        onCancelClick(event);
      });

      result = UniversalUploadUtil.upload(selection, gameId, uploadType, emulatorRepresentation.getId());
      if (result.isPresent()) {
        UploadDescriptor uploadDescriptor = result.get();
        uploadDescriptor.setSubfolderName(subFolder);
        uploadDescriptor.setFolderBasedImport(useSubFolder);
        uploadDescriptor.setUniqueSubfolder(vpsSubfolder);
        uploadDescriptor.setVpsTableId(vpsTableId);
        uploadDescriptor.setVpsVersionId(vpsVersionId);
        uploadDescriptor.setAutoFill(autoFill);
        uploadDescriptor.setEnablePlugins(enablePlugins);
        uploadDescriptor.setCopySharedRomFiles(copySharedRomFiles);
        uploadDescriptor.setImportMedias(!importMediasBox.isVisible() || importMediasCheckbox.isSelected());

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
    this.readmeLabel.setText("–");
    this.readmeLabel.setVisible(true);
    this.readmeBtn.setVisible(false);
    this.tableNameLabel.setText("–");
    updateVpsMatch();
    updateSummary();

    subfolderSupported = false;
    updateSubfolderControls();
    uploadBtn.setDisable(true);
    this.assetsView.setVisible(false);
    this.importMediasBox.setVisible(false);
    updateEnablePlugins();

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
            refreshSubfolderOptions(analyzeVpx == null);

            uploadBtn.setDisable(false);
            // If the analysis failed.
            if (analyzeVpx != null && analyzeVpt != null && _analyzeFpt != null) {
              uploadBtn.setDisable(true);
              WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.no_table_file_found_in_this_archive"));
              this.selection = null;

              this.fileNameField.setText("");
              this.subfolderText.setText("");
              this.uploaderAnalysis.reset();
            }
            else {
              String readmeText = uploaderAnalysis.getReadMeText();
              this.readmeLabel.setText(Messages.get("tables.table_upload.no_readme_in_archive"));
              if (!StringUtils.isEmpty(readmeText)) {
                this.readmeBtn.setUserData(readmeText);
                this.readmeBtn.setVisible(true);
                this.readmeLabel.setVisible(false);
              }

              tableNameLabel.setText(uploaderAnalysis.getTableFileName(null));

              this.fileNameField.setText(this.selection.getAbsolutePath());
              resetSubfolderName();
            }

            updateAnalysis();
            updateVpsMatch();
            updateSummary();
            this.fileBtn.setDisable(false);
            this.cancelBtn.setDisable(false);

            return;
          }

          this.fileNameField.setText("");
          this.subfolderText.setText("");

          this.fileNameField.setDisable(false);
          this.fileBtn.setDisable(false);
          this.cancelBtn.setDisable(false);
          this.uploadBtn.setDisable(true);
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
        this.tableNameLabel.setText(this.selection.getName());
        resetSubfolderName();
        this.uploadBtn.setDisable(false);
        updateAnalysis();
        updateVpsMatch();
        updateSummary();
      }
    }
    else {
      this.fileNameField.setText("");
    }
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
    subfolderCheckbox.setSelected((enabled && isSubfolderRequired()) || isSubfolderPreferred());
    updateSubfolderControls();
  }

  /**
   * A replaced table stays where the existing one is, so the subfolder options only apply when adding or cloning.
   */
  private void updateSubfolderControls() {
    boolean applies = subfolderSupported && uploadType != UploadType.uploadAndReplace;
    subfolderCheckbox.setDisable(!applies || isSubfolderRequired());
    boolean editable = applies && subfolderCheckbox.isSelected();
    subfolderText.setDisable(!editable);
    subfolderSuggestionsBtn.setDisable(!editable);
    boolean sharedFolders = applies && uploadType == UploadType.uploadAndImport && isPerTableEmulator() && !subfolderCheckbox.isSelected();
    subfolderHint.setText(Messages.get(sharedFolders ? "tables.table_upload.subfolder_shared_hint" : "tables.table_upload.subfolder_description"));
    copySharedRomFilesBox.setVisible(isCopySharedRomFilesSupported());
    renameFolderCheckbox.setVisible(renameFolderSupported);
    updateTargetPath();
  }

  /**
   * Only for tables with files of their own on an emulator that has a shared VPinMAME folder too. Clones always get copies.
   */
  private boolean isCopySharedRomFilesSupported() {
    if (selection == null || !subfolderSupported || !isPerTableEmulator() || emulatorRepresentation.isPerTableFileStructure()) {
      return false;
    }
    return switch (uploadType) {
      case uploadAndImport -> subfolderCheckbox.isSelected();
      case uploadAndReplace -> perTableGame;
      default -> false;
    };
  }

  private void loadPerTableGame(@NonNull GameRepresentation game) {
    JFXFuture.supplyAsync(() -> client.getGameService().getUploadTargets(game.getId()))
        .thenAcceptLater(targets -> {
          perTableGame = targets != null && targets.getTableFolder() != null && targets.getRomFolder() != null
              && StringUtils.startsWithAny(targets.getRomFolder(), targets.getTableFolder() + "\\", targets.getTableFolder() + "/");
          updateSubfolderControls();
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
          updateSubfolderControls();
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
    if (tableName == null || game == null || uploadType != UploadType.uploadAndReplace || !renameFolderSupported || !renameFolderCheckbox.isSelected()) {
      return null;
    }
    String name = FileUtils.toFolderName(getDefaultFolderName(tableName));
    return name.isEmpty() || name.equals(TableDataController.getTableFolderName(game.getGameFileName())) ? null : name;
  }

  /**
   * Drops a name entered for the previous selection.
   */
  private void resetSubfolderName() {
    defaultSubfolderName = subfolderText.getText();
    updateDefaultSubfolderName();
  }

  /**
   * Applies the default naming (see {@link ServerSettings#getSubfolderNaming()}) unless the user has entered a name. A new
   * table has no other names than the one of its file, so only the VPS name differs from it.
   */
  private void updateDefaultSubfolderName() {
    String tableName = getUploadTableName();
    if (tableName == null || !StringUtils.equals(subfolderText.getText(), defaultSubfolderName)) {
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
    if (uploadType != UploadType.uploadAndImport || !autofillCheckbox.isSelected()) {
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

  private boolean isSubfolderUsed() {
    return subfolderSupported && subfolderCheckbox.isSelected();
  }

  /**
   * Shows the full path the table file is written to, resolved like the server does in GameMediaService
   * (uploadAndImport, uploadAndReplace, uploadAndClone). An existing file or folder of that name is not checked,
   * the server picks a unique name then.
   */
  private void updateTargetPath() {
    String path = resolveTargetPath();
    targetPathLabel.setText(path != null ? path : "–");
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
        String fileName = keepNamesCheckbox.isSelected() ? FilenameUtils.getName(existing) : tableFile;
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
   * and, when cloning, the existing table.
   */
  private void buildSubfolderSuggestions() {
    List<String[]> candidates = new ArrayList<>();
    String tableFile = getUploadTableFileName();
    if (tableFile != null) {
      candidates.add(new String[]{FilenameUtils.getBaseName(tableFile), Messages.get("tables.table_upload.subfolder_source_table_file")});
    }
    if (selection != null && PackageUtil.isSupportedArchive(FilenameUtils.getExtension(selection.getName()))) {
      if (uploaderAnalysis != null) {
        candidates.add(new String[]{uploaderAnalysis.getTableFolderName(), Messages.get("tables.table_upload.subfolder_source_archive_folder")});
      }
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
      item.setOnAction(e -> {
        subfolderText.setText(name);
        subfolderText.requestFocus();
        subfolderText.end();
      });
      subfolderSuggestionsBtn.getItems().add(item);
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
   * Only offered for archives with a medias folder next to the table. Standalone mode and
   * emulators without a media folder use this folder directly.
   */
  private void updateImportMedias() {
    importMediasBox.setVisible(!Features.IS_STANDALONE && selection != null
        && emulatorRepresentation != null && !StringUtils.isBlank(emulatorRepresentation.getMediaDirectory()) && uploaderAnalysis != null
        && !uploaderAnalysis.getTableMediasFiles().isEmpty());
  }

  /**
   * Offers to enable the plugins the archive needs, if VPX 10.9 has them installed but disabled. A single table file does
   * not show which plugins it needs.
   */
  private void updateEnablePlugins() {
    int lookupId = ++pluginLookupId;
    disabledPlugins = List.of();
    enablePluginsBox.setVisible(false);
    GameEmulatorRepresentation emulator = emulatorRepresentation;
    if (selection == null || uploaderAnalysis == null || emulator == null || !emulator.isVpxEmulator() || !emulator.isVpx109Emulator()
        || !PackageUtil.isSupportedArchive(FilenameUtils.getExtension(selection.getName()))) {
      return;
    }
    List<String> required = uploaderAnalysis.getRequiredVpxPlugins();
    if (required.isEmpty()) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getVpxService().getPlugins(emulator.getId()))
        .thenAcceptLater(plugins -> {
          if (lookupId != pluginLookupId || plugins == null || !plugins.isIniCreated()) {
            return;
          }
          disabledPlugins = plugins.findDisabledPlugins(required);
          enablePluginsCheckbox.setText(Messages.get("tables.table_move_copy.enable_plugins", String.join(", ", disabledPlugins)));
          enablePluginsBox.setVisible(!disabledPlugins.isEmpty());
        })
        .onErrorLater(e -> LOG.warn("Failed to read the VPX plugins: {}", e.getMessage(), e));
  }

  private void updateAnalysis() {
    updateImportMedias();
    updateEnablePlugins();
    if (uploaderAnalysis == null) {
      assetsView.setVisible(false);
      return;
    }

    assetFilterBtn.setText(Messages.get("tables.table_upload.filter_selection"));
    assetFilterBtn.getStyleClass().remove("sm-danger-button");
    if (!uploaderAnalysis.getExclusions().isEmpty()) {
      assetFilterBtn.getStyleClass().add("sm-danger-button");
      if (uploaderAnalysis.getExclusions().size() == 1) {
        assetFilterBtn.setText(Messages.get("tables.table_upload.filter_selection_excluded_asset", uploaderAnalysis.getExclusions().size()));
      }
      else {
        assetFilterBtn.setText(Messages.get("tables.table_upload.filter_selection_excluded_assets", uploaderAnalysis.getExclusions().size()));
      }
    }

    assetPupPackLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.PUP_PACK) == null);
    assetAltSoundLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.ALT_SOUND) == null);
    assetAltColorLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.ALT_COLOR) == null);
    assetMediaLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.FRONTEND_MEDIA) == null);
    assetMusicLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.MUSIC) == null);
    assetBackglassLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.DIRECTB2S) == null);
    assetIniLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.INI) == null);
    assetVbsLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.VBS) == null);
    assetNixLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.NIX) == null);
    assetScvLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.SCV) == null);
    assetPovLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.POV) == null);
    assetResLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.RES) == null);
    assetDmdLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.DMD_PACK) == null);
    assetRomLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.ROM) == null);
    assetCfgLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.CFG) == null);
    assetNvRamLabel.setVisible(uploaderAnalysis.validateAssetTypeInArchive(AssetType.NV) == null);


    assetAltSoundLabel.setText(pillText(Messages.get("tables.table_upload.alt_sound")));
    assetAltColorLabel.setText(pillText(Messages.get("tables.table_upload.alt_color")));
    assetMediaLabel.setText(pillText(Messages.get("tables.table_upload.media_pack_for_popper_screens")));
    assetMusicLabel.setText(pillText(Messages.get("tables.table_upload.music_pack")));
    assetBackglassLabel.setText(pillText(Messages.get("tables.table_upload.backglass")));
    assetPovLabel.setText(pillText(Messages.get("tables.table_upload.pov_file")));
    assetVbsLabel.setText(pillText(Messages.get("tables.table_upload.vbs_file")));
    assetNixLabel.setText(pillText(Messages.get("tables.table_upload.nix_file")));
    assetScvLabel.setText(pillText(Messages.get("tables.table_upload.scv_file")));
    FrontendUtil.replaceName(assetMediaLabel, client.getFrontendService().getFrontendCached());

    assetCfgLabel.setText(pillText(Messages.get("tables.table_upload.cfg_file")));
    if (assetCfgLabel.isVisible()) {
      assetCfgLabel.setText(pillText(Messages.get("tables.table_upload.cfg_file_named", uploaderAnalysis.getFileNameForAssetType(AssetType.CFG))));
    }

    assetDmdLabel.setText(pillText(Messages.get("tables.table_upload.dmd_pack")));
    if (assetDmdLabel.isVisible()) {
      assetDmdLabel.setText(pillText(Messages.get("tables.table_upload.dmd_pack_named", uploaderAnalysis.getDMDPath())));
    }

    assetNvRamLabel.setText(pillText(Messages.get("tables.table_upload.nv_file")));
    if (assetNvRamLabel.isVisible()) {
      assetNvRamLabel.setText(pillText(Messages.get("tables.table_upload.nv_file_named", uploaderAnalysis.getFileNameForAssetType(AssetType.NV))));
    }

    assetPupPackLabel.setText(pillText(Messages.get("tables.table_upload.pup_pack")));
    if (assetPupPackLabel.isVisible()) {
      assetPupPackLabel.setText(pillText(Messages.get("tables.table_upload.pup_pack_named", uploaderAnalysis.getRomFromPupPack())));
    }

    assetIniLabel.setText(pillText(Messages.get("tables.table_upload.ini_file")));
    if (assetIniLabel.isVisible()) {
      assetIniLabel.setText(pillText(Messages.get("tables.table_upload.ini_file_named", uploaderAnalysis.getFileNameForAssetType(AssetType.INI))));
    }

    assetResLabel.setText(pillText(Messages.get("tables.table_upload.res_file")));
    if (assetResLabel.isVisible()) {
      assetResLabel.setText(pillText(Messages.get("tables.table_upload.res_file_named", uploaderAnalysis.getFileNameForAssetType(AssetType.RES))));
    }

    assetRomLabel.setText(pillText(Messages.get("tables.table_upload.rom")));
    if (assetRomLabel.isVisible()) {
      assetRomLabel.setText(pillText(Messages.get("tables.table_upload.rom_named", uploaderAnalysis.getRomFromArchive())));
    }

    assetsView.setVisible(assetBackglassLabel.isVisible()
        || assetAltSoundLabel.isVisible()
        || assetAltColorLabel.isVisible()
        || assetPovLabel.isVisible()
        || assetIniLabel.isVisible()
        || assetVbsLabel.isVisible()
        || assetNixLabel.isVisible()
        || assetScvLabel.isVisible()
        || assetDmdLabel.isVisible()
        || assetResLabel.isVisible()
        || assetCfgLabel.isVisible()
        || assetNvRamLabel.isVisible()
        || assetMusicLabel.isVisible()
        || assetMediaLabel.isVisible()
        || assetBackglassLabel.isVisible()
        || assetPupPackLabel.isVisible()
        || assetRomLabel.isVisible()
        // keep the filter button reachable if all assets have been excluded
        || !uploaderAnalysis.getExclusions().isEmpty());
  }

  private void updateContentHeight() {
    if (!(root instanceof Region rootRegion) || contentScroll.getHeight() <= 0) {
      return;
    }
    // everything outside the viewport: header, footer, scroll pane insets
    Insets insets = contentScroll.getInsets();
    double chrome = rootRegion.getHeight() - (contentScroll.getHeight() - insets.getTop() - insets.getBottom());
    // pixel snapping rounds the parts up, so leave a pixel
    double viewport = Math.min(contentBox.getHeight(), Math.floor(MAX_DIALOG_HEIGHT - Math.ceil(chrome)) - 1);
    if (viewport > 0 && Math.abs(contentScroll.getPrefViewportHeight() - viewport) > 0.5) {
      contentScroll.setPrefViewportHeight(viewport);
      if (stage != null && stage.isShowing() && !userSized) {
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
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    assetsView.managedProperty().bindBidirectional(assetsView.visibleProperty());
    assetsView.setVisible(false);
    // a FlowPane reports its height for prefWrapLength, so wrap at the real width (otherwise the row gets too tall)
    assetsBox.widthProperty().addListener((obs, o, n) -> {
      if (n.doubleValue() > 0) {
        assetsBox.setPrefWrapLength(n.doubleValue());
      }
    });
    // a ScrollPane measures its content without a width (wrapped labels would be cut off), so the viewport follows
    // the laid out content, capped to keep the dialog within MAX_DIALOG_HEIGHT
    contentBox.heightProperty().addListener((obs, o, n) -> updateContentHeight());
    readmeLabel.managedProperty().bindBidirectional(readmeLabel.visibleProperty());
    readmeBtn.managedProperty().bindBidirectional(readmeBtn.visibleProperty());

    readmeBtn.setVisible(false);

    uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);

    assetPupPackLabel.managedProperty().bindBidirectional(assetPupPackLabel.visibleProperty());
    assetMediaLabel.managedProperty().bindBidirectional(assetMediaLabel.visibleProperty());

    root.setOnDragOver(new FileSelectorDragEventHandler(root, "vpx", "vpt", PackageUtil.ARCHIVE_ZIP, PackageUtil.ARCHIVE_RAR, PackageUtil.ARCHIVE_7Z));
    root.setOnDragDropped(new FileSelectorDropEventHandler(fileNameField, file -> {
      selection = file;
      setSelection(true);
    }));

    serverSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    Frontend frontend = client.getFrontendService().getFrontendCached();

    tableNameLabel.setText("–");
    readmeLabel.setText("–");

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
      refreshSubfolderOptions(t1 != null && t1.isVpxEmulator() && selection != null);
      if (this.game != null) {
        boolean sameEmulator = t1.getId() == game.getEmulatorId();
        uploadAndImportRadio.setSelected(true);
        setTableOptionsEnabled(sameEmulator);
      }
      updateVpsMatch();
      updateImportMedias();
      updateEnablePlugins();

      EmulatorType emulatorType = emulatorRepresentation.getType();
      if (this.uploaderAnalysis != null) {
        this.uploadBtn.setDisable(!this.uploaderAnalysis.getEmulatorType().equals(emulatorType));
      }
      else if (selection != null) {
        UploaderAnalysis analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, selection);
        this.uploadBtn.setDisable(!analysis.getEmulatorType().equals(emulatorType));
      }
    });

    ToggleGroup toggleGroup = new ToggleGroup();
    uploadAndImportRadio.setToggleGroup(toggleGroup);
    uploadAndCloneRadio.setToggleGroup(toggleGroup);
    uploadAndReplaceRadio.setToggleGroup(toggleGroup);

    FrontendUtil.replaceName(uploadAndImportDescription, frontend);
    FrontendUtil.replaceName(uploadAndReplaceDescription, frontend);
    FrontendUtil.replaceName(uploadAndCloneDescription, frontend);

    keepNamesCheckbox.setSelected(serverSettings.isVpxKeepFileNames());
    keepNamesCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uploadAndReplaceRadio.setSelected(true);
      serverSettings.setVpxKeepFileNames(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    keepDisplayNamesCheckbox.setSelected(serverSettings.isVpxKeepDisplayNames());
    keepDisplayNamesCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uploadAndReplaceRadio.setSelected(true);
      serverSettings.setVpxKeepDisplayNames(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
    });

    renameFolderCheckbox.managedProperty().bind(renameFolderCheckbox.visibleProperty());
    renameFolderCheckbox.setVisible(false);
    renameFolderCheckbox.setSelected("true".equalsIgnoreCase(LocalUISettings.getString(RENAME_FOLDER)));
    renameFolderCheckbox.selectedProperty().addListener((obs, o, n) -> {
      uploadAndReplaceRadio.setSelected(true);
      LocalUISettings.saveProperty(RENAME_FOLDER, String.valueOf(n));
      updateTargetPath();
    });

    backupTableOnOverwriteCheckbox.setSelected(serverSettings.isBackupTableOnOverwrite());
    backupTableOnOverwriteCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uploadAndReplaceRadio.setSelected(true);
      serverSettings.setBackupTableOnOverwrite(t1);
      client.getPreferenceService().setJsonPreference(serverSettings);
      updateSummary();
    });

    autofillCheckbox.setSelected(!"false".equalsIgnoreCase(LocalUISettings.getString(AUTO_MATCH)));
    autofillCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      LocalUISettings.saveProperty(AUTO_MATCH, String.valueOf(t1));
      updateVpsMatch();
    });

    // the whole option card selects its radio button
    uploadImportBox.setOnMouseClicked(e -> selectOption(uploadAndImportRadio));
    uploadReplaceBox.setOnMouseClicked(e -> selectOption(uploadAndReplaceRadio));
    uploadCloneBox.setOnMouseClicked(e -> selectOption(uploadAndCloneRadio));

    importMediasBox.managedProperty().bind(importMediasBox.visibleProperty());
    importMediasBox.setVisible(false);
    importMediasCheckbox.setText(Messages.get("tables.table_upload.import_medias", frontend.getName()));
    importMediasHint.setText(Messages.get("tables.table_upload.import_medias_hint", frontend.getName()));
    importMediasCheckbox.setSelected(!"false".equalsIgnoreCase(LocalUISettings.getString(IMPORT_MEDIAS)));
    importMediasCheckbox.selectedProperty().addListener((obs, o, n) -> LocalUISettings.saveProperty(IMPORT_MEDIAS, String.valueOf(n)));

    copySharedRomFilesBox.managedProperty().bind(copySharedRomFilesBox.visibleProperty());
    copySharedRomFilesBox.setVisible(false);
    // only for this upload, the default is changed in the server settings
    copySharedRomFilesCheckbox.setSelected(serverSettings.isCopySharedRomFiles());

    enablePluginsBox.managedProperty().bind(enablePluginsBox.visibleProperty());
    enablePluginsBox.setVisible(false);
    enablePluginsCheckbox.setSelected(!"false".equalsIgnoreCase(LocalUISettings.getString(ENABLE_PLUGINS)));
    enablePluginsCheckbox.selectedProperty().addListener((obs, o, n) -> LocalUISettings.saveProperty(ENABLE_PLUGINS, String.valueOf(n)));

    subfolderCheckbox.setSelected(isSubfolderPreferred());
    subfolderCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      updateSubfolderControls();
      saveSubfolderPreference(t1);
    });
    // a single folder: characters Windows does not allow in a folder name are dropped while typing
    subfolderText.setTextFormatter(new TextFormatter<String>(change -> {
      if (StringUtils.isNotEmpty(change.getText())) {
        change.setText(INVALID_FOLDER_CHARS.matcher(change.getText()).replaceAll(""));
      }
      return change;
    }));
    subfolderText.textProperty().addListener((obs, o, n) -> updateTargetPath());
    vpsMatchLabel.managedProperty().bind(vpsMatchLabel.visibleProperty());
    vpsSearchField.managedProperty().bind(vpsSearchField.visibleProperty());
    vpsSearchField.setVisible(false);
    vpsEditBtn.setVisible(false);
    // stays managed when it is hidden: the facts row and the dialog would change their height otherwise
    vpsVersionCombo.setVisible(false);
    vpsVersionCombo.setCellFactory(c -> new UploadVersionCell(false));
    vpsVersionCombo.setButtonCell(new UploadVersionCell(true));
    vpsVersionCombo.valueProperty().addListener((obs, o, version) -> {
      if (!updatingVpsVersions) {
        selectedVpsVersion = version == AUTO_VERSION ? null : version;
        updateVpsGuessedBadge();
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
    keepNamesCheckbox.selectedProperty().addListener((obs, o, n) -> updateTargetPath());
    updateSubfolderControls();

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

    assetPupPackLabel.managedProperty().bindBidirectional(assetPupPackLabel.visibleProperty());
    assetMusicLabel.managedProperty().bindBidirectional(assetMusicLabel.visibleProperty());
    assetMediaLabel.managedProperty().bindBidirectional(assetMediaLabel.visibleProperty());
    assetAltColorLabel.managedProperty().bindBidirectional(assetAltColorLabel.visibleProperty());
    assetAltSoundLabel.managedProperty().bindBidirectional(assetAltSoundLabel.visibleProperty());
    assetBackglassLabel.managedProperty().bindBidirectional(assetBackglassLabel.visibleProperty());
    assetRomLabel.managedProperty().bindBidirectional(assetRomLabel.visibleProperty());
    assetDmdLabel.managedProperty().bindBidirectional(assetDmdLabel.visibleProperty());
    assetResLabel.managedProperty().bindBidirectional(assetResLabel.visibleProperty());
    assetPovLabel.managedProperty().bindBidirectional(assetPovLabel.visibleProperty());
    assetIniLabel.managedProperty().bindBidirectional(assetIniLabel.visibleProperty());
    assetVbsLabel.managedProperty().bindBidirectional(assetVbsLabel.visibleProperty());
    assetNixLabel.managedProperty().bindBidirectional(assetNixLabel.visibleProperty());
    assetScvLabel.managedProperty().bindBidirectional(assetScvLabel.visibleProperty());
    assetCfgLabel.managedProperty().bindBidirectional(assetCfgLabel.visibleProperty());
    assetNvRamLabel.managedProperty().bindBidirectional(assetNvRamLabel.visibleProperty());

    assetPupPackLabel.setVisible(false);
    assetMediaLabel.setVisible(false);
    assetMusicLabel.setVisible(false);
    assetAltSoundLabel.setVisible(false);
    assetAltColorLabel.setVisible(false);
    assetBackglassLabel.setVisible(false);
    assetResLabel.setVisible(false);
    assetRomLabel.setVisible(false);
    assetDmdLabel.setVisible(false);
    assetIniLabel.setVisible(false);
    assetVbsLabel.setVisible(false);
    assetNixLabel.setVisible(false);
    assetScvLabel.setVisible(false);
    assetPovLabel.setVisible(false);
    assetNvRamLabel.setVisible(false);
    assetCfgLabel.setVisible(false);
  }

  public void setGame(@NonNull Stage stage, @Nullable GameRepresentation game, @Nullable UploadType uploadType, UploaderAnalysis analysis, @Nullable Runnable finalizer) {
    this.stage = stage;
    this.finalizer = finalizer;
    // a size restored from the last session is kept, otherwise the height follows the content until the user resizes
    userSized = stage.getWidth() > 0 && stage.getHeight() > 0;
    stage.heightProperty().addListener((obs, o, n) -> {
      // sizeToScene may report the new height later, so a height matching the content is not a user resize either
      if (stage.isShowing() && !autoSizing && o.doubleValue() > 0 && root instanceof Region rootRegion
          && Math.abs(n.doubleValue() - rootRegion.prefHeight(rootRegion.getWidth())) > 2) {
        userSized = true;
      }
    });
    this.uploaderAnalysis = analysis;

    if (!StringUtils.isEmpty(uiSettings.getDefaultUploadMode()) && uploadType == null) {
      uploadType = UploadType.valueOf(uiSettings.getDefaultUploadMode());
    }

    if (game == null) {
      uploadType = UploadType.uploadAndImport;
    }

    this.game = game;

    if (game != null) {
      this.replaceTargetLabel.setText(game.getGameDisplayName());
      this.cloneTargetLabel.setText(game.getGameDisplayName());

      GameEmulatorRepresentation gameEmulator = Studio.client.getEmulatorService().getGameEmulator(game.getEmulatorId());
      emulatorCombo.setValue(gameEmulator);
      loadPerTableGame(game);
      loadRenameFolderSupported(game);
    }
    else {
      this.replaceTargetLabel.setText(Messages.get("tables.table_upload.no_table_selected"));
      this.cloneTargetLabel.setText(Messages.get("tables.table_upload.no_table_selected"));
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
    if (selection == null) {
      return null;
    }
    return uploaderAnalysis != null ? uploaderAnalysis.getTableFileName(selection.getName()) : selection.getName();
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
    vpsEditBtn.setDisable(visible);
  }

  private void showVpsMatch(@NonNull VpsTable vpsTable) {
    vpsMatchTable = vpsTable;
    vpsMatchLabel.setText(vpsTable.getDisplayName());
    vpsMatchLabel.getStyleClass().remove("sm-hint");
    vpsMatchLabel.getStyleClass().addAll("sm-text", "sm-version-ok");
    vpsMatchLabel.setGraphic(vpsMatchIcon);
    updateDefaultSubfolderName();
    // the new folder name of a replaced table may be the VPS name
    updateTargetPath();
    if (!isExistingTableUpload()) {
      showVpsVersions(vpsTable);
    }
  }

  /**
   * Offers the versions of the VPS entry for the emulator. A version selected before is kept if the entry has it.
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
    boolean available = !versions.isEmpty();
    versions.addFirst(AUTO_VERSION);

    updatingVpsVersions = true;
    try {
      vpsVersionCombo.setItems(FXCollections.observableList(versions));
      vpsVersionCombo.setValue(selectedVpsVersion != null ? selectedVpsVersion : AUTO_VERSION);
    }
    finally {
      updatingVpsVersions = false;
    }
    vpsVersionCombo.setVisible(available);
    updateVpsGuessedBadge();
  }

  private boolean isExistingTableUpload() {
    return game != null && (uploadType == UploadType.uploadAndReplace || uploadType == UploadType.uploadAndClone);
  }

  private void updateVpsGuessedBadge() {
    // only toggle the visibility: the pill is taller than the caption, unmanaging it would make the facts row jump
    vpsGuessedBadge.setVisible(!isExistingTableUpload() && selectedVpsTable == null && selectedVpsVersion == null);
  }

  /**
   * Shows the VPS entry the uploaded table will most likely be matched with by the auto-fill. A replaced or cloned
   * table keeps the VPS mapping of the existing table (the server confirms it if it still fits), so that one is shown
   * instead of a guess.
   */
  private void updateVpsMatch() {
    int lookupId = ++vpsLookupId;
    vpsMatchTable = null;
    vpsMatchLabel.setGraphic(null);
    vpsMatchLabel.getStyleClass().removeAll("sm-hint", "sm-text", "sm-version-ok");
    vpsMatchLabel.getStyleClass().add("sm-hint");

    boolean existingTable = isExistingTableUpload();
    vpsVersionCombo.setVisible(false);
    updateVpsGuessedBadge();

    // the name of the previous match does not apply anymore
    updateDefaultSubfolderName();

    String tableName = getUploadTableName();
    setVpsSearchVisible(false);
    vpsEditBtn.setVisible(tableName != null && !existingTable && autofillCheckbox.isSelected());
    if (tableName == null) {
      vpsMatchLabel.setText("–");
      return;
    }
    if (existingTable) {
      showOriginalVpsMapping(lookupId);
      return;
    }
    if (!autofillCheckbox.isSelected()) {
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
          String key = backupTableOnOverwriteCheckbox.isSelected() ? "tables.table_upload.summary_replace_backup" : "tables.table_upload.summary_replace";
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
      summaryLabel.setText(Messages.get("tables.table_upload.select_or_drop_a_table_or_archive_file"));
    }
    updateSubfolderControls();
  }

  @Override
  public void onDialogCancel() {
  }

  public Optional<UploadDescriptor> uploadFinished() {
    return result;
  }

  private static class UploadVersionCell extends VpsTableVersionCell {
    private UploadVersionCell(boolean compact) {
      super(compact);
    }

    @Override
    protected void updateItem(VpsTableVersion item, boolean empty) {
      super.updateItem(item, empty);
      if (item == AUTO_VERSION && !empty) {
        setGraphic(null);
        setText(Messages.get("tables.table_upload.vps_version_auto"));
      }
    }
  }
}
