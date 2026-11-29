package de.mephisto.vpin.ui.mania.dialogs;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.restclient.mania.ManiaTableSync;
import de.mephisto.vpin.restclient.mania.ManiaTableSyncResult;
import de.mephisto.vpin.restclient.util.ScoreFormatUtil;
import de.mephisto.vpin.ui.Studio;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.maniaClient;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class ManiaTableSynchronizationDialogController implements DialogController, Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(ManiaTableSynchronizationDialogController.class);

  @FXML
  private Label statsLabel;

  @FXML
  private Label tableNameLabel;

  @FXML
  private Label tableStatusLabel;

  @FXML
  private TableView<ManiaTableSynchronizationDialogController.ManiaTableSyncResultModel> tableView;

  @FXML
  private TableColumn<ManiaTableSynchronizationDialogController.ManiaTableSyncResultModel, String> nameColumn;

  @FXML
  private TableColumn<ManiaTableSynchronizationDialogController.ManiaTableSyncResultModel, String> typeColumn;

  @FXML
  private TableColumn<ManiaTableSynchronizationDialogController.ManiaTableSyncResultModel, String> accountColumn;

  @FXML
  private TableColumn<ManiaTableSynchronizationDialogController.ManiaTableSyncResultModel, String> scoreColumn;

  @FXML
  private TableColumn<ManiaTableSynchronizationDialogController.ManiaTableSyncResultModel, String> statusColumn;
  private List<Account> accounts;

  @Override
  public void onDialogCancel() {

  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    Label placeholder = new Label(Messages.get("mania.mania_table_synchronization_dialog.no_data_found"));
    placeholder.getStyleClass().add("sm-hint");
    tableView.setPlaceholder(placeholder);
    tableView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);

    statusColumn.setCellValueFactory(cellData -> {
      ManiaTableSyncResultModel value = cellData.getValue();

      FontIcon statusIcon = WidgetFactory.createCheckIcon();
      Label statusLabel = new Label();
      if (value.isDenied()) {
        statusIcon = WidgetFactory.createIcon("mdi2a-alert-circle-check-outline");
        ThemeColors.setIconColor(statusIcon, ThemeColors.WHITE);
      }
      else if (!value.isValid()) {
        statusIcon = WidgetFactory.createExclamationIcon();
      }
      else if (value.getAccount() == null) {
        statusIcon = WidgetFactory.createExclamationIcon();
        ThemeColors.setIconColor(statusIcon, ThemeColors.WHITE);
      }

      statusLabel.setGraphic(statusIcon);
      if (value.getResult() != null) {
        statusLabel.setTooltip(new Tooltip(value.getResult()));
      }

      return new SimpleObjectProperty(statusLabel);
    });

    nameColumn.setCellValueFactory(cellData -> {
      ManiaTableSyncResultModel value = cellData.getValue();
      return new SimpleObjectProperty(value.getTableName() != null ? (value.getTableName() + " / (GameID: " + value.getGameId() + ")") : "-");
    });


    typeColumn.setCellValueFactory(cellData -> {
      ManiaTableSyncResultModel value = cellData.getValue();
      return new SimpleObjectProperty(value.getTableType() != null ? value.getTableType() : "-");
    });

    accountColumn.setCellValueFactory(cellData -> {
      ManiaTableSyncResultModel value = cellData.getValue();
      return new SimpleObjectProperty(value.getAccount() != null ? value.getAccount() : "-");
    });

    scoreColumn.setCellValueFactory(cellData -> {
      ManiaTableSyncResultModel value = cellData.getValue();
      return new SimpleObjectProperty(value.getScore() != null ? value.getScore() : "-");
    });

    try {
      accounts = maniaClient.getAccountClient().getAccounts(maniaClient.getCabinetClient().getDefaultCabinetCached().getId());
    }
    catch (Exception e) {
      LOG.error("Failed to fetch accounts: {}", e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_fetch_accounts", e.getMessage()));
    }

    tableView.getSelectionModel().selectedItemProperty().addListener(new ChangeListener<ManiaTableSyncResultModel>() {
      @Override
      public void changed(ObservableValue<? extends ManiaTableSyncResultModel> observable, ManiaTableSyncResultModel oldValue, ManiaTableSyncResultModel newValue) {
        tableNameLabel.setText("-");
        tableStatusLabel.setText("-");

        if (newValue != null) {
          tableNameLabel.setText(newValue.getTableName());
          tableStatusLabel.setText(newValue.getResult());
        }
      }
    });
  }

  public void setSynchronizationResult(List<ManiaTableSyncResult> result) {
    List<ManiaTableSyncResultModel> models = new ArrayList<>();
    for (ManiaTableSyncResult maniaTableSyncResult : result) {
      List<ManiaTableSync> results = maniaTableSyncResult.getResults();
      for (ManiaTableSync maniaTableSync : results) {
        models.add(new ManiaTableSyncResultModel(maniaTableSync));
      }
    }
    tableView.setItems(FXCollections.observableList(models));
    LOG.info(models.size() + " highscore have been submitted to vpin-mania.net.");
    if (models.size() == 1) {
      statsLabel.setText(Messages.get("dialog.mania_highscore_submitted", models.size()));
    }
    else {
      statsLabel.setText(Messages.get("dialog.mania_highscores_submitted", models.size()));
    }

    if(!tableView.getItems().isEmpty()) {
      tableView.getSelectionModel().select(0);
    }
  }

  class ManiaTableSyncResultModel {

    private final ManiaTableSync result;

    public ManiaTableSyncResultModel(ManiaTableSync result) {
      this.result = result;
    }

    public int getGameId() {
      return result.getGameId();
    }

    public String getTableName() {
      if (result.getTableName() != null) {
        return result.getTableName();
      }
      return null;
    }

    public String getTableType() {
      if (result.getTableType() != null) {
        return result.getTableType();
      }
      return null;
    }

    public String getScore() {
      if (result.getTableScore() != null) {
        return ScoreFormatUtil.formatScore(result.getTableScore().getScore(), Locale.getDefault(Locale.Category.FORMAT));
      }
      return null;
    }

    public boolean isValid() {
      return result.isValid();
    }

    public boolean isDenied() {
      return result.isDenied();
    }

    public String getResult() {
      return result.getResult();
    }

    public String getAccount() {
      if (result.getTableScore() != null) {
        Optional<Account> first = accounts.stream().filter(a -> a.getId() == result.getTableScore().getAccountId()).findFirst();
        if (first.isPresent()) {
          Account account = first.get();
          return account.getDisplayName() + " [" + account.getInitials() + "]";
        }
      }
      return null;
    }
  }
}
