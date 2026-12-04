package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doftester.DOFTesterSettings;
import de.mephisto.vpin.restclient.doftester.DOFToy;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import org.jspecify.annotations.NonNull;

import static de.mephisto.vpin.ui.Studio.client;

public class ToyContainerController {

  @FXML
  private HBox root;

  @FXML
  private Label nameLabel;

  @FXML
  private Label alsoTriggeredLabel;

  @FXML
  private Label eventLabel;

  @FXML
  private Button testBtn;

  private GameRepresentation game;
  private DOFToy toy;

  @FXML
  private void onTest() {
    setTesting(true);
    JFXFuture.supplyAsync(() -> {
      DOFTesterSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.DOF_TESTER_SETTINGS, DOFTesterSettings.class);
      return client.getDofTesterService().testToy(game.getId(), toy.getName(), settings.getTestDuration());
    }).thenAcceptLater(result -> {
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

  public void setData(@NonNull GameRepresentation game, @NonNull DOFToy toy) {
    this.game = game;
    this.toy = toy;

    nameLabel.setText(toy.getName());
    eventLabel.setText(toy.getEvent());
    alsoTriggeredLabel.setText(Messages.get("components.doftester.toy_container.also_triggered", String.join(", ", toy.getAlsoTriggered())));
    AchievementsUI.show(alsoTriggeredLabel, !toy.getAlsoTriggered().isEmpty());
  }
}
