package de.mephisto.vpin.ui.backglassmanager;

import de.mephisto.vpin.ui.tables.ResFileSupport;
import de.mephisto.vpin.ui.tables.panels.PlayButtonController;
import de.mephisto.vpin.ui.util.FrontendUtil;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.connectors.vps.VPS;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.*;
import de.mephisto.vpin.ui.backglassmanager.dialogs.BackglassManagerDialogs;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.TableOverviewController;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingColumn;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.util.ContextMenus;
import de.mephisto.vpin.ui.util.FilterPills;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.SystemUtil;
import de.mephisto.vpin.ui.util.WaitProgressModel;
import javafx.scene.layout.HBox;
import javafx.scene.Node;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.io.File;
import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

/**
 *
 */
public class BackglassManagerController extends BaseTableController<DirectB2S, DirectB2SModel>
    implements Initializable, StudioFXController, StudioEventListener {

  private final static Logger LOG = LoggerFactory.getLogger(BackglassManagerController.class);

  private static final String EMULATOR_SELECTION = "backglassesEmulatorSelection";
  public static Debouncer debouncer = new Debouncer();


  @FXML
  private HBox toolbar;

  @FXML
  private SplitMenuButton resBtn;

  @FXML
  private Button resDeleteBtn;

  @FXML
  private Button uploadBtn;

  @FXML
  private Button renameBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button dmdPositionBtn;

  @FXML
  private Button dataManagerBtn;

  @FXML
  private Button tableNavigateBtn;

  @FXML
  private Button launchBtn;

  @FXML
  private Button stopBtn;

  @FXML
  private SplitPane splitPane;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> statusColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> displayNameColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> gameNameColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> numberDirectB2SColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> tableColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> fullDmdColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> grillColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> scoreColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> resColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> frameColumn;

  @FXML
  TableColumn<DirectB2SModel, DirectB2SModel> emulatorColumn;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private Button emulatorBtn;

  //-------------

  @FXML
  private HBox statusPills;

  private enum StatusFilter {ALL, READY, ATTENTION, DISABLED}

  private StatusFilter statusFilter = StatusFilter.ALL;
  /** predicate of the filter panel, the pill counts are based on it */
  private java.util.function.Predicate<DirectB2SModel> panelPredicate = m -> true;
  private final Map<StatusFilter, ToggleButton> pills = new EnumMap<>(StatusFilter.class);

  //-------------

  @FXML
  private BackglassManagerSidebarController backglassManagerSideBarController; //fxml magic! Not unused

  /**
   * True once the full backglass list has been requested. models is never null, so it can't be used
   * to detect the first activation: table change events may add single items before the view was opened.
   */
  private boolean loaded = false;

  /** An emulator has been deleted while this view was not active */
  private boolean reloadRequired = false;

  // incremented for every check of the .res support, to ignore the answers of previous selections
  private int resCheckGeneration = 0;

  //-------------
  @FXML
  private void onEmulatorManager() {
    GameEmulatorRepresentation emu = emulatorCombo.getSelectionModel().getSelectedItem();
    if (emu != null && emu.getId() != TableOverviewController.ALL_VPX_ID) {
      NavigationController.navigateTo(NavigationItem.Emulators, new NavigationOptions(emulatorCombo.getSelectionModel().getSelectedItem()));
    }
  }

  @FXML
  private void onTableMouseClicked(MouseEvent mouseEvent) {
    if (mouseEvent.getButton().equals(MouseButton.PRIMARY)) {
      if (mouseEvent.getClickCount() == 2) {
        onDMDPosition();
      }
    }
  }

  @FXML
  private void onDMDPosition() {
    GameRepresentation game = getGameFromSelection();
    if (game != null) {
      GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
      if (emulator.isVpxEmulator()) {
        LOG.info("open DMD Position dialog for game " + game.getId());
        TableDialogs.openDMDPositionDialog(game, this);
      }
    }
  }

  @FXML
  private void onUpload(ActionEvent e) {
    GameRepresentation game = getGameFromSelection();
    if (game != null) {
      // the upload adds a version, so the backglass has to be fetched again
      TableDialogs.openDirectb2sUploads(game, null, () -> tableChanged(game.getId(), null, null));
    }
  }

  @FXML
  public void onOpenTable(ActionEvent e) {
    GameRepresentation game = getGameFromSelection();
    if (game != null) {
      NavigationController.navigateTo(NavigationItem.Tables, new NavigationOptions(game.getId()));
    }
  }

  @FXML
  public void onBackglassReload(ActionEvent e) {
    DirectB2SModel selectedModel = getSelectedModel();
    if (selectedModel == null) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().reloadDirectB2S(selectedModel.getEmulatorId(), selectedModel.getFileName()))
        .thenAcceptLater(versions -> {
          if (versions != null) {
            selectedModel.setBean(versions);
            reloadSelection();
          }
          else {
            // the files are gone
            delete(selectedModel);
          }
        })
        .onErrorLater(ex -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage()));
  }

  @FXML
  private void onLaunch() {
    backglassManagerSideBarController.onGameLaunch();
  }

  @FXML
  private void onStop() {
    Dialogs.killFrontend();
  }

  @FXML
  private void onResEdit(ActionEvent e) {
    DirectB2S selection = getSelection();
    if (selection != null) {
      BackglassManagerDialogs.openResGenerator(selection.getEmulatorId(), selection.getFileName());
    }
  }

  @FXML
  private void onResBulkEdit(ActionEvent e) {
    GameEmulatorRepresentation emulator = emulatorCombo.getValue();
    if (emulator != null && emulator.getId() != TableOverviewController.ALL_VPX_ID && BackglassManagerDialogs.openResBulkEdit(emulator.getId())) {
      reloadSelection();
    }
  }

  /**
   * Only offered for VPX 10.9, where the .res file is usually a leftover of an older version.
   */
  @FXML
  private void onResDelete(ActionEvent e) {
    GameRepresentation game = getGameFromSelection();
    if (game == null || game.getResPath() == null) {
      return;
    }
    // the B2S server still reads the file if the plugin is disabled
    ResFileSupport.checkIgnored(game, ignored -> {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_res_for_table", game.getGameDisplayName()),
          game.getResPath(), Messages.get(ignored ? "backglass.res_delete.unused" : "backglass.res_delete.used"), Messages.get("backglass.directb2s_admin.res_delete"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
      JFXFuture.supplyAsync(() -> {
        client.getResService().delete(game.getId());
        GameRepresentation updated = client.getGameService().getGame(game.getId());
        return updated == null || updated.getResPath() == null;
      }).thenAcceptLater(deleted -> {
        // reloads the backglass too
        EventManager.getInstance().notifyTableChange(game.getId(), null);
        if (!deleted) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("backglass.res_delete.failed"));
        }
      }).onErrorLater(ex -> {
        LOG.error("Failed to delete the .res file of \"{}\": {}", game.getGameDisplayName(), ex.getMessage());
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage());
      });
    });
  }

  @FXML
  protected void onTableDataManager(ActionEvent e) {
    GameRepresentation game = getGameFromSelection();
    if (game != null) {
      TableDialogs.openTableDataDialog(tablesController.getTableOverviewController(), game);
    }
  }

  @FXML
  protected void onRename(ActionEvent e) {
    DirectB2SModel selection = getSelectedModel();
    if (selection != null) {
      //Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
      String newName = WidgetFactory.showInputDialog(Studio.stage, Messages.get("dialog.rename_backglass"), Messages.get("msg.enter_new_name_for_backglass_file", selection.getFileName()), Messages.get("dialog.rename_backglass_versions_hint"), null, selection.getName());
      if (newName != null) {
        if (!FileUtils.isValidFilename(newName)) {
          WidgetFactory.showAlert(stage, Messages.get("dialog.invalid_filename"), Messages.get("dialog.the_specified_file_name_contains_invalid_characters"));
          return;
        }

        String targetName = BackglassFileType.isBackglassFile(newName) ? newName : newName + "." + FilenameUtils.getExtension(selection.getFileName());
        int formerGameId = selection.getGameId();
        JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().renameBackglass(selection.getEmulatorId(), selection.getFileName(), targetName))
            .thenAcceptLater(b2s -> {
              if (b2s != null) {
                selection.setBean(b2s);
                reloadSelection();
                applyFilter();
              }
              // then notify changes, the backglass may have moved from a table to another
              if (formerGameId > 0) {
                EventManager.getInstance().notifyTableChange(formerGameId, null);
              }
              if (b2s != null && b2s.getGameId() > 0 && b2s.getGameId() != formerGameId) {
                EventManager.getInstance().notifyTableChange(b2s.getGameId(), null);
              }
            })
            .onErrorLater(ex -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_rename_backglass", ex.getMessage())));
      }
    }
  }

  /**
   * Deletes the version of the selected backglass that is shown in the sidebar
   */
  @FXML
  private void onDelete(ActionEvent e) {
    backglassManagerSideBarController.onBackglassDelete(e);
  }

  public void onOpen() {
    DirectB2S selectedItem = getSelection();
    if (selectedItem != null) {
      GameEmulatorRepresentation emulatorRepresentation = client.getEmulatorService().getGameEmulator(selectedItem.getEmulatorId());
      // Zen backglasses are stored in the DOFLinx folder, not next to the tables
      if (emulatorRepresentation == null || emulatorRepresentation.isFxEmulator() || emulatorRepresentation.getGamesDirectory() == null) {
        return;
      }
      File folder = new File(emulatorRepresentation.getGamesDirectory());
      File file = new File(folder, selectedItem.getFileName());
      if (file.exists()) {
        SystemUtil.openFile(file);
      }
      else {
        SystemUtil.openFolder(file.getParentFile());
      }
    }
  }

  public void onVpsOpen() {
    GameRepresentation game = getGameFromSelection();
    if (game != null) {
      VpsTable tableById = client.getVpsService().getTableById(game.getExtTableId());
      if (tableById != null) {
        Studio.browse(VPS.getVpsTableUrl(tableById.getId()));
      }
    }
  }

  @FXML
  private void onReload() {
    ProgressDialog.createProgressDialog(new WaitProgressModel<>(Messages.get("dialog.invalidate_cache"),
        Messages.get("dialog.invalidating_backglasses_cache"), () -> {
      client.getBackglassServiceClient().clearCache();
    }));
    doReload();
  }

  public void doReload() {
    loaded = true;
    startReload(Messages.get("backglass.directb2s_admin.loading_backglasses"));

    refreshPlaylists();
    refreshEmulators();

    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().getBackglasses()).thenAcceptLater(data -> {
      DirectB2S selection = getSelection();
      setItems(data.stream().filter(d -> isEmulatorSelected(d.getEmulatorId())).collect(Collectors.toList()));
      // the new items have no selection, unless another backglass has been requested meanwhile
      if (selection != null && getSelectedModel() == null) {
        DirectB2SModel model = getModel(selection);
        if (model != null && tableView.getItems().contains(model)) {
          setSelection(model, true);
        }
      }
      endReload();
      // load the details of all backglasses, the status summary needs their validation state
      models.forEach(DirectB2SModel::isLoaded);
    }).onErrorLater(ex -> {
      LOG.error("Failed to load the backglasses: {}", ex.getMessage());
      endReload();
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage());
    });
  }

  /**
   * @return true if the backglasses of the emulator are shown for the current selection of the emulator combo box
   */
  private boolean isEmulatorSelected(int emulatorId) {
    GameEmulatorRepresentation emulator = emulatorCombo.getValue();
    if (emulator == null) {
      return true;
    }
    if (emulator.getId() == TableOverviewController.ALL_VPX_ID) {
      return emulatorCombo.getItems().stream()
          .anyMatch(e -> e.getId() == emulatorId && e.isVpxEmulator() && e.getId() != TableOverviewController.ALL_VPX_ID);
    }
    return emulator.getId() == emulatorId;
  }

  public JFXFuture<Void> refreshEmulators() {
    GameEmulatorRepresentation selected = this.emulatorCombo.getValue();
    this.emulatorCombo.setDisable(true);
    return JFXFuture.supplyAsync(() -> {
      return getEmulatorList();
    }).thenAcceptLater(emulators -> {
      emulatorCombo.setItems(FXCollections.observableList(emulators));

      Optional<GameEmulatorRepresentation> previous = selected != null ? emulators.stream().filter(e -> e.getId() == selected.getId()).findFirst() : Optional.empty();
      emulatorCombo.setValue(previous.orElseGet(() -> TableOverviewController.getInitialEmulatorSelection(emulators, EMULATOR_SELECTION)));
      this.emulatorCombo.setDisable(false);
    }).onErrorLater(ex -> {
      LOG.error("Failed to load the emulators: {}", ex.getMessage());
      this.emulatorCombo.setDisable(false);
    });
  }

  private List<GameEmulatorRepresentation> getEmulatorList() {
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    List<GameEmulatorRepresentation> emulators = client.getEmulatorService().getFilteredEmulatorsWithAllVpx(uiSettings);
    return emulators.stream().filter(e -> e.isVpxEmulator() || e.isFpEmulator() || e.isFxEmulator()).collect(Collectors.toList());
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize(Messages.get("dialog.noun_backglass"), Messages.get("dialog.noun_backglasses"), new BackglassManagerColumnSorter(this));

    tableView.setPlaceholder(new Label(Messages.get("backglass.directb2s_admin.no_backglasses_found")));

    resBtn.managedProperty().bindBidirectional(resBtn.visibleProperty());
    resDeleteBtn.managedProperty().bindBidirectional(resDeleteBtn.visibleProperty());

    // reference the controllers
    backglassManagerSideBarController.setBackglassManagerController(this);
    backglassManagerSideBarController.setRootController(tablesController);

    resBtn.setVisible(Features.RES_EDITOR);
    resDeleteBtn.setVisible(false);
    setMatchingTableActionsDisabled(true);
    FrontendUtil.replaceName(stopBtn.getTooltip(), client.getFrontendService().getFrontendCached());
    PlayButtonController.attachStopButton(stopBtn);
    EventManager.getInstance().addListener(this);

    this.clearBtn.setVisible(false);

    bindTable();
    initStatusPills();

    super.loadFilterPanel("scene-directb2s-admin-filter.fxml");

    super.loadPlaylistCombo();

    // Install the handler for backglass selection
    this.tableView.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> {
      refreshView(newValue);
    });

    JFXFuture.supplyAsync(() -> {
      return getEmulatorList();
    }).thenAcceptLater(emulators -> {
      emulatorCombo.setItems(FXCollections.observableList(emulators));
      // preselect before registering the listener, otherwise the backglasses are reloaded on startup
      // instead of lazily when the backglass view is activated
      emulatorCombo.setValue(TableOverviewController.getInitialEmulatorSelection(emulators, EMULATOR_SELECTION));
      emulatorCombo.valueProperty().addListener(new ChangeListener<GameEmulatorRepresentation>() {
        @Override
        public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
          if (emulatorCombo.isDisabled()) {
            return;
          }
          TableOverviewController.saveEmulatorSelection(EMULATOR_SELECTION, newValue);
          refreshResButton(getSelectedModel());
          doReload();
        }
      });
    });

    // add the overlay for drag and drop
    new BackglassManagerDragDropHandler(this, tableView, tableStack);

    // context menu of the backglass rows, rebuilt on every request (the enabled states follow the selection).
    // A ContextMenu without items is never shown, so it is filled in a filter before the row opens it.
    ContextMenu contextMenu = new ContextMenu();
    tableView.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, e -> refreshContextMenu(contextMenu));
    tableView.setRowFactory(tv -> {
      TableRow<DirectB2SModel> row = new TableRow<>();
      row.emptyProperty().addListener((obs, wasEmpty, isNowEmpty) -> row.setContextMenu(isNowEmpty ? null : contextMenu));
      return row;
    });
  }

  /**
   * The actions of the toolbar and the sidebar for the selected backglass, with the same enabled states.
   */
  private void refreshContextMenu(ContextMenu menu) {
    menu.getItems().clear();
    DirectB2SModel model = getSelectedModel();
    if (model == null) {
      return;
    }
    BackglassManagerSidebarController sidebar = backglassManagerSideBarController;
    // states that only depend on the selection are computed here, the sidebar loads its data asynchronously
    boolean hasGame = model.getGameId() > 0;
    GameEmulatorRepresentation b2sEmulator = client.getEmulatorService().getGameEmulator(model.getEmulatorId());

    menu.getItems().add(ContextMenus.caption(model.getName()));

    // --- backglass file
    MenuItem uploadItem = ContextMenus.item(Messages.get("backglass.context_menu.upload"), "mdi2u-upload", () -> onUpload(null));
    uploadItem.setDisable(!hasGame);
    MenuItem renameItem = ContextMenus.item(Messages.get("backglass.context_menu.rename"), "mdi2s-square-edit-outline", () -> onRename(null));
    MenuItem activationItem = null;
    if (sidebar.isActivationAvailable()) {
      boolean active = sidebar.isActiveVersion();
      activationItem = ContextMenus.item(Messages.get(active ? "backglass.context_menu.deactivate" : "backglass.context_menu.activate"),
          active ? "mdi2c-checkbox-blank-off-outline" : "mdi2c-checkbox-marked-outline", sidebar::toggleActivation);
    }
    MenuItem reloadItem = ContextMenus.item(Messages.get("backglass.context_menu.reload"), "mdi2r-reload", () -> onBackglassReload(null));
    MenuItem openItem = null;
    if (client.getSystemService().isLocal()) {
      openItem = ContextMenus.item(Messages.get("backglass.context_menu.open_file"), "mdi2f-folder-open", this::onOpen);
      openItem.setDisable(!sidebar.isFileOpenAvailable());
    }
    ContextMenus.section(menu, uploadItem, renameItem, activationItem, reloadItem, openItem);

    // --- images and DMD
    boolean media = Features.MEDIA_ENABLED;
    MenuItem bgExport = ContextMenus.item(Messages.get("backglass.context_menu.export_image"), "mdi2d-download", sidebar::onBackglassDownload);
    bgExport.setDisable(!sidebar.isBackglassImageAvailable());
    MenuItem bgMedia = null;
    MenuItem bgBulk = null;
    if (media) {
      bgMedia = ContextMenus.item(Messages.get("backglass.context_menu.use_as_media"), "mdi2i-image-plus", sidebar::onBackglassUseAsMedia);
      bgMedia.setDisable(!sidebar.isBackglassImageAvailable() || !sidebar.isGameAvailable());
      bgBulk = ContextMenus.item(Messages.get("backglass.context_menu.bulk_import"), "mdi2i-image-multiple", sidebar::onBackglassBulkImport);
    }
    Menu backgroundMenu = ContextMenus.menu(Messages.get("backglass.context_menu.backglass_image"), "mdi2i-image-outline",
        bgExport, bgMedia, new SeparatorMenuItem(), bgBulk);

    MenuItem dmdUpload = ContextMenus.item(Messages.get("backglass.context_menu.upload_image"), "mdi2u-upload", sidebar::onDMDUpload);
    dmdUpload.setDisable(!sidebar.isDmdUploadAvailable());
    MenuItem dmdExport = ContextMenus.item(Messages.get("backglass.context_menu.export_image"), "mdi2d-download", sidebar::onDMDDownload);
    dmdExport.setDisable(!sidebar.isDmdImageAvailable());
    MenuItem dmdFromAsset = null;
    MenuItem dmdMedia = null;
    MenuItem dmdBulk = null;
    if (media) {
      dmdFromAsset = ContextMenus.item(Messages.get("backglass.use_scoreview_asset"), "mdi2i-image-move", sidebar::onUseScoreViewAsset);
      dmdFromAsset.setDisable(!sidebar.isScoreViewAssetAvailable());
      dmdMedia = ContextMenus.item(Messages.get("backglass.context_menu.use_as_media"), "mdi2i-image-plus", sidebar::onDMDUseAsMedia);
      dmdMedia.setDisable(!sidebar.isDmdImageAvailable() || !sidebar.isGameAvailable());
      dmdBulk = ContextMenus.item(Messages.get("backglass.context_menu.bulk_import"), "mdi2i-image-multiple", sidebar::onDMDBulkImport);
    }
    MenuItem dmdDelete = ContextMenus.danger(Messages.get("backglass.context_menu.delete_image"), "mdi2d-delete-outline", null, sidebar::onDMDDelete);
    dmdDelete.setDisable(!sidebar.isDmdImageAvailable());
    Menu dmdMenu = ContextMenus.menu(Messages.get("backglass.context_menu.dmd_image"), "mdi2m-monitor-dashboard",
        dmdUpload, dmdFromAsset, dmdExport, dmdMedia, new SeparatorMenuItem(), dmdBulk, new SeparatorMenuItem(), dmdDelete);

    MenuItem dmdPositionItem = ContextMenus.item(Messages.get("backglass.context_menu.dmd_position"), "mdi2t-target-variant", this::onDMDPosition);
    dmdPositionItem.setDisable(!hasGame || b2sEmulator == null || !b2sEmulator.isVpxEmulator());

    Menu resMenu = null;
    if (resBtn.isVisible()) {
      MenuItem resEdit = ContextMenus.item(Messages.get("backglass.context_menu.res_editor"), "mdi2i-image-edit-outline", () -> onResEdit(null));
      resEdit.setDisable(b2sEmulator != null && b2sEmulator.isFxEmulator());
      GameEmulatorRepresentation emulator = emulatorCombo.getValue();
      MenuItem resBulk = ContextMenus.item(Messages.get("backglass.directb2s_admin.res_bulk_edit"), "mdi2m-monitor-screenshot", () -> onResBulkEdit(null));
      resBulk.setDisable(emulator == null || emulator.getId() == TableOverviewController.ALL_VPX_ID);
      resMenu = ContextMenus.menu(Messages.get("backglass.directb2s_admin.res_editor"), "mdi2i-image-edit-outline", resEdit, resBulk);
    }
    MenuItem resDeleteItem = null;
    if (isResDeleteAvailable(b2sEmulator)) {
      resDeleteItem = ContextMenus.danger(Messages.get("backglass.context_menu.res_delete"), "mdi2d-delete-outline", null, () -> onResDelete(null));
      resDeleteItem.setDisable(!hasGame || !isTableResFile(model.getResPath()));
    }
    ContextMenus.section(menu, backgroundMenu, dmdMenu, dmdPositionItem, resMenu, resDeleteItem);

    // --- matching table
    MenuItem launchItem = ContextMenus.primary(Messages.get("tables.context_menu.launch"), "mdi2p-play", null, sidebar::onGameLaunch);
    launchItem.setDisable(!sidebar.isGameAvailable());
    MenuItem tableItem = ContextMenus.item(Messages.get("backglass.context_menu.show_table"), "mdi2t-table-edit", () -> onOpenTable(null));
    tableItem.setDisable(!hasGame);
    MenuItem dataItem = ContextMenus.item(Messages.get("tables.context_menu.edit_table_data"), "mdi2l-lead-pencil", () -> onTableDataManager(null));
    dataItem.setDisable(!hasGame);
    MenuItem vpsItem = ContextMenus.item(Messages.get("tables.context_menu.open_vps_entry"), "mdi2o-open-in-new", this::onVpsOpen);
    vpsItem.setDisable(!sidebar.isVpsAvailable());
    ContextMenus.section(menu, launchItem, tableItem, dataItem, vpsItem);

    // --- delete
    MenuItem deleteItem = ContextMenus.danger(Messages.get("backglass.context_menu.delete"), "mdi2d-delete-outline", null, () -> sidebar.onBackglassDelete(null));
    ContextMenus.section(menu, deleteItem);
  }

  @Override
  public void onViewDeactivated() {
    double position = splitPane.getDividers().getFirst().getPosition();
    LocalUISettings.saveProperty("backglassesDivider", String.valueOf(position));
  }

  @Override
  public void onViewActivated(NavigationOptions options) {
    NavigationController.setBreadCrumb(List.of(Messages.get("tables.tables.backglasses")));

    // first time activation
    if (!loaded) {
      doReload();

      if (this.tableView.getItems().isEmpty()) {
        clearSelection();
      }
      else {
        this.tableView.getSelectionModel().select(0);
      }
      refreshView(null);
    }
    if (reloadRequired) {
      reloadAfterEmulatorDeletion();
    }
    else {
      reloadSelection();
    }

    String backglassesDivider = LocalUISettings.getString("backglassesDivider");
    if (!StringUtils.isEmpty(backglassesDivider)) {
      splitPane.getDividers().getFirst().setPosition(Double.parseDouble(backglassesDivider));
    }
  }

  /**
   * The backglasses are filtered by the selected emulator, so the deleted one must be deselected first.
   */
  private void reloadAfterEmulatorDeletion() {
    reloadRequired = false;
    refreshEmulators().thenLater(this::doReload);
  }

  private void bindTable() {
    BaseLoadingColumn.configureLoadingColumn(statusColumn, "", (value, model) -> {
      int validationCode = model.getValidationCode();
      if (validationCode > 0) {
        Label icon = new Label();
        icon.setTooltip(new Tooltip(Messages.get("dialog.backglass_file_configuration_issues", model.getName())));
        icon.setGraphic(WidgetFactory.createExclamationIcon(getIconColor(value)));
        return icon;
      }
      else if (validationCode == 0) {
        return WidgetFactory.createCheckIcon(getIconColor(value));
      }
      else {
        return null;
      }
    });

    BaseLoadingColumn.configureColumn(displayNameColumn, (value, model) -> {
      Label label = new Label(model.getName());
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      // the file icon shows the backglass type (.directb2s or .B2SPro)
      FontIcon typeIcon = WidgetFactory.createIcon(BackglassManagerControllerUtils.getBackglassIconLiteral(value.getFileName(), 1), getIconColor(value));
      typeIcon.setIconSize(18);
      label.setGraphic(typeIcon);

      // tooltip: backglass type + file, matching table file + display name (once known)
      String gameDisplayName = model.getGameDisplayName();
      String tooltip = BackglassManagerControllerUtils.getBackglassTypeLabel(value.getFileName())
          + "\n" + Messages.get("dialog.b2s_backglass_file_tooltip", value.getFileName());
      if (gameDisplayName != null) {
        String gameFileName = model.getGameFileName();
        if (gameFileName != null) {
          tooltip += "\n" + Messages.get("dialog.b2s_table_file_tooltip", gameFileName);
        }
        tooltip += "\n" + Messages.get("dialog.b2s_matching_table_tooltip", gameDisplayName);
      }
      else if (model.loaded) {
        tooltip += "\n" + Messages.get("dialog.b2s_no_matching_table_tooltip");
      }
      label.setTooltip(new Tooltip(tooltip));
      return label;
    }, this, true);

    // display name of the matching table, empty without a match (resolved when the row is loaded)
    BaseLoadingColumn.configureColumn(gameNameColumn, (value, model) -> {
      String gameDisplayName = model.getGameDisplayName();
      Label label = new Label(gameDisplayName != null ? gameDisplayName : "");
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      if (gameDisplayName != null) {
        String gameFileName = model.getGameFileName();
        label.setTooltip(new Tooltip(gameFileName != null ? gameDisplayName + "\n" + Messages.get("dialog.b2s_table_file_tooltip", gameFileName) : gameDisplayName));
      }
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(tableColumn, (value, model) -> {
      if (model.getGameId() > 0) {
        FontIcon checkIcon = WidgetFactory.createCheckIcon(getIconColor(value));
        if (value.isEnabled()) {
          ThemeColors.setIconColor(checkIcon, ThemeColors.WHITE);
        }
        return checkIcon;
      }
      return new Label("");
    }, this, true);

    BaseLoadingColumn.configureColumn(numberDirectB2SColumn, (value, model) -> {
      int nbVersions = value.getVersions().size();
      if (nbVersions > 1) {
        String iconname = BackglassManagerControllerUtils.getBackglassIconLiteral(value.getFileName(), nbVersions);
        return WidgetFactory.createIcon(iconname, value.isEnabled() ? null : ThemeColors.ICON_DISABLED);
      }
      else {
        return new Label("");
      }
    }, this, true);

    BaseLoadingColumn.configureLoadingColumn(fullDmdColumn, cell -> new LoadingCheckTableCell() {
      @Override
      protected String getLoading(DirectB2SModel model) {
        return "loading...";
      }

      @Override
      protected CheckStyle isChecked(DirectB2SModel model) {
        return !model.hasDmd() ? CheckStyle.NONE :
            model.isFullDmd() ? CheckStyle.CHECKED :
                model.hasWrongFullDMDRatioError() ? CheckStyle.ERROR : CheckStyle.WARNING;
      }

      @Override
      protected String getTooltip(DirectB2SModel model) {
        return Messages.get(model.isFullDmd() ? "dialog.b2s_full_dmd_tooltip" : "dialog.b2s_dmd_not_full_tooltip", String.valueOf(model.getDmdWidth()), String.valueOf(model.getDmdHeight()));
      }
    });

    BaseLoadingColumn.configureLoadingColumn(grillColumn, cell -> new LoadingCheckTableCell() {
      @Override
      protected CheckStyle isChecked(DirectB2SModel model) {
        return model.getGrillHeight() > 0 ? CheckStyle.CHECKED : null;
      }

      @Override
      protected String getTooltip(DirectB2SModel model) {
        return Messages.get("dialog.b2s_grill_height_set", String.valueOf(model.getGrillHeight()));
      }
    });

    BaseLoadingColumn.configureLoadingColumn(scoreColumn, cell -> new LoadingCheckTableCell() {
      @Override
      protected CheckStyle isChecked(DirectB2SModel model) {
        return model.getNbScores() > 0 ? CheckStyle.CHECKED : null;
      }

      @Override
      protected String getTooltip(DirectB2SModel model) {
        return model.getNbScores() > 0 ? Messages.get("dialog.b2s_contains_scores", model.getNbScores()) : "";
      }
    });

    BaseLoadingColumn.configureLoadingColumn(resColumn, cell -> new LoadingCheckTableCell() {
      @Override
      protected CheckStyle isChecked(DirectB2SModel model) {
        return model.getResPath() != null ? CheckStyle.CHECKED : null;
      }

      @Override
      protected String getTooltip(DirectB2SModel model) {
        return model.getResPath() != null ? Messages.get("dialog.b2s_uses_res_file", model.getResPath()) : "";
      }
    });
    resColumn.setVisible(Features.RES_EDITOR);

    BaseLoadingColumn.configureLoadingColumn(frameColumn, cell -> new LoadingCheckTableCell() {
      @Override
      protected CheckStyle isChecked(DirectB2SModel model) {
        return model.getFramePath() != null ? CheckStyle.CHECKED : null;
      }

      @Override
      protected String getTooltip(DirectB2SModel model) {
        return model.getFramePath() != null ? Messages.get("dialog.b2s_uses_frame", model.getFramePath()) : "";
      }
    });
    frameColumn.setVisible(Features.RES_EDITOR);


    BaseLoadingColumn.configureColumn(emulatorColumn, (value, model) -> {
      GameEmulatorRepresentation gameEmulator = client.getEmulatorService().getGameEmulator(model.getEmulatorId());
      Label label = new Label(gameEmulator.getName());
      label.getStyleClass().add("sm-text");
      label.setStyle(getLabelCss(value));
      return label;
    }, this, true);
  }

  @Override
  protected void refreshView(@Nullable DirectB2SModel model) {
    if (model != null) {
      NavigationController.setBreadCrumb(Arrays.asList(Messages.get("tables.tables.backglasses"), model.getName()));
    }
    else {
      NavigationController.setBreadCrumb(List.of(Messages.get("tables.tables.backglasses")));
    }

    refreshResButton(model);
    this.resDeleteBtn.setDisable(true);
    this.dmdPositionBtn.setDisable(true);
    this.uploadBtn.setDisable(true);
    // these only need the backglass file
    this.renameBtn.setDisable(model == null);
    this.deleteBtn.setDisable(model == null);
    // only enabled for backglasses with a matching table
    setMatchingTableActionsDisabled(true);

    // load the sidebar
    backglassManagerSideBarController.setData(model != null ? model.getBean() : null);
    backglassManagerSideBarController.setValidation(model != null ? model.getValidationCode() : -1, model);

    // empty game sidebar section while loading game
    backglassManagerSideBarController.resetGame();

    if (model != null) {
      JFXFuture.supplyAsync(() -> {
        if (model.getGameId() == -1) {
          return null;
        }
        return client.getGameService().getGame(model.getGameId());
      }).thenAcceptLater(game -> {
        // Ignore old answer when a new backglass has been selected
        if (game == null || model != getSelectedModel() || model.getGameId() != game.getId()) {
          return;
        }

        GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
        dmdPositionBtn.setDisable(!emulator.isVpxEmulator());
        resBtn.setDisable(emulator.isFxEmulator());
        resDeleteBtn.setDisable(game.getResPath() == null);
        uploadBtn.setDisable(false);

        // Pass Game to sidebar so that it also updates the Game section
        backglassManagerSideBarController.setGame(game, model.isGameAvailable());
        setMatchingTableActionsDisabled(false);
      }).onErrorLater(ex -> LOG.error("Failed to load the table of {}: {}", model.getName(), ex.getMessage()));
    }
  }

  /**
   * Uses the emulator of the selected backglass, or the emulator filter if nothing is selected.
   */
  private void refreshResButton(@Nullable DirectB2SModel model) {
    GameEmulatorRepresentation emulator = model != null
        ? client.getEmulatorService().getGameEmulator(model.getEmulatorId())
        : emulatorCombo.getValue();
    resDeleteBtn.setVisible(isResDeleteAvailable(emulator));

    int generation = ++resCheckGeneration;
    if (!Features.RES_EDITOR || emulator == null || !emulator.isVpx109Emulator()) {
      resBtn.setVisible(Features.RES_EDITOR);
      return;
    }

    // The backglass plugins of VPX 10.9 do not read .res files, but the B2S server does, which shows the backglass if they
    // are disabled in the VPinballX.ini or in the table ini. The button keeps its state until the server has answered.
    int emulatorId = emulator.getId();
    String fileName = model != null ? model.getFileName() : null;
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().isScreenResIgnored(emulatorId, fileName))
        .thenAcceptLater(ignored -> {
          if (generation == resCheckGeneration) {
            resBtn.setVisible(!ignored);
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to check if the .res file of \"{}\" is used: {}", fileName, e.getMessage());
          if (generation == resCheckGeneration) {
            resBtn.setVisible(false);
          }
        });
  }

  /**
   * Only for VPX 10.9, to delete the files that are left over from an older version.
   */
  private static boolean isResDeleteAvailable(@Nullable GameEmulatorRepresentation emulator) {
    return emulator != null && emulator.isVpx109Emulator();
  }

  /**
   * The screen res file of a backglass may also be a ScreenRes.txt in a sub folder, which is not deleted.
   */
  private static boolean isTableResFile(@Nullable String path) {
    return path != null && Strings.CI.endsWith(path, ".res");
  }

  private void setMatchingTableActionsDisabled(boolean disabled) {
    dataManagerBtn.setDisable(disabled);
    tableNavigateBtn.setDisable(disabled);
    launchBtn.setDisable(disabled);
    stopBtn.setDisable(disabled);
  }

  public void selectGame(@Nullable GameRepresentation game) {
    // select the backglass linked to the game
    if (game != null) {
      // at calling time, the list may not have been populated so register a listener in that case
      if (models != null && !models.isEmpty()) {
        selectBackglassOfGame(game);
      }
      else {
        ChangeListener<ObservableList<DirectB2SModel>> listener = new ChangeListener<>() {
          @Override
          public void changed(ObservableValue<? extends ObservableList<DirectB2SModel>> observable,
                              ObservableList<DirectB2SModel> oldValue, ObservableList<DirectB2SModel> newValue) {
            selectBackglassOfGame(game);
            tableView.itemsProperty().removeListener(this);
          }
        };
        this.tableView.itemsProperty().addListener(listener);
      }
    }
  }

  private void selectBackglassOfGame(GameRepresentation game) {
    Optional<DirectB2SModel> byGame = models.stream().filter(m -> m.getGameId() == game.getId()).findFirst();
    // fallback for backglasses without game link: the exact base name of the table
    String gameBaseName = FilenameUtils.getBaseName(game.getGameFileName());
    Optional<DirectB2SModel> match = byGame.isPresent() ? byGame :
        models.stream().filter(m -> m.getEmulatorId() == game.getEmulatorId() && Strings.CI.equals(m.getName(), gameBaseName)).findFirst();
    match.ifPresent(backglass -> {
      tableView.scrollTo(backglass);
      tableView.getSelectionModel().select(backglass);
    });
  }

  //------------------------------------------------
  // Implementation of StudioEventListener

  @Override
  public void preferencesChanged(PreferenceType preferenceType) {
    if (preferenceType.equals(PreferenceType.serverSettings)) {
      Platform.runLater(() -> {
        this.doReload();
      });
    }
  }

  //------------------------------------------------
  // Implementation of StudioEventListener

  @Override
  public void emulatorDeleted(int emulatorId) {
    if (filterController instanceof BackglassManagerFilterController backglassFilterController) {
      backglassFilterController.removeEmulator(emulatorId);
    }
    if (NavigationController.getActiveNavigation() == NavigationItem.Backglasses) {
      reloadAfterEmulatorDeletion();
    }
    else {
      // reloaded with the next activation, the first activation loads everything anyway
      reloadRequired = loaded;
    }
  }

  @Override
  public void tableChanged(int id, String rom, String gameName) {
    // tab should have been initialized to support reload
    if (id > 0 && loaded) {
      // When a game is updated or added, the associated backglass in table + view should be updated
      // If it is a new game, this backglass sis discovered and added into the table as a new row
      JFXFuture.supplyAsync(() -> {
            // fetch the game first: this refreshes the client game cache, so the model reload below
            // picks up a renamed table display name (DirectB2SModel#load reads the cache)
            client.getGameService().getGame(id);
            return client.getBackglassServiceClient().getDirectB2S(id);
          })
          .thenAcceptLater(b2s -> {
            if (b2s != null) {
              updateItem(b2s.getEmulatorId(), b2s.getFileName(), b2s);
            }
            else {
              // detection of deletion for a table
              Optional<DirectB2SModel> model = models.stream().filter(m -> m.getGameId() == id).findFirst();
              if (model.isPresent()) {
                models.remove(model.get());
              }
            }
          });
    }
  }

  @Override
  public void tableUploaded(UploadDescriptor uploadDescriptor) {
    // a table upload (e.g. an archive from the Tables screen) may install a new backglass that is not
    // announced by a table change event, so add/refresh its row the same way (fired from a worker thread)
    if (uploadDescriptor != null && uploadDescriptor.getGameId() > 0) {
      Platform.runLater(() -> tableChanged(uploadDescriptor.getGameId(), null, null));
    }
  }

  @Override
  public void backglassChanged(int emulatorId, String b2sFileName) {
    if (!loaded || b2sFileName == null) {
      return;
    }
    // the cached bean is outdated (versions, enabled state), so fetch the backglass again;
    // the server resolves the backglass from any of its version file names
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().reloadDirectB2S(emulatorId, b2sFileName))
        .thenAcceptLater(b2s -> updateItem(emulatorId, b2sFileName, b2s));
  }

  /**
   * Replaces the row of a backglass with its current server state, removes it when the backglass is gone.
   * Rows are matched by base name: setting a version of the other type (.directb2s / .B2SPro) as default changes
   * the file name of the backglass, and the given file name may be the one of a version.
   */
  private void updateItem(int emulatorId, String b2sFileName, @Nullable DirectB2S b2s) {
    if (models == null) {
      return;
    }
    String baseName = FileUtils.baseUniqueFile(b2sFileName);
    models.removeIf(m -> m.getEmulatorId() == emulatorId
        && Strings.CI.equals(FileUtils.baseUniqueFile(m.getFileName()), baseName)
        && (b2s == null || !m.sameBean(b2s)));
    if (b2s != null && (getModel(b2s) != null || isEmulatorSelected(b2s.getEmulatorId()))) {
      reloadItem(b2s);
    }
    applyFilter();
  }

  //------------------------------------------------

  private String getIconColor(DirectB2S value) {
    return value.isEnabled() ? null : ThemeColors.ICON_DISABLED;
  }

  private String getLabelCss(DirectB2S value) {
    return value.isEnabled() ? "" : WidgetFactory.DISABLED_TEXT_STYLE;
  }

  public void delete(DirectB2SModel selection) {
    // remove from the list if successfully deleted
    models.remove(selection);
    applyFilter();
    // then notify changes
    if (selection.getGameId() > 0) {
      EventManager.getInstance().notifyTableChange(selection.getGameId(), null);
    }
  }

  @Override
  protected DirectB2SModel toModel(DirectB2S b2s) {
    DirectB2SModel model = new DirectB2SModel(b2s);
    // the status summary depends on the lazily loaded validation state
    model.addListener(o -> debouncer.debounce("statusSummary", () -> {
      if (statusFilter != StatusFilter.ALL) {
        applyFilter();
      }
      else {
        applyStatusSummary();
      }
    }, 200, true));
    return model;
  }

  @Override
  protected void applyTableCount() {
    super.applyTableCount();
    applyStatusSummary();
  }

  private void initStatusPills() {
    ToggleGroup group = new ToggleGroup();
    pills.put(StatusFilter.ALL, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_all"), null, 0));
    pills.put(StatusFilter.READY, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_ready"), ThemeColors.OK, 0));
    pills.put(StatusFilter.ATTENTION, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_attention"), ThemeColors.ERROR, 0));
    pills.put(StatusFilter.DISABLED, FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_disabled"), ThemeColors.DISABLED, 0));
    pills.forEach((status, pill) -> pill.setOnAction(e -> {
      statusFilter = status;
      applyFilter();
    }));
    pills.get(StatusFilter.ALL).setSelected(true);
    statusPills.getChildren().setAll(pills.values());
  }

  @Override
  protected java.util.function.Predicate<DirectB2SModel> buildPredicate() {
    panelPredicate = super.buildPredicate();
    StatusFilter status = statusFilter;
    return panelPredicate.and(m -> status == StatusFilter.ALL || getStatus(m) == status);
  }

  /**
   * Backglasses whose validation is not loaded yet only have a status when disabled.
   */
  @Nullable
  private static StatusFilter getStatus(DirectB2SModel model) {
    if (!model.getBean().isEnabled()) {
      return StatusFilter.DISABLED;
    }
    if (model.loaded) {
      return model.getValidationCode() > 0 ? StatusFilter.ATTENTION : StatusFilter.READY;
    }
    return null;
  }

  /**
   * Counts of the filter pills: all backglasses matching the filter panel, by status.
   */
  private void applyStatusSummary() {
    Map<StatusFilter, Integer> counts = new EnumMap<>(StatusFilter.class);
    for (StatusFilter status : StatusFilter.values()) {
      counts.put(status, 0);
    }
    if (models != null) {
      for (DirectB2SModel model : models) {
        if (panelPredicate.test(model)) {
          counts.merge(StatusFilter.ALL, 1, Integer::sum);
          StatusFilter status = getStatus(model);
          if (status != null) {
            counts.merge(status, 1, Integer::sum);
          }
        }
      }
    }
    pills.forEach((status, pill) -> FilterPills.setCount(pill, counts.get(status)));
  }

  protected GameRepresentation getGameFromSelection() {
    DirectB2SModel selection = getSelectedModel();
    if (selection != null && selection.getGameId() > 0) {
      return client.getGameService().getGame(selection.getGameId());
    }
    return null;
  }

  /**
   * The first toolbar row, the TablesController appends the view actions (preferences, show details panel) to it.
   */
  public ObservableList<Node> getToolbarItems() {
    return toolbar.getChildren();
  }
}
