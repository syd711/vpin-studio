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
import de.mephisto.vpin.restclient.vpx.VpxFirstStart;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.ui.components.VpxSettingsCheckController.View;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.animation.PauseTransition;
import javafx.collections.FXCollections;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import javafx.fxml.FXML;
import javafx.geometry.VPos;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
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
import javafx.util.Duration;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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

  /** the installation whose release and artifact have been selected, see ComponentUpdateController#selectDefaults */
  @Nullable
  private VpxTarget defaultsTarget;

  /** the emulator of the last side by side installation, selected with the next refresh, -1 for none */
  private int installedEmulatorId = -1;

  /** the emulator to select once the emulators are loaded, set by the navigation, -1 for none */
  private int requestedEmulatorId = -1;

  private final VpxSettingsCheckController settingsCheckController = new VpxSettingsCheckController();

  /** the tabs of the settings check, not all of them are shown for every VPX version */
  private final Map<View, Tab> settingsTabs = new EnumMap<>(View.class);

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
    return super.getDefaultRelease(component);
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
  protected void installationFinished(@Nullable GameEmulatorRepresentation emulator) {
    VpxTarget target = emulatorCombo.getValue();
    GameEmulatorRepresentation installed = emulator != null ? emulator : target != null ? target.emulator() : null;
    if (installed == null) {
      return;
    }
    int emulatorId = installed.getId();
    JFXFuture.supplyAsync(() -> client.getVpxService().getFirstStart(emulatorId))
        .thenAcceptLater(firstStart -> {
          if (firstStart.isRequired() && !firstStart.isRunning()) {
            offerFirstStart(emulatorId, firstStart);
          }
        })
        .onErrorLater(e -> LOG.error("Failed to check the first start of VPX: {}", e.getMessage(), e));
  }

  /**
   * VPX 10.9 creates its VPinballX.ini and shows its setup wizard when it is started for the first time.
   */
  private void offerFirstStart(int emulatorId, VpxFirstStart firstStart) {
    String help2 = Messages.get(client.getSystemService().isLocal() ? "components.vpx.first_start.help_close" : "components.vpx.first_start.help_remote");
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage,
        Messages.get("components.vpx.first_start.confirm", String.valueOf(VpxVersions.getMinorVersion(firstStart.getVersion()))),
        Messages.get("components.vpx.first_start.help"), help2, Messages.get("components.vpx.first_start.start"));
    if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getVpxService().startFirstTime(emulatorId))
        .thenAcceptLater(started -> waitForFirstStart(emulatorId, started))
        .onErrorLater(e -> {
          LOG.error("Failed to start VPX: {}", e.getMessage(), e);
          Throwable cause = e.getCause() != null ? e.getCause() : e;
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("components.vpx.first_start.failed", String.valueOf(cause.getMessage())));
        });
  }

  /**
   * Reloads the settings check once VPX is closed: its settings can't be changed before.
   */
  private void waitForFirstStart(int emulatorId, VpxFirstStart status) {
    if (!status.isRunning()) {
      if (checkedEmulatorId == emulatorId) {
        settingsCheckController.reload();
      }
      return;
    }
    PauseTransition delay = new PauseTransition(Duration.seconds(3));
    delay.setOnFinished(event -> JFXFuture.supplyAsync(() -> client.getVpxService().getFirstStart(emulatorId))
        .thenAcceptLater(current -> waitForFirstStart(emulatorId, current))
        .onErrorLater(e -> LOG.warn("Stopped waiting for the first start of VPX: {}", e.getMessage())));
    delay.play();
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
  }

  //------------------------------------------- settings check -------------------------------------------------------

  private void initSettingsCheck() {
    settingsCheckController.setOpenIniAction(this::onOpen);
    settingsCheckController.setSummaryListener(this::refreshCheckSummary);
    for (View view : View.values()) {
      Tab tab = componentUpdateController.addView(Messages.get(view.titleKey), settingsCheckController.getRoot(view),
          settingsCheckController.createTools());
      tab.selectedProperty().addListener((obs, oldValue, selected) -> {
        if (selected) {
          settingsCheckController.reload();
        }
      });
      settingsTabs.put(view, tab);
    }
    showSettingsViews(Map.of(View.SETTINGS, false));
    settingsCheckController.setViewsListener(this::showSettingsViews);
    // the log is empty until the first action, it is selected then
    componentUpdateController.setEmptyLogView(settingsTabs.get(View.SETTINGS));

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
    // the first view with a warning
    details.setOnAction(e -> componentUpdateController.selectView(settingsTabs.values().stream()
        .filter(tab -> tab.getGraphic() != null).findFirst().orElse(settingsTabs.get(View.SETTINGS))));

    checkSummary.getChildren().addAll(caption, grid, details);
    VBox customValues = getCustomValuesBox();
    customValues.getChildren().add(checkSummary);
    // the box is only shown for an emulator, not for the component folder
    customValues.visibleProperty().bind(checkSummary.visibleProperty());
    checkSummary.setVisible(false);
  }

  /**
   * The views depend on the VPX version, e.g. there are no plugins and display windows before VPX 10.9.
   *
   * @param views the views to show, true for the ones with a warning
   */
  private void showSettingsViews(Map<View, Boolean> views) {
    settingsTabs.forEach((view, tab) ->
        tab.setGraphic(Boolean.TRUE.equals(views.get(view)) ? VpxSettingsCheckController.severityIcon(VpxSettingsCheck.Severity.WARN) : null));
    componentUpdateController.setVisibleViews(settingsTabs.entrySet().stream()
        .filter(e -> views.containsKey(e.getKey())).map(Map.Entry::getValue).toList());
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
      settingsCheckController.setEmulator(emulator);
    }
  }

  /**
   * Called when the VPX tab is shown: the settings may have been changed outside of the Studio.
   */
  public void onTabShown() {
    if (settingsTabs.values().stream().anyMatch(Tab::isSelected)) {
      settingsCheckController.reload();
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
  public void thirdPartyVersionUpdated(@NonNull ComponentType type) {
    super.thirdPartyVersionUpdated(type);
    if (ComponentShortSummaryController.isPluginUpdateEvent(type)) {
      // only the status, the settings check is refreshed by the change of the plugin itself
      JFXFuture.supplyAsync(() -> client.getComponentService().getComponent(getComponentType()))
          .thenAcceptLater(updated -> {
            component = updated;
            componentSummaryController.refreshComponent(updated);
          });
    }
    if (type == ComponentType.vpmu) {
      // an update of VPMU also updates the plugins of the emulators
      Platform.runLater(settingsCheckController::reload);
    }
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
  public void emulatorChanged(@NonNull GameEmulatorRepresentation emulator) {
    if (emulator.isVpxEmulator()) {
      // the component too, its folder is the one of an emulator by default
      refresh();
    }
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
      if (!StringUtils.isEmpty(emulator.getInstallationDirectory()) && !emulator.isInstallationMissing()) {
        targets.add(new VpxTarget(emulator, emulator.getInstallationDirectory()));
      }
    }

    String componentFolder = component.getTargetFolder();
    boolean usedByEmulator = targets.stream().anyMatch(t -> isSameFolder(t.folder(), componentFolder));
    // the missing folder of an invalid emulator must not come back as component folder
    boolean missing = emulators.stream().anyMatch(e -> e.isInstallationMissing() && isSameFolder(e.getInstallationDirectory(), componentFolder));
    if (!usedByEmulator && !missing && !StringUtils.isEmpty(componentFolder)) {
      targets.addFirst(new VpxTarget(null, componentFolder));
    }

    // keep the selection over refreshes, VPX 10.9 or the component folder otherwise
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
      newSelection = getDefaultTarget(targets, componentFolder);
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

  /**
   * @return the VPX 10.9 installation if there is one, the one of the component folder otherwise
   */
  @Nullable
  static VpxTarget getDefaultTarget(List<VpxTarget> targets, @Nullable String componentFolder) {
    List<VpxTarget> vpx109 = targets.stream()
        .filter(t -> t.emulator() != null && VpxVersions.isVpx109(t.emulator().getEmulatorVersion())).toList();
    List<VpxTarget> candidates = vpx109.isEmpty() ? targets : vpx109;
    return candidates.stream().filter(t -> isSameFolder(t.folder(), componentFolder)).findFirst()
        .orElse(candidates.isEmpty() ? null : candidates.getFirst());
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
    componentSummaryController.setPluginEmulator(target != null && target.emulator() != null ? target.emulator().getId() : null);
    boolean isComponentFolder = target == null || isSameFolder(target.folder(), component.getTargetFolder());
    componentUpdateController.setTargetFolder(isComponentFolder ? null : target.folder(), keepLog);
    if (isComponentFolder) {
      componentSummaryController.setTargetOverride(null, null);
    }
    else {
      componentSummaryController.setTargetOverride(target.folder(), target.emulator() != null ? target.emulator().getEmulatorVersion() : null);
    }
    if (target != null && (defaultsTarget == null || !isSameTarget(defaultsTarget, target)
        || !isSameFolder(defaultsTarget.folder(), target.folder()))) {
      if (!keepLog && defaultsTarget != null && !isSameFolder(defaultsTarget.folder(), target.folder())) {
        // the update panel does not know a changed component folder
        componentUpdateController.clearLog();
      }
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
