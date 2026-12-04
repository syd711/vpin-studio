package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doftester.DOFTesterSettings;
import de.mephisto.vpin.restclient.doftester.DOFToy;
import de.mephisto.vpin.restclient.doftester.ToySummary;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.PreferencesController;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class DOFToysController implements Initializable {

  public static Debouncer debouncer = new Debouncer();

  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private GameRepresentation selectedGame;

  @FXML
  private VBox toyListPane;


  @FXML
  private Spinner<Integer> durationSpinner;

  public DOFToysController() {
  }

  @FXML
  private void onDOFSettings() {
    PreferencesController.open("dof");
  }

  public void selectTable(@Nullable GameRepresentation game) {
    toyListPane.getChildren().clear();
    selectedGame = game;

    if (game != null) {
      JFXFuture.supplyAsync(() -> client.getDofTesterService().getToys(game.getId())).thenAcceptLater(toys -> {
        // the selection may have changed in the meantime
        if (game == selectedGame) {
          showToys(game, toys);
        }
      });
    }
  }

  private void showToys(@NonNull GameRepresentation game, @NonNull ToySummary toys) {
    toyListPane.getChildren().clear();
    if (toys.getError() != null) {
      toyListPane.getChildren().add(createInfo(toys.getError()));
    }
    else if (!toys.isDofMapped()) {
      toyListPane.getChildren().add(createInfo(Messages.get("components.doftester.dof_toys.the_following_events_have_been_extracted")));
    }

    for (DOFToy toy : toys.getToys()) {
      try {
        FXMLLoader loader = new FXMLLoader(ToyContainerController.class.getResource("toy-container.fxml"));
        loader.setResources(Messages.getBundle());
        Pane root = loader.load();
        root.getStyleClass().add("dropin-menu-item");
        ToyContainerController controller = loader.getController();
        controller.setData(game, toy);

        toyListPane.getChildren().add(root);
      }
      catch (IOException e) {
        LOG.error("Failed to load toy container: {}", e.getMessage(), e);
      }
    }
  }

  private static VBox createInfo(@NonNull String text) {
    Label label = WidgetFactory.createDefaultLabel(text);
    label.getStyleClass().add("infoLabel");
    label.setWrapText(true);
    VBox info = new VBox(label);
    info.setPadding(new Insets(10, 12, 10, 12));
    info.getStyleClass().add("sm-inset");
    return info;
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    DOFTesterSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.DOF_TESTER_SETTINGS, DOFTesterSettings.class);

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(DOFTesterSettings.MIN_DURATION, DOFTesterSettings.MAX_DURATION, 200, 10);
    durationSpinner.setValueFactory(factory);
    factory.valueProperty().set(settings.getTestDuration());
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      debouncer.debounce("testDuration", () -> {
        settings.setTestDuration(t1);
        client.getPreferenceService().setJsonPreference(settings);
      }, 100);
    });
  }
}
