package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.altcolor.AltColor;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.TablesSidebarController;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableAltColorAdminController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Button restoreBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private ListView<String> backupList;

  private GameRepresentation game;

  private TablesSidebarController tablesSidebarController;

  @FXML
  private void onRestore(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();

    String selectedItem = backupList.getSelectionModel().getSelectedItem();
    if (selectedItem != null) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.restore_selected_alt_color_files_for_table", game.getGameDisplayName()), Messages.get("dialog.the_existing_alt_color_file_s_will"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        try {
          if (!client.getAltColorService().restore(game.getId(), selectedItem)) {
            WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.alt_color_backup_not_restored", selectedItem));
          }
          refresh();
          EventManager.getInstance().notifyTableChange(this.game.getId(), game.getRom());
        }
        catch (Exception ex) {
          LOG.error("Failed to restore ALT color: " + ex.getMessage(), ex);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_restore_alt_color_backup", ex.getMessage()));
        }
      }
    }
  }

  @FXML
  private void onDelete(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();

    List<String> selectedItems = backupList.getSelectionModel().getSelectedItems();
    if (!selectedItems.isEmpty()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.delete_n_backups", selectedItems.size()));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        for (String selectedItem : selectedItems) {
          client.getAltColorService().deleteBackup(game.getId(), selectedItem);
        }
        refresh();
        EventManager.getInstance().notifyTableChange(this.game.getId(), game.getRom());
      }
    }
  }

  @FXML
  private void onCancel(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    this.deleteBtn.setDisable(true);
    this.restoreBtn.setDisable(true);
    this.backupList.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

    this.backupList.getSelectionModel().selectedItemProperty().addListener((observableValue, highscoreBackup, t1) -> {
      deleteBtn.setDisable(t1 == null);
      restoreBtn.setDisable(t1 == null);
    });
  }

  @Override
  public void onDialogCancel() {
  }


  public void setGame(GameRepresentation game) {
    this.game = game;
    refresh();
  }

  private void refresh() {
    AltColor altColor = client.getAltColorService().getAltColor(this.game.getId());
    List<String> backupList = altColor.getBackedUpFiles();
    this.backupList.setItems(FXCollections.observableList(backupList));
    if (!backupList.isEmpty()) {
      this.backupList.getSelectionModel().select(0);
    }

    this.deleteBtn.setDisable(this.backupList.getSelectionModel().getSelectedItem() == null);
    this.restoreBtn.setDisable(this.backupList.getSelectionModel().getSelectedItem() == null);
  }

  public void setTableSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;
  }
}
