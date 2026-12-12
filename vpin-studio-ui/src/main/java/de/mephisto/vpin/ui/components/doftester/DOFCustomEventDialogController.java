package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.doftester.DOFCustomEvent;
import de.mephisto.vpin.restclient.doftester.DOFTesterSettings;
import de.mephisto.vpin.restclient.doftester.DOFToy;
import de.mephisto.vpin.restclient.doftester.ServerEventType;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.animation.PauseTransition;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import javafx.util.StringConverter;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.net.URL;
import java.util.*;
import java.util.regex.Pattern;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Creates or edits a custom DOF event.
 */
public class DOFCustomEventDialogController implements Initializable, DialogController {

  // the format of DOFTrigger.parseElements on the server: elements with optional value, separated by + | ,
  private static final String ELEMENT = "(?:[LWSGMNEDCB]\\d{1,9}|\\$\\w+)(?:\\s*=\\s*\\d{1,3})?";
  private static final Pattern TRIGGER_PATTERN = Pattern.compile("\\s*" + ELEMENT + "(?:\\s*[+|,]\\s*" + ELEMENT + ")*\\s*", Pattern.CASE_INSENSITIVE);

  /** the "all tables" entry of the table combo */
  private static final GameRepresentation ALL_TABLES = new GameRepresentation();

  static {
    ALL_TABLES.setId(-1);
  }

  @FXML
  private TextField nameField;

  @FXML
  private ComboBox<ServerEventType> eventCombo;

  @FXML
  private Label eventHint;

  @FXML
  private ComboBox<GameRepresentation> tableCombo;

  @FXML
  private ComboBox<String> romCombo;

  @FXML
  private TextField triggerField;

  @FXML
  private MenuButton toysMenu;

  @FXML
  private Label triggerError;

  @FXML
  private Spinner<Integer> durationSpinner;

  @FXML
  private CheckBox enabledCheckbox;

  @FXML
  private Button testBtn;

  @FXML
  private Button saveBtn;

  private Stage stage;
  private DOFCustomEvent event;
  private DOFCustomEvent result;
  private final PauseTransition toysDebounce = new PauseTransition(Duration.millis(400));

  /**
   * @param existing the event to edit, null to create one
   * @return the created or edited event, null if the dialog has been cancelled
   */
  @Nullable
  public static DOFCustomEvent open(@Nullable DOFCustomEvent existing) {
    String title = Messages.get(existing == null ? "components.doftester.custom_events.dialog_add" : "components.doftester.custom_events.dialog_edit");
    Stage stage = Dialogs.createStudioDialogStage(DOFCustomEventDialogController.class, "dialog-dof-custom-event.fxml", title);
    DOFCustomEventDialogController controller = (DOFCustomEventDialogController) stage.getUserData();
    controller.setData(stage, existing != null ? copy(existing) : new DOFCustomEvent());
    stage.showAndWait();
    return controller.result;
  }

  @NonNull
  static DOFCustomEvent copy(@NonNull DOFCustomEvent source) {
    DOFCustomEvent copy = new DOFCustomEvent();
    copy.setId(source.getId());
    copy.setName(source.getName());
    copy.setEnabled(source.isEnabled());
    copy.setEventType(source.getEventType());
    copy.setGameId(source.getGameId());
    copy.setRomName(source.getRomName());
    copy.setTrigger(source.getTrigger());
    copy.setDurationMs(source.getDurationMs());
    return copy;
  }

  static boolean isValidTrigger(@Nullable String trigger) {
    return trigger != null && TRIGGER_PATTERN.matcher(trigger).matches();
  }

  @FXML
  private void onSaveClick() {
    result = applyValues();
    stage.close();
  }

  @FXML
  private void onCancelClick() {
    stage.close();
  }

  @FXML
  private void onTest() {
    DOFCustomEventsController.test(applyValues(), testBtn);
  }

  @Override
  public void onDialogCancel() {
    result = null;
  }

  @NonNull
  private DOFCustomEvent applyValues() {
    DOFCustomEvent values = copy(event);
    values.setName(StringUtils.trimToEmpty(nameField.getText()));
    values.setEventType(eventCombo.getValue());
    GameRepresentation table = tableCombo.getValue();
    values.setGameId(table != null ? table.getId() : -1);
    values.setRomName(StringUtils.trimToNull(getRomText()));
    values.setTrigger(StringUtils.trimToEmpty(triggerField.getText()));
    values.setDurationMs(getDuration());
    values.setEnabled(enabledCheckbox.isSelected());
    return values;
  }

  /**
   * The spinner commits a typed value only on enter or focus loss.
   */
  private int getDuration() {
    try {
      int typed = Integer.parseInt(durationSpinner.getEditor().getText().trim());
      return Math.clamp(typed, DOFTesterSettings.MIN_DURATION, DOFTesterSettings.MAX_DURATION);
    }
    catch (NumberFormatException e) {
      return durationSpinner.getValue() != null ? durationSpinner.getValue() : DOFTesterSettings.DEFAULT_DURATION;
    }
  }

  private String getRomText() {
    // the editor of an editable combo is only committed on enter or focus loss
    return romCombo.getEditor().getText();
  }

  /**
   * @return the table the event is limited to, null for all tables or events without table
   */
  @Nullable
  private GameRepresentation getSelectedTable() {
    ServerEventType type = eventCombo.getValue();
    GameRepresentation table = tableCombo.getValue();
    return type != null && type.isTableSupported() && table != null && table.getId() > 0 ? table : null;
  }

