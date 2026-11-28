package de.mephisto.vpin.commons.fx.widgets;

import de.mephisto.vpin.commons.fx.LoadingOverlayController;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.connectors.iscored.GameRoom;
import de.mephisto.vpin.connectors.iscored.IScored;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.PaginatedTableScoreDetails;
import de.mephisto.vpin.connectors.mania.model.TableScoreDetails;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.competitions.CompetitionRepresentation;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreSummaryRepresentation;
import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.commons.fx.ServerFX.client;
import static de.mephisto.vpin.commons.utils.WidgetFactory.getCompetitionScoreFont;

public class WidgetCompetitionSummaryController extends WidgetController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Label competitionLabel;

  @FXML
  private StackPane competitionStack;

  @FXML
  private ImageView competitionWheelImage;

  @FXML
  private Label tableNameLabel;

  @FXML
  private HBox topBox;

  @FXML
  private BorderPane loadingPane;

  @FXML
  private LoadingOverlayController loadingPaneController;

  @FXML
  private BorderPane emptyPanel;

  @FXML
  private Label durationLabel;

  @FXML
  private Label name1;

  @FXML
  private Label name2;

  @FXML
  private Label name3;

  @FXML
  private Label name4;

  @FXML
  private Label name5;

  @FXML
  private Label firstLabel;

  @FXML
  private Label secondLabel;

  @FXML
  private Label thirdLabel;

  @FXML
  private Label fourthLabel;

  @FXML
  private Label fifthLabel;

  @FXML
  private Label scoreLabel1;

  @FXML
  private Label scoreLabel2;

  @FXML
  private Label scoreLabel3;

  @FXML
  private Label scoreLabel4;

  @FXML
  private Label scoreLabel5;

  private Label emptylabel;

  // Add a public no-args constructor
  public WidgetCompetitionSummaryController() {
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    competitionWheelImage.managedProperty().bindBidirectional(competitionWheelImage.visibleProperty());
    competitionStack.setStyle(" -fx-border-radius: 6 6 6 6;\n" +
        "    -fx-border-style: solid solid solid solid;\n" +
        "    -fx-border-color: #111111;\n" +
        "    -fx-background-color: #111111;\n" +
        "    -fx-background-radius: 6;" +
        "    -fx-border-width: 1;");

    // the competition background image is set as a plain BackgroundImage which ignores the radius
    Rectangle clip = new Rectangle();
    clip.setArcWidth(12);
    clip.setArcHeight(12);
    clip.widthProperty().bind(competitionStack.widthProperty());
    clip.heightProperty().bind(competitionStack.heightProperty());
    competitionStack.setClip(clip);

    emptylabel = new Label("");
    emptylabel.getStyleClass().add("preference-description");
    emptylabel.setPadding(new Insets(100, 0, 120, 40));
    competitionStack.getChildren().add(emptylabel);

    emptylabel.setVisible(false);
    emptyPanel.setVisible(false);
    topBox.setVisible(false);
    loadingPaneController.setLoadingMessage(Messages.get("players.widget_highscore.loading"));
    loadingPane.setVisible(true);

    scoreLabel1.setFont(getCompetitionScoreFont());
    scoreLabel2.setFont(getCompetitionScoreFont());
    scoreLabel3.setFont(getCompetitionScoreFont());
    scoreLabel4.setFont(getCompetitionScoreFont());
    scoreLabel5.setFont(getCompetitionScoreFont());
  }

  public void setCompetition(CompetitionType competitionType, CompetitionRepresentation competition) {
    if (competition == null) {
      if (competitionType.equals(CompetitionType.OFFLINE)) {
        emptylabel.setText(Messages.get("widgets.widget_competition_summary.offline_empty_text"));
      }
      else if (competitionType.equals(CompetitionType.ISCORED)) {
        emptylabel.setText(Messages.get("widgets.widget_competition_summary.iscored_empty_text"));
      }
      else if (competitionType.equals(CompetitionType.MANIA)) {
        emptylabel.setText(Messages.get("widgets.widget_competition_summary.mania_empty_text"));
      }
      else {
        emptylabel.setText(Messages.get("widgets.widget_competition_summary.offline_empty_text"));
      }
      durationLabel.setText("");
      emptylabel.setVisible(true);
      topBox.setVisible(false);
      loadingPane.setVisible(false);
      return;
    }

    emptylabel.setVisible(false);

    GameRepresentation competedGame = null;
    if (competitionType.equals(CompetitionType.ISCORED)) {
      competedGame = client.getGameService().getGameByVpsTable(competition.getVpsTableId(), competition.getVpsTableVersionId());
    }
    else {
      competedGame = client.getGameService().getGame(competition.getGameId());
    }

    if (competedGame != null) {
      durationLabel.setText(Messages.get("widgets.widget_competition_summary.duration", DateUtil.formatDuration(competition.getStartDate(), competition.getEndDate())));
      tableNameLabel.setText(competedGame.getGameDisplayName());
    }
    else {
      LOG.error("No game found for " + competition);
      topBox.setVisible(false);
      loadingPane.setVisible(false);
      emptyPanel.setVisible(true);
      return;
    }


    competitionLabel.setText(competition.getName());

    name1.setText("-");
    name2.setText("-");
    name3.setText("-");
    name4.setText("-");
    name5.setText("-");

    scoreLabel1.setText("0");
    scoreLabel2.setText("0");
    scoreLabel3.setText("0");
    scoreLabel4.setText("0");
    scoreLabel5.setText("0");

    final GameRepresentation game = competedGame;
    JFXFuture.supplyAsync(() -> {
      ScoreSummaryRepresentation scoreSummary = null;
      if (competitionType.equals(CompetitionType.ISCORED)) {
        GameRoom gameRoom = IScored.getGameRoom(competition.getUrl(), false);
        if (gameRoom != null) {
          scoreSummary = ScoreSummaryRepresentation.forGameRoom(gameRoom, competition.getVpsTableId(), competition.getVpsTableVersionId());
        }
      }
      else if (competitionType.equals(CompetitionType.MANIA)) {
        String extTableId = game.getExtTableId();
        if (!StringUtils.isEmpty(extTableId)) {
          PaginatedTableScoreDetails highscoresByTable = ServerFX.maniaClient.getHighscoreClient().getHighscoresByTable(extTableId);
          scoreSummary = fromManiaScores(highscoresByTable.getData());
        }
        else {
          scoreSummary = new ScoreSummaryRepresentation();
        }
      }
      else {
        scoreSummary = client.getCompetitionService().getCompetitionScore(competition.getId());
      }
      return scoreSummary;
    }).thenAcceptLater((latestCompetitionScore) -> {
      Image wheel = new Image(ServerFX.class.getResourceAsStream("avatar-blank.png"));
      competitionWheelImage.setImage(wheel);

      LOG.info("Loaded score summary: {}", latestCompetitionScore);
      if (latestCompetitionScore != null && !latestCompetitionScore.getScores().isEmpty()) {
        emptyPanel.setVisible(false);
        List<ScoreRepresentation> scores = latestCompetitionScore.getScores();

        int index = 0;
        ScoreRepresentation score1 = scores.get(index);
        name1.setText(formatScoreText(score1));
        scoreLabel1.setText(score1.getFormattedScore());

        index++;
        if (index < scores.size()) {
          ScoreRepresentation score2 = scores.get(index);
          name2.setText(formatScoreText(score2));
          scoreLabel2.setText(score2.getFormattedScore());
        }

        index++;
        if (index < scores.size()) {
          ScoreRepresentation score3 = scores.get(index);
          name3.setText(formatScoreText(score3));
          scoreLabel3.setText(score3.getFormattedScore());
        }

        index++;
        if (index < scores.size()) {
          ScoreRepresentation score4 = scores.get(index);
          name4.setText(formatScoreText(score4));
          scoreLabel4.setText(score4.getFormattedScore());
        }

        index++;
        if (index < scores.size()) {
          ScoreRepresentation score5 = scores.get(index);
          name5.setText(formatScoreText(score5));
          scoreLabel5.setText(score5.getFormattedScore());
        }

        JFXFuture.supplyAsync(() -> {
          return client.getFrontendService().getFrontendMedia(game.getId());
        }).thenAcceptLater((frontendMedia) -> {
          FrontendMediaItemRepresentation item = frontendMedia.getDefaultMediaItem(VPinScreen.Wheel);
          if (item != null) {
            if (competition.getType().equalsIgnoreCase(CompetitionType.MANIA.name())) {
              InputStream imageInput = getWheelImage(client, game.getExtTableId());
              Image image = new Image(imageInput);
              competitionWheelImage.setImage(image);
            }
            else {
              ByteArrayInputStream gameMediaItem = client.getWheelIcon(game.getId(), false);
              Image image = new Image(gameMediaItem);
              competitionWheelImage.setImage(image);
            }
          }

          if (competitionType.equals(CompetitionType.ISCORED)) {
            durationLabel.setText(Messages.get("widgets.widget_competition_summary.iscored_subscription"));
            tableNameLabel.setText(Messages.get("widgets.widget_competition_summary.top_scores"));
          }
          else if (competitionType.equals(CompetitionType.MANIA)) {
            durationLabel.setText("");
            tableNameLabel.setText(Messages.get("widgets.widget_competition_summary.top5_scores"));
          }

          loadingPane.setVisible(false);
        });
      }
      else {
        loadingPane.setVisible(false);
      }

      topBox.setVisible(true);
      InputStream competitionBackground = client.getCompetitionService().getCompetitionBackground(game.getId());
      if (competitionBackground != null) {
        Image image = new Image(competitionBackground);
        BackgroundImage myBI = new BackgroundImage(image,
            BackgroundRepeat.NO_REPEAT, BackgroundRepeat.NO_REPEAT, BackgroundPosition.DEFAULT,
            BackgroundSize.DEFAULT);
        topBox.setBackground(new Background(myBI));
        emptyPanel.setVisible(false);
      }

    });
  }

  public void setFontSize(int size) {
    String style = "-fx-font-size:" + size + "px;";
    name1.setStyle(style);
    name2.setStyle(style);
    name3.setStyle(style);
    name4.setStyle(style);
    name5.setStyle(style);

    scoreLabel1.setStyle(style);
    scoreLabel2.setStyle(style);
    scoreLabel3.setStyle(style);
    scoreLabel4.setStyle(style);
    scoreLabel5.setStyle(style);

    name1.setStyle(style);
    name2.setStyle(style);
    name3.setStyle(style);
    name4.setStyle(style);
    name5.setStyle(style);
  }

  private String formatScoreText(ScoreRepresentation score) {
    String name = score.getPlayerInitials();
    if (score.getPlayer() != null) {
      name = score.getPlayer().getName();
    }

    while (name.length() < 40) {
      name += " ";
    }

    return name;
  }


  @NonNull
  public static ScoreSummaryRepresentation fromManiaScores(List<TableScoreDetails> scoreDetails) {
    ScoreSummaryRepresentation summary = new ScoreSummaryRepresentation();
    summary.setScores(new ArrayList<>());
    int pos = 1;
    for (TableScoreDetails maniaScore : scoreDetails) {
      ScoreRepresentation score = new ScoreRepresentation();
      score.setScore(maniaScore.getScore());
      score.setPosition(pos);
      score.setCreatedAt(maniaScore.getCreationDate().toInstant());
      score.setPlayerInitials(maniaScore.getInitials());

      Account accountByUuid = ServerFX.maniaClient.getAccountClient().getAccountByUuid(maniaScore.getAccountUUID());
      if (accountByUuid != null) {
        score.setPlayerInitials(accountByUuid.getDisplayName());
      }
      summary.getScores().add(score);

      pos++;
      if (pos > 5) {
        break;
      }
    }
    return summary;
  }


  public static InputStream getWheelImage(VPinStudioClient client, String vpsTableId) {
    return client.getPersistentCachedUrlImage("mania", "https://vpin-mania.net/wheels/" + vpsTableId + ".png");
  }
}