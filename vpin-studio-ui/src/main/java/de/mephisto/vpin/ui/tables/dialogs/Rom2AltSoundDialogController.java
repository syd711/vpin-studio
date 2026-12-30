package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.altsound.Rom2AltSoundInfo;
import de.mephisto.vpin.restclient.altsound.Rom2AltSoundOptions;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.jobs.JobPoller;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

/**
 * Creates an ALT sound pack from the ROM of a table with rom2altsound.
 */
public class Rom2AltSoundDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Label tableLabel;

  @FXML
  private Label romLabel;

  @FXML
  private Label romFileLabel;

  @FXML
  private Label gameLabel;

  @FXML
  private Label soundBoardLabel;

  @FXML
  private Label romStatusLabel;

  @FXML
  private Label targetFolderLabel;

  @FXML
  private HBox errorBox;

  @FXML
  private Label errorText;

  @FXML
  private RadioButton volumeFactoryRadio;

  @FXML
  private RadioButton volumeReferenceRadio;

  @FXML
  private Spinner<Integer> maxSecsSpinner;

  @FXML
  private CheckBox enableAltSoundCheckbox;

  @FXML
  private Spinner<Integer> loopMaxSecsSpinner;

  @FXML
  private Spinner<Integer> introLoopSecsSpinner;

  @FXML
  private CheckBox mergeTwinsCheckbox;

  @FXML
  private CheckBox dcBlockCheckbox;

  @FXML
  private CheckBox noFactoryCheckbox;

  @FXML
  private CheckBox checkDuckingCheckbox;

  @FXML
  private CheckBox noChipCheckCheckbox;

  @FXML
  private CheckBox bsmtHleCheckbox;

  @FXML
  private Button createBtn;

  private Stage stage;
  private GameRepresentation game;

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    errorBox.managedProperty().bindBidirectional(errorBox.visibleProperty());
    errorBox.setVisible(false);
    createBtn.setDisable(true);

    maxSecsSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 900, Rom2AltSoundOptions.DEFAULT_MAX_SECS));
    loopMaxSecsSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 900, Rom2AltSoundOptions.DEFAULT_LOOP_MAX_SECS));
    introLoopSecsSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 3600, Rom2AltSoundOptions.DEFAULT_INTRO_LOOP_SECS));
  }

  public void setData(@NonNull Stage stage, @NonNull GameRepresentation game) {
    this.stage = stage;
    this.game = game;
    tableLabel.setText(game.getGameDisplayName());
    romLabel.setText(game.getRom());
    refreshInfo();
  }

  private void refreshInfo() {
    createBtn.setDisable(true);
    errorBox.setVisible(false);
    romFileLabel.setText("-");
    gameLabel.setText("-");
    soundBoardLabel.setText(Messages.get("tables.rom2altsound.checking_rom"));
    romStatusLabel.setText("-");
    targetFolderLabel.setText("-");

    int gameId = game.getId();
    JFXFuture.supplyAsync(() -> Studio.client.getAltSoundService().getRom2AltSoundInfo(gameId))
        .thenAcceptLater(this::setInfo)
        .onErrorLater(e -> {
          LOG.error("Failed to check ROM of game {}: {}", gameId, e.getMessage(), e);
          soundBoardLabel.setText("-");
          showError(e.getMessage());
        });
  }

  private void setInfo(@NonNull Rom2AltSoundInfo info) {
    romFileLabel.setText(StringUtils.defaultIfEmpty(info.getRomFile(), "-"));
    targetFolderLabel.setText(StringUtils.defaultIfEmpty(info.getAltSoundFolder(), "-"));

    List<String> gameParts = new ArrayList<>();
    if (info.getDescription() != null) {
      gameParts.add(info.getDescription());
    }
    if (info.getManufacturer() != null) {
      gameParts.add(info.getManufacturer());
    }
    if (info.getYear() != null) {
      gameParts.add(info.getYear());
    }
    gameLabel.setText(gameParts.isEmpty() ? "-" : String.join(", ", gameParts));

    String board = StringUtils.defaultIfEmpty(info.getSoundBoard(), "-");
    if (!info.getSoundInterfaces().isEmpty()) {
      board += " (" + String.join(", ", info.getSoundInterfaces()) + ")";
    }
    soundBoardLabel.setText(board);

    String status = StringUtils.defaultIfEmpty(info.getStatus(), "-");
    if (!info.getIssues().isEmpty()) {
      status += ": " + String.join(", ", info.getIssues());
    }
    romStatusLabel.setText(status);

    if (info.isAltSoundExists()) {
      showError(Messages.get("tables.rom2altsound.altsound_exists"));
    }
    else if (!info.isSupported()) {
      showError(StringUtils.defaultIfEmpty(info.getError(), Messages.get("tables.rom2altsound.not_supported")));
    }
    createBtn.setDisable(!info.isSupported() || info.isAltSoundExists());
  }

  private void showError(@Nullable String msg) {
    errorText.setText(msg);
    errorBox.setVisible(true);
  }

  @FXML
  private void onProjectLink() {
    Studio.browse(Rom2AltSoundInfo.PROJECT_URL);
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    stage.close();
  }

  @FXML
  private void onCreateClick(ActionEvent e) {
    Rom2AltSoundOptions options = new Rom2AltSoundOptions();
    options.setVolume(volumeReferenceRadio.isSelected() ? Rom2AltSoundOptions.VOLUME_REFERENCE : Rom2AltSoundOptions.VOLUME_FACTORY);
    options.setMaxSecs(maxSecsSpinner.getValue());
    options.setEnableAltSound(enableAltSoundCheckbox.isSelected());
    options.setLoopMaxSecs(loopMaxSecsSpinner.getValue());
    options.setIntroLoopSecs(introLoopSecsSpinner.getValue());
    options.setMergeTwins(mergeTwinsCheckbox.isSelected());
    options.setDcBlock(dcBlockCheckbox.isSelected());
    options.setNoFactory(noFactoryCheckbox.isSelected());
    options.setCheckDucking(checkDuckingCheckbox.isSelected());
    options.setNoChipCheck(noChipCheckCheckbox.isSelected());
    options.setBsmtHle(bsmtHleCheckbox.isSelected());

    try {
      JobDescriptor job = Studio.client.getAltSoundService().generateAltSound(game.getId(), options);
      if (job != null && !StringUtils.isEmpty(job.getError())) {
        WidgetFactory.showAlert(stage, Messages.get("common.error"), job.getError());
        return;
      }
      JobPoller.getInstance().setPolling();
      stage.close();
    }
    catch (Exception ex) {
      LOG.error("Failed to start the ALT sound generation: {}", ex.getMessage(), ex);
      WidgetFactory.showAlert(stage, Messages.get("common.error"), ex.getMessage());
    }
  }

  @Override
  public void onDialogCancel() {
  }
}
