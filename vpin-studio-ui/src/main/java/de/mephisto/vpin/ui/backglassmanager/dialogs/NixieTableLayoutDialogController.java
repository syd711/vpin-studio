package de.mephisto.vpin.ui.backglassmanager.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.NixieRomDisplays;
import de.mephisto.vpin.restclient.vpx.NixieSegmentDisplay;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.imgscalr.Scalr;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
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
 * The layout file (.nix) of a table: a DMD, a video screen or the segment displays on the ScoreView, with a background.
 */
public class NixieTableLayoutDialogController implements Initializable, DialogController {
  private static final Logger LOG = LoggerFactory.getLogger(NixieTableLayoutDialogController.class);

  private static final double PREVIEW_WIDTH = 240;
  private static final double PREVIEW_HEIGHT = 135;
  /** large enough for scaled displays */
  private static final int PREVIEW_IMAGE_SIZE = 720;

  @FXML
  private ComboBox<NixieTableLayout> displayCombo;
  @FXML
  private Label displayHintLabel;
  @FXML
  private Label sourceLabel;
  @FXML
  private HBox sourceBox;
  @FXML
  private Label sourceHintLabel;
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
  private ImageView previewImage;
  @FXML
  private Region previewDisplay;
  @FXML
  private Pane previewSegments;
  @FXML
  private Label errorLabel;
  @FXML
  private Button saveBtn;

  private Stage stage;
  private int emulatorId;
  private int gameId;
  /** the .nix file on the server, null if there is none yet */
  private String layoutPath;
  private NixieSettings settings;
  /** the image of the file, or null */
  private String backgroundImage;
  /** a new image to upload, or null */
  private File backgroundFile;
  /** the image has been selected, but can't be shown */
  private boolean previewFailed;
  /** increased with every change of the image, results of former ones are ignored */
  private int previewRequest;
  private boolean saved;

