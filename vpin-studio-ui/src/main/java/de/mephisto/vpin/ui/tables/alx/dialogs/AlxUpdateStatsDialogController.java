package de.mephisto.vpin.ui.tables.alx.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.events.EventManager;
import org.jspecify.annotations.Nullable;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

public class AlxUpdateStatsDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Button saveBtn;

  @FXML
  private Spinner<Integer> timeSpinner;

  @FXML
  private Spinner<Integer> playsSpinner;
  @Nullable
  private GameRepresentation gameRepresentation;

  @FXML
  private void onSaveClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    if (gameRepresentation == null) {
      stage.close();
      return;
    }

    try {
      client.getAlxService().updateTimePlayedForGame(gameRepresentation.getId(), timeSpinner.getValue());
    }
    catch (Exception ex) {
      LOG.error("Failed to store stats: " + ex.getMessage(), ex);
    }
    try {
      client.getAlxService().updateNumberOfPlaysForGame(gameRepresentation.getId(), playsSpinner.getValue());
    }
    catch (Exception ex) {
      LOG.error("Failed to store stats: " + ex.getMessage(), ex);
    }
    stage.close();

    EventManager.getInstance().notifyAlxUpdate(gameRepresentation);
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {

  }


  public void setData(@Nullable GameRepresentation gameRepresentation) {
    this.gameRepresentation = gameRepresentation;

    // enabled once the current values are loaded
    setInputDisabled(true);
    timeSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 999999, 0));
    playsSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 999999, 0));
    if (gameRepresentation == null) {
      return;
    }

    JFXFuture.supplyAsync(() -> client.getAlxService().getAlxSummary(gameRepresentation.getId()))
        .onErrorSupply(e -> {
          LOG.error("Failed to load stats: " + e.getMessage(), e);
          return null;
        })
        .thenAcceptLater(alxSummary -> {
          if (alxSummary != null && !alxSummary.getEntries().isEmpty()) {
            TableAlxEntry tableAlxEntry = alxSummary.getEntries().getFirst();
            // the spinner edits minutes
            timeSpinner.getValueFactory().setValue(tableAlxEntry.getTimePlayedSecs() / 60);
            playsSpinner.getValueFactory().setValue(tableAlxEntry.getNumberOfPlays());
            setInputDisabled(false);
          }
        });
  }

  private void setInputDisabled(boolean disabled) {
    timeSpinner.setDisable(disabled);
    playsSpinner.setDisable(disabled);
    saveBtn.setDisable(disabled);
  }

  @Override
  public void onDialogCancel() {

  }
}
