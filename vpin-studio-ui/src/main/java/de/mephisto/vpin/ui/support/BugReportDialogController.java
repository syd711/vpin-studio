package de.mephisto.vpin.ui.support;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.connectors.mania.model.BugReport;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.util.LogRedactor;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.AutoCompleteTextField;
import de.mephisto.vpin.ui.util.AutoMatchModel;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class BugReportDialogController implements Initializable, DialogController {

  @FXML
  private TextField titleField;

  @FXML
  private TextArea descriptionText;

  @FXML
  private TextArea stepsText;

  @FXML
  private TextField tableField;

  @FXML
  private Button clearTableBtn;

  @FXML
  private TextField contactField;

  @FXML
  private CheckBox consentCheckbox;

  @FXML
  private Button sendBtn;

  private Stage stage;
  private AutoCompleteTextField tableAutoComplete;
  private volatile List<GameRepresentation> games = List.of();
  @Nullable
  private GameRepresentation game;
  @Nullable
  private String errorText;
  @Nullable
  private String reportNumber;

  @FXML
  private void onSend() {
    saveContact();
    BugReportProgressModel model = new BugReportProgressModel(createReport(), getGameId(), null);
    ProgressDialog.createProgressDialog(stage, model);
    if (model.getReportNumber() == null) {
      // the dialog stays open, so the texts are not lost
      WidgetFactory.showAlert(stage, model.getError(), Messages.get("dialog.bug_report.error_help"));
      return;
    }
    // the confirmation is shown by BugReportDialog: a dialog opened here, after the close, would never be painted
    reportNumber = model.getReportNumber();
    stage.close();
  }

  @FXML
  private void onSave() {
    FileChooser chooser = new FileChooser();
    chooser.setTitle(Messages.get("dialog.bug_report.save"));
    chooser.setInitialFileName("vpin-studio-bug-report.zip");
    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("ZIP", "*.zip"));
    File target = chooser.showSaveDialog(stage);
    if (target == null) {
      return;
    }

    saveContact();
    BugReportProgressModel model = new BugReportProgressModel(createReport(), getGameId(), target);
    ProgressDialog.createProgressDialog(stage, model);
    if (model.getError() != null) {
      WidgetFactory.showAlert(stage, model.getError());
    }
    else {
      WidgetFactory.showInformation(stage, Messages.get("dialog.bug_report.saved"), target.getAbsolutePath());
    }
  }

  @FXML
  private void onClearTable() {
    game = null;
    tableAutoComplete.setText("");
    clearTableBtn.setDisable(true);
  }

  @FXML
  @Override
  public void onDialogCancel() {
    saveContact();
    stage.close();
  }

  /**
   * Kept for the next report (also if this one is cancelled), an emptied field removes it.
   */
  private void saveContact() {
    LocalUISettings.saveProperty(LocalUISettings.BUG_REPORT_CONTACT, getContact());
  }

  @NonNull
  private BugReport createReport() {
    BugReport report = new BugReport();
    report.setTitle(titleField.getText().trim());
    report.setDescription(descriptionText.getText().trim());
    report.setSteps(StringUtils.trimToNull(stepsText.getText()));
    report.setContact(getContact());
    report.setTableName(game != null ? game.getGameDisplayName() : null);
    report.setStudioVersion(Studio.getVersion());
    report.setOperatingSystem(System.getProperty("os.name") + " " + System.getProperty("os.version"));
    // sent as form data too, not only within the redacted zip file
    report.setErrorText(errorText != null ? new LogRedactor(List.of()).redact(errorText) : null);
    return report;
  }

  /**
   * @return the number of the sent report, null if the dialog was closed without sending one
   */
  @Nullable
  String getReportNumber() {
    return reportNumber;
  }

  @Nullable
  String getContact() {
    return StringUtils.trimToNull(contactField.getText());
  }

  private int getGameId() {
    return game != null ? game.getId() : -1;
  }

  private void validate() {
    sendBtn.setDisable(!consentCheckbox.isSelected() || StringUtils.isBlank(titleField.getText()) || StringUtils.isBlank(descriptionText.getText()));
  }

  void setData(@NonNull Stage stage, @Nullable String title, @Nullable String errorText, @Nullable GameRepresentation game) {
    this.stage = stage;
    this.errorText = errorText;
    this.titleField.setText(StringUtils.defaultString(title));
    if (game != null) {
      setGame(game);
      tableAutoComplete.setText(game.getGameDisplayName());
    }
    Platform.runLater(() -> (StringUtils.isBlank(title) ? titleField : descriptionText).requestFocus());
  }

  private void setGame(@Nullable GameRepresentation game) {
    this.game = game;
    clearTableBtn.setDisable(game == null);
  }

  private List<AutoMatchModel> matchTables(String input) {
    return games.stream()
        .filter(g -> Strings.CI.contains(g.getGameDisplayName(), input))
        .map(g -> new AutoMatchModel(g.getGameDisplayName(), String.valueOf(g.getId())))
        .toList();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    tableAutoComplete = new AutoCompleteTextField(tableField, id -> {
      setGame(games.stream().filter(g -> String.valueOf(g.getId()).equals(id)).findFirst().orElse(null));
    }, this::matchTables);
    // a text that is not one of the tables would be ignored
    tableAutoComplete.setText("");
    clearTableBtn.setDisable(true);

    contactField.setText(StringUtils.defaultString(LocalUISettings.getString(LocalUISettings.BUG_REPORT_CONTACT)));

    titleField.textProperty().addListener((observable, oldValue, newValue) -> validate());
    descriptionText.textProperty().addListener((observable, oldValue, newValue) -> validate());
    consentCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> validate());
    validate();

    JFXFuture.supplyAsync(() -> {
      List<GameRepresentation> result = new ArrayList<>(Studio.client.getGameService().getVpxGamesCached());
      result.addAll(Studio.client.getGameService().getFPGamesCached());
      return result;
    }).onErrorSupply(e -> new ArrayList<>()).thenAcceptLater(result -> games = result);
  }
}
