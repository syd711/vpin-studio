package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.B2SDmdDisplay;
import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDetail;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.backglassmanager.BackglassManagerControllerUtils;
import de.mephisto.vpin.ui.backglassmanager.BackglassPluginSelector;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import de.mephisto.vpin.ui.tables.models.*;
import de.mephisto.vpin.ui.util.GridRows;
import de.mephisto.vpin.ui.util.JFXHelper;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.stage;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarDirectB2SController implements Initializable, StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final Debouncer debouncer = new Debouncer();
  public static final int DEBOUNCE_MS = 100;

  //WE ARE CONFIGURING HIDE FIELDS HERE; SO VALUES ARE SET HERE INVERTED
  public final static List<B2SVisibility> VISIBILITIES = Arrays.asList(
      new B2SVisibility(0, Messages.get("dialog.b2s_visible")),
      new B2SVisibility(1, Messages.get("dialog.b2s_hidden")),
      new B2SVisibility(2, Messages.get("dialog.b2s_standard"))
  );

  public final static List<B2SFormPosition> FORM_POSITIONS = Arrays.asList(
      new B2SFormPosition(DirectB2ServerSettings.FORM_TO_BACK, Messages.get("dialog.b2s_form_to_back")),
      new B2SFormPosition(DirectB2ServerSettings.FORM_TO_FRONT, Messages.get("dialog.b2s_form_to_front")),
      new B2SFormPosition(DirectB2ServerSettings.FORM_TO_STANDARD, Messages.get("dialog.b2s_standard"))
  );

  public final static List<B2SStartAsExe> START_AS_EXE = Arrays.asList(
      new B2SStartAsExe(0, Messages.get("common.no")),
      new B2SStartAsExe(1, Messages.get("common.yes")),
      new B2SStartAsExe(2, Messages.get("dialog.b2s_use_server_default"))
  );

  public final static List<B2SLedType> LED_TYPES = Arrays.asList(
      new B2SLedType(1, Messages.get("dialog.b2s_simple_leds")),
      new B2SLedType(2, Messages.get("dialog.b2s_dream7_leds"))
  );

  /** the B2S server settings have their own empty value */
  public final static List<B2SLedType> TABLE_LED_TYPES = Arrays.asList(
      new B2SLedType(0, Messages.get("dialog.b2s_standard")),
      LED_TYPES.get(0),
      LED_TYPES.get(1)
  );

  public final static List<B2SDualMode> DUAL_MODES = Arrays.asList(
      new B2SDualMode(0, Messages.get("dialog.b2s_standard")),
      new B2SDualMode(1, Messages.get("dialog.b2s_authentic")),
      new B2SDualMode(2, Messages.get("dialog.b2s_fantasy"))
  );

  public final static List<B2SGlowing> GLOWINGS = Arrays.asList(
      new B2SGlowing(0, Messages.get("dialog.b2s_glow_off")),
      new B2SGlowing(1, Messages.get("dialog.b2s_glow_low")),
      new B2SGlowing(2, Messages.get("dialog.b2s_glow_medium")),
      new B2SGlowing(3, Messages.get("dialog.b2s_glow_high")),
      new B2SGlowing(-1, Messages.get("dialog.option_default"))
  );

  @FXML
  private Label nameLabel;

  @FXML
  private Label typeLabel;

  @FXML
  private Label authorLabel;

  @FXML
  private Label artworkLabel;

  @FXML
  private Label grillLabel;

  @FXML
  private Label b2sElementsLabel;

  @FXML
  private Label playersLabel;

  @FXML
  private Label bulbsLabel;

  @FXML
  private Label filesizeLabel;

  @FXML
  private Label resolutionLabel;

  @FXML
  private Label dmdResolutionLabel;

  @FXML
  private Label modificationDateLabel;

  @FXML
  private ImageView thumbnailImage;

  @FXML
  private ImageView dmdThumbnailImage;

  @FXML
  private Button openDefaultPictureBtn;

  @FXML
  private Button uploadBtn;

  @FXML
  private Button dmdPositionBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button reloadBtn;

  @FXML
  private VBox dataBox;

  @FXML
  private Pane b2sSettings;

  @FXML
  private Pane backglassPluginPane;

  @FXML
  private ComboBox<String> backglassPluginCombo;

  @FXML
  private Label backglassPluginWarning;

  @FXML
  private Label b2sPluginHint;

  @FXML
  private Pane versionSelectorPane;

  @FXML
  private VBox emptyDataBox;

  @FXML
  private Pane directb2sRoot;

  @FXML
  private Pane noneActiveInfo;

  @FXML
  private Label noneActiveLabel;

  @FXML
  private Pane scoreViewInfo;

  @FXML
  private Label scoreViewLabel;

  @FXML
  private Label directB2SLabel;

  @FXML
  private CheckBox activateCheckbox;

  @FXML
  private ComboBox<String> directB2SCombo;

  //-- Editors

  @FXML
  private ComboBox<B2SVisibility> hideGrill;

  @FXML
  private CheckBox hideB2SBackglass;

  @FXML
  private CheckBox hideB2SDMD;

  @FXML
  private ComboBox<B2SStartAsExe> startAsExe;

  @FXML
  private CheckBox startAsExeServer;

  @FXML
  private ComboBox<B2SVisibility> hideDMD;

  @FXML
  private Spinner<Integer> skipLampFrames;

  @FXML
  private Spinner<Integer> skipGIFrames;

  @FXML
  private Spinner<Integer> skipSolenoidFrames;

  @FXML
  private Spinner<Integer> skipLEDFrames;

  @FXML
  private CheckBox lightBulbOn;

  @FXML
  private ComboBox<B2SGlowing> glowing;

  @FXML
  private ComboBox<B2SLedType> usedLEDType;

  @FXML
  private ComboBox<B2SDualMode> dualModes;

  @FXML
  private ComboBox<B2SVisibility> startBackground;

  @FXML
  private ComboBox<B2SFormPosition> formToPosition;

  @FXML
  private CheckBox formNoFocus;

  @FXML
  private Button backglassManagerBtn;

  private BackglassPluginSelector backglassPluginSelector;

  private Optional<GameRepresentation> game = Optional.empty();

  private TablesController tablesController;

  private DirectB2SData tableData;
  private DirectB2STableSettings tableSettings;
  private boolean saveEnabled;
  private PauseTransition saveEnableDelay;
  private String latestSelection;

  // validation details of the selected version, null until they are loaded
  private DirectB2SDetail detail;
  private int detailGeneration;
  private int imageGeneration;

  // guards the directB2SCombo listener against programmatic (re-)population in refreshView
  private boolean refreshing;

  private ChangeListener<Boolean> activationChangeListener = (observable, oldValue, newValue) -> {
    latestSelection = null;
    if (newValue) {
      setDirectB2SDefault();
    }
    else {
      setDirectB2SDisabled();
    }
  };


  // Add a public no-args constructor
  public TablesSidebarDirectB2SController() {
  }

  @FXML
  private void onDMDPosition() {
    if (game.isPresent()) {
      TableDialogs.openDMDPositionDialog(game.get(), tablesController.getTableOverviewController());
    }
  }

  @FXML
  private void onBackglassManager() {
    tablesController.switchToBackglassManagerTab(game.orElse(null));
  }

  @FXML
  private void onReload() {
    this.reloadBtn.setDisable(true);

    if (game.isPresent()) {
      client.getGameService().reload(game.get().getId());
      client.getBackglassServiceClient().clearCache();
      EventManager.getInstance().notifyTableChange(game.get().getId(), null);
    }
  }

  @FXML
  private void onDelete(ActionEvent e) {
    try {
      if (this.game.isPresent()) {
        GameRepresentation gameRepresentation = this.game.get();
        if (tableData != null) {
          Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_backglass"), Messages.get("msg.delete_backglass_file", tableData.getFilename()), null, Messages.get("common.delete"));
          if (result.isPresent() && result.get().equals(ButtonType.OK)) {
            // deletes the active backglass file only, other versions are kept
            boolean b = client.getBackglassServiceClient().deleteBackglass(tableData.getEmulatorId(), tableData.getFilename());
            if (!b) {
              WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.backglass_deletion_failed_check_log_file_for"));
            }
            client.getBackglassServiceClient().clearCache();
            EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), null);
            onReload();
          }
        }
      }
    }
    catch (Exception ex) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_delete_backglass_file", ex.getMessage()));
    }
  }

  @FXML
  private void onUpload(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    if (game.isPresent()) {
      TableDialogs.directUpload(stage, AssetType.DIRECTB2S, game.get(), null);
    }
  }

  @FXML
  private void onOpenDirectB2SBackground() {
    if (tableData != null) {
      String url = client.getBackglassServiceClient().getDirectB2sBackgroundUrl(tableData.getEmulatorId(), tableData.getFilename());
      TableDialogs.openMediaDialog(Studio.stage, Messages.get("dialog.screen_backglass"), url, "image/png");
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    dataBox.managedProperty().bindBidirectional(dataBox.visibleProperty());
    emptyDataBox.managedProperty().bindBidirectional(emptyDataBox.visibleProperty());
    versionSelectorPane.managedProperty().bindBidirectional(versionSelectorPane.visibleProperty());
    noneActiveInfo.managedProperty().bindBidirectional(noneActiveInfo.visibleProperty());
    scoreViewInfo.managedProperty().bindBidirectional(scoreViewInfo.visibleProperty());
    scoreViewInfo.setVisible(false);
    directB2SCombo.managedProperty().bindBidirectional(directB2SCombo.visibleProperty());
    directB2SLabel.managedProperty().bindBidirectional(directB2SLabel.visibleProperty());
    versionSelectorPane.setVisible(false);

    activateCheckbox.selectedProperty().addListener(activationChangeListener);
    dmdPositionBtn.managedProperty().bindBidirectional(dmdPositionBtn.visibleProperty());


    Image image5 = new Image(Studio.class.getResourceAsStream("b2s.png"));
    ImageView view5 = new ImageView(image5);
    view5.setFitWidth(18);
    view5.setFitHeight(18);
    backglassManagerBtn.setGraphic(view5);

    dataBox.setVisible(false);
    emptyDataBox.setVisible(true);

    directB2SCombo.valueProperty().addListener((obs, o, n) -> {
      if (refreshing) {
        return;
      }
      latestSelection = n;
      // re-render the whole section for the newly selected backglass version.
      // defer to the next pulse so we don't mutate the combo's selection model
      // while it is still dispatching this very value change (avoids the
      // IndexOutOfBoundsException in SelectedItemsReadOnlyObservableList).
      Platform.runLater(() -> refreshView(this.game));
    });

    // reloads this section too
    backglassPluginSelector = new BackglassPluginSelector(backglassPluginPane, backglassPluginCombo, backglassPluginWarning,
        gameId -> EventManager.getInstance().notifyTableChange(gameId, null));

    hideGrill.setItems(FXCollections.observableList(VISIBILITIES));
    hideGrill.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setHideGrill(t1.getId());
      save();

      this.tableSettings = client.getBackglassServiceClient().getTableSettings(game.get().getId());
      this.tableData = client.getBackglassServiceClient().getDirectB2SData(game.get().getId());
      refreshView(this.game);
    });

    hideB2SDMD.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setHideB2SDMD(newValue);
      save();
      refreshView(this.game);
    });

    hideB2SBackglass.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setHideB2SBackglass(newValue);
      save();
      refreshView(this.game);
    });

    hideDMD.setItems(FXCollections.observableList(VISIBILITIES));
    hideDMD.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setHideDMD(t1.getId());
      save();
    });

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipLampFrames.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshing) {
        return;
      }
      debouncer.debounce("skipLampFrames", () -> {
        tableSettings.setLampsSkipFrames(t1);
        save();
      }, DEBOUNCE_MS);
    });

    factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipGIFrames.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshing) {
        return;
      }
      debouncer.debounce("skipGIFrames", () -> {
        tableSettings.setGiStringsSkipFrames(t1);
        save();
      }, DEBOUNCE_MS);
    });

    factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipSolenoidFrames.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshing) {
        return;
      }
      debouncer.debounce("skipSolenoidFrames", () -> {
        tableSettings.setSolenoidsSkipFrames(t1);
        save();
      }, DEBOUNCE_MS);
    });

    factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipLEDFrames.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshing) {
        return;
      }
      debouncer.debounce("skipLEDFrames", () -> {
        tableSettings.setLedsSkipFrames(t1);
        save();
      }, DEBOUNCE_MS);
    });


    glowing.setItems(FXCollections.observableList(GLOWINGS));
    glowing.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setGlowIndex(t1.getId());
      save();
    });

    lightBulbOn.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setGlowBulbOn(newValue);
      save();
    });

    startAsExe.setItems(FXCollections.observableList(START_AS_EXE));
    startAsExe.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setStartAsEXE(newValue.getId());
      save();
    });

    usedLEDType.setItems(FXCollections.observableList(TABLE_LED_TYPES));
    usedLEDType.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (!refreshing && t1 != null) {
        boolean rendered = t1.getId() == 1;
        tableSettings.setUsedLEDType(t1.getId());
        glowing.setDisable(rendered);
        lightBulbOn.setDisable(rendered);
        if (rendered) {
          // not available for rendered LEDs, saved together with the LED type
          tableSettings.setGlowBulbOn(false);
          refreshing = true;
          lightBulbOn.setSelected(false);
          refreshing = false;
        }
        save();
      }
    });

    dualModes.setItems(FXCollections.observableList(DUAL_MODES));
    dualModes.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (!refreshing && t1 != null) {
        tableSettings.setDualMode(t1.getId());
        save();
      }
    });


    startBackground.setItems(FXCollections.observableList(VISIBILITIES));
    startBackground.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setStartBackground(t1.getId());
      save();
    });

    formToPosition.setItems(FXCollections.observableList(FORM_POSITIONS));
    formToPosition.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setFormToPosition(newValue.getId());
      save();
    });

    formNoFocus.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshing) {
        return;
      }
      tableSettings.setFormNoFocus(newValue);
      save();
    });

  }

  private void refreshStatusCheckbox() {
    activateCheckbox.selectedProperty().removeListener(activationChangeListener);
    activateCheckbox.setSelected(false);
    String selectedVersion = getSelectedVersion();
    if (selectedVersion != null && game.isPresent()) {
      activateCheckbox.setSelected(isActiveVersion(selectedVersion, game.get().getDirectB2SVersions(), isB2SProLoaded()));
    }
    boolean b2sProIgnored = !isB2SProLoaded() && BackglassFileType.isB2SPro(selectedVersion);
    activateCheckbox.setDisable(b2sProIgnored);
    noneActiveLabel.setText(Messages.get(b2sProIgnored ? "validation.backglass.b2spro_unsupported.label"
        : "backglass.directb2s_sidebar.none_of_the_backglasses_is_currently_activated"));
    noneActiveInfo.setVisible(!activateCheckbox.isSelected());
    activateCheckbox.selectedProperty().addListener(activationChangeListener);
  }


  private boolean isB2SProLoaded() {
    return detail == null || detail.isB2sProLoaded();
  }

  /**
   * Loads what the server knows about the selected version: if .B2SPro files are loaded and what VPX 10.9 shows on its
   * ScoreView. Not loaded together with the data of the backglass, the sidebar does not have to wait for it.
   */
  private void refreshDetail(@NonNull GameRepresentation game, @NonNull String version, @Nullable DirectB2SData data) {
    int generation = ++detailGeneration;
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().getDirectB2SDetail(game.getEmulatorId(), version, game.getId()))
        .thenAcceptLater(result -> {
          // another table or version has been selected meanwhile
          if (generation != detailGeneration) {
            return;
          }
          detail = result;
          refreshStatusCheckbox();
          String key = getScoreViewKey(tableSettings, data, result);
          scoreViewInfo.setVisible(key != null);
          scoreViewLabel.setText(key != null ? Messages.get(key) : "");
        })
        .onErrorLater(ex -> LOG.error("Failed to read the details of {}: {}", version, ex.getMessage()));
  }

  /**
   * @return the message that tells if the DMD image is visible in VPX 10.9, which only shows it on its ScoreView; null if
   * the B2S plugin does not show the backglass or if there is no DMD image
   */
  @Nullable
  static String getScoreViewKey(@Nullable DirectB2STableSettings settings, @Nullable DirectB2SData data, @Nullable DirectB2SDetail detail) {
    if (settings == null || !settings.isPluginUsed() || data == null || detail == null || !data.isDmdImageAvailable()
        || BackglassFileType.isB2SPro(data.getFilename())) {
      return null;
    }
    if (detail.isB2sScoreViewHidden()) {
      return "tables.tables_sidebar_directb2s.scoreview_nixie";
    }
    if (!detail.isB2sScoreView()) {
      return "tables.tables_sidebar_directb2s.scoreview_disabled";
    }
    if (detail.isDmdPositionEstimated()) {
      return detail.isDmdPositionUncertain() ? "tables.tables_sidebar_directb2s.scoreview_dmd_uncertain"
          : "tables.tables_sidebar_directb2s.scoreview_dmd_estimated";
    }
    if (data.getDmdDisplayList().stream().anyMatch(B2SDmdDisplay::isScoreView)) {
      return "tables.tables_sidebar_directb2s.scoreview_dmd";
    }
    // score displays are for games without DMD
    return data.getNbScores() > 0 ? "tables.tables_sidebar_directb2s.scoreview_image" : "tables.tables_sidebar_directb2s.scoreview_no_dmd";
  }

  /**
   * Same semantics as DirectB2S#addVersion / the backglass manager: a version is active when it is a main file
   * (no unique " (n)" marker). When both a main .directb2s and a main .B2SPro file exist, the .B2SPro one wins, unless
   * the B2S server or plugin does not load .B2SPro files.
   * Do not compare with the game's directB2SPath, it is resolved differently (table name / folder name lookup)
   * and may not match the backglass group the versions belong to.
   */
  static boolean isActiveVersion(@NonNull String version, @NonNull List<String> versions, boolean b2sProLoaded) {
    String name = FilenameUtils.getName(version);
    if (!FileUtils.isMainFilename(name)) {
      return false;
    }
    if (BackglassFileType.isB2SPro(name)) {
      return b2sProLoaded;
    }
    if (!b2sProLoaded) {
      return true;
    }
    return versions.stream()
        .map(FilenameUtils::getName)
        .noneMatch(v -> FileUtils.isMainFilename(v) && BackglassFileType.isB2SPro(v));
  }

  private void setDirectB2SDisabled() {
    if (this.tableData != null && this.tableSettings != null) {
      JFXFuture
          .supplyAsync(() -> client.getBackglassServiceClient().disableBackglass(this.game.get().getEmulatorId(), getSelectedVersion()))
          .thenAcceptLater((b2s) -> {
            BackglassManagerControllerUtils.notifyChange(b2s);
          })
          .onErrorLater((e) -> WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.cannot_set_as_default", this.tableData.getName()), e.getMessage()));
    }
  }

  private void setDirectB2SDefault() {
    if (this.tableData != null && this.tableSettings != null) {
      JFXFuture
          .supplyAsync(() -> client.getBackglassServiceClient().setBackglassAsDefault(this.game.get().getEmulatorId(), getSelectedVersion()))
          .thenAcceptLater((b2s) -> {
            BackglassManagerControllerUtils.notifyChange(b2s);
          })
          .onErrorLater((e) -> WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.cannot_set_as_default", this.tableData.getName()), e.getMessage()));
    }
  }

  public String getSelectedVersion() {
    String selectedVersion = null;
    if (this.game.isPresent()) {
      if (this.game.get().getDirectB2SVersions().size() > 1) {
        selectedVersion = directB2SCombo.getValue();   // alternative check:  versionSelector.isVisible()
      }
      if (selectedVersion == null && this.game.get().getDirectB2SVersions().size() > 0) {
        selectedVersion = this.game.get().getDirectB2SVersions().get(0);
      }
    }

    return selectedVersion;
  }

  private void save() {
    if (this.game.isPresent()) {
      GameRepresentation g = this.game.get();
      try {
        if (this.saveEnabled) {
          this.tableSettings = client.getBackglassServiceClient().saveTableSettings(g.getId(), this.tableSettings);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to save B2STableSettings.xml: " + e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_b2stablesettings_xml", e.getMessage()));
      }
    }
  }


  private void setSaveEnabled(boolean b) {
    // never block the FX thread here: re-enable saving after the pending debounced listeners have fired
    if (saveEnableDelay != null) {
      saveEnableDelay.stop();
    }
    if (b) {
      saveEnableDelay = new PauseTransition(Duration.millis(DEBOUNCE_MS + 100));
      saveEnableDelay.setOnFinished(e -> this.saveEnabled = true);
      saveEnableDelay.play();
    }
    else {
      this.saveEnabled = false;
    }
  }

  public void setGame(Optional<GameRepresentation> game) {
    this.game = game;
    this.tableSettings = null;
    if (game.isPresent()) {
      this.tableSettings = client.getBackglassServiceClient().getTableSettings(game.get().getId());
      this.tableData = client.getBackglassServiceClient().getDirectB2SData(game.get().getId());
    }
    backglassPluginSelector.load(game.orElse(null));
    this.refreshView(game);
  }

  /**
   * VPX 10.9 shows the backglass with its B2S plugin, which only uses the grill, dual mode and LED type settings.
   *
   * @param ledType false if the plugin has no LED type setting (B2SLegacy)
   */
  private void showB2SPluginSettings(boolean b2sPlugin, boolean ledType) {
    b2sPluginHint.setVisible(b2sPlugin);
    b2sPluginHint.setManaged(b2sPlugin);
    if (b2sSettings instanceof GridPane grid) {
      if (b2sPlugin) {
        GridRows.showOnly(grid, ledType ? List.of(hideGrill, dualModes, usedLEDType) : List.of(hideGrill, dualModes));
      }
      else {
        GridRows.showAll(grid);
      }
    }
  }

  public void refreshView(Optional<GameRepresentation> g) {
    setSaveEnabled(false);
    detailGeneration++;
    int generation = ++imageGeneration;
    scoreViewInfo.setVisible(false);
    // block the combo listener while we (re-)populate the version selector below
    refreshing = true;

    // availability is based on the presence of backglass version files, not on whether one is currently
    // set as the active default - otherwise disabling the active backglass would hide the whole panel and
    // there would be no way to re-activate a deactivated version.
    boolean directb2sAvailable = g.isPresent() && !g.get().getDirectB2SVersions().isEmpty();
    openDefaultPictureBtn.setDisable(!g.isPresent() || !directb2sAvailable);
    uploadBtn.setDisable(!g.isPresent());
    reloadBtn.setDisable(!g.isPresent());
    dataBox.setVisible(g.isPresent() && directb2sAvailable);
    emptyDataBox.setVisible(!g.isPresent() || !directb2sAvailable);

    setDisable(b2sSettings, true);

    nameLabel.setText("-");
    typeLabel.setText("-");
    authorLabel.setText("-");
    artworkLabel.setText("-");
    b2sElementsLabel.setText("-");
    grillLabel.setText("-");
    playersLabel.setText("-");
    bulbsLabel.setText("-");
    filesizeLabel.setText("-");
    modificationDateLabel.setText("-");
    thumbnailImage.setImage(new Image(Studio.class.getResourceAsStream("empty-preview.png")));
    JFXHelper.setImageDisabled(thumbnailImage, false);
    dmdThumbnailImage.setImage(new Image(Studio.class.getResourceAsStream("empty-preview.png")));
    JFXHelper.setImageDisabled(dmdThumbnailImage, false);
    resolutionLabel.setText("");
    dmdResolutionLabel.setText("");

    directB2SCombo.setItems(FXCollections.emptyObservableList());
    directB2SCombo.setVisible(true);
    directB2SLabel.setVisible(false);

    deleteBtn.setDisable(g.isEmpty() || !directb2sAvailable);
    dmdPositionBtn.setDisable(g.isEmpty() || !directb2sAvailable);
    backglassManagerBtn.setDisable(g.isEmpty() || !directb2sAvailable);

    versionSelectorPane.setVisible(directb2sAvailable);
    noneActiveInfo.setVisible(false);

    if (g.isPresent() && directb2sAvailable) {
      Platform.runLater(() -> {
        // a previously queued refresh may already have reset the flag, block the combo listener again
        refreshing = true;
        List<String> versions = g.get().getDirectB2SVersions();
        if (versions.size() > 1) {
          directB2SCombo.setVisible(true);
          directB2SLabel.setVisible(false);
          directB2SCombo.setItems(FXCollections.observableList(versions));
          if (latestSelection != null && versions.contains(latestSelection)) {
            directB2SCombo.getSelectionModel().select(latestSelection);
          }
          else {
            directB2SCombo.getSelectionModel().selectFirst();
          }
        }
        else if (!versions.isEmpty()) {
          directB2SCombo.setVisible(false);
          directB2SLabel.setVisible(true);
          directB2SLabel.setText(versions.get(0));
          directB2SCombo.setItems(FXCollections.observableList(versions));
          directB2SCombo.getSelectionModel().selectFirst();
        }
        latestSelection = directB2SCombo.getValue();

        // load the data for the actually selected version (may differ from the game's default)
        String selectedVersion = getSelectedVersion();
        if (selectedVersion != null) {
          tableData = client.getBackglassServiceClient().getDirectB2SData(g.get().getEmulatorId(), selectedVersion);
        }
        refreshStatusCheckbox();
        if (selectedVersion != null) {
          refreshDetail(g.get(), selectedVersion, tableData);
        }

        GameRepresentation game = g.get();
        GameEmulatorRepresentation emulatorRepresentation = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
        dmdPositionBtn.setVisible(emulatorRepresentation.isVpxEmulator());
        showB2SPluginSettings(tableSettings != null && tableSettings.isPluginUsed(), tableSettings == null || tableSettings.isLedTypeSupported());
        nameLabel.setText(tableData.getName());
        typeLabel.setText(DirectB2SData.getTableType(tableData.getTableType()));
        authorLabel.setText(tableData.getAuthor());
        artworkLabel.setText(tableData.getArtwork());
        grillLabel.setText(String.valueOf(tableData.getGrillHeight()));
        b2sElementsLabel.setText(String.valueOf(tableData.getB2sElements()));
        playersLabel.setText(String.valueOf(tableData.getNumberOfPlayers()));
        filesizeLabel.setText(FileUtils.readableFileSize(tableData.getFilesize()));
        bulbsLabel.setText(String.valueOf(tableData.getIlluminations()));
        modificationDateLabel.setText(tableData.getModificationDate() != null ? SimpleDateFormat.getDateTimeInstance().format(Date.from(tableData.getModificationDate())) : "");

        if (tableData.isBackgroundAvailable()) {
          resolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.loading"));
          JFXFuture.supplyAsync(() -> new Image(client.getBackglassServiceClient().getDirectB2sPreviewBackgroundUrl(tableData.getEmulatorId(), tableData.getFilename(), true), false))
              .thenAcceptLater(imageToLoad -> {
                // another table or version has been selected meanwhile
                if (generation != imageGeneration) {
                  return;
                }
                if (imageToLoad.isError()) {
                  LOG.error("Cannot load the backglass image of {}: {}", tableData.getFilename(), String.valueOf(imageToLoad.getException()));
                  thumbnailImage.setImage(null);
                  resolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.failed_to_read_image_data"));
                  return;
                }
                thumbnailImage.setImage(imageToLoad);
                if (tableSettings != null && tableSettings.isHideB2SBackglass()) {
                  resolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.backglass_hidden"));
                  JFXHelper.setImageDisabled(thumbnailImage, true);
                }
                else {
                  resolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.resolution", (int) imageToLoad.getWidth(), (int) imageToLoad.getHeight()));
                }
              });
        }
        else {
          thumbnailImage.setImage(null);
          resolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.failed_to_read_image_data"));
        }

        if (tableData.isDmdImageAvailable()) {
          dmdResolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.loading"));
          JFXFuture.supplyAsync(() -> new Image(client.getBackglassServiceClient().getDirectB2sDmdUrl(tableData.getEmulatorId(), tableData.getFilename()), false))
              .thenAcceptLater(image -> {
                if (generation != imageGeneration) {
                  return;
                }
                if (image.isError()) {
                  LOG.error("Cannot load the DMD image of {}: {}", tableData.getFilename(), String.valueOf(image.getException()));
                  dmdThumbnailImage.setImage(null);
                  dmdResolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.failed_to_read_image_data"));
                  return;
                }
                dmdThumbnailImage.setImage(image);
                if (tableSettings != null && tableSettings.isHideB2SDMD()) {
                  dmdResolutionLabel.setText(Messages.get("backglass.directb2s_admin_filter.b2s_dmd_hidden"));
                  JFXHelper.setImageDisabled(dmdThumbnailImage, true);
                }
                else {
                  dmdResolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.resolution", (int) image.getWidth(), (int) image.getHeight()));
                }
              });
        }
        else {
          dmdResolutionLabel.setText(Messages.get("tables.tables_sidebar_directb2s.no_dmd_background_available"));
        }

        if (tableSettings != null) {
          setDisable(b2sSettings, false);

          hideGrill.setValue(VISIBILITIES.stream().filter(v -> v.getId() == tableSettings.getHideGrill()).findFirst().orElse(null));
          hideB2SDMD.selectedProperty().setValue(tableSettings.isHideB2SDMD());
          hideB2SBackglass.selectedProperty().setValue(tableSettings.isHideB2SBackglass());
          hideDMD.setValue(VISIBILITIES.stream().filter(v -> v.getId() == tableSettings.getHideDMD()).findFirst().orElse(null));
          skipLampFrames.getValueFactory().valueProperty().set(tableSettings.getLampsSkipFrames());
          skipGIFrames.getValueFactory().valueProperty().set(tableSettings.getGiStringsSkipFrames());
          skipSolenoidFrames.getValueFactory().valueProperty().set(tableSettings.getSolenoidsSkipFrames());
          skipLEDFrames.getValueFactory().valueProperty().set(tableSettings.getLedsSkipFrames());
          lightBulbOn.selectedProperty().setValue(tableSettings.isGlowBulbOn());
          glowing.setValue(GLOWINGS.stream().filter(v -> v.getId() == tableSettings.getGlowIndex()).findFirst().orElse(null));
          usedLEDType.setValue(TABLE_LED_TYPES.stream().filter(v -> v.getId() == tableSettings.getUsedLEDType()).findFirst().orElse(null));
          startBackground.setValue(VISIBILITIES.stream().filter(v -> v.getId() == tableSettings.getStartBackground()).findFirst().orElse(null));
          formToPosition.setValue(FORM_POSITIONS.stream().filter(v -> v.getId() == tableSettings.getFormToPosition()).findFirst().orElse(null));
          startAsExe.setValue(START_AS_EXE.stream().filter(v -> v.getId() == tableSettings.getStartAsEXE()).findFirst().orElse(null));
          dualModes.setValue(DUAL_MODES.stream().filter(v -> v.getId() == tableSettings.getDualMode()).findFirst().orElse(null));

          DirectB2ServerSettings serverSettings = client.getBackglassServiceClient().getServerSettings();
          if (serverSettings != null) {
            boolean serverLaunchAsExe = serverSettings.getDefaultStartMode() == DirectB2ServerSettings.EXE_START_MODE;
            startAsExeServer.setSelected(serverLaunchAsExe);
          }
        }

        startAsExeServer.setDisable(true);

        // a table without ROM has no settings of the B2S server
        boolean noSettings = tableSettings == null;
        boolean noIlluminations = noSettings || tableData.getIlluminations() == 0;
        boolean noGlow = noSettings || tableSettings.getUsedLEDType() == 1;
        hideGrill.setDisable(noSettings || tableData.getGrillHeight() == 0);
        skipGIFrames.setDisable(noIlluminations);
        skipSolenoidFrames.setDisable(noIlluminations);
        skipLampFrames.setDisable(noIlluminations);
        skipLEDFrames.setDisable(noIlluminations);
        glowing.setDisable(noGlow);
        lightBulbOn.setDisable(noGlow);
        dualModes.setDisable(noSettings || tableData.getDualBackglass() == 0);

        // all controls are populated now, re-enable the settings listeners
        refreshing = false;
        setSaveEnabled(true);
      });
    }
    else {
      refreshing = false;
    }
  }

  private void setDisable(Pane parent, boolean disabled) {
    for (Node child : parent.getChildren()) {
      child.setDisable(disabled);
    }
  }

  public void setRootController(TablesController tablesController) {
    this.tablesController = tablesController;
  }

  @Override
  public void preferencesChanged(PreferenceType preferenceType) {
    if (preferenceType.equals(PreferenceType.backglassServer)) {
      this.setGame(this.game);
    }
  }
}