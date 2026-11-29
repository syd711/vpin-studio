package de.mephisto.vpin.commons.fx.widgets;

import de.mephisto.vpin.commons.fx.LoadingOverlayController;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreSummaryRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class WidgetLatestScoresController extends WidgetController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private VBox highscoreVBox;

  @FXML
  private BorderPane root;

  @FXML
  private Pane listRoot;

  @FXML
  private StackPane viewStack;

  private Parent loadingOverlay;

  // Add a public no-args constructor
  public WidgetLatestScoresController() {
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    try {
      FXMLLoader loader = new FXMLLoader(LoadingOverlayController.class.getResource("loading-overlay-plain.fxml"));
      loader.setResources(Messages.getBundle());
      loadingOverlay = loader.load();
      LoadingOverlayController ctrl = loader.getController();
      ctrl.setLoadingMessage(Messages.get("widgets.widget_latest_scores.loading_latest_scores"));
    }
    catch (IOException e) {
      LOG.error("Failed to load loading overlay: " + e.getMessage());
    }
  }

  /**
   * @param screenWidth the long side of the overlay screen in JavaFX pixels, decides how many scores fit
   */
  public void refresh(double screenWidth) {
    listRoot.setVisible(false);
    if (loadingOverlay != null && !viewStack.getChildren().contains(loadingOverlay)) {
      viewStack.getChildren().add(loadingOverlay);
    }

    double rowWidth = root.getPrefWidth() - 24;
    Thread thread = new Thread(() -> {
      int limit = 12;
      if (screenWidth > 2000 && screenWidth < 3000) {
        limit = 10;
      }
      else if (screenWidth <= 2000) {
        limit = 8;
      }

      final List<Node> scoresPanels = new ArrayList<>();
      try {
        ScoreSummaryRepresentation scoreSummary = ServerFX.client.getGameService().getRecentScores(limit);

        List<ScoreRepresentation> scores = scoreSummary != null ? scoreSummary.getScores() : List.of();
        for (ScoreRepresentation score : scores) {
          GameRepresentation game = ServerFX.client.getGameService().getGameCached(score.getGameId());
          if (game == null) {
            continue;
          }
          FrontendMediaRepresentation frontendMedia = ServerFX.client.getFrontendService().getFrontendMedia(score.getGameId());
          FXMLLoader loader = new FXMLLoader(WidgetLatestScoreItemController.class.getResource("widget-latest-score-item.fxml"));
          loader.setResources(Messages.getBundle());
          Pane row = loader.load();
          row.setPrefWidth(rowWidth);
          WidgetLatestScoreItemController controller = loader.getController();
          controller.setData(game, frontendMedia, score);
          scoresPanels.add(row);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to create widget: " + e.getMessage(), e);
      }

      if (scoresPanels.isEmpty()) {
        Label label = new Label("                            " + Messages.get("widgets.widget_latest_scores.no_highscore_placeholder"));
        label.setPadding(new Insets(80, 0, 0, 100));
        label.getStyleClass().add("preference-description");
        scoresPanels.add(label);
      }

      Platform.runLater(() -> {
        highscoreVBox.getChildren().setAll(scoresPanels);
        viewStack.getChildren().remove(loadingOverlay);
        listRoot.setVisible(true);
      });
    }, "Overlay Latest Scores");
    thread.setDaemon(true);
    thread.start();
  }
}
