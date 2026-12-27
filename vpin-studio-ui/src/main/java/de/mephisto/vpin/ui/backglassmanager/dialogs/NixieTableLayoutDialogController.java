package de.mephisto.vpin.ui.backglassmanager.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.beans.binding.Bindings;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.jspecify.annotations.NonNull;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The layout file (.nix) of a table with a single display on the ScoreView, e.g. for LCD tables.
 */
public class NixieTableLayoutDialogController implements Initializable, DialogController {
  private static final double PREVIEW_WIDTH = 240;
  private static final double PREVIEW_HEIGHT = 135;

  @FXML
  private ComboBox<String> styleCombo;
  @FXML
  private Label styleHintLabel;
  @FXML
  private Spinner<Integer> sourceWidthSpinner;
  @FXML
  private Spinner<Integer> sourceHeightSpinner;
  @FXML
  private Spinner<Integer> widthSpinner;
  @FXML
  private Spinner<Integer> heightSpinner;
  @FXML
  private Spinner<Integer> xSpinner;
  @FXML
  private Spinner<Integer> ySpinner;
  @FXML
  private Spinner<Integer> displayWidthSpinner;
  @FXML
  private Spinner<Integer> displayHeightSpinner;
  @FXML
  private Label imageLabel;
  @FXML
  private Button imageRemoveBtn;
  @FXML
  private Pane preview;
  @FXML
  private Region previewLayout;
  @FXML
  private Region previewDisplay;
  @FXML
  private Label errorLabel;
  @FXML
  private Button saveBtn;

  private Stage stage;
  private int emulatorId;
  private int gameId;
  /** the image of the file, or null */
  private String backgroundImage;
  /** a new image to upload, or null */
  private File backgroundFile;
  private boolean saved;

  @Override
  public void initialize(URL url, ResourceBundle resources) {
    List<String> styles = new ArrayList<>(NixieTableLayout.SCREEN_STYLES);
    styles.addAll(NixieSettings.DMD_STYLES);
    styleCombo.getItems().setAll(styles);
    styleHintLabel.textProperty().bind(Bindings.createStringBinding(
        () -> Messages.get(isScreenStyle() ? "backglass.nixie_layout.style_screen" : "backglass.nixie_layout.style_dmd"), styleCombo.valueProperty()));
    for (Spinner<Integer> spinner : List.of(sourceWidthSpinner, sourceHeightSpinner, widthSpinner, heightSpinner, displayWidthSpinner, displayHeightSpinner)) {
      initSpinner(spinner, 1);
    }
    initSpinner(xSpinner, 0);
    initSpinner(ySpinner, 0);
    preview.setPrefSize(PREVIEW_WIDTH, PREVIEW_HEIGHT);
  }

