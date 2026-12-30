package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.validation.GameValidationCode;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.restclient.vpinmame.PinMamePluginInfo;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.validation.GameValidationTexts;
import de.mephisto.vpin.ui.tables.vbsedit.VBSManager;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.DismissalUtil;
import de.mephisto.vpin.ui.util.GridRows;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.util.FrontendUtil.addIntegerValidation;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarMameController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private final Debouncer debouncer = new Debouncer();

  public final static java.util.List<SoundMode> SOUND_MODES = Arrays.asList(
      new SoundMode(0, Messages.get("dialog.mame_sound_mode_0")),
      new SoundMode(1, Messages.get("dialog.mame_sound_mode_1")),
      new SoundMode(2, Messages.get("dialog.mame_sound_mode_2")),
      new SoundMode(3, Messages.get("dialog.mame_sound_mode_3")));

  @FXML
  private ScrollPane dataScrollPane;

  @FXML
  private VBox dataBox;

  @FXML
  private VBox romValueBox;

  @FXML
  private VBox emptyDataBox;

  @FXML
  private VBox invalidDataBox;

  @FXML
  private Pane noInputDataBox;

  @FXML
  private VBox tablesBox;

  @FXML
  private VBox tableListBox;

  @FXML
  private VBox errorBox;

  @FXML
  private Label errorTitle;

  @FXML
  private Label errorText;

  @FXML
  private CheckBox skipPinballStartupTest;

  @FXML
  private CheckBox useSound;

  @FXML
  private CheckBox useSamples;

  @FXML
  private CheckBox compactDisplay;

  @FXML
  private CheckBox doubleDisplaySize;

  @FXML
  private CheckBox ignoreRomCrcError;

  @FXML
  private CheckBox cabinetMode;

  @FXML
  private CheckBox showDmd;

  @FXML
  private CheckBox useExternalDmd;

  @FXML
  private CheckBox colorizeDmd;

  @FXML
  private ComboBox<SoundMode> soundModeCombo;

  @FXML
  private CheckBox forceStereo;

  @FXML
  private Spinner<Integer> volumeSpinner;

  @FXML
  private Button applyDefaultsBtn;

  @FXML
  private Button mameBtn;

  @FXML
  private Button aliasBtn;

  @FXML
  private Button createRomBtn;

  @FXML
  private Button reloadBtn;

  @FXML
  private Button scriptBtn;

  @FXML
  private Button copyRomAliasBtn;

  @FXML
  private Button copyRomBtn;

  @FXML
  private Button deleteRomBtn;

  @FXML
  private Button deleteAliasBtn;

  @FXML
  private Button deleteNvOffsetBtn;

  @FXML
  private GridPane romGrid;

  @FXML
  private Label labelRomFile;

  @FXML
  private FontIcon romFileIcon;

  @FXML
  private Label labelRomAlias;

  @FXML
  private Label nvOffsetLabel;

  @FXML
  private Label labelRom;

  @FXML
  private Button nvOffsetBtn;

  @FXML
  private Label nvOffsetHelpLabel;

  @FXML
  private Label nvOffsetHintLabel;

  @FXML
  private Pane pluginHintBox;

  @FXML
  private VBox optionsBox;

  @FXML
  private Tooltip aliasTooltip;

  @FXML
  private Tooltip romAliasTooltip;


  private Optional<GameRepresentation> game = Optional.empty();

  private TablesSidebarController tablesSidebarController;
  private VPinMameOptions options;

  /**
   * How the PinMAME plugin of VPX 10.9 runs the selected table, never null
   */
  private PinMamePluginInfo pluginInfo = new PinMamePluginInfo();

  private boolean saveDisabled = false;

  // Add a public no-args constructor
  public TablesSidebarMameController() {
  }


  private void onDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_vpin_mame_settings_for_table", this.game.get().getGameDisplayName()),
        Messages.get("dialog.the_default_settings_will_be_restored_on"));
    String rom = game.get().getRom();
    if (StringUtils.isEmpty(rom)) {
      return;
    }

    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      new Thread(() -> {
        client.getMameService().deleteSettings(rom);
        Platform.runLater(() -> {
          EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
        });
      }).start();
    }
  }

  @FXML
  private void onRomAliasCopy() {
    Clipboard clipboard = Clipboard.getSystemClipboard();
    ClipboardContent content = new ClipboardContent();
    content.putString(game.get().getRomAlias());
    clipboard.setContent(content);
  }

  @FXML
  private void onRomCopy() {
    Clipboard clipboard = Clipboard.getSystemClipboard();
    ClipboardContent content = new ClipboardContent();
    content.putString(game.get().getRom());
    clipboard.setContent(content);
  }

  @FXML
  private void onRomDelete() {
    if (game.isEmpty() || !pluginInfo.isRomFileExists()) {
      return;
    }
    GameRepresentation g = game.get();
    try {
      String usages = getUsagesText(client.getMameService().getRomFileUsages(g.getId()));
      if (confirmDelete(Messages.get("msg.delete_rom_file", g.getRom()), pluginInfo.getRomFile(), usages)) {
        client.getMameService().deleteRomFile(g.getId());
        EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
      }
    }
    catch (Exception e) {
      showDeletionError("ROM file", g, e);
    }
  }

  @FXML
  private void onAliasDelete() {
    if (game.isEmpty() || StringUtils.isEmpty(game.get().getRomAlias())) {
      return;
    }
    GameRepresentation g = game.get();
    try {
      String usages = getUsagesText(client.getMameService().getAliasUsages(g.getId()));
      if (confirmDelete(Messages.get("msg.delete_rom_alias", g.getRomAlias()), Messages.get("msg.delete_rom_alias_hint", g.getRomAlias(), g.getRom()), usages)) {
        client.getMameService().deleteAlias(g.getId());
        EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
        EventManager.getInstance().notifyTableChange(g.getId(), g.getRomAlias());
      }
    }
    catch (Exception e) {
      showDeletionError("ROM alias", g, e);
    }
  }

  @FXML
  private void onNvOffsetDelete() {
    if (game.isEmpty() || game.get().getNvOffset() <= 0) {
      return;
    }
    GameRepresentation g = game.get();
    // the PinMAME plugin ignores the NVOffset, removing it does not change the highscore file
    String hint = pluginInfo.isPluginUsed() ? null : Messages.get("dialog.delete_nvoffset_hint");
    if (!confirmDelete(Messages.get("msg.delete_nvoffset", String.valueOf(g.getNvOffset()), g.getGameDisplayName()), hint, null)) {
      return;
    }
    try {
      int nvOffset = client.getVpxService().setNvOffset(g.getId(), 0);
      if (nvOffset != 0) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.the_nvoffset_value_has_not_been_set"), Messages.get("dialog.use_the_script_editor_to_set_the"));
      }
      EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
    }
    catch (Exception e) {
      showDeletionError("NVOffset", g, e);
    }
  }

  private static boolean confirmDelete(String text, @Nullable String help1, @Nullable String help2) {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, text, help1, help2, Messages.get("common.delete"));
    return result.isPresent() && result.get().equals(ButtonType.OK);
  }

  /**
   * @return the warning for a ROM or alias that is used by other tables, null if there are none
   */
  @Nullable
  private static String getUsagesText(List<String> tables) {
    if (tables.isEmpty()) {
      return null;
    }
    String names = String.join(", ", tables.subList(0, Math.min(5, tables.size())));
    return Messages.get("msg.also_used_by_tables", String.valueOf(tables.size()), tables.size() > 5 ? names + ", …" : names);
  }

  private static void showDeletionError(String name, GameRepresentation g, Exception e) {
    LOG.error("Failed to delete the {} of {}: {}", name, g.getGameDisplayName(), e.getMessage(), e);
    WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.deletion_failed", e.getMessage()));
  }

  @FXML
  private void onNvOffset() {
    if (this.game.isPresent()) {
      onNvOffset(this.game.get().getId());
    }
  }

  @FXML
  public void onScriptEdit() {
    VBSManager.getInstance().edit(this.game);
  }

  private void onNvOffset(int gameId) {
    GameRepresentation g = client.getGameService().getGame(gameId);
    if (g == null) {
      return;
    }

    int nvOffset = g.getNvOffset();
    if (nvOffset == 0) {
      nvOffset = 1;
    }
    String value = WidgetFactory.showInputDialog(Studio.stage, Messages.get("dialog.nvoffset"), Messages.get("dialog.enter_the_new_nvoffset_value_for_the"), null, null, String.valueOf(nvOffset));
    if (value != null) {
      try {
        nvOffset = Integer.parseInt(value);
      }
      catch (NumberFormatException e) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.invalid_nvoffset_value"), Messages.get("dialog.please_input_a_numeric_value"));
        onNvOffset(gameId);
        return;
      }

      if (nvOffset > 0 && nvOffset == g.getNvOffset()) {
        WidgetFactory.showInformation(Studio.stage, Messages.get("dialog.nvoffset_not_updated"), Messages.get("msg.nvoffset_not_updated_because_it_already_has", String.valueOf(nvOffset)), null);
        onNvOffset(gameId);
        return;
      }

      try {
        int nvOffset1 = client.getVpxService().setNvOffset(g.getId(), nvOffset);
        if (nvOffset1 == -1) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.the_nvoffset_value_has_not_been_set"), Messages.get("dialog.use_the_script_editor_to_set_the"));
        }
        else {
          EventManager.getInstance().notifyTableChange(g.getId(), g.getRom(), null);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to set nvoffset value: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.setting_nvoffset_failed", e.getMessage()), Messages.get("dialog.use_the_script_editor_to_set_the"));
      }
    }
  }

  @FXML
  private void onVPMAlias() {
    try {
      if (game.isPresent()) {
        GameRepresentation gameRepresentation = game.get();

        boolean pluginUsed = pluginInfo.isPluginUsed();
        TextEditorFile textEditorFile = new TextEditorFile(pluginUsed ? TextEditorFileTypes.PinMameAliasTxt : TextEditorFileTypes.VPMAliasTxt);
        textEditorFile.setEmulatorId(gameRepresentation.getEmulatorId());
        textEditorFile.setFileId(String.valueOf(gameRepresentation.getId()));
        boolean b = Dialogs.openTextEditor(textEditorFile, pluginUsed ? "alias.txt" : "VPMAlias.txt");
        if (b) {
          EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), gameRepresentation.getRom());
          if (!StringUtils.isEmpty(gameRepresentation.getRomAlias())) {
            EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), gameRepresentation.getRomAlias());
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to open alias text file: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_alias_text_file", e.getMessage()));
    }
  }

  @FXML
  private void onCreateRom() {
    game.ifPresent(VpmuSupport::openRomDialog);
  }

  @FXML
  private void onReload() {
    ProgressDialog.createProgressDialog(new MAMERefreshProgressModel(this.game.get()));
  }

  @FXML
  private void onMameSetup() {
    if (this.game.isPresent()) {
      if (!client.getMameService().runSetup()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_setup_exe"), Messages.get("dialog.the_setup_exe_file_was_not_found"));
      }
    }
  }

  @FXML
  private void onApplyDefaults() {
    try {
      if (options.isExistInRegistry()) {
        onDelete();
      }
      else {
        noInputDataBox.setVisible(false);
        VPinMameOptions defaultOptions = client.getMameService().getOptions(VPinMameOptions.DEFAULT_KEY);

        options.setSkipPinballStartupTest(defaultOptions.isSkipPinballStartupTest());
        options.setUseSound(defaultOptions.isUseSound());
        options.setUseSamples(defaultOptions.isUseSamples());
        options.setCompactDisplay(defaultOptions.isCompactDisplay());
        options.setDoubleDisplaySize(defaultOptions.isDoubleDisplaySize());
        options.setIgnoreRomCrcError(defaultOptions.isIgnoreRomCrcError());
        options.setCabinetMode(defaultOptions.isCabinetMode());
        options.setShowDmd(defaultOptions.isShowDmd());
        options.setUseExternalDmd(defaultOptions.isUseExternalDmd());
        options.setColorizeDmd(defaultOptions.isColorizeDmd());
        options.setSoundMode(defaultOptions.getSoundMode());
        options.setForceStereo(defaultOptions.isForceStereo());

        client.getMameService().saveOptions(options);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to save mame settings: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_mame_settings", e.getMessage()));
    }
    finally {
      Studio.client.getGameService().reload(game.get().getId());
      EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
    }
  }

  @FXML
  private void onDismiss() {
    GameRepresentation g = game.get();
    DismissalUtil.dismissValidation(g, game.get().getValidationState());
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    dataBox.managedProperty().bindBidirectional(dataBox.visibleProperty());
    dataScrollPane.managedProperty().bindBidirectional(dataScrollPane.visibleProperty());
    romValueBox.managedProperty().bindBidirectional(romValueBox.visibleProperty());
    emptyDataBox.managedProperty().bindBidirectional(emptyDataBox.visibleProperty());
    noInputDataBox.managedProperty().bindBidirectional(noInputDataBox.visibleProperty());
    invalidDataBox.managedProperty().bindBidirectional(invalidDataBox.visibleProperty());
    tablesBox.managedProperty().bindBidirectional(tablesBox.visibleProperty());
    errorBox.managedProperty().bindBidirectional(errorBox.visibleProperty());
    errorBox.setVisible(false);
    invalidDataBox.setVisible(false);
    tablesBox.setVisible(false);

    mameBtn.managedProperty().bind(mameBtn.visibleProperty());
    createRomBtn.managedProperty().bind(createRomBtn.visibleProperty());
    applyDefaultsBtn.managedProperty().bind(applyDefaultsBtn.visibleProperty());
    nvOffsetBtn.managedProperty().bind(nvOffsetBtn.visibleProperty());
    deleteRomBtn.managedProperty().bind(deleteRomBtn.visibleProperty());
    deleteAliasBtn.managedProperty().bind(deleteAliasBtn.visibleProperty());
    deleteNvOffsetBtn.managedProperty().bind(deleteNvOffsetBtn.visibleProperty());
    // nvOffsetHelpLabel stays managed when hidden, so the buttons of all rows are aligned
    nvOffsetHintLabel.managedProperty().bind(nvOffsetHintLabel.visibleProperty());
    pluginHintBox.managedProperty().bind(pluginHintBox.visibleProperty());
    optionsBox.managedProperty().bind(optionsBox.visibleProperty());
    refreshPluginView(null);
    mameBtn.setDisable(!client.getSystemService().isLocal());

    noInputDataBox.setVisible(false);

    skipPinballStartupTest.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    useSound.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    useSamples.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    compactDisplay.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    doubleDisplaySize.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    ignoreRomCrcError.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    cabinetMode.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    showDmd.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    useExternalDmd.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    colorizeDmd.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    soundModeCombo.setItems(FXCollections.observableList(SOUND_MODES));
    soundModeCombo.valueProperty().addListener((observable, oldValue, newValue) -> saveOptions());
    forceStereo.selectedProperty().addListener((observable, oldValue, newValue) -> saveOptions());

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 4000, 0);
    volumeSpinner.setValueFactory(factory);
    addIntegerValidation(volumeSpinner);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      saveOptions();
    });
  }


  public void setGame(Optional<GameRepresentation> game) {
    this.game = game;
    saveDisabled = true;
    this.reloadBtn.setDisable(game.isEmpty());
    this.refreshView(game);
    saveDisabled = false;
  }

  /**
   * The PinMAME plugin of VPX 10.9 ignores the VPinMAME options of the registry, the NVOffset and the VPMAlias.txt.
   */
  private void refreshPluginView(@Nullable GameRepresentation game) {
    pluginInfo = new PinMamePluginInfo();
    if (game != null) {
      try {
        pluginInfo = client.getMameService().getPluginInfo(game.getId());
      }
      catch (Exception e) {
        LOG.error("Failed to read the PinMAME plugin state of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
      }
    }

    boolean pluginUsed = pluginInfo.isPluginUsed();
    // without the registry (Linux) there are no options
    boolean optionsUsed = !pluginUsed && Features.VPINMAME_OPTIONS;
    optionsBox.setVisible(optionsUsed);
    applyDefaultsBtn.setVisible(optionsUsed);
    mameBtn.setVisible(optionsUsed && !Features.IS_STANDALONE);
    pluginHintBox.setVisible(pluginUsed);
    nvOffsetBtn.setVisible(!pluginUsed);
    nvOffsetHelpLabel.setVisible(!pluginUsed);
    nvOffsetHintLabel.setVisible(pluginUsed && game.getNvOffset() > 0);

    aliasBtn.setText(Messages.get(pluginUsed ? "tables.tables_sidebar_mame.alias_txt" : "tables.tables_sidebar_mame.vpmalias_txt"));
    aliasTooltip.setText(pluginUsed && pluginInfo.getAliasFile() != null
        ? Messages.get("tables.tables_sidebar_mame.open_alias_txt", pluginInfo.getAliasFile())
        : Messages.get("components.doflinx.open_vpmalias_txt_file"));
    romAliasTooltip.setText(Messages.get(pluginUsed ? "tables.tables_sidebar_mame.alias_help_plugin"
        : "tables.tables_sidebar_mame.in_visual_pinmame_vpinmame_the_vpmalias_mapping_feature"));
    aliasBtn.setDisable(game == null || (pluginUsed && pluginInfo.getAliasFile() == null));

    refreshRomFile();
    deleteAliasBtn.setVisible(game != null && !StringUtils.isEmpty(game.getRomAlias()));
    deleteNvOffsetBtn.setVisible(game != null && game.getNvOffset() > 0);
  }

  private void refreshRomFile() {
    String romFile = pluginInfo.getRomFile();
    boolean exists = pluginInfo.isRomFileExists();
    deleteRomBtn.setVisible(exists);
    // tables without PinMAME may have a ROM name too, e.g. for the highscores, they need no file
    if (romFile == null || (!exists && !pluginInfo.isRomRequired())) {
      GridRows.showOnly(romGrid, List.of(labelRom, labelRomAlias, nvOffsetLabel));
      return;
    }
    GridRows.showAll(romGrid);

    romFileIcon.setIconLiteral(exists ? "mdi2c-check-circle-outline" : "mdi2a-alert-circle-outline");
    romFileIcon.getStyleClass().removeAll("c-icon-ok", "c-icon-error");
    romFileIcon.getStyleClass().add(exists ? "c-icon-ok" : "c-icon-error");

    // the server may run on another OS
    String name = romFile.substring(Math.max(romFile.lastIndexOf('/'), romFile.lastIndexOf('\\')) + 1);
    labelRomFile.setText(exists ? romFile : Messages.get("tables.tables_sidebar_mame.rom_file_missing", name));
    Tooltip tooltip = new Tooltip(exists ? romFile : Messages.get("tables.tables_sidebar_mame.rom_file_missing_tooltip", romFile));
    tooltip.setWrapText(true);
    tooltip.setMaxWidth(500);
    labelRomFile.setTooltip(tooltip);
  }

  public void refreshView(Optional<GameRepresentation> gameOptional) {
    this.options = null;
    refreshPluginView(gameOptional.orElse(null));
    createRomBtn.setVisible(VpmuSupport.isRomCreationSupported(gameOptional.orElse(null)));

    invalidDataBox.setVisible(false);
    emptyDataBox.setVisible(gameOptional.isEmpty());
    dataBox.setVisible(gameOptional.isPresent());
    dataScrollPane.setVisible(gameOptional.isPresent());

    labelRomAlias.setText("-");
    nvOffsetLabel.setText("-");
    labelRom.setText("-");
    copyRomAliasBtn.setDisable(true);
    scriptBtn.setDisable(true);
    copyRomBtn.setDisable(true);
    nvOffsetBtn.setDisable(true);

    skipPinballStartupTest.setSelected(false);
    useSound.setSelected(false);
    useSamples.setSelected(false);
    compactDisplay.setSelected(false);
    doubleDisplaySize.setSelected(false);
    ignoreRomCrcError.setSelected(false);
    cabinetMode.setSelected(false);
    showDmd.setSelected(false);
    useExternalDmd.setSelected(false);
    colorizeDmd.setSelected(false);
    soundModeCombo.setValue(SOUND_MODES.getFirst());
    forceStereo.setSelected(false);
    volumeSpinner.getValueFactory().setValue(0);

    this.errorBox.setVisible(false);
    this.applyDefaultsBtn.setDisable(gameOptional.isEmpty());
    noInputDataBox.setVisible(false);
    tablesBox.setVisible(false);

    romValueBox.setVisible(false);

    if (gameOptional.isPresent()) {
      GameRepresentation game = gameOptional.get();

      nvOffsetBtn.setDisable(!HighscoreType.NVRam.equals(game.getHighscoreType()));
      romValueBox.setVisible(HighscoreType.NVRam.equals(game.getHighscoreType()));
      labelRomAlias.setText(!StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : "-");
      copyRomAliasBtn.setDisable(false);
      scriptBtn.setDisable(false);

      if (game.getNvOffset() > 0) {
        nvOffsetLabel.setText(String.valueOf(game.getNvOffset()));
      }

      List<GameRepresentation> data = tablesSidebarController.getTableOverviewController().getData();
      String rom = game.getRom();
      List<GameRepresentation> sharedGames = data.stream().filter(g -> !StringUtils.isEmpty(g.getRom()) && g.getRom().equals(rom) && g.getId() != game.getId()).toList();
      if (!sharedGames.isEmpty()) {
        tablesBox.setVisible(true);
        tableListBox.getChildren().removeAll(tableListBox.getChildren());
        for (GameRepresentation sharedGame : sharedGames) {
          // flat list row (sm-row): name + NVOffset, edit actions right
          HBox row = new HBox(6);
          row.setAlignment(Pos.CENTER_LEFT);
          row.setPadding(new Insets(6, 10, 6, 10));
          row.getStyleClass().add("sm-row");
          Label label = new Label(sharedGame.getGameDisplayName());
          label.getStyleClass().add("sm-text");
          label.setMaxWidth(Double.MAX_VALUE);
          HBox.setHgrow(label, Priority.ALWAYS);
          row.getChildren().add(label);
          if (sharedGame.getNvOffset() > 0) {
            Label offset = new Label("NVOffset " + sharedGame.getNvOffset());
            offset.getStyleClass().addAll("sm-pill", "sm-pill-unknown");
            row.getChildren().add(offset);
          }

          Button button = new Button("", WidgetFactory.createIcon("mdi2l-lead-pencil", 16, null));
          button.getStyleClass().addAll("sm-button", "sm-button-icon");
          button.setTooltip(new Tooltip(Messages.get("backglass.directb2s_sidebar.edit_table_data")));
          button.setOnAction(new EventHandler<ActionEvent>() {
            @Override
            public void handle(ActionEvent event) {
              TableDialogs.openTableDataDialog(tablesSidebarController.getTableOverviewController(), sharedGame);
            }
          });
          row.getChildren().add(button);

          if (HighscoreType.NVRam.equals(sharedGame.getHighscoreType()) && !pluginInfo.isPluginUsed()) {
            Button nvOffsetButton = new Button("", WidgetFactory.createIcon("mdi2s-script-text", 16, null));
            nvOffsetButton.getStyleClass().addAll("sm-button", "sm-button-icon");
            nvOffsetButton.setTooltip(new Tooltip(Messages.get("dialog.set_nvoffset")));
            nvOffsetButton.setOnAction(new EventHandler<ActionEvent>() {
              @Override
              public void handle(ActionEvent event) {
                onNvOffset(sharedGame.getId());
              }
            });

            row.getChildren().add(nvOffsetButton);
          }

          tableListBox.getChildren().add(row);
        }
      }

      if (!StringUtils.isEmpty(game.getRom())) {
        labelRom.setText(game.getRom());
        copyRomBtn.setDisable(false);
      }

      // an existing ROM file is a sign that the table uses PinMAME, although it saves its scores in the VPReg.stg
      invalidDataBox.setVisible(HighscoreType.VPReg.equals(game.getHighscoreType()) && !pluginInfo.isRomFileExists());
      if (invalidDataBox.isVisible()) {
        pluginHintBox.setVisible(false);
        applyDefaultsBtn.setDisable(true);
        dataBox.setVisible(false);
        dataScrollPane.setVisible(false);
        errorBox.setVisible(false);
        return;
      }

      boolean romSet = !StringUtils.isEmpty(game.getRom());
      setInputDisabled(!romSet);

      if (!optionsBox.isVisible()) {
        return;
      }

      if (romSet) {
        options = client.getMameService().getOptions(game.getRom());
        setInputDisabled(options == null || !options.isExistInRegistry());
        noInputDataBox.setVisible(options == null || !options.isExistInRegistry());

        if (options != null) {
          skipPinballStartupTest.setSelected(options.isSkipPinballStartupTest());
          useSound.setSelected(options.isUseSound());
          useSamples.setSelected(options.isUseSamples());
          compactDisplay.setSelected(options.isCompactDisplay());
          doubleDisplaySize.setSelected(options.isDoubleDisplaySize());
          ignoreRomCrcError.setSelected(options.isIgnoreRomCrcError());
          cabinetMode.setSelected(options.isCabinetMode());
          showDmd.setSelected(options.isShowDmd());
          useExternalDmd.setSelected(options.isUseExternalDmd());
          colorizeDmd.setSelected(options.isColorizeDmd());
          soundModeCombo.setValue(SOUND_MODES.get(options.getSoundMode()));
          forceStereo.setSelected(options.isForceStereo());
          volumeSpinner.getValueFactory().setValue(options.getVolume());

          if (game.getValidationState() != null) {
            ValidationState validationState = game.getValidationState();
            if (validationState.getCode() == GameValidationCode.CODE_ALT_COLOR_COLORIZE_DMD_ENABLED ||
                validationState.getCode() == GameValidationCode.CODE_FORCE_STEREO ||
                validationState.getCode() == GameValidationCode.CODE_ALT_SOUND_NOT_ENABLED ||
                validationState.getCode() == GameValidationCode.CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED) {
              LocalizedValidation validationResult = GameValidationTexts.getValidationResult(game, validationState);

              this.errorBox.setVisible(true);
              this.errorTitle.setText(validationResult.getLabel());
              this.errorText.setText(validationResult.getText());
            }
          }
        }
      }
      else {
        applyDefaultsBtn.setDisable(true);
      }
    }
  }

  private void setInputDisabled(boolean b) {
    skipPinballStartupTest.setDisable(b);
    useSound.setDisable(b);
    useSamples.setDisable(b);
    compactDisplay.setDisable(b);
    doubleDisplaySize.setDisable(b);
    ignoreRomCrcError.setDisable(b);
    cabinetMode.setDisable(b);
    showDmd.setDisable(b);
    useExternalDmd.setDisable(b);
    colorizeDmd.setDisable(b);
    soundModeCombo.setDisable(b);
    forceStereo.setDisable(b);
    volumeSpinner.setDisable(b);

    applyDefaultsBtn.setText(b ? Messages.get("dialog.override_defaults") : Messages.get("tables.pinvol_settings.apply_defaults"));

    Tooltip tooltip = new Tooltip(b ? Messages.get("dialog.mame_defaults_hint_use") : Messages.get("dialog.mame_defaults_hint_delete"));
    applyDefaultsBtn.setTooltip(tooltip);
  }

  private void saveOptions() {
    if (saveDisabled) {
      return;
    }

    VPinMameOptions options = new VPinMameOptions();
    options.setRom(game.get().getRom());

    options.setIgnoreRomCrcError(ignoreRomCrcError.isSelected());
    options.setSkipPinballStartupTest(skipPinballStartupTest.isSelected());
    options.setUseSamples(useSamples.isSelected());
    options.setUseSound(useSound.isSelected());
    options.setCompactDisplay(compactDisplay.isSelected());
    options.setDoubleDisplaySize(doubleDisplaySize.isSelected());
    options.setShowDmd(showDmd.isSelected());
    options.setUseExternalDmd(useExternalDmd.isSelected());
    options.setCabinetMode(cabinetMode.isSelected());
    options.setColorizeDmd(colorizeDmd.isSelected());
    options.setSoundMode(soundModeCombo.getValue().getId());
    options.setForceStereo(forceStereo.isSelected());
    options.setVolume(volumeSpinner.getValue());

    try {
      client.getMameService().saveOptions(options);
      EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
    }
    catch (Exception e) {
      LOG.error("Failed to save mame settings: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_mame_settings", e.getMessage()));
    }
  }

  public void setSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;
  }

  public static class SoundMode {
    private int id;
    private String label;

    public SoundMode(int id, String label) {
      this.id = id;
      this.label = label;
    }

    public int getId() {
      return id;
    }

    public String getLabel() {
      return label;
    }

    @Override
    public String toString() {
      return label;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) return true;
      if (o == null || getClass() != o.getClass()) return false;
      SoundMode soundMode = (SoundMode) o;
      return id == soundMode.id;
    }

    @Override
    public int hashCode() {
      return Objects.hashCode(id);
    }
  }
}