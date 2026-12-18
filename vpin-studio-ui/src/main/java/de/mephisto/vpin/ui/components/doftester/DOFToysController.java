package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doftester.DOFTesterSettings;
import de.mephisto.vpin.restclient.doftester.DOFToy;
import de.mephisto.vpin.restclient.doftester.ToySummary;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import de.mephisto.vpin.ui.util.Captions;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class DOFToysController implements Initializable {

  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private GameRepresentation selectedGame;
  private String setupError;

  @FXML
  private VBox root;

  @FXML
  private Label titleLabel;

  @FXML
  private Label romLabel;

  @FXML
  private Label engineLabel;

  @FXML
  private HBox settingsError;

  @FXML
  private Label settingsErrorText;

  @FXML
  private HBox emptyState;

  @FXML
  private Label emptyTitle;

  @FXML
  private Label emptyText;

  @FXML
  private VBox toysSection;

  @FXML
  private Label toyCountLabel;

  @FXML
  private VBox toyList;

  @FXML
  private VBox eventsSection;

  @FXML
  private FlowPane eventList;

  @FXML
  private void onDOFSettings() {
    PreferencesController.open("dof");
  }

  /**
   * @param setupError the reason why no toys can be tested or null if DOF is set up
   */
  public void setSetupError(@Nullable String setupError) {
    this.setupError = setupError;
    settingsErrorText.setText(setupError);
    selectTable(selectedGame);
  }

  public void selectTable(@Nullable GameRepresentation game) {
    selectedGame = game;
    titleLabel.setText(game != null ? game.getGameDisplayName() : "-");
    romLabel.setText(game != null && !StringUtils.isEmpty(game.getRom()) ? game.getRom() : "-");
    AchievementsUI.show(engineLabel, false);

    AchievementsUI.show(settingsError, setupError != null);
    AchievementsUI.show(toysSection, false);
    AchievementsUI.show(eventsSection, false);
    AchievementsUI.show(emptyState, setupError == null && game == null);
    AchievementsUI.show(emptyTitle, false);
    emptyText.setText(Messages.get("components.doftester.dof_toys.select_table"));

    if (setupError == null && game != null) {
      JFXFuture.supplyAsync(() -> client.getDofTesterService().getToys(game.getId())).thenAcceptLater(toys -> {
        // the selection may have changed in the meantime
        if (game == selectedGame && setupError == null) {
          showEngine(toys);
          if (toys.getError() != null) {
            // the DOF of this table can't be used, e.g. the libdof of its VPX emulator is missing
            settingsErrorText.setText(toys.getError());
            AchievementsUI.show(settingsError, true);
            AchievementsUI.show(emptyState, false);
          }
          else {
            showToys(game, toys);
          }
        }
      });
    }
  }

  /**
   * The table is tested with the DOF it is played with: the DOF plugin of its VPX emulator or the DirectOutput Framework.
   */
  private void showEngine(@NonNull ToySummary toys) {
    engineLabel.setText(toys.getLibDofEmulator() != null
        ? Messages.get("components.doftester.dof_toys.engine_libdof", toys.getLibDofEmulator())
        : Messages.get("components.doftester.dof_toys.engine_directoutput"));
    AchievementsUI.show(engineLabel, true);
  }

  private void showToys(@NonNull GameRepresentation game, @NonNull ToySummary toys) {
    boolean mapped = toys.isDofMapped();
    boolean hasEvents = !mapped && !toys.getToys().isEmpty();
    AchievementsUI.show(toysSection, mapped);
    AchievementsUI.show(eventsSection, hasEvents);
    AchievementsUI.show(emptyState, !mapped);
    AchievementsUI.show(emptyTitle, true);

    toyList.getChildren().clear();
    eventList.getChildren().clear();
    if (mapped) {
      toyCountLabel.setText(String.valueOf(toys.getToys().size()));
      // one shared instance, so that the rows do not overwrite each other's durations
      DOFTesterSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.DOF_TESTER_SETTINGS, DOFTesterSettings.class);
      toys.getToys().forEach(toy -> addToy(game, toy, settings));
    }
    else {
      emptyText.setText(Messages.get(hasEvents
          ? "components.doftester.dof_toys.the_following_events_have_been_extracted"
          : "components.doftester.dof_toys.no_toys"));
      toys.getToys().forEach(event -> addEvent(event.getName()));
    }
  }

  private void addToy(@NonNull GameRepresentation game, @NonNull DOFToy toy, @NonNull DOFTesterSettings settings) {
    try {
      FXMLLoader loader = new FXMLLoader(ToyContainerController.class.getResource("toy-container.fxml"));
      loader.setResources(Messages.getBundle());
      Node row = loader.load();
      ToyContainerController controller = loader.getController();
      controller.setData(game, toy, settings);
      toyList.getChildren().add(row);
    }
    catch (IOException e) {
      LOG.error("Failed to load toy container: {}", e.getMessage(), e);
    }
  }

  private void addEvent(@NonNull String name) {
    Label label = new Label(name);
    label.getStyleClass().addAll("sm-pill", "sm-pill-unknown");
    eventList.getChildren().add(label);
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    Captions.upperCase(root);
    selectTable(null);
  }
}
