package de.mephisto.vpin.commons.fx.widgets;

import de.mephisto.vpin.commons.fx.LoadingOverlayController;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.ScoreGraphUtil;
import de.mephisto.vpin.restclient.assets.AssetRepresentation;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.competitions.CompetitionRepresentation;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.highscores.ScoreListRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreSummaryRepresentation;
import eu.hansolo.tilesfx.Tile;
import eu.hansolo.tilesfx.TileBuilder;
import eu.hansolo.tilesfx.events.TileEvt;
import eu.hansolo.tilesfx.tools.Rank;
import eu.hansolo.tilesfx.tools.Ranking;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DurationFormatUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.util.ResourceBundle;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class WidgetCompetitionController extends WidgetController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Label titleLabel;

  @FXML
  private VBox statsWidget;

  @FXML
  private VBox firstPlaceWidget;

  @FXML
  private VBox remainingTimeWidget;

  @FXML
  private BorderPane root;

  @FXML
  private BorderPane summaryBorderPane;

  private Tile highscoresGraphTile;
  private Tile countdownTile;
  private Tile turnoverTile;

  private CompetitionType competitionType = CompetitionType.OFFLINE;

  @FXML
  private StackPane viewStack;

  private Parent loadingOverlay;

  private WidgetCompetitionSummaryController summaryWidgetController;

  /** FX thread only */
  private int refreshRequest = 0;

  public WidgetCompetitionController() {
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    Image image = new Image(ServerFX.class.getResourceAsStream("avatar-blank.png"));

    Rank firstRank = new Rank(Ranking.FIRST, Tile.YELLOW_ORANGE);
    turnoverTile = TileBuilder.create().skinType(Tile.SkinType.TURNOVER)
        .title(Messages.get("widgets.widget_competition.first_place"))
        .prefWidth(Double.MAX_VALUE)
        .customDecimalFormatEnabled(true)
        .customDecimalFormat(new DecimalFormat("###,###,###"))
        .borderWidth(1)
        .borderColor(Color.web("#111111"))
        .text("")
        .decimals(0)
        .value(0)
        .unit("")
        .image(image)
        .text(Messages.get("widgets.widget_competition.first_place"))
        .animated(true)
        .checkThreshold(true)
        .onTileEvent(e -> {
          if (TileEvt.THRESHOLD_EXCEEDED == e.getEvtType()) {
            turnoverTile.setRank(firstRank);
            turnoverTile.setValueColor(firstRank.getColor());
            turnoverTile.setUnitColor(firstRank.getColor());
          }
          else if (TileEvt.THRESHOLD_UNDERRUN == e.getEvtType()) {
            turnoverTile.setRank(Rank.DEFAULT);
            turnoverTile.setValueColor(Tile.FOREGROUND);
            turnoverTile.setUnitColor(Tile.FOREGROUND);
          }
        })
        .threshold(70) // triggers the rotation effect
        .build();


    firstPlaceWidget.getChildren().add(turnoverTile);


    countdownTile = TileBuilder.create().skinType(Tile.SkinType.CHARACTER)
        .title(Messages.get("widgets.widget_competition.remaining_days"))
        .borderWidth(1)
        .borderColor(Color.web("#111111"))
        .borderColor(Color.web("#111111"))
        .titleAlignment(TextAlignment.CENTER)
        .build();

    remainingTimeWidget.getChildren().add(countdownTile);

    try {
      FXMLLoader loader = new FXMLLoader(WidgetLatestScoresController.class.getResource("widget-competition-summary.fxml"));
      loader.setResources(Messages.getBundle());
      BorderPane root = loader.load();
      root.setMaxWidth(Double.MAX_VALUE);
      summaryWidgetController = loader.getController();
      summaryBorderPane.setCenter(root);
    }
    catch (IOException e) {
      LOG.error("Failed to load competition summary widget: " + e.getMessage(), e);
    }

    try {
      FXMLLoader loader = new FXMLLoader(LoadingOverlayController.class.getResource("loading-overlay.fxml"));
      loader.setResources(Messages.getBundle());
      loadingOverlay = loader.load();
      LoadingOverlayController ctrl = loader.getController();
      ctrl.setLoadingMessage(Messages.get("widgets.widget_competition.loading_competition"));
    }
    catch (IOException e) {
      LOG.error("Failed to load loading overlay: " + e.getMessage());
    }
  }

  /**
   * The competition data that requires server requests, loaded off the FX thread.
   */
  private record CompetitionData(ScoreListRepresentation scoreList, ScoreRepresentation leader, Image leaderAvatar) {
  }

  private static CompetitionData loadData(CompetitionRepresentation competition) {
    if (competition == null || !competition.isActive()) {
      return new CompetitionData(null, null, null);
    }
    ScoreListRepresentation scoreList = ServerFX.client.getCompetitionService().getCompetitionScoreList(competition.getId());

    //the current standings: only the scores made during the competition, the same the winner is determined from
    ScoreRepresentation leader = null;
    Image leaderAvatar = null;
    ScoreSummaryRepresentation standings = ServerFX.client.getCompetitionService().getCompetitionScore(competition.getId());
    if (standings != null && standings.getScores() != null && !standings.getScores().isEmpty()) {
      leader = standings.getScores().getFirst();
      if (leader.getPlayer() != null) {
        String avatarUrl = leader.getPlayer().getAvatarUrl();
        if (!StringUtils.isEmpty(avatarUrl)) {
          InputStream cachedUrlImage = ServerFX.client.getCachedUrlImage(avatarUrl);
          if (cachedUrlImage == null) {
            cachedUrlImage = ServerFX.class.getResourceAsStream("avatar-blank.png");
          }
          leaderAvatar = new Image(cachedUrlImage);
        }
        else if (leader.getPlayer().getAvatar() != null) {
          AssetRepresentation avatar = leader.getPlayer().getAvatar();
          InputStream asset = ServerFX.client.getAssetService().getAsset(AssetType.AVATAR, avatar.getUuid());
          if (asset != null) {
            leaderAvatar = new Image(asset);
          }
        }
      }
    }
    return new CompetitionData(scoreList, leader, leaderAvatar);
  }

  private void setCompetition(CompetitionRepresentation competition, CompetitionData data) {
    summaryWidgetController.setCompetition(competitionType, competition);

    if (competition != null) {
      LocalDate end = LocalDate.ofInstant(competition.getEndDate(), ZoneId.systemDefault());
      LocalDate now = LocalDate.now();

      long remainingDays = ChronoUnit.DAYS.between(now, end);
      if (remainingDays < 0) {
        remainingDays = 0;
      }

      if (remainingDays == 0) {
        long ms = Duration.between(Instant.now(), competition.getEndDate()).toMillis();
        if ((ms / 1000) < 3600) {
          countdownTile.setTitle(Messages.get("widgets.widget_competition.remaining_minutes"));
          countdownTile.setDescription(DurationFormatUtils.formatDuration(ms, "mm", false));
          countdownTile.setText(Messages.get("widgets.widget_competition.competition_end", DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(competition.getEndDate().atZone(ZoneId.systemDefault()))));
        }
        else {
          countdownTile.setTitle(Messages.get("widgets.widget_competition.remaining_hours"));
          countdownTile.setDescription(DurationFormatUtils.formatDuration(ms, "HH", false));
          countdownTile.setText(Messages.get("widgets.widget_competition.competition_end", DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(competition.getEndDate().atZone(ZoneId.systemDefault()))));
        }
      }
      else {
        countdownTile.setTitle(Messages.get("widgets.widget_competition.remaining_days"));
        countdownTile.setDescription(String.valueOf(remainingDays));
        countdownTile.setText(Messages.get("widgets.widget_competition.competition_end", DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(competition.getEndDate().atZone(ZoneId.systemDefault()))));
      }

      ScoreListRepresentation competitionScores = data.scoreList();
      if (competitionScores != null && !competitionScores.getScores().isEmpty()) {
        if (highscoresGraphTile != null) {
          statsWidget.getChildren().remove(highscoresGraphTile);
        }

        highscoresGraphTile = ScoreGraphUtil.createGraph(competitionScores);
        statsWidget.getChildren().add(highscoresGraphTile);
      }

      ScoreRepresentation currentScore = data.leader();
      if (currentScore != null) {
        turnoverTile.setTitle(Messages.get("widgets.widget_competition.first_place"));
        turnoverTile.setValue(currentScore.getScore());

        if (currentScore.getPlayer() != null) {
          turnoverTile.setText(currentScore.getPlayer().getName());
          if (data.leaderAvatar() != null) {
            turnoverTile.setImage(data.leaderAvatar());
          }
        }
        else {
          turnoverTile.setText(currentScore.getPlayerInitials());
        }
      }
    }
  }

  /**
   * Shows the competition, or the "no competition" title with the empty summary panel for null.
   */
  public void refresh(CompetitionRepresentation competition) {
    if (loadingOverlay != null && !viewStack.getChildren().contains(loadingOverlay)) {
      viewStack.getChildren().add(loadingOverlay);
    }
    int request = ++refreshRequest;
    JFXFuture.supplyAsync(() -> loadData(competition))
        .thenAcceptLater(data -> {
          if (request != refreshRequest) {
            return; //outdated
          }
          setCompetition(competition, data);
          root.setVisible(true);
          if (competition != null) {
            titleLabel.setText(Messages.get("widgets.widget_competition.offline", competition.getName()));
          }
          else {
            titleLabel.setText(Messages.get("widgets.widget_competition.no_offline_competition_found"));
          }
          viewStack.getChildren().remove(loadingOverlay);
        })
        .onErrorLater(e -> {
          LOG.error("Failed to load competition widget: {}", e.getMessage());
          viewStack.getChildren().remove(loadingOverlay);
        });
  }

  public void setCompetitionType(CompetitionType competitionType) {
    this.competitionType = competitionType;
  }

  public void setCompact() {
    viewStack.setVisible(false);
    root.setPrefHeight(346);
  }
}
