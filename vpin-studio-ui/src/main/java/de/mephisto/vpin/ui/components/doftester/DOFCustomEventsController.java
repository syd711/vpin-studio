package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doftester.DOFCustomEvent;
import de.mephisto.vpin.restclient.doftester.DOFCustomEventSettings;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import de.mephisto.vpin.ui.PreferencesController;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.*;
import java.util.function.Function;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The "Custom Events" tab of the DOF tester: DOF triggers that are fired for server events.
 */
public class DOFCustomEventsController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(DOFCustomEventsController.class);

  @FXML
  private VBox root;

  @FXML
  private HBox hint;

  @FXML
  private HBox settingsError;

  @FXML
  private Label settingsErrorText;

  @FXML
  private Button editBtn;

  @FXML
  private Button duplicateBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button testBtn;

  @FXML
  private Label countLabel;

  @FXML
  private TableView<DOFCustomEvent> tableView;

  @FXML
  private TableColumn<DOFCustomEvent, DOFCustomEvent> columnEnabled;

  @FXML
  private TableColumn<DOFCustomEvent, DOFCustomEvent> columnName;

  @FXML
  private TableColumn<DOFCustomEvent, DOFCustomEvent> columnEvent;

  @FXML
  private TableColumn<DOFCustomEvent, DOFCustomEvent> columnTable;

  @FXML
  private TableColumn<DOFCustomEvent, DOFCustomEvent> columnRom;

  @FXML
  private TableColumn<DOFCustomEvent, DOFCustomEvent> columnTrigger;

  @FXML
  private TableColumn<DOFCustomEvent, DOFCustomEvent> columnDuration;

  private final ObservableList<DOFCustomEvent> events = FXCollections.observableArrayList();
  private DOFCustomEventSettings settings = new DOFCustomEventSettings();
  private Map<Integer, GameRepresentation> games = Collections.emptyMap();
  private boolean loaded = false;

  @FXML
  private void onDOFSettings() {
    PreferencesController.open("dof");
  }

  @FXML
  private void onAdd() {
    DOFCustomEvent event = DOFCustomEventDialogController.open(null);
    if (event != null) {
      events.add(event);
      save();
      tableView.getSelectionModel().select(event);
    }
  }

  @FXML
  private void onEdit() {
    DOFCustomEvent selection = getSelection();
    if (selection != null) {
      DOFCustomEvent edited = DOFCustomEventDialogController.open(selection);
      if (edited != null) {
        events.set(events.indexOf(selection), edited);
        save();
        tableView.getSelectionModel().select(edited);
      }
    }
  }

  @FXML
  private void onDuplicate() {
    DOFCustomEvent selection = getSelection();
    if (selection != null) {
      DOFCustomEvent copy = DOFCustomEventDialogController.copy(selection);
      copy.setId(UUID.randomUUID().toString());
      copy.setName(Messages.get("components.doftester.custom_events.copy_name", selection.getName()));
      events.add(events.indexOf(selection) + 1, copy);
      save();
      tableView.getSelectionModel().select(copy);
    }
  }

  @FXML
  private void onDelete() {
    DOFCustomEvent selection = getSelection();
    if (selection != null) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage,
          Messages.get("components.doftester.custom_events.delete_confirm", selection.getName()));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        events.remove(selection);
        save();
      }
    }
  }

  @FXML
  private void onTest() {
    DOFCustomEvent selection = getSelection();
    if (selection != null) {
      test(selection, testBtn);
    }
  }

  /**
   * Fires the trigger of the event right away, the button is disabled while the test runs.
   */
  static void test(@NonNull DOFCustomEvent event, @NonNull Button button) {
    button.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getDofTesterService().testCustomEvent(event)).thenAcceptLater(result -> {
      button.setDisable(false);
      if (!result.isOk()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), result.getMessage());
      }
    });
  }

  @Nullable
  private DOFCustomEvent getSelection() {
    return tableView.getSelectionModel().getSelectedItem();
  }

  /**
   * @param setupError the reason why DOF triggers can not be fired or null if DOF is set up
   */
  public void setSetupError(@Nullable String setupError) {
    settingsErrorText.setText(setupError);
    AchievementsUI.show(settingsError, setupError != null);
  }

  /**
   * Loads the events when the tab is shown for the first time.
   */
  public void onTabSelected() {
    if (!loaded) {
      loaded = true;
      reload();
    }
  }

  public void reload() {
    JFXFuture.supplyAsync(() -> {
      DOFCustomEventSettings loadedSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.DOF_CUSTOM_EVENT_SETTINGS, DOFCustomEventSettings.class);
      Map<Integer, GameRepresentation> vpxGames = new HashMap<>();
      client.getGameService().getVpxGamesCached().forEach(game -> vpxGames.put(game.getId(), game));
      return new Object[]{loadedSettings, vpxGames};
    }).thenAcceptLater(result -> {
      //noinspection unchecked
      games = (Map<Integer, GameRepresentation>) result[1];
      settings = result[0] != null ? (DOFCustomEventSettings) result[0] : new DOFCustomEventSettings();
      if (settings.getEvents() == null) {
        settings.setEvents(new ArrayList<>());
      }
      events.setAll(settings.getEvents());
      refreshCount();
    });
  }

  private void save() {
    settings.setEvents(new ArrayList<>(events));
    tableView.refresh();
    refreshCount();
    DOFCustomEventSettings toSave = settings;
    JFXFuture.runAsync(() -> client.getPreferenceService().setJsonPreference(toSave)).onErrorLater(e -> {
      LOG.error("Failed to save the custom DOF events: {}", e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
    });
  }

  private void refreshCount() {
    long enabled = events.stream().filter(DOFCustomEvent::isEnabled).count();
    countLabel.setText(Messages.get("components.doftester.custom_events.count", events.size(), enabled));
    refreshButtons();
  }

  private void refreshButtons() {
    boolean noSelection = getSelection() == null;
    editBtn.setDisable(noSelection);
    duplicateBtn.setDisable(noSelection);
    deleteBtn.setDisable(noSelection);
    testBtn.setDisable(noSelection);
  }

  @NonNull
  String getTableName(@NonNull DOFCustomEvent event) {
    if (event.getEventType() != null && !event.getEventType().isTableSupported()) {
      return "-";
    }
    if (event.getEffectiveGameId() <= 0) {
      return Messages.get("components.doftester.custom_events.all_tables");
    }
    GameRepresentation game = games.get(event.getEffectiveGameId());
    return game != null ? game.getGameDisplayName() : Messages.get("components.doftester.custom_events.unknown_table", event.getEffectiveGameId());
  }

  private static void configureColumn(@NonNull TableColumn<DOFCustomEvent, DOFCustomEvent> column, @NonNull Function<DOFCustomEvent, Node> factory) {
    column.setCellValueFactory(features -> new SimpleObjectProperty<>(features.getValue()));
    column.setCellFactory(col -> new TableCell<>() {
      @Override
      protected void updateItem(DOFCustomEvent item, boolean empty) {
        super.updateItem(item, empty);
        setText(null);
        setGraphic(empty || item == null ? null : factory.apply(item));
      }
    });
  }

  @NonNull
  private static Label text(@Nullable String value, boolean enabled) {
    Label label = new Label(StringUtils.defaultIfEmpty(value, "-"));
    label.getStyleClass().add("sm-text");
    if (!enabled) {
      label.getStyleClass().add("c-text-muted");
    }
    label.setTooltip(new Tooltip(label.getText()));
    return label;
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
        uiSettings.setHideDofCustomEventsWarning(true);
        client.getPreferenceService().setJsonPreference(uiSettings);
      }
    }
  }

  private void refreshHint() {
    JFXFuture.supplyAsync(() -> client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class))
        .thenAcceptLater(uiSettings -> AchievementsUI.show(hint, !uiSettings.isHideDofCustomEventsWarning()));
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    AchievementsUI.show(hint, false);
    refreshHint();
    client.getPreferenceService().addListener((key, value) -> {
      if (PreferenceNames.UI_SETTINGS.equals(key)) {
        refreshHint();
      }
    });
    AchievementsUI.show(settingsError, false);
    tableView.setItems(events);
    tableView.setPlaceholder(new Label(Messages.get("components.doftester.custom_events.empty")));
    tableView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
    tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> refreshButtons());

    configureColumn(columnEnabled, event -> {
      CheckBox checkBox = new CheckBox();
      checkBox.setSelected(event.isEnabled());
      checkBox.selectedProperty().addListener((obs, oldValue, newValue) -> {
        event.setEnabled(newValue);
        save();
      });
      return checkBox;
    });
    configureColumn(columnName, event -> {
      Label label = text(event.getName(), event.isEnabled());
      label.getStyleClass().add("sm-text-bold");
      return label;
    });
    configureColumn(columnEvent, event -> text(ServerEventTypes.getLabel(event.getEventType()), event.isEnabled()));
    configureColumn(columnTable, event -> text(getTableName(event), event.isEnabled()));
    configureColumn(columnRom, event -> text(StringUtils.defaultIfBlank(event.getRomName(),
        Messages.get("components.doftester.custom_events.rom_of_table")), event.isEnabled()));
    configureColumn(columnTrigger, event -> {
      Label pill = new Label(StringUtils.defaultIfBlank(event.getTrigger(), "-"));
      pill.getStyleClass().addAll("sm-pill", event.isEnabled() ? "sm-pill-info" : "sm-pill-unknown");
      return pill;
    });
    configureColumn(columnDuration, event -> text(Messages.get("components.doftester.custom_events.duration_value", event.getDurationMs()), event.isEnabled()));

    columnName.setComparator(Comparator.comparing(e -> StringUtils.defaultString(e.getName()), String.CASE_INSENSITIVE_ORDER));
    columnEvent.setComparator(Comparator.comparing(e -> ServerEventTypes.getLabel(e.getEventType()), String.CASE_INSENSITIVE_ORDER));
    columnTable.setComparator(Comparator.comparing(this::getTableName, String.CASE_INSENSITIVE_ORDER));
    columnRom.setComparator(Comparator.comparing(e -> StringUtils.defaultString(e.getRomName()), String.CASE_INSENSITIVE_ORDER));
    columnDuration.setComparator(Comparator.comparingInt(DOFCustomEvent::getDurationMs));

    tableView.setRowFactory(tv -> {
      TableRow<DOFCustomEvent> row = new TableRow<>();
      row.setOnMouseClicked(e -> {
        if (e.getClickCount() == 2 && !row.isEmpty()) {
          onEdit();
        }
      });
      return row;
    });
    tableView.setOnKeyPressed(e -> {
      if (e.getCode() == KeyCode.DELETE) {
        onDelete();
      }
      else if (e.getCode() == KeyCode.ENTER) {
        onEdit();
      }
    });

    refreshCount();
  }
}
