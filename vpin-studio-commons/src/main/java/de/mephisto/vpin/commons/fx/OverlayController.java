package de.mephisto.vpin.commons.fx;

import de.mephisto.vpin.commons.fx.widgets.WidgetCompetitionController;
import de.mephisto.vpin.commons.fx.widgets.WidgetExternalPageController;
import de.mephisto.vpin.commons.fx.widgets.WidgetLatestScoresController;
import de.mephisto.vpin.commons.fx.widgets.WidgetPlayerRankController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.preferences.OverlaySettings;
import de.mephisto.vpin.restclient.representations.PreferenceEntryRepresentation;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Screen;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ResourceBundle;

public class OverlayController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private StackPane rootStack;

  @FXML
  private Label titleLabel;

  @FXML
  private WidgetCompetitionController offlineCompetitionController; //fxml magic! Not unused -> id + "Controller"

  @FXML
  private WidgetLatestScoresController latestScoresController; //fxml magic! Not unused -> id + "Controller"

  @FXML
  private WidgetPlayerRankController playersController; //fxml magic! Not unused -> id + "Controller"

  @FXML
  private WidgetExternalPageController externalPageController; //fxml magic! Not unused -> id + "Controller"

  // Add a public no-args constructor
  public OverlayController() {
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {

  }

  /**
   * Loads the data of all widgets, the server requests are made off the FX thread.
   */
  public void refreshData(OverlaySettings overlaySettings, Screen screen) {
    if (ServerFX.isPortrait(screen)) {
      rootStack.setRotate(0);
    }

    LOG.info("Refreshing overlay.");
    JFXFuture.supplyAsync(() -> {
      PreferenceEntryRepresentation systemName = ServerFX.client.getPreferenceService().getPreference(PreferenceNames.SYSTEM_NAME);
      String name = systemName != null ? systemName.getValue() : null;
      if (StringUtils.isEmpty(name) || name.equals("null")) {
        name = UIDefaults.VPIN_NAME;
      }
      return name;
    }).thenAcceptLater(name -> titleLabel.setText(name))
      .onErrorLater(e -> LOG.error("Failed to load system name: {}", e.getMessage()));

    if (offlineCompetitionController != null) {
      offlineCompetitionController.setCompetitionType(CompetitionType.OFFLINE);
      JFXFuture.supplyAsync(() -> ServerFX.client.getCompetitionService().getActiveCompetition(CompetitionType.OFFLINE))
          .thenAcceptLater(c -> offlineCompetitionController.refresh(c))
          .onErrorLater(e -> LOG.error("Failed to load active competition: {}", e.getMessage()));
    }

    if (latestScoresController != null) {
      latestScoresController.refresh(ServerFX.getLongSide(screen));
    }

    if (externalPageController != null) {
      externalPageController.load(overlaySettings.getPageUrl());
    }

    if (playersController != null) {
      playersController.refresh();
    }
  }

  /**
   * Called before the overlay is hidden or replaced.
   */
  public void dispose() {
    if (externalPageController != null) {
      externalPageController.dispose();
    }
  }
}
