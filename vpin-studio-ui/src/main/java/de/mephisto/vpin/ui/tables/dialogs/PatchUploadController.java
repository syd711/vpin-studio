package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.UploadFinalizer;
import de.mephisto.vpin.ui.tables.panels.AssetFilterPanelController;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.Collections;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class PatchUploadController extends BaseUploadController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private VBox uploadReplaceBox;

  @FXML
  private VBox uploadCloneBox;

  @FXML
  private TextField patchVersionField;

  @FXML
  private RadioButton patchAndReplaceRadio;

  @FXML
  private RadioButton patchAndCloneRadio;

  @FXML
  private Label readmeLabel;

  @FXML
  private Label tableNameLabel;

  @FXML
  private Button readmeBtn;

  private Parent assetsFilterPanel;

  @FXML
  private VBox assetsView;

  private Optional<UploadDescriptor> result;

  public PatchUploadController() {
    super(AssetType.DIF, false, false, "zip", "7z", "rar", "dif");
  }

  private AssetFilterPanelController assetFilterPanelController;
  private GameRepresentation game;
  private UploaderAnalysis analysis;

  @Override
  protected UploadProgressModel createUploadModel() {
    return null;
  }

  @Override
  protected void onUploadClick(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();

    //instance variables are cleaned up, so safe them
    UploaderAnalysis uploaderAnalysis = this.analysis;

    String version = patchVersionField.getText();
    Platform.runLater(() -> {
      stage.close();
    });

    UploadType type = patchAndCloneRadio.isSelected() ? UploadType.uploadAndClone:
                      patchAndReplaceRadio.isSelected() ? UploadType.uploadAndReplace:
                      null;
    result = UniversalUploadUtil.upload(getSelection(), game.getId(), type, game.getEmulatorId());
    if (result.isPresent()) {
      try {
        UploadDescriptor uploadDescriptor = result.get();
        uploadDescriptor.setPatchVersion(version);
        uploadDescriptor.setExcludedFiles(uploaderAnalysis != null ? uploaderAnalysis.getExcludedFiles() : Collections.emptyList());
        uploadDescriptor.setExcludedFolders(uploaderAnalysis != null ? uploaderAnalysis.getExcludedFolders() : Collections.emptyList());
        uploadDescriptor.setAutoFill(false);
        LOG.info("Created Upload Descriptor for patching");

        GameRepresentation gameRepresentation = client.getGameService().getGame(uploadDescriptor.getGameId());
        LOG.info("Fetched Game " + gameRepresentation.getGameDisplayName());
        GameEmulatorRepresentation emulatorRepresentation = client.getEmulatorService().getGameEmulator(gameRepresentation.getEmulatorId());
        LOG.info("Fetched Emulator " + emulatorRepresentation.getGamesDirectory());

        File gameFile = new File(gameRepresentation.getGameFilePath());
        File emuDir = new File(emulatorRepresentation.getGamesDirectory());
        if (!gameFile.getAbsoluteFile().getParentFile().equals(emuDir)) {
          uploadDescriptor.setFolderBasedImport(true);
          uploadDescriptor.setSubfolderName(FilenameUtils.getBaseName(gameRepresentation.getGameFileName()) + "_[Patched]");
        }


        LOG.info("Starting Game Patcher");
        GamePatcherUploadPostProcessingProgressModel progressModel = new GamePatcherUploadPostProcessingProgressModel(Messages.get("dialog.patching_game"), uploadDescriptor, game);
        result = UniversalUploadUtil.postProcess(progressModel);

        if (result.isPresent()) {
          UploadFinalizer.run(finalizer, result.get());

          // notify listeners of table import done
          EventManager.getInstance().notifyTableUploaded(result.get());
        }
      }
      catch (Exception e) {
        LOG.error("Patching table post upload failed: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.patching_table_post_upload_failed", e.getMessage()));
      }
    }
  }

  @FXML
  private void onReadme(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    String value = (String) ((Button) e.getSource()).getUserData();
    Dialogs.openTextEditor("readme", stage, TextEditorFile.readOnlyText(value), "README");
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize(url, resourceBundle);
    readmeBtn.setVisible(false);

    readmeLabel.managedProperty().bindBidirectional(readmeLabel.visibleProperty());
    readmeBtn.managedProperty().bindBidirectional(readmeBtn.visibleProperty());

    ToggleGroup toggleGroup = new ToggleGroup();
    patchAndReplaceRadio.setToggleGroup(toggleGroup);
    patchAndCloneRadio.setToggleGroup(toggleGroup);
    uploadCloneBox.setOnMouseClicked(e -> patchAndCloneRadio.setSelected(true));
    uploadReplaceBox.setOnMouseClicked(e -> patchAndReplaceRadio.setSelected(true));

    patchAndCloneRadio.setSelected(true);
    uploadCloneBox.getStyleClass().add("sm-option-card-selected");

    patchAndReplaceRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          if (!uploadReplaceBox.getStyleClass().contains("sm-option-card-selected")) {
            uploadReplaceBox.getStyleClass().add("sm-option-card-selected");
          }
          uploadCloneBox.getStyleClass().remove("sm-option-card-selected");
        }
        else {
          uploadReplaceBox.getStyleClass().remove("sm-option-card-selected");
        }
      }
    });

    patchAndCloneRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          if (!uploadCloneBox.getStyleClass().contains("sm-option-card-selected")) {
            uploadCloneBox.getStyleClass().add("sm-option-card-selected");
          }
          uploadReplaceBox.getStyleClass().remove("sm-option-card-selected");
        }
        else {
          uploadCloneBox.getStyleClass().remove("sm-option-card-selected");
        }
      }
    });

    try {
      FXMLLoader loader = new FXMLLoader(AssetFilterPanelController.class.getResource("asset-filter-panel.fxml"));
      loader.setResources(Messages.getBundle());
      assetsFilterPanel = loader.load();
      assetsFilterPanel.managedProperty().bindBidirectional(assetsFilterPanel.visibleProperty());
      assetFilterPanelController = loader.getController();
      assetsView.getChildren().add(assetsFilterPanel);
      assetsFilterPanel.setVisible(false);
    }
    catch (IOException e) {
      LOG.error("failed to load table overview: " + e.getMessage(), e);
    }
  }

  @Override
  protected void endAnalysis(@Nullable String analysis, @Nullable UploaderAnalysis uploaderAnalysis) {
    super.endAnalysis(analysis, uploaderAnalysis);
    assetsFilterPanel.setVisible(uploaderAnalysis != null && uploaderAnalysis.isArchive());
    assetFilterPanelController.refresh(analysis == null ? getSelection() : null, uploaderAnalysis);

    this.readmeBtn.setVisible(false);
    this.readmeLabel.setVisible(true);
    if (uploaderAnalysis != null && analysis == null) {
      String readmeText = uploaderAnalysis.getReadMeText();
      if (!StringUtils.isEmpty(readmeText)) {
        this.readmeBtn.setUserData(readmeText);
        this.readmeBtn.setVisible(true);
        this.readmeLabel.setVisible(false);
      }
    }

    this.analysis = uploaderAnalysis;
  }

  @Override
  public void setFile(Stage stage, File file, UploaderAnalysis analysis, Runnable finalizer) {
    // the analysis of the file refreshes the asset filter
    assetFilterPanelController.setData(stage, game, AssetType.DIF);
    super.setFile(stage, file, analysis, finalizer);
  }

  /**
   * Must be called before {@link #setFile}, the asset filter needs the table.
   */
  public void setData(GameRepresentation gameRepresentation) {
    this.game = gameRepresentation;
    this.tableNameLabel.setText(game.getGameDisplayName());
  }
}
