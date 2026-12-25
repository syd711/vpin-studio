package de.mephisto.vpin.ui.recorder;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.games.FilterSettings;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.recorder.*;
import de.mephisto.vpin.restclient.validation.*;
import de.mephisto.vpin.ui.*;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.monitor.MonitoringManager;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import de.mephisto.vpin.ui.recorder.panels.ScreenRecorderPanelController;
import de.mephisto.vpin.ui.tables.*;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingColumn;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.tables.panels.PlayButtonController;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.ProgressDialog;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.apache.commons.collections4.ListUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.stage;
import static de.mephisto.vpin.ui.tables.TableOverviewController.ALL_VPX_ID;
import static de.mephisto.vpin.ui.tables.TableOverviewController.createAssetStatus;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class RecorderController extends BaseTableController<GameRepresentation, GameRepresentationModel>
    implements Initializable, StudioFXController, ListChangeListener<GameRepresentationModel>, PreferenceChangeListener, StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(RecorderController.class);

  private static final String EMULATOR_SELECTION = "recorderEmulatorSelection";
  private final Debouncer debouncer = new Debouncer();
  public static final int DEBOUNCE_MS = 200;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnSelection;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDisplayName;

  @FXML
  private CheckBox selectAllCheckbox;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private VBox recordingOptions;

  @FXML
  private Node noScreensInfo;

  @FXML
  private Button reloadBtn;

  @FXML
  private Button dataManagerBtn;

  @FXML
  private Button tableNavigateBtn;

  @FXML
  private Button stopBtn;

  @FXML
  private Button recordBtn;

  @FXML
  private Button autoSelectBtn;

  @FXML
  private MenuButton screenMenuButton;

  @FXML
  private Spinner<Integer> refreshInterval;

  private final AtomicBoolean screenRefreshQueued = new AtomicBoolean(false);

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDateModified;

  @FXML
  private HBox actionBar;

  private final Map<VPinScreen, TableColumn<GameRepresentationModel, GameRepresentationModel>> screenColumns = new HashMap<>();

  /**
   * The screens the panels, columns and the menu have been created for
   */
  private List<FrontendPlayerDisplay> recordingScreens = Collections.emptyList();

  private final List<ScreenRecorderPanelController> screenRecorderPanelControllers = new ArrayList<>();

  private List<Integer> ignoredEmulators = null;

  private GameEmulatorChangeListener gameEmulatorChangeListener;

  /** An emulator has been deleted while this view was not active */
  private boolean reloadRequired = false;

  private PlayButtonController playButtonController;

  private volatile boolean active = false;
  private Thread screenRefresher;

  private final RecordingDataSummary selection = new RecordingDataSummary();

  /**
   * Table to select once the tables are loaded, set when another view navigates to the recorder for a table
   */
  private int pendingGameId = -1;
  @Nullable
  private List<VPinScreen> pendingScreens;

  // Add a public no-args constructor
  public RecorderController() {
  }


  @FXML
  private void onAutoSelect(ActionEvent e) {
    ValidationSettings validationSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VALIDATION_SETTINGS, ValidationSettings.class);
    ValidationProfile defaultProfile = validationSettings.getDefaultProfile();

    // collect the visible video screens on the FX thread, the media lookup runs in the background
    List<VPinScreen> videoScreens = new ArrayList<>();
    for (Map.Entry<VPinScreen, TableColumn<GameRepresentationModel, GameRepresentationModel>> entry : screenColumns.entrySet()) {
      if (!entry.getValue().isVisible()) {
        continue;
      }
      ValidatorMedia media = defaultProfile.getOrCreateConfig(entry.getKey().getValidationCode()).getMedia();
      if (!media.equals(ValidatorMedia.image) && !media.equals(ValidatorMedia.audio)) {
        videoScreens.add(entry.getKey());
      }
    }
    List<Integer> gameIds = tableView.getItems().stream().map(GameRepresentationModel::getGameId).toList();

    autoSelectBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> {
      List<RecordingData> result = new ArrayList<>();
      for (Integer gameId : gameIds) {
        FrontendMediaRepresentation gameMedia = client.getGameMediaService().getGameMedia(gameId);
        List<VPinScreen> screens = new ArrayList<>();
        for (VPinScreen screen : videoScreens) {
          ValidationConfig config = defaultProfile.getOrCreateConfig(screen.getValidationCode());
          FrontendMediaItemRepresentation defaultMediaItem = gameMedia.getDefaultMediaItem(screen);
          if (isMissing(screen, defaultMediaItem) && config.getOption().equals(ValidatorOption.mandatory)) {
            screens.add(screen);
          }
        }
        if (!screens.isEmpty()) {
          RecordingData data = new RecordingData();
          data.setGameId(gameId);
          data.setScreens(screens);
          result.add(data);
        }
      }
      return result;
    }).thenAcceptLater(result -> {
      autoSelectBtn.setDisable(false);
      selection.clear();
      selection.addAll(result);
      this.doReload(false);
    }).onErrorLater(ex -> {
      autoSelectBtn.setDisable(false);
      LOG.error("Auto selection failed: {}", ex.getMessage(), ex);
      WidgetFactory.showAlert(stage, Messages.get("dialog.auto_select_failed"), ex.getMessage());
    });
  }

  /**
   * The Studio also lists the "(DMD)" and "(FullDMD)" media in Standalone mode, but VPX does not show it.
   */
  private static boolean isMissing(@NonNull VPinScreen screen, @Nullable FrontendMediaItemRepresentation item) {
    return item == null || (Studio.Features.IS_STANDALONE && item.getName() != null && !VpxMediaFiles.isShownByVpx(screen, item.getName()));
  }

  @FXML
  private void onOpenTable(ActionEvent e) {
    GameRepresentationModel selectedItem = tableView.getSelectionModel().getSelectedItem();
    if (selectedItem != null) {
      NavigationController.navigateTo(NavigationItem.Tables, new NavigationOptions(selectedItem.getGame().getId()));
    }
  }

  @FXML
  private void onSettings() {
    PreferencesController.open("validators_screens");
  }

  @FXML
  public void onStop() {
    Dialogs.killFrontend();
  }

  @FXML
  private void onRecord() {
    JobDescriptor recording = client.getRecorderService().isRecording();
    if (recording != null) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.recorder_active"), Messages.get("dialog.another_recording_is_still_active"), Messages.get("dialog.please_wait_or_cancel_all_active_recordings"), Messages.get("dialog.stop_recordings"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        // the user wants to wait for the active recording
        return;
      }
      client.getRecorderService().stopRecording(recording);
    }
    RecorderDialogs.openRecordingDialog(this, this.emulatorCombo.getValue(), selection);
  }

  @FXML
  private void onReload() {
    ProgressDialog.createProgressDialog(ClearCacheProgressModel.getReloadGamesClearCacheModel(true));
    this.doReload(true);
  }

  @FXML
  private void onDelete() {
  }

  @FXML
  public void onTableEdit() {
    GameRepresentation selectedItems = getSelection();
    if (selectedItems != null) {
      if (Studio.client.getFrontendService().isFrontendRunning()) {
        if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
          TableDialogs.openTableDataDialog(null, selectedItems);
        }
        return;
      }
      TableDialogs.openTableDataDialog(null, selectedItems);
    }
  }

  private void doReload(boolean clearCache) {
    startReload(Messages.get("recorder.recorder.loading_tables"));

    if (clearCache) {
      client.getFrontendService().getScreenSummary(true);
    }
    refreshEmulators();
    refreshPlaylists();

    this.searchTextField.setDisable(true);
    this.reloadBtn.setDisable(true);
    this.dataManagerBtn.setDisable(true);
    this.tableNavigateBtn.setDisable(true);

    //GameRepresentation selection = getSelection();
    GameRepresentationModel selectedItem = tableView.getSelectionModel().getSelectedItem();
    GameEmulatorRepresentation value = this.emulatorCombo.getSelectionModel().getSelectedItem();
    int id = value != null ? value.getId() : ALL_VPX_ID;

    JFXFuture.supplyAsync(() -> {
          if (clearCache) {
            client.getGameService().clearCache(id);
          }

          return id == ALL_VPX_ID
              ? client.getGameService().getVpxGamesCached()
              : client.getGameService().getGamesByEmulator(id);
        })
        .onErrorSupply(e -> {
          Platform.runLater(() -> WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.loading_tables_failed", e.getMessage())));
          return Collections.emptyList();
        })
        .thenAcceptLater(data -> {
          // as the load of tables could take some time, users may have switched to another emulators in between
          // if this is the case, do not refresh the UI with the results
          GameEmulatorRepresentation valueAfterSearch = this.emulatorCombo.getValue();
          if (valueAfterSearch != null && valueAfterSearch.getId() != id) {
            return;
          }

          setItems(data);
          refreshFilters();

          if (data.isEmpty()) {
            tableView.setPlaceholder(new Label(Messages.get("recorder.recorder.no_tables_found")));
          }
          this.searchTextField.setDisable(false);
          this.reloadBtn.setDisable(false);
          tableView.requestFocus();

          if (selectedItem == null || !tableView.getItems().contains(selectedItem)) {
            tableView.getSelectionModel().select(0);
          }
          else {
            tableView.getSelectionModel().select(selectedItem);
          }

          this.recordBtn.setDisable(!isRecordable());
          if (clearCache) {
            refreshRecordingScreens();
          }
          endReload();
          applyPendingSelection();
        });
  }

  /**
   * Selects and checks the table another view navigated to (e.g. the validation popover of the table overview),
   * only for the given screens if they are recordable. Switches the emulator if the table is not in the list.
   */
  private void applyPendingSelection() {
    if (pendingGameId <= 0) {
      return;
    }
    int gameId = pendingGameId;
    Optional<GameRepresentationModel> model = tableView.getItems().stream().filter(m -> m.getGameId() == gameId).findFirst();
    if (model.isEmpty()) {
      GameEmulatorRepresentation emulator = emulatorCombo.getValue();
      GameRepresentation game = client.getGameService().getGame(gameId);
      if (game != null && emulator != null && emulator.getId() != ALL_VPX_ID && emulator.getId() != game.getEmulatorId()) {
        Optional<GameEmulatorRepresentation> gameEmulator = emulatorCombo.getItems().stream().filter(e -> e.getId() == game.getEmulatorId()).findFirst();
        if (gameEmulator.isPresent()) {
          // the emulator listener reloads the tables and calls this method again
          emulatorCombo.setValue(gameEmulator.get());
          return;
        }
      }
      // filtered out or not recordable, nothing to select
      pendingGameId = -1;
      return;
    }
    pendingGameId = -1;

    RecordingData recordingData = createRecordingData(gameId);
    if (pendingScreens != null) {
      List<VPinScreen> screens = recordingData.getScreens().stream().filter(pendingScreens::contains).toList();
      if (!screens.isEmpty()) {
        recordingData.setScreens(new ArrayList<>(screens));
      }
    }
    pendingScreens = null;
    selection.remove(gameId);
    selection.add(recordingData);

    tableView.getSelectionModel().clearSelection();
    tableView.getSelectionModel().select(model.get());
    tableView.scrollTo(model.get());
    refreshSelection();
  }

  public GameEmulatorRepresentation getEmulatorSelection() {
    GameEmulatorRepresentation selectedEmu = this.emulatorCombo.getSelectionModel().getSelectedItem();
    return selectedEmu == null || selectedEmu.getId() == ALL_VPX_ID ? null : selectedEmu;
  }

  public void refreshFilters() {
    getFilterController().applyFilters();
  }

  @FXML
  public void onMediaEdit() {
    GameRepresentation selectedItems = getSelection();
    if (selectedItems != null) {
      TableDialogs.openTableAssetsDialog(tablesController.getTableOverviewController(), selectedItems, VPinScreen.BackGlass);
    }
  }

  @FXML
  private void onTableMouseClicked(MouseEvent mouseEvent) {
    if (mouseEvent.getButton().equals(MouseButton.PRIMARY)) {
      if (mouseEvent.getClickCount() == 2) {
        if (mouseEvent.isShiftDown()) {
          onMediaEdit();
          return;
        }
        onTableEdit();
      }
    }
  }


  @Override
  protected GameRepresentationModel toModel(GameRepresentation game) {
    return new GameRepresentationModel(game);
  }

  /**
   * "All VPX Tables" and the server side filter include the tables of all emulators, in Standalone mode only the ones
   * that support media are recorded.
   */
  @Override
  protected Predicate<GameRepresentationModel> narrowPredicate(Predicate<GameRepresentationModel> panelPredicate) {
    return panelPredicate.and(model -> MediaSupport.isSupported(model.getGame()));
  }

  private void refreshEmulators() {
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    this.emulatorCombo.valueProperty().removeListener(gameEmulatorChangeListener);
    GameEmulatorRepresentation selectedEmu = this.emulatorCombo.getSelectionModel().getSelectedItem();

    this.emulatorCombo.setDisable(true);
    List<GameEmulatorRepresentation> filtered = MediaSupport.filterEmulators(client.getEmulatorService().getFilteredEmulatorsWithAllVpx(uiSettings));

    this.emulatorCombo.setItems(FXCollections.observableList(filtered));
    this.emulatorCombo.setDisable(false);

    if (selectedEmu == null) {
      this.emulatorCombo.getSelectionModel().select(TableOverviewController.getInitialEmulatorSelection(filtered, EMULATOR_SELECTION));
    }
    else {
      int selectedId = selectedEmu.getId();
      filtered.stream().filter(e -> e.getId() == selectedId).findFirst()
          .ifPresentOrElse(
              e -> this.emulatorCombo.getSelectionModel().select(e),
              () -> this.emulatorCombo.getSelectionModel().select(TableOverviewController.getInitialEmulatorSelection(filtered, EMULATOR_SELECTION)));
    }

    this.emulatorCombo.valueProperty().addListener(gameEmulatorChangeListener);
  }

  @Override
  public void onViewActivated(NavigationOptions options) {
    MonitoringManager.getInstance().setRecordingRefreshIntervalSec(refreshInterval.getValue());
    NavigationController.setBreadCrumb(Arrays.asList(Messages.get("navigation.media_recorder")));
    refreshEmulators();

    if (options != null && options.getGameId() > 0) {
      pendingGameId = options.getGameId();
      pendingScreens = null;
      if (options.getModel() instanceof List<?> screens) {
        pendingScreens = screens.stream().filter(VPinScreen.class::isInstance).map(VPinScreen.class::cast).toList();
      }
    }

    if (models.isEmpty() || reloadRequired) {
      reloadRequired = false;
      doReload(false);
    }
    else {
      // after the activation below, the screen cells only show their check boxes in an active view
      Platform.runLater(this::applyPendingSelection);
    }

    Platform.runLater(this::refreshScreens);
    // the windows may have been changed in the "Screens" view
    refreshRecordingScreens();

    this.active = true;
    // the view can be activated several times in a row, keep a single refresh thread
    if (screenRefresher != null && screenRefresher.isAlive()) {
      return;
    }
    screenRefresher = new Thread(() -> {
      try {
        LOG.info("Launched preview refresh thread.");
        while (active) {
          // do not queue another refresh while the previous one is still waiting for the FX thread
          if (screenRefreshQueued.compareAndSet(false, true)) {
            Platform.runLater(() -> {
              screenRefreshQueued.set(false);
              refreshScreens();
            });
          }
          Thread.sleep(1000);
        }
      }
      catch (Exception e) {
        LOG.error("Error in screen refresh thread: " + e.getMessage(), e);
      }
      finally {
        LOG.info("Exited preview refresh thread.");
      }
    }, "Recorder Preview Refresher");
    screenRefresher.setDaemon(true);
    screenRefresher.start();
  }

  @Override
  public void onViewDeactivated() {
    MonitoringManager.getInstance().setRecordingRefreshIntervalSec(Integer.MAX_VALUE);
    this.active = false;
  }

  @Override
  public void onChanged(Change<? extends GameRepresentationModel> c) {

  }

  @Override
  public void preferencesChanged(String key, Object value) {
    // refresh emulators only when they have been loaded first time
    if (PreferenceNames.UI_SETTINGS.equals(key)) {
      UISettings uiSettings = (UISettings) value;
      if (!ListUtils.isEqualList(ignoredEmulators, uiSettings.getIgnoredEmulatorIds())) {
        this.ignoredEmulators = uiSettings.getIgnoredEmulatorIds();
        refreshEmulators();
      }
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize(Messages.get("dialog.noun_table"), Messages.get("dialog.noun_tables"), new RecorderColumnSorter(this));
    // the table overview is the initial view and always loaded, its dialogs are reused here
    setRootController(TablesController.INSTANCE);
    recordingOptions.setFillWidth(true);
    noScreensInfo.managedProperty().bind(noScreensInfo.visibleProperty());


    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    this.ignoredEmulators = uiSettings.getIgnoredEmulatorIds();

    gameEmulatorChangeListener = new GameEmulatorChangeListener();

    client.getPreferenceService().addListener(this);
    NavigationController.setBreadCrumb(List.of(Messages.get("navigation.media_recorder")));

    super.loadFilterPanel(TableFilterController.class, "scene-tables-overview-filter.fxml");
    super.loadPlaylistCombo();

    RecorderSettings recorderSettingsLookup = client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);
    if (recorderSettingsLookup == null) {
      recorderSettingsLookup = new RecorderSettings();
    }
    final RecorderSettings recorderSettings = recorderSettingsLookup;

    BaseLoadingColumn.configureColumn(columnDisplayName, (value, model) -> {
      Label label = new Label(value.getGameDisplayName());
      label.getStyleClass().add("sm-text");
      label.setStyle(TableOverviewController.getLabelCss(value));

      String tooltip = value.getGameFilePath();
      if (value.getGameFilePath() != null) {
        label.setTooltip(new Tooltip(tooltip));
      }
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnDateModified, (value, model) -> {
      Label label = null;
      if (value.getDateUpdated() != null) {
        label = new Label(TableOverviewController.dateFormat.format(value.getDateUpdated()));
      }
      else {
        label = new Label("-");
      }
      label.getStyleClass().add("sm-text");
      return label;
    }, this, true);


    BaseLoadingColumn.configureColumn(columnSelection, (value, model) -> {
      CheckBox columnCheckbox = new CheckBox();
      columnCheckbox.setUserData(value);
      columnCheckbox.setSelected(selection.contains(value.getId()));
      columnCheckbox.getStyleClass().add("sm-text");
      columnCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
        @Override
        public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
          if (newValue) {
            RecordingData recordingData = createRecordingData(value.getId());
            selection.add(recordingData);
          }
          else {
            selection.remove(value.getId());
          }
          refreshSelection();
        }
      });
      return columnCheckbox;
    }, this, true);

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 60, recorderSettings.getRefreshInterval());
    refreshInterval.setValueFactory(factory);
    refreshInterval.valueProperty().addListener((observable, oldValue, newValue) -> {
      debouncer.debounce("refresh", () -> {
        refreshScreens();
        MonitoringManager.getInstance().setRecordingRefreshIntervalSec(refreshInterval.getValue());
        RecorderSettingsUpdater.update(settings -> settings.setRefreshInterval(newValue));
      }, 300);
    });

    selectAllCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (!newValue) {
          selection.clear();
        }
        else {
          selection.clear();
          ObservableList<GameRepresentationModel> items = tableView.getItems();
          selection.addAll(items.stream().map(g -> createRecordingData(g.getGameId())).collect(Collectors.toList()));
        }
        refreshSelection();
      }
    });

    tableView.getSelectionModel().selectedItemProperty().addListener(new ChangeListener<GameRepresentationModel>() {
      @Override
      public void changed(ObservableValue<? extends GameRepresentationModel> observable, GameRepresentationModel oldValue, GameRepresentationModel newValue) {
        dataManagerBtn.setDisable(newValue == null);
        tableNavigateBtn.setDisable(newValue == null);
        if (newValue != null) {
          playButtonController.setData(newValue.getGame());
        }
        else {
          playButtonController.setData(null);
        }

        if (newValue != null) {
          EventManager.getInstance().notifyTableSelectionChanged(Collections.singletonList(newValue.getGame()));
        }
      }
    });

    setRecordingScreens(client.getRecorderService().getRecordingScreens());

    this.recordBtn.setDisable(true);
    labelCount.setText(Messages.get("recorder.recorder.no_tables_selected"));

    try {
      FXMLLoader loader = new FXMLLoader(PlayButtonController.class.getResource("play-btn.fxml"));
      loader.setResources(Messages.getBundle());
      Parent playBtnRoot = loader.load();
      playButtonController = loader.getController();
      playButtonController.setDisable(true);
      int i = actionBar.getChildren().indexOf(stopBtn);
      actionBar.getChildren().add(i, playBtnRoot);
      PlayButtonController.attachStopButton(stopBtn);
    }
    catch (IOException e) {
      LOG.error("Failed to load play button: " + e.getMessage(), e);
    }

    EventManager.getInstance().addListener(this);
  }

  /**
   * Updates the panels, columns and the menu if the screens or their sizes have been changed since they were created.
   */
  private void refreshRecordingScreens() {
    JFXFuture.supplyAsync(() -> client.getRecorderService().getRecordingScreens())
        .thenAcceptLater(screens -> {
          // empty if the request failed
          if (!screens.isEmpty() && !toKey(screens).equals(toKey(this.recordingScreens))) {
            LOG.info("The recording screens have been changed to {}", screens);
            setRecordingScreens(screens);
            refreshSelection();
          }
        })
        .onErrorLater(e -> LOG.error("Failed to refresh the recording screens: {}", e.getMessage(), e));
  }

  /**
   * The displays are only compared by their name
   */
  private static List<String> toKey(@NonNull List<FrontendPlayerDisplay> screens) {
    return screens.stream().map(s -> s.getScreen() + ": " + s).toList();
  }

  private void setRecordingScreens(@NonNull List<FrontendPlayerDisplay> screens) {
    this.recordingScreens = screens;

    // only adds the missing options: the ones of a screen that is not available at the moment are kept
    RecorderSettingsUpdater.update(settings -> screens.forEach(settings::getRecordingScreenOption));
    RecorderSettings recorderSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);

    recordingOptions.getChildren().clear();
    screenRecorderPanelControllers.clear();
    for (FrontendPlayerDisplay screen : screens) {
      try {
        FXMLLoader loader = new FXMLLoader(ScreenRecorderPanelController.class.getResource("screen-recorder-panel.fxml"));
        loader.setResources(Messages.getBundle());
        Parent panelRoot = loader.load();
        ScreenRecorderPanelController screenPanelController = loader.getController();
        screenRecorderPanelControllers.add(screenPanelController);
        screenPanelController.setVisible(recorderSettings.isEnabled(screen.getScreen()));
        screenPanelController.setData(this, screen);
        recordingOptions.getChildren().add(panelRoot);
      }
      catch (IOException e) {
        LOG.error("failed to load recorder options tab: " + e.getMessage(), e);
      }
    }
    refreshNoScreensInfo();

    tableView.getColumns().removeAll(screenColumns.values());
    screenColumns.clear();
    for (FrontendPlayerDisplay screen : screens.reversed()) {
      TableColumn<GameRepresentationModel, GameRepresentationModel> column = new TableColumn<>(screen.getName());
      column.setPrefWidth(130);
      column.setId(screen.getScreen().name());
      if (screen.getScreen().equals(VPinScreen.DMD) || screen.getScreen().equals(VPinScreen.Topper)) {
        column.setPrefWidth(90);
      }
      column.setStyle("-fx-alignment: CENTER;");
      BaseLoadingColumn.configureColumn(column, (value, model) -> createScreenCell(value, model, screen.getScreen()), this, recorderSettings.isEnabled(screen.getScreen()));

      CheckBox cb = new CheckBox();
      column.setGraphic(cb);
      cb.selectedProperty().addListener(new ColumnCheckboxListener(screen.getScreen(), column));

      tableView.getColumns().add(2, column);
      screenColumns.put(screen.getScreen(), column);
    }

    // screens without a column can't be unchecked anymore
    selection.getRecordingData().forEach(data ->
        data.setScreens(new ArrayList<>(data.getScreens().stream().filter(screenColumns::containsKey).toList())));
    refreshScreenMenu();
  }

  /**
   * @return true if tables are selected and at least one of the available screens is enabled
   */
  private boolean isRecordable() {
    return !selection.isEmpty() && screenRecorderPanelControllers.stream().anyMatch(ScreenRecorderPanelController::isVisible);
  }

  /**
   * @return true if all tables of the selection are launched with VPX 10.9
   */
  public boolean isVpx109Selection(@NonNull RecordingDataSummary summary) {
    Set<Integer> gameIds = new HashSet<>(summary.getGameIds());
    Set<Integer> emulatorIds = models.stream().filter(m -> gameIds.contains(m.getGameId())).map(m -> m.getGame().getEmulatorId()).collect(Collectors.toSet());
    return !emulatorIds.isEmpty() && emulatorIds.stream().map(id -> client.getEmulatorService().getGameEmulator(id))
        .allMatch(e -> e != null && e.isVpx109Emulator());
  }

  private void refreshScreenMenu() {
    RecorderSettings recorderSettingsLookup = client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);
    if (recorderSettingsLookup == null) {
      recorderSettingsLookup = new RecorderSettings();
    }
    final RecorderSettings recorderSettings = recorderSettingsLookup;

    screenMenuButton.getItems().clear();
    for (FrontendPlayerDisplay recordingScreen : recordingScreens) {
      VPinScreen screen = recordingScreen.getScreen();
      CustomMenuItem item = new CustomMenuItem();
      CheckBox checkBox = new CheckBox();
      checkBox.setText(recordingScreen.getName());
      checkBox.getStyleClass().add("sm-text");
      checkBox.setStyle("-fx-font-size: 1em;-fx-padding: 0 6 0 6;");
      checkBox.setPrefHeight(30);
      checkBox.setSelected(recorderSettings.isEnabled(screen));
      item.setContent(checkBox);
      item.setGraphic(WidgetFactory.createIcon("mdi2m-monitor"));
      item.setOnAction(actionEvent -> {
        RecorderSettings rSettingsLookup = client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);
        if (rSettingsLookup == null) {
          rSettingsLookup = new RecorderSettings();
        }
        final RecorderSettings rSettings = rSettingsLookup;

        rSettings.getRecordingScreenOption(recordingScreen).setEnabled(checkBox.isSelected());
        client.getPreferenceService().setJsonPreference(rSettings);

        TableColumn<?, ?> column = screenColumns.get(screen);
        if (column != null) {
          column.setVisible(checkBox.isSelected());
        }
        refreshSelection();
      });

      TableColumn<?, ?> column = screenColumns.get(screen);
      if (column != null) {
        column.setVisible(recorderSettings.getRecordingScreenOption(recordingScreen).isEnabled());
      }

      screenMenuButton.getItems().add(item);
    }
  }

  @NonNull
  private RecordingData createRecordingData(int id) {
    RecordingData recordingData = new RecordingData();
    recordingData.setGameId(id);
    recordingData.setScreens(getEnabledScreens());
    return recordingData;
  }

  @NonNull
  private HBox createScreenCell(GameRepresentation value, GameRepresentationModel model, VPinScreen screen) {
    HBox column = new HBox(3);

    if (this.active) {
      column.setAlignment(Pos.CENTER);
      CheckBox columnCheckbox = new CheckBox();
      columnCheckbox.setUserData(value);
      columnCheckbox.setSelected(selection.contains(value.getId()) && selection.get(model.getGameId()).containsScreen(screen));
      columnCheckbox.getStyleClass().add("sm-text");
      columnCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
        @Override
        public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
          if (!newValue) {
            if (selection.contains(value.getId())) {
              selection.get(value.getId()).removeScreen(screen);
            }
          }
          else {
            if (!selection.contains(value.getId())) {
              RecordingData recordingData = createRecordingData(value.getId());
              recordingData.clear();
              selection.add(recordingData);
            }
            selection.get(value.getId()).addScreen(screen);
          }
          refreshSelection();
        }
      });

      Node assetStatus = createAssetStatus(value, model, screen, event -> {
        TableOverviewController overviewController = tablesController.getTableOverviewController();
        TableDialogs.openTableAssetsDialog(overviewController, value, screen);
      });
      column.getChildren().add(columnCheckbox);
      column.getChildren().add(assetStatus);
    }

    return column;
  }

  private List<VPinScreen> getEnabledScreens() {
    List<VPinScreen> result = new ArrayList<>();
    for (Map.Entry<VPinScreen, TableColumn<GameRepresentationModel, GameRepresentationModel>> entry : screenColumns.entrySet()) {
      if (entry.getValue().isVisible()) {
        result.add(entry.getKey());
      }
    }
    return result;
  }

  VPinScreen screenFromColumn(TableColumn<?, ?> column) {
    for (Map.Entry<VPinScreen, TableColumn<GameRepresentationModel, GameRepresentationModel>> sc : screenColumns.entrySet()) {
      if (column.equals(sc.getValue())) {
        return sc.getKey();
      }
    }
    return null;
  }

  @Override
  protected void applyTableCount() {
    //ignore
  }

  public void refreshSelection() {
    RecorderSettings recorderSettingsLookup = client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);
    if (recorderSettingsLookup == null) {
      recorderSettingsLookup = new RecorderSettings();
    }
    final RecorderSettings recorderSettings = recorderSettingsLookup;

    for (ScreenRecorderPanelController screenRecorderPanelController : screenRecorderPanelControllers) {
      screenRecorderPanelController.setVisible(recorderSettings.
          isEnabled(screenRecorderPanelController.getScreen()));
    }
    refreshNoScreensInfo();

    this.recordBtn.setDisable(!isRecordable());
    playButtonController.setDisable(!isRecordable());
    labelCount.setText(Messages.get("recorder.recorder.no_tables_selected"));
    if (!this.selection.isEmpty()) {
      if (this.selection.size() == 1) {
        labelCount.setText(Messages.get("dialog.table_selected_count", this.selection.size()));
      }
      else {
        labelCount.setText(Messages.get("dialog.tables_selected_count", this.selection.size()));
      }
    }
    tableView.refresh();
  }

  private void refreshNoScreensInfo() {
    noScreensInfo.setVisible(screenRecorderPanelControllers.stream().noneMatch(ScreenRecorderPanelController::isVisible));
  }

  public void refreshScreens() {
    long start = System.nanoTime();
    for (ScreenRecorderPanelController screenRecorderPanelController : screenRecorderPanelControllers) {
      screenRecorderPanelController.refresh();
    }
    long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    if (durationMs > refreshInterval.getValue() * 1000L) {
      LOG.warn("Total refresh time {}ms vs refresh interval of {}s", durationMs, refreshInterval.getValue());
    }
  }

  @Override
  public void tableChanged(int id, @Nullable String rom, @Nullable String gameName) {
    GameRepresentation refreshedGame = client.getGameService().getGame(id);
    if (refreshedGame != null) {
      GameRepresentationModel model = getModel(refreshedGame);
      if (model != null) {
        model.setBean(refreshedGame);
        model.reload(null);
      }
      else {
        // new table, add it to the list only if the emulator is matching
        GameEmulatorRepresentation value = this.emulatorCombo.getValue();
        if (value != null && MediaSupport.isSupported(refreshedGame) && (value.getId() == refreshedGame.getEmulatorId() || (value.getId() == ALL_VPX_ID && client.getEmulatorService().isVpxGame(refreshedGame)))) {
          models.addFirst( new GameRepresentationModel(refreshedGame));
        }
      }

      // force refresh the view for elements not observed by the table
      tableView.refresh();
    }
  }

  @Override
  public void preferencesChanged(PreferenceType preferenceType) {
    if (PreferenceType.validationSettings.equals(preferenceType)) {
      Platform.runLater(() -> {
        refreshSelection();
        refreshScreenMenu();
      });
    }
  }

  @Override
  public void emulatorDeleted(int emulatorId) {
    // the tables of the emulator must not be recorded anymore
    models.stream().map(GameRepresentationModel::getGame).filter(game -> game.getEmulatorId() == emulatorId)
        .forEach(game -> selection.remove(game.getId()));

    if (NavigationController.getActiveNavigation() == NavigationItem.MediaRecorder) {
      doReload(false);
    }
    else {
      // reloaded with the next activation
      reloadRequired = true;
    }
  }

  @Override
  public void tablesChanged() {
    Platform.runLater(() -> {
      tableView.refresh();
    });
  }

  @Override
  protected FilterSettings getFilterSettings() {
    return client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDINGS_FILTER_SETTINGS, RecorderFilterSettings.class);
  }

  //----------------------- Model classes ------------------------------------------------------------------------------

  class GameEmulatorChangeListener implements ChangeListener<GameEmulatorRepresentation> {
    @Override
    public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
      LOG.info("Emulator selection changed to {}", newValue);
      TableOverviewController.saveEmulatorSelection(EMULATOR_SELECTION, newValue);
      selection.clear();
      // callback to filter tables, once the data has been reloaded
      Platform.runLater(() -> {
        // just reload from cache
        doReload(false);
      });
    }
  }

  class ColumnCheckboxListener implements ChangeListener<Boolean> {
    private final VPinScreen screen;
    private final TableColumn<GameRepresentationModel, GameRepresentationModel> column;

    ColumnCheckboxListener(VPinScreen screen, TableColumn<GameRepresentationModel, GameRepresentationModel> column) {
      this.screen = screen;
      this.column = column;
    }

    @Override
    public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
      if (newValue) {
        ObservableList<GameRepresentationModel> items = tableView.getItems();
        for (GameRepresentationModel item : items) {
          if (!selection.contains(item.getGameId())) {
            RecordingData data = new RecordingData();
            data.setGameId(item.getGameId());
            selection.add(data);
          }
        }

        selection.getRecordingData().forEach(data -> data.addScreen(screen));
      }
      else {
        selection.getRecordingData().forEach(data -> data.removeScreen(screen));
      }
      refreshSelection();
    }
  }
}
