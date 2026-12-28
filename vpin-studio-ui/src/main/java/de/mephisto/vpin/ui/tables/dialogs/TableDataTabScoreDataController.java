package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.HighscoreFiles;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.system.FileInfo;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.SystemUtil;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.TableScanProgressModel;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.*;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableDataTabScoreDataController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  public static final String UNPLAYED_STATUS_ICON = "bi-check2-circle";
  private final static int DEBOUNCE_MS = 300;

  private final Debouncer debouncer = new Debouncer();

  @FXML
  private VBox root;


  @FXML
  private HBox hsFileStatusBox;

  @FXML
  private HBox romStatusBox;

  @FXML
  private TextField altRomName;

  @FXML
  private ComboBox<String> romName;

  @FXML
  private ComboBox<String> highscoreFileName;

  @FXML
  private TextField scannedHighscoreFileName;

  @FXML
  private TextField scannedRomName;

  @FXML
  private TextField scannedAltRomName;

  @FXML
  private Button openHsFileBtn;

  @FXML
  private Button applyAltRomBtn;

  @FXML
  private Button applyRomBtn;

  @FXML
  private Button applyHsBtn;

  @FXML
  private Button resetBtn;

  @FXML
  private Label hsMappingLabel;

  private TableDataController tableDataController;

  private GameRepresentation game;

  /**
   * Incremented on every setGame() call so that an async response that resolves after
   * a subsequent Next/Prev navigation can detect it is stale and discard itself.
   */
  private int gameLoadSequence = 0;

  /**
   * true while the controls are filled by the controller: the ComboBox fires value changes when its items are replaced,
   * these must not be written into the table details (#1155).
   */
  private boolean updatingControls = false;

  @FXML
  private void onScoreReset() {
    TableDialogs.openHighscoresResetDialog(Arrays.asList(game));
  }

  @FXML
  private void onTableScan() {
    ProgressDialog.createProgressDialog(new TableScanProgressModel(Messages.get("dialog.scanning", game.getGameDisplayName()), Collections.singletonList(game)));
    this.game = client.getGameService().getGame(this.game.getId());
    refreshScannedValues();
  }


  @FXML
  private void onEMHighscore() {
    FileInfo hsFileinfo = client.getGameService().getHighscoreFileInfo(this.game.getId());
    if (hsFileinfo == null || hsFileinfo.getFallback() == null) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.failed_to_open_em_highscore_file_user"));
      return;
    }
    // the fallback is the (closest existing) folder of the highscore file, resolved on the server
    SystemUtil.openFolder(hsFileinfo.getFallback());
  }

  @FXML
  private void onRomApply() {
    romName.setValue(scannedRomName.getText());
  }

  @FXML
  private void onAltRomApply() {
    altRomName.setText(scannedAltRomName.getText());
  }

  @FXML
  private void onHsApply() {
    highscoreFileName.setValue(scannedHighscoreFileName.getText());
  }

  public void setGame(GameRepresentation game, TableDetails tableDetails, ServerSettings serverSettings) {
    this.game = game;
    int sequence = ++gameLoadSequence;

    // the values are known already, only the suggestions have to be loaded: never show the values of the previous table
    tableDataController.withDirtyTrackingSuppressed(() -> updateControls(() -> populate(game, tableDetails, serverSettings)));
    refreshStatusIcons();

    JFXFuture.supplyAsync(() -> {
      return client.getGameService().getHighscoreFiles(game.getId());
    }).thenAcceptLater((highscoreFiles) -> {
      if (sequence != gameLoadSequence) {
        // a newer setGame() call has already superseded this one, discard the stale response
        return;
      }
      updateControls(() -> populateSuggestions(highscoreFiles));
    });
  }

  private void updateControls(Runnable r) {
    boolean wasUpdating = updatingControls;
    updatingControls = true;
    try {
      r.run();
    }
    finally {
      updatingControls = wasUpdating;
    }
  }

  private void populateSuggestions(HighscoreFiles highscoreFiles) {
    List<String> availableRoms = new ArrayList<>();
    if (highscoreFiles.getNvRams() != null) {
      availableRoms.addAll(highscoreFiles.getNvRams());
    }
    if (highscoreFiles.getVpRegEntries() != null) {
      availableRoms.addAll(highscoreFiles.getVpRegEntries());
    }
    setSuggestions(romName, availableRoms);

    List<String> availableHsFiles = new ArrayList<>();
    if (highscoreFiles.getTextFiles() != null) {
      availableHsFiles.addAll(highscoreFiles.getTextFiles());
    }
    setSuggestions(highscoreFileName, availableHsFiles);
  }

  /**
   * Replaces the items, but keeps the value and the text that may have been typed in the meantime.
   */
  static void setSuggestions(ComboBox<String> comboBox, List<String> suggestions) {
    String value = comboBox.getValue();
    String text = comboBox.getEditor().getText();
    int caret = comboBox.getEditor().getCaretPosition();

    List<String> items = new ArrayList<>(suggestions);
    Collections.sort(items);
    items.addFirst(null);
    comboBox.setItems(FXCollections.observableList(items));

    comboBox.setValue(value);
    comboBox.getEditor().setText(text);
    comboBox.getEditor().positionCaret(caret);
  }

  /**
   * Also resets the editor: it may contain text that has not been committed as value yet.
   */
  static void setComboBoxValue(ComboBox<String> comboBox, String value) {
    comboBox.setValue(value);
    comboBox.getEditor().setText(value != null ? value : "");
  }

  private void populate(GameRepresentation game, TableDetails tableDetails, ServerSettings serverSettings) {
    this.romName.setPromptText("");
    this.altRomName.setPromptText("");
    this.highscoreFileName.setPromptText("");

    refreshScannedValues();


    applyRomBtn.setDisable(true);
    String tableRomName = tableDetails != null ? tableDetails.getRomName() : null;
    setComboBoxValue(romName, tableRomName);

    if (StringUtils.isEmpty(tableRomName) && !StringUtils.isEmpty(game.getScannedRom())) {
      if (!StringUtils.isEmpty(game.getRomAlias())) {
        romName.setPromptText(Messages.get("dialog.aliased_rom_hint", game.getRom()));
      }
      else {
        romName.setPromptText(Messages.get("dialog.scanned_value_hint", game.getScannedRom()));
      }

      applyRomBtn.setDisable(false);
    }

    applyAltRomBtn.setDisable(true);
    String tableRomAlt = tableDetails != null ? tableDetails.getRomAlt() : null;
    altRomName.setText(tableRomAlt);

    if (StringUtils.isEmpty(tableRomAlt) && !StringUtils.isEmpty(game.getScannedAltRom())) {
      altRomName.setPromptText(Messages.get("dialog.scanned_value_hint", game.getScannedAltRom()));
      applyAltRomBtn.setDisable(false);
    }

    resetBtn.setVisible(client.getEmulatorService().isVpxGame(game));

    scannedRomName.setText(game.getScannedRom());
    applyRomBtn.setDisable(StringUtils.isEmpty(scannedRomName.getText()));

    scannedAltRomName.setText(game.getScannedAltRom());
    applyAltRomBtn.setDisable(StringUtils.isEmpty(scannedAltRomName.getText()));

    scannedHighscoreFileName.setText(game.getScannedHsFileName());
    applyHsBtn.setDisable(StringUtils.isEmpty(scannedHighscoreFileName.getText()));
    hsMappingLabel.setText(Messages.get("tables.table_data_tab_scoredata.the_value_is_mapped_to_popper_field", serverSettings.getMappingHsFileName()));

    setComboBoxValue(highscoreFileName, game.getHsFileName());

    tableDataController.setHsFilenameValue(highscoreFileName.getValue());
    if (StringUtils.isEmpty(highscoreFileName.getValue()) && !StringUtils.isEmpty(game.getScannedHsFileName())) {
      highscoreFileName.setPromptText(Messages.get("dialog.scanned_value_hint", game.getScannedHsFileName()));
    }
  }

  public boolean save() {
    return true;
  }

  public void refreshScannedValues() {
    if (!client.getEmulatorService().isVpxGame(game)) {
      return;
    }

    scannedRomName.setText(game.getScannedRom());
    applyRomBtn.setDisable(StringUtils.isEmpty(game.getScannedRom()));

    scannedAltRomName.setText(game.getScannedAltRom());
    applyAltRomBtn.setDisable(StringUtils.isEmpty(game.getScannedAltRom()));

    scannedHighscoreFileName.setText(game.getScannedHsFileName());
    scannedHighscoreFileName.setPromptText("");

    resetBtn.setDisable(game.getHighscoreType() == null);

    if (!StringUtils.isEmpty(game.getScannedHsFileName()) && !StringUtils.isEmpty(highscoreFileName.getValue())) {
      highscoreFileName.setPromptText(Messages.get("dialog.scanned_value_hint", game.getScannedHsFileName()));
    }
    else if (StringUtils.isEmpty(game.getScannedHsFileName()) && !StringUtils.isEmpty(game.getScannedAltRom())) {
      //apply scannedAltRom (aka tablename) fallback for scanned highscore field
      scannedHighscoreFileName.setPromptText(Messages.get("dialog.scanned_value_hint", game.getScannedAltRom() + ".txt"));
    }
    applyHsBtn.setDisable(StringUtils.isEmpty(game.getScannedHsFileName()));
  }


  private void onHighscoreFilenameUpdate(String newValue) {
    tableDataController.setHsFilenameValue(newValue);
    refreshStatusIcons();
  }

  private void onAltRomNameUpdate(String newValue) {
    tableDataController.setTableDetailProperty("romAlt", newValue);
    refreshStatusIcons();
  }

  private void onAltRomNameFocusChange(Boolean newValue) {
    if (!newValue) {
      altRomName.setPromptText("");
      if (StringUtils.isEmpty(altRomName.getText()) && !StringUtils.isEmpty(game.getScannedAltRom())) {
        altRomName.setPromptText(Messages.get("dialog.scanned_value_hint", game.getScannedAltRom()));
      }
    }
  }

  private void onRomNameUpdate(String newValue) {
    tableDataController.setTableDetailProperty("romName", newValue);
    refreshStatusIcons();
  }


  private void onRomNameFocusChange(Boolean newValue) {
    if (!newValue) {
      romName.setPromptText("");
      if (StringUtils.isEmpty(romName.getValue()) && !StringUtils.isEmpty(game.getScannedRom())) {
        if (!StringUtils.isEmpty(game.getRomAlias())) {
          romName.setPromptText(Messages.get("dialog.aliased_rom_hint", game.getRom()));
        }
        else {
          romName.setPromptText(Messages.get("dialog.scanned_value_hint", game.getScannedRom()));
        }
      }
    }
  }

  private void refreshStatusIcons() {
    // get the score validations with the modified TableDetails (real time check)
    TableDetails tableDetails = tableDataController.getTableDetails();
    int sequence = gameLoadSequence;
    JFXFuture.supplyAsync(() -> {
      return client.getGameService().getGameScoreValidation(game.getId(), tableDetails);
    }).thenAcceptLater((gameScoreValidation) -> {
      if (sequence != gameLoadSequence) {
        // the game has since been switched, this validation result is no longer relevant
        return;
      }

      romStatusBox.getChildren().removeAll(romStatusBox.getChildren());
      hsFileStatusBox.getChildren().removeAll(hsFileStatusBox.getChildren());

      String statusRom = gameScoreValidation.getRomStatus();
      if (statusRom != null) {
        FontIcon icon = WidgetFactory.createIcon(gameScoreValidation.getRomIcon());
        ThemeColors.setIconColor(icon, gameScoreValidation.getRomIconColor());
        Label l = new Label();
        l.setGraphic(icon);
        l.setTooltip(new Tooltip(statusRom));
        romStatusBox.getChildren().add(l);
      }

      String statusHsFile = gameScoreValidation.getHighscoreFilenameStatus();
      if (statusHsFile != null) {
        FontIcon icon = WidgetFactory.createIcon(gameScoreValidation.getHighscoreFilenameIcon());
        ThemeColors.setIconColor(icon, gameScoreValidation.getHighscoreFilenameIconColor());
        Label l = new Label();
        l.setGraphic(icon);
        l.setTooltip(new Tooltip(statusHsFile));
        hsFileStatusBox.getChildren().add(l);
      }
    });
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    openHsFileBtn.setVisible(client.getSystemService().isLocal());
  }

  public void initBindings(TableDataController tableDataController) {
    this.tableDataController = tableDataController;

    romName.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingControls) {
        onRomNameUpdate(newValue);
      }
    });
    romName.focusedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        onRomNameFocusChange(newValue);
      }
    });

    romName.getEditor().textProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingControls) {
        debounceUpdate("romName", () -> onRomNameUpdate(newValue));
      }
    });

    altRomName.textProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingControls) {
        onAltRomNameUpdate(newValue);
      }
    });
    altRomName.focusedProperty().addListener((observable, oldValue, newValue) -> onAltRomNameFocusChange(newValue));

    highscoreFileName.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingControls) {
        onHighscoreFilenameUpdate(newValue);
      }
    });
    highscoreFileName.getEditor().textProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingControls) {
        debounceUpdate("highscoreFileName", () -> onHighscoreFilenameUpdate(newValue));
      }
    });
  }

  /**
   * The update is dropped if another table has been opened in the meantime.
   */
  private void debounceUpdate(String key, Runnable update) {
    TableDetails tableDetails = tableDataController.getTableDetails();
    debouncer.debounce(key, () -> {
      if (tableDetails == tableDataController.getTableDetails()) {
        update.run();
      }
    }, DEBOUNCE_MS, true);
  }
}
