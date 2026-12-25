package de.mephisto.vpin.ui.competitions.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.competitions.CompetitionRepresentation;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.discord.DiscordChannel;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.NVRamList;
import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.ui.competitions.CompetitionsDialogHelper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.net.URL;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;

public class CompetitionOfflineDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(CompetitionOfflineDialogController.class);

  @FXML
  private ImageView iconPreview;

  @FXML
  private ImageView badgePreview;

  @FXML
  private ComboBox<String> competitionIconCombo;

  @FXML
  private ComboBox<GameRepresentation> tableCombo;

  @FXML
  private ComboBox<DiscordChannel> channelsCombo;

  @FXML
  private Button saveBtn;

  @FXML
  private TextField nameField;

  @FXML
  private Label durationLabel;

  @FXML
  private DatePicker startDatePicker;

  @FXML
  private DatePicker endDatePicker;

  @FXML
  private ComboBox<String> startTime;

  @FXML
  private ComboBox<String> endTime;

  @FXML
  private Pane validationContainer;

  @FXML
  private Label validationTitle;

  @FXML
  private Label validationDescription;

  @FXML
  private CheckBox resetCheckbox;


  @FXML
  private Label nvramLabel;

  private NVRamList nvRamList;

  private CompetitionRepresentation competition;

  private List<DiscordChannel> discordChannels;

  private long serverId;

  private List<CompetitionRepresentation> allCompetitions;

  @FXML
  private void onCancelClick(ActionEvent e) {
    this.competition = null;
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSaveClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  /**
   * The same table may be installed for several emulators, their name is only shown for these tables.
   */
  private static StringConverter<GameRepresentation> createGameConverter(List<GameRepresentation> games) {
    Map<String, Long> names = games.stream().collect(Collectors.groupingBy(String::valueOf, Collectors.counting()));
    return new StringConverter<>() {
      @Override
      public String toString(GameRepresentation game) {
        if (game == null) {
          return "";
        }
        GameEmulatorRepresentation emulator = names.getOrDefault(String.valueOf(game), 0L) > 1 ? client.getEmulatorService().getGameEmulator(game.getEmulatorId()) : null;
        return emulator != null ? game + " (" + emulator.getName() + ")" : String.valueOf(game);
      }

      @Override
      public GameRepresentation fromString(String s) {
        return null;
      }
    };
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.nvRamList = client.getNvRamsService().getResettedNVRams();

    competition = new CompetitionRepresentation();
    competition.setType(CompetitionType.OFFLINE.name());
    competition.setName(UIDefaults.DEFAULT_COMPETITION_NAME);
    competition.setUuid(UUID.randomUUID().toString());

    Instant end = LocalDate.now().plus(7, ChronoUnit.DAYS).atStartOfDay(ZoneId.systemDefault()).toInstant();
    competition.setStartDate(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant());
    competition.setEndDate(end);

    saveBtn.setDisable(true);

    nameField.setText(competition.getName());
    nameField.textProperty().addListener((observableValue, s, t1) -> {
      if (nameField.getText().length() > 40) {
        String sub = nameField.getText().substring(0, 40);
        nameField.setText(sub);
      }
      competition.setName(nameField.getText());
      validate();
    });


    startDatePicker.setValue(LocalDate.now());
    startDatePicker.valueProperty().addListener((observableValue, localDate, t1) -> {
      Date date = DateUtil.formatDate(startDatePicker.getValue(), startTime.getValue());
      competition.setStartDate(date.toInstant());
      validate();
    });
    startTime.setItems(FXCollections.observableList(DateUtil.TIMES));
    startTime.setValue("00:00");
    startTime.valueProperty().addListener((observable, oldValue, newValue) -> {
      Date date = DateUtil.formatDate(startDatePicker.getValue(), startTime.getValue());
      competition.setStartDate(date.toInstant());
      validate();
    });

    endDatePicker.setValue(LocalDate.now().plus(7, ChronoUnit.DAYS));
    endDatePicker.valueProperty().addListener((observableValue, localDate, t1) -> {
      Date date = DateUtil.formatDate(endDatePicker.getValue(), endTime.getValue());
      competition.setEndDate(date.toInstant());
      validate();
    });
    endTime.setItems(FXCollections.observableList(DateUtil.TIMES));
    endTime.setValue("00:00");
    endTime.valueProperty().addListener((observable, oldValue, newValue) -> {
      Date date = DateUtil.formatDate(endDatePicker.getValue(), endTime.getValue());
      competition.setEndDate(date.toInstant());
      validate();
    });

    List<GameRepresentation> games = client.getGameService().getVpxGamesCached();
    ObservableList<GameRepresentation> gameRepresentations = FXCollections.observableArrayList(games);
    tableCombo.setConverter(createGameConverter(games));
    tableCombo.getItems().addAll(gameRepresentations);
    tableCombo.valueProperty().addListener((observableValue, gameRepresentation, t1) -> {
      competition.setGameId(t1.getId());
      refreshPreview(t1, competitionIconCombo.getValue());
      validate();
    });

    List<DiscordChannel> channels = new ArrayList<>(getDiscordChannels());
    channels.addFirst( null);
    ObservableList<DiscordChannel> discordChannels = FXCollections.observableArrayList(channels);
    channelsCombo.getItems().addAll(discordChannels);
    channelsCombo.valueProperty().addListener((observableValue, gameRepresentation, t1) -> {
      if (t1 != null) {
        competition.setDiscordServerId(serverId);
        competition.setDiscordChannelId(t1.getId());
      }
      else {
        competition.setDiscordServerId(0);
        competition.setDiscordChannelId(0);
      }
      validate();
    });

    ArrayList<String> badges = new ArrayList<>(client.getCompetitionService().getCompetitionBadges());
    badges.addFirst( null);
    ObservableList<String> imageList = FXCollections.observableList(badges);
    competitionIconCombo.setItems(imageList);
    competitionIconCombo.setCellFactory(c -> new CompetitionImageListCell(client));
    competitionIconCombo.valueProperty().addListener((observableValue, s, t1) -> {
      competition.setBadge(t1);
      refreshPreview(tableCombo.getValue(), t1);
      validate();
    });

    this.resetCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      this.competition.setHighscoreReset(newValue);
      validate();
    });

    validate();
  }

  private void refreshPreview(GameRepresentation game, String badge) {
    iconPreview.setImage(null);
    badgePreview.setImage(null);

    if (game != null) {
      FrontendMediaRepresentation frontendMedia = client.getFrontendService().getFrontendMedia(game.getId());
      FrontendMediaItemRepresentation mediaItem = frontendMedia.getDefaultMediaItem(VPinScreen.Wheel);
      if (mediaItem != null) {
        ByteArrayInputStream gameMediaItem = client.getWheelIcon(game.getId(), false);
        Image image = new Image(gameMediaItem);
        iconPreview.setImage(image);

        if (badge != null) {
          Image badgeIcon = new Image(client.getCompetitionService().getCompetitionBadge(badge));
          badgePreview.setImage(badgeIcon);
        }
      }
    }
  }

  private void validate() {
    validationContainer.setVisible(true);
    this.saveBtn.setDisable(true);

    Instant startDate = competition.getStartDate();
    Instant endDate = competition.getEndDate();
    this.durationLabel.setText(DateUtil.formatDuration(startDate, endDate));

    if (StringUtils.isEmpty(competition.getName())) {
      validationTitle.setText(Messages.get("competitions.discord_competition_edit.no_competition_name_set"));
      validationDescription.setText(Messages.get("competitions.discord_competition_edit.define_a_meaningful_competition_name"));
      return;
    }

    if (competition.getGameId() <= 0) {
      validationTitle.setText(Messages.get("competitions.discord_competition_edit.no_table_selected"));
      validationDescription.setText(Messages.get("competitions.discord_competition_edit.select_a_table_for_the_competition"));
      return;
    }

    if (startDate == null || endDate == null || !startDate.isBefore(endDate)) {
      validationTitle.setText(Messages.get("competitions.discord_competition_edit.invalid_start_end_date_set"));
      validationDescription.setText(Messages.get("competitions.discord_competition_edit.define_a_valid_start_and_end_date"));
      return;
    }

    //competitions on the same table share its highscore, the reset of one would wipe the scores of the other
    if (!competition.isFinished() && allCompetitions != null) {
      for (CompetitionRepresentation existingCompetition : allCompetitions) {
        if (existingCompetition.getId() != null && existingCompetition.getId().equals(competition.getId())) {
          continue;
        }
        if (existingCompetition.isFinished() || existingCompetition.getGameId() != competition.getGameId()
            || existingCompetition.getStartDate() == null || existingCompetition.getEndDate() == null) {
          continue;
        }
        if (existingCompetition.getStartDate().isBefore(endDate) && startDate.isBefore(existingCompetition.getEndDate())) {
          validationTitle.setText(Messages.get("competitions.discord_competition_edit.table_already_used"));
          validationDescription.setText(Messages.get("competitions.discord_competition_edit.table_already_used_description", existingCompetition.getName()));
          return;
        }
      }
    }

    GameRepresentation game = this.tableCombo.getValue();
    CompetitionsDialogHelper.refreshResetStatusIcon(game, nvRamList, nvramLabel);

    validationContainer.setVisible(false);
    this.saveBtn.setDisable(false);
  }

  @Override
  public void onDialogCancel() {
    this.competition = null;
  }

  public CompetitionRepresentation getCompetition() {
    return competition;
  }

  public void setCompetition(List<CompetitionRepresentation> all, CompetitionRepresentation selectedCompetition) {
    //the passed list may be filtered by the view, the overlap check needs all offline competitions
    try {
      this.allCompetitions = client.getCompetitionService().getOfflineCompetitions();
    }
    catch (Exception e) {
      LOG.error("Failed to load offline competitions: {}", e.getMessage(), e);
      this.allCompetitions = all;
    }

    if (selectedCompetition != null) {
      GameRepresentation game = client.getGameService().getGame(selectedCompetition.getGameId());

      nameField.setText(selectedCompetition.getName());
      this.startDatePicker.setValue(LocalDate.ofInstant(selectedCompetition.getStartDate(), ZoneId.systemDefault()));
      this.startDatePicker.setDisable(selectedCompetition.isFinished());
      this.startTime.setValue(DateUtil.formatTimeString(Date.from(selectedCompetition.getStartDate())));

      this.endDatePicker.setValue(LocalDate.ofInstant(selectedCompetition.getEndDate(), ZoneId.systemDefault()));
      this.endDatePicker.setDisable(selectedCompetition.isFinished());
      this.endTime.setValue(DateUtil.formatTimeString(Date.from(selectedCompetition.getEndDate())));

      this.tableCombo.setValue(game);
      this.tableCombo.setDisable((selectedCompetition.getId() != null && !selectedCompetition.isPlanned()) || selectedCompetition.isFinished());

      this.resetCheckbox.setDisable(tableCombo.isDisable());
      this.resetCheckbox.setSelected(selectedCompetition.isHighscoreReset());

      Optional<DiscordChannel> channelOpt = getDiscordChannels().stream().filter(channel -> channel.getId() == selectedCompetition.getDiscordChannelId()).findFirst();
      channelOpt.ifPresent(discordChannel -> this.channelsCombo.setValue(discordChannel));
      this.channelsCombo.setDisable(selectedCompetition.isFinished());

      this.competitionIconCombo.setValue(selectedCompetition.getBadge());
      this.competitionIconCombo.setDisable(selectedCompetition.isFinished());

      this.competition = selectedCompetition;
      String badge = selectedCompetition.getBadge();
      refreshPreview(game, badge);
    }
    validate();
  }

  public static class CompetitionImageListCell extends ListCell<String> {
    private final VPinStudioClient client;

    public CompetitionImageListCell(VPinStudioClient client) {
      this.client = client;
    }

    protected void updateItem(String item, boolean empty) {
      super.updateItem(item, empty);
      setGraphic(null);
      setText(null);
      if (item != null) {
        Image image = new Image(client.getCompetitionService().getCompetitionBadge(item));
        ImageView imageView = new ImageView(image);
        imageView.setFitWidth(80);

        int percentageWidth = (int) (80 * 100 / image.getWidth());
        int height = (int) (image.getHeight() * percentageWidth / 100);
        imageView.setFitHeight(height);
        setGraphic(imageView);
        setText(item);
      }
    }
  }

  private List<DiscordChannel> getDiscordChannels() {
    if (this.discordChannels == null) {
      this.discordChannels = client.getDiscordService().getDiscordChannels();
      this.serverId = client.getPreferenceService().getPreference(PreferenceNames.DISCORD_GUILD_ID).getLongValue();
    }
    return this.discordChannels;
  }
}
