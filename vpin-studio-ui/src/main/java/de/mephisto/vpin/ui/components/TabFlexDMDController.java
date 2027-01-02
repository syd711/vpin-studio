package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.Studio;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TabFlexDMDController extends AbstractComponentTab implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(TabFlexDMDController.class);

  @FXML
  private Button flexDMDBtn;

  @FXML
  private void onFlexDMD() {
    if (!client.getMameService().runFlexSetup()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_flexdmd_ui"), Messages.get("dialog.the_exe_file_was_not_found"));
    }
  }

  @Override
  public void postProcessing(boolean simulate) {
    // nobody may be at the cabinet to close the window
    if (!simulate && client.getSystemService().isLocal()) {
      onFlexDMD();
    }
  }

  @Override
  protected String getRemoteInstallHint() {
    return Messages.get("components.remote_hint.flexdmd");
  }

  @Override
  protected String getVpx109HintKey() {
    return "components.vpx109_hint.flexdmd";
  }

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.flexdmd;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize();

    flexDMDBtn.managedProperty().bind(flexDMDBtn.visibleProperty());
    flexDMDBtn.setVisible(!Features.IS_STANDALONE);
  }

  @Override
  protected void refreshTab(ComponentRepresentation component) {
    openFolderButton.setDisable(!component.isInstalled());
    flexDMDBtn.setDisable(!component.isInstalled() || !client.getSystemService().isLocal());
  }
}