  private void initSpinner(@NonNull Spinner<Integer> spinner, int min) {
    spinner.setEditable(true);
    spinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(min, NixieTableLayout.MAX_SIZE, min));
    spinner.getEditor().setTextFormatter(new TextFormatter<>(change -> change.getControlNewText().matches("\\d{0,5}") ? change : null));
    // an empty field or a value out of range shows the used value again
    spinner.getEditor().focusedProperty().addListener((obs, old, focused) -> {
      if (!focused) {
        spinner.getEditor().setText(String.valueOf(spinner.getValue()));
      }
    });
    spinner.getValueFactory().setConverter(new StringConverter<>() {
      @Override
      public String toString(Integer value) {
        return String.valueOf(value);
      }

      @Override
      public Integer fromString(String text) {
        return text != null && text.matches("\\d{1,5}") ? Integer.valueOf(text) : spinner.getValue();
      }
    });
    // typed values are used without leaving the field
    spinner.getEditor().textProperty().addListener((obs, old, text) -> {
      if (text.matches("\\d{1,5}")) {
        int value = Integer.parseInt(text);
        if (value >= min && value <= NixieTableLayout.MAX_SIZE && !spinner.getValue().equals(value)) {
          spinner.getValueFactory().setValue(value);
        }
      }
      refresh();
    });
  }

  void setData(@NonNull Stage stage, int emulatorId, int gameId, @NonNull NixieTableLayout layout) {
    this.stage = stage;
    this.emulatorId = emulatorId;
    this.gameId = gameId;
    this.backgroundImage = layout.getBackgroundImage();
    styleCombo.setValue(layout.getStyle());
    set(sourceWidthSpinner, layout.getSourceWidth());
    set(sourceHeightSpinner, layout.getSourceHeight());
    set(widthSpinner, layout.getWidth());
    set(heightSpinner, layout.getHeight());
    set(xSpinner, layout.getDisplayX());
    set(ySpinner, layout.getDisplayY());
    set(displayWidthSpinner, layout.getDisplayWidth());
    set(displayHeightSpinner, layout.getDisplayHeight());
    refresh();
  }

  private static void set(@NonNull Spinner<Integer> spinner, int value) {
    spinner.getValueFactory().setValue(value);
  }

  private boolean isScreenStyle() {
    return styleCombo.getValue() == null || NixieTableLayout.SCREEN_STYLES.contains(styleCombo.getValue());
  }

  private void refresh() {
    int width = widthSpinner.getValue();
    int height = heightSpinner.getValue();
    double scale = Math.min(PREVIEW_WIDTH / width, PREVIEW_HEIGHT / height);
    double left = Math.round((PREVIEW_WIDTH - width * scale) / 2);
    double top = Math.round((PREVIEW_HEIGHT - height * scale) / 2);
    place(previewLayout, left, top, width * scale, height * scale);
    place(previewDisplay, left + xSpinner.getValue() * scale, top + ySpinner.getValue() * scale,
        displayWidthSpinner.getValue() * scale, displayHeightSpinner.getValue() * scale);

    boolean outside = xSpinner.getValue() + displayWidthSpinner.getValue() > width || ySpinner.getValue() + displayHeightSpinner.getValue() > height;
    previewDisplay.setVisible(!outside);
    errorLabel.setText(outside ? Messages.get("backglass.nixie_layout.outside") : " ");
    saveBtn.setDisable(outside);

    boolean image = backgroundFile != null || backgroundImage != null;
    imageLabel.setText(backgroundFile != null ? backgroundFile.getName() : image ? backgroundImage.replaceFirst("^\\./", "") : Messages.get("backglass.nixie_layout.no_image"));
    imageRemoveBtn.setDisable(!image);
  }

  private static void place(@NonNull Region region, double x, double y, double width, double height) {
    region.resizeRelocate(Math.round(x), Math.round(y), Math.max(1, Math.round(width)), Math.max(1, Math.round(height)));
  }

  /** the display in its aspect ratio, as large as possible and centered */
  @FXML
  private void onFit() {
    double scale = Math.min((double) widthSpinner.getValue() / sourceWidthSpinner.getValue(), (double) heightSpinner.getValue() / sourceHeightSpinner.getValue());
    int width = Math.max(1, (int) (sourceWidthSpinner.getValue() * scale));
    int height = Math.max(1, (int) (sourceHeightSpinner.getValue() * scale));
    set(displayWidthSpinner, width);
    set(displayHeightSpinner, height);
    set(xSpinner, (widthSpinner.getValue() - width) / 2);
    set(ySpinner, (heightSpinner.getValue() - height) / 2);
    refresh();
  }

  @FXML
  private void onImage() {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("backglass.nixie_layout.image"));
    fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(Messages.get("dialog.filter_image"), "*.png", "*.jpg", "*.jpeg", "*.webp"));
    File file = fileChooser.showOpenDialog(stage);
    if (file != null) {
      backgroundFile = file;
      refresh();
    }
  }

  @FXML
  private void onImageRemove() {
    backgroundFile = null;
    backgroundImage = null;
    refresh();
  }

  @FXML
  private void onSave() {
    NixieTableLayout layout = new NixieTableLayout();
    layout.setStyle(styleCombo.getValue());
    layout.setSourceWidth(sourceWidthSpinner.getValue());
    layout.setSourceHeight(sourceHeightSpinner.getValue());
    layout.setWidth(widthSpinner.getValue());
    layout.setHeight(heightSpinner.getValue());
    layout.setDisplayX(xSpinner.getValue());
    layout.setDisplayY(ySpinner.getValue());
    layout.setDisplayWidth(displayWidthSpinner.getValue());
    layout.setDisplayHeight(displayHeightSpinner.getValue());
    layout.setBackgroundImage(backgroundImage);
    File image = backgroundFile;
    stage.getScene().getRoot().setDisable(true);
    JFXFuture.supplyAsync(() -> {
          if (image != null) {
            try {
              layout.setBackgroundImage(image.getName());
              layout.setBackgroundImageData(Base64.getEncoder().encodeToString(Files.readAllBytes(image.toPath())));
            }
            catch (IOException e) {
              throw new UncheckedIOException(e);
            }
          }
          return client.getVpxService().saveNixieTableLayout(emulatorId, gameId, layout);
        })
        .thenAcceptLater(settings -> {
          saved = true;
          stage.close();
        })
        .onErrorLater(ex -> {
          stage.getScene().getRoot().setDisable(false);
          WidgetFactory.showAlert(stage, Messages.get("common.error"), ex.getMessage());
        });
  }

  boolean isSaved() {
    return saved;
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    stage.close();
  }

  @Override
  public void onDialogCancel() {
  }
}
