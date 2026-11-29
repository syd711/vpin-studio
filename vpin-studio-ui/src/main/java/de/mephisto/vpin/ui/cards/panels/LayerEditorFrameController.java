package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.PositionResizer;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.function.Function;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.util.FrontendUtil.addIntegerValidation;
import static de.mephisto.vpin.ui.util.FrontendUtil.addPercentIntegerValidation;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class LayerEditorFrameController extends LayerEditorBaseController implements Initializable {

  @FXML
  private Slider zoomSlider;
  @FXML
  private VBox backgroundPositionBox;
  @FXML
  private Spinner<Integer> backgroundXSpinner;
  @FXML
  private Spinner<Integer> backgroundYSpinner;

  @FXML
  private Spinner<Integer> borderSizeSpinner;
  @FXML
  private Spinner<Integer> borderRadiusSpinner;
  @FXML
  private ColorPicker borderColorSelector;

  @FXML
  private Spinner<Integer> marginTopSpinner;
  @FXML
  private Spinner<Integer> marginRightSpinner;
  @FXML
  private Spinner<Integer> marginBottomSpinner;
  @FXML
  private Spinner<Integer> marginLeftSpinner;

  @FXML
  private ComboBox<String> frameImageCombo;

  @FXML
  private Button frameUploadBtn;

  @FXML
  private VBox frameImagePane;

  private ObservableList<String> imageList;

  @FXML
  private void onUploadButton() {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_image"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("dialog.filter_all_images"), "*.jpg", "*.png", "*.jpeg"),
        new FileChooser.ExtensionFilter("JPG", "*.jpg"),
        new FileChooser.ExtensionFilter("PNG", "*.png"));
    File file = fileChooser.showOpenDialog(Studio.stage);
    if (file != null && file.exists()) {
      try {
        boolean result = client.getHighscoreCardsService().uploadCardsFrameImage(file, null);
        if (result) {
          String baseName = FilenameUtils.getBaseName(file.getName());
          if (!imageList.contains(baseName)) {
            imageList.add(baseName);
          }
        }
      }
      catch (Exception e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.uploading_image_failed"), Messages.get("dialog.please_check_the_log_file_for_details"), Messages.get("msg.error", e.getMessage()));
      }
    }
  }

  public void setTemplate(CardTemplate cardTemplate, int cardWidth, int cardHeight, Optional<GameRepresentation> game) {
    setIconVisibility(cardTemplate.isRenderFrame());
    setIconLock(cardTemplate.isLockFrame(), cardTemplate.isTemplate());

    // wrong old zoom values, the zoom is a percentage
    if (cardTemplate.getZoom() == 0) {
      cardTemplate.setZoom(100);
    }
    zoomSlider.setValue(cardTemplate.getZoom());

    IntegerSpinnerValueFactory factoryX = (IntegerSpinnerValueFactory) backgroundXSpinner.getValueFactory();
    factoryX.setValue((int) (cardTemplate.getBackgroundX() * 100));
    IntegerSpinnerValueFactory factoryY = (IntegerSpinnerValueFactory) backgroundYSpinner.getValueFactory();
    factoryY.setValue((int) (cardTemplate.getBackgroundY() * 100));

    borderSizeSpinner.getValueFactory().setValue(cardTemplate.getBorderWidth());
    borderRadiusSpinner.getValueFactory().setValue(cardTemplate.getBorderRadius());
    CardTemplateBinder.setColorPickerValue(borderColorSelector, cardTemplate, "borderColor");

    marginTopSpinner.getValueFactory().setValue(cardTemplate.getMarginTop());
    marginRightSpinner.getValueFactory().setValue(cardTemplate.getMarginRight());
    marginBottomSpinner.getValueFactory().setValue(cardTemplate.getMarginBottom());
    marginLeftSpinner.getValueFactory().setValue(cardTemplate.getMarginLeft());

    String frameName = cardTemplate.getFrame();
    if (StringUtils.isEmpty(frameName)) {
      frameImageCombo.setValue(imageList.getFirst());
    }
    else {
      frameImageCombo.setValue(frameName);
    }
  }

  /**
   * We do not want to hide the whole pane, only the wheel stuff.
   *
   * @param editorVisibility
   */
  @Override
  public void setEditorVisibility(boolean editorVisibility) {
    frameImagePane.setVisible(editorVisibility);
  }

  @Override
  public void initBindings(CardTemplateBinder templateBeanBinder) {
    bindVisibilityIcon(templateBeanBinder, "renderFrame");
    bindLockIcon(templateBeanBinder, "lockFrame");

    templateBeanBinder.bindIntSlider(zoomSlider, "zoom");
    // a 0 zoom is useless as the image would nt be drawn at all
    zoomSlider.setMin(1);
    StringConverter<Integer> converter = new StringConverter<>() {
      @Override
      public String toString(Integer object) {
        return object + "%";
      }

      @Override
      public Integer fromString(String str) {
        return Integer.parseInt(str.replace("%", "").trim());
      }
    };

    SpinnerValueFactory.IntegerSpinnerValueFactory factoryX = new SpinnerValueFactory.IntegerSpinnerValueFactory(-100, 100, 0);
    backgroundXSpinner.setValueFactory(factoryX);
    factoryX.setConverter(converter);
    addPercentIntegerValidation(backgroundXSpinner);
    factoryX.valueProperty().addListener((observableValue, integer, t1) -> {
      templateBeanBinder.setProperty("backgroundX", Double.parseDouble(String.valueOf(t1)) / 100);
    });

    SpinnerValueFactory.IntegerSpinnerValueFactory factoryY = new SpinnerValueFactory.IntegerSpinnerValueFactory(-100, 100, 0);
    backgroundYSpinner.setValueFactory(factoryY);
    factoryY.setConverter(converter);
    addPercentIntegerValidation(backgroundYSpinner);
    factoryY.valueProperty().addListener((observableValue, integer, t1) -> {
      templateBeanBinder.setProperty("backgroundY", Double.parseDouble(String.valueOf(t1)) / 100);
    });

    templateBeanBinder.bindSpinner(borderSizeSpinner, "borderWidth");
    templateBeanBinder.bindSpinner(borderRadiusSpinner, "borderRadius");
    templateBeanBinder.bindColorPicker(borderColorSelector, "borderColor");

    templateBeanBinder.bindSpinner(marginTopSpinner, "marginTop");
    templateBeanBinder.bindSpinner(marginRightSpinner, "marginRight");
    templateBeanBinder.bindSpinner(marginBottomSpinner, "marginBottom");
    templateBeanBinder.bindSpinner(marginLeftSpinner, "marginLeft");

    // once only, every call adds a listener to the editor
    addIntegerValidation(borderSizeSpinner);
    addIntegerValidation(borderRadiusSpinner);
    addIntegerValidation(marginTopSpinner);
    addIntegerValidation(marginRightSpinner);
    addIntegerValidation(marginBottomSpinner);
    addIntegerValidation(marginLeftSpinner);

    // frame image
    imageList = FXCollections.observableList(new ArrayList<>(client.getHighscoreCardsService().getCardsFrameImages()));
    imageList.addFirst(null);
    frameImageCombo.setItems(imageList);

    Function<String, byte[]> frameProvider = item -> client.getHighscoreCardsService().getCardsFrameImage(item);
    frameImageCombo.setCellFactory(c -> new WidgetFactory.HighscoreBackgroundImageListCell(frameProvider));
    frameImageCombo.setButtonCell(new WidgetFactory.HighscoreBackgroundImageListCell(frameProvider));

    templateBeanBinder.bindComboBox(frameImageCombo, "frame");

  }

  @Override
  public void bindDragBox(PositionResizer dragBox) {
  }

  @Override
  public void unbindDragBox(PositionResizer dragBox) {
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    frameImagePane.managedProperty().bindBidirectional(frameImagePane.visibleProperty());
  }
}
