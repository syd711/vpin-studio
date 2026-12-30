package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import javafx.fxml.Initializable;

import java.net.URL;
import java.util.ResourceBundle;

public class TabRom2AltSoundController extends AbstractComponentTab implements Initializable {

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.rom2altsound;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize();
    // the server only extracts the archive, nothing has to be done on the cabinet
    componentUpdateController.setLocalInstallOnly(false);
  }

  @Override
  protected void refreshTab(ComponentRepresentation component) {
    openFolderButton.setDisable(!component.isInstalled());
  }
}
