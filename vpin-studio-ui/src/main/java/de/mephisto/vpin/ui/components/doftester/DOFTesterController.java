package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doftester.ToySummaries;
import de.mephisto.vpin.restclient.doftester.ToySummary;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.*;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.JobFinishedEvent;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import de.mephisto.vpin.ui.tables.GameRepresentationModel;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingColumn;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.tables.vbsedit.VBSManager;
import de.mephisto.vpin.ui.util.FilterPills;
import de.mephisto.vpin.ui.util.ThemeColors;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.*;
import java.util.function.Predicate;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.preferences.PreferenceType.dofSettings;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class DOFTesterController extends BaseTableController<GameRepresentation, GameRepresentationModel>
    implements Initializable, StudioFXController, StudioEventListener {

  private final static Logger LOG = LoggerFactory.getLogger(DOFTesterController.class);

  private static final String DIVIDER_KEY = "dofTesterDivider";

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDisplayName;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnDOFMapping;

  @FXML
  TableColumn<GameRepresentationModel, GameRepresentationModel> columnROM;

  @FXML
  private Button tableEditBtn;

  @FXML
  private Button tableOpenBtn;

  @FXML
  private Button scriptBtn;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private HBox hint;

  @FXML
  private HBox statusPills;

  @FXML
  private SplitPane splitPane;

  @FXML
  private DOFToysController dofToysController; // fx:include

  @FXML
  private DOFCustomEventsController customEventsController; // fx:include

  @FXML
  private TabPane tabPane;

  @FXML
  private Tab customEventsTab;

  private final GameEmulatorChangeListener gameEmulatorChangeListener = new GameEmulatorChangeListener();

  /** An emulator has been deleted while this view was not active */
  private boolean reloadRequired = false;

  private ToggleButton allPill;
  private ToggleButton mappedPill;
  private ToggleButton unmappedPill;
  private Predicate<GameRepresentationModel> panelPredicate = model -> true;

  private ToySummaries gamesDofStatus = new ToySummaries();

  public DOFTesterController() {
  }

  @FXML
  private void onDiscord() {
    Studio.browse(Messages.get("components.components.https_discord_gg_ampwvazhvy"));
  }

  @FXML
  private void onGitHub() {
    Studio.browse(Messages.get("components.components.https_github_com_syd711_vpin_studio_issues"));
  }

  @FXML
  private void onDismiss() {
    ConfirmationResult result = WidgetFactory.showConfirmationWithCheckbox(Studio.stage, Messages.get("dialog.hide_this_warning"), Messages.get("dialog.hide_warning"), Messages.get("dialog.select_the_checkbox_below_if_you_do_2"), null, Messages.get("dialog.do_not_show_again"), false);
    if (!result.isApplyClicked()) {
      AchievementsUI.show(hint, false);
      if (result.isChecked()) {
        UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
        uiSettings.setHideDofTesterWarning(true);
        client.getPreferenceService().setJsonPreference(uiSettings);
      }
    }
  }

  @FXML
  private void onTableEdit() {
    GameRepresentation selection = getSelection();
    if (selection != null) {
      NavigationController.navigateTo(NavigationItem.Tables, new NavigationOptions(selection.getId()));
    }
  }

  @FXML
  private void onTableData() {
    GameRepresentation selection = getSelection();
    if (selection != null) {
      TableDialogs.openTableDataDialog(null, selection);
    }
  }

  @FXML
  private void onReload() {
    doReload(true);
  }

  @FXML
  private void onScriptEdit() {
    GameRepresentation selection = getSelection();
    if (selection != null) {
      VBSManager.getInstance().edit(Optional.of(selection));
    }
  }

  public void doReload(boolean force) {
    if (force) {
      JFXFuture.runAsync(this::loadDofStatus).thenLater(() -> reloadTables(true));
    }
    else {
      reloadTables(false);
    }
  }

  private void loadDofStatus() {
    gamesDofStatus = client.getDofTesterService().getGamesDofStatus();
  }

  private void reloadTables(boolean force) {
    Platform.runLater(() -> {
      dofToysController.setSetupError(gamesDofStatus.getError());
      customEventsController.setSetupError(gamesDofStatus.getError());

      startReload(Messages.get("components.doftester.dof_tester.loading_tables"));
      refreshPlaylists();
      refreshEmulators();

      // capture the selected emulator on the FX thread after refreshEmulators() has run,
      // so the background task filters by the correct emulator from the start
      final GameEmulatorRepresentation selectedEmu = emulatorCombo.getValue();

      JFXFuture.supplyAsync(() -> loadGames(selectedEmu, force)).onErrorSupply(e -> {
        Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.loading_tables_failed", e.getMessage())));
        return Collections.emptyList();
      }).thenAcceptLater(games -> {
        // keep current selection
        GameRepresentationModel selectedItem = getSelectedModel();

        setItems(games);

        if (games.isEmpty()) {
          tableView.setPlaceholder(new Label(Messages.get("components.doftester.dof_tester.no_tables_found")));
        }

        tableView.refresh();
        tableView.requestFocus();

        setSelectionOrFirst(selectedItem);
        endReload();
      });
    });
  }

  private static List<GameRepresentation> loadGames(@Nullable GameEmulatorRepresentation emulator, boolean force) {
    if (force) {
      client.getGameService().clearCache();
    }
    if (emulator != null) {
      return client.getGameService().getGamesByEmulator(emulator.getId());
    }
    List<GameRepresentation> games = new ArrayList<>(client.getGameService().getVpxGamesCached());
    games.addAll(client.getGameService().getFPGamesCached());
    return games;
  }

  private void initStatusPills() {
    ToggleGroup group = new ToggleGroup();
    allPill = FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_all"), null, 0);
    mappedPill = FilterPills.create(group, Messages.get("components.doftester.dof_tester.status_mapped"), ThemeColors.OK, 0);
    unmappedPill = FilterPills.create(group, Messages.get("components.doftester.dof_tester.status_unmapped"), ThemeColors.DISABLED, 0);
    allPill.setSelected(true);
    for (ToggleButton pill : List.of(allPill, mappedPill, unmappedPill)) {
      pill.setOnAction(e -> applyFilter());
      statusPills.getChildren().add(pill);
    }
  }

  private boolean isDofMapped(@NonNull GameRepresentationModel model) {
    ToySummary summary = gamesDofStatus.get(model.getGameId());
    return summary != null && summary.isDofMapped();
  }

  @Override
  protected Predicate<GameRepresentationModel> narrowPredicate(Predicate<GameRepresentationModel> panelPredicate) {
    this.panelPredicate = panelPredicate;
    return panelPredicate.and(model -> allPill.isSelected() || mappedPill.isSelected() == isDofMapped(model));
  }

  /**
   * The pills count all tables matching the search and the playlist.
   */
  @Override
  protected void applyTableCount() {
    super.applyTableCount();
    List<GameRepresentationModel> matches = models.stream().filter(panelPredicate).toList();
    long mapped = matches.stream().filter(this::isDofMapped).count();
    FilterPills.setCount(allPill, matches.size());
    FilterPills.setCount(mappedPill, mapped);
    FilterPills.setCount(unmappedPill, matches.size() - mapped);
  }

  @Override
  public void refreshView(GameRepresentationModel model) {
    //Only refresh this if we're actually on that screen
    if (NavigationItem.DofTester.equals(NavigationController.getActiveNavigation())) {
      GameRepresentation game = model != null ? model.getBean() : null;
      refreshView(game);
    }
  }

  public void refreshView(GameRepresentation game) {
    tableEditBtn.setDisable(game ==null);
    tableOpenBtn.setDisable(game ==null);
    scriptBtn.setDisable(game ==null);

    List<String> breadcrumb = new ArrayList<>(List.of(Messages.get("components.components.dof_tester")));
    if (game != null) {
      breadcrumb.add(game.getGameDisplayName());
    }
    if (!customEventsTab.isSelected()) {
      NavigationController.setBreadCrumb(breadcrumb);
    }

    dofToysController.selectTable(game);
    tableView.refresh();
  }

  @Override
  public void onViewActivated(NavigationOptions options) {
    if (customEventsTab.isSelected()) {
      NavigationController.setBreadCrumb(List.of(Messages.get("components.components.dof_tester"), customEventsTab.getText()));
    }
    else {
      NavigationController.setBreadCrumb(List.of(Messages.get("components.components.dof_tester")));
    }

    if (options != null && options.getGameId() > 0) {
      GameRepresentationModel selectedItem = tableView.getItems().stream().filter(g -> g.getGameId() == options.getGameId()).findFirst().orElse(null);
      if (selectedItem != null) {
        setSelection(selectedItem, true);
      }
    }

    if (reloadRequired) {
      reloadRequired = false;
      doReload(false);
    }
    else {
      refreshEmulators();
    }

    String divider = LocalUISettings.getString(DIVIDER_KEY);
    if (!StringUtils.isEmpty(divider)) {
      splitPane.getDividers().getFirst().setPosition(Double.parseDouble(divider));
    }
  }

  @Override
  public void onViewDeactivated() {
    LocalUISettings.saveProperty(DIVIDER_KEY, String.valueOf(splitPane.getDividers().getFirst().getPosition()));
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize(Messages.get("dialog.noun_table"), Messages.get("dialog.noun_tables"), new DOFTesterColumnSorter(this));
    initStatusPills();

    filterController = new DOFTesterFilterController();
    filterController.setTableController(this);
    filterController.bindSearchField(searchTextField, clearBtn);
    loadPlaylistCombo();

    AchievementsUI.show(hint, false);
    refreshHint();
    client.getPreferenceService().addListener((key, value) -> {
      if (PreferenceNames.UI_SETTINGS.equals(key)) {
        refreshHint();
      }
    });

    tableOpenBtn.setDisable(true);
    tableEditBtn.setDisable(true);
    scriptBtn.setDisable(true);

    tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
      if (newTab == customEventsTab) {
        customEventsController.onTabSelected();
        NavigationController.setBreadCrumb(List.of(Messages.get("components.components.dof_tester"), customEventsTab.getText()));
      }
      else {
        refreshView(getSelection());
      }
    });

    NavigationController.setBreadCrumb(List.of(Messages.get("components.components.dof_tester")));

    BaseLoadingColumn.configureColumn(columnDisplayName, (value, model) -> {
      Label label = new Label(value.getGameDisplayName());
      label.setTooltip(new Tooltip(value.getGameDisplayName()));
      label.getStyleClass().add("sm-text");
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnROM, (value, model) -> {
      Label label = new Label(value.getRom() != null ? value.getRom() : "-");
      label.getStyleClass().add("sm-text");
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(columnDOFMapping, (value, model) -> {
      Label label = new Label();
      label.getStyleClass().add("sm-text");
      if (isDofMapped(model)) {
        label.setGraphic(WidgetFactory.createCheckIcon());
      }

      return label;
    }, this, true);

    tableView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
    tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
      tableEditBtn.setDisable(tableView.getSelectionModel().getSelectedItems().size() != 1);
      refreshView(newSelection);
    });

    tableView.setRowFactory(tv -> {
      TableRow row = new TableRow<>();
      row.setOnMouseClicked(event -> {
        if (event.getClickCount() == 2 && (!row.isEmpty())) {
          onTableData();
        }
      });
      return row;
    });

    JFXFuture.runAsync(this::loadDofStatus).thenLater(() -> {
      EventManager.getInstance().addListener(this);
      doReload(false);
    });
  }


  private void refreshHint() {
    JFXFuture.supplyAsync(() -> client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class))
        .thenAcceptLater(uiSettings -> AchievementsUI.show(hint, !uiSettings.isHideDofTesterWarning()));
  }

  private void refreshEmulators() {
    this.emulatorCombo.valueProperty().removeListener(gameEmulatorChangeListener);
    final GameEmulatorRepresentation selectedEmu = this.emulatorCombo.getSelectionModel().getSelectedItem();

    List<GameEmulatorRepresentation> emulators = new ArrayList<>(client.getEmulatorService().getVpxGameEmulators());
    emulators.addAll(client.getEmulatorService().getFpGameEmulators());

    this.emulatorCombo.setDisable(true);
    this.emulatorCombo.valueProperty().removeListener(gameEmulatorChangeListener);
    this.emulatorCombo.setItems(FXCollections.observableList(emulators));
    this.emulatorCombo.setDisable(false);

    // a combo box also accepts values that are not in the list, e.g. a deleted emulator
    List<GameEmulatorRepresentation> items = this.emulatorCombo.getItems();
    if (selectedEmu != null && items.contains(selectedEmu)) {
      this.emulatorCombo.getSelectionModel().select(selectedEmu);
    }
    else {
      this.emulatorCombo.getSelectionModel().select(items.isEmpty() ? null : items.getFirst());
    }
    this.emulatorCombo.valueProperty().addListener(gameEmulatorChangeListener);
  }

  @Override
  public void tableChanged(int id, @Nullable String rom, @Nullable String gameName) {
    JFXFuture.supplyAsync(() -> {
          gamesDofStatus = client.getDofTesterService().getGamesDofStatus();
          return client.getGameService().getGame(id);
        })
        .thenAcceptLater(refreshedGame -> {
          if (refreshedGame != null) {
            reloadItem(refreshedGame);
          }
          else {
            // detection of deletion for a table
            Optional<GameRepresentationModel> model = models.stream().filter(g -> g.getGameId() == id).findFirst();
            if (model.isPresent()) {
              models.remove(model.get());
            }
          }

          applyFilter();
          tableView.refresh();
        });
  }

  @Override
  public void emulatorDeleted(int emulatorId) {
    if (NavigationController.getActiveNavigation() == NavigationItem.DofTester) {
      doReload(false);
    }
    else {
      // reloaded with the next activation
      reloadRequired = true;
    }
  }

  @Override
  public void tablesChanged() {
    doReload(false);
    customEventsController.reload();
  }

  @Override
  protected GameRepresentationModel toModel(GameRepresentation game) {
    return new GameRepresentationModel(game);
  }

  @Override
  public void jobFinished(@NonNull JobFinishedEvent event) {
    if (JobType.DOF_SYNC.equals(event.getJobType())) {
      doReload(true);
    }
  }

  @Override
  public void preferencesChanged(PreferenceType preferenceType) {
    if (preferenceType != null && preferenceType.equals(dofSettings)) {
      doReload(true);
    }
  }

  class GameEmulatorChangeListener implements ChangeListener<GameEmulatorRepresentation> {
    @Override
    public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
      // callback to filter tables, once the data has been reloaded
      Platform.runLater(() -> {
        doReload(false);
      });
    }
  }

}