  private void validate() {
    ServerEventType type = eventCombo.getValue();
    boolean tableSupported = type != null && type.isTableSupported();
    tableCombo.setDisable(!tableSupported);
    eventHint.setText(ServerEventTypes.getDescription(type));
    AchievementsUI.show(eventHint, type != null);

    String trigger = triggerField.getText();
    boolean triggerValid = isValidTrigger(trigger);
    // without ROM the trigger is sent with the ROM of the table, which only events with a table have
    boolean romValid = !StringUtils.isBlank(getRomText()) || tableSupported;

    String error = null;
    if (!StringUtils.isBlank(trigger) && !triggerValid) {
      error = Messages.get("components.doftester.custom_events.invalid_trigger");
    }
    else if (!romValid) {
      error = Messages.get("components.doftester.custom_events.rom_required");
    }
    triggerError.setText(error);
    AchievementsUI.show(triggerError, error != null);

    boolean complete = type != null && triggerValid && romValid;
    saveBtn.setDisable(!complete || StringUtils.isBlank(nameField.getText()));
    testBtn.setDisable(!complete);
  }

  /**
   * Offers the toys of the DOF config, the ROM name or the ROM of the selected table.
   */
  private void loadToys() {
    String rom = StringUtils.trimToNull(getRomText());
    GameRepresentation table = getSelectedTable();
    if (rom == null && table != null) {
      rom = StringUtils.trimToNull(StringUtils.defaultIfBlank(table.getRomAlias(), table.getRom()));
    }
    final String romName = rom;
    toysMenu.getItems().clear();
    toysMenu.setDisable(romName == null);
    if (romName == null) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getDofTesterService().getRomToys(romName)).thenAcceptLater(toys -> {
      if (!romName.equals(StringUtils.trimToNull(getRomText())) && getSelectedTable() == null) {
        return;
      }
      toysMenu.getItems().clear();
      for (DOFToy toy : toys) {
        MenuItem item = new MenuItem(toy.getName() + "  ·  " + toy.getEvent());
        item.setOnAction(e -> {
          triggerField.setText(toy.getEvent());
          if (StringUtils.isBlank(nameField.getText())) {
            nameField.setText(toy.getName());
          }
        });
        toysMenu.getItems().add(item);
      }
      if (toys.isEmpty()) {
        MenuItem empty = new MenuItem(Messages.get("components.doftester.custom_events.no_toys", romName));
        empty.setDisable(true);
        toysMenu.getItems().add(empty);
      }
    });
  }

  public void setData(@NonNull Stage stage, @NonNull DOFCustomEvent event) {
    this.stage = stage;
    this.event = event;

    nameField.setText(event.getName());
    eventCombo.setValue(event.getEventType());
    romCombo.getEditor().setText(StringUtils.defaultString(event.getRomName()));
    triggerField.setText(event.getTrigger());
    durationSpinner.getValueFactory().setValue(Math.clamp(event.getDurationMs(), DOFTesterSettings.MIN_DURATION, DOFTesterSettings.MAX_DURATION));
    enabledCheckbox.setSelected(event.isEnabled());

    JFXFuture.supplyAllAsync(() -> client.getGameService().getVpxGamesCached(), () -> client.getDofTesterService().getRomNames())
        .thenAcceptLater(results -> {
          //noinspection unchecked
          List<GameRepresentation> games = new ArrayList<>((List<GameRepresentation>) results[0]);
          games.sort(Comparator.comparing(GameRepresentation::getGameDisplayName, String.CASE_INSENSITIVE_ORDER));
          games.addFirst(ALL_TABLES);
          tableCombo.setItems(FXCollections.observableList(games));
          tableCombo.setValue(games.stream().filter(g -> g.getId() == event.getGameId()).findFirst().orElse(ALL_TABLES));

          String romText = getRomText();
          //noinspection unchecked
          romCombo.setItems(FXCollections.observableList(new ArrayList<>((List<String>) results[1])));
          romCombo.getEditor().setText(romText);
          validate();
          loadToys();
        });
    validate();
    nameField.requestFocus();
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    eventCombo.setItems(FXCollections.observableList(Arrays.asList(ServerEventType.values())));
    eventCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(ServerEventType type) {
        return ServerEventTypes.getLabel(type);
      }

      @Override
      public ServerEventType fromString(String string) {
        return null;
      }
    });
    eventCombo.setPromptText(Messages.get("components.doftester.custom_events.event_prompt"));

    tableCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(GameRepresentation game) {
        if (game == null || game.getId() <= 0) {
          return Messages.get("components.doftester.custom_events.all_tables");
        }
        return game.getGameDisplayName();
      }

      @Override
      public GameRepresentation fromString(String string) {
        return null;
      }
    });

    durationSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
        DOFTesterSettings.MIN_DURATION, DOFTesterSettings.MAX_DURATION, DOFTesterSettings.DEFAULT_DURATION, 10));

    toysDebounce.setOnFinished(e -> loadToys());
    nameField.textProperty().addListener((obs, oldValue, newValue) -> validate());
    triggerField.textProperty().addListener((obs, oldValue, newValue) -> validate());
    eventCombo.valueProperty().addListener((obs, oldValue, newValue) -> {
      validate();
      loadToys();
    });
    tableCombo.valueProperty().addListener((obs, oldValue, newValue) -> {
      validate();
      loadToys();
    });
    romCombo.getEditor().textProperty().addListener((obs, oldValue, newValue) -> {
      validate();
      toysDebounce.playFromStart();
    });
    toysMenu.setDisable(true);
    AchievementsUI.show(triggerError, false);
  }
}
