package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ResourceBundle;

public class Directb2sUploadController extends BaseUploadController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private VBox uploadReplaceBox;

  @FXML
  private VBox uploadAppendBox;

  @FXML
  private RadioButton uploadAndReplaceRadio;

  @FXML
  private RadioButton uploadAndAppendRadio;

  @FXML
  private Label gameLabel;

  public Directb2sUploadController() {
    super(AssetType.DIRECTB2S, false, false, "zip", "7z", "rar", "directb2s", "B2SPro");
  }

  private GameRepresentation game;


  @Override
  protected GameRepresentation getPluginGame() {
    return game;
  }

  @Override
  protected UploadProgressModel createUploadModel() {
    boolean append = uploadAndAppendRadio.isSelected();
    return new DirectB2SUploadProgressModel(game.getId(), Messages.get("dialog.upload_directb2s"), getSelection(), append);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize(url, resourceBundle);

    ToggleGroup toggleGroup = new ToggleGroup();
    uploadAndReplaceRadio.setToggleGroup(toggleGroup);
    uploadAndAppendRadio.setToggleGroup(toggleGroup);
    uploadReplaceBox.setOnMouseClicked(e -> uploadAndReplaceRadio.setSelected(true));
    uploadAppendBox.setOnMouseClicked(e -> uploadAndAppendRadio.setSelected(true));

    uploadAndAppendRadio.setSelected(true);
    uploadAppendBox.getStyleClass().add("sm-option-card-selected");

    uploadAndReplaceRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          if (!uploadReplaceBox.getStyleClass().contains("sm-option-card-selected")) {
            uploadReplaceBox.getStyleClass().add("sm-option-card-selected");
          }
          uploadAppendBox.getStyleClass().remove("sm-option-card-selected");
        }
        else {
          uploadReplaceBox.getStyleClass().remove("sm-option-card-selected");
        }
      }
    });

    uploadAndAppendRadio.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (newValue) {
          if (!uploadAppendBox.getStyleClass().contains("sm-option-card-selected")) {
            uploadAppendBox.getStyleClass().add("sm-option-card-selected");
          }
          uploadReplaceBox.getStyleClass().remove("sm-option-card-selected");
        }
        else {
          uploadAppendBox.getStyleClass().remove("sm-option-card-selected");
        }
      }
    });
  }

  @Override
  public void setFile(Stage stage, File file, UploaderAnalysis analysis, Runnable finalizer) {
    super.setFile(stage, file, analysis, finalizer);
  }

  public void setData(GameRepresentation gameRepresentation) {
    this.game = gameRepresentation;
    this.gameLabel.setText(gameRepresentation.getGameDisplayName());
  }
}
