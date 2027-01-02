package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentSummary;
import de.mephisto.vpin.restclient.components.ComponentSummaryEntry;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TabDOFLinxController extends AbstractComponentTab implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(TabDOFLinxController.class);

  @FXML
  private Button configBtn;

  @FXML
  private Button iniBtn;

  @FXML
  private Button restartBtn;

  @FXML
  private Button stopBtn;

  @FXML
  private void onRestart() {
    restartBtn.setDisable(true);
    stopBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getDofLinxService().restart())
        .onErrorSupply(e -> false)
        .thenAcceptLater(started -> {
          onReload();
          // the process may not be listed yet
          stopBtn.setDisable(!started);
        });
  }

  @FXML
  private void onStop() {
    stopBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getDofLinxService().kill())
        .onErrorSupply(e -> false)
        .thenAcceptLater(stopped -> onReload());
  }

  @FXML
  private void onIni() {
    boolean running = client.getDofLinxService().isRunning();
    if (running) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.doflink_running"), Messages.get("dialog.doflinx_is_currently_running"),
          Messages.get("dialog.shutdown_doflink_and_edit_doflinx_ini_file"), Messages.get("dialog.shutdown_and_edit"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        iniBtn.setDisable(true);
        JFXFuture.supplyAsync(() -> client.getDofLinxService().kill())
            .onErrorSupply(e -> false)
            .thenAcceptLater(stopped -> {
              onReload();
              openIniEditor();
            });
      }
      return;
    }
    openIniEditor();
  }

  private void openIniEditor() {
    if (isFolderAvailable(component.getTargetFolder())) {
      try {
        boolean b = Dialogs.openTextEditor(new TextEditorFile(TextEditorFileTypes.DOFLinxINI), "DOFLinx.INI");
        if (b) {
          onReload();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to open DOFLinx.INI file: " + e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_doflinx_ini_file", e.getMessage()));
      }
      return;
    }

    WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.invalid_or_no_doflinx_installation_folder_set"));
  }

  /**
   * The folder is located on the cabinet, so remote clients have to ask the server.
   */
  private static boolean isFolderAvailable(@Nullable String installFolder) {
    if (StringUtils.isEmpty(installFolder)) {
      return false;
    }
    return client.getSystemService().isLocal() ? new File(installFolder).exists() : client.getDofLinxService().isValid();
  }

  @FXML
  private void onConfigTool() {
    String installFolder = component.getTargetFolder();
    if (!StringUtils.isEmpty(installFolder)) {
      File exe = new File(installFolder, "DOFLinxConfig.exe");
      if (exe.exists()) {
        openFile(exe);
        return;
      }
    }

    WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.invalid_or_no_doflinx_installation_folder_set"));
  }

  @Override
  protected void refreshTab(ComponentRepresentation component) {
    onReload();
  }

  @FXML
  private void onReload() {
    disableButtons();
    try {
      String installFolder = component.getTargetFolder();
      if (!StringUtils.isEmpty(installFolder)) {
        boolean available = isFolderAvailable(installFolder);
        openFolderButton.setDisable(!available);
        iniBtn.setDisable(!available);

        boolean running = client.getDofLinxService().isRunning();
        stopBtn.setDisable(!running);
        restartBtn.setDisable(!available);

        File exe = new File(installFolder, "DOFLinxConfig.exe");
        configBtn.setDisable(!exe.exists());
      }

      clearCustomValues();
      ComponentSummary freezySummary = client.getDofLinxService().getDOFLinxSummary();
      List<ComponentSummaryEntry> entries = freezySummary.getEntries();
      for (ComponentSummaryEntry entry : entries) {
        super.addCustomValue(entry);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to refresh DOFLinx: " + e.getMessage());
    }
  }

  private void disableButtons() {
    openFolderButton.setDisable(true);
    stopBtn.setDisable(true);
    restartBtn.setDisable(true);
    configBtn.setDisable(true);
    iniBtn.setDisable(true);
  }

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.doflinx;
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    // enabled by refreshTab once the component has been loaded
    disableButtons();
    super.initialize();
  }
}
