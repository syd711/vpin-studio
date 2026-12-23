package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentSummaryEntry;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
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

  /**
   * Additional and specific installation processing
   */
  public void postProcessing(boolean simulate) {

  }

  /**
   * @return a component specific warning for the confirmation of an installation, null for the default text
   */
  @Nullable
  protected String getInstallWarning() {
    return null;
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
