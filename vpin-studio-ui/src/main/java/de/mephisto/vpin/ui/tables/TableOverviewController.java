package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.ui.util.FilterPills;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.achievements.TableAchievements;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.BaseTableSettings;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.connectors.vps.VPS;
import de.mephisto.vpin.connectors.vps.model.VpsDiffTypes;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.backups.BackupDescriptorRepresentation;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.competitions.CompetitionRepresentation;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.*;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.GamesLoadingProgress;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.ui.jobs.JobPoller;
import de.mephisto.vpin.restclient.pinvol.PinVolPreferences;
import de.mephisto.vpin.restclient.pinvol.PinVolTableEntry;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.validation.*;
import de.mephisto.vpin.restclient.vps.VpsSettings;
import de.mephisto.vpin.ui.*;
import de.mephisto.vpin.ui.backglassmanager.BackglassManagerControllerUtils;
import de.mephisto.vpin.ui.backups.BackupDialogs;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.JobFinishedEvent;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.playlistmanager.PlaylistDialogs;
import de.mephisto.vpin.ui.tables.actions.BulkActions;
import de.mephisto.vpin.ui.tables.editors.AltSound2EditorController;
import de.mephisto.vpin.ui.tables.editors.AltSoundEditorController;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingColumn;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.tables.panels.PlayButtonController;
import de.mephisto.vpin.ui.tables.panels.UploadsButtonController;
import de.mephisto.vpin.ui.tables.validation.GameValidationTexts;
import de.mephisto.vpin.ui.tables.validation.TableValidationPopover;
import de.mephisto.vpin.ui.tables.vbsedit.VBSManager;
import de.mephisto.vpin.ui.tables.vps.VpsTableColumn;
import de.mephisto.vpin.ui.tables.vps.VpsTutorialColumn;
import de.mephisto.vpin.ui.util.*;
import de.mephisto.vpin.ui.vpxz.VPXZDialogs;
import javafx.collections.ObservableList;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.event.EventTarget;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.control.skin.TableHeaderRow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.controlsfx.control.PopOver;
import org.jspecify.annotations.Nullable;

