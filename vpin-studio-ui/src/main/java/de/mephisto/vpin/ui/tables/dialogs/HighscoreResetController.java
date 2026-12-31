package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.highscores.NVRamList;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class HighscoreResetController implements Initializable, DialogController {

  private List<GameRepresentation> games;

  @FXML
  private Label title;

  @FXML
  private Label multiNVRamLabel;

  @FXML
  private Label singleNVRamLabel;

  @FXML
  private Label singleNVRamNoResetLabel;

  @FXML
  private HBox resetModeBox;

  @FXML
  private VBox replaceNVRamCard;

  @FXML
  private RadioButton replaceNVRamRadio;

  @FXML
  private Label replaceNVRamHint;

  @FXML
  private VBox scoresOnlyCard;

  @FXML
  private RadioButton scoresOnlyRadio;

  @FXML
  private VBox scoreValueBox;

  @FXML
  private Spinner<Integer> scoreSpinner;

  @FXML
  private Button okBtn;

  private NVRamList nvRamList;

  @Override
  public void onDialogCancel() {

  }


  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSaveClick(ActionEvent e) {
    HighscoreResetProgressModel highscoreResetProgressModel = new HighscoreResetProgressModel(this.games, scoreSpinner.getValue(), isScoresOnlySelected());
    Platform.runLater(() -> {
      Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
      stage.close();
    });

    ProgressDialog.createProgressDialog(highscoreResetProgressModel);
  }

  public void setGames(List<GameRepresentation> games) {
    this.games = games;
    resetModeBox.setVisible(false);
    singleNVRamLabel.setVisible(false);
    singleNVRamNoResetLabel.setVisible(false);
    replaceNVRamRadio.setSelected(true);
    if (games.size() == 1) {
      GameRepresentation game = games.getFirst();

      boolean nvRamScore = HighscoreType.NVRam.equals(game.getHighscoreType());
      this.multiNVRamLabel.setVisible(false);
      scoreValueBox.setVisible(!nvRamScore);

      if (nvRamScore) {
        boolean resettedRomAvailable = this.nvRamList.getEntries().stream().anyMatch(rom -> rom.equalsIgnoreCase(game.getRom()));
        // Some ROMs support a score-only reset without a reset template.
        boolean scoresOnlySupported = isScoresOnlyResetSupported(game);
        this.resetModeBox.setVisible(scoresOnlySupported);
        this.singleNVRamLabel.setVisible(resettedRomAvailable && !scoresOnlySupported);
        this.singleNVRamNoResetLabel.setVisible(!resettedRomAvailable && !scoresOnlySupported);
        if (scoresOnlySupported) {
          replaceNVRamHint.setText(Messages.get(resettedRomAvailable
              ? "tables.highscore_reset.the_nvram_file_will_be_replaced_with_a"
              : "tables.highscore_reset.no_resetted_nvram_file_found_for_this_table"));
          if (!resettedRomAvailable) {
            // Replacing without a template deletes the file. Prefer the non-destructive option.
            scoresOnlyRadio.setSelected(true);
          }
        }
      }
      title.setText(Messages.get("tables.highscore_reset.reset_the_highscores_of", game.getGameDisplayName()));
    }
    else {
      multiNVRamLabel.setVisible(true);
      scoreValueBox.setVisible(this.games.stream().anyMatch(g -> !HighscoreType.NVRam.equals(g.getHighscoreType())));
      title.setText(Messages.get("tables.highscore_reset.reset_the_highscores_of_tables", games.size()));
    }
  }

  boolean isScoresOnlySelected() {
    return resetModeBox.isVisible() && scoresOnlyRadio.isSelected();
  }

  // Keep the service calls separate so the dialog can be tested without a live server.
  NVRamList getResettedNVRams() {
    return client.getNvRamsService().getResettedNVRams();
  }

  boolean isScoresOnlyResetSupported(GameRepresentation game) {
    return client.getGameService().isScoresOnlyResetSupported(game.getId());
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    this.nvRamList = getResettedNVRams();

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, UIDefaults.MAX_RESET_SCORE_VALUE, 0);
    scoreSpinner.setValueFactory(factory);

    scoreValueBox.managedProperty().bindBidirectional(scoreValueBox.visibleProperty());
    multiNVRamLabel.managedProperty().bindBidirectional(multiNVRamLabel.visibleProperty());
    singleNVRamLabel.managedProperty().bindBidirectional(singleNVRamLabel.visibleProperty());
    singleNVRamNoResetLabel.managedProperty().bindBidirectional(singleNVRamNoResetLabel.visibleProperty());

    resetModeBox.managedProperty().bindBidirectional(resetModeBox.visibleProperty());

    ToggleGroup resetModeGroup = new ToggleGroup();
    initOptionCard(resetModeGroup, replaceNVRamCard, replaceNVRamRadio);
    initOptionCard(resetModeGroup, scoresOnlyCard, scoresOnlyRadio);
    replaceNVRamRadio.setSelected(true);

    resetModeBox.setVisible(false);
    multiNVRamLabel.setVisible(false);
    singleNVRamLabel.setVisible(false);
    singleNVRamNoResetLabel.setVisible(false);
  }

  private static void initOptionCard(ToggleGroup group, VBox card, RadioButton radio) {
    radio.setToggleGroup(group);
    card.setOnMouseClicked(e -> radio.setSelected(true));
    radio.selectedProperty().addListener((observable, oldValue, newValue) -> {
      card.getStyleClass().remove("sm-option-card-selected");
      if (newValue) {
        card.getStyleClass().add("sm-option-card-selected");
      }
    });
  }
}