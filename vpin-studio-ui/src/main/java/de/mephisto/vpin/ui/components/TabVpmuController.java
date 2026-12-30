package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;

import java.net.URL;
import java.util.ResourceBundle;

public class TabVpmuController extends AbstractComponentTab implements Initializable {

  /** the plugin is installed for each emulator there */
  @FXML
  private void onVpxPlugins() {
    NavigationController.navigateTo(NavigationItem.Updates, new NavigationOptions(ComponentType.vpinball));
  }

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.vpmu;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize();
    // the server only extracts the package, nothing has to be done on the cabinet
    componentUpdateController.setLocalInstallOnly(false);
  }

  @Override
  protected void refreshTab(ComponentRepresentation component) {
    openFolderButton.setDisable(!component.isInstalled());
  }
}
