package de.mephisto.vpin.ui.vpxz.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.VPXZExportDescriptor;
import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.vpxz.VPXZSourceRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.jobs.JobPoller;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;

public class TablesVPXZDialogController implements Initializable, DialogController {

  private static final String SCRIPTS_URL = "https://github.com/jsm174/vpx-standalone-scripts";

  @FXML
  private Label titleLabel;

  @FXML
  private Label fileLabel;

  @FXML
  private Button exportBtn;

  @FXML
  private CheckBox overwriteCheckbox;

  @FXML
  private ComboBox<VPXZSourceRepresentation> sourceCombo;

  @FXML
  private ComboBox<String> filesCombo;

  private GameRepresentation game;
  private VPXZSettings vpxzSettings;
  private List<String> vpxStandaloneFiles;
  private List<String> entries;

  @FXML
  private void onExportClick(ActionEvent e) throws Exception {
    VPXZSourceRepresentation source = sourceCombo.getValue();

    // the overwrite option is only stored when the export is started, not when the dialog is cancelled
    if (vpxzSettings.isOverwriteFile() != overwriteCheckbox.isSelected()) {
      vpxzSettings.setOverwriteFile(overwriteCheckbox.isSelected());
      client.getPreferenceService().setJsonPreference(vpxzSettings);
    }

    VPXZExportDescriptor descriptor = new VPXZExportDescriptor();
    descriptor.setSourceId(source.getId());
    descriptor.setGameId(game.getId());
    String script = filesCombo.getValue();
    if (!StringUtils.isBlank(script) && !entries.contains(script.trim())) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("vpxz.tables_vpxz.unknown_script", script));
      return;
    }
    descriptor.setVpxStandaloneFile(StringUtils.isBlank(script) ? null : script.trim());
    JobDescriptor result = Studio.client.getVpxzService().createVpxzFile(descriptor);
    if (result != null && result.getError() != null) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), result.getError());
      return;
    }

    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();

    new Thread(() -> {
      try {
        Thread.sleep(1000);
      }
      catch (InterruptedException ex) {
        //ignore
      }
      Platform.runLater(() -> {
        JobPoller.getInstance().setPolling();
      });
    }).start();
  }


  @FXML
  private void onSynchronize(ActionEvent event) {
    ProgressDialog.createProgressDialog(new VPXZSyncProgressModel(Messages.get("dialog.vpx_standalone_sync")));
    vpxStandaloneFiles = client.getVpxzService().getVpxStandaloneFiles(false);
    entries = new ArrayList<>(vpxStandaloneFiles);
    entries.addFirst("");
    this.filesCombo.setItems(FXCollections.observableList(entries));
    suggestScript();
  }

  @FXML
  private void onHyperlink(ActionEvent e) {
    Studio.browse(SCRIPTS_URL);
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  /**
   * Preselects the script whose file name matches the table file exactly, a mismatched script breaks the table.
   */
  private void suggestScript() {
    if (game == null || entries == null) {
      return;
    }
    String vbsName = FilenameUtils.getBaseName(game.getGameFileName()) + ".vbs";
    List<String> matches = entries.stream().filter(e -> FilenameUtils.getName(e).equalsIgnoreCase(vbsName)).collect(Collectors.toList());
    if (matches.size() == 1) {
      filesCombo.getSelectionModel().select(matches.getFirst());
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    List<VPXZSourceRepresentation> repositories = client.getVpxzService().getVPXZSources().stream().filter(VPXZSourceRepresentation::isEnabled).collect(Collectors.toList());
    sourceCombo.setItems(FXCollections.observableList(repositories));
    sourceCombo.getSelectionModel().select(0);
    exportBtn.disableProperty().bind(sourceCombo.valueProperty().isNull());

    vpxzSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VPXZ_SETTINGS, VPXZSettings.class);
    overwriteCheckbox.setSelected(vpxzSettings.isOverwriteFile());

    vpxStandaloneFiles = client.getVpxzService().getVpxStandaloneFiles(false);
    if (vpxStandaloneFiles.isEmpty()) {
      ProgressDialog.createProgressDialog(new VPXZSyncProgressModel(Messages.get("dialog.vpx_standalone_sync")));
      vpxStandaloneFiles = client.getVpxzService().getVpxStandaloneFiles(false);
    }

    entries = new ArrayList<>(vpxStandaloneFiles);
    entries.addFirst("");
    this.filesCombo.setItems(FXCollections.observableList(entries));


    filesCombo.getEditor().textProperty().addListener(new ChangeListener<String>() {
      @Override
      public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue) {
        if(!StringUtils.isEmpty(newValue)) {
          List<String> filtered = entries.stream().filter(e -> e.toLowerCase().contains(newValue.toLowerCase())).collect(Collectors.toList());
          filesCombo.setItems(FXCollections.observableList(filtered));
        }
        else {
          filesCombo.setItems(FXCollections.observableList(entries));
        }
      }
    });
  }

  @Override
  public void onDialogCancel() {

  }

  public void setGames(GameRepresentation game) {
    this.game = game;
    this.titleLabel.setText(game.getGameDisplayName());
    this.fileLabel.setText(game.getGameFileName());
    suggestScript();
  }
}
