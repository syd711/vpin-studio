package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TabSerumController extends AbstractComponentTab implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(TabSerumController.class);

  @FXML
  private Button dmdDeviceBtn;

  @FXML
  private void onReload() {
    refreshCustomValues();
  }

  private void refreshCustomValues() {
    clearCustomValues();
  }

  @FXML
  private void onDmdDevice() {
    if (client.getSystemService().isLocal()) {
      File ini = client.getMameService().getDmdDeviceIni();
      super.editFile(ini);
    }
    else {
      try {
        boolean b = Dialogs.openTextEditor(new TextEditorFile(TextEditorFileTypes.DmdDeviceIni), "DmdDevice.ini");
        if (b) {
          client.getMameService().clearCache();
          EventManager.getInstance().notifyTablesChanged();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to open DmdDeviceIni text file: " + e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_dmddeviceini_file", e.getMessage()));
      }
    }
  }


  @Override
  protected String getVpx109HintKey() {
    return "components.vpx109_hint.serum";
  }

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.serum;
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize();

    dmdDeviceBtn.managedProperty().bind(dmdDeviceBtn.visibleProperty());
    dmdDeviceBtn.setVisible(!Features.IS_STANDALONE);

    onReload();
  }
}
