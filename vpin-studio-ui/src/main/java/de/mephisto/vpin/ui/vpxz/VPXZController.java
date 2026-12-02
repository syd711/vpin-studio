package de.mephisto.vpin.ui.vpxz;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.vpxz.*;
import de.mephisto.vpin.restclient.vpxz.models.Table;
import de.mephisto.vpin.restclient.vpxz.models.Tables;
import de.mephisto.vpin.restclient.vpxz.models.Version;
import de.mephisto.vpin.ui.*;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.JobFinishedEvent;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import de.mephisto.vpin.ui.tables.TablesController;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingColumn;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.SystemUtil;
import de.mephisto.vpin.ui.vpxz.dialogs.VPXZInstallationProgressModel;
import javafx.scene.Node;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class VPXZController extends BaseTableController<VPXZDescriptorRepresentation, VPXZModel> implements Initializable, StudioFXController, StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZController.class);
  public static final String TAB_NAME = Messages.get("navigation.vpxz_files");

  @FXML
  private Button deleteBtn;

  @FXML
  private Button deleteDeviceBtn;

  @FXML
  private Button openFolderButton;

  @FXML
  private Button addVpxzButton;

  @FXML
  private Button downloadBtn;

  @FXML
  private Button installBtn;

  @FXML
  private Label labelCount;

  @FXML
  private Label connectionStatusLabel;

  @FXML
  private Label connectionVersionLabel;

  @FXML
  private ComboBox<VPXZSourceRepresentation> sourceCombo;

  @FXML
  TableColumn<VPXZModel, VPXZModel> nameColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> romColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> installedColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> povColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> iniColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> vbsColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> resColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> sizeColumn;

  @FXML
  private TableColumn<VPXZModel, VPXZModel> createdAtColumn;

  @FXML
  private Separator endSeparator;

  @FXML
  private ToolBar toolbar;

  private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);

  private TablesController tablesController;
  private ChangeListener<VPXZSourceRepresentation> sourceComboChangeListener;
  private List<VPXZDescriptorRepresentation> data;
  private MobileDeviceCheckRunnable mobileDeviceCheckRunnable;
  private Tables installedTables;

  // Add a public no-args constructor
  public VPXZController() {
  }

  @FXML
  public final void onFolder() {
    ObservableList<VPXZModel> selectedItems = tableView.getSelectionModel().getSelectedItems();
    if (!selectedItems.isEmpty()) {
      VPXZDescriptorRepresentation descriptor = selectedItems.getFirst().getBean();
      VPXZSourceRepresentation source = descriptor.getSource() != null ? descriptor.getSource() : sourceCombo.getValue();
      if (source != null) {
        SystemUtil.openFolder(new File(source.getLocation()));
      }
    }
  }

  @FXML
  private void onVPXZUpload() {
    boolean uploaded = VPXZDialogs.openVpxzUploadDialog();
    if (uploaded) {
      doReload(Optional.empty());
    }
  }

  @FXML
  private void onInstall() {
    VPXZModel selectedItem = tableView.getSelectionModel().getSelectedItem();
    if (selectedItem == null) {
      return;
    }

    if (this.connectionVersionLabel.getText().equalsIgnoreCase("-")) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.mobile_device_is_not_connected"));
      return;
    }

    VPXZDescriptorRepresentation descriptor = selectedItem.getBean();
    VPXZInstallationProgressModel model = new VPXZInstallationProgressModel(Messages.get("dialog.upload_and_install"), descriptor);
    ProgressDialog.createProgressDialog(model);

    VPXZInstallStatus status = model.getFinalStatus();
    if (status == null || status.getState() == VPXZInstallStatus.State.FAILED || status.getState() == VPXZInstallStatus.State.IDLE) {
      String message = status != null && status.getMessage() != null ? status.getMessage() : Messages.get("dialog.please_check_the_log_file_for_details");
      WidgetFactory.showAlert(Studio.stage, Messages.get("vpxz.vpxz.installation_failed"), message);
    }
    refreshConnection();
  }

  @FXML
  private void onConnectionSettings() {
    PreferencesController.open("vpxz");
  }

  @FXML
  private void onDownload() {
    ObservableList<VPXZModel> selectedItems = tableView.getSelectionModel().getSelectedItems();
    if (!selectedItems.isEmpty()) {
      List<VPXZDescriptorRepresentation> vpxzFiles = selectedItems.stream().map(s -> s.getBean()).collect(Collectors.toList());
      VPXZDialogs.openVpxzDownloadDialog(vpxzFiles);
    }
  }

  @FXML
  public void onVpxzDeviceDelete() {
    VPXZModel selectedItem = tableView.getSelectionModel().getSelectedItem();
    if (selectedItem == null) {
      return;
    }

    if (this.connectionVersionLabel.getText().equalsIgnoreCase("-")) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.mobile_device_is_not_connected"));
      return;
    }

    Optional<Table> installedTable = findInstalledTable(selectedItem);
    if (installedTable.isEmpty()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.no_installation_found_for_this_table"));
      return;
    }

    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_the_table_from_your_device", selectedItem.getName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      String uuid = installedTable.get().getUuid();
      JFXFuture.supplyAsync(() -> client.getVpxzService().deleteFromDevice(uuid)).thenAcceptLater(deleted -> {
        if (!deleted) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("vpxz.vpxz.delete_from_device_failed"));
        }
        refreshConnection();
      });
    }
  }

  @FXML
  public void onReload() {
    doReload(true, Optional.empty());
  }

  public void doReload(Optional<VPXZDescriptorRepresentation> selection) {
    if (selection.isEmpty()) {
      VPXZModel selectedItem = this.tableView.getSelectionModel().getSelectedItem();
      if (selectedItem != null) {
        selection = Optional.of(selectedItem.getBean());
      }
    }

    this.tableView.getSelectionModel().clearSelection();
    doReload(false, selection);
  }

  public void doReload(boolean invalidate, Optional<VPXZDescriptorRepresentation> value) {
    if (value.isEmpty()) {
      VPXZModel selectedItem = this.tableView.getSelectionModel().getSelectedItem();
      if (selectedItem != null) {
        value = Optional.of(selectedItem.getBean());
      }
    }

    this.searchTextField.setDisable(true);

    VPXZSourceRepresentation selectedItem = sourceCombo.getSelectionModel().getSelectedItem();
    final VPXZDescriptorRepresentation selectedVpxz = value.orElse(null);
    tableView.getSelectionModel().clearSelection();
    boolean disable = value.isEmpty();
    deleteBtn.setDisable(disable);

    tableView.setVisible(false);
    labelCount.setText("-");

    startReload(Messages.get("vpxz.vpxz.loading_vpxz_files"));
    JFXFuture.supplyAsync(() -> {
      if (selectedItem != null && invalidate) {
        client.getVpxzService().invalidateVPXZCache();
      }

      data = selectedItem != null ? client.getVpxzService().getVPXZForSource(selectedItem.getId()) : new ArrayList<>();
      List<VPXZDescriptorRepresentation> filteredVpxz = filterFiles(data);
      return filteredVpxz;
    }).thenAcceptLater((filtered) -> {
      setItems(filtered);
      tableView.refresh();
      if (tableView.getItems().contains(toModel(selectedVpxz))) {
        deleteBtn.setDisable(false);
        tableView.getSelectionModel().select(toModel(selectedVpxz));
      }

      labelCount.setText(Messages.get("dialog.vpxz_files_count", tableView.getItems().size()));
      labelCount.setVisible(!tableView.getItems().isEmpty());
      this.searchTextField.setDisable(false);
      tableView.setVisible(true);
      endReload();
    });
  }

  @FXML
  private void onVpxzDelete() {
    List<VPXZModel> selectedItems = tableView.getSelectionModel().getSelectedItems();
    if (!selectedItems.isEmpty()) {
      String title = Messages.get("dialog.delete_selected_files", selectedItems.size());
      if (selectedItems.size() == 1) {
        title = Messages.get("dialog.delete_file_quoted", selectedItems.getFirst().getName());
      }
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, title, null, null, Messages.get("common.delete"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        List<VPXZDescriptorRepresentation> vpxzDescriptors = selectedItems.stream().map(s -> s.getBean()).collect(Collectors.toList());
        ProgressDialog.createProgressDialog(new VPXZDeleteProgressModel(vpxzDescriptors));
        tableView.getSelectionModel().clearSelection();
        doReload(Optional.empty());
        tablesController.getVpxzSidebarController().setVPXZDescriptor(Optional.empty());
      }
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize("vpxz", "vpxz", new VPXZColumnSorter(this));

    labelCount.managedProperty().bindBidirectional(labelCount.visibleProperty());

    openFolderButton.setDisable(true);
    clearBtn.setVisible(false);
    endSeparator.managedProperty().bindBidirectional(endSeparator.visibleProperty());
    sourceCombo.managedProperty().bindBidirectional(sourceCombo.visibleProperty());
    openFolderButton.managedProperty().bindBidirectional(openFolderButton.visibleProperty());
    downloadBtn.managedProperty().bindBidirectional(downloadBtn.visibleProperty());
    tableView.setPlaceholder(new Label(Messages.get("vpxz.vpxz.no_files_found")));

    openFolderButton.setVisible(client.getSystemService().isLocal());
    endSeparator.setVisible(client.getSystemService().isLocal());
    downloadBtn.setVisible(!client.getSystemService().isLocal());

    searchTextField.textProperty().addListener((observableValue, s, filterValue) -> {
      clearSelection();
      List<VPXZDescriptorRepresentation> filteredVpxz = filterFiles(data);
      setItems(filteredVpxz);
      clearBtn.setVisible(filterValue != null && !filterValue.isEmpty());
    });
    searchTextField.setOnKeyPressed(event -> {
      if (event.getCode().toString().equalsIgnoreCase("ESCAPE")) {
        searchTextField.setText("");
        tableView.requestFocus();
        setItems(data);
        event.consume();
      }
    });

    BaseLoadingColumn.configureColumn(nameColumn, (value, model) -> {
      VBox vBox = new VBox(3);

      TableDetails tableDetails = value.getTableDetails();
      if (tableDetails != null) {
        Label name = new Label(tableDetails.getGameDisplayName());
        name.getStyleClass().add("sm-text");
        vBox.getChildren().add(name);

        Label fileName = new Label(value.getFilename());
        fileName.getStyleClass().add("sm-text");
        fileName.setStyle("-fx-font-size: 0.857em;");
        vBox.getChildren().add(fileName);
      }
      else {
        Label name = new Label(FilenameUtils.getBaseName(value.getFilename()));
        name.getStyleClass().add("sm-text");
        vBox.getChildren().add(name);
      }

      Label size = new Label(FileUtils.readableFileSize(value.getSize()));
      size.getStyleClass().add("sm-text");
      size.setStyle("-fx-font-size: 0.857em;");
      vBox.getChildren().add(size);

      Label created = new Label(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(value.getCreatedAt().atZone(ZoneId.systemDefault())));
      created.getStyleClass().add("sm-text");
      created.setStyle("-fx-font-size: 0.857em;");
      vBox.getChildren().add(created);
      return vBox;
    }, this, true);

    BaseLoadingColumn.configureColumn(installedColumn, (value, model) -> {
      if (isInstalled(model)) {
        return WidgetFactory.createCheckIcon();
      }
      return WidgetFactory.createUnsupportedIcon();
    }, this, true);

    BaseLoadingColumn.configureColumn(povColumn, (value, model) -> {
      if (value.getPackageInfo() != null) {
        VPXZFileInfo pov = value.getPackageInfo().getPov();
        if (pov != null) {
          return WidgetFactory.createCheckboxIcon(ThemeColors.WHITE, pov.toString());
        }
      }
      return new Label("");
    }, this, true);


    BaseLoadingColumn.configureColumn(iniColumn, (value, model) -> {
      if (value.getPackageInfo() != null) {
        VPXZFileInfo ini = value.getPackageInfo().getIni();
        if (ini != null) {
          return WidgetFactory.createCheckboxIcon(ThemeColors.WHITE, ini.toString());
        }
      }
      return new Label("");
    }, this, true);

    BaseLoadingColumn.configureColumn(vbsColumn, (value, model) -> {
      if (value.getPackageInfo() != null) {
        VPXZFileInfo vbs = value.getPackageInfo().getVbs();
        if (vbs != null) {
          return WidgetFactory.createCheckboxIcon(ThemeColors.WHITE, vbs.toString());
        }
      }
      return new Label("");
    }, this, true);

    BaseLoadingColumn.configureColumn(resColumn, (value, model) -> {
      if (value.getPackageInfo() != null) {
        VPXZFileInfo res = value.getPackageInfo().getRes();
        if (res != null) {
          return WidgetFactory.createCheckboxIcon(ThemeColors.WHITE, res.toString());
        }
      }
      return new Label("");
    }, this, true);

    BaseLoadingColumn.configureColumn(romColumn, (value, model) -> {
      if (value.getPackageInfo() != null) {
        VPXZFileInfo rom = value.getPackageInfo().getRom();
        if (rom != null) {
          return WidgetFactory.createCheckboxIcon(ThemeColors.WHITE, rom.toString());
        }
      }
      return new Label("");
    }, this, true);

    BaseLoadingColumn.configureColumn(sizeColumn, (value, model) -> {
      if (value.getSize() == 0) {
        return new Label("-");
      }
      Label label = new Label(FileUtils.readableFileSize(value.getSize()));
      label.getStyleClass().add("sm-text");
      return label;
    }, this, true);

    BaseLoadingColumn.configureColumn(createdAtColumn, (value, model) -> {
      Label label = new Label(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(value.getCreatedAt().atZone(ZoneId.systemDefault())));
      label.getStyleClass().add("sm-text");
      return label;
    }, this, true);


    tableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
    tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
      installBtn.setDisable(newSelection == null);
      deleteDeviceBtn.setDisable(newSelection == null || !isInstalled(newSelection));
      deleteBtn.setDisable(newSelection == null);
      downloadBtn.setDisable(tableView.getSelectionModel().getSelectedItems().isEmpty());
      openFolderButton.setDisable(newSelection == null);


      if (oldSelection == null || !oldSelection.equals(newSelection)) {
        updateSelection(newSelection != null ? Optional.of(newSelection.getBean()) : Optional.empty());
      }
    });

    sourceComboChangeListener = (observable, oldValue, newValue) -> {
      addVpxzButton.setDisable(newValue == null);

      VPXZModel selectedItem = tableView.getSelectionModel().getSelectedItem();
      tableView.getSelectionModel().clearSelection();
      doReload(selectedItem != null ? Optional.of(selectedItem.getBean()) : Optional.empty());
    };
    refreshRepositoryCombo();

    deleteBtn.setDisable(true);
    downloadBtn.setDisable(true);

    mobileDeviceCheckRunnable = new MobileDeviceCheckRunnable(this);
    mobileDeviceCheckRunnable.setPaused(true);
    scheduler.scheduleAtFixedRate(mobileDeviceCheckRunnable, 1, 5, TimeUnit.SECONDS);
  }

  private boolean isInstalled(@Nullable VPXZModel model) {
    return findInstalledTable(model).isPresent();
  }

  /**
   * A .vpxz file is installed into a folder named like the file, see {@link Tables#findByVpxzFilename(String)}.
   */
  private Optional<Table> findInstalledTable(@Nullable VPXZModel model) {
    Tables tables = this.installedTables;
    if (model == null || tables == null) {
      return Optional.empty();
    }
    return tables.findByVpxzFilename(model.getBean().getFilename());
  }

  public void refreshConnection() {
    VPXZSettings vpxzSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VPXZ_SETTINGS, VPXZSettings.class);
    if (!Features.VPXZ_ENABLED || !vpxzSettings.isEnabled() || StringUtils.isEmpty(vpxzSettings.getWebserverHost())) {
      return;
    }

    JFXFuture.supplyAsync(() -> {
      Version version = client.getVpxzService().ping();
      Tables tables = version != null ? client.getVpxzService().getTables() : null;
      return new DeviceState(version, tables);
    }).thenAcceptLater(state -> {
      Version version = state.version();
      if (version == null) {
        connectionVersionLabel.setText("-");
        connectionStatusLabel.setText(Messages.get("vpxz.vpxz.not_connected"));
        connectionStatusLabel.getStyleClass().setAll("label", "sm-pill", "sm-pill-error");
      }
      else {
        connectionVersionLabel.setText(version.getVersion());
        connectionStatusLabel.setText(Messages.get("vpxz.vpxz.connected"));
        connectionStatusLabel.getStyleClass().setAll("label", "sm-pill", "sm-pill-ok");
      }

      this.installedTables = state.tables();
      tableView.refresh();
      VPXZModel selection = tableView.getSelectionModel().getSelectedItem();
      deleteDeviceBtn.setDisable(selection == null || !isInstalled(selection));
    });
  }

  private record DeviceState(@Nullable Version version, @Nullable Tables tables) {
  }

  @Override
  public void onViewActivated(NavigationOptions options) {
    NavigationController.setBreadCrumb(List.of(TAB_NAME));
    if (options == null) {
      refreshView(Optional.empty());
    }
    else {
      refreshView(Optional.of((VPXZDescriptorRepresentation) options.getModel()));
    }
    EventManager.getInstance().removeListener(this);
    EventManager.getInstance().addListener(this);

    mobileDeviceCheckRunnable.setPaused(false);

    onReload();
  }

  @Override
  public void onViewDeactivated() {
    EventManager.getInstance().removeListener(this);
    mobileDeviceCheckRunnable.setPaused(true);
  }

  public void refreshView(Optional<VPXZDescriptorRepresentation> selection) {
    Platform.runLater(() -> {
      toolbar.getItems().stream().forEach(i -> i.setDisable(false));
      this.doReload(selection);
    });
  }

  private void updateSelection(Optional<VPXZDescriptorRepresentation> newSelection) {
    NavigationController.setBreadCrumb(List.of(TAB_NAME));
    if (newSelection.isPresent()) {
      VPXZDescriptorRepresentation descriptorRepresentation = newSelection.get();
      NavigationController.setBreadCrumb(Arrays.asList(TAB_NAME, descriptorRepresentation.getFilename()));
    }
    tablesController.getVpxzSidebarController().setVPXZDescriptor(newSelection);
    tablesController.setSidebarTitle(tablesController.getVpxzSidebarController(), newSelection.map(VPXZDescriptorRepresentation::getFilename).orElse(null));
  }

  private List<VPXZDescriptorRepresentation> filterFiles(List<VPXZDescriptorRepresentation> descriptors) {
    List<VPXZDescriptorRepresentation> filtered = new ArrayList<>();
    String filterValue = searchTextField.textProperty().getValue();
    if (filterValue == null) {
      filterValue = "";
    }

    for (VPXZDescriptorRepresentation descriptor : descriptors) {
      if (descriptor.getFilename() != null) {
        String filename = descriptor.getFilename().toLowerCase();
        if (!filename.endsWith("." + VPXZType.VPXZ.name().toLowerCase())) {
          continue;
        }

        String term = filterValue.toLowerCase();
        TableDetails tableDetails = descriptor.getTableDetails();
        String displayName = tableDetails != null && tableDetails.getGameDisplayName() != null ? tableDetails.getGameDisplayName().toLowerCase() : "";
        if (filename.contains(term) || displayName.contains(term)) {
          filtered.add(descriptor);
        }
      }
    }
    return filtered;
  }

  @Override
  public void jobFinished(@NonNull JobFinishedEvent event) {
    JobType jobType = event.getJobType();
    if (jobType.equals(JobType.VPXZ_EXPORT)) {
      Platform.runLater(() -> {
        doReload(Optional.empty());
      });
    }
  }

  public void repositoryUpdated() {
    Platform.runLater(() -> {
      refreshRepositoryCombo();
      doReload(Optional.empty());
    });
  }

  private void refreshRepositoryCombo() {
    sourceCombo.valueProperty().removeListener(sourceComboChangeListener);
    VPXZSourceRepresentation selected = sourceCombo.getValue();
    List<VPXZSourceRepresentation> repositories = client.getVpxzService().getVPXZSources().stream().filter(VPXZSourceRepresentation::isEnabled).collect(Collectors.toList());
    sourceCombo.setItems(FXCollections.observableList(repositories));
    Optional<VPXZSourceRepresentation> previous = selected != null ? repositories.stream().filter(r -> r.getId() == selected.getId()).findFirst() : Optional.empty();
    if (previous.isPresent()) {
      sourceCombo.getSelectionModel().select(previous.get());
    }
    else {
      sourceCombo.getSelectionModel().select(0);
    }
    addVpxzButton.setDisable(sourceCombo.getValue() == null);
    sourceCombo.valueProperty().addListener(sourceComboChangeListener);
  }

  public void setRootController(TablesController tablesController) {
    this.tablesController = tablesController;
  }

  @Override
  public void onKeyEvent(KeyEvent event) {
    if (event.getCode() == KeyCode.F && event.isControlDown()) {
      searchTextField.requestFocus();
      searchTextField.selectAll();
      event.consume();
    }
    else if (event.getCode() == KeyCode.ESCAPE) {
      if (searchTextField.isFocused()) {
        searchTextField.setText("");
      }
      event.consume();
    }
  }

  @Override
  public void preferencesChanged(PreferenceType preferenceType) {
    if (preferenceType.equals(PreferenceType.vpxz)) {
      Platform.runLater(() -> {
        onReload();
      });
    }
  }

  @Override
  protected VPXZModel toModel(VPXZDescriptorRepresentation VPXZDescriptorRepresentation) {
    return new VPXZModel(VPXZDescriptorRepresentation);
  }

  /**
   * The first toolbar row, the TablesController appends the view actions (preferences, show details panel) to it.
   */
  public ObservableList<Node> getToolbarItems() {
    return toolbar.getItems();
  }
}
