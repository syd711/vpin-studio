package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.directb2s.B2SDmdDisplay;
import de.mephisto.vpin.restclient.directb2s.B2SDmdLayout;
import de.mephisto.vpin.restclient.dmd.DMDAspectRatio;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.backglassmanager.BackglassManagerControllerUtils;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.panels.BaseGameModel;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.util.PositionResizer;
import de.mephisto.vpin.ui.util.SegmentedToggles;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.*;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.URL;
import java.util.*;
import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The DMD position dialog for VPX 10.9: the B2S plugin draws the DMD on the DMD image (ScoreView) or the backglass
 * image, the position is saved in the .directb2s file. The classic VPinMAME / freezy windows are positioned with the
 * {@link DMDPositionController}, {@link TableDialogs#openDMDPositionDialog} selects the dialog.
 */
public class B2SDmdPositionController extends BasePrevNextController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final double VIEW_SCALE_MIN = 0.05;
  private static final double VIEW_SCALE_MAX = 6.0;
  private static final double VIEW_SCALE_STEP = 1.25;

  private static final int MIN_SIZE = 8;

  @FXML
  private Label titleLabel;
  @FXML
  private Label fileLabel;

  @FXML
  private TabPane tabPane;
  @FXML
  private Tab scoreViewTab;
  @FXML
  private Tab backglassTab;

  @FXML
  private HBox warningBox;
  @FXML
  private Label warningTitle;
  @FXML
  private Label warningText;
  @FXML
  private Button priorityBtn;

  @FXML
  private BorderPane parentpane;
  @FXML
  private ScrollPane canvasScrollPane;
  @FXML
  private Pane imagepane;
  @FXML
  private ImageView imageView;
  @FXML
  private VBox emptyPane;
  @FXML
  private Label emptyTitle;
  @FXML
  private Label emptyText;

  @FXML
  private Label zoomLabel;
  @FXML
  private Label positionLabel;

  @FXML
  private Label dmdHintLabel;
  @FXML
  private Button addBtn;
  @FXML
  private Button removeBtn;
  @FXML
  private Button detectBtn;

  @FXML
  private VBox positionPane;
  @FXML
  private Spinner<Integer> xSpinner;
  @FXML
  private Spinner<Integer> ySpinner;
  @FXML
  private Spinner<Integer> widthSpinner;
  @FXML
  private Spinner<Integer> heightSpinner;

  @FXML
  private ToggleButton ratioOff;
  @FXML
  private ToggleButton ratio16x9;
  @FXML
  private ToggleButton ratio2;
  @FXML
  private ToggleButton ratio3;
  @FXML
  private ToggleButton ratio4;
  @FXML
  private ToggleButton ratio8;

  @FXML
  private Button saveBtn;
  @FXML
  private Button saveCloseBtn;

  private final ProgressIndicator progressIndicator = new ProgressIndicator();
  private final ToggleGroup ratioGroup = new ToggleGroup();

  private BaseTableController<?, ? extends BaseGameModel> baseMgrController;
  private GameRepresentation game;

  /** null while loading */
  private B2SDmdLayout layout;
  /** the images of the current layout, the key is true for the DMD image */
  private final Map<Boolean, Image> images = new HashMap<>();
  /** incremented with every loaded game, so that late results of the previous one are ignored */
  private int loadId = 0;
  /** a request is running, nothing can be edited meanwhile */
  private boolean busy = false;
  /** values are set by the dialog, not by the user */
  private boolean updating = false;

  /** the boxes of the DMDs on the selected image */
  private final List<PositionResizer> dragBoxes = new ArrayList<>();
  private PositionResizer selectedBox;

  /** The zoom factor from image pixels to the canvas */
  private double viewScale = 1.0;
  /** When true, the canvas follows the size of the dialog */
  private boolean fitToView = true;

  /** saved backglasses, the other views are notified when the dialog is closed (reloading breaks prev/next) */
  private final Map<Integer, B2SDmdLayout> savedLayouts = new LinkedHashMap<>();

  //-------------------------------------- BasePrevNextController --

  @Override
  protected void openPrev() {
    open(baseMgrController.selectPreviousModel(m -> m.getGameId() > 0));
  }

  @Override
  protected void openNext() {
    open(baseMgrController.selectNextModel(m -> m.getGameId() > 0));
  }

  private void open(@Nullable BaseGameModel selection) {
    if (selection == null || selection.getGameId() == game.getId()) {
      return;
    }
    int id = beginLoading();
    JFXFuture.supplyAllAsync(
            () -> client.getGameService().getGame(selection.getGameId()),
            () -> TableDialogs.isPluginDmd(selection.getGameId()))
        .thenAcceptLater(objs -> {
          if (id != loadId) {
            return;
          }
          GameRepresentation nextGame = (GameRepresentation) objs[0];
          if (nextGame == null) {
            setGame(game, baseMgrController);
          }
          else if (Boolean.TRUE.equals(objs[1])) {
            setGame(nextGame, baseMgrController);
          }
          else {
            // a table of an emulator with the classic DMD windows
            headerController.getStage().close();
            Platform.runLater(() -> TableDialogs.openDMDPositionDialog(nextGame, baseMgrController));
          }
        })
        .onErrorLater(this::onLoadError);
  }

  @Override
  protected void onPrevious(ActionEvent e) {
    if (!busy && baseMgrController != null) {
      super.onPrevious(e);
    }
  }

  @Override
  protected void onNext(ActionEvent e) {
    if (!busy && baseMgrController != null) {
      super.onNext(e);
    }
  }

  @Override
  protected void autosave(@Nullable Runnable onSuccess) {
    // the backglass is only rewritten if something has been changed
    if (headerController.isDirty()) {
      save(onSuccess);
    }
    else if (onSuccess != null) {
      onSuccess.run();
    }
  }

  //-------------------------------------------------- Loading

  public void setGame(@NonNull GameRepresentation game, @Nullable BaseTableController<?, ? extends BaseGameModel> baseMgrController) {
    this.game = game;
    this.baseMgrController = baseMgrController;

    boolean navigation = baseMgrController != null;
    prevButton.setVisible(navigation);
    nextButton.setVisible(navigation);
    autosaveCheckbox.setVisible(navigation);
    saveBtn.setVisible(navigation);

    int id = beginLoading();
    titleLabel.setText(game.getGameDisplayName());
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().getDmdLayout(game.getId()))
        .thenAcceptLater(result -> {
          if (id == loadId) {
            busy = false;
            setLayout(result);
            showTab(getInitialTab());
          }
        })
        .onErrorLater(this::onLoadError);
  }

  private int beginLoading() {
    loadId++;
    busy = true;
    layout = null;
    images.clear();
    clearBoxes();
    setDialogDirty(false);
    titleLabel.setText(Messages.get("tables.dmd_position.loading"));
    fileLabel.setText("--");
    updating = true;
    ratioOff.setSelected(true);
    updating = false;
    setVisible(warningBox, false);
    dmdHintLabel.setText("");
    parentpane.setCenter(progressIndicator);
    updateControls();
    return loadId;
  }

  private void onLoadError(Throwable e) {
    LOG.error("Error loading the DMD layout: {}", e.getMessage());
    busy = false;
    titleLabel.setText(game.getGameDisplayName());
    showEmpty("tables.b2s_dmd.load_failed", null);
    updateControls();
    WidgetFactory.showAlert(headerController.getStage(), Messages.get("dialog.getting_dmd_information_failed"), e.getMessage());
  }

  private void setLayout(@NonNull B2SDmdLayout layout) {
    this.layout = layout;
    fileLabel.setText(layout.getFileName() != null ? layout.getFileName() : "--");
    setDialogDirty(false);
  }

  /**
   * The ScoreView is the usual place, the backglass only if it is the only one with a DMD or an image
   */
  private Tab getInitialTab() {
    boolean onBackglass = !layout.getDisplays().isEmpty() && layout.getDisplays().stream().noneMatch(B2SDmdDisplay::isScoreView);
    return onBackglass || (!hasImage(true) && hasImage(false)) ? backglassTab : scoreViewTab;
  }

  private void showTab(Tab tab) {
    if (tabPane.getSelectionModel().getSelectedItem() == tab) {
      refreshTab();
    }
    else {
      tabPane.getSelectionModel().select(tab);
    }
  }

  private boolean isScoreView() {
    return tabPane.getSelectionModel().getSelectedItem() != backglassTab;
  }

  private int getImageWidth(boolean scoreView) {
    return scoreView ? layout.getDmdWidth() : layout.getBackglassWidth();
  }

  private int getImageHeight(boolean scoreView) {
    return scoreView ? layout.getDmdHeight() : layout.getBackglassHeight();
  }

  private boolean hasImage(boolean scoreView) {
    return getImageWidth(scoreView) > 0 && getImageHeight(scoreView) > 0;
  }

  /**
   * A DMD can be placed on the selected image
   */
  private boolean isEditable() {
    return layout != null && layout.getFileName() != null && !layout.isB2sPro() && hasImage(isScoreView());
  }

  private void refreshTab() {
    clearBoxes();
    if (layout == null) {
      return;
    }
    refreshWarning();

    boolean scoreView = isScoreView();
    if (!isEditable()) {
      if (layout.getFileName() == null) {
        showEmpty("tables.b2s_dmd.no_backglass", "tables.b2s_dmd.no_backglass_text");
      }
      else if (layout.isB2sPro()) {
        showEmpty("tables.b2s_dmd.b2spro", "tables.b2s_dmd.b2spro_text");
      }
      else if (scoreView) {
        showEmpty("tables.b2s_dmd.no_dmd_image", "tables.b2s_dmd.no_dmd_image_text");
      }
      else {
        showEmpty("tables.b2s_dmd.no_backglass_image", null);
      }
      updateControls();
      return;
    }

    Image image = images.get(scoreView);
    if (image != null) {
      showImage(image);
      return;
    }

    int id = loadId;
    parentpane.setCenter(progressIndicator);
    updateControls();
    B2SDmdLayout current = layout;
    JFXFuture.supplyAsync(() -> loadImage(current, scoreView))
        .thenAcceptLater(loaded -> {
          if (id == loadId) {
            images.put(scoreView, loaded);
            if (isScoreView() == scoreView) {
              showImage(loaded);
            }
          }
        })
        .onErrorLater(e -> {
          if (id == loadId && isScoreView() == scoreView) {
            LOG.error("Error loading the image of {}: {}", current.getFileName(), e.getMessage());
            showEmpty("tables.b2s_dmd.load_failed", null);
            updateControls();
          }
        });
  }

  private static Image loadImage(B2SDmdLayout layout, boolean scoreView) {
    String url = scoreView ? client.getBackglassServiceClient().getDirectB2sDmdUrl(layout.getEmulatorId(), layout.getFileName())
        : client.getBackglassServiceClient().getDirectB2sBackgroundUrl(layout.getEmulatorId(), layout.getFileName());
    try (InputStream in = URI.create(url).toURL().openStream()) {
      Image image = new Image(in);
      if (image.isError()) {
        throw new IOException("Unsupported image", image.getException());
      }
      return image;
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private void showEmpty(@NonNull String titleKey, @Nullable String textKey) {
    emptyTitle.setText(Messages.get(titleKey));
    emptyText.setText(textKey != null ? Messages.get(textKey) : "");
    setVisible(emptyText, textKey != null);
    parentpane.setCenter(emptyPane);
  }

  private void showImage(Image image) {
    imageView.setImage(image);
    parentpane.setCenter(canvasScrollPane);
    if (fitToView) {
      viewScale = computeFitScale();
    }
    applyViewScale();
    loadBoxes(null);
    // allow direct interaction by key on the boxes
    imagepane.requestFocus();
  }

  /**
   * The DMD is placed correctly but not visible: ScoreView hidden for the table, disabled or drawn by Nixie. Or the
   * ScoreView is hidden for the table and there is no DMD on the backglass either.
   */
  private void refreshWarning() {
    boolean relevant = isScoreView() && isEditable();
    boolean hiddenForTable = relevant && layout.isScoreViewHidden();
    boolean disabled = relevant && !hiddenForTable && !layout.isScoreViewEnabled();
    boolean hidden = relevant && !hiddenForTable && !disabled && !layout.isB2sBeforeNixie();
    boolean noDmd = !isScoreView() && isEditable() && layout.isScoreViewHidden() && layout.getNbScores() == 0
        && layout.getDisplays().stream().allMatch(B2SDmdDisplay::isScoreView);
    if (hiddenForTable) {
      warningTitle.setText(Messages.get("tables.b2s_dmd.scoreview_hidden"));
      warningText.setText(Messages.get("tables.b2s_dmd.scoreview_hidden_text"));
    }
    else if (noDmd) {
      warningTitle.setText(Messages.get("tables.b2s_dmd.no_visible_dmd"));
      warningText.setText(Messages.get("tables.b2s_dmd.no_visible_dmd_text"));
    }
    else if (disabled) {
      warningTitle.setText(Messages.get("tables.b2s_dmd.scoreview_disabled"));
      warningText.setText(Messages.get("tables.b2s_dmd.scoreview_disabled_text"));
    }
    else if (hidden) {
      warningTitle.setText(Messages.get("tables.b2s_dmd.nixie"));
      warningText.setText(Messages.get(layout.isTablePriorities() ? "tables.b2s_dmd.nixie_text_table" : "tables.b2s_dmd.nixie_text"));
    }
    boolean estimated = relevant && !hiddenForTable && !disabled && !hidden && isEstimated();
    if (estimated) {
      boolean uncertain = layout.getDisplays().stream().filter(B2SDmdDisplay::isEstimated).allMatch(B2SDmdDisplay::isUncertain);
      warningTitle.setText(Messages.get(uncertain ? "tables.b2s_dmd.uncertain" : "tables.b2s_dmd.estimated"));
      warningText.setText(Messages.get(uncertain ? "tables.b2s_dmd.uncertain_text" : "tables.b2s_dmd.estimated_text"));
    }
    setVisible(priorityBtn, hidden);
    setVisible(warningBox, hiddenForTable || noDmd || disabled || hidden || estimated);
  }

  /**
   * The position of a DMD was not clearly detected and has not been saved by the user yet
   */
  private boolean isEstimated() {
    return layout != null && layout.getDisplays().stream().anyMatch(B2SDmdDisplay::isEstimated);
  }

  private static void setVisible(Node node, boolean visible) {
    node.setVisible(visible);
    node.setManaged(visible);
  }

  //-------------------------------------------------- Boxes

  private void clearBoxes() {
    selectedBox = null;
    for (PositionResizer box : dragBoxes) {
      box.removeFromPane(imagepane);
    }
    dragBoxes.clear();
    bindPositionLabel(null);
  }

  /**
   * Creates the boxes of the selected image and selects the given DMD, the first one if null
   */
  private void loadBoxes(@Nullable B2SDmdDisplay selection) {
    clearBoxes();
    boolean scoreView = isScoreView();
    PositionResizer toSelect = null;
    for (B2SDmdDisplay display : layout.getDisplays()) {
      if (display.isScoreView() == scoreView) {
        PositionResizer box = createBox(display);
        if (toSelect == null || display == selection) {
          toSelect = box;
        }
      }
    }
    if (toSelect != null) {
      toSelect.select();
    }
    updateControls();
  }

  private PositionResizer createBox(B2SDmdDisplay display) {
    PositionResizer box = new PositionResizer();
    box.addToPane(imagepane);
    dragBoxes.add(box);

    box.setZoom(viewScale);
    box.setWidth(Math.max(MIN_SIZE, display.getWidth()));
    box.setHeight(Math.max(MIN_SIZE, display.getHeight()));
    box.setX(display.getX());
    box.setY(display.getY());
    box.setBounds(0, 0, getImageWidth(display.isScoreView()), getImageHeight(display.isScoreView()));
    box.setAspectRatio(getAspectRatio().getValue());
    box.setUserData(display);

    box.xProperty().addListener((obs, o, v) -> updateDisplay(display, () -> display.setX(v)));
    box.yProperty().addListener((obs, o, v) -> updateDisplay(display, () -> display.setY(v)));
    box.widthProperty().addListener((obs, o, v) -> updateDisplay(display, () -> display.setWidth(v)));
    box.heightProperty().addListener((obs, o, v) -> updateDisplay(display, () -> display.setHeight(v)));

    box.selectProperty().addListener((obs, o, selected) -> {
      if (selected) {
        selectedBox = box;
        configureSpinner(xSpinner, box.xProperty(), box.xMinProperty(), box.xMaxProperty());
        configureSpinner(ySpinner, box.yProperty(), box.yMinProperty(), box.yMaxProperty());
        configureSpinner(widthSpinner, box.widthProperty(), box.widthMinProperty(), box.widthMaxProperty());
        configureSpinner(heightSpinner, box.heightProperty(), box.heightMinProperty(), box.heightMaxProperty());
        bindPositionLabel(box);
      }
      else if (selectedBox == box) {
        selectedBox = null;
        bindPositionLabel(null);
      }
      updateControls();
    });
    return box;
  }

  private void updateDisplay(B2SDmdDisplay display, Runnable update) {
    if (layout != null && layout.getDisplays().contains(display)) {
      update.run();
      setDialogDirty(true);
    }
  }

  private void configureSpinner(Spinner<Integer> spinner, ObjectProperty<Integer> property,
                                ReadOnlyObjectProperty<Integer> minProperty, ReadOnlyObjectProperty<Integer> maxProperty) {
    IntegerSpinnerValueFactory factory = new IntegerSpinnerValueFactory(minProperty.get(), maxProperty.get());
    spinner.setValueFactory(factory);
    spinner.setEditable(true);
    factory.valueProperty().bindBidirectional(property);
    factory.minProperty().bind(minProperty);
    factory.maxProperty().bind(maxProperty);
  }

  /**
   * Shows size, position and ratio of the selected box in the status bar of the canvas
   */
  private void bindPositionLabel(@Nullable PositionResizer box) {
    positionLabel.textProperty().unbind();
    if (box == null) {
      positionLabel.setText("");
      return;
    }
    positionLabel.textProperty().bind(Bindings.createStringBinding(() -> {
      int w = box.getWidth();
      int h = box.getHeight();
      String ratio = h > 0 ? String.format(Locale.ROOT, "%.2f", (double) w / h) : "-";
      return Messages.get("tables.dmd_position.position_info", String.valueOf(w), String.valueOf(h),
          String.valueOf(box.getX()), String.valueOf(box.getY()), ratio);
    }, box.xProperty(), box.yProperty(), box.widthProperty(), box.heightProperty()));
  }

  private DMDAspectRatio getAspectRatio() {
    Toggle toggle = ratioGroup.getSelectedToggle();
    return toggle != null ? (DMDAspectRatio) toggle.getUserData() : DMDAspectRatio.ratioOff;
  }

  private void updateControls() {
    boolean ready = !busy && isEditable() && images.containsKey(isScoreView());
    boolean selected = ready && selectedBox != null;
    imagepane.setDisable(!ready);
    addBtn.setDisable(!ready);
    removeBtn.setDisable(!selected);
    detectBtn.setDisable(!selected);
    positionPane.setDisable(!selected);
    // removed DMDs of the other image can be saved too
    boolean savable = !busy && layout != null && layout.getFileName() != null && !layout.isB2sPro();
    saveBtn.setDisable(!savable);
    saveCloseBtn.setDisable(!savable);
    prevButton.setDisable(busy);
    nextButton.setDisable(busy);
    priorityBtn.setDisable(busy);

    if (ready) {
      String key = !dragBoxes.isEmpty() ? "tables.b2s_dmd.dmd_hint"
          : layout.getNbScores() > 0 ? "tables.b2s_dmd.no_dmd_scores" : "tables.b2s_dmd.no_dmd";
      dmdHintLabel.setText(Messages.get(key));
    }
    else {
      dmdHintLabel.setText("");
    }
  }

  //-------------------------------------------------- Actions

  /**
   * Adds a DMD on the detected area, centered on the image if none was found
   */
  @FXML
  private void onAdd() {
    boolean scoreView = isScoreView();
    double ratio = getDetectionRatio();
    detect(scoreView, ratio, area -> {
      B2SDmdDisplay display = area;
      if (display == null) {
        int imageWidth = getImageWidth(scoreView);
        int imageHeight = getImageHeight(scoreView);
        int width = (int) Math.min(imageWidth, imageHeight * ratio);
        int height = (int) (width / ratio);
        display = new B2SDmdDisplay(B2SDmdDisplay.NEW, scoreView, (imageWidth - width) / 2, (imageHeight - height) / 2, width, height);
      }
      layout.getDisplays().add(display);
      setDialogDirty(true);
      refreshWarning();
      loadBoxes(display);
    });
  }

  @FXML
  private void onRemove() {
    if (selectedBox != null) {
      layout.getDisplays().remove((B2SDmdDisplay) selectedBox.getUserData());
      setDialogDirty(true);
      refreshWarning();
      loadBoxes(null);
    }
  }

  @FXML
  private void onDetect() {
    if (selectedBox == null) {
      return;
    }
    B2SDmdDisplay display = (B2SDmdDisplay) selectedBox.getUserData();
    detect(display.isScoreView(), getDetectionRatio(), area -> {
      if (area == null) {
        WidgetFactory.showInformation(headerController.getStage(), Messages.get("tables.b2s_dmd.not_detected"),
            Messages.get("tables.b2s_dmd.not_detected_text"));
        return;
      }
      display.setX(area.getX());
      display.setY(area.getY());
      display.setWidth(area.getWidth());
      display.setHeight(area.getHeight());
      setDialogDirty(true);
      loadBoxes(display);
    });
  }

  private double getDetectionRatio() {
    DMDAspectRatio ratio = getAspectRatio();
    return ratio.isKeepRatio() ? ratio.getValue() : layout.getDisplayRatio();
  }

  private void detect(boolean scoreView, double ratio, Consumer<@Nullable B2SDmdDisplay> consumer) {
    int id = loadId;
    int gameId = game.getId();
    setBusy(true);
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().detectDmdArea(gameId, scoreView, ratio))
        .thenAcceptLater(area -> {
          if (id == loadId) {
            setBusy(false);
            consumer.accept(area);
          }
        })
        .onErrorLater(e -> {
          if (id == loadId) {
            setBusy(false);
            WidgetFactory.showAlert(headerController.getStage(), Messages.get("common.error"), e.getMessage());
          }
        });
  }

  @FXML
  private void onCenterX() {
    if (selectedBox != null) {
      selectedBox.centerHorizontally();
    }
  }

  /**
   * Changes the renderer priorities in the VPinballX.ini, or in the ini of the table if it sets them. The unsaved changes of the dialog are kept
   */
  @FXML
  private void onPriority() {
    int id = loadId;
    int emulatorId = layout.getEmulatorId();
    int gameId = game.getId();
    setBusy(true);
    JFXFuture.supplyAsync(() -> {
          client.getVpxService().prioritizeB2SOnScoreView(emulatorId, gameId);
          return client.getVpxService().getScoreViewCheck(emulatorId, gameId);
        })
        .thenAcceptLater(check -> {
          if (id == loadId) {
            setBusy(false);
            layout.setScoreViewEnabled(check.isEnabled());
            layout.setB2sBeforeNixie(check.hasB2SBeforeNixie());
            refreshWarning();
          }
        })
        .onErrorLater(e -> {
          if (id == loadId) {
            setBusy(false);
            WidgetFactory.showAlert(headerController.getStage(), Messages.get("common.error"), e.getMessage());
          }
        });
  }

  private void setBusy(boolean busy) {
    this.busy = busy;
    // the other tab would replace the boxes the running request refers to
    tabPane.setDisable(busy);
    updateControls();
  }

  @FXML
  private void onSaveClick() {
    save(null);
  }

  @FXML
  private void onSaveCloseClick() {
    if (isEstimated()) {
      // confirms the position, even if it has not been changed
      save(() -> headerController.getStage().close());
    }
    else {
      autosave(() -> headerController.getStage().close());
    }
  }

  @FXML
  private void onCancelClick() {
    headerController.getStage().close();
  }

  private void save(@Nullable Runnable onSuccess) {
    if (busy || layout == null || layout.getFileName() == null || layout.isB2sPro()) {
      return;
    }
    int id = loadId;
    B2SDmdLayout toSave = layout;
    LOG.info("Saving the DMDs of {}: {}", toSave.getFileName(), toSave.getDisplays());
    setBusy(true);
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().saveDmdLayout(toSave))
        .thenAcceptLater(saved -> {
          savedLayouts.put(saved.getGameId(), saved);
          if (id != loadId) {
            return;
          }
          setBusy(false);
          // the DMDs have new indexes
          setLayout(saved);
          if (onSuccess != null) {
            onSuccess.run();
          }
          else {
            refreshTab();
          }
        })
        .onErrorLater(e -> {
          if (id == loadId) {
            setBusy(false);
          }
          WidgetFactory.showAlert(headerController.getStage(), Messages.get("dialog.cannot_save_dmd_position"), e.getMessage());
        });
  }

  /**
   * To be called when the dialog has been closed
   */
  public void notifyChanges() {
    for (B2SDmdLayout saved : savedLayouts.values()) {
      BackglassManagerControllerUtils.notifyChange(saved.getEmulatorId(), saved.getFileName(), saved.getGameId());
    }
    savedLayouts.clear();
  }

  //-------------------------------------------------- Zoom

  @FXML
  private void onZoomIn() {
    setViewScale(viewScale * VIEW_SCALE_STEP);
  }

  @FXML
  private void onZoomOut() {
    setViewScale(viewScale / VIEW_SCALE_STEP);
  }

  @FXML
  private void onZoomFit() {
    fitToView = true;
    viewScale = computeFitScale();
    applyViewScale();
  }

  private void setViewScale(double scale) {
    fitToView = false;
    viewScale = Math.clamp(scale, VIEW_SCALE_MIN, VIEW_SCALE_MAX);
    applyViewScale();
  }

  private double computeFitScale() {
    Bounds viewport = canvasScrollPane.getViewportBounds();
    if (!isEditable() || viewport.getWidth() <= 0 || viewport.getHeight() <= 0) {
      return viewScale;
    }
    double scale = Math.min((viewport.getWidth() - 2) / getImageWidth(isScoreView()), (viewport.getHeight() - 2) / getImageHeight(isScoreView()));
    return Math.clamp(scale, VIEW_SCALE_MIN, VIEW_SCALE_MAX);
  }

  private void applyViewScale() {
    if (!isEditable()) {
      return;
    }
    imageView.setFitWidth(getImageWidth(isScoreView()) * viewScale);
    imageView.setFitHeight(getImageHeight(isScoreView()) * viewScale);
    for (PositionResizer box : dragBoxes) {
      box.setZoom(viewScale);
    }
    zoomLabel.setText(Math.round(viewScale * 100) + "%");
  }

  //--------------------------------------------------

  @Override
  public void onKeyPressed(KeyEvent ke) {
    if (!busy && selectedBox != null && selectedBox.keyPressed(ke)) {
      ke.consume();
      return;
    }
    super.onKeyPressed(ke);
  }

  @Override
  public void onDialogCancel() {
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    for (Node node : List.of(prevButton, nextButton, autosaveCheckbox, saveBtn)) {
      node.managedProperty().bind(node.visibleProperty());
    }

    // only in the bottom to be created by the FXML, it replaces the canvas in the center
    parentpane.setBottom(null);

    ratioOff.setUserData(DMDAspectRatio.ratioOff);
    ratio16x9.setUserData(DMDAspectRatio.ratio16x9);
    ratio2.setUserData(DMDAspectRatio.ratio2x1);
    ratio3.setUserData(DMDAspectRatio.ratio3x1);
    ratio4.setUserData(DMDAspectRatio.ratio4x1);
    ratio8.setUserData(DMDAspectRatio.ratio8x1);
    ratioGroup.getToggles().addAll(ratioOff, ratio16x9, ratio2, ratio3, ratio4, ratio8);
    ratioOff.setSelected(true);
    SegmentedToggles.keepSelected(ratioOff, ratio16x9, ratio2, ratio3, ratio4, ratio8);
    ratioGroup.selectedToggleProperty().addListener((obs, o, toggle) -> {
      if (toggle != null && !updating) {
        dragBoxes.forEach(box -> box.setAspectRatio(getAspectRatio().getValue()));
      }
    });

    tabPane.getSelectionModel().selectedItemProperty().addListener((obs, o, tab) -> refreshTab());

    // follow the dialog size unless the user zoomed manually
    canvasScrollPane.viewportBoundsProperty().addListener((obs, o, viewport) -> {
      if (fitToView && viewport.getWidth() > 0 && viewport.getHeight() > 0) {
        viewScale = computeFitScale();
        applyViewScale();
      }
    });
    canvasScrollPane.addEventFilter(ScrollEvent.SCROLL, e -> {
      if (e.isControlDown() && e.getDeltaY() != 0) {
        if (e.getDeltaY() > 0) {
          onZoomIn();
        }
        else {
          onZoomOut();
        }
        e.consume();
      }
    });
    // the ScrollPane would consume arrows and page keys
    canvasScrollPane.addEventFilter(KeyEvent.KEY_PRESSED, ke -> {
      KeyCode code = ke.getCode();
      if (code.isArrowKey() || code == KeyCode.PAGE_UP || code == KeyCode.PAGE_DOWN) {
        onKeyPressed(ke);
        ke.consume();
      }
    });

    JFXFuture.supplyAsync(() -> client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class))
        .thenAcceptLater(uiSettings -> {
          autosaveCheckbox.setSelected(uiSettings.isAutoSaveDmdPosition());
          autosaveCheckbox.selectedProperty().addListener((obs, o, v) -> {
            UISettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS);
            settings.setAutoSaveDmdPosition(v);
            client.getPreferenceService().setJsonPreference(settings);
          });
        });
  }
}
