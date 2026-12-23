package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import de.mephisto.vpin.restclient.dmd.DMDAspectRatio;
import de.mephisto.vpin.restclient.dmd.DMDInfo;
import de.mephisto.vpin.restclient.dmd.DMDInfoZone;
import de.mephisto.vpin.restclient.dmd.DMDType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.backglassmanager.BackglassManagerControllerUtils;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.panels.BaseGameModel;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.util.FileDragEventHandler;
import de.mephisto.vpin.ui.util.PositionResizer;
import de.mephisto.vpin.ui.util.SegmentedToggles;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.scene.control.*;
import javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.*;
import java.util.function.Function;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class DMDPositionController extends BasePrevNextController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final Debouncer debouncer = new Debouncer();

  /** Combo value for scaling options that are not set */
  private static final String SCALING_DEFAULT = "";

  private BaseTableController<?, ? extends BaseGameModel> baseMgrController;

  @FXML
  private Label titleLabel;

  @FXML
  private TabPane tabPane;
  @FXML
  private Tab playfieldTab;
  @FXML
  private Tab backglassTab;
  @FXML
  private Tab dmdTab;

  @FXML
  private Label romLabel;
  @FXML
  private Label tablePositionLabel;
  @FXML
  private ComboBox<DMDType> DMDTypeCombo;

  @FXML
  private ToggleButton ratioOff;
  @FXML
  private ToggleButton ratio3;
  @FXML
  private ToggleButton ratio4;
  @FXML
  private ToggleButton ratio8;

  @FXML
  private ToggleButton radioOnBackglass;
  @FXML
  private ToggleButton radioOnB2sDMD;
  @FXML
  private ToggleButton radioOnPlayfield;

  @FXML
  private HBox disablePane;
  @FXML
  private CheckBox disableViaMameCheckbox;
  @FXML
  private CheckBox disableViaIniCheckbox;

  @FXML
  private VBox backglassScorePane;
  @FXML
  private CheckBox disableBGScoreCheckbox;
  @FXML
  private Button resetToScoresBtn;

  @FXML
  private VBox scalingPane;
  @FXML
  private ComboBox<String> scaleToHdCombo;
  @FXML
  private ComboBox<String> scalerModeCombo;

  @FXML
  private HBox romPane;
  @FXML
  private GridPane spinnersPane;
  @FXML
  private VBox radioOnPane;
  @FXML
  private VBox ratiosPane;
  @FXML
  private GridPane autoPositionPane;

  @FXML
  private Spinner<Integer> xSpinner;
  @FXML
  private Spinner<Integer> ySpinner;
  @FXML
  private Spinner<Integer> widthSpinner;
  @FXML
  private Spinner<Integer> heightSpinner;

  @FXML
  private Spinner<Integer> marginSpinner;

  @FXML
  private Button autoPositionBtn;
  @FXML
  private Button centerXBtn;

  @FXML
  private Button saveLocallyBtn;
  @FXML
  private Button saveCloseLocallyBtn;
  @FXML
  private Button saveGloballyBtn;

  @FXML
  private BorderPane parentpane;
  @FXML
  private ScrollPane canvasScrollPane;
  @FXML
  private Pane imagepane;

  @FXML
  private Label zoomLabel;
  @FXML
  private Label positionLabel;

  private VPinScreen loadedVpinScreen;

  private ProgressIndicator progressIndicator = new ProgressIndicator();

  @FXML
  private ImageView fullDMDImage;
  /** The zoom factor of the image from screenres to ImageView */
  private double zoom = 1.0;
  /** The bounding box of the image */
  private BoundingBox bounds;

  private static final double VIEW_SCALE_MIN = 0.25;
  private static final double VIEW_SCALE_MAX = 6.0;
  private static final double VIEW_SCALE_STEP = 1.25;

  /** The size of the screen displayed in the canvas, in screen pixels */
  private double screenWidth = 1024.0;
  /** The size of the canvas when not zoomed, the screen fitted into 1024x768 */
  private double baseFitWidth = 1024.0;
  private double baseFitHeight = 768.0;
  /** The user zoom factor applied on top of the base canvas size */
  private double viewScale = 1.0;
  /** When true, the canvas follows the size of the dialog */
  private boolean fitToView = true;

  @FXML
  private VBox noFullDMDPane;
  @FXML
  private VBox uploadFullDMDImagePane;
  @FXML
  private VBox activateFullDMDImagePane;
  @FXML
  private VBox useFullDMDMediaPane;

  @FXML
  private Rectangle emptyImage;

  private GameRepresentation game;

  private DirectB2sScreenRes screenres;

  private List<PositionResizer> dragBoxes = new ArrayList<>();

  private DMDInfo dmdinfo;

  private DMDInfoZone selectedZone;

  private ToggleGroup ratioRadioGroup;
  
  //-------------------------------------- BaseNextPrevController --
 
  @Override
  protected void openPrev() {
    clearGame();
    BaseGameModel selection = baseMgrController.selectPreviousModel(m -> m.getGameId() > 0);
    if (selection != null) {
      switchGame(selection.getGameId());
    }
  }

  @Override
  protected void openNext() {
    clearGame();
    BaseGameModel selection = baseMgrController.selectNextModel(m -> m.getGameId() > 0);
    if (selection != null) {
      switchGame(selection.getGameId());
    }
  }

  @Override
  protected void autosave(@NonNull Runnable onSuccess) {
    onSaveClick(true, onSuccess);
  }

  //-------------------------------------------------

  /**
   * Start the spinning indicator OR Stop spinning and display the image back
   */
  public void setWait(boolean on) {
    parentpane.setCenter(on ? progressIndicator : canvasScrollPane);
  }

  private void clearGame() {
    titleLabel.setText(Messages.get("tables.dmd_position.loading"));
    romLabel.setText("--");
    tablePositionLabel.setText("");
    DMDTypeCombo.setValue(null);
    disableAll();
    loadImage(null, false);
    loadDragBoxes(null, false);
    setDialogDirty(false);
  }

  private void switchGame(int gameId) {
    JFXFuture.supplyAllAsync(
      () -> client.getGameService().getGame(gameId),
      () -> TableDialogs.isPluginDmd(gameId))
    .thenAcceptLater(objs -> {
      GameRepresentation game = (GameRepresentation) objs[0];
      if (game != null && Boolean.TRUE.equals(objs[1])) {
        // a table of an emulator with the DMD of the VPX 10.9 plugins
        headerController.getStage().close();
        Platform.runLater(() -> TableDialogs.openDMDPositionDialog(game, baseMgrController));
      }
      else if (game != null) {
        setGame(game, baseMgrController);
      }
    });
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSaveGloballyClick(ActionEvent e) {
    onSaveClick(false, null);
  }

  @FXML
  private void onSaveLocallyClick(ActionEvent e) {
    onSaveClick(true, null);
  }

  @FXML
  private void onSaveCloseLocallyClick(ActionEvent e) {
    onSaveClick(true, () -> {
      Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
      stage.close();
    });
  }

  private void onSaveClick(boolean locally, @Nullable Runnable onSuccess) {
    JFXFuture.runAsync(() -> {
          DMDInfo dmdinfo = fillDmdInfo();
          dmdinfo.setLocallySaved(locally);
          LOG.info("Saving dmdinfo for game {} : {}", game.getGameFileName(), dmdinfo);
          client.getDmdPositionService().saveDMDInfo(dmdinfo);
        })
        .thenLater(() -> {
          setDialogDirty(false);
          if (onSuccess != null) {
            onSuccess.run();
          }
        })
        .onErrorLater(e -> {
          WidgetFactory.showAlert(headerController.getStage(), Messages.get("dialog.cannot_save_dmd_position"), e.getMessage());
        });
  }

  @Override
  public void onKeyPressed(KeyEvent ke) {
    for (PositionResizer dragBox : dragBoxes) {
      if (dragBox.keyPressed(ke)) {
        ke.consume();
        return;
      }
    }
    // else process dialog keys
    super.onKeyPressed(ke);
  }

  @FXML
  private void onAutoPosition() {
    if (selectedZone != null) {
      LOG.info("Autoposition dmdinfo for game {}", game.getGameFileName());
      // set the margin for auto positioning
      selectedZone.setMargin(marginSpinner.getValue());
      selectedZone.setOnScreen(loadedVpinScreen);

      disableAll();
      JFXFuture.supplyAsync(() -> client.getDmdPositionService().autoPositionDMDInfo(dmdinfo.getGameId(), selectedZone))
          .thenAcceptLater(newZone -> setDmdInfoZone(selectedZone, newZone));
    }
  }

  @FXML
  private void onResetToScores() {
    DMDInfo movedDmdinfo = fillDmdInfo();
    LOG.info("Reseting Zones to Scores positionsfor game {}", game.getGameFileName());
    disableAll();
    JFXFuture.supplyAsync(() -> client.getDmdPositionService().resetToScores(movedDmdinfo))
        .thenAcceptLater(dmd -> setDmdInfo(dmd, false, true));
  }

  @FXML
  private void onCenterX() {
    for (PositionResizer dragBox : dragBoxes) {
      if (dragBox.isSelected()) {
        dragBox.centerHorizontally();
      }
    }
  }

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

  /**
   * The view scale so that the whole screen fits into the visible area of the canvas
   */
  private double computeFitScale() {
    Bounds viewport = canvasScrollPane.getViewportBounds();
    if (viewport.getWidth() <= 0 || viewport.getHeight() <= 0) {
      // not laid out yet
      return viewScale;
    }
    // keep a small margin so that no scrollbar is triggered by the border of the empty image
    double scale = Math.min((viewport.getWidth() - 2) / baseFitWidth, (viewport.getHeight() - 2) / baseFitHeight);
    return Math.clamp(scale, VIEW_SCALE_MIN, VIEW_SCALE_MAX);
  }

  /**
   * Resize the canvas and re-project the drag boxes. Only the display changes,
   * the positions of the boxes are kept in screen coordinates.
   */
  private void applyViewScale() {
    double fitWidth = baseFitWidth * viewScale;
    double fitHeight = baseFitHeight * viewScale;
    this.zoom = fitWidth / screenWidth;

    fullDMDImage.setFitWidth(fitWidth);
    fullDMDImage.setFitHeight(fitHeight);
    emptyImage.setWidth(fitWidth);
    emptyImage.setHeight(fitHeight);
    for (PositionResizer dragBox : dragBoxes) {
      dragBox.setZoom(zoom);
    }
    zoomLabel.setText(Math.round(zoom * 100) + "%");
  }

  @FXML
  private void onFullDMDFileSelect(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();

    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_dmd_image"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("dialog.filter_image"), "*.png", "*.jpg", "*.jpeg"));

    File selection = fileChooser.showOpenDialog(stage);
    if (selection != null) {
      updateDMDImage(selection);
    }
  }

  private void updateDMDImage(File selection) {
    File folder = new File(game.getGameFileName()).getParentFile();
    // use the name of the active backglass, it may be named after the table's folder and be a .directb2s or a .B2SPro
    String b2sName = game.getDirectB2SPath() != null ? new File(game.getDirectB2SPath()).getName() :
        FilenameUtils.getBaseName(game.getGameFileName()) + ".directb2s";
    String directB2SFilename = new File(folder, b2sName).toString();
    BackglassManagerControllerUtils.updateDMDImage(game.getEmulatorId(), directB2SFilename, game, selection);
    loadImage(loadedVpinScreen, true);
  }

  @FXML
  private void onActivateDMDImageSelect(ActionEvent event) {
    doPerformImageAction(dmd -> {
        DirectB2STableSettings tableSettings = client.getBackglassServiceClient().getTableSettings(dmd.getGameId());
        tableSettings.setHideB2SDMD(false);
        client.getBackglassServiceClient().saveTableSettings(dmd.getGameId(), tableSettings);
        return dmd;
      }, true);
  }

  @FXML
  private void onFullDMDMediaUse() {
    doPerformImageAction(dmd -> client.getDmdPositionService().useFrontendFullDMDMedia(dmd), false);
  }

  @FXML
  private void onFullDMDMediaGrab() {
    doPerformImageAction(dmd -> client.getDmdPositionService().grabFrontendFullDMDMedia(dmd), true);
  }

  private void doPerformImageAction(Function<DMDInfo, DMDInfo> action, boolean notifyTableChange) {
    DMDInfo movedDmdinfo = fillDmdInfo();
    disableAll();
    setWait(true);
    JFXFuture.supplyAsync(() -> action.apply(movedDmdinfo))
        .thenAcceptLater(dmd -> {
          setWait(false);
          setDmdInfo(dmd, false, false);
          loadImage(loadedVpinScreen, true);

          // also notify other components
          if (notifyTableChange) {
            EventManager.getInstance().notifyTableChange(dmd.getGameId(), null);
          }
        });
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    // listener on tab selection
    this.tabPane.getSelectionModel().selectedItemProperty().addListener((ov, oldT, newT) -> {
      VPinScreen selectedScreen = tabToScreen(newT);
      selectTab(selectedScreen, false);
    });

    saveLocallyBtn.managedProperty().bindBidirectional(saveLocallyBtn.visibleProperty());
    saveCloseLocallyBtn.managedProperty().bindBidirectional(saveCloseLocallyBtn.visibleProperty());
    saveGloballyBtn.managedProperty().bindBidirectional(saveGloballyBtn.visibleProperty());
    saveLocallyBtn.setVisible(false);
    saveCloseLocallyBtn.setVisible(false);
    saveGloballyBtn.setVisible(false);

    // create a toggle group
    ratioRadioGroup = new ToggleGroup();
    ratioOff.setToggleGroup(ratioRadioGroup);
    ratioOff.setUserData(DMDAspectRatio.ratioOff);
    ratio3.setToggleGroup(ratioRadioGroup);
    ratio3.setUserData(DMDAspectRatio.ratio3x1);
    ratio4.setToggleGroup(ratioRadioGroup);
    ratio4.setUserData(DMDAspectRatio.ratio4x1);
    ratio8.setToggleGroup(ratioRadioGroup);
    ratio8.setUserData(DMDAspectRatio.ratio8x1);

    ratioOff.setSelected(true);
    SegmentedToggles.keepSelected(ratioOff, ratio3, ratio4, ratio8);
    ratioRadioGroup.selectedToggleProperty().addListener(new ChangeListener<Toggle>() {
      @Override
      public void changed(ObservableValue<? extends Toggle> observable, Toggle oldValue, Toggle newValue) {
        if(newValue != null) {
          DMDAspectRatio aspectRatio = (DMDAspectRatio) newValue.getUserData();
          for (PositionResizer dragBox : dragBoxes) {
            dragBox.setAspectRatio(aspectRatio.getValue());
          }
        }
        setDialogDirty(true);
      }
    });

    // add a selector in the pane to draw a rectangle.
    //new DMDPositionSelection(imagepane, area, ratioProperty, color,
      // called on drag start, hide the lime dragbox
      //() -> {
        //selectedBox.setVisible(false);
      //},
      // called once dragged, show the dragbox back and reposition/resize it
      //rect -> {
        //dragBox.setVisible(true);
        //dragBox.select();

        //dragBox.setX(rect.getMinX());
        //dragBox.setY(rect.getMinY());
        //dragBox.setWidth(rect.getWidth());
        //dragBox.setHeight(rect.getHeight());
      //});

    emptyImage = new Rectangle();
    emptyImage.setFill(Color.grayRgb(30));
    emptyImage.setStroke(Color.web(ThemeColors.BLACK));

    // canvas zoom: follow the dialog size unless the user zoomed manually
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
    // the ScrollPane would consume arrows and page keys, give the drag boxes and prev/next navigation precedence
    canvasScrollPane.addEventFilter(KeyEvent.KEY_PRESSED, ke -> {
      KeyCode code = ke.getCode();
      if (code.isArrowKey() || code == KeyCode.PAGE_UP || code == KeyCode.PAGE_DOWN) {
        onKeyPressed(ke);
        if (code == KeyCode.PAGE_UP || code == KeyCode.PAGE_DOWN) {
          ke.consume();
        }
      }
    });

    // create a toggle group 
    ToggleGroup tg = new ToggleGroup();
    radioOnPlayfield.setToggleGroup(tg);
    radioOnPlayfield.setUserData(VPinScreen.PlayField);
    radioOnBackglass.setToggleGroup(tg);
    radioOnBackglass.setUserData(VPinScreen.BackGlass);
    radioOnB2sDMD.setToggleGroup(tg);
    radioOnB2sDMD.setUserData(VPinScreen.Menu);
    SegmentedToggles.keepSelected(radioOnPlayfield, radioOnBackglass, radioOnB2sDMD);

    tg.selectedToggleProperty().addListener((obs, o, n) -> {
      // make sure the image of the screen is loaded
      VPinScreen selectedScreen = n != null? (VPinScreen) n.getUserData() : null;
      //loadImage(selectedScreen);
      
      if (selectedZone != null) {

        // prevent a double load of image at dialog opening
        if (selectedScreen != null && !selectedScreen.equals(selectedZone.getOnScreen())) {
          DMDInfo movedDmdinfo = fillDmdInfo();

          LOG.info("Moving dmdinfo for game {} : {}", game.getGameFileName(), movedDmdinfo);
          disableAll();
          JFXFuture.supplyAsync(() -> client.getDmdPositionService().moveDMDInfo(movedDmdinfo.getGameId(), selectedZone, selectedScreen))
              .thenAcceptLater(newZone -> setDmdInfoZone(selectedZone, newZone));
        }
      }
    });

    ratioRadioGroup.selectedToggleProperty().addListener(new ChangeListener<Toggle>() {
      @Override
      public void changed(ObservableValue<? extends Toggle> observable, Toggle oldValue, Toggle newValue) {
        DMDInfo dmdinfo = fillDmdInfo();
        loadDmdInfo(dmdinfo);
        setDialogDirty(true);
      }
    });

    // by default do not use alphanumeric
    DMDTypeCombo.setItems(FXCollections.observableArrayList(DMDType.NoDMD, DMDType.VirtualDMD, DMDType.VpinMAMEDMD));
    DMDTypeCombo.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (t1 != null && !dmdinfo.getDMDType().equals(t1)) {
        DMDInfo movedDmdinfo = fillDmdInfo();

        LOG.info("Swicthing dmdinfo for game {} to {}", game.getGameFileName(), t1);
        disableAll();
        JFXFuture.supplyAsync(() -> client.getDmdPositionService().switchDMDInfo(movedDmdinfo, t1))
            .thenAcceptLater(dmd -> setDmdInfo(dmd, false, true));
      }
    });

    disableViaMameCheckbox.selectedProperty().addListener((obs, oldV, newV) -> {
      if (!newV) {
        disableViaIniCheckbox.setSelected(true);
      }
      setDialogDirty(true);
    });
    disableViaIniCheckbox.selectedProperty().addListener((obs, oldV, newV) -> {
      if (!newV) {
        disableViaMameCheckbox.setSelected(true);
      }
      setDialogDirty(true);
    });

    // scaling options, the empty value means 'not set', so no entry is written in the dmddevice.ini
    scaleToHdCombo.setItems(FXCollections.observableArrayList(SCALING_DEFAULT, "true", "false"));
    scaleToHdCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(String value) {
        return StringUtils.isEmpty(value) ? Messages.get("tables.dmd_position.scaling_default") :
            Boolean.parseBoolean(value) ? Messages.get("tables.dmd_position.scaling_on") : Messages.get("tables.dmd_position.scaling_off");
      }
      @Override
      public String fromString(String string) {
        return null;
      }
    });
    scaleToHdCombo.setValue(SCALING_DEFAULT);
    scaleToHdCombo.valueProperty().addListener((obs, o, v) -> setDialogDirty(true));

    scalerModeCombo.setItems(FXCollections.observableArrayList(SCALING_DEFAULT, "none", "doubler", "scale2x"));
    scalerModeCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(String value) {
        return StringUtils.isEmpty(value) ? Messages.get("tables.dmd_position.scaling_default") : value;
      }
      @Override
      public String fromString(String string) {
        return null;
      }
    });
    scalerModeCombo.setValue(SCALING_DEFAULT);
    scalerModeCombo.valueProperty().addListener((obs, o, v) -> setDialogDirty(true));

    // by default hide the noFullDMD Pane
    noFullDMDPane.setVisible(false);

    // add the overlay for DMD image drag    
    FileDragEventHandler.install(imagepane, fullDMDImage, true, "png", "jpg", "jpeg")
        .setOnDragFilter(files -> {
          return VPinScreen.Menu.equals(this.loadedVpinScreen);
        })
        .setOnDragDropped(e -> {
          List<File> files = e.getDragboard().getFiles();
          if (files != null && files.size() == 1) {
            File selection = files.getFirst();
            Platform.runLater(() -> updateDMDImage(selection));
          }
        });

    // Load user preferences
    JFXFuture.supplyAsync(() -> client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class))
    .thenAcceptLater(uiSettings -> {
      autosaveCheckbox.setSelected(uiSettings.isAutoSaveDmdPosition());
      autosaveCheckbox.selectedProperty().addListener((obs, o, v) -> {
        UISettings modifiedUISettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS);
        modifiedUISettings.setAutoSaveDmdPosition(v);
        client.getPreferenceService().setJsonPreference(modifiedUISettings);
      });

      marginSpinner.getValueFactory().setValue(uiSettings.getDefaultDmdMargin());
      marginSpinner.valueProperty().addListener((obs, o, v) -> {
        debouncer.debounce("defaultDmdMargin", () -> {
          UISettings modifiedUISettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS);
          modifiedUISettings.setDefaultDmdMargin(v);
          client.getPreferenceService().setJsonPreference(modifiedUISettings);
        }, 500);
      });
    });
  }

  /**
   * Shows size, position and ratio of the selected frame in the status bar of the canvas
   */
  private void bindPositionLabel(@Nullable PositionResizer dragBox) {
    positionLabel.textProperty().unbind();
    if (dragBox == null) {
      positionLabel.setText("");
      return;
    }
    positionLabel.textProperty().bind(Bindings.createStringBinding(() -> {
      int w = dragBox.getWidth();
      int h = dragBox.getHeight();
      String ratio = h > 0 ? String.format(Locale.ROOT, "%.2f", (double) w / h) : "-";
      return Messages.get("tables.dmd_position.position_info", String.valueOf(w), String.valueOf(h),
          String.valueOf(dragBox.getX()), String.valueOf(dragBox.getY()), ratio);
    }, dragBox.xProperty(), dragBox.yProperty(), dragBox.widthProperty(), dragBox.heightProperty()));
  }

  private void configureSpinner(Spinner<Integer> spinner, ObjectProperty<Integer> property,
                                ReadOnlyObjectProperty<Integer> minProperty, ReadOnlyObjectProperty<Integer> maxProperty) {

    IntegerSpinnerValueFactory factory = new IntegerSpinnerValueFactory(minProperty.get(), maxProperty.get());
    spinner.setValueFactory(factory);
    spinner.setEditable(true);
    factory.valueProperty().bindBidirectional(property);
    factory.minProperty().bind(minProperty);
    factory.maxProperty().bind(maxProperty);
    factory.valueProperty().addListener((obs, o, v) -> setDialogDirty(true));
  }

  @Override
  public void onDialogCancel() {
  }

  public void setGame(GameRepresentation gameRepresentation, @Nullable BaseTableController<?, ? extends BaseGameModel> baseMgrController) {
    this.game = gameRepresentation;
    this.baseMgrController = baseMgrController;
    titleLabel.setText(game.getGameDisplayName());

    saveLocallyBtn.setVisible(baseMgrController != null);
    prevButton.setVisible(baseMgrController != null);
    nextButton.setVisible(baseMgrController != null);

    disableAll();
    setWait(true);
    JFXFuture.supplyAllAsync(
      () -> client.getBackglassServiceClient().getScreenRes(game.getEmulatorId(), game.getGameFileName(), false),
      () -> client.getDmdPositionService().getDMDInfo(game.getId()))
    .thenAcceptLater((objs) -> {
      // stop spinning and display the image back
      setWait(false);

      this.screenres = (DirectB2sScreenRes) objs[0];
      setDmdInfo((DMDInfo) objs[1], true, false);
    })
    .onErrorLater(ex -> setDmdError(ex));
  }

  private void setDmdError(Throwable e) {
    LOG.error("Error getting dmd information, set an empty one");
    this.dmdinfo = new DMDInfo();
    WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.getting_dmd_information_failed"), 
      Messages.get("dialog.please_check_your_screenres_txt_or_tablename"));
  }

  private void disableAll() {
    _disableButtons(true);
    _disableSidebar(true);
    disableForZone(true);
    tabPane.setDisable(true);
  }
  private void enableDmd() {
    _disableButtons(false);
    _disableSidebar(false);
    tabPane.setDisable(false);
  }
  private void _disableButtons(boolean disabled) {
    saveLocallyBtn.setDisable(disabled);
    saveCloseLocallyBtn.setDisable(disabled);
    saveGloballyBtn.setDisable(disabled);
  }
  private void _disableSidebar(boolean disabled) {
    DMDTypeCombo.setDisable(disabled);
    disablePane.setDisable(disabled);
    backglassScorePane.setDisable(disabled);
    scalingPane.setDisable(disabled);
    //romPane.setDisable(disabled);
  } 

  private void disableForZone(boolean disabled) {
    radioOnPane.setDisable(disabled);
    spinnersPane.setDisable(disabled);
    ratiosPane.setDisable(disabled);
    autoPositionPane.setDisable(disabled);
  }

  private void setDmdInfoZone(DMDInfoZone oldZone, DMDInfoZone zone) {
    // re-enable sidebar, zone elements will be enabled by selectTab
    enableDmd();

    int pos = dmdinfo.getZones().indexOf(oldZone);
    if (pos >= 0) {
      dmdinfo.getZones().remove(pos);
      dmdinfo.getZones().add(pos, zone);
      this.selectedZone = zone;
      selectTab(zone.getOnScreen(), false);
    }
    // method called either after autoposition or move, so DMD is modified
    setDialogDirty(true);
  }

  /**
   * To be called on a Thread, from a Future, as it loads the image synchronously
   * in order to calculate the bounds of the image
   */
  private void setDmdInfo(DMDInfo dmdinfo, boolean forceRefresh, boolean dirty) {
    LOG.info("Received dmdinfo for game {} : {}", game.getGameFileName(), dmdinfo);
    this.dmdinfo = dmdinfo;

    // re-enable buttons
    enableDmd();

    String storename = Objects.toString(dmdinfo.getDmdStoreName(), dmdinfo.getGameRom());

    romLabel.setText(StringUtils.defaultIfEmpty(storename, "--"));

    List<DMDType> types = dmdinfo.isSupportAlphaNumericDmd() ? 
      Arrays.asList(DMDType.NoDMD, DMDType.VirtualDMD, DMDType.AlphaNumericDMD, DMDType.VpinMAMEDMD) :
      Arrays.asList(DMDType.NoDMD, DMDType.VirtualDMD, DMDType.VpinMAMEDMD);
    DMDTypeCombo.setItems(FXCollections.observableArrayList(types));
    DMDTypeCombo.setValue(dmdinfo.getDMDType());

    boolean canSelectHowToDisable = dmdinfo.isDisabled(); //&& dmdinfo.isUseFreezy()
    disablePane.setManaged(canSelectHowToDisable);
    disablePane.setVisible(canSelectHowToDisable);

    String dmdLocation = dmdinfo.isUseRegistry() ? Messages.get("dialog.dmd_registry") : "dmddevice.ini";
    tablePositionLabel.setText(dmdinfo.isLocallySaved() ? Messages.get("dialog.dmd_saved_locally_in", dmdLocation) : Messages.get("dialog.dmd_saved_globally_in", dmdLocation));

    boolean isAlpha = DMDType.AlphaNumericDMD.equals(dmdinfo.getDMDType());
    backglassScorePane.setManaged(isAlpha);
    backglassScorePane.setVisible(isAlpha);

    // scaling options are table specific dmddevice.ini settings, so only for the virtual DMD
    boolean canScale = DMDType.VirtualDMD.equals(dmdinfo.getDMDType()) && dmdinfo.isSupportExtDmd();
    scalingPane.setManaged(canScale);
    scalingPane.setVisible(canScale);
    scaleToHdCombo.setValue(dmdinfo.getScaleToHd() != null ? String.valueOf(dmdinfo.getScaleToHd()) : SCALING_DEFAULT);
    scalerModeCombo.setValue(StringUtils.defaultIfEmpty(StringUtils.lowerCase(dmdinfo.getScalerMode()), SCALING_DEFAULT));

    // no local save if no rom
    if (storename != null) {

      if (baseMgrController != null) {
        saveLocallyBtn.setText(Messages.get("tables.dmd_position.save_for", storename));
        saveLocallyBtn.setVisible(true);

        saveCloseLocallyBtn.setText(Messages.get("tables.dmd_position.save_close_for", storename));
      }
      else {
        saveCloseLocallyBtn.setText(Messages.get("tables.dmd_position.save_for", storename));
      }
      saveCloseLocallyBtn.setVisible(true);
    }

    // no global save when using registry
    if (!dmdinfo.isUseRegistry()) {
      saveGloballyBtn.setVisible(true);
    }

    // when dmd is auto positioned on grill, size can be 0x0 so turn option off 
    boolean hasDMD = dmdinfo.isSupportFullDmd();
    radioOnB2sDMD.setManaged(hasDMD);
    radioOnB2sDMD.setVisible(hasDMD);

    if (hasDMD && !tabPane.getTabs().contains(dmdTab)) {
      tabPane.getTabs().add(dmdTab);
    }
    else if (!hasDMD && tabPane.getTabs().contains(dmdTab)) {
      tabPane.getTabs().remove(dmdTab);
    }

    // select first zone
    VPinScreen selectedScreen = loadedVpinScreen;
    if (forceRefresh || selectedScreen == null) {
      selectedScreen = dmdinfo.getZones().size() > 0 ? 
        dmdinfo.getZones().getFirst().getOnScreen() : VPinScreen.BackGlass;
    }
    selectTab(selectedScreen, forceRefresh);

    disableViaIniCheckbox.setSelected(dmdinfo.isDisableViaIni());
    disableViaMameCheckbox.setSelected(dmdinfo.isDisableInVpinMame());
    disableBGScoreCheckbox.setSelected(dmdinfo.isDisableBackglassScores());

    loadDmdInfo(dmdinfo);
    setDialogDirty(dirty);
  }

  private void loadImage(VPinScreen onScreen, boolean forceRefresh) {
  
    // resize the preview proportionnaly to the real screen size, 
    // determine if this is fitWidth or fitHeight that must be adjusted 
    double screenWidth = onScreen != null? screenres.getScreenWidth(onScreen) : 1024.0;
    double screenHeight = onScreen != null? screenres.getScreenHeight(onScreen) : 768.0;
    boolean adjustWidth = screenWidth / screenHeight < 1024.0 / 768.0;
    this.screenWidth = screenWidth;
    this.baseFitWidth = adjustWidth ? 768.0 * screenWidth / screenHeight : 1024.0;
    this.baseFitHeight = adjustWidth ? 768.0 : 1024.0 * screenHeight / screenWidth;

    if (onScreen == null) {
      fullDMDImage.setImage(null);
      // add an empty background to simulate an image
      imagepane.getChildren().remove(emptyImage);
      imagepane.getChildren().addFirst(emptyImage);
      parentpane.setCenter(canvasScrollPane);
      loadedVpinScreen = null;
    }
    else if (forceRefresh || !onScreen.equals(loadedVpinScreen)) {
      setWait(true);

      noFullDMDPane.setVisible(false);

      JFXFuture.supplyAsync(() -> {
        ByteArrayInputStream is =  client.getDmdPositionService().getPicture(dmdinfo.getGameId(), onScreen);
        return is != null ? new Image(is) : null;
      })
      .thenAcceptLater(image -> {
        // check we are always on the tab the image was requested for (can happen user quickly switches tab)
        //if (!onScreen.equals(getSelectedTab())) {
        //  parentpane.setCenter(imagepane);
        //  return;
        //}

        // stop spinning and display the image back
        setWait(false);

        if (image == null || image.isError()) {
          fullDMDImage.setImage(null);

          // add an empty background to simulate an image
          imagepane.getChildren().remove(emptyImage);
          imagepane.getChildren().addFirst(emptyImage);

          if (VPinScreen.Menu.equals(onScreen)) {
            noFullDMDPane.setVisible(true);

            // check presence of image in backglass
            JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().getDirectB2SData(dmdinfo.getGameId()))
              .thenAcceptLater(data -> {
                activateFullDMDImagePane.setVisible(data.isDmdImageAvailable());
                activateFullDMDImagePane.setManaged(data.isDmdImageAvailable());

                uploadFullDMDImagePane.setVisible(!data.isDmdImageAvailable());
                uploadFullDMDImagePane.setManaged(!data.isDmdImageAvailable());
              });

            // check presence of media asset
            JFXFuture.supplyAsync(() -> client.getFrontendService().getDefaultFrontendMediaItem(dmdinfo.getGameId(), VPinScreen.Menu))
              .thenAcceptLater(item -> {
                useFullDMDMediaPane.setVisible(item != null);
              });
          }
        }
        else {
          // fit size already set by applyViewScale()
          fullDMDImage.setImage(image);
          //FIXME  fullDMDImage.setPreserveRatio(zone.isImageCentered());
          LOG.info("Image resized to {} x {}", fullDMDImage.getFitWidth(), fullDMDImage.getFitHeight());

          // allow direct interraction by key on dragboxes
          imagepane.requestFocus();
        }

        // memorize loaded image
        loadedVpinScreen = onScreen;
      });
    }

    // the bounds are in screen coordinates, computed from the unscaled canvas so they do not depend on the view zoom
    double baseZoom = baseFitWidth / screenWidth;
    this.bounds = new BoundingBox(0.0, 0.0, baseFitWidth / baseZoom, baseFitHeight / baseZoom);

    // calculate our zoom and size the canvas
    if (fitToView) {
      viewScale = computeFitScale();
    }
    applyViewScale();
  }

  private void loadDragBoxes(VPinScreen onScreen, boolean forceRefresh) {

    // first delete previous boxes
    bindPositionLabel(null);
    for (PositionResizer dragBox : dragBoxes) {
      dragBox.removeFromPane(imagepane);
    }
    dragBoxes.clear();

    if (!dmdinfo.isDisabled()) {

      PositionResizer selectedBox = null;
      // now create new ones
      for (DMDInfoZone zone : dmdinfo.getZones()) {
        if (zone.getOnScreen().equals(onScreen)) {

          // The lime box that is used to position the DMD
          PositionResizer dragBox = new PositionResizer();
          dragBox.addToPane(imagepane);
          dragBoxes.add(dragBox);

          dragBox.setZoom(zoom);
          dragBox.setWidth(zone.getWidth());
          dragBox.setHeight(zone.getHeight());
          dragBox.setX(zone.getX());
          dragBox.setY(zone.getY());
          dragBox.setBounds(bounds);

          Toggle toggleValue = ratioRadioGroup.getSelectedToggle();
          Double aspectRatio = toggleValue != null ? ((DMDAspectRatio) toggleValue.getUserData()).getValue() : null;
          dragBox.setAspectRatio(aspectRatio);

          dragBox.setUserData(zone);
          if (zone == selectedZone) {
            selectedBox = dragBox;
          }

          // setup linkages between spinner and our dragbox
          dragBox.selectProperty().addListener((obs, oldV, newV) -> {
            if (newV) {
              configureSpinner(xSpinner, dragBox.xProperty(), dragBox.xMinProperty(), dragBox.xMaxProperty());
              configureSpinner(ySpinner, dragBox.yProperty(), dragBox.yMinProperty(), dragBox.yMaxProperty());
              configureSpinner(widthSpinner, dragBox.widthProperty(), dragBox.widthMinProperty(), dragBox.widthMaxProperty());
              configureSpinner(heightSpinner, dragBox.heightProperty(), dragBox.heightMinProperty(), dragBox.heightMaxProperty());

              selectedZone = (DMDInfoZone) dragBox.getUserData();
              bindPositionLabel(dragBox);
              // select the radio where the zone is positioned onto
              if (VPinScreen.BackGlass.equals(selectedZone.getOnScreen())) {
                radioOnBackglass.setSelected(true);
              }
              else if (VPinScreen.Menu.equals(selectedZone.getOnScreen())) {
                radioOnB2sDMD.setSelected(true);
              }
              else if (VPinScreen.PlayField.equals(selectedZone.getOnScreen())) {
                radioOnPlayfield.setSelected(true);
              }
            } else {
              selectedZone = null;
              bindPositionLabel(null);

              // on deselection, update associated zone
              DMDInfoZone dragZone = (DMDInfoZone) dragBox.getUserData();
              dragZone.setX(dragBox.getX());
              dragZone.setY(dragBox.getY());
              dragZone.setWidth(dragBox.getWidth());
              dragZone.setHeight(dragBox.getHeight());
            }
            disableForZone(!newV);
          });
        }
      }
      // no selected box, pick first
      if (selectedBox == null && dragBoxes.size() > 0) {
        selectedBox = dragBoxes.getFirst();
      }
      if (selectedBox != null) {
        selectedBox.select();
      }
      // no box on this screen, change screen and use the one of the first
      else if (forceRefresh) {
        VPinScreen selectedScreen = dmdinfo.getZones().size() > 0 ? 
        dmdinfo.getZones().getFirst().getOnScreen() : VPinScreen.BackGlass;
        selectTab(selectedScreen, false);
      }
    }   
  }

  private void loadDmdInfo(DMDInfo dmdinfo) {
    // aspect ratio forced in dmddevice.ini, force it there too and disable
    DMDAspectRatio aspectRatio = dmdinfo.getAspectRatio();
    aspectRatio = aspectRatio == null ? DMDAspectRatio.ratioOff : aspectRatio;

    ratioOff.setSelected(aspectRatio.equals(DMDAspectRatio.ratioOff));
    ratioOff.setDisable(dmdinfo.isForceAspectRatio());
    ratio3.setSelected(aspectRatio.equals(DMDAspectRatio.ratio3x1));
    ratio3.setDisable(dmdinfo.isForceAspectRatio());
    ratio4.setSelected(aspectRatio.equals(DMDAspectRatio.ratio4x1));
    ratio4.setDisable(dmdinfo.isForceAspectRatio());
    ratio8.setSelected(aspectRatio.equals(DMDAspectRatio.ratio8x1));
    ratio8.setDisable(dmdinfo.isForceAspectRatio());
  }

  private DMDInfo fillDmdInfo() {
    for (PositionResizer dragBox : dragBoxes) {
      DMDInfoZone zone = (DMDInfoZone) dragBox.getUserData();
      zone.setX(dragBox.getX());
      zone.setY(dragBox.getY());
      zone.setWidth(dragBox.getWidth());
      zone.setHeight(dragBox.getHeight());
    }

    Toggle selectedToggle = ratioRadioGroup.getSelectedToggle();
    DMDAspectRatio userData = selectedToggle != null ? (DMDAspectRatio) selectedToggle.getUserData() : DMDAspectRatio.ratioOff;
    dmdinfo.setAspectRatio(userData);

    dmdinfo.setDisableViaIni(disableViaIniCheckbox.isSelected());
    dmdinfo.setDisableInVpinMame(disableViaMameCheckbox.isSelected());
    dmdinfo.setDisableBackglassScores(disableBGScoreCheckbox.isSelected());

    String scaleToHd = scaleToHdCombo.getValue();
    dmdinfo.setScaleToHd(StringUtils.isEmpty(scaleToHd) ? null : Boolean.valueOf(scaleToHd));
    dmdinfo.setScalerMode(StringUtils.defaultIfEmpty(scalerModeCombo.getValue(), null));

    return dmdinfo;
  }


  private void selectTab(VPinScreen onScreen, boolean forceRefresh) {
    Tab selectedTab = screenToTab(onScreen);
    if (tabPane.getSelectionModel().getSelectedItem() == selectedTab) {
      // already selected, just refresh images and drag boxes
      //disablePanes(true);
      // forceRefresh is true when a new game is set. 
      // Even if we are already on this tab, the image must be refreshed form the new game
      loadImage(onScreen, forceRefresh);
      // forceRefresh is to force the selection of a dragBox, possibly trigering tab change for new game
      loadDragBoxes(onScreen, forceRefresh);
    }
    else {
      tabPane.getSelectionModel().select(selectedTab);
    }
  }

  private Tab screenToTab(VPinScreen onScreen) {
    return VPinScreen.BackGlass.equals(onScreen) ? backglassTab :
          VPinScreen.Menu.equals(onScreen) ? dmdTab : 
          VPinScreen.PlayField.equals(onScreen) ? playfieldTab :
          null;
  }
  private VPinScreen tabToScreen(Tab tab) {
    return tab == backglassTab ? VPinScreen.BackGlass :
          tab == dmdTab ? VPinScreen.Menu : 
          tab == playfieldTab ? VPinScreen.PlayField :
          null;
  }
}