import org.jspecify.annotations.NonNull;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableOverviewController extends BaseTableController<GameRepresentation, GameRepresentationModel> implements Initializable, StudioFXController, ListChangeListener<GameRepresentationModel>, PreferenceChangeListener, StudioEventListener {

  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final int ALL_VPX_ID = -10;

  private static final String EMULATOR_SELECTION = "tablesEmulatorSelection";

  /**
   * Returns the initial value for the emulator combos of the tables tabs:
   * the emulator persisted for the given key, if it still exists, otherwise "All VPX Tables" if available
   * (more than one VPX emulator), otherwise the emulator persisted by the "All Tables" view, falling back to the first entry.
   */
  public static GameEmulatorRepresentation getInitialEmulatorSelection(List<GameEmulatorRepresentation> emulators, String selectionKey) {
    if (emulators.isEmpty()) {
      return null;
    }
    Optional<GameEmulatorRepresentation> saved = findPersistedEmulator(emulators, selectionKey);
    if (saved.isPresent()) {
      return saved.get();
    }
    Optional<GameEmulatorRepresentation> allVpx = emulators.stream().filter(e -> e != null && e.getId() == ALL_VPX_ID).findFirst();
    if (allVpx.isPresent()) {
      return allVpx.get();
    }
    return findPersistedEmulator(emulators, EMULATOR_SELECTION).orElse(emulators.getFirst());
  }

  public static void saveEmulatorSelection(String selectionKey, GameEmulatorRepresentation emulator) {
    if (emulator != null) {
      LocalUISettings.saveProperty(selectionKey, String.valueOf(emulator.getId()));
    }
  }

  /**
   * The persisted emulator may have been deleted or ignored in the meantime, so it is only returned when it is still part of the list.
   */
  private static Optional<GameEmulatorRepresentation> findPersistedEmulator(List<GameEmulatorRepresentation> emulators, String selectionKey) {
    String savedId = LocalUISettings.getString(selectionKey);
    if (!StringUtils.isEmpty(savedId)) {
      try {
        int id = Integer.parseInt(savedId);
        return emulators.stream().filter(e -> e != null && e.getId() == id).findFirst();
      }
      catch (NumberFormatException e) {
        LOG.warn("Invalid persisted emulator selection '{}' for '{}'", savedId, selectionKey);
      }
    }
    return Optional.empty();
  }

  @FXML
  private Separator deleteSeparator;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDisplayName;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnVersion;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnPatchVersion;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnEmulator;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnVPS;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnRom;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnB2S;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnStatus;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnRating;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnAchievements;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnPUPPack;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnAltSound;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnMusic;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnAltColor;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnPinVol;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnPOV;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnINI;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnRES;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnVBS;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnHSType;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnPlaylists;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnTutorials;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDateAdded;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDateModified;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnLauncher;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnPlayfield;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnBackglass;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnLoading;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnLogo;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnWheel;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDMD;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnTopper;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnFullDMD;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnAudio;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnAudioLaunch;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnInfo;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnHelp;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnOther2;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnComment;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnBackupDate;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private Label validationErrorLabel;

  @FXML
  private Node validationErrorIcon;

  /**
   * The table whose issue the footer error box shows; its icon and title open the issue popover then
   */
  @Nullable
  private GameRepresentation validationPopoverGame;
  @Nullable
  private Tooltip validationPopoverTooltip;

  @FXML
  private Label validationErrorText;

  @FXML
  private ToolBar secondaryToolbar;

  /**
   * Status filter pills of the listed tables (FilterPills), like the ones of the backglass manager
   */
  @FXML
  private HBox statusPills;

  /**
   * ALL and ENABLED (= READY + ATTENTION) are groups, the others are the status of a table, see getStatus
   */
  private enum StatusFilter {
    ALL, ENABLED, READY, ATTENTION, DISABLED;

    private boolean matches(StatusFilter status) {
      return this == ALL || this == status || (this == ENABLED && status != DISABLED);
    }
  }

  private StatusFilter statusFilter = StatusFilter.ALL;

  private final Map<StatusFilter, ToggleButton> statusFilterPills = new EnumMap<>(StatusFilter.class);

  /**
   * The predicate of the filter panel (or the server side matches) the status filter narrows, the pill counts use it
   */
  private java.util.function.Predicate<GameRepresentationModel> panelPredicate = m -> true;

  private final Debouncer statusDebouncer = new Debouncer();

  @FXML
  private Node validationError;

  @FXML
  private Button tableEditBtn;

  @FXML
  private Button emulatorBtn;

  @FXML
  private Button componentBtn;

  @FXML
  private Button converterBtn;

  @FXML
  private Separator importSeparator;

  @FXML
  private Separator emulatorSeparator;

  @FXML
  private Separator mappingSeparator;

  @FXML
  private ToggleButton assetManagerViewBtn;

  @FXML
  private SplitMenuButton validateBtn;

  @FXML
  private Button assetManagerBtn;

  @FXML
  private Button bulkImporterBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button vpxzBtn;

  @FXML
  private Button playlistManagerBtn;

  @FXML
  private SplitMenuButton scanBtn;

  @FXML
  private MenuItem scanAllBtn;

  @FXML
  private Button stopBtn;

  @FXML
  private Button importBtn;

  @FXML
  private Button exportBtn;

  @FXML
  private Separator assetManagerSeparator;

  @FXML
  private Button validationIssuesBtn;

  @FXML
  private Button validationDismissAllBtn;

  @FXML
  private ToolBar toolbar;

  @FXML
  private HBox importUploadButtonGroup;

  @FXML
  private HBox validationButtonGroup;

  private boolean showVersionUpdates = true;
  private boolean showVpsUpdates = true;
  public static final DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd");
  public static final DateTimeFormatter dateTimeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  /** achievement progress of the default player by lower case ROM, null while not loaded */
  private volatile Map<String, TableAchievements> achievementsByRom;
  private final AtomicLong achievementsLoadId = new AtomicLong();

  private UISettings uiSettings;

  private List<ToggleableColumn> toggleableColumns = List.of();
  private VpsSettings vpsSettings;
  private ServerSettings serverSettings;
  private VPXZSettings vpxzSettings;
  private IScoredSettings iScoredSettings;

  private final List<Consumer<GameRepresentation>> reloadConsumers = new ArrayList<>();

  private boolean assetManagerMode = false;
  private TableOverviewContextMenu contextMenuController;
  private IgnoredValidationSettings ignoredValidations;

  private PlayButtonController playButtonController;
  private UploadsButtonController uploadsButtonController;

  private GameEmulatorChangeListener gameEmulatorChangeListener;

  /** An emulator has been deleted while this view was not active */
  private boolean reloadRequired = false;
  private GameStatus status;
  private VPinScreen assetScreenSelection;
  private Parent playBtn;
  private Parent uploadsButton;

  // Add a public no-args constructor
  public TableOverviewController() {
  }

  @FXML
  private void onEmulatorManager() {
    GameEmulatorRepresentation emu = emulatorCombo.getSelectionModel().getSelectedItem();
    if (emu != null) {
      NavigationController.navigateTo(NavigationItem.Emulators, new NavigationOptions(emulatorCombo.getSelectionModel().getSelectedItem()));
    }
  }

  /**
   * Opens the Visual Pinball tab of the component manager with the installation of the selected emulator.
   */
  @FXML
  private void onComponentManager() {
    GameEmulatorRepresentation emu = emulatorCombo.getValue();
    if (emu != null && emu.isManagedByComponentManager()) {
      NavigationController.navigateTo(NavigationItem.Updates, new NavigationOptions(emu));
    }
  }

  public void onTableReload() {
    List<GameRepresentation> selections = getSelections();
    for (GameRepresentation selection : selections) {
      client.getGameService().reload(selection.getId());
      EventManager.getInstance().notifyTableChange(selection.getId(), null);
    }
  }

  @FXML
  private void onPlaylistManager() {
    openPlaylistManager(playlistCombo.getValue());
  }

  private void openPlaylistManager(PlaylistRepresentation playlistRepresentation) {
    PlaylistDialogs.openPlaylistManager(this, playlistRepresentation);
  }

  @FXML
  private void onConvert() {
    TableDialogs.openConverterDialog(getSelections());
  }

  @FXML
  private void onBulkImporter() {
    TableDialogs.openBulkImporterDialog();
  }

  @FXML
  public void onAssetView() {
    // the view can always be left
    if (!assetManagerMode && !MediaSupport.isSupported(emulatorCombo.getValue())) {
      return;
    }
    tablesController.setSidebarVisible(true);

    tablesController.getTablesSideBarController().getTitledPaneMedia().setExpanded(false);

    assetManagerMode = !assetManagerMode;
    // also called from the context menu / Ctrl+M, so the toggle state follows the mode, not the click
    assetManagerViewBtn.setSelected(assetManagerMode);
    tablesController.getAssetViewSideBarController().setVisible(assetManagerMode);
    tablesController.getTablesSideBarController().setVisible(!assetManagerMode);
    converterBtn.setVisible(assetManagerMode);

    Platform.runLater(() -> {
      if (assetManagerMode) {
        tablesController.getAssetViewSideBarController().setGame(this.tablesController.getTableOverviewController(), getSelection(), assetScreenSelection == null ? VPinScreen.Wheel : assetScreenSelection);
        importUploadButtonGroup.setVisible(false);
        validationButtonGroup.setVisible(false);
      }
      else {
        importUploadButtonGroup.setVisible(true);
        validationButtonGroup.setVisible(true);
      }

      refreshViewAssetColumns(assetManagerMode);
      refreshColumns();

      GameRepresentation selectedItem = getSelection();
      clearSelection();
      if (selectedItem != null) {
        selectBeanInModel(selectedItem, false);
      }
    });
  }

  private void refreshViewAssetColumns(boolean assetManagerMode) {
    List<VPinScreen> supportedScreens = client.getFrontendService().getFrontendCached().getSupportedScreens();
    columnPlayfield.setVisible(supportedScreens.contains(VPinScreen.PlayField) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.PlayField.getValidationCode())));
    columnBackglass.setVisible(supportedScreens.contains(VPinScreen.BackGlass) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.BackGlass.getValidationCode())));
    columnLoading.setVisible(supportedScreens.contains(VPinScreen.Loading) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.Loading.getValidationCode())));
    columnLogo.setVisible(supportedScreens.contains(VPinScreen.Logo) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.Logo.getValidationCode())));
    columnWheel.setVisible(supportedScreens.contains(VPinScreen.Wheel) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.Wheel.getValidationCode())));
    columnDMD.setVisible(supportedScreens.contains(VPinScreen.DMD) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.DMD.getValidationCode())));
    columnTopper.setVisible(supportedScreens.contains(VPinScreen.Topper) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.Topper.getValidationCode())));
    columnFullDMD.setVisible(supportedScreens.contains(VPinScreen.Menu) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.Menu.getValidationCode())));
    columnAudio.setVisible(supportedScreens.contains(VPinScreen.Audio) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.Audio.getValidationCode())));
    columnAudioLaunch.setVisible(supportedScreens.contains(VPinScreen.AudioLaunch) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.AudioLaunch.getValidationCode())));
    columnInfo.setVisible(supportedScreens.contains(VPinScreen.GameInfo) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.GameInfo.getValidationCode())));
    columnHelp.setVisible(supportedScreens.contains(VPinScreen.GameHelp) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.GameHelp.getValidationCode())));
    columnOther2.setVisible(supportedScreens.contains(VPinScreen.Other2) && assetManagerMode && !ignoredValidations.isIgnored(String.valueOf(VPinScreen.Other2.getValidationCode())));
  }


  @FXML
  public void onMediaEdit() {
    GameRepresentation selectedItems = getSelection();
    if (selectedItems != null && MediaSupport.isSupported(selectedItems)) {
      TableDialogs.openTableAssetsDialog(this, selectedItems, VPinScreen.BackGlass);
    }
  }

  @FXML
  public void onVps() {
    GameRepresentation selectedItems = getSelection();
    if (selectedItems != null && !StringUtils.isEmpty(selectedItems.getExtTableVersionId())) {
      Studio.browse(VPS.getVpsTableUrl(selectedItems.getExtTableId()));
    }
  }

  @FXML
  public void onVpsResetUpdates() {
    List<GameRepresentation> selectedItems = getSelections();
    onVpsResetUpdates(selectedItems);
  }

  @FXML
  public void onResetRatings() {
    List<GameRepresentation> selectedItems = getSelections();
    for (GameRepresentation selectedItem : selectedItems) {
      setGameRating(selectedItem, -1);
    }
  }

  public static void onVpsResetUpdates(List<GameRepresentation> selectedItems) {
    List<GameRepresentation> collect = selectedItems.stream().filter(g -> !g.getVpsUpdates().isEmpty()).collect(Collectors.toList());
    ProgressDialog.createProgressDialog(new VPSResetProgressModel(collect));
  }

  @FXML
  public void onTableEdit() {
    GameRepresentation selectedItems = getSelection();
    if (selectedItems != null) {
      JFXFuture.supplyAsync(() -> {
        return Studio.client.getFrontendService().isFrontendRunning();
      }).thenAcceptLater((running) -> {
        if (running) {
          Dialogs.FrontendRunningChoice choice = Dialogs.openFrontendRunningWarningWithReadOnly(Studio.stage);
          if (choice != Dialogs.FrontendRunningChoice.CANCELLED) {
            TableDialogs.openTableDataDialog(this, selectedItems, -1, choice == Dialogs.FrontendRunningChoice.READ_ONLY);
          }
          return;
        }
        TableDialogs.openTableDataDialog(this, selectedItems);
      });
    }
  }

  /**
   * Not mapped to a button in toolbar, but could be. Useful for context menu
   */
  @FXML
  public void onTableStatusToggle() {
    List<GameRepresentation> selections = getSelections();
    if (!selections.isEmpty()) {
      ProgressDialog.createProgressDialog(new TableStatusToggleProgressModel(selections));
    }
  }

  @FXML
  public void onBackup() {
    List<GameRepresentation> selectedItems = getSelections();
    BackupDialogs.openTablesBackupDialog(selectedItems);
  }


  @FXML
  public void onTagging() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems.isEmpty()) {
      return;
    }
    TableDialogs.openTaggingDialog(selectedItems);
  }

  @FXML
  public void onStop() {
    Dialogs.killFrontend();
  }


  public void refreshFilters() {
    getTableFilterController().applyFilters();
  }

  public void refreshUploadResult(UploadDescriptor uploadResult) {
    if (uploadResult != null && uploadResult.getGameId() != -1) {
      //the cache miss will result in caching the new table
      GameRepresentation game = client.getGameService().getGame(uploadResult.getGameId());
      reloadItem(game);

      //required for new table that may or may not be part of the filtered view
      refreshFilters();

      // select game if not already selected
      GameRepresentation selected = getSelection();
      if (selected == null || selected.getId() != game.getId()) {
        setSelection(game);
      }

      if (assetManagerMode) {
        onAssetView();
      }

      if (uiSettings.isAutoEditTableData()) {
        Platform.runLater(() -> {
          TableDialogs.openTableDataDialog(this, game);
        });
      }
    }
  }

  @FXML
  protected void onDelete(Event e) {
    if (client.getFrontendService().isFrontendRunning()) {
      if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
        deleteSelection();
      }
      return;
    }

    deleteSelection();
  }

  @FXML
  protected void onVpxz(Event e) {
    GameRepresentation selection = getSelection();
    if (selection != null) {
      VPXZDialogs.openTablesVpxzDialog(selection);
    }
  }

  private void deleteSelection() {
    List<GameRepresentation> selectedGames = getSelections();
    if (selectedGames != null && !selectedGames.isEmpty()) {
      for (GameRepresentation game : selectedGames) {
        List<CompetitionRepresentation> gameCompetitions = client.getCompetitionService().getGameCompetitions(game.getId());
        for (CompetitionRepresentation gameCompetition : gameCompetitions) {
          Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("msg.the_table_is_used_by_for_competition", game.getGameDisplayName(), gameCompetition.toString(), String.valueOf(gameCompetition.getType())), Messages.get("dialog.delete_this_competition"), Messages.get("dialog.you_need_to_delete_all_competition_references"), Messages.get("dialog.delete_competition_2"));
          if (result.isPresent() && result.get().equals(ButtonType.OK)) {
            client.getCompetitionService().deleteCompetition(gameCompetition);
            EventManager.getInstance().notifyTableChange(game.getId(), null);
          }
          else {
            return;
          }
        }
      }

      TableDialogs.openTableDeleteDialog(this, selectedGames);
      tableView.getSelectionModel().clearSelection();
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

  @FXML
  public void onTablesScan() {
    List<GameRepresentation> selectedItems = getSelections();
    ProgressDialog.createProgressDialog(new TableScanProgressModel(Messages.get("dialog.scanning_tables"), selectedItems));
    for (GameRepresentation selectedItem : selectedItems) {
      EventManager.getInstance().notifyTableChange(selectedItem.getId(), selectedItem.getRom());
    }
  }

  @FXML
  public void onTablesScanAll() {
    boolean scanned = TableDialogs.openScanAllDialog(getData());
    if (scanned) {
      this.doReload();
    }
  }

  @FXML
  public void onImport() {
    if (client.getFrontendService().isFrontendRunning()) {
      if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
        TableDialogs.openTableImportDialog(this.emulatorCombo.getValue());
      }
    }
    else {
      TableDialogs.openTableImportDialog(this.emulatorCombo.getValue());
    }
  }

  @FXML
  public void onValidate() {
    List<GameRepresentation> selectedItems = getSelections();
    TableDialogs.openValidationDialog(new ArrayList<>(selectedItems), false);
  }

  @FXML
  public void onValidateAll() {
    boolean done = TableDialogs.openValidationDialog(getData(), true);
    if (done) {
      doReload();
    }
  }

  /**
   * Opens the issue popover above the footer error box, pointing to its icon
   */
  @FXML
  private void onShowValidationIssues() {
    GameRepresentation game = validationPopoverGame;
    if (game != null) {
      TableValidationPopover.show(validationErrorIcon, this, game, PopOver.ArrowLocation.BOTTOM_LEFT);
    }
  }

  /**
   * Selects the table and opens the given section of the details panel, leaving the asset manager mode
   * and showing the details panel if necessary.
   */
  public void showSidebarSection(GameRepresentation game, TablesSidebarController.Section section) {
    selectGameInModel(game.getId());
    if (assetManagerMode) {
      onAssetView();
    }
    tablesController.showSidebar();
    Platform.runLater(() -> tablesController.getTablesSideBarController().expandSection(section));
  }

  public boolean isSidebarSectionAvailable(TablesSidebarController.Section section) {
    return tablesController.getTablesSideBarController().isSectionAvailable(section);
  }

  @FXML
  private void onDismissAll() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems.size() == 1) {
      TableDialogs.openDismissAllDialog(selectedItems.getFirst());
    }
    else if (selectedItems.size() > 1) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.dismiss_all"), Messages.get("dialog.dismiss_all_validation_errors_of_the_selected"), Messages.get("dialog.you_can_re_enable_them_anytime_by"), Messages.get("dialog.dismiss_selection"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        ProgressDialog.createProgressDialog(new TableDismissAllProgressModel(selectedItems));
      }
    }
  }

  public void showAltSoundEditor(GameRepresentation game, AltSound altSound) {
    String tableSource = client.getVpxService().getTableSource(game);
    if (!StringUtils.isEmpty(tableSource)) {
      try {
        FXMLLoader loader = new FXMLLoader(AltSoundEditorController.class.getResource("editor-altsound.fxml"));
        loader.setResources(Messages.getBundle());
        BorderPane root = loader.load();
        root.setMaxWidth(Double.MAX_VALUE);
        root.setMaxHeight(Double.MAX_VALUE);

        StackPane editorRootStack = tablesController.getEditorRootStack();
        if (isEditorOpen(editorRootStack)) {
          return;
        }

        editorRootStack.getChildren().add(root);

        AltSoundEditorController editorController = loader.getController();
        editorController.setAltSound(game, altSound);
        editorController.setTablesController(tablesController);
      }
      catch (IOException e) {
        LOG.error("Failed to load alt sound editor: " + e.getMessage(), e);
      }
    }
  }

  public void showAltSound2Editor(GameRepresentation game, AltSound altSound) {
    String tableSource = client.getVpxService().getTableSource(game);
    if (!StringUtils.isEmpty(tableSource)) {
      try {
        FXMLLoader loader = new FXMLLoader(AltSound2EditorController.class.getResource("editor-altsound2.fxml"));
        loader.setResources(Messages.getBundle());
        BorderPane root = loader.load();
        root.setMaxWidth(Double.MAX_VALUE);
        root.setMaxHeight(Double.MAX_VALUE);

        StackPane editorRootStack = tablesController.getEditorRootStack();
        if (isEditorOpen(editorRootStack)) {
          return;
        }

        editorRootStack.getChildren().add(root);
        AltSound2EditorController editorController = loader.getController();
        editorController.setAltSound(game, altSound);
        editorController.setTablesController(tablesController);
      }
      catch (IOException e) {
        LOG.error("Failed to load alt sound2 editor: " + e.getMessage(), e);
      }
    }
  }


  @FXML
  public void onEmulatorReload() {
    GameEmulatorRepresentation value = emulatorCombo.getValue();
    if (value != null) {
      ProgressDialog.createProgressDialog(ClearCacheProgressModel.getReloadGamesClearCacheModel(value.getId()));
      this.doReload();
    }
  }

  @FXML
  public void onReload() {
    ProgressDialog.createProgressDialog(ClearCacheProgressModel.getReloadGamesClearCacheModel(true));
    this.doReload();
  }

  public void doReload() {
    status = client.getGameStatusService().getStatus();
    client.getGameService().clearCache();
    doReload(true);
  }

  public void onSwitchFromCache() {
    doReload(false);
  }

  /**
   * Shows how many tables the server has prepared so far while it builds the (uncached) game lists.
   * Stops as soon as the loading flag is cleared.
   */
  private void pollLoadingProgress(AtomicBoolean loading) {
    Thread poller = new Thread(() -> {
      while (loading.get()) {
        GamesLoadingProgress progress = client.getGameService().getLoadingProgress();
        if (progress != null) {
          Platform.runLater(() -> {
            if (loading.get()) {
              loadingOverlay.setProgress(progress.getProcessed(), progress.getTotal());
            }
          });
        }
        try {
          Thread.sleep(300);
        }
        catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          return;
        }
      }
    }, "TablesLoadingProgress");
    poller.setDaemon(true);
    poller.start();
  }

  public void doReload(boolean clearCache) {
    uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    vpsSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VPS_SETTINGS, VpsSettings.class);
    this.showVersionUpdates = !uiSettings.isHideVersions();
    this.showVpsUpdates = !vpsSettings.isHideVPSUpdates();

    startReload(Messages.get("tables.tables_overview.loading_emulators"));

    refreshPlaylists();

    this.searchTextField.setDisable(true);
    this.reloadBtn.setDisable(true);
    this.scanBtn.setDisable(true);
    this.scanAllBtn.setDisable(true);
    this.playButtonController.setDisable(true);
    this.validateBtn.setDisable(true);
    this.tableEditBtn.setDisable(true);
    this.deleteBtn.setDisable(true);
    this.vpxzBtn.setDisable(true);
    this.uploadsButtonController.setDisable(true);
    this.importBtn.setDisable(true);
    this.exportBtn.setDisable(true);
    this.stopBtn.setDisable(true);

    this.emulatorCombo.setDisable(true);
    this.playlistCombo.setDisable(true);

    // Wait for the emulator combo to be populated before reading the selection,
    // otherwise the initial load races and falls back to isAllVpx(null)=true,
    // loading only VPX-emulator tables (and racing against the emulator cache).
    refreshEmulators().thenLater(() -> {
      startReload(Messages.get("tables.tables_overview.loading_tables"));
      GameRepresentation selection = getSelection();
      GameRepresentationModel selectedItem = tableView.getSelectionModel().getSelectedItem();
      GameEmulatorRepresentation value = this.emulatorCombo.getSelectionModel().getSelectedItem();
      boolean isAllVpxSelected = client.getEmulatorService().isAllVpx(value);

      AtomicBoolean loading = new AtomicBoolean(true);
      pollLoadingProgress(loading);

      JFXFuture.supplyAsync(() -> {
        if (clearCache) {
          if (isAllVpxSelected) {
            client.getGameService().clearCache();
          }
          else {
            client.getGameService().clearCache(value.getId());
          }
        }

        return isAllVpxSelected ? client.getGameService().getVpxGamesCached() : client.getGameService().getGamesByEmulator(value.getId());
      }).onErrorSupply(e -> {
        LOG.error("Loading tables failed", e);
        Platform.runLater(() -> WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.loading_tables_failed", e.getMessage())));
        return Collections.emptyList();
      }).thenAcceptLater(data -> {
        loading.set(false);
        this.emulatorCombo.setDisable(false);
        this.playlistCombo.setDisable(false);

        tableView.getSelectionModel().getSelectedItems().removeListener(this);
        setItems(data);
        refreshFilters();
        achievementsByRom = null;
        refreshAchievements();

        if (selection != null) {
          final Optional<GameRepresentationModel> updatedGame = this.models.stream().filter(g -> g.getGameId() == selection.getId()).findFirst();
          if (updatedGame.isPresent()) {
            GameRepresentation gameRepresentation = updatedGame.get().getBean();
            this.playButtonController.setDisable(gameRepresentation.getGameFilePath() == null);
          }
        }

        if (!data.isEmpty()) {
          this.validateBtn.setDisable(false);
          this.deleteBtn.setDisable(false);
          this.tableEditBtn.setDisable(false);
        }
        else {
          Frontend frontend = client.getFrontendService().getFrontendCached();
          setValidationPopoverGame(null);
          setValidationDismissAllVisible(false);
          this.validationErrorLabel.setText(Messages.get("tables.table_overview.no_tables_found"));
          this.validationErrorText.setText(FrontendUtil.replaceName(Messages.get("dialog.check_emulator_setup"), frontend));
        }

        List<GameEmulatorRepresentation> vpxEmus = emulatorCombo.getItems().stream().filter(e -> e.isVpxEmulator()).collect(Collectors.toList());

        GameEmulatorRepresentation emulatorRepresentation = emulatorCombo.getValue();
        if (emulatorRepresentation != null) {
          this.importBtn.setDisable(!emulatorRepresentation.isVpxEmulator() && !emulatorRepresentation.isMameEmulator() && !emulatorRepresentation.isFpEmulator());
          this.exportBtn.setVisible(emulatorRepresentation.isVpxEmulator());
          this.exportBtn.setDisable(!emulatorRepresentation.isVpxEmulator());
        }
        this.stopBtn.setDisable(false);
        this.searchTextField.setDisable(false);
        this.reloadBtn.setDisable(false);
        this.scanBtn.setDisable(false);
        this.scanAllBtn.setDisable(false);
        this.uploadsButtonController.setDisable(false);

        tableView.requestFocus();

        tableView.getSelectionModel().getSelectedItems().addListener(this);
        if (selectedItem == null) {
          //TODO this will result in a duplicate initial selection which may lead to a deadlock
//          tableView.getSelectionModel().select(0);
        }
        else {
          tableView.getSelectionModel().select(selectedItem);
        }

        for (Consumer<GameRepresentation> reloadConsumer : reloadConsumers) {
          reloadConsumer.accept(selection);
        }
        reloadConsumers.clear();

        endReload();

        //TODO fixed above TODO by postphone the selection, no idea if this is feasable
        Platform.runLater(() -> {
          if (tableView.getSelectionModel().getSelectedItems().isEmpty()) {
            tableView.getSelectionModel().select(0);
          }
        });
      });
    });
  }

  private JFXFuture<Void> refreshEmulators() {
    this.emulatorCombo.valueProperty().removeListener(gameEmulatorChangeListener);
    final GameEmulatorRepresentation selectedEmu = this.emulatorCombo.getSelectionModel().getSelectedItem();

    this.emulatorCombo.setDisable(true);
    return JFXFuture.supplyAsync(() -> client.getEmulatorService().getFilteredEmulatorsWithAllVpx(uiSettings, true)).thenAcceptLater(filtered -> {
      this.emulatorCombo.valueProperty().removeListener(gameEmulatorChangeListener);
      this.emulatorCombo.setItems(FXCollections.observableList(filtered));
      this.emulatorCombo.setDisable(false);

      // a combo box also accepts values that are not in the list, e.g. a deleted emulator
      if (selectedEmu != null && filtered.contains(selectedEmu)) {
        this.emulatorCombo.getSelectionModel().select(selectedEmu);
      }
      else {
        this.emulatorCombo.getSelectionModel().select(getInitialEmulatorSelection(filtered, EMULATOR_SELECTION));
      }
      GameEmulatorRepresentation newSelection = this.emulatorCombo.getSelectionModel().getSelectedItem();

      emulatorBtn.setDisable(newSelection == null || newSelection.getId() <= -1);
      componentBtn.setDisable(newSelection == null || !newSelection.isManagedByComponentManager());
      if (newSelection != null && uploadsButtonController != null) {
        uploadsButtonController.updateVisibility(newSelection);
      }
      refreshMediaActions();
      this.emulatorCombo.valueProperty().addListener(gameEmulatorChangeListener);
    });
  }

  private void bindTable() {
    tableView.setPlaceholder(new Label(Messages.get("tables.table_overview.no_matching_games_found")));

    tableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

    // set ValueCellFactory and CellFactory, and get a renderer that is responsible to render the cell
    BaseLoadingColumn.configureColumn(columnDisplayName, (value, model) -> {
      Label label = new Label(value.getGameDisplayName());
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));

      String tooltip = value.getGameFilePath();
      if (status != null) {
        if (status.getLastActiveId() == value.getId() || status.getGameId() == value.getId()) {
          label.setStyle("-fx-text-fill: " + ThemeColors.SUCCESS_LIGHT + ";-fx-font-weight: bold;");
          tooltip += "\n" + Messages.get("dialog.last_played_game");
        }
      }
      if (value.getGameFilePath() != null) {
        label.setTooltip(new Tooltip(tooltip));
      }
      return label;
    }, this, true);

    BaseLoadingColumn.configureLoadingColumn(columnEmulator, "", (value, model) -> {
      GameEmulatorRepresentation gameEmulator = model.getGameEmulator();
      Label label = new Label(gameEmulator.getName());
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    });

    BaseLoadingColumn.configureColumn(columnVersion, (value, model) -> {
      Label label = new Label(value.getVersion());
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      if (showVersionUpdates && value.isUpdateAvailable()) {
        Frontend frontend = client.getFrontendService().getFrontendCached();

        FontIcon updateIcon = WidgetFactory.createUpdateIcon();
        String ttText = Messages.get("dialog.table_version_update_hint", value.getVersion(), value.getExtVersion());
        ttText = FrontendUtil.replaceName(ttText, frontend);
        Tooltip tt = new Tooltip(ttText);
        tt.setWrapText(true);
        tt.setMaxWidth(400);
        label.setTooltip(tt);
        label.setGraphic(updateIcon);
      }
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnPatchVersion, (value, model) -> {
      Label label = new Label(value.getPatchVersion());
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnRom, (value, model) -> {
      String rom = value.getRom();

      if (model == null || !model.loaded) {
        return new Label("...");
      }
      if (model.getGameEmulator() == null) {
        return new Label("-");
      }

      if (!model.getGameEmulator().isFxEmulator() && StringUtils.isEmpty(rom)) {
        return new Label();
      }

      String labelValue = rom;
      if (model.getGameEmulator().isFxEmulator()) {
        labelValue = FilenameUtils.getBaseName(value.getGameFileName());
        Label label = new Label(labelValue);
        label.getStyleClass().add("sm-text");
        label.setStyle(getLabelCss(value));
        return label;
      }

      List<Integer> ignoredValidations = Collections.emptyList();
      if (value.getIgnoredValidations() != null) {
        ignoredValidations = value.getIgnoredValidations();
      }
      if (!StringUtils.isEmpty(value.getRomAlias())) {
        labelValue = rom + " [" + value.getRomAlias() + "]";
      }

      Label label = new Label(labelValue);
      if (!StringUtils.isEmpty(value.getRomAlias())) {
        StringBuilder builder = new StringBuilder(Messages.get("dialog.rom_aliased_hint", value.getRom()));
        List<GameRepresentation> sharedGames = getData().stream().filter(g -> !StringUtils.isEmpty(g.getRom()) && g.getRom().equals(rom) && g.getId() != value.getId()).collect(Collectors.toList());
        if (!sharedGames.isEmpty()) {
          builder.append("\n\n" + Messages.get("dialog.tables_share_same_rom"));
          for (GameRepresentation sharedGame : sharedGames) {
            builder.append("\n- " + sharedGame.getGameDisplayName());
          }
        }
        label.setTooltip(new Tooltip(builder.toString()));
      }
      if (!value.isRomExists() && value.isRomRequired() && !ignoredValidations.contains(GameValidationCode.CODE_ROM_NOT_EXISTS)) {
        String color = ThemeColors.DANGER;
        label.setTooltip(new Tooltip(Messages.get("dialog.no_rom_file_found_but_required")));
        label.setStyle("-fx-font-color: " + color + ";-fx-text-fill: " + color + ";-fx-font-weight: bold;");
      }
      else {
        label.getStyleClass().add("sm-text");
        label.setStyle(getLabelCss(value));
      }

      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnHSType, (value, model) -> {
      HighscoreType type = value.getHighscoreType();
      String hsType = HighscoreType.EM.equals(type) ? Messages.get("dialog.highscore_type_text") : type != null ? type.name() : null;
      Label label = new Label(hsType);
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnB2S, (value, model) -> {
      boolean hasUpdate = this.showVpsUpdates && vpsSettings.isVpsBackglass() && value.getVpsUpdates().contains(VpsDiffTypes.b2s);
      if (value.getDirectB2SPath() != null) {
        int nbVersions = value.getDirectB2SVersions().size();
        // the .B2SPro wins if there are both files, but the B2S plugin of VPX 10.9 skips it and shows the .directb2s
        boolean b2sProSkipped = isUnused(value, AssetType.DIRECTB2S);
        String directB2S = b2sProSkipped ? getMainDirectB2S(value) : null;
        String backglassPath = directB2S != null ? directB2S : value.getDirectB2SPath();
        // the icon depends on the backglass type (.directb2s or .B2SPro) and the number of versions
        String iconLiteral = BackglassManagerControllerUtils.getBackglassIconLiteral(backglassPath, nbVersions);
        boolean unusedBackglass = b2sProSkipped && directB2S == null;
        FontIcon icon = unusedBackglass ? WidgetFactory.createIcon(iconLiteral, getUnusedColor(value)) : nbVersions > 1 ?
            WidgetFactory.createIcon(iconLiteral, getIconColor(value)) :
            WidgetFactory.createIcon(iconLiteral, value.isDisabled() ? ThemeColors.ICON_DISABLED : ThemeColors.WHITE);

        Button button = new Button();
        icon.setIconSize(22);
        button.getStyleClass().add("table-media-button");
        button.setGraphic(icon);
        button.setOnAction(new EventHandler<ActionEvent>() {
          @Override
          public void handle(ActionEvent event) {
            tablesController.switchToBackglassManagerTab(value);
          }
        });

        if (hasUpdate) {
          button.setTooltip(new Tooltip(Messages.get("dialog.new_backglass_version_available")));
        }
        else if (unusedBackglass) {
          button.setTooltip(createHintTooltip(Messages.get("validation.vpx109.b2spro")));
        }
        else {
          button.setTooltip(new Tooltip(BackglassManagerControllerUtils.getBackglassTypeLabel(backglassPath) + "\n" + backglassPath));
        }

        return button;
      }
      else if (hasUpdate) {
        return WidgetFactory.createUpdateIcon(Messages.get("dialog.new_backglass_version_available"));
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureLoadingColumn(columnVPS, "...", (value, model) -> {
      return new VpsTableColumn(model.getGame().getExtTableId(), model.getGame().getExtTableVersionId(), value.isDisabled(), model.getGame().isIgnoreUpdates(), model.getGame().getVpsUpdates(), vpsSettings);
    });

    BaseLoadingColumn.configureColumn(columnPOV, (value, model) -> {
      boolean hasUpdate = this.showVpsUpdates && vpsSettings.isVpsPOV() && value.getVpsUpdates().contains(VpsDiffTypes.pov);
      if (value.getPovPath() != null) {
        if (model.getGame().isIgnoreUpdates()) {
          return WidgetFactory.createCheckAndIgnoredIcon(Messages.get("dialog.updates_for_this_table_are_ignored"));
        }
        if (isUnused(value, AssetType.POV)) {
          return createUnusedIcon(value, Messages.get("tables.tables_sidebar_tabledata.pov_unused_hint"), hasUpdate ? Messages.get("dialog.new_pov_version_available") : null);
        }
        if (hasUpdate) {
          return WidgetFactory.createCheckAndUpdateIcon(Messages.get("dialog.new_pov_version_available"));
        }
        else {
          return WidgetFactory.createCheckboxIcon(getIconColor(value), value.getPovPath());
        }
      }
      else if (hasUpdate) {
        return WidgetFactory.createUpdateIcon(Messages.get("dialog.new_pov_version_available"));
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnINI, (value, model) -> {
      if (value.getIniPath() == null && value.getVrIniPath() == null) {
        return null;
      }
      HBox box = new HBox(2);
      box.setAlignment(Pos.CENTER);
      if (value.getIniPath() != null) {
        box.getChildren().add(createIniButton(value, value.getIniPath(), "mdi2d-desktop-classic"));
      }
      if (value.getVrIniPath() != null) {
        box.getChildren().add(createIniButton(value, value.getVrIniPath(), "mdi2v-virtual-reality"));
      }
      return box;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnRES, (value, model) -> {
      if (value.getResPath() != null) {
        Button compBtn = new Button();
        compBtn.getStyleClass().add("table-media-button");
        compBtn.setTooltip(new Tooltip(Messages.get("dialog.edit_named", value.getResPath())));
        boolean unused = isUnused(value, AssetType.RES);
        if (unused) {
          compBtn.setTooltip(createHintTooltip(Messages.get("validation.vpx109.res_file")));
        }
        FontIcon cmpIcon = WidgetFactory.createEditIcon(unused ? getUnusedColor(value) : null);
        cmpIcon.setIconSize(22);
        compBtn.setGraphic(cmpIcon);
        compBtn.setOnAction(new EventHandler<ActionEvent>() {
          @Override
          public void handle(ActionEvent event) {
            ResFileSupport.checkIgnored(value, ignored -> {
              if (ignored) {
                WidgetFactory.showAlert(Studio.stage, Messages.get("backglass.res.plugin_warning_title"), Messages.get("validation.vpx109.res_file"));
                return;
              }
              try {
                Studio.editGameFile(value, value.getResPath());
              }
              catch (Exception e) {
                LOG.error("Failed to open .res file: {}", e.getMessage(), e);
                WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_res_file", e.getMessage()));
              }
            });
          }
        });
        return compBtn;
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnVBS, (value, model) -> {
      if (value.getVbsPath() != null) {
        Button compBtn = new Button();
        compBtn.getStyleClass().add("table-media-button");
        compBtn.setTooltip(new Tooltip(Messages.get("dialog.edit_named", value.getVbsPath())));
        FontIcon cmpIcon = WidgetFactory.createEditIcon(null);
        cmpIcon.setIconSize(22);
        compBtn.setGraphic(cmpIcon);
        compBtn.setOnAction(new EventHandler<ActionEvent>() {
          @Override
          public void handle(ActionEvent event) {
            try {
              // opens the .vbs if it overrides the table script, a copy of the script is updated with the table script
              VBSManager.getInstance().edit(Optional.of(value));
            }
            catch (Exception e) {
              LOG.error("Failed to open .vbs file: {}", e.getMessage(), e);
              WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_vbs_file", e.getMessage()));
            }
          }
        });
        return compBtn;
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnAltSound, (value, model) -> {
      boolean hasUpdate = this.showVpsUpdates && vpsSettings.isVpsAltSound() && value.getVpsUpdates().contains(VpsDiffTypes.altSound);
      if (value.isAltSoundAvailable()) {
        if (model.getGame().isIgnoreUpdates()) {
          return WidgetFactory.createCheckAndIgnoredIcon(Messages.get("dialog.updates_for_this_table_are_ignored"));
        }
        if (isUnused(value, AssetType.ALT_SOUND)) {
          return createUnusedIcon(value, Messages.get("tables.table_overview.unused_alt_sound"), hasUpdate ? Messages.get("dialog.new_altsound_version_available") : null);
        }
        if (hasUpdate) {
          return WidgetFactory.createCheckAndUpdateIcon(Messages.get("dialog.new_altsound_version_available"));
        }
        else {
          return WidgetFactory.createCheckboxIcon(getIconColor(value));
        }
      }
      else if (hasUpdate) {
        return WidgetFactory.createUpdateIcon(Messages.get("dialog.new_altsound_version_available"));
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnMusic, (value, model) -> {
      if (value.isMusicScripted()) {
        return WidgetFactory.createCheckboxIcon(getIconColor(value));
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnAltColor, (value, model) -> {
      boolean hasUpdate = this.showVpsUpdates && vpsSettings.isVpsAltColor() && value.getVpsUpdates().contains(VpsDiffTypes.altColor);

      if (value.getAltColorType() != null) {
        Label label = new Label(value.getAltColorType().name());
        label.getStyleClass().add("sm-text");
        label.setStyle(getLabelCss(value));
        if (isUnused(value, AssetType.ALT_COLOR)) {
          label.setTooltip(createHintTooltip(Messages.get("tables.table_overview.unused_alt_color")));
          if (!value.isDisabled()) {
            label.setStyle("-fx-text-fill: " + ThemeColors.WARN + ";");
          }
        }

        if (hasUpdate) {
          //add update icon
          label.setGraphic(WidgetFactory.createUpdateIcon(Messages.get("dialog.new_altcolor_version_available")));
        }
        return label;
      }
      else if (hasUpdate) {
        //We don't have a type, so just show the update.
        return WidgetFactory.createUpdateIcon(Messages.get("dialog.new_altcolor_version_available"));
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnPUPPack, (value, model) -> {
      boolean hasUpdate = this.showVpsUpdates && vpsSettings.isVpsPUPPack() && value.getVpsUpdates().contains(VpsDiffTypes.pupPack);
      if (value.getPupPackName() != null) {
        if (model.getGame().isIgnoreUpdates()) {
          return WidgetFactory.createCheckAndIgnoredIcon(Messages.get("dialog.updates_for_this_table_are_ignored"));
        }
        if (isUnused(value, AssetType.PUP_PACK)) {
          return createUnusedIcon(value, Messages.get("tables.table_overview.unused_pup_pack", value.getPupPackName()), hasUpdate ? Messages.get("dialog.new_puppack_version_available") : null);
        }
        if (hasUpdate) {
          return WidgetFactory.createCheckAndUpdateIcon(Messages.get("dialog.new_puppack_version_available"));
        }
        else {
          return WidgetFactory.createCheckboxIcon(getIconColor(value), value.getPupPackName());
        }
      }
      else if (hasUpdate) {
        return WidgetFactory.createUpdateIcon(Messages.get("dialog.new_puppack_version_available"));
      }
      return null;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnStatus, (value, model) -> {
      HBox row = new HBox(2);
      row.setAlignment(Pos.CENTER_RIGHT);
      row.setMinWidth(34);

      if (!value.getCompetitionTypes().isEmpty()) {
        Button compBtn = new Button();
        compBtn.getStyleClass().add("table-media-button");
        compBtn.setTooltip(new Tooltip(Messages.get("dialog.table_is_competed")));
        FontIcon cmpIcon = WidgetFactory.createIcon("mdi2t-trophy-variant");
        ThemeColors.setIconColor(cmpIcon, ThemeColors.CYAN);
        compBtn.setGraphic(cmpIcon);
        row.getChildren().add(compBtn);
        compBtn.setOnAction(event -> {
          Platform.runLater(() -> {
            CompetitionType competitionType = value.getCompetitionTypes().getFirst();
            NavigationController.navigateTo(NavigationItem.Competitions, new NavigationOptions(competitionType));
          });
        });
      }

      if (!StringUtils.isEmpty(value.getComment())) {
        Button commentBtn = new Button();
        FontIcon icon = WidgetFactory.createIcon("mdi2c-comment");
        icon.setIconSize(16);
        commentBtn.setGraphic(icon);
        commentBtn.getStyleClass().add("table-media-button");
        String notes = value.getComment();
        Tooltip tooltip = new Tooltip(value.getComment());
        tooltip.setWrapText(true);
        commentBtn.setTooltip(tooltip);

        if (notes.toLowerCase().contains("//error")) {
          ThemeColors.setIconColor(icon, ThemeColors.DANGER);
        }
        else if (notes.toLowerCase().contains("//todo")) {
          ThemeColors.setIconColor(icon, ThemeColors.UPDATE);
        }
        else if (notes.toLowerCase().contains("//outdated")) {
          ThemeColors.setIconColor(icon, ThemeColors.OUTDATED);
        }

        row.getChildren().add(commentBtn);
        commentBtn.setOnAction(event -> {
          tableView.getSelectionModel().clearSelection();
          tableView.getSelectionModel().select(model);
          Platform.runLater(() -> {
            TableDialogs.openCommentDialog(this, value);
          });
        });
      }

      if (value.isBackedUp()) {
        List<BackupDescriptorRepresentation> backups = client.getBackupService().getBackupsForGame(value.getId());
        BackupDescriptorRepresentation backup = backups.isEmpty() ? null : backups.get(0);
        if (backup != null) {
          Button compBtn = new Button();
          compBtn.getStyleClass().add("table-media-button");
          compBtn.setTooltip(new Tooltip(Messages.get("dialog.show_backup_in_backups_view")));
          FontIcon cmpIcon = WidgetFactory.createIcon("mdi2a-archive-outline");
          compBtn.setGraphic(cmpIcon);
          row.getChildren().add(compBtn);
          compBtn.setOnAction(event -> {
            Platform.runLater(() -> {
              getTablesController().switchToBackupsTab(backup);
            });
          });
        }
      }

      ValidationState validationState = value.getValidationState();
      FontIcon statusIcon = uiSettings.isHideGreenMarker() ? null : WidgetFactory.createCheckIcon(getIconColor(value));
      Label statusLabel = new Label();
      if (value.getIgnoredValidations() != null && !value.getIgnoredValidations().contains(-1)) {
        if (validationState != null && validationState.getCode() > 0) {
          statusIcon = WidgetFactory.createExclamationIcon(getIconColor(value));
          statusLabel.setTooltip(new Tooltip(Messages.get("validation.popover.status_tooltip")));
          statusLabel.setCursor(Cursor.HAND);
          // the issue popover is only built on click, not per row
          statusLabel.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
              event.consume();
              tableView.getSelectionModel().clearSelection();
              tableView.getSelectionModel().select(model);
              TableValidationPopover.show(statusLabel, this, value);
            }
          });
        }
      }
      statusLabel.setGraphic(statusIcon);
      row.getChildren().add(statusLabel);

      return row;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnPinVol, (value, model) -> {
      Label label = new Label("-");
      PinVolPreferences prefs = client.getPinVolService().getPinVolTablePreferences();
      GameRepresentation game = model.getGame();
      PinVolTableEntry entry = prefs.getTableEntry(game.getGameFileName(), client.getEmulatorService().isVpxGame(game), client.getEmulatorService().isFpGame(game));
      if (entry != null) {
        StringBuilder builder = new StringBuilder();
        builder.append(entry.getPrimaryVolume());
        builder.append(" / ");
        builder.append(entry.getSecondaryVolume());

        if (entry.getSsfBassVolume() != 0 || entry.getSsfFrontVolume() != 0 || entry.getSsfRearVolume() != 0) {
          builder.append(" / ");
          builder.append(entry.getSsfBassVolume());
          builder.append(" / ");
          builder.append(entry.getSsfRearVolume());
          builder.append(" / ");
          builder.append(entry.getSsfFrontVolume());
        }

        StringBuilder tt = new StringBuilder();
        tt.append(Messages.get("tables.pinvol_settings.primary_volume") + "\t");
        tt.append(entry.getPrimaryVolume());
        tt.append("\n");
        tt.append(Messages.get("tables.pinvol_settings.secondary_volume") + "\t");
        tt.append(entry.getSecondaryVolume());
        tt.append("\n");
        if (entry.getSsfBassVolume() != 0 || entry.getSsfFrontVolume() != 0 || entry.getSsfRearVolume() != 0) {
          tt.append(Messages.get("dialog.bass_volume") + "\t\t");
          tt.append(entry.getSsfBassVolume());
          tt.append("\n");
          tt.append(Messages.get("dialog.rear_volume") + "\t\t");
          tt.append(entry.getSsfRearVolume());
          tt.append("\n");
          tt.append(Messages.get("dialog.front_volume") + "\t\t");
          tt.append(entry.getSsfFrontVolume());

        }


        label.setTooltip(new Tooltip(tt.toString()));
        label.setText(builder.toString());
      }
      label.getStyleClass().add("sm-text");
      return label;
    }, this, true);

    BaseLoadingColumn.configureLoadingColumn(this, columnTutorials, "", "tablesTutorialColumn", (value, model) -> {
      String vpsTableId = value.getExtTableId();
      return new VpsTutorialColumn(vpsTableId);
    });

    BaseLoadingColumn.configureColumn(columnDateAdded, (value, model) -> {
      Label label = null;
      if (value.getDateAdded() != null) {
        label = new Label(dateFormat.format(value.getDateAdded()));
      }
      else {
        label = new Label("-");
      }
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);


    BaseLoadingColumn.configureColumn(columnRating, (value, model) -> {
      int rating = value.getRating();
      int nonRating = 5 - rating;

      HBox root = new HBox(1);
      root.setAlignment(Pos.CENTER);
      int index = 0;
      for (int i = 0; i < rating; i++) {
        Label label = new Label();
        label.setUserData(index);
        FontIcon icon = WidgetFactory.createIcon("mdi2s-star", value.isDisabled() ? ThemeColors.ICON_DISABLED : ThemeColors.WARN);
        icon.setIconSize(WidgetFactory.DEFAULT_ICON_SIZE + 2);
        label.setGraphic(icon);
        label.setCursor(Cursor.HAND);
        label.setOnMouseClicked(event -> setGameRating(value, (Integer) label.getUserData()));
        root.getChildren().add(label);
        index++;
      }

      for (int i = 0; i < nonRating; i++) {
        Label label = new Label();
        label.setUserData(index);
        FontIcon icon = WidgetFactory.createIcon("mdi2s-star-outline", getIconColor(value));
        label.setGraphic(icon);
        icon.setIconSize(WidgetFactory.DEFAULT_ICON_SIZE + 2);
        ThemeColors.setIconColor(icon, ThemeColors.ICON_DISABLED);
        label.setCursor(Cursor.HAND);
        label.setOnMouseClicked(event -> setGameRating(value, (Integer) label.getUserData()));
        root.getChildren().add(label);
        index++;
      }
      return root;
    }, this, true);


    BaseLoadingColumn.configureColumn(columnAchievements, (value, model) -> {
      TableAchievements t = getTableAchievements(value);
      if (t == null || !t.hasMap || t.total <= 0) {
        Label label = new Label(achievementsByRom == null ? "" : "-");
        label.getStyleClass().add("sm-text");
        label.setStyle(getLabelCss(value));
        return label;
      }
      boolean completed = t.unlocked >= t.total;
      HBox root = new HBox(6);
      root.setAlignment(Pos.CENTER_LEFT);
      Label label = new Label(t.unlocked + "/" + t.total);
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      label.setMinWidth(Region.USE_PREF_SIZE);
      root.getChildren().addAll(AchievementsUI.progress(Math.max(t.getProgressPct(), t.unlocked > 0 ? 2 : 0),
          completed ? AchievementsUI.GREEN : AchievementsUI.BLUE, 5), label);
      Tooltip.install(root, new Tooltip(Math.round(t.getProgressPct()) + "%"));
      return root;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnDateModified, (value, model) -> {
      Label label = null;
      if (value.getDateUpdated() != null) {
        label = new Label(dateTimeFormat.format(value.getDateUpdated()));
      }
      else {
        label = new Label("-");
      }
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnLauncher, (value, model) -> {
      Label label = new Label(model.getGame().getLauncher());
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);

    columnComment.setSortable(false);
    BaseLoadingColumn.configureColumn(columnComment, (value, model) -> {
      String text = model.getGame().getComment();
      Label label = new Label();
      if (!StringUtils.isEmpty(text)) {
        label.setText(text.replaceAll("\\n", " "));
        label.setTooltip(new Tooltip(text));
      }
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);

    columnBackupDate.setSortable(true);
    BaseLoadingColumn.configureColumn(columnBackupDate, (value, model) -> {
      Label label = new Label("-");
      if (value.getBackupDate() != null) {
        label.setText(dateTimeFormat.format(LocalDateTime.ofInstant(value.getBackupDate(), ZoneId.systemDefault())));
      }
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);

    columnPlaylists.setSortable(false);
    BaseLoadingColumn.configureColumn(columnPlaylists, (value, model) -> {
      HBox box = new HBox(3);
      List<PlaylistRepresentation> matches = new ArrayList<>();
      List<PlaylistRepresentation> playlists = getPlaylists();
      if (playlists != null) {
        for (PlaylistRepresentation playlist : playlists) {
          if (playlist != null && playlist.containsGame(value.getId())) {
            matches.add(playlist);
          }
        }
      }

      int ICON_WIDTH = 22;
      double width = 0;
      int count = 0;

      //force refresh here since the color is saved through the playlists
      UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
      for (PlaylistRepresentation match : matches) {
        if (width < (columnPlaylists.widthProperty().get() - ICON_WIDTH)) {
          Label playlistIcon = WidgetFactory.createPlaylistIcon(match, uiSettings, value.isDisabled());

          Tooltip tooltip = createPlaylistTooltip(match, playlistIcon);
          if (match.getId() >= 0) {
            Button plButton = new Button("", playlistIcon.getGraphic());
            plButton.setTooltip(tooltip);
            plButton.getStyleClass().add("playlist-button");
            plButton.setOnAction(new EventHandler<ActionEvent>() {
              @Override
              public void handle(ActionEvent event) {
                openPlaylistManager(match);
              }
            });
            box.getChildren().add(plButton);
          }
          else {
            box.getChildren().add(playlistIcon);
          }
          width += ICON_WIDTH;
          count++;
          continue;
        }

        //This adds overflow text
        Label label = new Label("+" + (matches.size() - count));
        label.setStyle("-fx-font-size: 1em;-fx-font-weight: bold; -fx-padding: 3 0 0 0;");
        label.getStyleClass().add("sm-text");

        box.getChildren().add(label);
        break;
      }
      //This is the box that contains the data for each item
      box.setStyle("-fx-padding: 3 0 0 0;");
      return box;
    }, this, true);


    List<VPinScreen> supportedScreens = client.getFrontendService().getFrontendCached().getSupportedScreens();
    BaseLoadingColumn.configureColumn(columnPlayfield, (value, model) -> createAssetStatus(value, model, VPinScreen.PlayField, event -> {
      showAssetDetails(value, VPinScreen.PlayField);
    }), this, supportedScreens.contains(VPinScreen.PlayField));
    BaseLoadingColumn.configureColumn(columnBackglass, (value, model) -> createAssetStatus(value, model, VPinScreen.BackGlass, event -> {
      showAssetDetails(value, VPinScreen.BackGlass);
    }), this, supportedScreens.contains(VPinScreen.BackGlass));
    BaseLoadingColumn.configureColumn(columnLoading, (value, model) -> createAssetStatus(value, model, VPinScreen.Loading, event -> {
      showAssetDetails(value, VPinScreen.Loading);
    }), this, supportedScreens.contains(VPinScreen.Loading));
    BaseLoadingColumn.configureColumn(columnLogo, (value, model) -> createAssetStatus(value, model, VPinScreen.Logo, event -> {
      showAssetDetails(value, VPinScreen.Logo);
    }), this, supportedScreens.contains(VPinScreen.Logo));
    BaseLoadingColumn.configureColumn(columnWheel, (value, model) -> createAssetStatus(value, model, VPinScreen.Wheel, event -> {
      showAssetDetails(value, VPinScreen.Wheel);
    }), this, supportedScreens.contains(VPinScreen.Wheel));
    BaseLoadingColumn.configureColumn(columnDMD, (value, model) -> createAssetStatus(value, model, VPinScreen.DMD, event -> {
      showAssetDetails(value, VPinScreen.DMD);
    }), this, supportedScreens.contains(VPinScreen.DMD));
    BaseLoadingColumn.configureColumn(columnTopper, (value, model) -> createAssetStatus(value, model, VPinScreen.Topper, event -> {
      showAssetDetails(value, VPinScreen.Topper);
    }), this, supportedScreens.contains(VPinScreen.Topper));
    BaseLoadingColumn.configureColumn(columnFullDMD, (value, model) -> createAssetStatus(value, model, VPinScreen.Menu, event -> {
      showAssetDetails(value, VPinScreen.Menu);
    }), this, supportedScreens.contains(VPinScreen.Menu));
    BaseLoadingColumn.configureColumn(columnAudio, (value, model) -> createAssetStatus(value, model, VPinScreen.Audio, event -> {
      showAssetDetails(value, VPinScreen.Audio);
    }), this, supportedScreens.contains(VPinScreen.Audio));
    BaseLoadingColumn.configureColumn(columnAudioLaunch, (value, model) -> createAssetStatus(value, model, VPinScreen.AudioLaunch, event -> {
      showAssetDetails(value, VPinScreen.AudioLaunch);
    }), this, supportedScreens.contains(VPinScreen.AudioLaunch));
    BaseLoadingColumn.configureColumn(columnInfo, (value, model) -> createAssetStatus(value, model, VPinScreen.GameInfo, event -> {
      showAssetDetails(value, VPinScreen.GameInfo);
    }), this, supportedScreens.contains(VPinScreen.GameInfo));
    BaseLoadingColumn.configureColumn(columnHelp, (value, model) -> createAssetStatus(value, model, VPinScreen.GameHelp, event -> {
      showAssetDetails(value, VPinScreen.GameHelp);
    }), this, supportedScreens.contains(VPinScreen.GameHelp));
    BaseLoadingColumn.configureColumn(columnOther2, (value, model) -> createAssetStatus(value, model, VPinScreen.Other2, event -> {
      showAssetDetails(value, VPinScreen.Other2);
    }), this, supportedScreens.contains(VPinScreen.Other2));

    tableView.setEditable(true);
    tableView.setRowFactory(tableView -> {
      final TableRow<GameRepresentationModel> row = new TableRow<>();
      final ContextMenu menu = new ContextMenu();


      row.selectedProperty().addListener(new ChangeListener<Boolean>() {
        @Override
        public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
          if (tableView.getSelectionModel().getSelectedItems().isEmpty()) {
            return;
          }
          contextMenuController.refreshContextMenu(tableView, menu, tableView.getSelectionModel().getSelectedItems());
        }
      });

      row.itemProperty().addListener((obs, oldItem, newItem) -> {
        if (newItem == null) {
//              menu.getItems().clear();
        }
        else {
//              contextMenuController.refreshContextMenu(tableView, menu, newItem.getGame());
        }
      });

      row.emptyProperty().addListener((obs, wasEmpty, isNowEmpty) -> row.setContextMenu(isNowEmpty ? null : menu));

      return row;
    });

  }

  @NonNull
  public static Tooltip createPlaylistTooltip(PlaylistRepresentation match, Label playlistIcon) {
    Tooltip tooltip = new Tooltip(match.getName());

//    FrontendMediaRepresentation medias = client.getPlaylistMediaService().getPlaylistMediaCached(match.getId());
//    FrontendMediaItemRepresentation mediaItem = medias.getDefaultMediaItem(VPinScreen.Wheel);
//    if (mediaItem != null) {
//      String url = client.getURL(mediaItem.getUri()) + "/" + URLEncoder.encode(mediaItem.getName(), Charset.defaultCharset());
//      InputStream in = client.getCachedUrlImage(url);
//      if (in != null) {
//        Image scaledWheel = new Image(in, 150, 150, false, false);
//        ImageView imageView = new ImageView(scaledWheel);
//        tooltip.setGraphic(imageView);
//
//        Image icon = new Image(client.getCachedUrlImage(url), 24, 24, false, true);
//        playlistIcon.setGraphic(new ImageView(icon));
//      }
//    }
    playlistIcon.setTooltip(tooltip);
    return tooltip;
  }

  private static boolean isUnused(GameRepresentation game, AssetType assetType) {
    return game.getUnusedAssets().contains(assetType);
  }

  private static String getUnusedColor(GameRepresentation game) {
    return game.isDisabled() ? ThemeColors.ICON_DISABLED : ThemeColors.WARN;
  }

  private static Tooltip createHintTooltip(String text) {
    Tooltip tooltip = new Tooltip(text);
    tooltip.setWrapText(true);
    tooltip.setMaxWidth(400);
    return tooltip;
  }

  /**
   * The icon of an asset that is installed, but not used by VPX 10.9.
   *
   * @param updateText the tooltip of the additional update icon, null for none
   */
  private static Node createUnusedIcon(GameRepresentation game, String text, @Nullable String updateText) {
    Label label = new Label();
    label.setGraphic(WidgetFactory.createWarningIcon(getUnusedColor(game)));
    label.setTooltip(createHintTooltip(text));
    if (updateText == null) {
      return label;
    }
    HBox box = new HBox(3, WidgetFactory.createUpdateIcon(updateText), label);
    box.setAlignment(Pos.CENTER);
    return box;
  }

  /**
   * @return the path of the active .directb2s next to the .B2SPro of the table, null if there is none
   */
  @Nullable
  private static String getMainDirectB2S(GameRepresentation game) {
    String path = game.getDirectB2SPath();
    String folder = path.substring(0, Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1);
    return game.getDirectB2SVersions().stream()
        .map(version -> FilenameUtils.getName(version))
        .filter(name -> FileUtils.isMainFilename(name) && !BackglassFileType.isB2SPro(name))
        .map(name -> folder + name)
        .findFirst().orElse(null);
  }

  private Button createIniButton(GameRepresentation game, String iniPath, String iconLiteral) {
    Button iniBtn = new Button();
    iniBtn.getStyleClass().add("table-media-button");
    iniBtn.setTooltip(new Tooltip(Messages.get("dialog.edit_named", iniPath)));
    if (game.isIniShared() && iniPath.equals(game.getIniPath())) {
      iconLiteral = "mdi2f-folder-edit-outline";
      iniBtn.setTooltip(createHintTooltip(Messages.get("dialog.edit_named", iniPath) + "\n\n" + Messages.get("tables.tables_sidebar_tabledata.ini_shared_hint")));
    }
    FontIcon iniIcon = WidgetFactory.createIcon(iconLiteral, game.isDisabled() ? ThemeColors.ICON_DISABLED : ThemeColors.WHITE);
    iniIcon.setIconSize(22);
    iniBtn.setGraphic(iniIcon);
    iniBtn.setOnAction(event -> {
      try {
        Studio.editGameFile(game, iniPath);
      }
      catch (Exception e) {
        LOG.error("Failed to open .ini file: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_ini_file", e.getMessage()));
      }
    });
    return iniBtn;
  }

  private void setGameRating(GameRepresentation game, int rating) {
    try {
      TableDetails tableDetails = client.getFrontendService().getTableDetails(game.getId());
      if (tableDetails != null) {
        tableDetails.setGameRating((rating + 1));
        client.getFrontendService().saveTableDetails(tableDetails, game.getId());
        EventManager.getInstance().notifyTableChange(game.getId(), null, null);
      }
    }
    catch (Exception e) {
      LOG.error("Rating update failed: {}", e.getMessage(), e);
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.rating_update_failed", e.getMessage()));
    }
  }

  //------------------------------

  public static Node createAssetStatus(GameRepresentation value, GameRepresentationModel model, VPinScreen screen, EventHandler eventHandler) {
    if (!MediaSupport.isSupported(value)) {
      return new Label();
    }
    ValidationSettings validationSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VALIDATION_SETTINGS, ValidationSettings.class);
    FrontendMediaItemRepresentation defaultMediaItem = model.getFrontendMedia().getDefaultMediaItem(screen);
    ValidationProfile defaultProfile = validationSettings.getDefaultProfile();
    ValidationConfig config = defaultProfile.getOrCreateConfig(screen.getValidationCode());
    boolean ignored = GameRepresentationModel.isScreenIgnored(value, screen);

    StringBuilder tt = new StringBuilder();
    Button btn = new Button();
    btn.getStyleClass().add("table-media-button");

    //TODO this whole calculation has be be moved into the FrontendMedia entity.
    if (defaultMediaItem != null) {
      String mimeType = defaultMediaItem.getMimeType();
      tt.append(Messages.get("dialog.asset_status_name") + "\t ");
      tt.append(defaultMediaItem.getName());
      tt.append("\n");
      if (mimeType.contains("audio")) {
        tt.append(Messages.get("msg.type_audio") + "\n");
        FontIcon icon = WidgetFactory.createIcon("bi-music-note-beamed");
        if (!ignored && !config.getMedia().equals(ValidatorMedia.audio)) {
          ThemeColors.setIconColor(icon, ThemeColors.DANGER);
          tt.append(Messages.get("dialog.asset_status_should_have_type", config.getMedia().getDisplayName()) + "\n");
        }

        btn.setGraphic(icon);
      }
      else if (mimeType.contains("image")) {
        tt.append(Messages.get("msg.type_picture") + "\n");
        FontIcon icon = WidgetFactory.createIcon("bi-card-image");
        if (!ignored && !config.getMedia().equals(ValidatorMedia.image) && !config.getMedia().equals(ValidatorMedia.imageOrVideo)) {
          ThemeColors.setIconColor(icon, ThemeColors.DANGER);
          tt.append(Messages.get("dialog.asset_status_should_have_type", config.getMedia().getDisplayName()) + "\n");
        }
        btn.setGraphic(icon);
      }
      else if (mimeType.contains("video")) {
        tt.append(Messages.get("msg.type_video") + "\n");
        FontIcon icon = WidgetFactory.createIcon("bi-film");
        if (!ignored && !config.getMedia().equals(ValidatorMedia.video) && !config.getMedia().equals(ValidatorMedia.imageOrVideo)) {
          ThemeColors.setIconColor(icon, ThemeColors.DANGER);
          tt.append(Messages.get("dialog.asset_status_should_have_type", config.getMedia().getDisplayName()) + "\n");
        }
        btn.setGraphic(icon);
      }

      FontIcon fontIcon = (FontIcon) btn.getGraphic();
      if (!ignored && config.getOption().equals(ValidatorOption.empty)) {
        ThemeColors.setIconColor(fontIcon, ThemeColors.DANGER);
        tt.append(Messages.get("dialog.asset_status_should_remain_empty") + "\n");
      }

    }
    else {
      if (config.getMedia().equals(ValidatorMedia.image)) {
        btn.setGraphic(WidgetFactory.createIcon("bi-card-image"));
      }
      else if (config.getMedia().equals(ValidatorMedia.audio)) {
        btn.setGraphic(WidgetFactory.createIcon("bi-music-note-beamed"));
      }
      else if (config.getMedia().equals(ValidatorMedia.video)) {
        btn.setGraphic(WidgetFactory.createIcon("bi-film"));
      }
      else if (config.getMedia().equals(ValidatorMedia.imageOrVideo)) {
        btn.setGraphic(WidgetFactory.createIcon("bi-images"));
      }

      FontIcon fontIcon = (FontIcon) btn.getGraphic();
      tt.append(Messages.get("dialog.asset_status_preferred_type", config.getMedia().getDisplayName()) + "\n");
      tt.append(Messages.get("dialog.asset_status_no_asset_selected") + "\n");

      if (!ignored) {
        if (config.getOption().equals(ValidatorOption.empty)) {
          ThemeColors.setIconColor(fontIcon, ThemeColors.ICON_DISABLED);
          tt.append(Messages.get("dialog.asset_status_should_remain_empty") + "\n");
        }
        else if (config.getOption().equals(ValidatorOption.optional)) {
          ThemeColors.setIconColor(fontIcon, ThemeColors.ICON_DISABLED);
          tt.append(Messages.get("dialog.asset_status_optional") + "\n");
        }
        else if (config.getOption().equals(ValidatorOption.mandatory)) {
          ThemeColors.setIconColor(fontIcon, ThemeColors.DANGER);
          tt.append(Messages.get("dialog.asset_status_mandatory") + "\n");
        }
      }
    }

    Tooltip tooltip = new Tooltip(tt.toString());
    tooltip.setWrapText(true);
    btn.setTooltip(tooltip);
    btn.setOnAction(eventHandler);

    return btn;
  }

  private void showAssetDetails(GameRepresentation game, VPinScreen screen) {
    assetScreenSelection = screen;
    selectBeanInModel(game, false);

    Platform.runLater(() -> {
      this.tablesController.getAssetViewSideBarController().setGame(tablesController.getTableOverviewController(), game, assetScreenSelection);
    });
  }

  /**
   *
   */
  @Override
  public void refreshView(GameRepresentationModel model) {
    GameRepresentation game = model != null ? model.getGame() : null;

    setValidationDismissAllVisible(false);
    tablesController.setSidebarTitle(tablesController.getTablesSideBarController(), game != null ? game.getGameDisplayName() : null);

    setValidationVisible(false);
    setValidationPopoverGame(null);
    validationErrorLabel.setText("");
    validationErrorText.setText("");

    if (assetManagerMode) {
      this.tablesController.getAssetViewSideBarController().setGame(tablesController.getTableOverviewController(), game, assetScreenSelection);
      this.converterBtn.setDisable(getSelections().isEmpty());
    }
    else {
      List<GameRepresentation> games = this.tableView.getSelectionModel().getSelectedItems().stream().map(GameRepresentationModel::getGame).collect(Collectors.toList());
      this.tablesController.getTablesSideBarController().setGames(game != null ? Optional.of(game) : Optional.empty(), games);
    }
    if (game != null) {
      boolean errorneous = game.getValidationState() != null && game.getValidationState().getCode() > 0;
      setValidationVisible(errorneous && !game.getIgnoredValidations().contains(-1));
      if (errorneous) {
        LocalizedValidation validationMessage = GameValidationTexts.validate(game);
        validationErrorLabel.setText(validationMessage.getLabel());
        validationErrorText.setText(validationMessage.getText());
        setValidationPopoverGame(game);
      }
      NavigationController.setBreadCrumb(Arrays.asList(Messages.get("navigation.tables"), game.getGameDisplayName()));
    }
    else {
      setValidationVisible(false);
      NavigationController.setBreadCrumb(List.of(Messages.get("navigation.tables")));
    }

    if (getSelections().size() > 1) {
      Optional<GameRepresentation> first = getSelections().stream().filter(g -> g.getValidationState() != null && g.getValidationState().getCode() > 0).findFirst();
      if (first.isPresent()) {
        setValidationVisible(true);
        setValidationPopoverGame(null);
        setValidationDismissAllVisible(true);
        validationErrorLabel.setText(Messages.get("tables.table_overview.one_or_more_of_the_selected_tables_have_issues"));
        validationErrorText.setText("");
      }
    }
  }

  /**
   * The icon and the title of the footer error box open the issue popover above the box, for a single table only
   * (not for the multi selection or the "no tables found" message).
   */
  private void installValidationPopover() {
    EventHandler<MouseEvent> handler = event -> {
      if (validationPopoverGame != null && event.getButton() == MouseButton.PRIMARY) {
        event.consume();
        onShowValidationIssues();
      }
    };
    validationErrorIcon.setOnMouseClicked(handler);
    validationErrorLabel.setOnMouseClicked(handler);
  }

  private void setValidationDismissAllVisible(boolean visible) {
    validationDismissAllBtn.setVisible(visible);
    validationDismissAllBtn.setManaged(visible);
  }

  private void setValidationPopoverGame(@Nullable GameRepresentation game) {
    this.validationPopoverGame = game;
    validationIssuesBtn.setVisible(game != null);
    validationIssuesBtn.setManaged(game != null);
    Cursor cursor = game != null ? Cursor.HAND : Cursor.DEFAULT;
    validationErrorIcon.setCursor(cursor);
    validationErrorLabel.setCursor(cursor);
    if (validationPopoverTooltip == null) {
      validationPopoverTooltip = new Tooltip(Messages.get("validation.popover.status_tooltip"));
    }
    if (game != null) {
      Tooltip.install(validationErrorIcon, validationPopoverTooltip);
      validationErrorLabel.setTooltip(validationPopoverTooltip);
    }
    else {
      Tooltip.uninstall(validationErrorIcon, validationPopoverTooltip);
      validationErrorLabel.setTooltip(null);
    }
  }

  public void setValidationVisible(boolean visible) {
    validationError.setVisible(visible);
  }

  public void setVisible(boolean b) {
    if (!b) {
      tablesController.getAssetViewSideBarController().setVisible(b);
      tablesController.getTablesSideBarController().setVisible(b);
    }
    else {
      tablesController.getAssetViewSideBarController().setVisible(assetManagerMode);
      tablesController.getTablesSideBarController().setVisible(!assetManagerMode);
    }
  }

  @Override
  public void onViewActivated(NavigationOptions options) {
    NavigationController.setBreadCrumb(List.of(Messages.get("navigation.tables")));

    if (reloadRequired) {
      reloadRequired = false;
      reloadForEmulator();
    }
    else {
      refreshEmulators();
      if (this.models == null) {
        this.doReload();
      }
    }

    GameRepresentation game = getSelection();
    if (game != null) {
      NavigationController.setBreadCrumb(Arrays.asList(Messages.get("navigation.tables"), game.getGameDisplayName()));
    }
  }

  @Override
  public void setRootController(TablesController tablesController) {
    super.setRootController(tablesController);
    uploadsButtonController.setTablesController(tablesController);
    // start the reload process when the stage is on
    Studio.stage.setOnShown(e -> this.doReload());
  }

  public List<GameRepresentation> getGames() {
    return getData();
  }

  @Override
  public void onChanged(Change<? extends GameRepresentationModel> c) {
    boolean disable = c.getList().isEmpty() || c.getList().size() > 1;

    uploadsButtonController.setData(c.getList().stream().map(g -> g.getGame()).collect(Collectors.toList()), this.emulatorCombo.getValue());

    validateBtn.setDisable(c.getList().isEmpty());
    deleteBtn.setDisable(c.getList().isEmpty());
    vpxzBtn.setDisable(c.getList().isEmpty());
    playButtonController.setDisable(disable);
    scanBtn.setDisable(c.getList().isEmpty());
    assetManagerBtn.setDisable(disable || !MediaSupport.isSupported(c.getList().getFirst().getGame()));
    tableEditBtn.setDisable(disable);
    setValidationVisible(c.getList().size() != 1);

    if (c.getList().isEmpty()) {
      refreshView(null);
    }
    else {
      GameRepresentationModel model = c.getList().getFirst();
      GameRepresentation gameRepresentation = model.getGame();
      playButtonController.setDisable(gameRepresentation.getGameFilePath() == null);
      playButtonController.setData(gameRepresentation);
      refreshView(model);
    }

    List<GameRepresentation> selection = new ArrayList<>(c.getList().stream().map(g -> g.getGame()).collect(Collectors.toList()));
    EventManager.getInstance().notifyTableSelectionChanged(selection);
  }

  public void closeEditors() {
    StackPane editorRootStack = tablesController.getEditorRootStack();
    List<Node> nodes = new ArrayList<>(editorRootStack.getChildren());
    for (Node node : nodes) {
      if (node instanceof BorderPane) {
        editorRootStack.getChildren().remove(node);
      }
    }
  }

  /**
   * The stack always contains the VBox with the page header and the tab pane, editors are added as BorderPane on top of it.
   */
  private boolean isEditorOpen(StackPane editorRootStack) {
    return editorRootStack.getChildren().stream().anyMatch(node -> node instanceof BorderPane);
  }

  private String getIconColor(GameRepresentation value) {
    if (value.isDisabled()) {
      return ThemeColors.ICON_DISABLED;
    }
    return null;
  }

  public static String getLabelCss(GameRepresentation value) {
    String status = "";
    if (value.isDisabled()) {
      status = WidgetFactory.DISABLED_TEXT_STYLE;
    }
    return status;
  }

  public void scrollTo(GameRepresentationModel model) {
    this.tableView.scrollTo(model);
  }

  public void selectGameInModel(int gameId) {
    Optional<GameRepresentationModel> model = models.stream().filter(m -> m.getGame().getId() == gameId).findFirst();
    if (model.isPresent()) {
      this.tableView.getSelectionModel().clearSelection();
      this.tableView.getSelectionModel().select(model.get());
      this.tableView.scrollTo(model.get());
    }
    else {
      GameRepresentation game = client.getGameService().getGame(gameId);
      GameEmulatorRepresentation gameEmulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
      GameEmulatorRepresentation value = emulatorCombo.getValue();
      if (value.getId() != gameEmulator.getId()) {
        reloadConsumers.add(new Consumer<GameRepresentation>() {
          @Override
          public void accept(GameRepresentation gameRepresentation) {
            Platform.runLater(() -> {
              selectGameInModel(gameId);
            });
          }
        });
        emulatorCombo.setValue(gameEmulator);
      }
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    ToolbarController.INSTANCE.setTableOverviewController(this);
    initStatusPills();
    super.initialize(Messages.get("dialog.noun_table"), Messages.get("dialog.noun_tables"), new TableOverviewColumnSorter(this));

    //manually fix new columns
    BaseTableSettings tableSettings = getTableSettings();
    if (tableSettings != null && !tableSettings.getColumnOrder().contains(columnRating.getId())) {
      tableView.getColumns().remove(columnRating);
      tableView.getColumns().add(tableView.getColumns().indexOf(columnPlaylists), columnRating);
    }
    if (!getTableSettings().getColumnOrder().contains(columnAchievements.getId())) {
      tableView.getColumns().remove(columnAchievements);
      tableView.getColumns().add(tableView.getColumns().indexOf(columnRating) + 1, columnAchievements);
    }
    if (!getTableSettings().getColumnOrder().contains(columnTutorials.getId())) {
      tableView.getColumns().remove(columnTutorials);
      tableView.getColumns().add(tableView.getColumns().indexOf(columnHSType), columnTutorials);
    }
    if (!getTableSettings().getColumnOrder().contains(columnVBS.getId())) {
      tableView.getColumns().remove(columnVBS);
      tableView.getColumns().add(tableView.getColumns().indexOf(columnRES), columnVBS);
    }
    if (!getTableSettings().getColumnOrder().contains(columnBackupDate.getId())) {
      tableView.getColumns().remove(columnBackupDate);
      tableView.getColumns().add(tableView.getColumns().indexOf(columnTutorials), columnBackupDate);
    }
    if (!getTableSettings().getColumnOrder().contains(columnMusic.getId())) {
      tableView.getColumns().remove(columnMusic);
      tableView.getColumns().add(tableView.getColumns().indexOf(columnAltSound), columnMusic);
    }

    vpxzSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VPXZ_SETTINGS, VPXZSettings.class);
    vpxzBtn.managedProperty().bindBidirectional(vpxzBtn.visibleProperty());
    vpxzBtn.setVisible(vpxzSettings.isEnabled());

    iScoredSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
    columnStatus.setPrefWidth(iScoredSettings != null && iScoredSettings.isEnabled() ? 75 : 55);


//    validationError.managedProperty().bindBidirectional(validationError.visibleProperty());
    installValidationPopover();
    validationButtonGroup.managedProperty().bindBidirectional(validationButtonGroup.visibleProperty());
    importUploadButtonGroup.managedProperty().bindBidirectional(importUploadButtonGroup.visibleProperty());
    playlistManagerBtn.managedProperty().bindBidirectional(playlistManagerBtn.visibleProperty());
    converterBtn.managedProperty().bindBidirectional(converterBtn.visibleProperty());
    converterBtn.setVisible(false);

    status = client.getGameStatusService().getStatus();
    gameEmulatorChangeListener = new GameEmulatorChangeListener();
    // emulators disabled in the frontend are listed too, their tables are shown as disabled
    emulatorCombo.setCellFactory(list -> new EmulatorCell());
    emulatorCombo.setButtonCell(new EmulatorCell());

    contextMenuController = new TableOverviewContextMenu(this);

    deleteSeparator.managedProperty().bindBidirectional(this.deleteSeparator.visibleProperty());

    this.deleteBtn.managedProperty().bindBidirectional(this.deleteBtn.visibleProperty());
    this.scanBtn.managedProperty().bindBidirectional(this.scanBtn.visibleProperty());
    this.stopBtn.managedProperty().bindBidirectional(this.stopBtn.visibleProperty());
    this.assetManagerSeparator.managedProperty().bindBidirectional(assetManagerSeparator.visibleProperty());
    this.assetManagerBtn.managedProperty().bindBidirectional(this.assetManagerBtn.visibleProperty());
    this.bulkImporterBtn.managedProperty().bindBidirectional(this.bulkImporterBtn.visibleProperty());
    this.assetManagerViewBtn.managedProperty().bindBidirectional(this.assetManagerViewBtn.visibleProperty());
    this.tableEditBtn.managedProperty().bindBidirectional(this.tableEditBtn.visibleProperty());
    this.importSeparator.managedProperty().bindBidirectional(this.importSeparator.visibleProperty());
    for (Node node : List.of(emulatorSeparator, emulatorCombo, emulatorBtn)) {
      node.managedProperty().bindBidirectional(node.visibleProperty());
    }
    this.emulatorBtn.setVisible(Features.EMULATORS_ENABLED);
    this.importBtn.managedProperty().bindBidirectional(this.importBtn.visibleProperty());
    this.exportBtn.managedProperty().bindBidirectional(this.exportBtn.visibleProperty());
    this.secondaryToolbar.managedProperty().bindBidirectional(this.secondaryToolbar.visibleProperty());

    Frontend frontend = client.getFrontendService().getFrontendCached();

    FrontendUtil.replaceName(importBtn.getTooltip(), frontend);
    FrontendUtil.replaceName(exportBtn.getTooltip(), frontend);
    FrontendUtil.replaceName(stopBtn.getTooltip(), frontend);

    playlistManagerBtn.setVisible(Features.PLAYLIST_CRUD);

    if (Features.IS_STANDALONE) {
      importBtn.setVisible(false);
    }

    if (!Features.MEDIA_ENABLED) {
      this.assetManagerBtn.setVisible(false);
      this.bulkImporterBtn.setVisible(false);
      this.assetManagerViewBtn.setVisible(false);
    }

    super.loadFilterPanel("scene-tables-overview-filter.fxml");

    super.loadPlaylistCombo();

    setValidationVisible(false);

    new TableOverviewDragDropHandler(this, tableView, loaderStack);

    bindTable();
    installHeaderContextMenu();

    if (Features.PUPPACKS_ENABLED) {
      Image image3 = new Image(Studio.class.getResourceAsStream("popper-media.png"));
      ImageView iconMedia = new ImageView(image3);
      iconMedia.setFitWidth(18);
      iconMedia.setFitHeight(18);
//      assetManagerBtn.setGraphic(iconMedia);

      Image image6 = new Image(Studio.class.getResourceAsStream("popper-assets.png"));
      ImageView view6 = new ImageView(image6);
      view6.setFitWidth(18);
      view6.setFitHeight(18);
      assetManagerViewBtn.setGraphic(view6);
    }
    else {
      columnPUPPack.setVisible(false);
    }

    columnPlaylists.setVisible(Features.PLAYLIST_ENABLED);

    preferencesChanged(PreferenceNames.UI_SETTINGS, null);
    preferencesChanged(PreferenceNames.SERVER_SETTINGS, null);
    preferencesChanged(PreferenceNames.VALIDATION_SETTINGS, null);
    preferencesChanged(PreferenceNames.IGNORED_VALIDATION_SETTINGS, null);

    client.getPreferenceService().addListener(this);
    Platform.runLater(() -> {
      Dialogs.openUpdateInfoDialog(client.getSystemService().getVersion(), false);

    });

    columnPlayfield.setVisible(false);
    columnBackglass.setVisible(false);
    columnLoading.setVisible(false);
    columnLogo.setVisible(false);
    columnWheel.setVisible(false);
    columnDMD.setVisible(false);
    columnTopper.setVisible(false);
    columnFullDMD.setVisible(false);
    columnAudio.setVisible(false);
    columnAudioLaunch.setVisible(false);
    columnInfo.setVisible(false);
    columnHelp.setVisible(false);
    columnOther2.setVisible(false);

    refreshColumns();
    assetManagerViewBtn.managedProperty().bindBidirectional(assetManagerViewBtn.visibleProperty());

    Platform.runLater(() -> {
      getTableFilterController().applyFilters();
    });

    try {
      FXMLLoader loader = new FXMLLoader(PlayButtonController.class.getResource("play-btn.fxml"));
      loader.setResources(Messages.getBundle());
      playBtn = loader.load();
      playButtonController = loader.getController();
      int i = toolbar.getItems().indexOf(stopBtn);
      toolbar.getItems().add(i, playBtn);
      PlayButtonController.attachStopButton(stopBtn);
    }
    catch (IOException e) {
      LOG.error("failed to load play button: " + e.getMessage(), e);
    }

    try {
      FXMLLoader loader = new FXMLLoader(UploadsButtonController.class.getResource("uploads-btn.fxml"));
      loader.setResources(Messages.getBundle());
      uploadsButton = loader.load();
      uploadsButtonController = loader.getController();
      importUploadButtonGroup.getChildren().add(1, uploadsButton);
    }
    catch (IOException e) {
      LOG.error("failed to load uploads button: " + e.getMessage(), e);
    }

    if (Features.TABLES_SECONDARY_TOOLBAR) {
      stage.widthProperty().addListener(new ChangeListener<Number>() {
        @Override
        public void changed(ObservableValue<? extends Number> observable, Number oldValue, Number newValue) {
          Platform.runLater(() -> {
            refreshToolbars();
          });
        }
      });
      Platform.runLater(() -> {
        refreshToolbars();
      });
    }

    EventManager.getInstance().addListener(this);
  }

  private void refreshToolbars() {
    double width = stage.getWidth();
    if (width <= 2400) {
      secondaryToolbar.getItems().clear();

      toolbar.getItems().remove(assetManagerSeparator);
      toolbar.getItems().remove(assetManagerViewBtn);
      secondaryToolbar.getItems().add(assetManagerViewBtn);
      toolbar.getItems().remove(assetManagerBtn);
      secondaryToolbar.getItems().add(assetManagerBtn);
      toolbar.getItems().remove(bulkImporterBtn);
      secondaryToolbar.getItems().add(bulkImporterBtn);
      toolbar.getItems().remove(tableEditBtn);
      secondaryToolbar.getItems().add(tableEditBtn);
      toolbar.getItems().remove(converterBtn);
      secondaryToolbar.getItems().add(converterBtn);
      toolbar.getItems().remove(deleteSeparator);
      secondaryToolbar.getItems().add(deleteSeparator);
      toolbar.getItems().remove(uploadsButton);
      secondaryToolbar.getItems().add(uploadsButton);
      toolbar.getItems().remove(playBtn);
      secondaryToolbar.getItems().add(playBtn);
      toolbar.getItems().remove(stopBtn);
      secondaryToolbar.getItems().add(stopBtn);
      toolbar.getItems().remove(importUploadButtonGroup);
      secondaryToolbar.getItems().add(importUploadButtonGroup);
      toolbar.getItems().remove(mappingSeparator);
      secondaryToolbar.getItems().add(mappingSeparator);
      toolbar.getItems().remove(scanBtn);
      secondaryToolbar.getItems().add(scanBtn);
      toolbar.getItems().remove(validateBtn);
      secondaryToolbar.getItems().add(validateBtn);

      secondaryToolbar.setVisible(true);
    }
    else {
      if (!toolbar.getItems().contains(validateBtn)) {
        addToToolbar(toolbar, assetManagerSeparator);
        addToToolbar(toolbar, assetManagerViewBtn);
        addToToolbar(toolbar, assetManagerBtn);
        addToToolbar(toolbar, bulkImporterBtn);
        addToToolbar(toolbar, tableEditBtn);
        addToToolbar(toolbar, converterBtn);
        addToToolbar(toolbar, deleteSeparator);
        addToToolbar(toolbar, uploadsButton);
        addToToolbar(toolbar, playBtn);
        addToToolbar(toolbar, stopBtn);
        addToToolbar(toolbar, importUploadButtonGroup);
        addToToolbar(toolbar, mappingSeparator);
        addToToolbar(toolbar, scanBtn);
        addToToolbar(toolbar, validateBtn);
      }

      secondaryToolbar.setVisible(false);
    }
  }

  private void addToToolbar(ToolBar toolbar, Parent btn) {
    if (!toolbar.getItems().contains(btn)) {
      // the view actions of the TablesController stay at the end of the row
      int index = toolbar.getItems().indexOf(tablesController.getViewActions());
      if (index >= 0) {
        toolbar.getItems().add(index, btn);
      }
      else {
        toolbar.getItems().add(btn);
      }
    }
  }

  /**
   * Hides the media actions if the selected emulator does not support them, see {@link MediaSupport}.
   */
  private void refreshMediaActions() {
    boolean supported = MediaSupport.isSupported(emulatorCombo.getValue());
    boolean changed = assetManagerBtn.isVisible() != supported;
    assetManagerBtn.setVisible(supported);
    assetManagerViewBtn.setVisible(supported);

    if (!supported && assetManagerMode) {
      onAssetView();
    }
    if (changed && !assetManagerMode) {
      tablesController.getTablesSideBarController().refreshSidebarSections();
    }
  }

  private void refreshViewForEmulator() {
    FrontendType frontendType = client.getFrontendService().getFrontendType();
    GameEmulatorRepresentation emulator = emulatorCombo.getValue();
    getTableFilterController().setEmulator(emulator);
    boolean vpxOrFpEmulator = emulator == null || emulator.isVpxEmulator() || emulator.isFpEmulator();
    boolean vpxEmulator = emulator == null || emulator.isVpxEmulator();

    this.exportBtn.setVisible(Features.BACKUPS_ENABLED);
    this.importBtn.setVisible(!frontendType.equals(FrontendType.Standalone));
    this.importSeparator.setVisible(!frontendType.equals(FrontendType.Standalone));
    this.emulatorBtn.setDisable(emulator == null || emulator.getId() == -1);
    this.componentBtn.setDisable(emulator == null || !emulator.isManagedByComponentManager());
    this.exportBtn.setDisable(!vpxEmulator);
    this.exportBtn.setVisible(vpxEmulator);
    this.deleteBtn.setVisible(vpxOrFpEmulator || emulator.isMameEmulator());
    this.vpxzBtn.setVisible(vpxEmulator && Features.VPXZ_ENABLED && vpxzSettings != null && vpxzSettings.isEnabled());
    this.scanBtn.setVisible(vpxOrFpEmulator);

    this.uploadsButtonController.updateVisibility(emulator);

    deleteSeparator.setVisible(vpxOrFpEmulator);

    refreshColumns();

    tablesController.getTablesSideBarController().refreshViewForEmulator(emulator);
  }

  private TableFilterController getTableFilterController() {
    return (TableFilterController) filterController;
  }


  private void refreshColumns() {
    GameEmulatorRepresentation newValue = emulatorCombo.getValue();
    boolean vpxMode = newValue == null || newValue.isVpxEmulator();
    boolean fpMode = newValue == null || newValue.isFpEmulator();
    boolean zenEmulator = newValue == null || newValue.isFxEmulator();
    boolean fx1Mode = newValue == null || newValue.getType().equals(EmulatorType.ZenFX);
    boolean fx3Mode = newValue == null || newValue.getType().equals(EmulatorType.ZenFX3);
    boolean pinballMMode = newValue != null && newValue.getType().equals(EmulatorType.PinballM);
    boolean zaccariaMode = newValue == null || newValue.isZaccariaEmulator();
    boolean mameMode = newValue == null || newValue.isMameEmulator();

    boolean romRequired = mameMode || pinballMMode || fx1Mode;

    toggleableColumns = List.of(
        new ToggleableColumn(columnVersion, "pref.client.col.version", vpxMode || fpMode, UISettings::isColumnVersion, UISettings::setColumnVersion),
        new ToggleableColumn(columnEmulator, "pref.client.col.emulator", vpxMode || fpMode, UISettings::isColumnEmulator, UISettings::setColumnEmulator),
        new ToggleableColumn(columnVPS, "pref.client.col.vps_status", vpxMode || fpMode || zenEmulator, UISettings::isColumnVpsStatus, UISettings::setColumnVpsStatus),
        new ToggleableColumn(columnPatchVersion, "pref.client.col.patch_version", vpxMode || fpMode || zenEmulator, UISettings::isColumnPatchVersion, UISettings::setColumnPatchVersion),
        // always shown for the emulators that identify their tables by the ROM
        new ToggleableColumn(columnRom, "pref.client.col.rom", vpxMode && !romRequired, UISettings::isColumnRom, UISettings::setColumnRom),
        new ToggleableColumn(columnB2S, "pref.client.col.backglass", vpxMode || fpMode || zenEmulator, UISettings::isColumnBackglass, UISettings::setColumnBackglass),
        new ToggleableColumn(columnRating, "pref.client.col.rating", (vpxMode || fpMode) && Features.RATINGS, UISettings::isColumnRating, UISettings::setColumnRating),
        new ToggleableColumn(columnAchievements, "pref.client.col.achievements", vpxMode, UISettings::isColumnAchievements, UISettings::setColumnAchievements),
        new ToggleableColumn(columnPUPPack, "pref.client.col.puppack", vpxMode && Features.PUPPACKS_ENABLED, UISettings::isColumnPupPack, UISettings::setColumnPupPack),
        new ToggleableColumn(columnPinVol, "pref.client.col.pinvol", vpxMode, UISettings::isColumnPinVol, UISettings::setColumnPinVol),
        new ToggleableColumn(columnAltSound, "pref.client.col.altsound", vpxMode, UISettings::isColumnAltSound, UISettings::setColumnAltSound),
        new ToggleableColumn(columnMusic, "pref.client.col.music", vpxMode, UISettings::isColumnMusic, UISettings::setColumnMusic),
        new ToggleableColumn(columnAltColor, "pref.client.col.altcolor", vpxMode || fx1Mode || fx3Mode, UISettings::isColumnAltColor, UISettings::setColumnAltColor),
        new ToggleableColumn(columnPOV, "pref.client.col.pov", vpxMode, UISettings::isColumnPov, UISettings::setColumnPov),
        new ToggleableColumn(columnTutorials, "pref.client.col.tutorials", vpxMode, UISettings::isColumnTutorial, UISettings::setColumnTutorial),
        new ToggleableColumn(columnINI, "pref.client.col.ini", vpxMode, UISettings::isColumnIni, UISettings::setColumnIni),
        new ToggleableColumn(columnRES, "pref.client.col.res", vpxMode, UISettings::isColumnRes, UISettings::setColumnRes),
        new ToggleableColumn(columnVBS, "pref.client.col.vbs", vpxMode, UISettings::isColumnVbs, UISettings::setColumnVbs),
        new ToggleableColumn(columnHSType, "pref.client.col.highscore", vpxMode, UISettings::isColumnHighscore, UISettings::setColumnHighscore),
        new ToggleableColumn(columnDateAdded, "pref.client.col.date_added", mameMode || vpxMode || fpMode, UISettings::isColumnDateAdded, UISettings::setColumnDateAdded),
        new ToggleableColumn(columnDateModified, "pref.client.col.date_updated", mameMode || vpxMode || fpMode, UISettings::isColumnDateModified, UISettings::setColumnDateModified),
        new ToggleableColumn(columnLauncher, "pref.client.col.launcher", vpxMode, UISettings::isColumnLauncher, UISettings::setColumnLauncher),
        new ToggleableColumn(columnComment, "pref.client.col.comment", vpxMode || fpMode || zenEmulator || zaccariaMode, UISettings::isColumnComment, UISettings::setColumnComment),
        new ToggleableColumn(columnBackupDate, "pref.client.col.backup_date", vpxMode, UISettings::isColumnBackupDate, UISettings::setColumnBackupDate),
        new ToggleableColumn(columnPlaylists, "pref.client.col.playlists", (vpxMode || fpMode || zenEmulator || zaccariaMode || mameMode) && Features.PLAYLIST_ENABLED, UISettings::isColumnPlaylists, UISettings::setColumnPlaylists)
    );
    for (ToggleableColumn c : toggleableColumns) {
      c.column().setVisible(c.available() && !assetManagerMode && c.getter().test(uiSettings) || (c.column() == columnRom && romRequired));
    }

    if (columnAchievements.isVisible() && achievementsByRom == null) {
      refreshAchievements();
    }
  }

  /**
   * A column that can be shown or hidden by the user.
   *
   * @param available false if the column does not apply to the selected emulator
   */
  private record ToggleableColumn(TableColumn<GameRepresentationModel, ?> column, String labelKey, boolean available,
                                  Predicate<UISettings> getter, BiConsumer<UISettings, Boolean> setter) {
  }

  /**
   * Context menu of the table header to show and hide the columns, stored in the same settings as the
   * "Visible Table Columns" preferences.
   */
  private void installHeaderContextMenu() {
    ContextMenu menu = new ContextMenu();
    tableView.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event -> {
      if (!isTableHeader(event.getTarget())) {
        return;
      }
      event.consume();
      menu.hide();
      // the columns of the asset manager view depend on the screens and their validators
      if (assetManagerMode) {
        return;
      }

      List<MenuItem> items = toggleableColumns.stream()
          .filter(ToggleableColumn::available)
          .map(this::createColumnMenuItem)
          .sorted(Comparator.comparing(MenuItem::getText, String.CASE_INSENSITIVE_ORDER))
          .toList();
      if (items.isEmpty()) {
        return;
      }
      menu.getItems().setAll(ContextMenus.caption(Messages.get("pref.client.columns.title")));
      menu.getItems().addAll(items);
      menu.show(tableView, event.getScreenX(), event.getScreenY());
    });
  }

  private MenuItem createColumnMenuItem(ToggleableColumn column) {
    CheckMenuItem item = new CheckMenuItem(Messages.get(column.labelKey()));
    item.setMnemonicParsing(false);
    item.setSelected(column.getter().test(uiSettings));
    item.setOnAction(e -> {
      // the columns are refreshed by the preference change event
      UISettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
      column.setter().accept(settings, item.isSelected());
      client.getPreferenceService().setJsonPreference(settings);
    });
    return item;
  }

  private boolean isTableHeader(EventTarget target) {
    Node node = target instanceof Node n ? n : null;
    while (node != null && node != tableView) {
      if (node instanceof TableHeaderRow) {
        return true;
      }
      node = node.getParent();
    }
    return false;
  }

  @Override
  public void activePlayerChanged(@Nullable PlayerRepresentation activePlayer) {
    refreshAchievements();
  }

  /**
   * Loads the achievement progress of the active player for the achievements column.
   */
  private void refreshAchievements() {
    if (!columnAchievements.isVisible()) {
      return;
    }
    long loadId = achievementsLoadId.incrementAndGet();
    JFXFuture.supplyAsync(() -> {
      Map<String, TableAchievements> result = new HashMap<>();
      PlayerRepresentation player = client.getPlayerService().getActivePlayer();
      if (player != null && player.isAchievementsEnabled()) {
        for (TableAchievements t : client.getAchievementsService().getTables(player.getId())) {
          if (t.rom != null) {
            result.put(t.rom.toLowerCase(), t);
          }
        }
      }
      return result;
    }).onErrorSupply(e -> {
      LOG.error("Loading achievement progress failed: {}", e.getMessage(), e);
      return new HashMap<>();
    }).thenAcceptLater(result -> {
      if (loadId == achievementsLoadId.get()) {
        achievementsByRom = result;
        tableView.refresh();
      }
    });
  }

  @Nullable
  private TableAchievements getTableAchievements(@Nullable GameRepresentation game) {
    Map<String, TableAchievements> byRom = achievementsByRom;
    if (byRom == null || game == null || StringUtils.isEmpty(game.getRom())) {
      return null;
    }
    return byRom.get(game.getRom().trim().toLowerCase());
  }

  /**
   * Progress in percent for sorting, -1 for tables without achievements.
   */
  public double getAchievementsProgress(GameRepresentation game) {
    TableAchievements t = getTableAchievements(game);
    return t == null || !t.hasMap || t.total <= 0 ? -1 : t.getProgressPct();
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    if (key.equals(PreferenceNames.UI_SETTINGS)) {
      uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
      refreshColumns();
    }
    else if (key.equals(PreferenceNames.SERVER_SETTINGS)) {
      serverSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    }
    else if (key.equals(PreferenceNames.VPXZ_SETTINGS)) {
      vpxzSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VPXZ_SETTINGS, VPXZSettings.class);
      GameEmulatorRepresentation selectedEmu = emulatorCombo.getValue();
      vpxzBtn.setVisible(vpxzSettings.isEnabled() && selectedEmu != null && selectedEmu.isVpxEmulator());
    }
    else if (key.equals(PreferenceNames.ISCORED_SETTINGS)) {
      iScoredSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
      if (Features.COMPETITIONS_ENABLED) {
        columnStatus.setPrefWidth(iScoredSettings.isEnabled() ? 75 : 55);
      }
    }
    else if (key.equals(PreferenceNames.IGNORED_VALIDATION_SETTINGS)) {
      ignoredValidations = client.getPreferenceService().getJsonPreference(PreferenceNames.IGNORED_VALIDATION_SETTINGS, IgnoredValidationSettings.class);
      refreshViewAssetColumns(assetManagerMode);
    }
  }

  @Override
  public void jobFinished(@NonNull JobFinishedEvent event) {
    JobType jobType = event.getJobType();
    if (jobType.equals(JobType.TABLE_BACKUP) && event.isJobFinished() && !event.isJobCancelled()) {
      new Thread(() -> {
        client.getBackupService().invalidateBackupCache();
      }).start();
      EventManager.getInstance().notifyTableChange(event.getGameId(), null);
    }
    else if (jobType.equals(JobType.BACKUP_INSTALL) && !event.isJobCancelled()) {
      // restored tables are new or replaced ones: reload the list once, after the last restore of a batch
      JobPoller jobPoller = JobPoller.getInstance();
      if (jobPoller == null || !jobPoller.hasActiveJobs(JobType.BACKUP_INSTALL)) {
        Platform.runLater(this::doReload);
      }
    }
  }

  @Override
  protected int getPreferredColumnIndex(@NonNull String columnId) {
    return -1;
  }

  public TablesController getTablesController() {
    return tablesController;
  }

  public UploadsButtonController getUploadsButtonController() {
    return uploadsButtonController;
  }

  public boolean isAssetManagerMode() {
    return this.assetManagerMode;
  }

  public ServerSettings getServerSettings() {
    return this.serverSettings;
  }

  public VpsSettings getVpsSettings() {
    return this.vpsSettings;
  }

  public UISettings getUISettings() {
    return this.uiSettings;
  }

  public GameEmulatorRepresentation getEmulatorSelection() {
    GameEmulatorRepresentation selectedEmu = this.emulatorCombo.getSelectionModel().getSelectedItem();
    return client.getEmulatorService().isAllVpx(selectedEmu) ? null : selectedEmu;
  }

  public void onPlay() {
    playButtonController.onPlay();
  }


  class GameEmulatorChangeListener implements ChangeListener<GameEmulatorRepresentation> {
    @Override
    public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
      saveEmulatorSelection(EMULATOR_SELECTION, newValue);
      // callback to filter tables, once the data has been reloaded
      Platform.runLater(TableOverviewController.this::reloadForEmulator);
    }
  }

  /**
   * Reloads the tables after another emulator has been selected or an emulator has been deleted.
   */
  private void reloadForEmulator() {
    // the previous selection is gone after the emulator switch, so reset the sidebar (incl. media preview)
    if (!assetManagerMode) {
      tablesController.getTablesSideBarController().setGames(Optional.empty(), Collections.emptyList());
      tablesController.setSidebarTitle(tablesController.getTablesSideBarController(), null);
    }
    reloadConsumers.add(selection -> {
      refreshViewForEmulator();
      getTableFilterController().applyFilters();
    });
    // just reload from cache
    onSwitchFromCache();
  }

  @Override
  public void emulatorDeleted(int emulatorId) {
    if (NavigationController.getActiveNavigation() == NavigationItem.Tables) {
      reloadForEmulator();
    }
    else {
      // reloaded with the next activation
      reloadRequired = true;
    }
  }

  //----------------------------------

  protected GameRepresentationModel toModel(GameRepresentation game) {
    GameRepresentationModel model = new GameRepresentationModel(game);
    // a reloaded table may have another status (validation, disabled), the pills only need a local refresh
    model.addListener(o -> statusDebouncer.debounce("statusSummary", () -> {
      if (statusFilter != StatusFilter.ALL) {
        applyStatusFilter();
      }
      else {
        applyStatusSummary();
      }
    }, 200, true));
    return model;
  }

  //----------------------
  // status filter pills

  private void initStatusPills() {
    ToggleGroup group = new ToggleGroup();
    statusFilterPills.put(StatusFilter.ALL, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_all"), null, 0));
    statusFilterPills.put(StatusFilter.ENABLED, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_enabled"), null, 0));
    statusFilterPills.put(StatusFilter.READY, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_ready"), ThemeColors.OK, 0));
    statusFilterPills.put(StatusFilter.ATTENTION, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_attention"), ThemeColors.ERROR, 0));
    statusFilterPills.put(StatusFilter.DISABLED, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_disabled"), ThemeColors.DISABLED, 0));
    statusFilterPills.forEach((status, pill) -> pill.setOnAction(e -> {
      statusFilter = status;
      applyStatusFilter();
    }));
    statusFilterPills.get(StatusFilter.ALL).setSelected(true);
    statusPills.getChildren().setAll(statusFilterPills.values());
  }

  @Override
  protected java.util.function.Predicate<GameRepresentationModel> narrowPredicate(java.util.function.Predicate<GameRepresentationModel> panelPredicate) {
    this.panelPredicate = panelPredicate;
    StatusFilter status = statusFilter;
    return panelPredicate.and(m -> status.matches(getStatus(m.getGame())));
  }

  /**
   * Re-applies the status filter to the last filter panel result, without asking the server for the matches again
   */
  private void applyStatusFilter() {
    if (filteredModels != null) {
      filteredModels.setPredicate(narrowPredicate(panelPredicate));
      applyTableCount();
    }
  }

  @Override
  protected void applyTableCount() {
    super.applyTableCount();
    applyStatusSummary();
  }

  /**
   * The status as shown in the status column: disabled tables first, then tables with a not dismissed validation issue
   */
  private static StatusFilter getStatus(GameRepresentation game) {
    if (game.isDisabled()) {
      return StatusFilter.DISABLED;
    }
    ValidationState validationState = game.getValidationState();
    List<Integer> ignoredValidations = game.getIgnoredValidations();
    if (ignoredValidations != null && !ignoredValidations.contains(-1) && validationState != null && validationState.getCode() > 0) {
      return StatusFilter.ATTENTION;
    }
    return StatusFilter.READY;
  }

  /**
   * Counts of the filter pills: all tables matching the filter panel, by status
   */
  private void applyStatusSummary() {
    if (statusFilterPills.isEmpty()) {
      return;
    }
    Map<StatusFilter, Integer> counts = new EnumMap<>(StatusFilter.class);
    for (StatusFilter status : StatusFilter.values()) {
      counts.put(status, 0);
    }
    if (models != null) {
      for (GameRepresentationModel model : models) {
        if (panelPredicate.test(model)) {
          StatusFilter gameStatus = getStatus(model.getGame());
          for (StatusFilter status : StatusFilter.values()) {
            if (status.matches(gameStatus)) {
              counts.merge(status, 1, Integer::sum);
            }
          }
        }
      }
    }
    statusFilterPills.forEach((status, pill) -> FilterPills.setCount(pill, counts.get(status)));
  }

  public class PlaylistBackgroundImageListCell extends ListCell<PlaylistRepresentation> {
    public PlaylistBackgroundImageListCell() {
    }

    protected void updateItem(PlaylistRepresentation item, boolean empty) {
      super.updateItem(item, empty);
      setGraphic(null);
      setText(null);
      if (item != null) {
        Label playlistIcon = WidgetFactory.createPlaylistIcon(item, uiSettings);
        TableOverviewController.createPlaylistTooltip(item, playlistIcon);
        setGraphic(playlistIcon);

        setText(" " + item.toString());
      }
    }
  }

  @Override
  public void onKeyEvent(KeyEvent event) {
    super.onKeyEvent(event);
    if (event.isConsumed()) {
      return;
    }

    contextMenuController.handleKeyEvent(event);

    List<GameRepresentation> games = tableView.getSelectionModel().getSelectedItems().stream().map(g -> g.getBean()).collect(Collectors.toList());


    if (event.getCode() == KeyCode.K && event.isControlDown()) {
      onStop();
      event.consume();
      return;
    }
    if (event.getCode() == KeyCode.W && event.isControlDown()) {
      onVpsResetUpdates();
      event.consume();
      return;
    }
    else if (!games.isEmpty() && BulkActions.consume(games, event)) {
      //done
    }
  }

  /**
   * The first toolbar row, the TablesController appends the view actions (preferences, show details panel) to it.
   */
  public ObservableList<Node> getToolbarItems() {
    return toolbar.getItems();
  }

  /**
   * Emulator of the selection combo: emulators that are disabled in the frontend are muted and marked as disabled.
   */
  static class EmulatorCell extends ListCell<GameEmulatorRepresentation> {
    @Override
    protected void updateItem(GameEmulatorRepresentation item, boolean empty) {
      super.updateItem(item, empty);
      getStyleClass().remove("c-text-muted");
      if (empty || item == null) {
        setText(null);
        return;
      }
      boolean disabled = !item.isEnabled() && item.getId() != ALL_VPX_ID;
      setText(disabled ? Messages.get("tables.table_overview.emulator_disabled", item.getName()) : item.getName());
      if (disabled) {
        getStyleClass().add("c-text-muted");
      }
    }
  }
}
