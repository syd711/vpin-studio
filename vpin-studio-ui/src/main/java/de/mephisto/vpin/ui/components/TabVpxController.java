package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.components.GithubReleaseRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.vpx.VpxBuild;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.collections.FXCollections;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.VPos;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.application.Platform;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TabVpxController extends AbstractComponentTab implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(TabVpxController.class);

  @FXML
  private Button openBtn;

  @FXML
  private Separator emulatorSeparator;

  @FXML
  private Label emulatorLabel;

  @FXML
  private ComboBox<VpxTarget> emulatorCombo;

  @FXML
  private Button emulatorSettingsBtn;

  /** true while the targets are replaced: the skinned ComboBox sets its value to null and back then */
  private boolean updatingTargets;

  private enum View {
    LOG, SETTINGS, PLUGINS
  }

  /** the selected view of the right panel, kept for the session: only the plugins are restored, a new view has no log */
  private static View selectedView = View.SETTINGS;

  /** true while the plugins tab is shown or hidden, the selection change is not one of the user then */
  private boolean updatingViews;

  /** the installation whose release and artifact have been selected, see ComponentUpdateController#selectDefaults */
  @Nullable
  private VpxTarget defaultsTarget;

  /** the emulator of the last side by side installation, selected with the next refresh, -1 for none */
  private int installedEmulatorId = -1;

  /** the emulator to select once the emulators are loaded, set by the navigation, -1 for none */
  private int requestedEmulatorId = -1;

  @Nullable
  private VpxSettingsCheckController settingsCheckController;

  @Nullable
  private Tab settingsCheckTab;

  @Nullable
  private VpxPluginsController pluginsController;

  /** only shown for VPX 10.9 emulators */
  @Nullable
  private Tab pluginsTab;

  /** the emulator the settings check and the plugins were loaded for, -1 for none */
  private int checkedEmulatorId = -1;

  /** left column summary of the settings check */
  private final VBox checkSummary = new VBox(10);
  private final Label checkFileLabel = VpxSettingsCheckController.path("");
  private final Label checkSourceLabel = new Label();
  private final Label checkStatusPill = VpxSettingsCheckController.pill("", "sm-pill-unknown");

  /**
   * An installation target of the VPX updates: a VPX emulator or the component folder if no emulator uses it.
   */
  public record VpxTarget(@Nullable GameEmulatorRepresentation emulator, String folder) {
    @Override
    public String toString() {
      if (emulator == null) {
        return Messages.get("components.vpx.component_folder", folder);
      }
      return emulator.getName() + (StringUtils.isEmpty(emulator.getEmulatorVersion()) ? "" : " (" + emulator.getEmulatorVersion() + ")");
    }
  }

  @FXML
  private void onOpen() {
    try {
      // the ini depends on the version and folder of the selected emulator
      TextEditorFile file = new TextEditorFile(TextEditorFileTypes.VPinballXIni);
      VpxTarget target = emulatorCombo.getValue();
      String title = "VPinballX.ini";
      if (target != null && target.emulator() != null) {
        file.setEmulatorId(target.emulator().getId());
        title += " - " + target.emulator().getName();
      }
      Dialogs.openTextEditor(file, title);
    }
    catch (Exception e) {
      LOG.error("Failed to open file: " + e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_file", e.getMessage()));
    }
  }

  @FXML
  private void onEmulatorSettings() {
    VpxTarget target = emulatorCombo.getValue();
    if (target != null && target.emulator() != null) {
      NavigationController.navigateTo(NavigationItem.Emulators, new NavigationOptions(target.emulator()));
    }
  }

  /**
   * Selects the installation of the given emulator, after the next refresh if it is not in the list yet.
   */
  public void selectEmulator(@NonNull GameEmulatorRepresentation emulator) {
    Optional<VpxTarget> target = findTarget(emulatorCombo.getItems(), emulator.getId());
    if (target.isPresent()) {
      requestedEmulatorId = -1;
      emulatorCombo.setValue(target.get());
      return;
    }
    requestedEmulatorId = emulator.getId();
    // the first refresh is still running if there is no component yet
    if (component != null) {
      refreshTab(component);
    }
  }

  private static Optional<VpxTarget> findTarget(List<VpxTarget> targets, int emulatorId) {
    return targets.stream().filter(t -> t.emulator() != null && t.emulator().getId() == emulatorId).findFirst();
  }

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.vpinball;
  }

  @Override
  protected String getTargetFolder() {
    VpxTarget target = emulatorCombo.getValue();
    return target != null ? target.folder() : super.getTargetFolder();
  }

  /**
   * The version of the selected installation. The file version of the emulator is unknown if its executable can't be
   * read, the version of the component is only valid for the component folder.
   */
  @Nullable
  private String getInstalledMinorVersion() {
    VpxTarget target = emulatorCombo.getValue();
    String version = target != null && target.emulator() != null ? VpxVersions.getMinorVersion(target.emulator().getEmulatorVersion()) : null;
    if (version == null && component != null && (target == null || isSameFolder(target.folder(), component.getTargetFolder()))) {
      version = VpxVersions.getMinorVersion(component.getInstalledVersion());
    }
    return version;
  }

  private boolean isMinorVersionChange() {
    VpxTarget target = emulatorCombo.getValue();
    return component != null && (component.isInstalled() || (target != null && target.emulator() != null))
        && VpxVersions.isMinorVersionChange(getInstalledMinorVersion(), componentUpdateController.getSelectedReleaseTag());
  }

  @Override
  protected boolean isNewEmulatorSupported() {
    return Features.EMULATORS_CRUD && isMinorVersionChange();
  }

  /**
   * VPX 10.9 has another executable than the older versions. The old one would stay in the folder and the emulator
   * would still start it.
   */
  private boolean isExecutableChange() {
    return isMinorVersionChange()
        && VpxVersions.isVpx109(getInstalledMinorVersion()) != VpxVersions.isVpx109(componentUpdateController.getSelectedReleaseTag());
  }

  @Override
  protected String getInstallBlockedReason() {
    if (!isNewEmulatorSupported() || !isExecutableChange()) {
      return null;
    }
    return Messages.get("components.vpx.new_emulator.install_blocked", getInstalledMinorVersion(),
        VpxVersions.getMinorVersion(componentUpdateController.getSelectedReleaseTag()));
  }

  @Override
  protected GithubReleaseRepresentation getDefaultRelease(@NonNull ComponentRepresentation component) {
    VpxTarget target = emulatorCombo.getValue();
    if (target != null && target.emulator() != null && !isSameFolder(target.folder(), component.getTargetFolder())) {
      return ComponentShortSummaryController.getLatestVpxRelease(component, target.emulator().getEmulatorVersion());
    }
    return component.getReleases().stream().filter(r -> r.getTag().equals(component.getLatestReleaseVersion())).findFirst()
        .orElseGet(() -> super.getDefaultRelease(component));
  }

  @Override
  protected String getDefaultArtifact(@NonNull List<String> artifacts) {
    VpxTarget target = emulatorCombo.getValue();
    VpxBuild build = target != null && target.emulator() != null ? target.emulator().getVpxBuild() : null;
    String artifact = VpxBuild.selectArtifact(build, artifacts);
    return artifact != null ? artifact : super.getDefaultArtifact(artifacts);
  }

  @Override
  protected void emulatorInstalled(@NonNull GameEmulatorRepresentation emulator) {
    installedEmulatorId = emulator.getId();
  }

  @Override
  protected String getInstallWarning() {
    if (!isMinorVersionChange()) {
      return null;
    }
    String warning = Messages.get("components.vpx.new_emulator.overwrite_warning", getInstalledMinorVersion(),
        VpxVersions.getMinorVersion(componentUpdateController.getSelectedReleaseTag()), getTargetFolder());
    if (isExecutableChange()) {
      warning += "\n" + Messages.get("components.vpx.new_emulator.executable_warning");
    }
    return isNewEmulatorSupported() ? warning + "\n" + Messages.get("components.vpx.new_emulator.overwrite_hint") : warning;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize();
    componentUpdateController.setLocalInstallOnly(false);

    emulatorSeparator.managedProperty().bind(emulatorSeparator.visibleProperty());
    emulatorLabel.managedProperty().bind(emulatorLabel.visibleProperty());
    emulatorCombo.managedProperty().bind(emulatorCombo.visibleProperty());
    emulatorLabel.visibleProperty().bind(emulatorCombo.visibleProperty());
    emulatorSettingsBtn.managedProperty().bind(emulatorSettingsBtn.visibleProperty());
    emulatorSeparator.visibleProperty().bind(emulatorCombo.visibleProperty().or(emulatorSettingsBtn.visibleProperty()));
    emulatorCombo.setVisible(false);
    emulatorSettingsBtn.setVisible(false);

    emulatorCombo.valueProperty().addListener((obs, oldValue, newValue) -> {
      if (!updatingTargets) {
        applyTarget(newValue, false);
      }
    });

    initSettingsCheck();
    initPlugins();
  }

  //------------------------------------------- settings check -------------------------------------------------------

  private void initSettingsCheck() {
    try {
      FXMLLoader loader = new FXMLLoader(VpxSettingsCheckController.class.getResource("vpx-settings-check.fxml"));
      loader.setResources(Messages.getBundle());
      loader.load();
      settingsCheckController = loader.getController();
    }
    catch (Exception e) {
      LOG.error("Failed to load the VPX settings check: " + e.getMessage(), e);
      return;
    }
    settingsCheckController.setOpenIniAction(this::onOpen);
    settingsCheckController.setSummaryListener(this::refreshCheckSummary);
    settingsCheckTab = componentUpdateController.addView(Messages.get("components.vpx.check.view"),
        settingsCheckController.getRoot(), settingsCheckController.getTools());
    // the log is empty until the first action, it is selected then
    componentUpdateController.setEmptyLogView(settingsCheckTab);
    settingsCheckTab.selectedProperty().addListener((obs, o, n) -> viewSelected(View.SETTINGS, n));

    // left column: compact summary
    Label caption = new Label(Messages.get("components.vpx.check.caption").toUpperCase());
    caption.getStyleClass().add("sm-caption");

    GridPane grid = new GridPane();
    grid.getStyleClass().add("sm-fact-grid");
    ColumnConstraints keyColumn = new ColumnConstraints();
    keyColumn.setMinWidth(Region.USE_PREF_SIZE);
    ColumnConstraints valueColumn = new ColumnConstraints();
    valueColumn.setHgrow(Priority.ALWAYS);
    valueColumn.setMinWidth(0);
    grid.getColumnConstraints().addAll(keyColumn, valueColumn);
    Label fileKey = new Label(Messages.get("components.vpx.check.settings_file"));
    fileKey.getStyleClass().add("sm-hint");
    GridPane.setValignment(fileKey, VPos.TOP);
    checkSourceLabel.getStyleClass().add("sm-small");
    checkSourceLabel.setWrapText(true);
    grid.add(fileKey, 0, 0);
    grid.add(new VBox(2, checkFileLabel, checkSourceLabel), 1, 0);
    Label statusKey = new Label(Messages.get("components.vpx.check.status"));
    statusKey.getStyleClass().add("sm-hint");
    grid.add(statusKey, 0, 1);
    grid.add(checkStatusPill, 1, 1);

    Button details = new Button(Messages.get("components.vpx.check.show_details"));
    details.getStyleClass().add("sm-button-small");
    details.setMnemonicParsing(false);
    details.setOnAction(e -> componentUpdateController.selectView(settingsCheckTab));

    checkSummary.getChildren().addAll(caption, grid, details);
    VBox customValues = getCustomValuesBox();
    customValues.getChildren().add(checkSummary);
    // the box is only shown for an emulator, not for the component folder
    customValues.visibleProperty().bind(checkSummary.visibleProperty());
    checkSummary.setVisible(false);
  }

  private void viewSelected(View view, boolean selected) {
    if (updatingViews) {
      return;
    }
    if (selected) {
      selectedView = view;
    }
    else if (selectedView == view) {
      // the tab selected next sets its own view, the log has none
      selectedView = View.LOG;
    }
  }

  private void initPlugins() {
    try {
      FXMLLoader loader = new FXMLLoader(VpxPluginsController.class.getResource("vpx-plugins.fxml"));
      loader.setResources(Messages.getBundle());
      loader.load();
      pluginsController = loader.getController();
    }
    catch (Exception e) {
      LOG.error("Failed to load the VPX plugins view: " + e.getMessage(), e);
      return;
    }
    pluginsController.setOpenIniAction(this::onOpen);
    pluginsController.setChangeListener(() -> {
      // the check shows the folders of disabled plugins and the renderers of the enabled ones
      if (settingsCheckController != null) {
        settingsCheckController.refresh();
      }
    });
    pluginsTab = componentUpdateController.addView(Messages.get("components.vpx.plugins.view"),
        pluginsController.getRoot(), pluginsController.getTools());
    // until the emulators are loaded
    componentUpdateController.setViewVisible(pluginsTab, false);
    pluginsTab.selectedProperty().addListener((obs, o, n) -> viewSelected(View.PLUGINS, n));
  }

  /**
   * Shows the plugins tab for VPX 10.9 emulators only, it is selected again if it was selected before it was hidden.
   */
  private void refreshPlugins(@Nullable GameEmulatorRepresentation emulator) {
    if (pluginsController == null || pluginsTab == null) {
      return;
    }
    boolean supported = emulator != null && VpxVersions.isVpx109(emulator.getEmulatorVersion());
    updatingViews = true;
    try {
      componentUpdateController.setViewVisible(pluginsTab, supported);
      if (supported && selectedView == View.PLUGINS) {
        componentUpdateController.selectView(pluginsTab);
      }
    }
    finally {
      updatingViews = false;
    }
    pluginsController.setEmulator(supported ? emulator : null);
  }

  /**
   * Checks the settings and loads the plugins of the selected emulator, unless this has been done already.
   */
  private void refreshSettingsCheck(@Nullable VpxTarget target, boolean force) {
    GameEmulatorRepresentation emulator = target != null ? target.emulator() : null;
    int emulatorId = emulator != null ? emulator.getId() : -1;
    checkSummary.setVisible(emulator != null);
    if (force || emulatorId != checkedEmulatorId) {
      checkedEmulatorId = emulatorId;
      if (settingsCheckController != null) {
        settingsCheckController.setEmulator(emulator);
      }
      refreshPlugins(emulator);
    }
  }

  private void refreshCheckSummary(@Nullable VpxSettingsCheck check) {
    checkStatusPill.getStyleClass().removeAll("sm-pill-ok", "sm-pill-warn", "sm-pill-info", "sm-pill-unknown");
    VpxTarget target = emulatorCombo.getValue();
    if (target != null && target.emulator() != null) {
      // stays enabled while the check is running or if it failed
      openBtn.setDisable(check != null && !check.getIni().isExists());
    }
    if (check == null) {
      checkFileLabel.setText("…");
      checkFileLabel.setTooltip(null);
      checkSourceLabel.setText("");
      checkStatusPill.setText(Messages.get("components.vpx.check.checking"));
      checkStatusPill.getStyleClass().add("sm-pill-unknown");
      return;
    }
    VpxSettingsCheck.IniInfo ini = check.getIni();
    String path = ini.getPath() != null ? ini.getPath() : Messages.get("components.vpx.check.unknown");
    checkFileLabel.setText(path);
    checkFileLabel.setTooltip(new Tooltip(path));
    checkSourceLabel.setText(ini.getSource() != null ? Messages.get("components.vpx.check.source." + ini.getSource().name()) : "");
    checkStatusPill.setText(VpxSettingsCheckController.summaryText(check));
    checkStatusPill.getStyleClass().add(VpxSettingsCheckController.summaryPillClass(check));
  }

  @Override
  public void emulatorCreated(int emulatorId) {
    Platform.runLater(() -> {
      // the refresh after a side by side installation adds its emulator already
      if (component != null && installedEmulatorId != emulatorId && findTarget(emulatorCombo.getItems(), emulatorId).isEmpty()) {
        refreshTab(component);
      }
    });
  }

  @Override
  public void emulatorDeleted(int emulatorId) {
    if (component != null && findTarget(emulatorCombo.getItems(), emulatorId).isPresent()) {
      refreshTab(component);
    }
  }

  @Override
  protected void refreshTab(ComponentRepresentation component) {
    // an installation may change the version and with it the settings location
    checkedEmulatorId = -1;
    openFolderButton.setDisable(!component.isInstalled());

    // uncached, the versions of the emulators change with an installation
    JFXFuture.supplyAsync(() -> client.getEmulatorService().getGameEmulatorsUncached().stream()
            .filter(GameEmulatorRepresentation::isVpxEmulator).toList())
        .thenAcceptLater(emulators -> refreshTargets(component, emulators));
  }

  private void refreshTargets(ComponentRepresentation component, List<GameEmulatorRepresentation> emulators) {
    List<VpxTarget> targets = new ArrayList<>();
    for (GameEmulatorRepresentation emulator : emulators) {
      if (!StringUtils.isEmpty(emulator.getInstallationDirectory())) {
        targets.add(new VpxTarget(emulator, emulator.getInstallationDirectory()));
      }
    }

    String componentFolder = component.getTargetFolder();
    boolean usedByEmulator = targets.stream().anyMatch(t -> isSameFolder(t.folder(), componentFolder));
    if (!usedByEmulator && !StringUtils.isEmpty(componentFolder)) {
      targets.addFirst(new VpxTarget(null, componentFolder));
    }

    // keep the selection over refreshes, the component folder otherwise
    VpxTarget selection = emulatorCombo.getValue();
    VpxTarget newSelection = null;
    boolean newlyInstalled = false;
    if (installedEmulatorId > 0) {
      newSelection = findTarget(targets, installedEmulatorId).orElse(null);
      newlyInstalled = newSelection != null;
      if (newlyInstalled) {
        installedEmulatorId = -1;
      }
    }
    if (newSelection == null && requestedEmulatorId >= 0) {
      newSelection = findTarget(targets, requestedEmulatorId).orElse(null);
    }
    requestedEmulatorId = -1;
    if (newSelection == null && selection != null) {
      newSelection = targets.stream().filter(t -> isSameTarget(t, selection)).findFirst().orElse(null);
    }
    if (newSelection == null) {
      newSelection = targets.stream().filter(t -> isSameFolder(t.folder(), componentFolder)).findFirst()
          .orElse(targets.isEmpty() ? null : targets.getFirst());
    }

    // a temporary null value would reset the target folder and clear the log of the installation that
    // triggered this refresh, so the target is applied once the items and the selection are set
    updatingTargets = true;
    try {
      emulatorCombo.setItems(FXCollections.observableList(targets));
      emulatorCombo.setValue(newSelection);
    }
    finally {
      updatingTargets = false;
    }
    emulatorCombo.setVisible(targets.size() > 1);
    // the shown log is the one of the new emulator's installation
    applyTarget(newSelection, newlyInstalled);
  }

  private void applyTarget(@Nullable VpxTarget target, boolean keepLog) {
    // the component folder has no emulator
    emulatorSettingsBtn.setVisible(Features.EMULATORS_ENABLED && target != null && target.emulator() != null);
    if (component == null) {
      return;
    }
    refreshSettingsCheck(target, false);
    if (target == null || target.emulator() == null) {
      openBtn.setDisable(true);
      JFXFuture.supplyAsync(() -> client.getVpxService().getVpxFile() != null)
          .thenAcceptLater(exists -> {
            VpxTarget current = emulatorCombo.getValue();
            if (current == null || current.emulator() == null) {
              openBtn.setDisable(!exists);
            }
          });
    }
    boolean isComponentFolder = target == null || isSameFolder(target.folder(), component.getTargetFolder());
    componentUpdateController.setTargetFolder(isComponentFolder ? null : target.folder(), keepLog);
    if (isComponentFolder) {
      componentSummaryController.setTargetOverride(null, null);
    }
    else {
      componentSummaryController.setTargetOverride(target.folder(), target.emulator() != null ? target.emulator().getEmulatorVersion() : null);
    }
    if (target != null && (defaultsTarget == null || !isSameTarget(defaultsTarget, target))) {
      defaultsTarget = target;
      componentUpdateController.selectDefaults();
    }
    componentUpdateController.refreshNewEmulatorButton();
  }

  private static boolean isSameTarget(VpxTarget a, VpxTarget b) {
    if (a.emulator() != null && b.emulator() != null) {
      return a.emulator().getId() == b.emulator().getId();
    }
    return a.emulator() == null && b.emulator() == null && isSameFolder(a.folder(), b.folder());
  }

  static boolean isSameFolder(@Nullable String a, @Nullable String b) {
    if (a == null || b == null) {
      return false;
    }
    return normalize(a).equalsIgnoreCase(normalize(b));
  }

  private static String normalize(String folder) {
    String f = folder.trim().replace('/', '\\');
    while (f.endsWith("\\")) {
      f = f.substring(0, f.length() - 1);
    }
    return f;
  }
}
