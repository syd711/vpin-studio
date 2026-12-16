package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameList;
import de.mephisto.vpin.restclient.games.GameListItem;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.FrontendUtil;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableImportController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * The last state of the "import media" checkbox, selected by default.
   */
  private static final String IMPORT_MEDIAS = "tableImportMedias";

  @FXML
  private Label descriptionLabel;

  @FXML
  private VBox importMediasBox;

  @FXML
  private CheckBox importMediasCheckBox;

  @FXML
  private Label countLabel;

  @FXML
  private Label summaryLabel;

  @FXML
  private Label tableColumnLabel;

  @FXML
  private Label sizeColumnLabel;

  @FXML
  private Region actionColumn;

  @FXML
  private CheckBox selectAllCheckbox;

  @FXML
  private VBox tableBox;

  @FXML
  private Button saveBtn;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  private final List<CheckBox> checkBoxes = new ArrayList<>();

  /** set while the select-all box is updated from the rows, so its listener does not touch the rows */
  private boolean updatingSelectAll = false;

  private Stage stage;

  @FXML
  private void onSaveClick(ActionEvent e) {
    GameList importList = new GameList();
    for (CheckBox checkBox : checkBoxes) {
      if (checkBox.isSelected()) {
        GameListItem item = (GameListItem) checkBox.getUserData();
        item.setImportMedias(item.getMediaCount() > 0 && importMediasCheckBox.isSelected());
        importList.getItems().add(item);
      }
    }

    if (importList.getItems().isEmpty()) {
      return;
    }

    Platform.runLater(() -> {
      ProgressResultModel progressDialog = ProgressDialog.createProgressDialog(Studio.stage, new TableImportProgressModel(importList));
      List<Object> results = progressDialog.getResults();

      for (Object result : results) {
        JobDescriptor jobResult = (JobDescriptor) result;
        if (jobResult.getError() != null) {
          LOG.error("Table import failed: " + jobResult.getError());
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.table_import_failed"), Messages.get("dialog.one_ore_more_imports_failed"), jobResult.getError());
          break;
        }
      }
      EventManager.getInstance().notifyJobFinished(JobType.TABLE_IMPORT, 0, false, true);
    });

    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }


  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    try {
      UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);

      Frontend frontend = client.getFrontendService().getFrontendCached();
      // should always be done
      FrontendUtil.replaceNames(descriptionLabel, frontend, frontend.getName());
      tableColumnLabel.setText(tableColumnLabel.getText().toUpperCase());
      sizeColumnLabel.setText(sizeColumnLabel.getText().toUpperCase());

      selectAllCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
        if (!updatingSelectAll) {
          for (CheckBox checkBox : checkBoxes) {
            checkBox.setSelected(newValue);
          }
        }
      });
      importMediasCheckBox.setSelected(!"false".equalsIgnoreCase(LocalUISettings.getString(IMPORT_MEDIAS)));
      importMediasCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> LocalUISettings.saveProperty(IMPORT_MEDIAS, String.valueOf(newValue)));
      refreshSelection();
      setImportMediasVisible(false);

      List<GameEmulatorRepresentation> filtered = new ArrayList<>(client.getEmulatorService().getFilteredEmulatorsWithAllVpx(uiSettings));
      filtered = filtered.stream().filter(e -> !e.isZaccariaEmulator() && !e.isFxEmulator()).collect(Collectors.toList());
      this.emulatorCombo.setItems(FXCollections.observableList(filtered));

      this.emulatorCombo.valueProperty().addListener(new ChangeListener<GameEmulatorRepresentation>() {
        @Override
        public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
          if (newValue != null) {
            refreshEmulator(newValue);
          }
          else {
            saveBtn.setDisable(true);
          }
        }
      });
    }
    catch (Exception e) {
      LOG.error("Failed to init import dialog: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_read_import_list", e.getMessage()));
    }
  }

  private void refreshEmulator(GameEmulatorRepresentation emulator) {
    saveBtn.setDisable(true);
    emulatorCombo.setDisable(true);
    selectAllCheckbox.setDisable(true);

    checkBoxes.clear();
    tableBox.getChildren().clear();
    tableBox.getChildren().add(createEmptyState("mdi2t-timer-sand", Messages.get("common.loading"), null));
    refreshSelection();

    JFXFuture.supplyAsync(() -> {
          if (client.getEmulatorService().isAllVpx(emulator)) {
            return client.getFrontendService().getImportableTablesVpx();
          }
          else {
            return client.getFrontendService().getImportableTables(emulator.getId());
          }
        })
        .onErrorSupply(e -> {
          LOG.error("Failed to init import dialog: " + e.getMessage(), e);
          Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_read_import_list", e.getMessage())));
          return new GameList();
        })
        .thenAcceptLater(importableTables -> {
          tableBox.getChildren().clear();

          boolean deletable = emulator.isVpxEmulator() || emulator.isFpEmulator();
          actionColumn.setVisible(deletable);
          actionColumn.setManaged(deletable);

          if (importableTables.getItems().isEmpty()) {
            tableBox.getChildren().add(createEmptyState("mdi2c-check-circle-outline", Messages.get("tables.table_import.nothing_to_import"),
                Messages.get("tables.table_import.no_tables_found_for_emulator", emulator.getName())));
          }
          else {
            for (GameListItem item : importableTables.getItems()) {
              tableBox.getChildren().add(createRow(emulator, item, deletable));
            }
          }

          setImportMediasVisible(importableTables.getItems().stream().anyMatch(item -> item.getMediaCount() > 0));
          selectAllCheckbox.setDisable(importableTables.getItems().isEmpty());
          emulatorCombo.setDisable(false);
          refreshSelection();
        });
  }

  /**
   * The option is only offered if at least one of the listed tables has media in its table folder.
   */
  private void setImportMediasVisible(boolean visible) {
    if (importMediasBox.isManaged() == visible) {
      return;
    }
    importMediasBox.setVisible(visible);
    importMediasBox.setManaged(visible);
    if (stage != null) {
      stage.sizeToScene();
    }
  }

  private HBox createRow(GameEmulatorRepresentation emulator, GameListItem item, boolean deletable) {
    HBox row = new HBox(10);
    row.setAlignment(Pos.CENTER_LEFT);
    row.getStyleClass().addAll("sm-row", "sm-row-clickable");
    row.setPadding(new Insets(6, 10, 6, 10));

    CheckBox checkBox = new CheckBox(item.getName());
    checkBox.getStyleClass().add("sm-text");
    checkBox.setMnemonicParsing(false);
    checkBox.setMaxWidth(Double.MAX_VALUE);
    checkBox.setUserData(item);
    checkBox.selectedProperty().addListener((observable, oldValue, newValue) -> refreshSelection());
    checkBoxes.add(checkBox);

    // tables in subfolders, e.g. the table folders of the VPX 10.8.1 / 10.9 layout, show their folder below the name
    VBox nameBox = new VBox(2, checkBox);
    nameBox.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(nameBox, Priority.ALWAYS);
    if (!StringUtils.isEmpty(item.getFolder())) {
      Label folderLabel = new Label(item.getFolder());
      folderLabel.getStyleClass().add("sm-small");
      FontIcon folderIcon = new FontIcon("mdi2f-folder-outline");
      folderIcon.setIconSize(14);
      folderIcon.getStyleClass().add("c-icon-muted");
      folderLabel.setGraphic(folderIcon);
      folderLabel.setGraphicTextGap(6);
      folderLabel.setMaxWidth(Double.MAX_VALUE);
      folderLabel.setMouseTransparent(true);
      // aligned with the text of the check box
      VBox.setMargin(folderLabel, new Insets(0, 0, 0, 26));
      nameBox.getChildren().add(folderLabel);
    }

    row.getChildren().add(nameBox);

    if (item.isPerTableLayout()) {
      Label layoutPill = new Label(Messages.get("tables.table_import.per_table_layout"));
      layoutPill.getStyleClass().addAll("sm-pill", "sm-pill-unknown");
      layoutPill.setMinWidth(Region.USE_PREF_SIZE);
      layoutPill.setTooltip(new Tooltip(Messages.get("tables.table_import.per_table_layout_tooltip")));
      row.getChildren().add(layoutPill);
    }

    if (item.getMediaCount() > 0) {
      Label mediaPill = new Label(Messages.get("tables.table_import.media_count", item.getMediaCount()));
      mediaPill.getStyleClass().addAll("sm-pill", "sm-pill-unknown");
      mediaPill.setMinWidth(Region.USE_PREF_SIZE);
      mediaPill.setTooltip(new Tooltip(Messages.get("tables.table_import.media_count_tooltip")));
      row.getChildren().add(mediaPill);
    }

    Label size = new Label(FileUtils.readableFileSize(item.getFileSize()));
    size.getStyleClass().add("sm-small");
    size.setAlignment(Pos.CENTER_RIGHT);
    size.setMinWidth(80);
    size.setPrefWidth(80);

    row.getChildren().add(size);
    // a click on the row outside of the check box toggles it too
    row.setOnMouseClicked(event -> {
      if (event.getTarget() == row || event.getTarget() == size || event.getTarget() == nameBox) {
        checkBox.setSelected(!checkBox.isSelected());
      }
    });

    if (deletable) {
      Button deleteBtn = new Button();
      deleteBtn.getStyleClass().addAll("sm-danger-button", "sm-button-icon");
      FontIcon icon = new FontIcon("mdi2d-delete-outline");
      icon.setIconSize(18);
      deleteBtn.setGraphic(icon);
      deleteBtn.setTooltip(new Tooltip(Messages.get("dialog.delete_file")));
      deleteBtn.setMinWidth(32);
      deleteBtn.setOnAction(event -> {
        Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("msg.delete_file", item.getName()));
        if (result.isPresent() && result.get().equals(ButtonType.OK)) {
          // the path relative to the games folder, the table may be located in a subfolder
          String gameFileName = !StringUtils.isEmpty(item.getGameFileName()) ? item.getGameFileName() : item.getName();
          client.getGameService().deleteGameFile(item.getEmuId(), gameFileName);
          refreshEmulator(emulator);
        }
      });
      row.getChildren().add(deleteBtn);
    }
    return row;
  }

  private HBox createEmptyState(String icon, String title, String text) {
    HBox box = new HBox();
    box.getStyleClass().add("sm-empty-state");
    box.setAlignment(Pos.TOP_LEFT);
    VBox.setMargin(box, new Insets(12));

    FontIcon fontIcon = new FontIcon(icon);
    fontIcon.setIconSize(18);
    fontIcon.getStyleClass().add("c-icon-muted");

    VBox texts = new VBox(2);
    HBox.setHgrow(texts, Priority.ALWAYS);
    Label titleLabel = new Label(title);
    titleLabel.getStyleClass().add("sm-text-bold");
    texts.getChildren().add(titleLabel);
    if (text != null) {
      Label textLabel = new Label(text);
      textLabel.getStyleClass().add("sm-hint");
      textLabel.setWrapText(true);
      texts.getChildren().add(textLabel);
    }
    box.getChildren().addAll(fontIcon, texts);
    return box;
  }

  private void refreshSelection() {
    int total = checkBoxes.size();
    long selected = checkBoxes.stream().filter(CheckBox::isSelected).count();

    countLabel.setText(total == 0 ? "" : Messages.get("tables.table_import.count", total));
    summaryLabel.setText(total == 0 ? "" : Messages.get("tables.table_import.summary", selected, total));
    saveBtn.setDisable(selected == 0);
    saveBtn.setText(selected == 0 ? Messages.get("tables.table_import.import") : Messages.get("tables.table_import.import_n", selected));

    importMediasBox.setDisable(checkBoxes.stream().noneMatch(c -> c.isSelected() && ((GameListItem) c.getUserData()).getMediaCount() > 0));

    updatingSelectAll = true;
    selectAllCheckbox.setIndeterminate(selected > 0 && selected < total);
    selectAllCheckbox.setSelected(total > 0 && selected == total);
    updatingSelectAll = false;
  }

  public void setData(Stage stage, GameEmulatorRepresentation emulatorRepresentation) {
    this.stage = stage;
    this.emulatorCombo.setValue(emulatorRepresentation);
  }


  @Override
  public void onDialogCancel() {

  }
}
