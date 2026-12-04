package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doftester.DOFTesterSettings;
import de.mephisto.vpin.restclient.doftester.DOFToy;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToolBar;
import org.jspecify.annotations.NonNull;

import static de.mephisto.vpin.ui.Studio.client;

public class ToyContainerController {

  @FXML
  private Label nameLabel;

  @FXML
  private Label eventLabel;

  @FXML
  private ToolBar toolbar;

  @FXML
  private Button testBtn;

  private GameRepresentation game;
  private DOFToy toy;

  @FXML
  private void onTest() {
    testBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> {
      DOFTesterSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.DOF_TESTER_SETTINGS, DOFTesterSettings.class);
      return client.getDofTesterService().testToy(game.getId(), toy.getName(), settings.getTestDuration());
    }).thenAcceptLater(result -> {
      testBtn.setDisable(false);
      if (!result.isOk()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), result.getMessage());
      }
    });
  }

  public void setData(@NonNull GameRepresentation game, @NonNull DOFToy toy) {
    this.game = game;
    this.toy = toy;

    nameLabel.setText(toy.getName());

    boolean testable = toy.getEvent() != null;
    toolbar.setVisible(testable);
    eventLabel.setVisible(testable);
    eventLabel.setManaged(testable);
    if (testable) {
      eventLabel.setText(toy.getAlsoTriggered().isEmpty()
          ? Messages.get("components.doftester.toy_container.event", toy.getEvent())
          : Messages.get("components.doftester.toy_container.also_triggered", toy.getEvent(), String.join(", ", toy.getAlsoTriggered())));
    }
  }
}
