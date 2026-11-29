package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetMetaData;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;

public class AssetMetadataController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private GridPane dataRoot;

  @FXML
  private Button closeBtn;

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  public void setData(AssetMetaData metaData) {
    if(metaData == null) {
      Label label = new Label(Messages.get("tables.asset_metadata.cannot_get_metadata_information"));
      label.getStyleClass().add("sm-hint");
      label.setWrapText(true);
      dataRoot.add(label, 0, 0, 2, 1);
      return;
    }

    int row = 0;
    Set<Map.Entry<String, Object>> entries = metaData.getData().entrySet();
    for (Map.Entry<String, Object> entry : entries) {
      Label key = new Label(entry.getKey());
      key.getStyleClass().add("sm-hint");

      Label value = new Label(String.valueOf(entry.getValue()));
      value.getStyleClass().add("sm-text");
      value.setWrapText(true);

      dataRoot.addRow(row++, key, value);
    }
  }
  public void initialize(URL url, ResourceBundle resourceBundle) {

  }

  @Override
  public void onDialogCancel() {

  }
}
