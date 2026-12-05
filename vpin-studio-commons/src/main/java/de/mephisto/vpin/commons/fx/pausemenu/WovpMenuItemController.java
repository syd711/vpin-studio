package de.mephisto.vpin.commons.fx.pausemenu;

import de.mephisto.vpin.commons.fx.pausemenu.model.PauseMenuItem;
import de.mephisto.vpin.commons.fx.widgets.WidgetWeeklyCompetitionScoreItemController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.connectors.wovp.models.WovpPlayer;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.competitions.CompetitionRepresentation;
import de.mephisto.vpin.restclient.competitions.CompetitionScore;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.wovp.ScoreSubmit;
import de.mephisto.vpin.restclient.wovp.WOVPSettings;
import javafx.animation.Transition;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.commons.fx.ServerFX.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class WovpMenuItemController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * 5 rows or 4 rows and the placeholder fit into the 386px high score list.
   */
  private static final int PLACEHOLDER_HEIGHT = 40;

  @FXML
  private ImageView sectionIcon;

  @FXML
  private Label nameLabel;

  @FXML
  private Label versionLabel;

  @FXML
  private Label authorsLabel;

  @FXML
  private Label errorMsg;

  @FXML
  private Label infoLabel;

  @FXML
  private VBox errorContainer;

  @FXML
  private Button submitBtn;

  @FXML
  private Button playerBtn;

  @FXML
  private Button rightBtn;

  @FXML
  private Button leftBtn;

  @FXML
  private VBox loadingIndicator;

  @FXML
  private BorderPane widgetPane;

  @FXML
  private Pane playerSelectorBox;

  @FXML
  private Pane scoresBox;

  @FXML
  private Pane scoresLoader;

  @FXML
  private Label noScoresLabel;

  @FXML
  private TextField messageText;

  @FXML
  private ImageView screenshotView;

  private static List<WovpPlayer> players;
  private WovpPlayer wovpPlayer;
  private int playerSelectionIndex = 0;
  private volatile long activePlayerId = -1;
  private static Image screenshotImage;
  private Transition submitBlink;
  private PauseMenuItem pauseMenuItem;
  private GameRepresentation game;

  /**
   * Only the result of the latest score request is shown, older ones may arrive later (player switch, submit).
   */
  private int scoresRequestId = 0;

  public void setData(GameRepresentation game, PauseMenuItem pauseMenuItem, VpsTable tableById, Image sectionImage) {
    this.game = game;
    this.nameLabel.setText(game.getGameDisplayName());
    this.versionLabel.setVisible(false);
    this.authorsLabel.setVisible(false);

    this.sectionIcon.setImage(sectionImage);

    // when game is mapped to VPS Table
    if (tableById != null) {
      String extVersion = game.getExtTableVersionId();
      VpsTableVersion version = tableById.getTableVersionById(extVersion);
      if (version != null) {
        this.versionLabel.setText(version.getComment());
        List<String> authors = version.getAuthors();
        if (authors != null && !authors.isEmpty()) {
          this.authorsLabel.setText(String.join(", ", authors));
          this.authorsLabel.setVisible(true);
        }
      }
      else {
        this.versionLabel.setText(tableById.getManufacturer() + " (" + tableById.getYear() + ")");
        this.versionLabel.setVisible(true);
        List<String> designers = tableById.getDesigners();
        if (designers != null && !designers.isEmpty()) {
          this.authorsLabel.setText(String.join(", ", designers));
        }
      }
    }

    loadingIndicator.setVisible(true);


    messageText.managedProperty().bindBidirectional(messageText.visibleProperty());
    JFXFuture.supplyAsync(() -> {
      return client.getPreferenceService().getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
    }).thenAcceptLater((settings) -> {
      messageText.setVisible(settings.isAllowAdditionalInput());
    });


    //read on every pause: the players and their API keys may have changed, the server answers from its cache
    JFXFuture.supplyAsync(() -> {
      PlayerRepresentation active = client.getPlayerService().getActivePlayer();
      activePlayerId = active != null ? active.getId() : -1;
      return client.getWovpService().getPlayers();
    }).thenAcceptLater(players -> {
      WovpMenuItemController.players = players;
      if (players.isEmpty()) {
        loadingIndicator.setVisible(false);
        errorContainer.setVisible(true);
        errorMsg.setText(Messages.get("pausemenu.wovp_menu_item.no_players"));
        submitBtn.setVisible(false);
        playerSelectorBox.setVisible(false);
        return;
      }
      //keep the selected player if it is still there, else the account of the active player
      int index = this.wovpPlayer != null ? players.indexOf(this.wovpPlayer) : -1;
      for (int i = 0; index < 0 && i < players.size(); i++) {
        Long studioPlayerId = players.get(i).getStudioPlayerId();
        if (studioPlayerId != null && studioPlayerId == activePlayerId) {
          index = i;
        }
      }
      playerSelectionIndex = Math.max(index, 0);
      this.wovpPlayer = players.get(playerSelectionIndex);
      leftBtn.setVisible(playerSelectionIndex > 0);
      this.playerSelectorBox.setVisible(players.size() > 1);
      this.rightBtn.setVisible(playerSelectionIndex + 1 < players.size());

      if (this.playerSelectorBox.isVisible()) {
        activate(this.playerBtn, this.submitBtn);
        activate(this.leftBtn, this.submitBtn);
        activate(this.rightBtn, this.submitBtn);
      }

      refreshScores(pauseMenuItem);
      refreshViewForPlayer();
    });
  }

  private void refreshScores(PauseMenuItem pauseMenuItem) {
    this.pauseMenuItem = pauseMenuItem;
    int requestId = ++scoresRequestId;
    //the current rows stay (dimmed) until the new ones are there, so the list keeps its size
    scoresLoader.setVisible(true);
    scoresBox.setOpacity(scoresBox.getChildren().isEmpty() ? 1 : 0.3);
    noScoresLabel.setVisible(false);

    JFXFuture.supplyAsync(() -> {
      CompetitionRepresentation competition = pauseMenuItem.getCompetition();
      return client.getCompetitionService().getWeeklyCompetitionScores(competition.getUuid());
    }).thenAcceptLater(weeklyCompetitionScores -> {
      if (requestId != scoresRequestId) {
        return;
      }
      scoresLoader.setVisible(false);
      scoresBox.setOpacity(1);
      if (weeklyCompetitionScores.isEmpty() && !scoresBox.getChildren().isEmpty()) {
        //WOVP may not have answered (e.g. right after a submit), the last list is better than none
        LOG.warn("No WOVP scores returned for \"{}\", keeping the previous list.", game.getGameDisplayName());
        return;
      }

      List<Pane> children = new ArrayList<>();
      try {
        Optional<CompetitionScore> myScore = Optional.empty();
        if (wovpPlayer != null) {
          myScore = weeklyCompetitionScores.stream().filter(s -> s.getUserId() != null && s.getUserId().equalsIgnoreCase(wovpPlayer.getId())).findFirst();
        }
        int myScoreIndex = -1;
        if (myScore.isPresent()) {
          myScoreIndex = weeklyCompetitionScores.indexOf(myScore.get());
        }

        for (CompetitionScore score : weeklyCompetitionScores) {
          Pane row = createScoreItem(score);
          children.add(row);

          if (children.size() == 2 && myScoreIndex > children.size()) {
            children.add(getPlaceholder());
            if (myScoreIndex - 1 != 2) {
              children.add(createScoreItem(weeklyCompetitionScores.get(myScoreIndex - 1)));
            }
            children.add(createScoreItem(weeklyCompetitionScores.get(myScoreIndex)));
            break;
          }

          if (children.size() > 4) {
            break;
          }
        }
      }
      catch (IOException e) {
        LOG.error("Failed to load competition score panel: {}", e.getMessage(), e);
      }

      scoresBox.getChildren().setAll(children);
      noScoresLabel.setVisible(children.isEmpty());
    }).onErrorLater(ex -> {
      LOG.error("Failed to load competition scores: {}", ex.getMessage(), ex);
      if (requestId == scoresRequestId) {
        scoresLoader.setVisible(false);
        scoresBox.setOpacity(1);
        noScoresLabel.setVisible(scoresBox.getChildren().isEmpty());
      }
    });
  }

  @NonNull
  private static BorderPane createScoreItem(CompetitionScore score) throws IOException {
    FXMLLoader loader = new FXMLLoader(WidgetWeeklyCompetitionScoreItemController.class.getResource("widget-weekly-competition-score-item.fxml"));
    loader.setResources(Messages.getBundle());
    BorderPane row = loader.load();
    WidgetWeeklyCompetitionScoreItemController controller = loader.getController();
    //fixed size: the item FXML uses its pref size as min size, long names or late loaded avatars would resize the list
    row.setMinWidth(0);
    row.setMaxWidth(Double.MAX_VALUE);
    row.setMinHeight(WidgetWeeklyCompetitionScoreItemController.COMPACT_ROW_HEIGHT);
    row.setPrefHeight(WidgetWeeklyCompetitionScoreItemController.COMPACT_ROW_HEIGHT);
    row.setMaxHeight(WidgetWeeklyCompetitionScoreItemController.COMPACT_ROW_HEIGHT);
    controller.setCompact();
    controller.setData(score);
    return row;
  }

  private void activate(Button b1, Button b2) {
    b1.getStyleClass().remove("default-button");
    b1.getStyleClass().add("submit-button");

    b2.getStyleClass().removeAll("submit-button");
    b2.getStyleClass().add("default-button");
  }

  private void refreshViewForPlayer() {
    submitBtn.setDisable(true);
    loadingIndicator.setVisible(true);
    errorContainer.setVisible(false);
    errorMsg.setText("");

    playerBtn.setText(Messages.get("pausemenu.wovp_menu_item.player_button", playerSelectionIndex + 1, wovpPlayer.getName()));

    JFXFuture.supplyAsync(() -> {
      ScoreSubmit scoreSubmit = client.getCompetitionService().submitScore(wovpPlayer, messageText.getText(), true, game.getId());
      //loaded once per pause, an unread stream would keep the server request open until its timeout
      if (screenshotImage == null) {
        try (InputStream screenshot = client.getScreenshot()) {
          if (screenshot != null) {
            screenshotImage = new Image(screenshot);
          }
        }
        catch (IOException e) {
          LOG.warn("Failed to read screenshot: {}", e.getMessage());
        }
      }
      return scoreSubmit;
    }).thenAcceptLater(result -> {
      loadingIndicator.setVisible(false);
      screenshotView.setImage(screenshotImage);

      submitBtn.setDisable(false);
      submitBtn.setVisible(result.getErrorMessage() == null);

      if (result.getErrorMessage() != null) {
        errorContainer.setVisible(true);
        errorMsg.setText(result.getErrorMessage());
      }
    }).onErrorLater(ex -> {
      loadingIndicator.setVisible(false);
      submitBtn.setDisable(false);
      submitBtn.setVisible(false);
      errorContainer.setVisible(true);
      errorMsg.setText(Messages.get("pausemenu.wovp_menu_item.failed_to_connect_to_world_of_vpin", ex.getMessage()));
    });
  }

  public boolean right() {
    if (submitBtn.isDisabled() || isActive(submitBtn) || !submitBtn.isVisible() || players == null || players.size() <= 1) {
      return false;
    }
    if ((playerSelectionIndex + 1) < players.size()) {
      playerSelectionIndex++;
      leftBtn.setVisible(true);
      rightBtn.setVisible(playerSelectionIndex + 1 != players.size());
      wovpPlayer = players.get(playerSelectionIndex);
      refreshViewForPlayer();
      refreshScores(pauseMenuItem);
      return true;
    }

    rightBtn.setVisible(false);
    return false;
  }

  public boolean left() {
    if (submitBtn.isDisabled() || isActive(submitBtn) || !submitBtn.isVisible() || players == null || players.size() <= 1) {
      return false;
    }
    if (playerSelectionIndex > 0) {
      playerSelectionIndex--;
      rightBtn.setVisible(true);
      leftBtn.setVisible(playerSelectionIndex != 0);
      wovpPlayer = players.get(playerSelectionIndex);
      refreshViewForPlayer();
      refreshScores(pauseMenuItem);
      return true;
    }

    leftBtn.setVisible(false);
    return false;
  }

  public void enter() {
    if (submitBtn.isDisabled() || !submitBtn.isVisible()) {
      return;
    }

    if (isActive(playerBtn)) {
      activate(this.submitBtn, this.playerBtn);
      activate(this.submitBtn, this.rightBtn);
      activate(this.submitBtn, this.leftBtn);
      return;
    }

    if (!isActive(submitBtn)) {
      return;
    }

    Transition blink = TransitionUtil.createBlink(submitBtn);
    submitBlink = blink;
    blink.play();

    submitBtn.setText(Messages.get("pausemenu.wovp_menu_item.sending_highscores"));
    submitBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> {
      return client.getCompetitionService().submitScore(wovpPlayer, messageText.getText(), false);
    }).thenAcceptLater((result) -> {
      blink.stop();
      submitBtn.setVisible(true);
      if (result.getErrorMessage() != null) {
        submitBtn.setVisible(false);
        playerSelectorBox.setVisible(false);
        errorContainer.setVisible(true);
        errorMsg.setText(result.getErrorMessage());
      }
      else {
        submitBtn.setText(Messages.get("pausemenu.wovp_menu_item.your_highscore_has_been_submitted"));
        //WOVP lists the score only after it has read it from the screenshot
        infoLabel.setText(Messages.get("pausemenu.wovp_menu_item.score_review_hint"));
      }

      JFXFuture.supplyAsync(() -> {
        try {
          Thread.sleep(2000);
        }
        catch (InterruptedException e) {
          //ignore
        }
        return true;
      }).thenAcceptLater((b) -> {
        refreshScores(pauseMenuItem);
      });
    }).onErrorLater(ex -> {
      blink.stop();
      submitBtn.setVisible(false);
      playerSelectorBox.setVisible(false);
      errorContainer.setVisible(true);
      errorMsg.setText(Messages.get("pausemenu.wovp_menu_item.failed_to_connect_to_world_of_vpin", ex.getMessage()));
    });
  }

  private boolean isActive(Button submitBtn) {
    return submitBtn.getStyleClass().contains("submit-button");
  }

  public void reset() {
    //the blink is endless and would keep the JavaFX animation timer busy after the menu has been closed
    if (submitBlink != null) {
      submitBlink.stop();
      submitBlink = null;
    }
    screenshotImage = null;
    //reload the players on next open, the API key order may have changed
    players = null;
  }

  private Pane getPlaceholder() {
    Label label1 = new Label(".  .");
    label1.setWrapText(true);
    label1.setMaxWidth(3);
    label1.getStyleClass().add("default-title");

    VBox ph = new VBox();
    ph.setAlignment(Pos.CENTER);
    ph.getChildren().addAll(label1);
    ph.setMinHeight(PLACEHOLDER_HEIGHT);
    ph.setPrefHeight(PLACEHOLDER_HEIGHT);
    ph.setMaxHeight(PLACEHOLDER_HEIGHT);
    return ph;
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    scoresLoader.setVisible(true);
    noScoresLabel.setVisible(false);

    playerSelectorBox.managedProperty().bindBidirectional(playerSelectorBox.visibleProperty());
    playerSelectorBox.setVisible(false);
    leftBtn.setVisible(false);

    playerBtn.managedProperty().bindBidirectional(playerBtn.visibleProperty());
    loadingIndicator.managedProperty().bindBidirectional(loadingIndicator.visibleProperty());
    authorsLabel.managedProperty().bindBidirectional(authorsLabel.visibleProperty());
    versionLabel.managedProperty().bindBidirectional(versionLabel.visibleProperty());
    errorContainer.managedProperty().bindBidirectional(errorContainer.visibleProperty());

    errorContainer.setVisible(false);
  }
}
