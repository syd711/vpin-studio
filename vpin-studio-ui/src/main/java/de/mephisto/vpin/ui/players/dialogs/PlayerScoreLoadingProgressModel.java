package de.mephisto.vpin.ui.players.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreRepresentation;
import de.mephisto.vpin.restclient.highscores.ScoreSummaryRepresentation;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.ui.players.WidgetPlayerScoreController;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Loads the highscores of a player. The scores are fetched with the first {@link #hasNext()} call
 * (indeterminate progress), afterwards every score is one progress step, so the dialog shows the
 * actual progress while the score rows are built.
 */
public class PlayerScoreLoadingProgressModel extends ProgressModel<PlayerScoreLoadingProgressModel.ScoreEntry> {
  private final static Logger LOG = LoggerFactory.getLogger(PlayerScoreLoadingProgressModel.class);

  private final PlayerRepresentation player;
  private final VBox highscoreList;
  private final Label noScoreLabel;
  private final Consumer<Integer> onLoaded;

  private volatile List<ScoreRepresentation> scores;
  private Iterator<ScoreRepresentation> scoreIterator;

  public record ScoreEntry(ScoreRepresentation score, GameRepresentation game) {
  }

  public PlayerScoreLoadingProgressModel(PlayerRepresentation player, VBox highscoreList, Label noScoreLabel, Consumer<Integer> onLoaded) {
    super(Messages.get("players.players.loading_player_highscores"));
    this.player = player;
    this.highscoreList = highscoreList;
    this.noScoreLabel = noScoreLabel;
    this.onLoaded = onLoaded;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    List<ScoreRepresentation> s = scores;
    return s != null ? s.size() : 1;
  }

  @Override
  public boolean isIndeterminate() {
    return scores == null;
  }

  @Override
  public boolean hasNext() {
    if (scores == null) {
      loadScores();
    }
    return scoreIterator.hasNext();
  }

  private void loadScores() {
    ScoreSummaryRepresentation summary = client.getPlayerService().getPlayerScores(player.getInitials());
    List<ScoreRepresentation> loaded = summary != null && summary.getScores() != null ? summary.getScores() : Collections.emptyList();
    scoreIterator = loaded.iterator();
    scores = loaded;

    Platform.runLater(() -> {
      highscoreList.getChildren().clear();
      if (loaded.isEmpty()) {
        noScoreLabel.setVisible(true);
        noScoreLabel.setText(Messages.get("players.players.no_highscores_found_for_this_player"));
      }
      else {
        noScoreLabel.setVisible(false);
      }
    });
  }

  @Override
  public ScoreEntry getNext() {
    ScoreRepresentation score = scoreIterator.next();
    return new ScoreEntry(score, client.getGameService().getGameCached(score.getGameId()));
  }

  @Override
  public String nextToString(ScoreEntry entry) {
    return entry.game() != null ? entry.game().getGameDisplayName() : "";
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, ScoreEntry entry) {
    if (entry.game() == null) {
      progressResultModel.addSkipped();
      return;
    }

    try {
      FXMLLoader loader = new FXMLLoader(WidgetPlayerScoreController.class.getResource("widget-highscore.fxml"));
      loader.setResources(Messages.getBundle());
      Pane row = loader.load();
      row.setPrefWidth(600);
      WidgetPlayerScoreController controller = loader.getController();
      Platform.runLater(() -> {
        controller.setData(entry.game(), entry.score());
        highscoreList.getChildren().add(row);
      });
      progressResultModel.addProcessed();
    }
    catch (IOException e) {
      LOG.error("failed to load score component: " + e.getMessage(), e);
    }
  }

  @Override
  public void finalizeModel(ProgressResultModel progressResultModel) {
    // queued behind the row additions; also called from the worker thread on errors
    Platform.runLater(() -> onLoaded.accept(highscoreList.getChildren().size()));
  }
}
