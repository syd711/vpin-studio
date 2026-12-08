package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.doftester.DOFTesterSettings;
import de.mephisto.vpin.restclient.doftester.DOFToy;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.HBox;
import org.jspecify.annotations.NonNull;

import static de.mephisto.vpin.ui.Studio.client;

public class ToyContainerController {

  private static final Debouncer debouncer = new Debouncer();

  @FXML
  private HBox root;

  @FXML
  private Label nameLabel;

  @FXML
  private Label alsoTriggeredLabel;

  @FXML
  private Label eventLabel;

  @FXML
  private Spinner<Integer> durationSpinner;

  @FXML
  private Button testBtn;

  private GameRepresentation game;
  private DOFToy toy;

  @FXML
  private void onTest() {
    setTesting(true);
    int duration = durationSpinner.getValue();
    JFXFuture.supplyAsync(() -> client.getDofTesterService().testToy(game.getId(), toy.getName(), duration)).thenAcceptLater(result -> {
      setTesting(false);
      if (!result.isOk()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), result.getMessage());
      }
    });
  }

  private void setTesting(boolean testing) {
    testBtn.setDisable(testing);
    AchievementsUI.selectRow(root, testing);
  }

  /**
   * @param settings shared by all rows, the duration is remembered per toy name
   */
  public void setData(@NonNull GameRepresentation game, @NonNull DOFToy toy, @NonNull DOFTesterSettings settings) {
    this.game = game;
    this.toy = toy;

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(
        DOFTesterSettings.MIN_DURATION, DOFTesterSettings.MAX_DURATION, settings.getToyDuration(toy.getName()), 10);
    durationSpinner.setValueFactory(factory);
    factory.valueProperty().addListener((obs, oldValue, newValue) -> {
      if (newValue != null) {
        settings.setToyDuration(toy.getName(), newValue);
        debouncer.debounce("dofTesterDuration", () -> client.getPreferenceService().setJsonPreference(settings), 300);
      }
    });

    nameLabel.setText(toy.getName());
    eventLabel.setText(toy.getEvent());
    alsoTriggeredLabel.setText(Messages.get("components.doftester.toy_container.also_triggered", String.join(", ", toy.getAlsoTriggered())));
    AchievementsUI.show(alsoTriggeredLabel, !toy.getAlsoTriggered().isEmpty());
  }
}
