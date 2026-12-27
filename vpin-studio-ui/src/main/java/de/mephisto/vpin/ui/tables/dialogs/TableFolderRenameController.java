package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.util.FileUtils;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.stage.Stage;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.ResourceBundle;
import java.util.Set;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Asks for the new name of a table folder, the same names as in the move/copy dialog are suggested.
 */
public class TableFolderRenameController implements Initializable, DialogController {

  @FXML
  private ComboBox<String> nameCombo;

  @FXML
  private Button okBtn;

  private Stage stage;
  private String folderName;
  private String result;

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    nameCombo.getEditor().textProperty().addListener((observable, oldValue, newValue) -> {
      String name = StringUtils.trimToEmpty(newValue);
      okBtn.setDisable(name.equals(folderName) || !FileUtils.isValidFolderName(name));
    });
  }

  public void setData(@NonNull Stage stage, @NonNull GameRepresentation game, @NonNull String folderName) {
    this.stage = stage;
    this.folderName = folderName;

    Set<String> names = new LinkedHashSet<>();
    names.add(folderName);
    for (String name : new String[]{game.getGameName(), game.getGameDisplayName(), FilenameUtils.getBaseName(game.getGameFileName())}) {
      if (!StringUtils.isBlank(name)) {
        names.add(FileUtils.replaceWindowsChars(name).trim());
      }
    }
    VpsTable vpsTable = StringUtils.isEmpty(game.getExtTableId()) ? null : client.getVpsService().getTableById(game.getExtTableId());
    if (vpsTable != null) {
      names.add(FileUtils.toFolderName(vpsTable.getDisplayName()));
    }
    nameCombo.getItems().setAll(new ArrayList<>(names));
    nameCombo.setValue(folderName);
    nameCombo.getEditor().selectAll();
  }

  /**
   * @return the new folder name or null if the dialog has been cancelled
   */
  @Nullable
  public String getResult() {
    return result;
  }

  @FXML
  private void onOkClick(ActionEvent e) {
    result = nameCombo.getEditor().getText().trim();
    stage.close();
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    onDialogCancel();
    stage.close();
  }

  @Override
  public void onDialogCancel() {
    result = null;
  }
}
