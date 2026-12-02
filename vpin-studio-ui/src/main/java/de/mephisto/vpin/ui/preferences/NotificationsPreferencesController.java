package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.notifications.NotificationSettings;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.ui.Studio;
import javafx.animation.PauseTransition;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import javafx.util.StringConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.Arrays;
import java.util.ResourceBundle;
import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.util.PreferenceBindingUtil.debouncer;

public class NotificationsPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(NotificationsPreferencesController.class);

  @FXML
  private CheckBox highscoresCheckbox;

  @FXML
  private CheckBox highscoresCheckedCheckbox;

  @FXML
  private CheckBox startUpCheckbox;

  @FXML
  private CheckBox iScoredCheckbox;

  @FXML
  private CheckBox discordCheckbox;

  @FXML
  private CheckBox competitionsCheckbox;

  @FXML
  private CheckBox desktopCheckbox;

  @FXML
  private CheckBox recordingStartCheckbox;

  @FXML
  private CheckBox recordingEndCheckbox;

  @FXML
  private CheckBox achievementsCheckbox;

  @FXML
  private Spinner<Integer> durationSpinner;

  @FXML
  private Spinner<Integer> offsetSpinner;

  @FXML
  private Spinner<Integer> offsetTextSpinner;

  @FXML
  private ComboBox<MonitorInfo> screenInfoComboBox;

  @FXML
  private ComboBox<String> rotationCombo;

  @FXML
  private Button testButton;

  @FXML
  private VBox iScoredSettings;

  @FXML
  private void onNotificationTest() {
    testButton.setDisable(true);
    int durationSec = durationSpinner.getValue();
    JFXFuture.supplyAsync(() -> client.getNotificationsService().test()).thenAcceptLater(result -> {
      String message = switch (result) {
        case SHOWN -> null;
        case QUEUED -> Messages.get("pref.notifications.test.queued");
        case DISABLED -> Messages.get("pref.notifications.test.disabled");
        case NOT_SUPPORTED -> Messages.get("pref.notifications.test.not_supported");
        case FAILED -> Messages.get("pref.notifications.test.failed");
      };
      if (message != null) {
        testButton.setDisable(false);
        WidgetFactory.showAlert(Studio.stage, Messages.get("pref.notifications.test_notification"), message);
      }
      else {
        // keep the button disabled while the notification is visible
        PauseTransition pause = new PauseTransition(Duration.seconds(durationSec));
        pause.setOnFinished(e -> testButton.setDisable(false));
        pause.play();
      }
    });
  }

  /**
   * Applies the change to the current settings and saves them, so that changes made meanwhile elsewhere
   * (e.g. by the MCP server) are not overwritten with the values loaded when the page was opened.
   */
  private void save(Consumer<NotificationSettings> change) {
    client.getPreferenceService().clearCache(PreferenceNames.NOTIFICATION_SETTINGS);
    NotificationSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.NOTIFICATION_SETTINGS, NotificationSettings.class);
    change.accept(settings);
    client.getPreferenceService().setJsonPreference(settings);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    NotificationSettings notificationSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.NOTIFICATION_SETTINGS, NotificationSettings.class);

    screenInfoComboBox.setItems(FXCollections.observableList(client.getSystemService().getSystemSummary().getMonitorInfos()));
    screenInfoComboBox.setValue(client.getSystemService().getScreenInfo(notificationSettings.getNotificationsScreenId()));
    screenInfoComboBox.valueProperty().addListener(new ChangeListener<MonitorInfo>() {
      @Override
      public void changed(ObservableValue<? extends MonitorInfo> observable, MonitorInfo oldValue, MonitorInfo newValue) {
        save(s -> s.setNotificationsScreenId(newValue.getId()));
      }
    });

    rotationCombo.setItems(FXCollections.observableList(Arrays.asList("auto", "0", "90", "180", "270")));
    rotationCombo.setConverter(new StringConverter<String>() {
      @Override
      public String toString(String value) {
        return "auto".equals(value) ? "Auto" : value;
      }

      @Override
      public String fromString(String string) {
        return string;
      }
    });
    rotationCombo.setValue(notificationSettings.getRotation());
    rotationCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      save(s -> s.setRotation(newValue));
    });

    int durationSec = notificationSettings.getDurationSec();
    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 60, durationSec);
    durationSpinner.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> debouncer.debounce("notificationDuration", () -> {
      save(s -> s.setDurationSec(t1));
    }, 100));

    int margin = notificationSettings.getMargin();
    SpinnerValueFactory.IntegerSpinnerValueFactory factory2 = new SpinnerValueFactory.IntegerSpinnerValueFactory(-8000, 8000, margin);
    offsetSpinner.setValueFactory(factory2);
    factory2.valueProperty().addListener((observableValue, integer, t1) -> debouncer.debounce("notificationMargin", () -> {
      save(s -> s.setMargin(t1));
    }, 100));

    int textMargin = notificationSettings.getTextboxMargin();
    SpinnerValueFactory.IntegerSpinnerValueFactory factory3 = new SpinnerValueFactory.IntegerSpinnerValueFactory(-8000, 8000, textMargin);
    offsetTextSpinner.setValueFactory(factory3);
    factory3.valueProperty().addListener((observableValue, integer, t1) -> debouncer.debounce("notificationTextBoxMargin", () -> {
      save(s -> s.setTextboxMargin(t1));
    }, 100));

    desktopCheckbox.setSelected(notificationSettings.isDesktopMode());
    desktopCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setDesktopMode(t1));
    });

    highscoresCheckbox.setSelected(notificationSettings.isHighscoreUpdatedNotification());
    highscoresCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setHighscoreUpdatedNotification(t1));
    });

    highscoresCheckedCheckbox.setSelected(notificationSettings.isHighscoreCheckedNotification());
    highscoresCheckedCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setHighscoreCheckedNotification(t1));
    });

    startUpCheckbox.setSelected(notificationSettings.isStartupNotification());
    startUpCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setStartupNotification(t1));
    });

    iScoredCheckbox.setSelected(notificationSettings.isIscoredNotification());
    iScoredCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setIscoredNotification(t1));
    });

    discordCheckbox.setSelected(notificationSettings.isDiscordNotification());
    discordCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setDiscordNotification(t1));
    });

    competitionsCheckbox.setSelected(notificationSettings.isCompetitionNotification());
    competitionsCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setCompetitionNotification(t1));
    });

    recordingStartCheckbox.setSelected(notificationSettings.isRecordingStartNotification());
    recordingStartCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setRecordingStartNotification(t1));
    });

    recordingEndCheckbox.setSelected(notificationSettings.isRecordingEndNotification());
    recordingEndCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setRecordingEndNotification(t1));
    });

    achievementsCheckbox.setSelected(notificationSettings.isAchievementsNotification());
    achievementsCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      save(s -> s.setAchievementsNotification(t1));
    });

    iScoredSettings.managedProperty().bindBidirectional(iScoredSettings.visibleProperty());
    iScoredSettings.setVisible(Features.ISCORED_ENABLED);
  }
}
