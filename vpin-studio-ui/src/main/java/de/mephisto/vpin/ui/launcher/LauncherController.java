package de.mephisto.vpin.ui.launcher;

import de.mephisto.vpin.commons.ServerInstallationUtil;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.fx.LoadingOverlayController;
import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.utils.*;
import de.mephisto.vpin.commons.utils.ConnectionEntry.ConnectionType;
import de.mephisto.vpin.commons.utils.network.MacAddressDetector;
import de.mephisto.vpin.commons.utils.network.WakeOnLan;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.system.SystemId;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.URL;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class LauncherController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(LauncherController.class);

  /**
   * Time budget of one connection lookup. All hosts are checked in parallel and share this deadline.
   */
  private static final long CHECK_TIMEOUT_MS = 3000;
  private static final long MAC_DETECTION_TIMEOUT_MS = 2000;
  private static final long WOL_WAKE_UP_TIMEOUT_MS = 2 * 60 * 1000;
  private static final long WOL_POLL_INTERVAL_MS = 5000;
  private static final int SERVER_INSTALL_TIMEOUT_MINUTES = 3;

  @FXML
  private Label studioLabel;

  @FXML
  private Label versionLabel;

  @FXML
  private Button connectBtn;

  @FXML
  private Button refreshBtn;

  @FXML
  private Button installBtn;

  @FXML
  private Button newConnectionBtn;

  @FXML
  private BorderPane main;

  @FXML
  private TableColumn<VPinConnection, String> avatarColumn;

  @FXML
  private TableColumn<VPinConnection, String> nameColumn;

  @FXML
  private TableColumn<VPinConnection, String> hostColumn;

  @FXML
  private TableColumn<VPinConnection, String> statusColumn;

  @FXML
  private TableColumn<VPinConnection, String> actionColumn;

  @FXML
  private TableView<VPinConnection> tableView;

  @FXML
  private Hyperlink helpBtn;

  @FXML
  private VBox installContainer;

  private ObservableList<VPinConnection> data;

  private Stage stage;
  private ConnectionProperties connectionProperties;
  private final DiscoveryListener discoveryListener = new DiscoveryListener();

  /**
   * Runs one refresh at a time; refreshes requested meanwhile are coalesced via {@link #refreshGeneration}.
   */
  private final ExecutorService refreshExecutor = Executors.newSingleThreadExecutor(daemonThreads("Launcher Refresh"));
  /**
   * Runs the (blocking) host checks, connects and WOL wake-up polls.
   */
  private final ExecutorService checkExecutor = Executors.newCachedThreadPool(daemonThreads("Launcher Connection Check"));
  private final AtomicInteger refreshGeneration = new AtomicInteger();
  private volatile boolean closed = false;

  // UI state, only accessed on the FX thread
  private boolean refreshRunning = false;
  private boolean newConnectionRunning = false;
  private boolean connecting = false;
  private boolean installing = false;

  /**
   * Result of a single host check.
   *
   * @param identity   the resolved address of the host, {@link HostIdentity#LOCAL} for this PC
   * @param connection the connection or null if no VPin Studio Server answered
   */
  private record HostCheck(String host, String identity, VPinConnection connection) {
  }

  private record RefreshResult(List<VPinConnection> connections, boolean localServerRunning) {
  }

  @FXML
  private void onHelp() {
    if (Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
      try {
        Desktop.getDesktop().browse(new URI("https://github.com/syd711/vpin-studio/wiki/Troubleshooting"));
      }
      catch (Exception ex) {
        LOG.error("Failed to open link: {}", ex.getMessage(), ex);
      }
    }
  }

  @FXML
  private void onInstall() {
    boolean dotNetInstalled = false;
    try {
      SystemInfo si = new SystemInfo();
      dotNetInstalled = si.isDotNetInstalled();
    }
    catch (Exception e) {
      LOG.error("Error checking .net framework: {}", e.getMessage(), e);
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.error_checking_net_framework", e.getMessage()));
    }

    if (!dotNetInstalled) {
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("dialog.no_net_framework_3_5_found"),
          Messages.get("dialog.the_net_framework_is_required_for_some"));
      return;
    }

    boolean install = Dialogs.openInstallerDialog();
    if (install) {
      installServer();
    }
  }

  /**
   * Looks up all connections in the background. Must be called on the FX thread.
   * Requests that arrive while a lookup is running are coalesced: only the latest result is shown.
   */
  @FXML
  private void onConnectionRefresh() {
    if (closed) {
      return;
    }
    int generation = refreshGeneration.incrementAndGet();
    refreshRunning = true;
    updateButtons();

    refreshExecutor.submit(() -> {
      if (generation != refreshGeneration.get()) {
        // a newer refresh was requested before this one started
        return;
      }
      try {
        RefreshResult result = lookupConnections();
        Platform.runLater(() -> applyRefresh(generation, result));
      }
      catch (Exception e) {
        LOG.error("Connection lookup failed: {}", e.getMessage(), e);
        Platform.runLater(() -> applyRefresh(generation, null));
      }
    });
  }

  private void applyRefresh(int generation, RefreshResult result) {
    if (closed || generation != refreshGeneration.get()) {
      // outdated, a newer refresh is queued
      return;
    }
    refreshRunning = false;

    if (result != null) {
      VPinConnection selected = tableView.getSelectionModel().getSelectedItem();
      data.setAll(result.connections());
      if (selected != null) {
        data.stream().filter(c -> c.getHost().equals(selected.getHost())).findFirst()
            .ifPresent(c -> tableView.getSelectionModel().select(c));
      }
      if (!installing) {
        installBtn.setDisable(result.localServerRunning());
      }
    }
    updateButtons();
  }

  /**
   * Checks localhost, the stored connections and the broadcasting servers in parallel.
   * Runs on the refresh thread.
   */
  private RefreshResult lookupConnections() {
    LOG.info("Refreshing connections");
    List<ConnectionEntry> entries = connectionProperties.getConnections();
    List<InetAddress> broadcasts = new ArrayList<>(discoveryListener.getBroadcasts().keySet());

    long deadline = System.currentTimeMillis() + CHECK_TIMEOUT_MS;
    Future<HostCheck> localFuture = submitCheck("localhost");
    Map<ConnectionEntry, Future<HostCheck>> savedFutures = new LinkedHashMap<>();
    for (ConnectionEntry entry : entries) {
      savedFutures.put(entry, submitCheck(entry.getIp()));
    }
    Map<String, Future<HostCheck>> broadcastFutures = new LinkedHashMap<>();
    for (InetAddress ip : broadcasts) {
      broadcastFutures.putIfAbsent(ip.getHostAddress(), submitCheck(ip.getHostAddress()));
    }

    // Stored connections: always shown, as placeholder if they are not reachable
    List<VPinConnection> savedRows = new ArrayList<>();
    Set<String> savedIdentities = new HashSet<>();
    Map<VPinConnection, Future<String>> macDetections = new LinkedHashMap<>();
    for (Map.Entry<ConnectionEntry, Future<HostCheck>> saved : savedFutures.entrySet()) {
      ConnectionEntry entry = saved.getKey();
      HostCheck check = await(saved.getValue(), entry.getIp(), deadline);
      if (HostIdentity.LOCAL.equals(check.identity()) && entry.getType() == ConnectionType.DISCOVERED) {
        // An address of this PC, stored by connecting to the own broadcast (one per network adapter).
        // Useless, as this PC is always reached via localhost.
        LOG.info("Removing discovered connection {}, it is an address of this PC.", entry.getIp());
        connectionProperties.removeConnection(entry.getIp());
        continue;
      }
      savedIdentities.add(check.identity());

      VPinConnection row = check.connection();
      if (row != null) {
        // Keep the stored MAC address and name up to date, so that WOL and the offline placeholder work
        connectionProperties.updateMacAddress(entry.getIp(), row.getMacAddress());
        connectionProperties.updateName(entry.getIp(), row.getName());
      }
      else {
        LOG.info("Connection to {} is asleep or unreachable.", entry.getIp());
        row = createOfflineConnection(entry, check.identity());
        if (StringUtils.isEmpty(row.getMacAddress())) {
          // The ARP cache may still know the host if it went to sleep recently
          String host = entry.getIp();
          macDetections.put(row, checkExecutor.submit(() -> MacAddressDetector.detect(host)));
        }
      }
      row.setConnectionId(entry.getId());
      row.setDiscovered(entry.getType() == ConnectionType.DISCOVERED);
      savedRows.add(row);
    }

    long macDeadline = System.currentTimeMillis() + MAC_DETECTION_TIMEOUT_MS;
    for (Map.Entry<VPinConnection, Future<String>> detection : macDetections.entrySet()) {
      VPinConnection row = detection.getKey();
      try {
        String macAddress = detection.getValue().get(Math.max(0, macDeadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
        if (connectionProperties.updateMacAddress(row.getHost(), macAddress)) {
          row.setMacAddress(macAddress);
        }
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      catch (Exception e) {
        detection.getValue().cancel(true);
        LOG.info("MAC address detection for {} failed: {}", row.getHost(), e.getMessage());
      }
    }

    // This PC: always first if the server is running
    HostCheck localCheck = await(localFuture, "localhost", deadline);
    boolean localServerRunning = localCheck.connection() != null;

    List<VPinConnection> result = new ArrayList<>();
    Set<String> shownIdentities = new HashSet<>(savedIdentities);
    if (localServerRunning) {
      shownIdentities.add(HostIdentity.LOCAL);
      result.add(localCheck.connection());
    }
    result.addAll(savedRows);

    // Broadcasting servers that are not shown yet (this includes the broadcast of the own server)
    for (Map.Entry<String, Future<HostCheck>> broadcast : broadcastFutures.entrySet()) {
      HostCheck check = await(broadcast.getValue(), broadcast.getKey(), deadline);
      if (check.connection() != null && shownIdentities.add(check.identity())) {
        LOG.info("Adding discovered connection: {}", check.host());
        check.connection().setDiscovered(true);
        result.add(check.connection());
      }
    }

    return new RefreshResult(result, localServerRunning);
  }

  private VPinConnection createOfflineConnection(ConnectionEntry entry, String identity) {
    VPinConnection connection = new VPinConnection();
    connection.setHost(entry.getIp());
    connection.setIdentity(identity);
    connection.setName(entry.getName());
    connection.setAvatar(new Image(Studio.class.getResourceAsStream("avatar-default.png")));
    connection.setMaybeAsleep(true);
    connection.setMacAddress(entry.getMacAddress());
    return connection;
  }

  @FXML
  private void onNewConnection() {
    String input = WidgetFactory.showInputDialog(stage, Messages.get("dialog.new_vpin_studio_connection"), Messages.get("dialog.ip_or_hostname"),
        Messages.get("dialog.enter_the_ip_address_or_the_hostname"), null, null);
    if (StringUtils.isBlank(input)) {
      return;
    }
    String host = input.trim();
    if (findSavedConnection(c -> c.getHost().equalsIgnoreCase(host)) != null) {
      WidgetFactory.showAlert(stage, Messages.get("msg.a_vpin_studio_connection_already_exists_for", host));
      return;
    }

    newConnectionRunning = true;
    updateButtons();
    checkExecutor.submit(() -> {
      HostCheck check = awaitCheck(host);
      Platform.runLater(() -> {
        newConnectionRunning = false;
        updateButtons();
        if (closed) {
          return;
        }

        VPinConnection connection = check.connection();
        if (connection == null) {
          WidgetFactory.showAlert(stage, Messages.get("msg.no_service_found_for", host),
              Messages.get("dialog.please_check_the_ip_or_hostname_and"));
          return;
        }
        if (findSavedConnection(c -> check.identity().equals(c.getIdentity())) != null) {
          // the same machine is stored under another name or address
          WidgetFactory.showAlert(stage, Messages.get("msg.a_vpin_studio_connection_already_exists_for", host));
          return;
        }

        int id = connectionProperties.upsertConnection(host, connection.getName(), connection.getMacAddress(),
            ConnectionType.CREATED);
        connection.setConnectionId(id);
        // replaces the unsaved row of this machine (localhost or discovered), if there is one
        data.removeIf(c -> c.getConnectionId() == null && check.identity().equals(c.getIdentity()));
        data.add(connection);
        tableView.getSelectionModel().select(connection);
      });
    });
  }

  private VPinConnection findSavedConnection(java.util.function.Predicate<VPinConnection> filter) {
    return data.stream().filter(c -> c.getConnectionId() != null).filter(filter).findFirst().orElse(null);
  }

  @FXML
  private void onConnect() {
    VPinConnection selectedConnection = tableView.getSelectionModel().getSelectedItem();
    if (selectedConnection == null || connecting) {
      return;
    }

    connecting = true;
    updateButtons();
    String host = selectedConnection.getHost();
    checkExecutor.submit(() -> {
      VPinStudioClient client = new VPinStudioClient(host);
      String serverVersion = client.getSystemService().getVersion();
      Platform.runLater(() -> {
        connecting = false;
        updateButtons();
        if (closed) {
          return;
        }
        if (serverVersion == null) {
          LOG.info("Connect to {} failed, no server answered.", host);
          WidgetFactory.showAlert(stage, Messages.get("msg.no_service_found_for", host),
              Messages.get("dialog.please_check_the_ip_or_hostname_and"));
          return;
        }
        connect(selectedConnection, client, serverVersion);
      });
    });
  }

  private void connect(VPinConnection selectedConnection, VPinStudioClient client, String serverVersion) {
    // If this connection was discovered add it to our properties, unless it is an address of this PC (reached via localhost)
    if (selectedConnection.getDiscovered() && !HostIdentity.LOCAL.equals(selectedConnection.getIdentity())) {
      connectionProperties.upsertConnection(
          selectedConnection.getHost(),
          selectedConnection.getName(),
          selectedConnection.getMacAddress(),
          ConnectionType.DISCOVERED);
    }

    String clientVersion = Studio.getVersion();
    if (!serverVersion.equals(clientVersion)) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.incompatible_version"),
          Messages.get("msg.the_vpin_server_you_are_connecting_to", String.valueOf(serverVersion)), Messages.get("dialog.please_update_client"),
          Messages.get("dialog.install_update_button"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        // Launch update of the remote client
        Dialogs.openUpdateDialog(client);
      }
      return;
    }

    stage.close();
    Studio.loadStudio(WidgetFactory.createStage(), client);
  }

  /**
   * @return true if the magic packet was sent
   */
  private boolean sendWakeOnLan(VPinConnection connection) {
    Integer connectionId = connection.getConnectionId();
    if (connectionId == null) {
      return false;
    }
    ConnectionEntry connectionEntry = connectionProperties.getConnection(connectionId);
    if (connectionEntry == null || StringUtils.isEmpty(connectionEntry.getMacAddress())) {
      return false;
    }

    try {
      LOG.info("Sending WOL packet to {} ({}), port {}", connectionEntry.getIp(), connectionEntry.getMacAddress(),
          connectionEntry.getMagicPacketPort());
      WakeOnLan.sendMagicPacket(connectionEntry.getIp(), connectionEntry.getMacAddress(), connectionEntry.getMagicPacketPort());
      return true;
    }
    catch (Exception e) {
      LOG.error("WakeOnLan failed: {}", e.getMessage(), e);
      WidgetFactory.showAlert(stage, Messages.get("dialog.wakeonlan_failed"), Messages.get("msg.error", e.getMessage()));
    }
    return false;
  }

  /**
   * Polls the woken host until its server answers, then refreshes the connections.
   */
  private void waitForWakeUp(String host) {
    checkExecutor.submit(() -> {
      long deadline = System.currentTimeMillis() + WOL_WAKE_UP_TIMEOUT_MS;
      while (!closed && System.currentTimeMillis() < deadline) {
        try {
          Thread.sleep(WOL_POLL_INTERVAL_MS);
        }
        catch (InterruptedException e) {
          return;
        }
        if (awaitCheck(host).connection() != null) {
          LOG.info("{} woke up", host);
          Platform.runLater(this::onConnectionRefresh);
          return;
        }
      }
      LOG.info("{} did not answer within {} seconds after WOL", host, WOL_WAKE_UP_TIMEOUT_MS / 1000);
    });
  }

  public void setStage(Stage stage) {
    this.stage = stage;
    this.onConnectionRefresh();

    // Start listening when the window opens
    discoveryListener.startBroadcastListener();

    // Stop the listener and pending lookups when the window is closed
    stage.setOnHidden(event -> shutdown());
    stage.setOnCloseRequest(event -> shutdown());
  }

  private void shutdown() {
    if (closed) {
      return;
    }
    closed = true;
    discoveryListener.stopBroadcastListener();
    refreshExecutor.shutdownNow();
    checkExecutor.shutdownNow();
  }

  private void installServer() {
    try {
      ServerInstallationUtil.createRunScripts();
      Updater.restartServer();
      installing = true;
      main.getTop().setVisible(false);
      main.getBottom().setVisible(false);
      installBtn.setDisable(true);

      FXMLLoader loader = new FXMLLoader(LoadingOverlayController.class.getResource("loading-overlay.fxml"));
      loader.setResources(Messages.getBundle());
      BorderPane loadingOverlay = loader.load();
      LoadingOverlayController ctrl = loader.getController();
      ctrl.setLoadingMessage(Messages.get("launcher.launcher.installing_server_waiting_for_initial_connect"));

      Node launcherContent = main.getCenter();
      main.setCenter(loadingOverlay);

      Thread waitThread = new Thread(() -> {
        long deadline = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(SERVER_INSTALL_TIMEOUT_MINUTES);
        String version;
        while ((version = client.getSystemService().getVersion()) == null) {
          if (closed) {
            return;
          }
          if (System.currentTimeMillis() > deadline) {
            LOG.error("Server did not start within {} minutes after the installation.", SERVER_INSTALL_TIMEOUT_MINUTES);
            Platform.runLater(() -> onServerStartTimeout(launcherContent));
            return;
          }
          try {
            LOG.info("Waiting for server...");
            Thread.sleep(2000);
          }
          catch (InterruptedException e) {
            LOG.error("server wait error");
            return;
          }
        }

        LOG.info("Found server startup, running on version {}, starting table scan.", version);
        Platform.runLater(() -> {
          try {
            Platform.setImplicitExit(false);
            stage.close();
            ProgressDialog.createProgressDialog(new ServiceInstallationProgressModel(Studio.client));
            Studio.loadStudio(WidgetFactory.createStage(), client);
          }
          catch (Exception e) {
            LOG.error("Failed to launch Studio after server installation: {}", e.getMessage(), e);
          }
        });
      }, "Server Installation Wait");
      waitThread.setDaemon(true);
      waitThread.start();
    }
    catch (Exception e) {
      LOG.error("Server installation failed: {}", e.getMessage(), e);
      WidgetFactory.showAlert(stage, Messages.get("dialog.server_installation_failed"), Messages.get("msg.error", e.getMessage()));
    }
  }

  private void onServerStartTimeout(Node launcherContent) {
    if (closed) {
      return;
    }
    installing = false;
    main.setCenter(launcherContent);
    main.getTop().setVisible(true);
    main.getBottom().setVisible(true);
    installBtn.setDisable(false);
    WidgetFactory.showAlert(stage, Messages.get("dialog.server_installation_failed"),
        Messages.get("launcher.launcher.server_start_timeout", SERVER_INSTALL_TIMEOUT_MINUTES));
    onConnectionRefresh();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    Label placeholder = new Label(Messages.get("launcher.launcher.no_connections_found"));
    placeholder.getStyleClass().add("sm-hint");
    placeholder.setWrapText(true);
    placeholder.setTextAlignment(TextAlignment.CENTER);
    tableView.setPlaceholder(placeholder);

    boolean serverExeExists = ServerInstallationUtil.SERVER_EXE.exists();
    this.installContainer.setVisible(serverExeExists);
    this.installContainer.setManaged(serverExeExists);
    // enabled by the first refresh if no local server is running
    this.installBtn.setDisable(true);

    connectBtn.setDisable(true);
    tableView.getSelectionModel().selectedItemProperty()
        .addListener((observable, oldValue, newValue) -> updateButtons());

    Font font = Font.font("Impact", FontPosture.findByName("regular"), 28);
    studioLabel.setFont(font);
    versionLabel.setText(Studio.getVersion());

    List<VPinConnection> connections = new ArrayList<>();
    data = FXCollections.observableList(connections);
    tableView.setItems(data);

    nameColumn.setCellValueFactory(cellData -> {
      VPinConnection value = cellData.getValue();
      return new SimpleObjectProperty(value.getName());
    });

    hostColumn.setCellValueFactory(cellData -> {
      VPinConnection value = cellData.getValue();
      return new SimpleObjectProperty(value.getHost());
    });

    avatarColumn.setCellValueFactory(cellData -> {
      VPinConnection value = cellData.getValue();
      ImageView view = new ImageView(value.getAvatar());
      view.setPreserveRatio(true);
      view.setFitWidth(40);
      view.setFitHeight(40);
      CommonImageUtil.setClippedImage(view, (int) (value.getAvatar().getWidth() / 2));
      return new SimpleObjectProperty(view);
    });

    statusColumn.setCellFactory(col -> new TableCell<>() {
      @Override
      protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty);
        setText(null);

        if (empty || getTableRow() == null || getTableRow().getItem() == null) {
          setGraphic(null);
          return;
        }

        VPinConnection connection = getTableRow().getItem();

        HBox statusBox = new HBox();
        statusBox.setSpacing(8);
        statusBox.setAlignment(Pos.CENTER_LEFT);

        Label statusPill = new Label(Messages.get(connection.isMaybeAsleep() ? "launcher.launcher.offline" : "launcher.launcher.online"));
        statusPill.getStyleClass().addAll("sm-pill", connection.isMaybeAsleep() ? "sm-pill-unknown" : "sm-pill-ok");
        statusBox.getChildren().add(statusPill);

        // Add discovered icon (if discovered)
        if (connection.getDiscovered()) {
          FontIcon discoveredIcon = new FontIcon("mdi2a-antenna");
          discoveredIcon.setIconSize(16);
          discoveredIcon.getStyleClass().add("c-icon-muted");
          Tooltip discoveredTooltip = new Tooltip(Messages.get("dialog.connection_discovered_on_local_network"));
          Tooltip.install(discoveredIcon, discoveredTooltip); // Attach tooltip to the icon
          statusBox.getChildren().add(discoveredIcon);
        }

        // Add WOL button (if asleep) and we have a MAC Address
        if (connection.isMaybeAsleep() && StringUtils.isNotEmpty(connection.getMacAddress())) {
          Button wolButton = new Button();
          FontIcon wolIcon = new FontIcon("mdi2w-wifi-arrow-right");
          wolIcon.setIconSize(16);
          wolIcon.getStyleClass().add("c-icon-white");
          wolButton.setGraphic(wolIcon);
          wolButton.getStyleClass().addAll("sm-button", "sm-button-small");
          Tooltip wolTooltip = new Tooltip(Messages.get("dialog.send_wol_signal_hint"));
          Tooltip.install(wolButton, wolTooltip); // Attach tooltip to the button

          wolButton.setOnAction(event -> {
            Optional<ButtonType> result = WidgetFactory.showConfirmation(stage,
                Messages.get("msg.send_wol_packet_to", String.valueOf(connection.getHost())));
            if (result.isPresent() && result.get().equals(ButtonType.OK) && sendWakeOnLan(connection)) {
              waitForWakeUp(connection.getHost());
            }
          });
          statusBox.getChildren().add(wolButton);
        }

        setGraphic(statusBox);
      }
    });

    actionColumn.setCellFactory(col -> new TableCell<>() {
      @Override
      protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty);
        setText(null);
        // cells are reused, never keep the button of another connection
        setGraphic(null);

        if (empty || getTableRow() == null || getTableRow().getItem() == null) {
          return;
        }

        VPinConnection connection = getTableRow().getItem();
        if (connection.getConnectionId() == null) {
          return;
        }

        HBox actionBox = new HBox();
        actionBox.setAlignment(Pos.CENTER);

        FontIcon deleteIcon = new FontIcon("mdi2d-delete-outline");
        deleteIcon.setIconSize(16);

        Button deleteButton = new Button();
        deleteButton.setGraphic(deleteIcon);
        deleteButton.getStyleClass().addAll("sm-danger-button", "sm-button-icon");
        deleteButton.setOnAction(event -> {
          Optional<ButtonType> result = WidgetFactory.showConfirmation(stage,
              Messages.get("msg.delete_connection_to", String.valueOf(connection.getHost())));
          if (result.isPresent() && result.get().equals(ButtonType.OK)) {
            connectionProperties.removeConnection(connection.getHost());
            onConnectionRefresh();
          }
        });

        // Add tooltip to the delete button
        Tooltip deleteTooltip = new Tooltip(Messages.get("dialog.permanently_delete_this_connection"));
        Tooltip.install(deleteButton, deleteTooltip);

        actionBox.getChildren().add(deleteButton);
        setGraphic(actionBox);
      }
    });

    tableView.setRowFactory(tv -> {
      TableRow<VPinConnection> row = new TableRow<>();
      row.setOnMouseClicked(event -> {
        if (event.getClickCount() == 2 && (!row.isEmpty())) {
          onConnect();
        }
      });
      return row;
    });

    // Initialize our connection properties object.
    connectionProperties = new ConnectionProperties();

    // Initialize our Discovery Broadcaster. It notifies from its own threads, the refresh must run on the FX thread.
    discoveryListener.setBroadcastDataChangeListener(() -> Platform.runLater(this::onConnectionRefresh));
  }

  private void updateButtons() {
    boolean busy = refreshRunning || newConnectionRunning || connecting;
    refreshBtn.setDisable(busy);
    newConnectionBtn.setDisable(busy);
    connectBtn.setDisable(connecting || tableView.getSelectionModel().getSelectedItem() == null);
    if (stage != null && stage.getScene() != null) {
      stage.getScene().setCursor(busy ? Cursor.WAIT : Cursor.DEFAULT);
    }
  }

  //------------------------------------ host checks -------------------------------------------------------------------

  private Future<HostCheck> submitCheck(String host) {
    return checkExecutor.submit(() -> checkHost(host));
  }

  /**
   * Checks a single host within {@link #CHECK_TIMEOUT_MS}. Blocks the calling thread, never call it on the FX thread.
   */
  private HostCheck awaitCheck(String host) {
    return await(submitCheck(host), host, System.currentTimeMillis() + CHECK_TIMEOUT_MS);
  }

  private static HostCheck await(Future<HostCheck> future, String host, long deadline) {
    try {
      return future.get(Math.max(0, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
    }
    catch (TimeoutException e) {
      future.cancel(true);
      LOG.info("Connection to {} took too long to answer", host);
    }
    catch (ExecutionException e) {
      Throwable cause = e.getCause() != null ? e.getCause() : e;
      LOG.info("Connection check for {} failed: {}", host, cause.getMessage(), cause);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (CancellationException e) {
      // launcher closed
    }
    return new HostCheck(host, HostIdentity.fallback(host), null);
  }

  private static HostCheck checkHost(String host) {
    String identity = HostIdentity.resolve(host);
    VPinStudioClient client = new VPinStudioClient(host);
    SystemId id = client.getSystemService().getSystemId();
    if (id == null || id.getVersion() == null) {
      LOG.info("No VPin Studio Server answered on {}", host);
      return new HostCheck(host, identity, null);
    }

    VPinConnection connection = new VPinConnection();
    connection.setName(id.getSystemName());
    connection.setHost(host);
    connection.setIdentity(identity);
    if (!HostIdentity.LOCAL.equals(identity)) {
      // Reported by servers since 6.0.5, otherwise the ARP cache knows the host as it has just been contacted
      connection.setMacAddress(!StringUtils.isEmpty(id.getMacAddress()) ? id.getMacAddress() : MacAddressDetector.detect(host));
    }

    InputStream av = client.getAssetService().getAvatar(false);
    if (av == null) {
      av = ServerFX.class.getResourceAsStream("avatar-default.png");
    }
    connection.setAvatar(new Image(av));

    LOG.info("Connection to {} can be established", host);
    return new HostCheck(host, identity, connection);
  }

  private static ThreadFactory daemonThreads(String name) {
    AtomicInteger counter = new AtomicInteger();
    return runnable -> {
      Thread thread = new Thread(runnable, name + " " + counter.incrementAndGet());
      thread.setDaemon(true);
      return thread;
    };
  }
}
