package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentSummaryEntry;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.components.GithubReleaseRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.SystemUtil;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

abstract public class AbstractComponentTab implements StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(AbstractComponentTab.class);

  @FXML
  public BorderPane componentInstallerPane;

  @FXML
  public Button openFolderButton;

  @FXML
  public Separator folderSeparator;

  @FXML
  private VBox componentCustomValues;

  /** optional component specific instructions, shown below the install buttons */
  @FXML
  private VBox componentHint;

  protected ComponentRepresentation component;
  protected ComponentUpdateController componentUpdateController;
  protected ComponentSummaryController componentSummaryController;

  protected void refresh() {
    JFXFuture.supplyAsync(() -> client.getComponentService().getComponent(getComponentType()))
        .thenAcceptLater(comp -> {
          component = comp;

          componentSummaryController.refreshComponent(component);
          componentUpdateController.refreshComponent(component);
          refreshTab(component);
          refreshVpx109Hint(component);
        });
  }

  /**
   * Called when a component is updated, gives opportunity to the tab to refresh itself
   *
   * @param - component The updated component
   */
  protected void refreshTab(ComponentRepresentation component2) {
  }

  @Override
  public void thirdPartyVersionUpdated(@NonNull ComponentType type) {
    if (getComponentType().equals(type)) {
      Platform.runLater(() -> {
        refresh();
      });
    }
  }

  @Override
  public void emulatorCreated(int emulatorId) {
    refreshVpxPluginUsage();
  }

  @Override
  public void emulatorChanged(@NonNull GameEmulatorRepresentation emulator) {
    refreshVpxPluginUsage();
  }

  @Override
  public void emulatorDeleted(int emulatorId) {
    refreshVpxPluginUsage();
  }

  /**
   * The emulators decide if the component is still needed.
   */
  private void refreshVpxPluginUsage() {
    if (getVpx109HintKey() != null) {
      thirdPartyVersionUpdated(getComponentType());
    }
  }

  /**
   * Additional and specific installation processing
   */
  public void postProcessing(boolean simulate) {

  }

  /**
   * Called after a successful installation, once the refresh of the tab has been triggered.
   *
   * @param emulator the emulator of a side by side installation, null if the existing installation was updated
   */
  protected void installationFinished(@Nullable GameEmulatorRepresentation emulator) {
  }

  /**
   * @return a component specific warning for the confirmation of an installation, null for the default text
   */
  @Nullable
  protected String getInstallWarning() {
    return component.isNotNeeded() ? Messages.get("components.not_needed.install_warning", component.getType()) : null;
  }

  /**
   * @return the reason why the selected release can't be installed over the existing installation, null if it can
   */
  @Nullable
  protected String getInstallBlockedReason() {
    return null;
  }

  /**
   * The server installs the files, but programs that need the desktop of the cabinet are not started from remote clients.
   *
   * @return the steps that are left to do on the cabinet after an installation from a remote client, null for none
   */
  @Nullable
  protected String getRemoteInstallHint() {
    return null;
  }

  /**
   * @return the release that is selected initially, null if there are no releases
   */
  @Nullable
  protected GithubReleaseRepresentation getDefaultRelease(@NonNull ComponentRepresentation component) {
    // the first release may be a pre-release that is not offered as update
    return component.getReleases().stream().filter(r -> r.getTag().equals(component.getLatestReleaseVersion())).findFirst()
        .orElseGet(() -> component.getReleases().isEmpty() ? null : component.getReleases().getFirst());
  }

  /**
   * @return the artifact of a release that is selected initially, null if there are none
   */
  @Nullable
  protected String getDefaultArtifact(@NonNull List<String> artifacts) {
    return artifacts.isEmpty() ? null : artifacts.getFirst();
  }

  /**
   * @return the message key of the hint that VPX 10.9 has its own plugin for the component, null for none
   */
  @Nullable
  protected String getVpx109HintKey() {
    return null;
  }

  private void refreshVpx109Hint(@NonNull ComponentRepresentation current) {
    String key = getVpx109HintKey();
    if (key == null) {
      return;
    }
    if (current.isReplacedByVpxPlugin()) {
      componentUpdateController.setVpxPluginHint(Messages.get(key + ".only"));
      return;
    }
    JFXFuture.supplyAsync(() -> client.getEmulatorService().getGameEmulatorsUncached().stream()
            .anyMatch(e -> e.isVpxEmulator() && VpxVersions.isVpx109(e.getEmulatorVersion())))
        .thenAcceptLater(installed -> {
          // ignore the result if the component has been refreshed meanwhile
          if (component == current) {
            componentUpdateController.setVpxPluginHint(installed ? Messages.get(key) : null);
          }
        });
  }

  /**
   * @return true if the selected release can also be installed as a new emulator next to the existing installation
   */
  protected boolean isNewEmulatorSupported() {
    return false;
  }

  /**
   * Called after a release has been installed as a new emulator, before the tab is refreshed.
   */
  protected void emulatorInstalled(@NonNull GameEmulatorRepresentation emulator) {
  }

  protected void initialize() {
    openFolderButton.managedProperty().bindBidirectional(openFolderButton.visibleProperty());
    folderSeparator.managedProperty().bindBidirectional(folderSeparator.visibleProperty());
    openFolderButton.setVisible(client.getSystemService().isLocal());
    folderSeparator.setVisible(client.getSystemService().isLocal());

    try {
      FXMLLoader loader = new FXMLLoader(ComponentUpdateController.class.getResource("component-update-panel.fxml"));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      componentUpdateController = loader.getController();
      componentInstallerPane.setCenter(builtInRoot);
    }
    catch (IOException e) {
      LOG.error("Failed to load tab: " + e.getMessage(), e);
    }

    try {
      FXMLLoader loader = new FXMLLoader(ComponentSummaryController.class.getResource("component-summary-panel.fxml"));
      loader.setResources(Messages.getBundle());
      loader.load();
      componentSummaryController = loader.getController();
    }
    catch (IOException e) {
      LOG.error("Failed to load tab: " + e.getMessage(), e);
    }

    // left column of the split view: version, installer, installation and the component specific details
    VBox left = componentUpdateController.getLeftContent();
    left.getChildren().setAll(componentSummaryController.getVersionSection(), componentUpdateController.getInstallerSection(),
        componentSummaryController.getInstallationSection());
    if (componentCustomValues != null) {
      componentCustomValues.setSpacing(10);
      componentCustomValues.managedProperty().bind(componentCustomValues.visibleProperty());
      componentCustomValues.setVisible(false);
      left.getChildren().add(componentCustomValues);
    }
    componentUpdateController.setHint(componentHint);

    JFXFuture.supplyAsync(() -> client.getComponentService().getComponent(getComponentType()))
        .thenAcceptLater(comp -> {
          this.component = comp;
          componentSummaryController.setComponent(this, component);
          componentUpdateController.setComponent(this, component);
          refreshTab(component);
          refreshVpx109Hint(component);

          EventManager.getInstance().addListener(this);
        });
  }

  /**
   * The box below the installation section of the left column, shown when the tab adds content to it.
   */
  protected VBox getCustomValuesBox() {
    componentCustomValues.setVisible(true);
    return componentCustomValues;
  }

  public void clearCustomValues() {
    componentCustomValues.getChildren().clear();
    componentCustomValues.setVisible(false);
  }

  protected ComponentSummaryEntryController addCustomValue(ComponentSummaryEntry entry) {
    try {
      FXMLLoader loader = new FXMLLoader(ComponentSummaryEntryController.class.getResource("component-summary-entry.fxml"));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      ComponentSummaryEntryController controller = loader.getController();

      if (componentCustomValues.getChildren().isEmpty()) {
        Label label = new Label(Messages.get("components.abstract_component_tab.installation_details").toUpperCase());
        label.getStyleClass().add("sm-caption");
        componentCustomValues.getChildren().add(label);
      }

      componentCustomValues.getChildren().add(builtInRoot);
      componentCustomValues.setVisible(true);
      controller.refresh(entry);
      return controller;
    }
    catch (IOException e) {
      LOG.error("Failed to load tab: " + e.getMessage(), e);
    }
    return null;
  }

  @FXML
  public final void onFolder() {
    String folder = getTargetFolder();
    if (/*client.getSystemService().isLocal() &&*/ StringUtils.isNotBlank(folder)) {
      openFolder(new File(folder));
    }
    else {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.the_server_was_unable_to_determine_the"));
    }
  }

  protected void openFolder(File file) {
    try {
      if (file.exists()) {
        SystemUtil.openFolder(file);
      }
      else {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.folder_not_found"), Messages.get("msg.the_folder_does_not_exist", file.getAbsolutePath()));
      }
    }
    catch (Exception e) {
      LOG.error("Failed to open Explorer: " + e.getMessage(), e);
    }
  }

  protected void openFile(File file) {
    boolean open = Studio.open(file);
    if (!open) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.folder_not_found"), Messages.get("msg.the_folder_does_not_exist_2", file.getAbsolutePath()));
    }
  }

  protected void editFile(File file) {
    Dialogs.editFile(file);
  }

  /**
   * @return the folder the tab works on, the component folder by default
   */
  protected String getTargetFolder() {
    return component.getTargetFolder();
  }

  abstract protected ComponentType getComponentType();
}
