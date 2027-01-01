package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.components.GithubReleaseRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxPluginUpdate;
import de.mephisto.vpin.restclient.vpx.VpxPluginUpdateError;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static de.mephisto.vpin.commons.utils.WidgetFactory.createHelpIcon;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * A single component card of the System Manager overview.
 */
public class ComponentShortSummaryController implements Initializable, StudioEventListener, PreferenceChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(ComponentShortSummaryController.class);

  /** github urls: https://github.com/vpinball/pinmame/releases */
  private static final Pattern GITHUB_REPO_PATTERN = Pattern.compile("https?://github\\.com/([^/]+/[^/?#]+).*");

  private static final String[] STATUS_STYLES = {"sm-pill-ok", "sm-pill-warn", "sm-pill-unknown"};
  private static final String[] VERSION_STYLES = {"sm-version-ok", "sm-version-warn"};

  public enum Status {
    UP_TO_DATE, UPDATE_AVAILABLE, UNKNOWN, NOT_INSTALLED, NOT_NEEDED,
    /** the latest version of a VPX plugin could not be loaded, never returned by {@link #of} */
    PLUGIN_CHECK_FAILED;

    static Status of(@NonNull ComponentRepresentation component) {
      if (component.isNotNeeded()) {
        return NOT_NEEDED;
      }
      if (!component.isInstalled()) {
        return NOT_INSTALLED;
      }
      if (component.isUpdateAvailable()) {
        return UPDATE_AVAILABLE;
      }
      String version = component.getInstalledVersion();
      boolean known = !StringUtils.isEmpty(version) && !version.equals("?") && !version.equals("-");
      return known && component.isVersionComparable() ? UP_TO_DATE : UNKNOWN;
    }
  }

  @FXML
  private VBox root;

  @FXML
  private Label titleLabel;

  @FXML
  private Label statusLabel;

  @FXML
  private Label installedVersionLabel;

  @FXML
  private Label latestVersionLabel;

  @FXML
  private Hyperlink link;

  @FXML
  private GridPane versionGrid;

  private ComponentRepresentation component;
  private Status status = Status.UNKNOWN;
  private Runnable onChange;

  @FXML
  private void onLink() {
    if (component != null && !StringUtils.isEmpty(component.getUrl())) {
      Studio.browse(component.getUrl());
    }
  }

  @FXML
  private void onManage() {
    if (component != null) {
      NavigationController.navigateTo(NavigationItem.Updates, new NavigationOptions(component.getType()));
    }
  }

  public VBox getRoot() {
    return root;
  }

  @Nullable
  public ComponentRepresentation getComponent() {
    return component;
  }

  public Status getStatus() {
    return status;
  }

  /**
   * Invoked whenever the status or the visibility of the card changes.
   */
  public void setOnChange(Runnable onChange) {
    this.onChange = onChange;
  }

  public void refresh(@NonNull ComponentRepresentation component) {
    this.component = component;

    titleLabel.setText(component.getType().toString());
    link.setText(toRepositoryName(component.getUrl()));
    link.setTooltip(StringUtils.isEmpty(component.getUrl()) ? null : new Tooltip(component.getUrl()));

    String installedVersion = component.getInstalledVersion();
    boolean installedKnown = installedVersion != null && !installedVersion.equals("?");

    installedVersionLabel.setGraphic(null);
    installedVersionLabel.setTooltip(null);
    if (installedKnown) {
      if (component.getDifferingVersion32Bit() != null) {
        createHelpIcon(installedVersionLabel, Messages.get("components.tab.version_32bit_differs", component.getDifferingVersion32Bit(), installedVersion));
      }
      installedVersionLabel.setText(installedVersion);
    }
    else if (!component.isInstalled()) {
      installedVersionLabel.setText("-");
    }
    else {
      createHelpIcon(installedVersionLabel, Messages.get("dialog.component_version_unmatched_hint"));
      installedVersionLabel.setText("?");
    }
    latestVersionLabel.setText(component.getLatestReleaseVersion() != null ? component.getLatestReleaseVersion() : "?");

    status = Status.of(component);
    if (status == Status.UP_TO_DATE && !component.getPluginUpdateErrors().isEmpty()) {
      status = Status.PLUGIN_CHECK_FAILED;
    }
    applyStatus(status, statusLabel, latestVersionLabel);
    if (status == Status.PLUGIN_CHECK_FAILED) {
      statusLabel.setTooltip(new Tooltip(toPluginErrorsText(component.getPluginUpdateErrors())));
    }
    String additionalUpdates = toAdditionalUpdatesText(component);
    if (additionalUpdates != null) {
      status = Status.UPDATE_AVAILABLE;
      applyUpdateStatus(statusLabel, additionalUpdates);
    }

    clearEmulatorRows();
    if (component.getInstalledVariant() != null) {
      Label nameLabel = new Label(Messages.get("components.overview.variant"));
      nameLabel.getStyleClass().add("sm-hint");
      Label variantLabel = new Label(TabB2SController.toVariantLabel(component.getInstalledVariant(), component.getInstalledFileVersion()));
      variantLabel.getStyleClass().add("sm-text");
      versionGrid.add(nameLabel, 0, 2);
      versionGrid.add(variantLabel, 1, 2);
    }
    if (component.getType().equals(ComponentType.vpinball)) {
      // uncached, the versions of the emulators change with an installation
      JFXFuture.supplyAsync(() -> client.getEmulatorService().getGameEmulatorsUncached().stream()
              .filter(e -> e.isVpxEmulator() && !e.isInstallationMissing()).toList())
          .thenAcceptLater(emulators -> refreshEmulators(component, emulators));
    }

    if (component.getType().equals(ComponentType.doflinx)) {
      preferencesChanged(PreferenceNames.DOFLINX_SETTINGS, null);
    }
    else if (component.getType().equals(ComponentType.dof)) {
      preferencesChanged(PreferenceNames.DOF_SETTINGS, null);
    }
    fireChange();
  }

  /**
   * Shows the status, also used by the version section of the component tabs.
   */
  static void applyStatus(@NonNull Status status, @NonNull Label statusLabel, @NonNull Label latestVersionLabel) {
    statusLabel.setTooltip(null);
    statusLabel.getStyleClass().removeAll(STATUS_STYLES);
    latestVersionLabel.getStyleClass().removeAll(VERSION_STYLES);
    switch (status) {
      case UP_TO_DATE -> {
        statusLabel.setText(Messages.get("components.overview.status_up_to_date"));
        statusLabel.getStyleClass().add("sm-pill-ok");
        latestVersionLabel.getStyleClass().add("sm-version-ok");
      }
      case UPDATE_AVAILABLE -> {
        statusLabel.setText(Messages.get("components.overview.status_update_available"));
        statusLabel.getStyleClass().add("sm-pill-warn");
        latestVersionLabel.getStyleClass().add("sm-version-warn");
      }
      case PLUGIN_CHECK_FAILED -> {
        statusLabel.setText(Messages.get("components.overview.plugin_check_failed"));
        statusLabel.getStyleClass().add("sm-pill-warn");
        // the one of the component itself is known
        latestVersionLabel.getStyleClass().add("sm-version-ok");
      }
      case NOT_INSTALLED -> {
        statusLabel.setText(Messages.get("components.overview.status_not_installed"));
        statusLabel.getStyleClass().add("sm-pill-unknown");
      }
      case NOT_NEEDED -> {
        statusLabel.setText(Messages.get("components.overview.status_not_needed"));
        statusLabel.setTooltip(new Tooltip(Messages.get("components.overview.status_not_needed.tooltip")));
        statusLabel.getStyleClass().add("sm-pill-unknown");
      }
      default -> {
        statusLabel.setText(Messages.get("components.overview.status_unknown"));
        statusLabel.getStyleClass().add("sm-pill-unknown");
      }
    }
  }

  /**
   * Shows the update status because of other VPX emulators or plugins, the latest version keeps the status of the
   * component itself.
   */
  static void applyUpdateStatus(@NonNull Label statusLabel, @NonNull String tooltip) {
    statusLabel.getStyleClass().removeAll(STATUS_STYLES);
    statusLabel.getStyleClass().add("sm-pill-warn");
    statusLabel.setText(Messages.get("components.overview.status_update_available"));
    statusLabel.setTooltip(new Tooltip(tooltip));
  }

  /**
   * @return the updates of the VPX emulators in other folders and of the plugins, null if there are none
   */
  @Nullable
  static String toAdditionalUpdatesText(@NonNull ComponentRepresentation component) {
    List<String> lines = new ArrayList<>();
    component.getEmulatorUpdates().forEach(u -> lines.add(u.getEmulatorName() + ": " + u.getInstalledVersion() + " → " + u.getLatestVersion()));
    if (!component.getPluginUpdates().isEmpty()) {
      lines.add(toPluginUpdatesText(component.getPluginUpdates()));
    }
    return lines.isEmpty() ? null : String.join("\n", lines);
  }

  static String toPluginUpdatesText(@NonNull List<VpxPluginUpdate> updates) {
    return Messages.get("components.overview.plugin_updates", updates.stream()
        .map(u -> VpxPluginsSection.getBackglassPluginName(u.getPluginId())).distinct().collect(Collectors.joining(", ")));
  }

  /**
   * @return one line with the reason for each plugin
   */
  static String toPluginErrorsText(@NonNull List<VpxPluginUpdateError> errors) {
    return errors.stream()
        .map(e -> VpxPluginsSection.getBackglassPluginName(e.getPluginId()) + ": " + e.getError()).collect(Collectors.joining("\n"));
  }

  /**
   * @return true if the event may change the available plugin updates: changed plugins are reported as B2S server, the
   * VPMU plugin is updated from the VPMU component
   */
  static boolean isPluginUpdateEvent(@NonNull ComponentType type) {
    return type == ComponentType.b2sbackglass || type == ComponentType.vpmu;
  }

  private void clearEmulatorRows() {
    versionGrid.getChildren().removeIf(node -> {
      Integer row = GridPane.getRowIndex(node);
      return row != null && row > 1;
    });
  }

  /**
   * Lists the installed version of every VPX emulator with an existing installation folder, the component version is only tracked for one folder.
   */
  private void refreshEmulators(ComponentRepresentation component, List<GameEmulatorRepresentation> emulators) {
    clearEmulatorRows();
    int row = 2;
    for (GameEmulatorRepresentation emulator : emulators) {
      Label nameLabel = new Label(emulator.getName());
      nameLabel.getStyleClass().add("sm-hint");

      String version = emulator.getEmulatorVersion();
      Label versionLabel = new Label(StringUtils.isEmpty(version) ? "?" : version);
      versionLabel.getStyleClass().add("sm-text");
      if (!StringUtils.isEmpty(version) && component.getLatestReleaseVersion() != null) {
        versionLabel.getStyleClass().add(isUpToDate(component, version) ? "sm-version-ok" : "sm-version-warn");
      }
      if (!StringUtils.isEmpty(emulator.getInstallationDirectory())) {
        versionLabel.setTooltip(new Tooltip(emulator.getInstallationDirectory()));
      }

      versionGrid.add(nameLabel, 0, row);
      versionGrid.add(versionLabel, 1, row);
      row++;
    }

    // also visible if the status shows an available update
    if (!component.getPluginUpdateErrors().isEmpty()) {
      Label nameLabel = new Label(Messages.get("components.overview.plugins"));
      nameLabel.getStyleClass().add("sm-hint");
      Label errorLabel = new Label(Messages.get("components.overview.check_failed"));
      errorLabel.getStyleClass().addAll("sm-text", "sm-version-warn");
      errorLabel.setTooltip(new Tooltip(toPluginErrorsText(component.getPluginUpdateErrors())));
      versionGrid.add(nameLabel, 0, row);
      versionGrid.add(errorLabel, 1, row);
    }
  }

  static String toRepositoryName(@Nullable String url) {
    if (StringUtils.isEmpty(url)) {
      return "-";
    }
    Matcher m = GITHUB_REPO_PATTERN.matcher(url.trim());
    return m.matches() ? m.group(1) : url;
  }

  /**
   * The release offered as update for a VPX installation, null if the releases are not loaded.
   */
  @Nullable
  static GithubReleaseRepresentation getLatestVpxRelease(ComponentRepresentation component, @Nullable String version) {
    List<GithubReleaseRepresentation> releases = component.getReleases().stream().filter(r -> !r.isIgnored()).toList();
    return VpxVersions.getLatestRelease(version, releases, GithubReleaseRepresentation::getTag, GithubReleaseRepresentation::isPreRelease);
  }

  private static boolean isUpToDate(ComponentRepresentation component, String version) {
    GithubReleaseRepresentation latest = getLatestVpxRelease(component, version);
    return isLatestVpxVersion(version, latest != null ? latest.getTag() : component.getLatestReleaseVersion());
  }

  /**
   * @param exeVersion the file version of the VPX executable, e.g. "10.8.1.5436"
   * @param releaseTag the vpinball release tag, e.g. "v10.8.1-5436-af26b2d93"
   * @return true if the installation is not older than the release
   */
  static boolean isLatestVpxVersion(String exeVersion, String releaseTag) {
    Integer c = VpxVersions.compare(exeVersion, releaseTag);
    return c != null && c >= 0;
  }

  private void fireChange() {
    if (onChange != null) {
      onChange.run();
    }
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    if (component == null) {
      return;
    }
    if (key.equals(PreferenceNames.DOFLINX_SETTINGS) && component.getType().equals(ComponentType.doflinx)) {
      JFXFuture.supplyAsync(() -> client.getDofLinxService().isValid())
          .thenAcceptLater(isDofLinxValid -> setCardVisible(isDofLinxValid));
    }
    if (key.equals(PreferenceNames.DOF_SETTINGS) && component.getType().equals(ComponentType.dof)) {
      JFXFuture.supplyAsync(() -> client.getDofService().isValid())
          .thenAcceptLater(isDofValid -> setCardVisible(isDofValid));
    }
  }

  private void setCardVisible(boolean visible) {
    if (root.isVisible() != visible) {
      root.setVisible(visible);
      fireChange();
    }
  }

  @Override
  public void thirdPartyVersionUpdated(@NonNull ComponentType type) {
    if (component == null) {
      return;
    }
    ComponentType cardType = component.getType();
    if (cardType.equals(type) || (cardType == ComponentType.vpinball && isPluginUpdateEvent(type))) {
      JFXFuture.supplyAsync(() -> client.getComponentService().getComponent(cardType))
          .thenAcceptLater(this::refresh);
    }
  }

  @Override
  public void emulatorCreated(int emulatorId) {
    emulatorsUpdated();
  }

  /**
   * The VPX card lists the emulators, the other components may not be needed by them.
   */
  private void emulatorsUpdated() {
    if (component != null) {
      thirdPartyVersionUpdated(component.getType());
    }
  }

  @Override
  public void emulatorChanged(@NonNull GameEmulatorRepresentation emulator) {
    emulatorsUpdated();
  }

  @Override
  public void emulatorDeleted(int emulatorId) {
    emulatorsUpdated();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    client.getPreferenceService().addListener(this);
    root.managedProperty().bindBidirectional(root.visibleProperty());
    EventManager.getInstance().addListener(this);
  }
}
