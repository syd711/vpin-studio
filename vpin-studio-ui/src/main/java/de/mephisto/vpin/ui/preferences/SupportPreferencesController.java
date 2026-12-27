package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.runtime.RuntimeManifest;
import de.mephisto.vpin.commons.utils.runtime.RuntimeUpdater;
import de.mephisto.vpin.restclient.system.RuntimeInfo;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.support.BugReportDialog;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.stage.DirectoryChooser;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.stage;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class SupportPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(SupportPreferencesController.class);

  @FXML
  private Label serverRuntimeLabel;

  @FXML
  private Label serverRuntimeStatusLabel;

  @FXML
  private Label clientRuntimeLabel;

  @FXML
  private Label clientRuntimeStatusLabel;

  @FXML
  private Label latestRuntimeLabel;

  @FXML
  private Button serverRuntimeBtn;

  @FXML
  private Button clientRuntimeBtn;

  @FXML
  private Button runtimeCheckBtn;

  @Nullable
  private RuntimeInfo serverRuntime;

  @Nullable
  private RuntimeInfo clientRuntime;

  @FXML
  private void onBugReport() {
    BugReportDialog.open();
  }

  @FXML
  private void onZipDownload() {
    DirectoryChooser chooser = new DirectoryChooser();
    chooser.setTitle(Messages.get("dialog.select_target_folder"));
    File targetFolder = chooser.showDialog(stage);

    if (targetFolder != null && targetFolder.exists()) {
      ProgressResultModel resultModel = ProgressDialog.createProgressDialog(new LogsDownloadProgressModel(Messages.get("dialog.download_logs"), targetFolder));
      if (!resultModel.getResults().isEmpty()) {
        File target = (File) resultModel.getResults().getFirst();
        WidgetFactory.showInformation(stage, Messages.get("dialog.logs_generated"), Messages.get("msg.downloaded", target.getAbsolutePath()), Messages.get("dialog.please_attach_this_file_with_a_description"));
      }
    }
  }

  @FXML
  private void onLink(ActionEvent event) {
    Hyperlink link = (Hyperlink) event.getSource();
    String linkText = link.getText();
    Studio.browse(linkText);
  }

  @FXML
  private void onDiscordLink() {
    Studio.browse(UIDefaults.DISCORD_INVITE_LINK);
  }

  @FXML
  private void onGithubLink() {
    Studio.browse("https://github.com/syd711/vpin-studio/issues");
  }

  @FXML
  private void onRuntimeCheck() {
    refreshRuntimes(true);
  }

  @FXML
  private void onServerRuntimeUpdate() {
    if (serverRuntime != null) {
      runRuntimeUpdate(true, serverRuntime);
    }
  }

  @FXML
  private void onClientRuntimeUpdate() {
    if (clientRuntime != null) {
      runRuntimeUpdate(false, clientRuntime);
    }
  }

  private void runRuntimeUpdate(boolean server, RuntimeInfo info) {
    String target = info.getLatestDistroVersion();
    Optional<ButtonType> result = WidgetFactory.showConfirmation(stage,
        Messages.get(server ? "updater.runtime_server_confirm" : "updater.runtime_client_confirm", info.getDistroVersion(), target),
        Messages.get(server ? "updater.runtime_server_confirm_help" : "updater.runtime_client_confirm_help"));
    if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
      return;
    }

    ProgressResultModel resultModel = ProgressDialog.createProgressDialog(new RuntimeUpdateProgressModel(server, target));
    if (!resultModel.getResults().isEmpty()) {
      WidgetFactory.showAlert(stage, Messages.get("updater.runtime_failed"), String.valueOf(resultModel.getResults().getFirst()));
    }
    refreshRuntimes(false);
  }

  /**
   * The update buttons are only enabled when the runtime.json of the latest release offers a newer runtime for a
   * runtime that is managed by VPin Studio.
   */
  private void refreshRuntimes(boolean reload) {
    serverRuntimeBtn.setDisable(true);
    clientRuntimeBtn.setDisable(true);
    runtimeCheckBtn.setDisable(true);
    new Thread(() -> {
      RuntimeInfo server = null;
      try {
        server = Studio.client.getSystemService().getRuntimeInfo(reload);
      }
      catch (Exception e) {
        LOG.warn("Failed to read the server runtime: {}", e.getMessage());
      }
      RuntimeManifest manifest = RuntimeUpdater.loadLatestManifest(reload);
      RuntimeInfo client = RuntimeUpdater.getRuntimeInfo(manifest);

      RuntimeInfo finalServer = server;
      Platform.runLater(() -> {
        serverRuntime = finalServer;
        clientRuntime = client;
        showRuntime(serverRuntimeLabel, serverRuntimeStatusLabel, finalServer);
        showRuntime(clientRuntimeLabel, clientRuntimeStatusLabel, client);
        if (manifest != null) {
          latestRuntimeLabel.setText(Messages.get("pref.support.runtime_version", manifest.getDistroVersion(), manifest.getJavaVersion()));
        }
        serverRuntimeBtn.setDisable(!isUpdatable(finalServer));
        clientRuntimeBtn.setDisable(!isUpdatable(client));
        runtimeCheckBtn.setDisable(false);
      });
    }, "Runtime Check").start();
  }

  private static boolean isUpdatable(@Nullable RuntimeInfo info) {
    return info != null && info.isManaged() && (info.isUpdateAvailable() || info.isUpdateRequired());
  }

  private static void showRuntime(Label versionLabel, Label statusLabel, @Nullable RuntimeInfo info) {
    statusLabel.getStyleClass().removeAll("sm-version-ok", "sm-version-warn", "c-text-muted");
    statusLabel.setManaged(true);
    statusLabel.setVisible(true);
    if (info == null) {
      versionLabel.setText("-");
      statusLabel.setText(Messages.get("pref.support.runtime_unavailable"));
      statusLabel.getStyleClass().add("c-text-muted");
      return;
    }

    versionLabel.setText(Messages.get("pref.support.runtime_version", info.getDistroVersion() != null ? info.getDistroVersion() : "?", info.getJavaVersion()));
    versionLabel.setTooltip(new Tooltip(info.getJavaHome()));
    String status;
    if (!info.isManaged()) {
      status = Messages.get("pref.support.runtime_unmanaged_" + info.getUnmanagedReason());
      statusLabel.getStyleClass().add("c-text-muted");
    }
    else if (info.isPendingSwap()) {
      status = Messages.get("pref.support.runtime_pending", info.getLatestDistroVersion());
      statusLabel.getStyleClass().add("sm-version-warn");
    }
    else if (isUpdatable(info)) {
      status = Messages.get("pref.support.runtime_update_available", info.getLatestDistroVersion());
      statusLabel.getStyleClass().add("sm-version-warn");
    }
    else {
      status = Messages.get("pref.support.runtime_up_to_date");
      statusLabel.getStyleClass().add("sm-version-ok");
    }
    statusLabel.setText(status);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    refreshRuntimes(false);
  }
}
