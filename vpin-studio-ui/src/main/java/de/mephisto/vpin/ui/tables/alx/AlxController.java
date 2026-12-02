package de.mephisto.vpin.ui.tables.alx;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.alx.AlxSummary;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.*;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.tables.TablesController;
import javafx.collections.ObservableList;
import javafx.scene.control.ToolBar;
import javafx.scene.Node;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.apache.commons.collections4.ListUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class AlxController implements Initializable, StudioFXController, StudioEventListener, PreferenceChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(AlxController.class);

  @FXML
  private ToolBar toolbar;

  @FXML
  private StackPane loaderStack;

  @FXML
  private VBox mostPlayedWidget;

  @FXML
  private VBox timePlayedWidget;

  @FXML
  private VBox scoresWidget;

  @FXML
  private VBox LastPlayedWidget;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  private List<Integer> ignoredEmulators = null;

  @FXML
  private VBox tileList;

  @FXML
  private VBox col1;

  @FXML
  private VBox col2;

  @FXML
  private VBox col3;

  @FXML
  private VBox col4;

  @FXML
  private BorderPane root;

  @FXML
  private Button reloadBtn;
  @FXML
  private Button deleteBtn;

  private TablesController tablesController;

  private WaitOverlay waitOverlay;

  /**
   * set while the emulator combo is filled, so that the selection changes do not trigger a reload each
   */
  private boolean updatingEmulators = false;

  /**
   * incremented on every reload, a response of an outdated reload is dropped
   */
  private int loadCounter = 0;

  // Add a public no-args constructor
  public AlxController() {
  }

  @FXML
  private void onReload() {
    refreshAlxData();
  }

  @FXML
  private void onDelete() {
    // the deletion sends an ALX update event that reloads the data
    AlxDialogs.openDeleteAlxDialog();
  }

  private void refreshEmulators() {
    List<GameEmulatorRepresentation> emulators = new ArrayList<>(client.getEmulatorService().getGameEmulatorsUncached());
    List<GameEmulatorRepresentation> filtered = emulators.stream().filter(e -> !ignoredEmulators.contains(e.getId())).collect(Collectors.toList());

    GameEmulatorRepresentation allTables = new GameEmulatorRepresentation();
    allTables.setId(-1);
    allTables.setName(Messages.get("tables.alx.alx_delete.all_tables"));
    filtered.addFirst(allTables);

    // keep the selected emulator if it is still available
    GameEmulatorRepresentation selected = emulatorCombo.getValue();
    int selectedId = selected != null ? selected.getId() : -1;
    GameEmulatorRepresentation newSelection = filtered.stream().filter(e -> e.getId() == selectedId).findFirst().orElse(allTables);

    updatingEmulators = true;
    try {
      this.emulatorCombo.setItems(FXCollections.observableList(filtered));
      this.emulatorCombo.setValue(newSelection);
    }
    finally {
      updatingEmulators = false;
    }
    refreshAlxData();
  }

  public void setTablesController(TablesController tablesController) {
    this.tablesController = tablesController;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    this.ignoredEmulators = uiSettings.getIgnoredEmulatorIds();

    this.waitOverlay = new WaitOverlay(loaderStack, Messages.get("tables.alx.alx.loading_statistics"));

    this.emulatorCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingEmulators) {
        refreshAlxData();
      }
    });

    client.getPreferenceService().addListener(this);
    NavigationController.setBreadCrumb(List.of(Messages.get("navigation.analytics")));

    EventManager.getInstance().addListener(this);
  }

  public void refreshAlxData() {
    try {
      waitOverlay.show();

      // empty screen
      tileList.getChildren().clear();
      mostPlayedWidget.getChildren().clear();
      timePlayedWidget.getChildren().clear();
      scoresWidget.getChildren().clear();
      LastPlayedWidget.getChildren().clear();


      reloadBtn.setDisable(true);
      deleteBtn.setDisable(true);

      // read on the FX thread, -1 = all tables
      GameEmulatorRepresentation value = this.emulatorCombo.getValue();
      int emulatorId = value != null ? value.getId() : -1;
      int loadId = ++loadCounter;

      JFXFuture.supplyAsync(() -> {
            AlxSummary alxSummary = client.getAlxService().getAlxSummary();
            if (emulatorId != -1) {
              Set<Integer> gameIds = new HashSet<>(client.getGameService().getGameIdsCached(emulatorId));
              List<TableAlxEntry> filtered = new ArrayList<>();
              for (TableAlxEntry entry : alxSummary.getEntries()) {
                if (gameIds.contains(entry.getGameId())) {
                  filtered.add(entry);
                }
              }
              alxSummary.setEntries(filtered);
            }
            return alxSummary;
          })
          .onErrorSupply(e -> {
            LOG.error("Failed to load ALX dashboard: " + e.getMessage(), e);
            Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.cannot_load_statistics_to_initialize_dashboard", e.getMessage()), Messages.get("dialog.please_submit_a_bug_report_with_log")));
            return new AlxSummary();
          })
          .thenAcceptLater(alxSummary -> {
            if (loadId == loadCounter) {
              refreshAlxData(alxSummary);
              waitOverlay.hide();
            }
          });
    }
    catch (Exception e) {
      LOG.error("Failed to initialize ALX data: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_initialize_alx_data", e.getMessage()), Messages.get("dialog.please_submit_a_bug_report_with_log"));
    }
  }

  private void refreshAlxData(AlxSummary alxSummary) {
    reloadBtn.setDisable(false);
    deleteBtn.setDisable(false);

    try {
      List<TableAlxEntry> entries = alxSummary.getEntries();

      AlxFactory.createMostPlayed(Studio.stage, mostPlayedWidget, entries);
      AlxFactory.createLongestPlayed(Studio.stage, timePlayedWidget, entries);
      AlxFactory.createRecordedScores(Studio.stage, scoresWidget, entries);
      AlxFactory.createLastPlayed(Studio.stage, LastPlayedWidget, entries);


      tileList.getChildren().removeAll(tileList.getChildren());
      AlxFactory.createTotalTimeTile(Studio.stage, tileList, entries);
      AlxFactory.createTotalGamesPlayedTile(Studio.stage, tileList, entries);
      AlxFactory.createTotalScoresTile(Studio.stage, tileList, entries);
      AlxFactory.createTotalHighScoresTile(Studio.stage, tileList, entries);
      OffsetDateTime alxStartDate = alxSummary.getStartDate() != null ? alxSummary.getStartDate() :
              OffsetDateTime.now().minusYears(1);
      AlxFactory.createAvgWeekTimeTile(Studio.stage, tileList, entries, alxStartDate);
    }
    catch (Exception e) {
      LOG.error("Failed to initialize ALX dashboard: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_initialize_alx_dashboard", e.getMessage()), Messages.get("dialog.please_submit_a_bug_report_with_log"));
    }
  }

  @Override
  public void onViewActivated(NavigationOptions options) {
    NavigationController.setBreadCrumb(List.of(Messages.get("navigation.table_statistics")));
    // reloads the ALX data
    refreshEmulators();
  }

  @Override
  public void alxDataUpdated(@Nullable GameRepresentation game) {
    if (tablesController.isTabStatisticsSelected()) {
      Platform.runLater(() -> {
        refreshAlxData();
      });
    }
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    // refresh emulators only when they have been loaded first time
    if (PreferenceNames.UI_SETTINGS.equals(key)) {
      UISettings uiSettings = (UISettings) value;
      if (!ListUtils.isEqualList(ignoredEmulators, uiSettings.getIgnoredEmulatorIds())) {
        this.ignoredEmulators = uiSettings.getIgnoredEmulatorIds();
        Platform.runLater(this::refreshEmulators);
      }
    }
  }

  /**
   * The first toolbar row, the TablesController appends the view actions (preferences, show details panel) to it.
   */
  public ObservableList<Node> getToolbarItems() {
    return toolbar.getItems();
  }
}
