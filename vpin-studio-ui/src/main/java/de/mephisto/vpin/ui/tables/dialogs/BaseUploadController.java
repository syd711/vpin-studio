package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.tables.UploadAnalysisDispatcher;
import de.mephisto.vpin.ui.util.*;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.Comparator;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public abstract class BaseUploadController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Node root;

  @FXML
  private TextField fileNameField;

  @FXML
  private Button fileBtn;

  @FXML
  private Button cancelBtn;

  @FXML
  private Button uploadBtn;

  @FXML
  protected ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private Label emulatorLabel;

  /**
   * Only in the dialogs of assets that live next to the table when the server uses the per-table layout,
   * where the table has to be selected instead of the emulator.
   */
  @FXML
  private Label tableComboLabel;

  @FXML
  private ComboBox<GameRepresentation> tableCombo;

  @FXML
  protected Label descriptionLabel;

  /**
   * Only in the dialogs of assets VPX 10.9 needs a plugin for, see {@link EnablePluginsOption}.
   */
  @FXML
  @Nullable
  private VBox pluginsBox;

  @Nullable
  private EnablePluginsOption pluginsOption;

  protected GameEmulatorRepresentation emulator;

  /**
   * The upload needs a table since the selected emulator keeps the assets next to each table.
   */
  private boolean tableRequired;

  /**
   * The emulator has a shared VPinMAME folder, but tables in their own folder keep the assets next to them (VPX 10.8.1
   * and newer), so a table can be selected.
   */
  private boolean tableOptional;

  /**
   * First entry of the table selection if no table is required: upload into the shared VPinMAME folder.
   */
  private GameRepresentation sharedFolderItem;

  /**
   * The description of the dialog for uploads into the shared folder.
   */
  private String sharedFolderDescription;

  private List<File> selection;

  protected Stage stage;

  private AssetType assetType;

  private boolean multiSelection;

  private boolean useEmulators;

  private String[] suffixes;

  protected Runnable finalizer;


  protected BaseUploadController(AssetType assetType, boolean multiSelection, boolean useEmulators, String... suffixes) {
    this.assetType = assetType;
    this.multiSelection = multiSelection;
    this.useEmulators = useEmulators;
    this.suffixes = suffixes;
  }

  protected abstract UploadProgressModel createUploadModel();

  /**
   * Upload done, the finalizer is only called if all files have been installed.
   */
  protected void onUploadDone(ProgressResultModel result) {
    if (result.isSuccess() && pluginsOption != null) {
      pluginsOption.apply();
    }
    if (result.isSuccess() && finalizer != null) {
      finalizer.run();
    }
  }

  //--------------

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  protected void onUploadClick(ActionEvent event) {
    if (selection != null && !selection.isEmpty()) {
      try {
        Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();
        stage.close();

        UploadProgressModel model = createUploadModel();
        if (model == null) {
          // ProgressModel not created, then upload is cancelled
          return;
        }

        Platform.runLater(() -> {
          ProgressResultModel result = ProgressDialog.createProgressDialog(model);
          onUploadDone(result);
        });
      }
      catch (Exception e) {
        LOG.error("Upload failed: " + e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("msg.uploading_failed", assetType.toString()), Messages.get("dialog.please_check_the_log_file_for_details_2"), Messages.get("msg.error", e.getMessage()));
      }
    }
  }

  @FXML
  private void onFileSelect(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();

    this.uploadBtn.setDisable(true);
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_asset_type", assetType.toString()));

    String[] extensions = new String[suffixes.length];
    for (int i = 0; i < suffixes.length; i++) {
      extensions[i] = "*." + suffixes[i];
    }
    fileChooser.getExtensionFilters().addAll(new FileChooser.ExtensionFilter(assetType.toString(), extensions));

    if (multiSelection) {
      this.selection = fileChooser.showOpenMultipleDialog(stage);
    }
    else {
      File file = fileChooser.showOpenDialog(stage);
      if (file != null) {
        this.selection = List.of(file);
      }
    }

    if (selection != null) {
      refreshSelection(null);
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.selection = null;

    this.uploadBtn.setDisable(true);
    if (pluginsBox != null) {
      pluginsOption = new EnablePluginsOption(pluginsBox);
    }

    if (useEmulators) {
      this.fileNameField.textProperty().addListener((observableValue, s, t1) -> uploadBtn.setDisable(StringUtils.isEmpty(t1) || !isTableSelected()));

      refreshEmulators();
    }

    root.setOnDragOver(new FileSelectorDragEventHandler(root, multiSelection, suffixes));
    root.setOnDragDropped(new FilesSelectorDropEventHandler(fileNameField, files -> {
      selection = files;
      refreshSelection(null);
    }));
  }

  protected void refreshEmulators() {
    List<GameEmulatorRepresentation> gameEmulators = Studio.client.getEmulatorService().getVpxGameEmulators();
    if (isFpOnly()) {
      gameEmulators = Studio.client.getEmulatorService().getFpGameEmulators();
    }
    emulator = gameEmulators.getFirst();
    ObservableList<GameEmulatorRepresentation> emulators = FXCollections.observableList(gameEmulators);
    emulatorCombo.setItems(emulators);
    emulatorCombo.setValue(emulator);
    emulatorCombo.valueProperty().addListener((observableValue, gameEmulatorRepresentation, t1) -> {
      emulator = t1;
      refreshTableSelection();
      refreshSelection(null);
    });

    if (tableCombo != null) {
      tableCombo.valueProperty().addListener((observableValue, game, t1) -> {
        if (selection != null && !selection.isEmpty() && !StringUtils.isEmpty(fileNameField.getText()) && !fileNameField.isDisabled()) {
          uploadBtn.setDisable(!isTableSelected());
        }
      });
    }
    refreshTableSelection();
  }

  /**
   * Servers that keep PinMAME files next to each table (see LINUX-SERVER.md) have no shared folder per emulator,
   * so the emulator is not relevant for the upload anymore, the table has to be selected. For VPX 10.8.1 and newer with
   * a shared VPinMAME folder, the table is optional: the server decides by the folder of the table where the files go.
   */
  private void refreshTableSelection() {
    boolean perTable = emulator != null && emulator.isPerTableFileStructure();
    tableRequired = perTable && tableCombo != null;
    tableOptional = !perTable && tableCombo != null && emulator != null && emulator.isPerTableFileStructureSupported();

    // with more than one emulator, the emulator still filters the tables
    boolean emulatorRelevant = !perTable || emulatorCombo.getItems().size() > 1;
    setShown(emulatorLabel, emulatorRelevant);
    setShown(emulatorCombo, emulatorRelevant);
    setShown(tableComboLabel, tableRequired || tableOptional);
    setShown(tableCombo, tableRequired || tableOptional);

    if (tableRequired || tableOptional) {
      List<GameRepresentation> games = Studio.client.getGameService().getGamesByEmulator(emulator.getId());
      List<GameRepresentation> items = games.stream()
          .sorted(Comparator.comparing(g -> String.valueOf(g.getGameDisplayName()), String.CASE_INSENSITIVE_ORDER))
          .collect(Collectors.toList());
      if (tableOptional) {
        items.add(0, getSharedFolderItem());
      }
      tableCombo.setItems(FXCollections.observableList(items));
      tableCombo.setValue(tableOptional ? getSharedFolderItem() : null);
    }

    if (descriptionLabel != null) {
      if (sharedFolderDescription == null) {
        sharedFolderDescription = descriptionLabel.getText();
      }
      if (perTable) {
        descriptionLabel.setText(Messages.get("tables.base_upload.per_table_target"));
      }
      else if (tableOptional) {
        descriptionLabel.setText(Messages.get("tables.base_upload.per_table_optional"));
      }
      else {
        descriptionLabel.setText(sharedFolderDescription);
      }
    }

    if (stage != null && stage.isShowing()) {
      stage.sizeToScene();
    }
  }

  private GameRepresentation getSharedFolderItem() {
    if (sharedFolderItem == null) {
      sharedFolderItem = new GameRepresentation();
      sharedFolderItem.setId(-1);
      sharedFolderItem.setGameDisplayName(Messages.get("tables.base_upload.shared_folder"));
    }
    return sharedFolderItem;
  }

  private static void setShown(@Nullable Node node, boolean shown) {
    if (node != null) {
      node.setVisible(shown);
      node.setManaged(shown);
    }
  }

  /**
   * False if the upload needs a table and none was selected yet.
   */
  private boolean isTableSelected() {
    return !tableRequired || tableCombo.getValue() != null;
  }

  /**
   * The table the upload is for, decides if the option to enable the VPX plugins is shown.
   */
  @Nullable
  protected GameRepresentation getPluginGame() {
    return null;
  }

  /**
   * Shows the emulator of the table the dialog has been opened for. The table decides where the files are installed.
   */
  protected void setFixedEmulator(@Nullable GameRepresentation game) {
    if (game != null) {
      setSelectedEmulator(Studio.client.getEmulatorService().getGameEmulator(game.getEmulatorId()));
      emulatorCombo.setDisable(true);
    }
  }

  protected boolean isFpOnly() {
    return false;
  }

  @Override
  public void onDialogCancel() {

  }

  public void setFile(Stage stage, File file, UploaderAnalysis analysis, Runnable finalizer) {
    this.stage = stage;
    this.finalizer = finalizer;
    if (file != null) {
      this.selection = List.of(file);
      refreshSelection(analysis);
    }
  }

  public GameEmulatorRepresentation getSelectedEmulator() {
    return emulator;
  }

  public void setSelectedEmulator(@Nullable GameEmulatorRepresentation emulator) {
    if(emulator != null) {
      this.emulatorCombo.setValue(emulator);
    }
  }

  public int getSelectedEmulatorId() {
    return emulator != null ? emulator.getId() : -1;
  }

  /**
   * The table the assets are installed into, -1 for the shared VPinMAME folder of the emulator.
   */
  public int getSelectedGameId() {
    GameRepresentation game = tableRequired || tableOptional ? tableCombo.getValue() : null;
    return game != null ? game.getId() : -1;
  }

  /**
   * Preselects the table, e.g. the one that is selected in the table overview.
   */
  public void setSelectedGame(@Nullable GameRepresentation game) {
    if (game == null || tableCombo == null) {
      return;
    }
    if (emulator == null || emulator.getId() != game.getEmulatorId()) {
      setSelectedEmulator(Studio.client.getEmulatorService().getGameEmulator(game.getEmulatorId()));
    }
    tableCombo.getItems().stream().filter(g -> g.getId() == game.getId()).findFirst().ifPresent(tableCombo::setValue);
  }

  public File getSelection() {
    return this.selection != null && !this.selection.isEmpty() ? selection.getFirst() : null;
  }

  public List<File> getSelections() {
    return this.selection;
  }

  protected void refreshSelection(UploaderAnalysis analysis) {
    this.uploadBtn.setDisable(true);

    if (this.selection != null && !this.selection.isEmpty()) {
      String validation = null;
      // No analysis provided, start one
      if (analysis == null) {
        startAnalysis();
        if (multiSelection && selection.size() != 1) {
          // no validation for multi-selections ?
        }
        else {
          File file = getSelection();
          if (file != null && UploadAnalysisDispatcher.isArchive(file)) {
            analysis = UploadAnalysisDispatcher.analyzeArchive(stage, file);
            if (analysis != null) {
              validation = validateAnalysis(analysis);
            }
          }
        }
      }
      else {
        if (analysis.isArchive()) {
          validation = validateAnalysis(analysis);
        }
      }
      endAnalysis(validation, analysis);
    }
    else {
      this.fileNameField.setText("");
    }
  }

  /**
   * Called after selection changed and before analysis start, to clean specific fields
   */
  protected void startAnalysis() {
    this.fileNameField.setText(Messages.get("tables.base_upload.analyzing_please_wait"));
    this.fileNameField.setDisable(true);
    this.fileBtn.setDisable(true);
    this.uploadBtn.setDisable(true);
    this.cancelBtn.setDisable(true);
  }

  /**
   * Perform the analysis, by default just validateAssetType
   */
  protected String validateAnalysis(UploaderAnalysis analysis) {
    return analysis.validateAssetTypeInArchive(assetType);
  }

  /**
   * Called after analysis is done on javafx thread to update specific fields
   *
   * @param analysis         The result of the analysis
   * @param uploaderAnalysis
   */
  protected void endAnalysis(String analysis, UploaderAnalysis uploaderAnalysis) {
    if (analysis == null) {
      String collect = multiSelection ?
          this.selection.stream().map(f -> f.getName()).collect(Collectors.joining(", ")) :
          getSelection().getAbsolutePath();

      this.fileNameField.setText(collect);
      this.uploadBtn.setDisable(!isTableSelected());
    }
    else {
      WidgetFactory.showAlert(stage, Messages.get("msg.invalid", assetType.toString()), analysis);
      this.fileNameField.setText("");
    }
    this.fileBtn.setDisable(false);
    this.fileNameField.setDisable(false);
    this.cancelBtn.setDisable(false);
    if (pluginsOption != null) {
      pluginsOption.update(getPluginGame(), analysis == null ? EnablePluginsOption.getRequiredPlugins(assetType, getSelection(), uploaderAnalysis) : List.of());
    }
  }
}
