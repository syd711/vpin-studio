package de.mephisto.vpin.ui.tables.alx.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressModel;
import org.jspecify.annotations.Nullable;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;

public class AlxDeleteStatsDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Button deleteBtn;

  @FXML
  private HBox emulatorWrapper;

  @FXML
  private CheckBox timePlayedCheckbox;

  @FXML
  private CheckBox numberPlaysCheckbox;

  @FXML
  private CheckBox confirmationCheckbox;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;
  private GameRepresentation gameRepresentation;

  @FXML
  private void onDeleteClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();

    boolean deleteTime = timePlayedCheckbox.isSelected();
    boolean deletePlays = numberPlaysCheckbox.isSelected();

    ProgressModel<?> model;
    if (gameRepresentation != null) {
      model = new AlxDeleteGameStatsProgressModel(Messages.get("dialog.deleting_table_statistic"), gameRepresentation, deleteTime, deletePlays);
    }
    else {
      int emulatorId = this.emulatorCombo.getSelectionModel().getSelectedItem().getId();
      // "All Tables" only covers the emulators listed in the combo, the ones hidden in the UI are not touched
      List<Integer> emulatorIds = emulatorId != -1 ? List.of(emulatorId) :
          emulatorCombo.getItems().stream().map(GameEmulatorRepresentation::getId).filter(id -> id != -1).toList();
      model = new AlxDeleteStatsProgressModel(Messages.get("dialog.deleting_table_statistics"), emulatorIds, deleteTime, deletePlays);
    }

    // closed later: a dialog opened directly after stage.close() would never be painted and block the UI
    Platform.runLater(stage::close);
    // blocks until the deletion is finished, so that the caller can refresh its view afterwards
    ProgressDialog.createProgressDialog(model);
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    emulatorWrapper.managedProperty().bindBidirectional(emulatorWrapper.visibleProperty());

    deleteBtn.setDisable(true);

    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    List<GameEmulatorRepresentation> emulators = new ArrayList<>(client.getEmulatorService().getGameEmulatorsUncached());
    List<GameEmulatorRepresentation> filtered = emulators.stream().filter(e -> !uiSettings.getIgnoredEmulatorIds().contains(Integer.valueOf(e.getId()))).collect(Collectors.toList());

    GameEmulatorRepresentation allTables = new GameEmulatorRepresentation();
    allTables.setId(-1);
    allTables.setName(Messages.get("tables.alx.alx_delete.all_tables"));
    filtered.addFirst( allTables);

    this.emulatorCombo.setItems(FXCollections.observableList(filtered));
    this.emulatorCombo.getSelectionModel().select(0);

    numberPlaysCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        refresh();
      }
    });

    timePlayedCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        refresh();
      }
    });

    confirmationCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        refresh();
      }
    });
  }


  public void setData(@Nullable GameRepresentation gameRepresentation) {
    this.gameRepresentation = gameRepresentation;
    this.emulatorWrapper.setVisible(gameRepresentation == null);
  }

  private void refresh() {
    this.deleteBtn.setDisable((!numberPlaysCheckbox.isSelected() && !timePlayedCheckbox.isSelected()) || !confirmationCheckbox.isSelected());
  }

  @Override
  public void onDialogCancel() {

  }
}
