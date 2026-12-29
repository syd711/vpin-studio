package de.mephisto.vpin.ui;

import de.mephisto.vpin.ui.support.BugReportDialog;
import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.*;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.dof.DOFSettings;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.hooks.HookCommand;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.vr.VRProfile;
import de.mephisto.vpin.restclient.representations.PreferenceEntryRepresentation;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.ui.dropins.DropInManager;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.jobs.JobPoller;
import de.mephisto.vpin.ui.launcher.HostIdentity;
import de.mephisto.vpin.ui.monitor.CabMonitorController;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import de.mephisto.vpin.ui.tables.ClearCacheProgressModel;
import de.mephisto.vpin.ui.tables.TableOverviewController;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FrontendUtil;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class ToolbarController implements Initializable, StudioEventListener, PreferenceChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(ToolbarController.class);
  private final Debouncer debouncer = new Debouncer();

  public static final int DEBOUNCE_MS = 200;

  private boolean monitorOpen = false;

  @FXML
  private HBox toolbarHBox;

  @FXML
  private Button updateBtn;

  @FXML
  private Button frontendMenuBtn;

  @FXML
  private Button monitorBtn;

  @FXML
  private MenuButton jobBtn;

  @FXML
  private MenuButton dropInsBtn;

  @FXML
  private MenuItem dofSyncEntry;

  @FXML
  private MenuItem muteSystemEntry;

  @FXML
  private MenuItem frontendMenuItem;

  @FXML
  private MenuItem shutdownMenuItem;

  @FXML
  private MenuItem pinVolStartItem;

  @FXML
  private MenuItem pinVolStopItem;

  @FXML
  private ToggleButton maintenanceBtn;

  @FXML
  private Label breadcrumb;

  @FXML
  private ToggleButton vrModeButton;

  @FXML
  private MenuButton vrProfileBtn;

  @FXML
  private SplitMenuButton preferencesBtn;

  @FXML
  private MenuItem disconnectMenuItem;

  @FXML
  private ProgressIndicator jobProgress;

  public static String newVersion;
  public boolean muted = false;

  public static ToolbarController INSTANCE;
  private Stage monitorStage;
  private TableOverviewController tableOverviewController;

  // Add a public no-args constructor
  public ToolbarController() {
  }

  @FXML
  private void onPinvolStart() {
    client.getPinVolService().restart();
    JFXFuture.supplyAsync(() -> {
      try {
        Thread.sleep(2000);
      }
      catch (InterruptedException e) {
        //ignore
      }
      return true;
    }).thenAcceptLater((b) -> {
      preferencesChanged(PreferenceNames.PINVOL_AUTOSTART_ENABLED, null);
    });
  }

  @FXML
  private void onVrToggle() {
    boolean b;
    try {
      b = client.getVRService().toggleVR();
    }
    catch (Exception e) {
      LOG.error("Failed to switch the VR mode: {}", e.getMessage(), e);
      vrModeButton.setSelected(!vrModeButton.isSelected());
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
      return;
    }
    //the server decides, e.g. the VR mode may have been toggled on the cabinet in the meantime
    vrModeButton.setSelected(b);
    refreshVrState();
    EventManager.getInstance().notifyVRModeEnabled(b);
  }

  private void refreshVrState() {
    FontIcon fontIcon = (FontIcon) vrModeButton.getGraphic();
    client.getPreferenceService().clearCache(PreferenceNames.VR_SETTINGS);
    VRSettings vrSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
    if (vrSettings.isVrEnabled()) {
      ThemeColors.setIconColor(fontIcon, ThemeColors.SUCCESS_DARKER);
    }
    else {
      ThemeColors.setIconColor(fontIcon, ThemeColors.ICON_DISABLED);
    }
    refreshVrProfiles(vrSettings);
  }

  /**
   * Only shown if there are more profiles than the default one.
   */
  private void refreshVrProfiles(VRSettings vrSettings) {
    vrProfileBtn.setVisible(vrSettings.isEnabled() && !vrSettings.getProfiles().isEmpty());
    String activeName = vrSettings.getActiveProfileName();
    vrProfileBtn.setText(activeName != null ? activeName : Messages.get("pref.vr.profile_default"));

    List<VRProfile> profiles = new ArrayList<>(List.of(new VRProfile(VRProfile.DEFAULT_ID, Messages.get("pref.vr.profile_default"))));
    profiles.addAll(vrSettings.getProfiles());
    List<MenuItem> items = new ArrayList<>();
    for (VRProfile profile : profiles) {
      CheckMenuItem item = new CheckMenuItem(profile.getName());
      item.setMnemonicParsing(false);
      item.setSelected(profile.getId().equals(vrSettings.getActiveProfileId()));
      item.setOnAction(e -> onVrProfile(profile));
      items.add(item);
    }
    vrProfileBtn.getItems().setAll(items);
  }

  private void onVrProfile(VRProfile profile) {
    try {
      client.getVRService().activateProfile(profile.getId());
    }
    catch (Exception e) {
      LOG.error("Failed to switch the VR profile: {}", e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
    }
    refreshVrState();
    //the VR .ini files of the tables depend on the profile
    EventManager.getInstance().notifyTablesChanged();
  }

  @FXML
  private void onPinvolStop() {
    client.getPinVolService().kill();
    preferencesChanged(PreferenceNames.PINVOL_AUTOSTART_ENABLED, null);
  }

  @FXML
  private void onMaintenance() {
    boolean maintenanceMode = EventManager.getInstance().isMaintenanceMode();
    if (!maintenanceMode) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.maintenance_mode"), Messages.get("dialog.switch_cabinet_to_maintenance_mode"),
          Messages.get("dialog.the_maintenance_mode_will_be_automatically_turned"), Messages.get("dialog.enable_maintenance_mode"));
      if (!result.isPresent() || !result.get().equals(ButtonType.OK)) {
        return;
      }
    }
    EventManager.getInstance().notifyMaintenanceMode(!maintenanceMode);
  }

  @Override
  public void maintenanceEnabled(boolean b) {
    if (maintenanceBtn.isVisible()) {
      if (b) {
        maintenanceBtn.getStyleClass().add("sm-danger-button");
      }
      else {
        maintenanceBtn.getStyleClass().remove("sm-danger-button");
      }
    }
  }

  @FXML
  private void onUpdate() {
    Dialogs.openNextUpdateDialog(newVersion);
  }

  @FXML
  private void onShutdown() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.shutdown_remote_system"), Messages.get("dialog.shutdown_the_remote_system_and_exit_studio"), null, Messages.get("dialog.shutdown_and_exit"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      client.getSystemService().systemShutdown();
      System.exit(0);
    }
  }

  @FXML
  private void onMute() {
    client.getSystemService().mute(!muted);
    muted = !muted;
    refreshMuteState();
  }

  private void refreshMuteState() {
    if (muted) {
      muteSystemEntry.setText(Messages.get("toolbar.unmute_system"));
      muteSystemEntry.setGraphic(WidgetFactory.createIcon("mdi2v-volume-high"));
    }
    else {
      muteSystemEntry.setText(Messages.get("toolbar.mute_system"));
      muteSystemEntry.setGraphic(WidgetFactory.createIcon("mdi2v-volume-mute"));
    }
  }


  @FXML
  private void onFrontend() {
    // the restart blocks until the frontend is up again (several seconds), keep the FX thread responsive
    JFXFuture.runAsync(() -> client.getFrontendService().restartFrontend())
        .onErrorLater(e -> LOG.error("Failed to restart frontend: {}", e.getMessage(), e));
  }

  @FXML
  private void onFrontendMenu() {
    try {
      Frontend frontend = client.getFrontendService().getFrontendCached();
      File file = new File(frontend.getInstallationDirectory(), frontend.getAdminExe());
      if (!file.exists()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.did_not_find_exe"), Messages.get("msg.the_exe_file_was_not_found", file.getAbsolutePath()));
      }
      else {
        Studio.open(file);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to open admin frontend: " + e.getMessage(), e);
    }
  }

  @FXML
  private void onDisconnect() {
    doDisconnect();
    Studio.loadLauncher(Studio.createLauncherStage());
  }

  @FXML
  private void onSettings(ActionEvent event) {
    PreferencesController.open();
  }


  @FXML
  private void toggleMonitor() {
    if (!monitorOpen) {
      LocalUISettings.setModal(CabMonitorController.MODAL_STATE_ID, false);
      monitorStage = Dialogs.createStudioDialogStage(CabMonitorController.class, "dialog-cab-monitor.fxml", Messages.get("dialog.cabinet_monitor"), CabMonitorController.MODAL_STATE_ID);
      CabMonitorController controller = (CabMonitorController) monitorStage.getUserData();
      controller.setData(monitorStage);
      FXResizeHelper.install(monitorStage, 30, 6);
      monitorStage.setMinWidth(600);
      monitorStage.setMinHeight(500);

      monitorOpen = true;
      monitorBtn.getStyleClass().add("toggle-button-selected");
      monitorStage.show();
    }
    else {
      monitorStage.close();
    }
  }

  public void onMonitorClose() {
    monitorOpen = false;
    monitorBtn.getStyleClass().remove("toggle-button-selected");
  }

  @FXML
  private void onBugReport() {
    BugReportDialog.open();
  }

  @FXML
  private void onClearCache() {
    ProgressDialog.createProgressDialog(ClearCacheProgressModel.getFullClearCacheModel());
  }

  @FXML
  private void onDOFSyn() {
    Studio.client.getDofService().sync(false);
    JobPoller.getInstance().setPolling();
  }

  private void runUpdateCheck() {
    try {
      newVersion = null;
      updateBtn.setVisible(false);
      new Thread(() -> {

        String latestVersion = Updater.checkForUpdate();

        String serverVersion = client.getSystemService().getVersion();
        String clientVersion = Studio.getVersion();

        boolean updateServer = Updater.isLargerVersionThan(latestVersion, serverVersion);
        boolean updateClient = Updater.isLargerVersionThan(latestVersion, clientVersion);

        if (updateClient) {
          Platform.runLater(() -> {
            newVersion = latestVersion;
            updateBtn.setText(Messages.get("toolbar.version_available", newVersion));
            updateBtn.setVisible(true);
          });
        }
        else if (updateServer) {
          Platform.runLater(() -> {
            newVersion = latestVersion;
            updateBtn.setText(Messages.get("toolbar.version_available", newVersion));
            updateBtn.setVisible(updateServer);
          });
        }
      }).start();
    }
    catch (Exception e) {
      LOG.error("Failed to run update check: " + e.getMessage(), e);
    }
  }

  private static void doDisconnect() {
    try {
      client.getSystemService().setMaintenanceMode(false);
    }
    catch (Exception e) {
      LOG.error("Exception ignored, Cannot set maintenance mode, system may be done", e);
    }
    Studio.stage.close();
    NavigationController.refreshControllerCache();
    NavigationController.refreshViewCache();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    LOG.info("Initializing ToolbarController..."); // ADDED LOG
    INSTANCE = this;

    monitorBtn.managedProperty().bindBidirectional(monitorBtn.visibleProperty());
    maintenanceBtn.managedProperty().bindBidirectional(maintenanceBtn.visibleProperty());
    updateBtn.managedProperty().bindBidirectional(updateBtn.visibleProperty());
    frontendMenuBtn.managedProperty().bindBidirectional(frontendMenuBtn.visibleProperty());
    dropInsBtn.managedProperty().bindBidirectional(dropInsBtn.visibleProperty());
    vrModeButton.managedProperty().bindBidirectional(vrModeButton.visibleProperty());
    vrModeButton.setVisible(false);
    vrProfileBtn.managedProperty().bind(vrProfileBtn.visibleProperty());
    WidgetFactory.bindIconSizesToFontSize(toolbarHBox);

    // system mute/volume is controlled server-side via a Windows-only audio API
    muteSystemEntry.setVisible(Studio.isServerWindows());

    Frontend frontend = client.getFrontendService().getFrontendCached();

    frontendMenuBtn.setVisible(frontend.getAdminExe() != null && client.getSystemService().isLocal());
    frontendMenuItem.setVisible(frontend.getFrontendExe() != null);
    frontendMenuItem.setText(Messages.get("toolbar.restart_frontend_name", frontend.getName()));
    this.jobProgress.setDisable(true);
    this.jobProgress.setProgress(0);

    FrontendUtil.replaceName(frontendMenuBtn.getTooltip(), frontend);

    if (frontend.getIconName() != null) {
      Image image1 = new Image(Objects.requireNonNull(Studio.class.getResourceAsStream(frontend.getIconName())));
      ImageView view1 = new ImageView(image1);
      view1.setPreserveRatio(true);
      view1.setFitHeight(18);
      frontendMenuItem.setGraphic(view1);

      Image image2 = new Image(Objects.requireNonNull(Studio.class.getResourceAsStream(frontend.getIconName())));
      ImageView view2 = new ImageView(image2);
      view2.setPreserveRatio(true);
      view2.setFitHeight(18);
      frontendMenuBtn.setGraphic(view2);
    }

    if (frontend.getFrontendExe() == null) {
      preferencesBtn.getItems().remove(frontendMenuItem);
    }

    if (client.getSystemService().isLocal()) {
      preferencesBtn.getItems().remove(shutdownMenuItem);
    }

    this.monitorBtn.setVisible(Features.RECORDER && !client.getRecorderService().getRecordingScreens().isEmpty() && (!client.getSystemService().isLocal() || new File("./").getAbsolutePath().contains("workspace")));
//    this.monitorBtn.setVisible(true);
    this.maintenanceBtn.setVisible(!client.getSystemService().isLocal());

    EventManager.getInstance().addListener(this);

    JobPoller.destroy();
    JobPoller.create(this.jobBtn, this.jobProgress);

    runUpdateCheck();

    JobPoller.getInstance().setPolling();

    preferencesChanged(PreferenceType.serverSettings);


    Platform.runLater(() -> {
      DropInManager.getInstance().init(dropInsBtn);
      if (monitorBtn.isVisible() && LocalUISettings.getBoolean(CabMonitorController.OPEN_STATE)) {
        toggleMonitor();
      }
    });

    Studio.stage.widthProperty().addListener(new ChangeListener<Number>() {
      @Override
      public void changed(ObservableValue<? extends Number> observable, Number oldValue, Number newValue) {
        debouncer.debounce("breadcrumb", () -> {
          Platform.runLater(() -> {
            double maxWidth = newValue.intValue() - 900;
            breadcrumb.setMaxWidth(maxWidth);
          });
        }, DEBOUNCE_MS);
      }
    });

    client.getPreferenceService().addListener(this);


    JFXFuture.supplyAsync(() -> {
      preferencesChanged(PreferenceNames.DOF_SETTINGS, null);
      preferencesChanged(PreferenceNames.PINVOL_AUTOSTART_ENABLED, null);

      return client.getHooksService().getHookList();
    }).thenAcceptLater((hookList) -> {
      if (!hookList.getHooks().isEmpty()) {
        preferencesBtn.getItems().add(new SeparatorMenuItem());

        List<String> hooks = hookList.getHooks();
        hooks.sort(Comparator.comparingInt((String s) -> {
          java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)").matcher(s);
          return m.find() ? Integer.parseInt(m.group(1)) : Integer.MAX_VALUE;
        }).thenComparing(Comparator.naturalOrder()));
        for (String hook : hooks) {
          MenuItem item = new MenuItem(hook);
          item.setOnAction(actionEvent -> {
            HookCommand cmd = new HookCommand();
            cmd.setName(hook);
            cmd.setGameId(tableOverviewController.getSelectedModel() != null ? tableOverviewController.getSelectedModel().getGameId() : -1);
            client.getHooksService().executeHook(cmd);
          });
          item.setGraphic(WidgetFactory.createIcon("mdi2m-motion-play-outline"));
          preferencesBtn.getItems().add(item);
        }
      }
    });

    initCabSwitchMenu();

    jobBtn.setOnShowing(new EventHandler<Event>() {
      @Override
      public void handle(Event event) {
        JobPoller.getInstance().refreshJobsUI();
      }
    });

    preferencesBtn.setOnShowing(new EventHandler<Event>() {
      @Override
      public void handle(Event event) {
        try {
          muted = client.getSystemService().isMuted();
          refreshMuteState();
        }
        catch (Exception e) {
          LOG.error("Failed to refresh mute state for menu: {}", e.getMessage(), e);
        }
      }
    });

    VRSettings vrSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
    vrModeButton.setSelected(vrSettings.isVrEnabled());
    vrModeButton.setVisible(vrSettings.isEnabled());

    refreshVrState();
    LOG.info("Finished Initializing ToolbarController."); // ADDED LOG
  }

  /**
   * Adds the cabinets to switch to above "Disconnect": "This PC" if the Studio is connected to a remote cabinet
   * and a server runs on this PC, then the stored connections. Entries that point to the current cabinet,
   * or to this PC when "This PC" is shown, are skipped. Hosts are resolved in the background.
   */
  private void initCabSwitchMenu() {
    String currentHost = client.getHost();
    boolean connectedLocally = client.getSystemService().isLocal();
    JFXFuture.supplyAsync(() -> {
      // no server is installed on macOS, so "This PC" is not probed there
      boolean localServerRunning = !connectedLocally && !OSUtil.isMac()
          && new VPinStudioClient("localhost").getSystemService().getVersion() != null;
      String currentIdentity = HostIdentity.resolve(currentHost);

      List<ConnectionEntry> otherConnections = new ArrayList<>();
      for (ConnectionEntry connection : new ConnectionProperties().getConnections()) {
        String identity = HostIdentity.resolve(connection.getIp());
        if (identity.equals(currentIdentity) || (localServerRunning && HostIdentity.LOCAL.equals(identity))) {
          continue;
        }
        otherConnections.add(connection);
      }
      return new CabSwitchTargets(localServerRunning, otherConnections);
    }).thenAcceptLater(targets -> {
      List<MenuItem> newItems = new ArrayList<>();
      if (targets.localServerRunning()) {
        String name = Messages.get("launcher.launcher.this_pc");
        MenuItem item = new MenuItem(name);
        item.setGraphic(WidgetFactory.createIcon("mdi2m-monitor"));
        item.setOnAction(event -> onCabSwitch(name, "localhost"));
        newItems.add(item);
      }
      for (ConnectionEntry connection : targets.connections()) {
        MenuItem item = new MenuItem(connection.getName() + " (" + connection.getIp() + ")");
        item.setUserData(connection);
        item.setGraphic(WidgetFactory.createIcon("mdi2l-logout"));
        item.setOnAction(event -> onCabSwitch(connection.getName(), connection.getIp()));
        newItems.add(item);
      }
      if (!newItems.isEmpty()) {
        newItems.add(new SeparatorMenuItem());
        int disconnectIndex = preferencesBtn.getItems().indexOf(disconnectMenuItem);
        preferencesBtn.getItems().addAll(Math.max(0, disconnectIndex), newItems);
      }
    });
  }

  private record CabSwitchTargets(boolean localServerRunning, List<ConnectionEntry> connections) {
  }

  private void onCabSwitch(String name, String host) {
    VPinStudioClient client = new VPinStudioClient(host);
    String version = client.getSystemService().getVersion();
    if (version != null) {
      doDisconnect();
      Studio.loadStudio(new Stage(), client);
    }
    else {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.connection_failed_to", name, String.valueOf(host)));
    }
  }

  public void setTableOverviewController(TableOverviewController tableOverviewController) {
    this.tableOverviewController = tableOverviewController;
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    if (key.equals(PreferenceNames.VR_SETTINGS)) {
      client.getPreferenceService().clearCache(PreferenceNames.VR_SETTINGS);
      VRSettings vrSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
      vrModeButton.setVisible(vrSettings.isEnabled());
      vrModeButton.setSelected(vrSettings.isVrEnabled());
      refreshVrState();
    }
    else if (key.equals(PreferenceNames.DOF_SETTINGS)) {
      DOFSettings settings = client.getDofService().getSettings();
      boolean valid = settings.isValidDOFFolder() && !StringUtils.isEmpty(settings.getInstallationPath()) && !StringUtils.isEmpty(settings.getApiKey());
      dofSyncEntry.setDisable(!valid);
    }
    else if (key.equals(PreferenceNames.PINVOL_AUTOSTART_ENABLED)) {
      PreferenceEntryRepresentation preference = client.getPreferenceService().getPreference(PreferenceNames.PINVOL_AUTOSTART_ENABLED);
      boolean pinVolAvailable = Studio.isServerWindows() && client.getSystemService().isLocal() && preference.getBooleanValue();
      pinVolStartItem.setVisible(pinVolAvailable);
      pinVolStopItem.setVisible(pinVolAvailable);

      boolean running = client.getPinVolService().isRunning();
      pinVolStartItem.setDisable(running);
      pinVolStopItem.setDisable(!running);
    }
  }
}