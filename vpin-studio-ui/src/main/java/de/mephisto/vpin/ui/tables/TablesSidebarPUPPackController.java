package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.ScreenMode;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.puppacks.PupPackLocation;
import de.mephisto.vpin.restclient.puppacks.PupPackRepresentation;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.validation.GameValidationTexts;
import de.mephisto.vpin.ui.util.*;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarPUPPackController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private Optional<GameRepresentation> game = Optional.empty();

  private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @FXML
  private Button uploadBtn;

  @FXML
  private Button reloadBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button openBtn;

  @FXML
  private Button optionEditBtn;

  @FXML
  private Label lastModifiedLabel;

  @FXML
  private Label bundleSizeLabel;

  @FXML
  private VBox emptyDataBox;

  @FXML
  private ScrollPane dataScrollPane;

  @FXML
  private VBox dataBox;

  @FXML
  private CheckBox scriptOnlyCheckbox;

  @FXML
  private ComboBox<String> optionsCombo;

  @FXML
  private ComboBox<String> txtsCombo;

  @FXML
  private CheckBox enabledCheckbox;

  @FXML
  private Label enabledHelp;

  @FXML
  private FontIcon screenBackglass;

  @FXML
  private FontIcon screenDMD;

  @FXML
  private FontIcon screenFullDMD;

  @FXML
  private FontIcon screenTopper;

  @FXML
  private Tooltip screenBackglassTooltip;

  @FXML
  private Tooltip screenDMDTooltip;

  @FXML
  private Tooltip screenFullDMDTooltip;

  @FXML
  private Tooltip screenTopperTooltip;

  @FXML
  private Button applyBtn;

  @FXML
  private VBox errorBox;

  @FXML
  private Label nameLabel;

  @FXML
  private Label errorTitle;

  @FXML
  private Label errorText;

  @FXML
  private SplitMenuButton pupPackEditorBtn;

  @FXML
  private Separator pupPackEditorSeparator;

  @FXML
  private Pane pupRoot;

  @FXML
  private VBox screensPanel;

  @FXML
  private VBox locationsPanel;

  @FXML
  private VBox locationsBox;

  private TablesSidebarController tablesSidebarController;
  private PupPackRepresentation pupPack;
  private ValidationState validationState;

  // Add a public no-args constructor
  public TablesSidebarPUPPackController() {
  }

  @FXML
  private void onDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_pup_pack_for_table", this.game.get().getGameDisplayName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      deleteBtn.setDisable(true);
      new Thread(() -> {
        client.getPupPackService().delete(this.game.get().getId());
        Platform.runLater(() -> {
          EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
        });
      }).start();
    }
  }

  @FXML
  private void onOptionApply() {
    String option = optionsCombo.getValue();
    if (!StringUtils.isEmpty(option)) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.apply", String.valueOf(option)), Messages.get("dialog.the_existing_settings_will_be_overwritten"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        JobDescriptor jobExecutionResult = null;
        try {
          jobExecutionResult = client.getPupPackService().option(game.get().getId(), option);

          if (!StringUtils.isEmpty(jobExecutionResult.getError())) {
            WidgetFactory.showOutputDialog(Studio.stage, Messages.get("dialog.option_command_result"), option, Messages.get("dialog.the_command_returned_this_output"), jobExecutionResult.getError());
          }

          client.getPupPackService().clearCache();
          EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());

        }
        catch (Exception e) {
          LOG.error("Failed to execute PUP command: " + e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.option_execution_failed"), e.getMessage());
        }
        finally {
          EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
        }
      }
    }
  }

  @FXML
  private void onPupPackEnable() {
    if (game.isPresent() && game.get().getPupPackName() != null) {
      GameRepresentation g = game.get();
      client.getPupPackService().setPupPackEnabled(g.getId(), enabledCheckbox.isSelected());
      EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
    }
  }

  @FXML
  private void onReload() {
    if (game.isPresent()) {
      this.reloadBtn.setDisable(true);
      Platform.runLater(() -> {
        ProgressDialog.createProgressDialog(new PupPackRefreshProgressModel(this.game.get()));
        Studio.client.getGameService().reload(this.game.get().getId());
        this.reloadBtn.setDisable(false);
        EventManager.getInstance().notifyTableChange(game.get().getId(), null);
      });
    }
  }

  @FXML
  private void onOpen(ActionEvent e) {
    String value = txtsCombo.getValue();
    if (!StringUtils.isEmpty(value)) {
      File file = new File(pupPack.getPath(), value);
      Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
      Dialogs.openTextEditor("puppack", stage, new TextEditorFile(file), file.getName());
    }
  }

  @FXML
  private void onOptionEdit(ActionEvent e) {
    String value = optionsCombo.getValue();
    if (!StringUtils.isEmpty(value)) {
      File file = new File(pupPack.getPath(), value + ".bat");
        if (!file.exists()) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_file"),Messages.get("dialog.are_you_on_the_server"), file.getName());
            return;
        }
      Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
      Dialogs.openTextEditor("puppack", stage, new TextEditorFile(file), file.getName());
    }
  }

  @FXML
  private void onPupPackEditor() {
    Frontend frontend = client.getFrontendService().getFrontendCached();
    File file = new File(frontend.getInstallationDirectory(), "PinUpPackEditor.exe");
    if (!file.exists()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_pinuppackeditor_exe"), Messages.get("msg.the_exe_file_was_not_found", file.getAbsolutePath()));
    }
    else {
      Studio.open(file);
    }
  }

  @FXML
  private void onPupPackScreenTweaker() {
    Frontend frontend = client.getFrontendService().getFrontendCached();
    File file = new File(frontend.getInstallationDirectory(), "PupPackScreenTweaker.exe");
    if (!file.exists()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_puppackscreentweaker_exe"), Messages.get("msg.the_exe_file_was_not_found", file.getAbsolutePath()));
    }
    else {
      SystemCommandExecutor executor = new SystemCommandExecutor(List.of(file.getName()));
      executor.setDir(file.getParentFile());
      executor.executeCommandAsync();
    }
  }

  @FXML
  private void onDismiss() {
    GameRepresentation g = game.get();
    DismissalUtil.dismissValidation(g, this.validationState);
  }

  @FXML
  private void onUpload() {
    if (game.isPresent()) {
      GameRepresentation g = game.get();
      if (StringUtils.isEmpty(g.getRom())) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("msg.no_rom_name_found_for", g.getGameDisplayName()), Messages.get("dialog.to_upload_a_pup_pack_a_rom"));
        return;
      }

      TableDialogs.openPupPackUploadDialog(g, null, null, null);
    }
  }

  /**
   * screen used by the PUP pack = green check, unused = disabled minus (the screen name stays visible)
   */
  private static void setScreenState(FontIcon icon, boolean used) {
    icon.setIconLiteral(used ? "mdi2c-check-circle-outline" : "mdi2m-minus-circle-outline");
    icon.getStyleClass().removeAll("c-icon-ok", "c-icon-disabled");
    icon.getStyleClass().add(used ? "c-icon-ok" : "c-icon-disabled");
  }

  /**
   * Shows where the PUP pack is installed, which of the folders is shown here and which one is played.
   */
  private void refreshLocations() {
    locationsBox.getChildren().clear();
    List<PupPackLocation> locations = pupPack != null && pupPack.getLocations() != null ? pupPack.getLocations() : List.of();
    locationsPanel.setVisible(!locations.isEmpty());
    if (locations.isEmpty()) {
      return;
    }

    for (PupPackLocation location : locations) {
      Label title = new Label(Messages.get(switch (location.getType()) {
        case TABLE -> "tables.tables_sidebar_pup_pack.folder_table";
        case PINUP -> "tables.tables_sidebar_pup_pack.folder_pinup";
        case PUP_FOLDER -> "tables.tables_sidebar_pup_pack.folder_pup_folder";
      }));
      title.getStyleClass().add("sm-text-bold");
      title.setMaxWidth(Double.MAX_VALUE);
      HBox.setHgrow(title, Priority.ALWAYS);

      HBox header = new HBox(6, title);
      header.setAlignment(Pos.CENTER_LEFT);
      if (location.isShown()) {
        header.getChildren().add(createPill("tables.tables_sidebar_pup_pack.shown", "sm-pill-info"));
      }
      header.getChildren().add(location.isUsed()
          ? createPill("tables.tables_sidebar_pup_pack.used", "sm-pill-ok")
          : createPill("tables.tables_sidebar_pup_pack.not_used", "sm-pill-unknown"));

      Label path = new Label(location.getPath());
      path.getStyleClass().addAll("sm-hint", "sm-mono");
      path.setWrapText(true);

      VBox row = new VBox(4, header, path);
      row.setPadding(new Insets(6, 10, 6, 10));
      locationsBox.getChildren().add(row);
    }
  }

  private static Label createPill(String key, String styleClass) {
    Label pill = new Label(Messages.get(key));
    pill.getStyleClass().addAll("sm-pill", styleClass);
    pill.setMinWidth(Region.USE_PREF_SIZE);
    return pill;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    dataScrollPane.managedProperty().bindBidirectional(dataScrollPane.visibleProperty());
    locationsPanel.managedProperty().bindBidirectional(locationsPanel.visibleProperty());
    enabledCheckbox.managedProperty().bind(enabledCheckbox.visibleProperty());
    enabledHelp.visibleProperty().bind(enabledCheckbox.visibleProperty());
    enabledHelp.managedProperty().bind(enabledCheckbox.visibleProperty());
    screensPanel.managedProperty().bindBidirectional(screensPanel.visibleProperty());
    dataBox.managedProperty().bindBidirectional(dataBox.visibleProperty());
    emptyDataBox.managedProperty().bindBidirectional(emptyDataBox.visibleProperty());
    errorBox.managedProperty().bindBidirectional(errorBox.visibleProperty());
    pupPackEditorBtn.managedProperty().bindBidirectional(pupPackEditorBtn.visibleProperty());
    pupPackEditorSeparator.visibleProperty().bind(pupPackEditorBtn.visibleProperty());
    pupPackEditorSeparator.managedProperty().bind(pupPackEditorBtn.visibleProperty());

    errorBox.setVisible(false);
    dataBox.setVisible(false);
    dataScrollPane.setVisible(false);
    emptyDataBox.setVisible(true);

    pupPackEditorBtn.setDisable(!client.getSystemService().isLocal());
    //the PinUP tools and the option to disable a pack belong to the frontends
    pupPackEditorBtn.setVisible(!Features.IS_STANDALONE);

    optionsCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      optionEditBtn.setDisable(StringUtils.isEmpty(newValue));
      applyBtn.setDisable(StringUtils.isEmpty(newValue));
    });

    txtsCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      openBtn.setDisable(StringUtils.isEmpty(newValue));
    });
  }

  public void setGame(Optional<GameRepresentation> game) {
    this.game = game;
    this.refreshView(game);
  }

  public void refreshView(Optional<GameRepresentation> g) {
    this.pupPack = null;
    this.validationState = null;
    reloadBtn.setDisable(g.isEmpty());
    enabledCheckbox.setDisable(g.isEmpty());
    scriptOnlyCheckbox.setSelected(false);
    pupPackEditorBtn.setDisable(g.isEmpty() || !client.getSystemService().isLocal());

    screensPanel.setVisible(true);

    dataBox.setVisible(false);
    dataScrollPane.setVisible(false);
    emptyDataBox.setVisible(true);
    uploadBtn.setDisable(true);
    deleteBtn.setDisable(true);
    openBtn.setDisable(true);
    optionEditBtn.setDisable(true);

    txtsCombo.getItems().clear();
    txtsCombo.setItems(FXCollections.emptyObservableList());
    txtsCombo.setDisable(true);

    bundleSizeLabel.setText("-");
    lastModifiedLabel.setText("-");
    nameLabel.setText("-");

    optionsCombo.getItems().clear();
    optionsCombo.setItems(FXCollections.emptyObservableList());
    optionsCombo.setDisable(true);
    applyBtn.setDisable(true);

    setScreenState(screenBackglass, false);
    setScreenState(screenDMD, false);
    setScreenState(screenTopper, false);
    setScreenState(screenFullDMD, false);

    screenBackglassTooltip.setText("");
    screenDMDTooltip.setText("");
    screenTopperTooltip.setText("");
    screenFullDMDTooltip.setText("");

    errorBox.setVisible(false);

    if (g.isPresent()) {
      GameRepresentation game = g.get();
      ProgressResultModel resultModel = ProgressDialog.createProgressDialog(new PupPackLoadProgressModel(game));
      pupPack = (PupPackRepresentation) resultModel.getResults().getFirst();
      boolean pupPackAvailable = pupPack != null;
      scriptOnlyCheckbox.setSelected(pupPackAvailable && pupPack.isScriptOnly());
      screensPanel.setVisible(pupPackAvailable && !pupPack.isScriptOnly());
      enabledCheckbox.setSelected(false);
      enabledCheckbox.setDisable(!pupPackAvailable || StringUtils.isEmpty(game.getRom()));

      dataBox.setVisible(pupPackAvailable);
      dataScrollPane.setVisible(pupPackAvailable);
      emptyDataBox.setVisible(!pupPackAvailable);

      uploadBtn.setDisable(StringUtils.isEmpty(game.getRom()));
      deleteBtn.setDisable(!pupPackAvailable);
      pupPackEditorBtn.setDisable(!pupPackAvailable || !client.getSystemService().isLocal());

      if (pupPackAvailable) {
        nameLabel.setText(pupPack.getName());
        refreshLocations();
        enabledCheckbox.setSelected(pupPack.isEnabled());
        //the PUP plugin of VPX cannot disable a pack, only PinUP Player
        enabledCheckbox.setVisible(pupPack.isDisableSupported());

        List<String> options = pupPack.getOptions();
        optionsCombo.setItems(FXCollections.observableList(options));
        optionsCombo.setDisable(options.isEmpty());

        List<String> txts = pupPack.getTxtFiles();
        txtsCombo.setItems(FXCollections.observableList(txts));
        txtsCombo.setDisable(txts.isEmpty());

        applyBtn.setDisable(true);
        if (!StringUtils.isEmpty(pupPack.getSelectedOption())) {
          optionsCombo.setValue(pupPack.getSelectedOption());
          applyBtn.setDisable(false);
        }

        if (!pupPack.getScreenBackglassMode().equals(ScreenMode.off)) {
          screenBackglassTooltip.setText(pupPack.getScreenBackglassMode().name());
          setScreenState(screenBackglass, true);
        }

        if (!pupPack.getScreenDMDMode().equals(ScreenMode.off)) {
          screenDMDTooltip.setText(pupPack.getScreenDMDMode().name());
          setScreenState(screenDMD, true);
        }

        if (!pupPack.getScreenFullDMDMode().equals(ScreenMode.off)) {
          screenFullDMDTooltip.setText(pupPack.getScreenFullDMDMode().name());
          setScreenState(screenFullDMD, true);
        }

        if (!pupPack.getScreenTopperMode().equals(ScreenMode.off)) {
          screenTopperTooltip.setText(pupPack.getScreenTopperMode().name());
          setScreenState(screenTopper, true);
        }

        bundleSizeLabel.setText(FileUtils.readableFileSize(pupPack.getSize()));
        lastModifiedLabel.setText(LocalDateTime.ofInstant(pupPack.getModificationDate(), ZoneOffset.UTC).format(FORMATTER));

        List<ValidationState> validationStates = pupPack.getValidationStates();
        errorBox.setVisible(!validationStates.isEmpty());
        if (!validationStates.isEmpty()) {
          validationState = validationStates.getFirst();
          LocalizedValidation validationResult = GameValidationTexts.getValidationResult(game, validationState);
          errorTitle.setText(validationResult.getLabel());
          errorText.setText(validationResult.getText());
        }
      }
    }
  }

  public void setSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;
  }
}