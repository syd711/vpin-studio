package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.ScoreGraphUtil;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.*;
import de.mephisto.vpin.restclient.mania.ManiaTableSyncResult;
import de.mephisto.vpin.restclient.util.ScoreFormatUtil;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.mania.VPinManiaScoreSynchronizeProgressModel;
import de.mephisto.vpin.ui.mania.dialogs.ManiaDialogs;
import de.mephisto.vpin.ui.mania.util.ManiaUrlFactory;
import de.mephisto.vpin.ui.tables.dialogs.HighscoreBackupProgressModel;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.ThemeColors;
import eu.hansolo.tilesfx.Tile;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarHighscoresController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Label hsTypeLabel;

  @FXML
  private Label hsFileLabel;

  @FXML
  private Label hsLastModifiedLabel;

  @FXML
  private Label hsLastScannedLabel;

  @FXML
  private Label hsRecordLabel;

  @FXML
  private VBox formattedScoreWrapper;

  @FXML
  private VBox rawScoreWrapper;

  @FXML
  private VBox scoreGraphWrapper;

  @FXML
  private Button resetBtn;

  @FXML
  private Button maniaBtn;

  @FXML
  private Button maniaSyncBtn;

  @FXML
  private Button vpSaveEditBtn;

  @FXML
  private SplitMenuButton scanHighscoreBtn;

  @FXML
  private Button cardBtn;

  @FXML
  private SplitMenuButton backupBtn;

  @FXML
  private Button restoreBtn;

  @FXML
  private Label rawScoreLabel;

  @FXML
  private Label formattedScoreLabel;

  @FXML
  private Label rawTitleLabel;

  @FXML
  private Label formattedTitleLabel;

  @FXML
  private Label backupCountLabel;

  @FXML
  private BorderPane scoreGraph;

  @FXML
  private Label statusLabel;

  @FXML
  private VBox statusPane;

  @FXML
  private VBox infoContainer;

  @FXML
  private VBox dataPane;

  @FXML
  private ImageView cardImage;

  @FXML
  private CheckBox cardsEnabledCheckbox;

  @FXML
  private Pane multiSelectionPane;


  private Optional<GameRepresentation> game = Optional.empty();
  private List<GameRepresentation> games = new ArrayList<>();

  private TablesSidebarController tablesSidebarController;
  private List<HighscoreBackup> highscoreBackups;

  /**
   * Incremented with every refresh, the results of an older one are ignored. Only used on the JavaFX thread.
   */
  private int refreshId = 0;
  /**
   * The table whose scores are shown or loading, -1 for none
   */
  private int shownGameId = -1;

  private record HighscoreData(@Nullable HighscoreMetadataRepresentation metadata, @Nullable ScoreSummaryRepresentation summary,
                               @Nullable ScoreListRepresentation history) {
  }

  // Add a public no-args constructor
  public TablesSidebarHighscoresController() {
  }


  @FXML
  private void onManiaTable() {
    if (this.game.isPresent() && !StringUtils.isEmpty(this.game.get().getExtTableId())) {
      Studio.browse(ManiaUrlFactory.createTableUrl(this.game.get().getExtTableId(), this.game.get().getExtTableVersionId()));
    }
  }

  @FXML
  private void onManiaTableSync() {
    if (!this.games.isEmpty()) {
      List<VpsTable> tables = new ArrayList<>();
      for (GameRepresentation gameRepresentation : this.games) {
        if (gameRepresentation.isDisabled()) {
          continue;
        }
        VpsTable vpsTable = client.getVpsService().getTableById(gameRepresentation.getExtTableId());
        if (vpsTable != null) {
          tables.add(vpsTable);
        }
      }
      if (!tables.isEmpty()) {
        ProgressResultModel progressDialog = ProgressDialog.createProgressDialog(new VPinManiaScoreSynchronizeProgressModel(tables));
        if (!progressDialog.getResults().isEmpty()) {
          List<ManiaTableSyncResult> results = (List<ManiaTableSyncResult>) (List<?>) progressDialog.getResults();
          ManiaDialogs.openTableSyncResult(results);
        }
      }
    }
  }

  @FXML
  public void onVPSaveEdit() {
    try {
      ProcessBuilder builder = new ProcessBuilder(new File("resources", "VPSaveEdit.exe").getAbsolutePath());
      builder.directory(new File("resources"));
      builder.start();
    }
    catch (IOException e) {
      LOG.error("Failed to open VPSaveEdit: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_vpsaveedit", e.getMessage()));
    }
  }

  @FXML
  private void onCard() {
    if (this.game.isPresent()) {
      NavigationController.navigateTo(NavigationItem.HighscoreCards, new NavigationOptions(this.game.get().getId()));
    }
  }

  @FXML
  private void onScan() {
    if (game.isPresent()) {
      ProgressResultModel progressDialog = ProgressDialog.createProgressDialog(new TableHighscoresScanProgressModel(List.of(game.get())));
      List<Object> results = progressDialog.getResults();
      this.refreshView(game, results.isEmpty() ? null : (HighscoreMetadataRepresentation) results.getFirst());
      client.getGameService().reload(this.game.get().getId());
    }
  }

  @FXML
  private void onScanAll() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.scan_for_highscores_updates_of_all_tables", String.valueOf(client.getGameService().getVpxGamesCached().size())));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      ProgressDialog.createProgressDialog(new TableHighscoresScanProgressModel(client.getGameService().getVpxGamesCached()));
      EventManager.getInstance().notifyTablesChanged();
    }
  }

  @FXML
  private void onBackAll() {
    List<GameRepresentationModel> items = new ArrayList<>(tablesSidebarController.getTableOverviewController().getTableView().getItems());
    List<GameRepresentation> allGames = items.stream().map(g -> g.getGame()).collect(Collectors.toList());
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.create_highscore_backup_for_all_currently_selected", String.valueOf(allGames.size())));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      ProgressDialog.createProgressDialog(new HighscoreBackupProgressModel(allGames));
    }
  }

  @FXML
  private void onBackup() {
    if (this.games.size() == 1) {
      GameRepresentation g = this.game.get();
      String last = null;
      if (highscoreBackups != null && !this.highscoreBackups.isEmpty()) {
        last = Messages.get("dialog.last_backup_created_at", String.valueOf(this.highscoreBackups.getFirst()));
      }

      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.create_highscore_backup_for_table", g.getGameDisplayName()), last);
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        try {
          Studio.client.getHigscoreBackupService().backup(g.getId());
        }
        catch (Exception e) {
          LOG.error("Failed to back highscore: " + e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_create_highscore_backup", e.getMessage()));
        }
        EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
      }
    }
    else if (this.games.size() > 1) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.create_highscore_backup_for_tables", String.valueOf(games.size())));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        ProgressDialog.createProgressDialog(new HighscoreBackupProgressModel(this.games));
      }
    }
  }

  @FXML
  private void onRestore() {
    if (this.game.isPresent()) {
      GameRepresentation g = this.game.get();
      GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(g.getEmulatorId());
      if (emulator.isVpxEmulator() && StringUtils.isEmpty(g.getRom()) && StringUtils.isEmpty(g.getTableName())) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.rom_name_is_missing"),
            Messages.get("dialog.to_backup_the_the_highscore_of_a"),
            Messages.get("dialog.you_can_enter_the_values_for_this"));
      }
      else {
        TableDialogs.openHighscoresAdminDialog(tablesSidebarController, this.game.get());
      }
    }
  }

  @FXML
  private void onScoreReset() {
    if (!this.games.isEmpty()) {
      TableDialogs.openHighscoresResetDialog(this.games);
    }
  }

  public void setGames(List<GameRepresentation> games) {
    this.highscoreBackups = new ArrayList<>();
    this.game = Optional.empty();
    this.games = games;

    if (!games.isEmpty()) {
      this.game = Optional.of(games.getFirst());
    }

    Platform.runLater(() -> {
      this.refreshView(game);
    });
  }

  public void refreshView(Optional<GameRepresentation> g) {
    refreshView(g, null);
  }

  /**
   * The scores are scanned in the background: a progress dialog would take the focus from other programs, e.g. the
   * external editor of a table script, since the view is also refreshed when a table has been changed there.
   *
   * @param scanned the result if the scores have just been scanned, null to scan them
   */
  private void refreshView(Optional<GameRepresentation> g, @Nullable HighscoreMetadataRepresentation scanned) {
    final int id = ++refreshId;
    boolean single = g.isPresent() && this.games.size() == 1;
    // the scores of the same table stay visible until the new ones are loaded
    if (!single || shownGameId != g.get().getId()) {
      resetView();
    }
    shownGameId = single ? g.get().getId() : -1;

    maniaBtn.setDisable(game.isEmpty() || StringUtils.isEmpty(game.get().getExtTableId()));
    maniaSyncBtn.setDisable(games.stream().allMatch(GameRepresentation::isDisabled));

    if (!single) {
      return;
    }

    GameRepresentation game = g.get();
    GameEmulatorRepresentation gameEmulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
    boolean isVpx = gameEmulator.isVpxEmulator();
    scanHighscoreBtn.setDisable(false);
    resetBtn.setVisible(isVpx);
    vpSaveEditBtn.setVisible(isVpx && client.getSystemService().isLocal());

    cardsEnabledCheckbox.setDisable(false);
    cardsEnabledCheckbox.setSelected(!game.isCardDisabled());

    JFXFuture.supplyAsync(() -> {
      return Studio.client.getHigscoreBackupService().get(game.getId());
    }).thenAcceptLater((backups) -> {
      //the selection may have changed while loading
      if (id != refreshId) {
        return;
      }
      highscoreBackups = backups;
      backupCountLabel.setText(String.valueOf(highscoreBackups.size()));
      restoreBtn.setText(highscoreBackups.isEmpty() ? Messages.get("dialog.restore") : Messages.get("dialog.restore_named", highscoreBackups.size()));
      if (!highscoreBackups.isEmpty()) {
        //backups can be restored even if there is no highscore file (anymore)
        restoreBtn.setDisable(false);
      }
    });

    JFXFuture.supplyAsync(() -> {
      HighscoreMetadataRepresentation metadata = scanned != null ? scanned : client.getGameService().scanGameScore(game.getId());
      ScoreSummaryRepresentation summary = metadata != null ? client.getGameService().getGameScores(game.getId()) : null;
      return new HighscoreData(metadata, summary, client.getGameService().getScoreHistory(game.getId()));
    }).thenAcceptLater((data) -> {
      if (id == refreshId) {
        showScores(game, gameEmulator, data);
        // the card shows the scores of the scan
        refreshCard(game, id);
      }
    }).onErrorLater((ex) -> {
      LOG.error("Failed to load highscores of \"{}\": {}", game.getGameDisplayName(), ex.getMessage(), ex);
      if (id == refreshId) {
        showScores(game, gameEmulator, new HighscoreData(null, null, null));
      }
    });
  }

  private void refreshCard(GameRepresentation game, int id) {
    //TODO swith to new Image(URL) to avoid non closed InputStrem + async loading ?
    JFXFuture.supplyAsync(() -> {
      return client.getHighscoreCardsService().getHighscoreCardPreview(game, CardTemplateType.HIGSCORE_CARD);
    }).thenAcceptLater((highscoreCard) -> {
      if (id != refreshId) {
        return;
      }
      if (highscoreCard != null) {
        cardImage.setImage(new Image(highscoreCard));
      }
      else {
        InputStream resourceAsStream = Studio.class.getResourceAsStream("empty-preview.png");
        cardImage.setImage(new Image(resourceAsStream));
      }
    });
  }

  /**
   * The state without a table, with several tables or while the scores of another table are loading.
   */
  private void resetView() {
    resetScores();
    cardImage.setImage(null);
    this.backupCountLabel.setText("-");

    scanHighscoreBtn.setDisable(true);
    resetBtn.setDisable(games.size() != 1);

    backupBtn.setDisable(games.isEmpty());
    restoreBtn.setDisable(games.size() != 1);
    restoreBtn.setText(Messages.get("dialog.restore"));

    cardsEnabledCheckbox.setDisable(true);

    this.multiSelectionPane.setVisible(games.size() > 1);
    this.statusPane.setVisible(games.size() == 1);
    this.infoContainer.setVisible(false);
    this.dataPane.setVisible(false);
    statusLabel.setText(Messages.get("common.loading"));

    resetBtn.setVisible(false);
    vpSaveEditBtn.setVisible(false);
  }

  private void resetScores() {
    rawScoreLabel.setText("");
    formattedScoreLabel.setText("");

    this.hsFileLabel.setText("-");
    this.hsTypeLabel.setText("-");
    this.hsLastModifiedLabel.setText("-");
    this.hsLastScannedLabel.setText("-");
    this.hsRecordLabel.setText("-");

    rawTitleLabel.setVisible(false);
    formattedTitleLabel.setVisible(false);

    rawScoreWrapper.setVisible(false);
    formattedScoreWrapper.setVisible(false);
    scoreGraphWrapper.setVisible(false);
    scoreGraph.setCenter(null);

    cardBtn.setDisable(true);
  }

  private void showScores(GameRepresentation game, GameEmulatorRepresentation gameEmulator, HighscoreData data) {
    resetScores();

    HighscoreMetadataRepresentation metadata = data.metadata();
    boolean hasHighscore = metadata != null && metadata.getStatus() == null && !StringUtils.isEmpty(metadata.getRaw());
    dataPane.setVisible(hasHighscore);

    statusPane.setVisible(!hasHighscore);
    infoContainer.setVisible(!hasHighscore && gameEmulator.isVpxEmulator());

    statusLabel.setText(Messages.get("tables.tables_sidebar_highscores.unknown_status"));
    if (metadata != null) {
      if (!hasHighscore) {
        if (!StringUtils.isEmpty(metadata.getStatus())) {
          statusLabel.setText(metadata.getStatus());
        }
        else {
          statusLabel.setText(Messages.get("tables.tables_sidebar_highscores.unknown_status"));
        }
      }

      backupBtn.setDisable(metadata.getType() == null);
      restoreBtn.setDisable(metadata.getType() == null && (highscoreBackups == null || highscoreBackups.isEmpty()));

      if (metadata.getFilename() != null) {
        this.hsFileLabel.setText(metadata.getFilename());
      }

      if (metadata.getType() != null) {
        this.hsTypeLabel.setText(metadata.getType());
      }

      if (metadata.getModified() != null) {
        this.hsLastModifiedLabel.setText(SimpleDateFormat.getDateTimeInstance().format(Date.from(metadata.getModified())));
      }

      if (metadata.getScanned() != null) {
        this.hsLastScannedLabel.setText(SimpleDateFormat.getDateTimeInstance().format(Date.from(metadata.getScanned())));
      }

      if (!StringUtils.isEmpty(metadata.getRaw())) {
        rawTitleLabel.setVisible(true);
        rawScoreWrapper.setVisible(true);
        String raw = ScoreFormatUtil.formatRaw(metadata.getRaw());
        rawScoreLabel.setText(raw);
      }

      ScoreSummaryRepresentation summary = data.summary();

      if (summary != null && !summary.getScores().isEmpty()) {
        cardBtn.setDisable(!MediaSupport.isSupported(game));
        resetBtn.setDisable(!gameEmulator.isVpxEmulator());

        scoreGraphWrapper.setVisible(true);

        List<ScoreRepresentation> scores = summary.getScores();
        StringBuilder builder = new StringBuilder();
        for (ScoreRepresentation score : scores) {
          builder.append("#");
          builder.append(score.getPosition());
          builder.append(" ");
          builder.append(score.getPlayerInitials());
          builder.append("   ");
          builder.append(score.getFormattedScore());
          builder.append("\n");
        }

        formattedTitleLabel.setVisible(true);
        formattedScoreWrapper.setVisible(true);

        formattedScoreLabel.setText(builder.toString());
      }
    }

    ScoreListRepresentation scoreHistory = data.history();
    if (scoreHistory == null) {
      return;
    }
    hsRecordLabel.setText(String.valueOf(scoreHistory.getScores().size()));
    if (!scoreHistory.getScores().isEmpty()) {
      try {
        Tile highscoresGraphTile = ScoreGraphUtil.createGraph(scoreHistory);
        if (highscoresGraphTile != null) {
          // the tile is the only wrapper: black background, no border
          highscoresGraphTile.setBackgroundColor(Color.web(ThemeColors.BLACK));
          highscoresGraphTile.setBorderColor(Color.TRANSPARENT);
          highscoresGraphTile.setBorderWidth(0);
        }
        scoreGraph.setCenter(highscoresGraphTile);
      }
      catch (Exception e) {
        //ignore
      }
    }
  }

  public void setSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    dataPane.managedProperty().bindBidirectional(dataPane.visibleProperty());
    multiSelectionPane.managedProperty().bindBidirectional(multiSelectionPane.visibleProperty());
    infoContainer.managedProperty().bindBidirectional(infoContainer.visibleProperty());
    rawScoreWrapper.managedProperty().bindBidirectional(rawScoreWrapper.visibleProperty());
    formattedScoreWrapper.managedProperty().bindBidirectional(formattedScoreWrapper.visibleProperty());
    scoreGraphWrapper.managedProperty().bindBidirectional(scoreGraphWrapper.visibleProperty());
    statusPane.managedProperty().bindBidirectional(statusPane.visibleProperty());
    resetBtn.managedProperty().bindBidirectional(resetBtn.visibleProperty());
    vpSaveEditBtn.managedProperty().bindBidirectional(vpSaveEditBtn.visibleProperty());
    maniaBtn.managedProperty().bindBidirectional(maniaBtn.visibleProperty());
    maniaSyncBtn.managedProperty().bindBidirectional(maniaSyncBtn.visibleProperty());
    maniaBtn.setVisible(Features.MANIA_ENABLED);
    maniaSyncBtn.setVisible(Features.MANIA_ENABLED);

    Image imageMania = new Image(Studio.class.getResourceAsStream("mania.png"));
    ImageView iconMania = new ImageView(imageMania);
    iconMania.setFitWidth(18);
    iconMania.setFitHeight(18);
    maniaBtn.setGraphic(iconMania);

    cardsEnabledCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        if (game.isPresent()) {
          try {
            game.get().setCardDisabled(!newValue);
            client.getGameService().saveGame(game.get());
          }
          catch (Exception e) {
            LOG.error("Failed to save game: " + e.getMessage());
          }
        }
      }
    });
  }
}