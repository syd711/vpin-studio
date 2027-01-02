package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Separator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.Arrays;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TabMameController extends AbstractComponentTab implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(TabMameController.class);

  @FXML
  private Button mameBtn;

  @FXML
  private Separator mameSeparator;

  @FXML
  private void onPrefsMame() {
    PreferencesController.open("mame");
  }

  @FXML
  private void onMameSetup() {
    if (!client.getMameService().runSetup()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_setup_exe"), Messages.get("dialog.the_exe_file_was_not_found"));
    }
  }

  @Override
  public void postProcessing(boolean simulate) {
    // the setup has to run on the cabinet
    if (!simulate && client.getSystemService().isLocal()) {
      File file = new File(component.getTargetFolder(), "Setup64.exe");
      SystemCommandExecutor executor = new SystemCommandExecutor(Arrays.asList(file.getName()));
      executor.setDir(file.getParentFile());
      executor.executeCommandAsync();
    }
  }

  @Override
  protected String getInstallWarning() {
    String warning = super.getInstallWarning();
    // the PinMAME plugin falls back to the folders of the registered VPinMAME
    return warning != null && !component.isInstalled() ? warning + "\n" + Messages.get("components.not_needed.vpinmame_warning") : warning;
  }

  @Override
  protected String getRemoteInstallHint() {
    return Messages.get("components.remote_hint.vpinmame");
  }

  @Override
  protected String getVpx109HintKey() {
    return "components.vpx109_hint.pinmame";
  }

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.vpinmame;
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    super.initialize();

    mameBtn.managedProperty().bind(mameBtn.visibleProperty());
    mameBtn.setVisible(!Features.IS_STANDALONE);
    mameSeparator.managedProperty().bind(mameSeparator.visibleProperty());
    mameSeparator.visibleProperty().bind(mameBtn.visibleProperty());
  }

  @Override
  public void refreshTab(ComponentRepresentation component) {
    openFolderButton.setDisable(!component.isInstalled());
    mameBtn.setDisable(!component.isInstalled() || !client.getSystemService().isLocal());
  }
}