  @Override
  public void initialize(URL url, ResourceBundle resources) {
    displayCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(NixieTableLayout layout) {
        return layout != null ? getDisplayName(layout) : null;
      }

      @Override
      public NixieTableLayout fromString(String string) {
        return null;
      }
    });
    displayCombo.valueProperty().addListener((obs, old, layout) -> {
      if (layout != null) {
        selectDisplay(old, layout);
      }
    });
    NixieLayoutDialogController.showPromptForNull(styleCombo);
    styleCombo.valueProperty().addListener((obs, old, style) -> refresh());
    styleHintLabel.managedProperty().bind(styleHintLabel.visibleProperty());
    // the area of segment displays has no resolution
    for (Region region : List.of(sourceLabel, sourceBox, sourceHintLabel)) {
      region.managedProperty().bind(region.visibleProperty());
    }
    for (Spinner<Integer> spinner : List.of(sourceWidthSpinner, sourceHeightSpinner, widthSpinner, heightSpinner, displayWidthSpinner, displayHeightSpinner)) {
      initSpinner(spinner, 1);
    }
    initSpinner(xSpinner, 0);
    initSpinner(ySpinner, 0);
    preview.setPrefSize(PREVIEW_WIDTH, PREVIEW_HEIGHT);
    // long names and messages are wrapped
    for (Label label : List.of(imageLabel, errorLabel, displayHintLabel)) {
      label.textProperty().addListener((obs, old, text) -> {
        if (stage != null) {
          Platform.runLater(stage::sizeToScene);
        }
      });
    }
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

  /**
   * @param settings   with at least one layout to edit
   * @param layoutPath the existing layout file, null if there is none
   */
  void setData(@NonNull Stage stage, int emulatorId, int gameId, @NonNull NixieSettings settings, @Nullable String layoutPath) {
    this.layoutPath = layoutPath;
    this.settings = settings;
    this.stage = stage;
    this.emulatorId = emulatorId;
    this.gameId = gameId;
    this.backgroundImage = settings.getTableLayouts().getFirst().getBackgroundImage();
    displayCombo.getItems().setAll(settings.getTableLayouts());
    displayCombo.getSelectionModel().selectFirst();
    loadPreviewImage(false);
  }

  /** the values of the layout, a selected background image is kept */
  private void selectDisplay(@Nullable NixieTableLayout former, @NonNull NixieTableLayout layout) {
    boolean keepSize = former != null && hasImage();
    int width = widthSpinner.getValue();
    int height = heightSpinner.getValue();
    styleCombo.getItems().setAll(layout.hasSegments() ? NixieSettings.SEGMENT_STYLES
        : NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) ? NixieTableLayout.SCREEN_STYLES : NixieSettings.DMD_STYLES);
    styleCombo.setValue(layout.getStyle());
    set(sourceWidthSpinner, layout.getSourceWidth());
    set(sourceHeightSpinner, layout.getSourceHeight());
    set(widthSpinner, layout.getWidth());
    set(heightSpinner, layout.getHeight());
    set(xSpinner, layout.getDisplayX());
    set(ySpinner, layout.getDisplayY());
    set(displayWidthSpinner, layout.getDisplayWidth());
    set(displayHeightSpinner, layout.getDisplayHeight());
    if (keepSize) {
      set(widthSpinner, width);
      set(heightSpinner, height);
      onFit();
    }
    refresh();
  }

  /** e.g. "Segment displays 4 x 7, 2 x 2" */
  @NonNull
  private static String getDisplayName(@NonNull NixieTableLayout layout) {
    if (layout.hasSegments()) {
      return getSegmentsName(layout.getSegmentDisplays().stream().map(NixieSegmentDisplay::getElements).toList());
    }
    return getScreenName(NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()), layout.getSourceWidth(), layout.getSourceHeight());
  }

  @NonNull
  private static String getScreenName(boolean screen, int width, int height) {
    // no number format with separators
    return Messages.get(screen ? "backglass.nixie_layout.display_screen" : "backglass.nixie_layout.display_dmd", width + " x " + height);
  }

  @NonNull
  private static String getSegmentsName(@NonNull List<Integer> elements) {
    List<String> groups = new ArrayList<>();
    int start = 0;
    for (int i = 1; i <= elements.size(); i++) {
      if (i == elements.size() || !elements.get(i).equals(elements.get(start))) {
        groups.add((i - start) + " x " + elements.get(start));
        start = i;
      }
    }
    return Messages.get("backglass.nixie_layout.display_segments", String.join(", ", groups));
  }

  /** the display of the ROM, e.g. for messages */
  @NonNull
  static String getDisplayName(@NonNull NixieRomDisplays displays) {
    return displays.getWidth() > 0 ? getScreenName(displays.isScreen() && !displays.isDmd(), displays.getWidth(), displays.getHeight()) : getSegmentsName(displays.getSegments());
  }

  private boolean hasImage() {
    return backgroundFile != null || backgroundImage != null;
  }

  /** the edited values */
  @NonNull
  private NixieTableLayout getLayout() {
    NixieTableLayout selected = displayCombo.getValue();
    NixieTableLayout layout = new NixieTableLayout();
    layout.setTemplate(selected.getTemplate());
    layout.setSegmentDisplays(selected.getSegmentDisplays());
    layout.setCustomSource(selected.isCustomSource());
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
    return layout;
  }

  private static void set(@NonNull Spinner<Integer> spinner, int value) {
    spinner.getValueFactory().setValue(value);
  }

  private void refresh() {
    if (displayCombo.getValue() == null) {
      return;
    }
    NixieTableLayout layout = getLayout();
    boolean segments = layout.hasSegments();
    for (Region region : List.of(sourceLabel, sourceBox, sourceHintLabel, styleHintLabel)) {
      region.setVisible(!segments);
    }
    styleHintLabel.setText(Messages.get(NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) ? "backglass.nixie_layout.style_screen" : "backglass.nixie_layout.style_dmd"));
    NixieRomDisplays romDisplays = settings.getRomDisplays();
    boolean mismatch = romDisplays != null && !romDisplays.matches(layout);
    displayHintLabel.setText(romDisplays == null ? Messages.get("backglass.nixie_layout.display_unknown")
        : Messages.get(mismatch ? "backglass.nixie_layout.display_mismatch" : "backglass.nixie_layout.display_match", getDisplayName(romDisplays)));
    setTextStyle(displayHintLabel, mismatch ? "c-text-danger" : "sm-hint");

    int width = widthSpinner.getValue();
    int height = heightSpinner.getValue();
    double scale = Math.min(PREVIEW_WIDTH / width, PREVIEW_HEIGHT / height);
    double left = Math.round((PREVIEW_WIDTH - width * scale) / 2);
    double top = Math.round((PREVIEW_HEIGHT - height * scale) / 2);
    place(previewLayout, left, top, width * scale, height * scale);
    // stretched to the layout like in the .nix file
    previewImage.setX(previewLayout.getLayoutX());
    previewImage.setY(previewLayout.getLayoutY());
    previewImage.setFitWidth(previewLayout.getWidth());
    previewImage.setFitHeight(previewLayout.getHeight());
    place(previewDisplay, left + xSpinner.getValue() * scale, top + ySpinner.getValue() * scale,
        displayWidthSpinner.getValue() * scale, displayHeightSpinner.getValue() * scale);

    boolean outside = xSpinner.getValue() + displayWidthSpinner.getValue() > width || ySpinner.getValue() + displayHeightSpinner.getValue() > height;
    previewDisplay.setVisible(!outside);
    refreshSegments(outside ? List.of() : layout.getSegmentDisplays());
    // a new layout starts with a display that fills it
    boolean covered = previewImage.getImage() != null && layout.fillsLayout();
    errorLabel.setText(outside ? Messages.get("backglass.nixie_layout.outside")
        : previewFailed ? Messages.get("backglass.nixie_layout.preview_failed")
        : covered ? Messages.get("backglass.nixie_layout.covered") : " ");
    setTextStyle(errorLabel, outside ? "c-text-danger" : "sm-text");
    saveBtn.setDisable(outside);

    String path = getImagePath();
    String name = path != null ? path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1) : Messages.get("backglass.nixie_layout.no_image");
    if (!name.equals(imageLabel.getText())) {
      imageLabel.setText(name);
      imageLabel.setTooltip(path != null ? new Tooltip(path) : null);
    }
    imageRemoveBtn.setDisable(!hasImage());
  }

  /** @return the full path of the image, on the server if it is the one of the .nix file */
  @Nullable
  private String getImagePath() {
    if (backgroundFile != null) {
      return backgroundFile.getAbsolutePath();
    }
    if (backgroundImage == null || layoutPath == null || backgroundImage.matches("([A-Za-z]:|[/\\\\]).*")) {
      return backgroundImage;
    }
    // the client may run on another OS than the server
    int end = Math.max(layoutPath.lastIndexOf('/'), layoutPath.lastIndexOf('\\')) + 1;
    String relative = backgroundImage.replaceFirst("^\\./", "");
    return layoutPath.substring(0, end) + (layoutPath.contains("\\") ? relative.replace('/', '\\') : relative);
  }

  /**
   * Loads the selected image, or the one of the .nix file from the server.
   *
   * @param fitLayout use the size of the image for the layout, if the display would hide it
   */
  private void loadPreviewImage(boolean fitLayout) {
    int request = ++previewRequest;
    previewImage.setImage(null);
    previewFailed = false;
    refresh();
    File file = backgroundFile;
    if (file == null && backgroundImage == null) {
      return;
    }
    JFXFuture.supplyAsync(() -> readPreviewImage(file))
        .thenAcceptLater(image -> {
          if (request == previewRequest) {
            previewImage.setImage(image != null ? image.image() : null);
            previewFailed = image == null;
            if (image != null && fitLayout && getLayout().fillsLayout()) {
              fitLayoutToImage(image.width(), image.height());
            }
            refresh();
          }
        });
  }

  /** @param width the size of the original image, the preview is smaller */
  private record PreviewImage(@NonNull Image image, int width, int height) {
  }

  private void fitLayoutToImage(int imageWidth, int imageHeight) {
    double scale = Math.min(1, (double) NixieTableLayout.MAX_SIZE / Math.max(imageWidth, imageHeight));
    set(widthSpinner, Math.max(1, (int) (imageWidth * scale)));
    set(heightSpinner, Math.max(1, (int) (imageHeight * scale)));
    onFit();
  }

  @Nullable
  private PreviewImage readPreviewImage(@Nullable File file) {
    try {
      byte[] data = file != null ? Files.readAllBytes(file.toPath()) : client.getVpxService().getNixieBackgroundImage(emulatorId, gameId);
      // ImageIO also reads .webp files, JavaFX does not
      BufferedImage image = data != null ? ImageIO.read(new ByteArrayInputStream(data)) : null;
      if (image == null) {
        LOG.warn("No preview of the background image {}", file != null ? file.getAbsolutePath() : backgroundImage);
        return null;
      }
      int width = image.getWidth();
      int height = image.getHeight();
      if (Math.max(image.getWidth(), image.getHeight()) > PREVIEW_IMAGE_SIZE) {
        image = Scalr.resize(image, Scalr.Method.QUALITY, PREVIEW_IMAGE_SIZE);
      }
      return new PreviewImage(SwingFXUtils.toFXImage(image, null), width, height);
    }
    catch (IOException | RuntimeException e) {
      LOG.warn("Failed to read the background image: {}", e.getMessage(), e);
      return null;
    }
  }

  /** only one of the classes: sm-text and sm-hint override the danger color */
  private static void setTextStyle(@NonNull Label label, @NonNull String styleClass) {
    label.getStyleClass().removeAll("sm-hint", "sm-text", "c-text-danger");
    label.getStyleClass().add(styleClass);
  }

  /** the segment displays in the area of the display, their ratio is kept by the server too */
  private void refreshSegments(@NonNull List<NixieSegmentDisplay> segments) {
    List<Region> regions = new ArrayList<>();
    double ratio = (double) sourceWidthSpinner.getValue() / sourceHeightSpinner.getValue();
    double width = Math.min(previewDisplay.getWidth(), previewDisplay.getHeight() * ratio);
    double height = width / ratio;
    double left = previewDisplay.getLayoutX() + (previewDisplay.getWidth() - width) / 2;
    double top = previewDisplay.getLayoutY() + (previewDisplay.getHeight() - height) / 2;
    for (NixieSegmentDisplay display : segments) {
      Region region = new Region();
      region.setManaged(false);
      region.getStyleClass().add("sm-preview-display");
      place(region, left + display.getX() * width, top + display.getY() * height, display.getWidth() * width, display.getHeight() * height);
      regions.add(region);
    }
    previewSegments.getChildren().setAll(regions);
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
      loadPreviewImage(true);
    }
  }

  @FXML
  private void onImageRemove() {
    backgroundFile = null;
    backgroundImage = null;
    loadPreviewImage(false);
  }

  @FXML
  private void onSave() {
    NixieTableLayout layout = getLayout();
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
