package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.StudioFXController;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class ComponentsController implements Initializable, StudioFXController, StudioEventListener, PreferenceChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(ComponentsController.class);

  @FXML
  private Parent root;

  @FXML
  private Tab overviewTab;

  @FXML
  private Tab vpxTab;

  @FXML
  private Tab mameTab;

  @FXML
  private Tab b2sTab;

  @FXML
  private Tab freezyTab;

  @FXML
  private Tab serumTab;

  @FXML
  private Tab doflinxTab;

  @FXML
  private Tab dofTab;

  @FXML
  private Tab flexDMDTab;

  @FXML
  private Tab vpmuTab;

  @FXML
  private TabPane tabPane;

  @FXML
  private ComponentsLoaderController componentLoaderController; //fxml magic! Not unused -> id + "Controller"

  private boolean initialized = false;

  @Nullable
  private TabVpxController vpxTabController;

  // Add a public no-args constructor
  public ComponentsController() {
  }


  private void updateBreadCrumb() {
    List<String> crumbs = new ArrayList<>();
    crumbs.add(Messages.get("components.components.updates"));
    Tab selected = tabPane.getSelectionModel().getSelectedItem();
    if (selected != null && selected != overviewTab) {
      crumbs.add(selected.getText());
    }
    NavigationController.setBreadCrumb(crumbs);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    EventManager.getInstance().addListener(this);
    client.getPreferenceService().addListener(this);
    tabPane.managedProperty().bindBidirectional(tabPane.visibleProperty());
    tabPane.setVisible(false);


    try {
      FXMLLoader loader = new FXMLLoader(TabOverviewController.class.getResource("tab-overview.fxml"));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      overviewTab.setContent(builtInRoot);
    }
    catch (IOException e) {
      LOG.error("Failed to load tab: " + e.getMessage(), e);
    }

    vpxTabController = loadTab(vpxTab, "tab-vpx.fxml");
    loadTab(b2sTab, "tab-b2s.fxml");
    loadTab(mameTab, "tab-mame.fxml");
    loadTab(flexDMDTab, "tab-flexdmd.fxml");
    loadTab(freezyTab, "tab-freezy.fxml");
//    loadTab(serumTab, "tab-serum.fxml");
    loadTab(doflinxTab, "tab-doflinx.fxml");
    loadTab(dofTab, "tab-dof.fxml");
    if (Features.VPMU_ENABLED) {
      loadTab(vpmuTab, "tab-vpmu.fxml");
    }
    else {
      tabPane.getTabs().remove(vpmuTab);
    }

    tabPane.getSelectionModel().selectedItemProperty().addListener((observableValue, oldTab, newTab) -> {
      updateBreadCrumb();
      notifyVpxTabShown();
    });
    updateBreadCrumb();

    preferencesChanged(PreferenceNames.DOFLINX_SETTINGS, null);
  }

  /**
   * @return the controller of the tab, null if it could not be loaded
   */
  @Nullable
  private <T> T loadTab(Tab tab, String file) {
    try {
      FXMLLoader loader = new FXMLLoader(ComponentsController.class.getResource(file));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      tab.setContent(builtInRoot);
      return loader.getController();
    }
    catch (IOException e) {
      LOG.error("Failed to load tab: " + e.getMessage(), e);
      return null;
    }
  }

  @Override
  public void onViewActivated(NavigationOptions options) {
    updateBreadCrumb();

    if (!initialized) {
      tabPane.setVisible(false);
      componentLoaderController.setVisible(true);
      componentLoaderController.load(() -> {
        componentLoaderController.setVisible(false);
        tabPane.setVisible(true);
      });
      initialized = true;
    }

    if (options != null && options.getModel() instanceof ComponentType componentType) {
      Tab tab = getComponentTab(componentType);
      if (tab != null && tabPane.getTabs().contains(tab)) {
        tabPane.getSelectionModel().select(tab);
      }
    }
    else if (options != null && options.getModel() instanceof GameEmulatorRepresentation emulator && emulator.isVpxEmulator()) {
      tabPane.getSelectionModel().select(vpxTab);
      if (vpxTabController != null) {
        vpxTabController.selectEmulator(emulator);
      }
    }
    notifyVpxTabShown();
  }

  private void notifyVpxTabShown() {
    if (vpxTabController != null && tabPane.getSelectionModel().getSelectedItem() == vpxTab) {
      vpxTabController.onTabShown();
    }
  }

  private Tab getComponentTab(ComponentType componentType) {
    return switch (componentType) {
      case vpinball -> vpxTab;
      case vpinmame -> mameTab;
      case b2sbackglass -> b2sTab;
      case freezy -> freezyTab;
      case flexdmd -> flexDMDTab;
      case doflinx -> doflinxTab;
      case dof -> dofTab;
      case vpmu -> vpmuTab;
      default -> null;
    };
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    if (key.equals(PreferenceNames.DOFLINX_SETTINGS)) {
      JFXFuture.supplyAsync(() -> client.getDofLinxService().isValid())
      .thenAcceptLater(isDofLinxValid -> {
        if (isDofLinxValid) {
          if (!tabPane.getTabs().contains(doflinxTab)) {
            tabPane.getTabs().add(doflinxTab);
          }
        }
        else {
          tabPane.getTabs().remove(doflinxTab);
        }
      });
    }
    else if (key.equals(PreferenceNames.DOF_SETTINGS)) {
      JFXFuture.supplyAsync(() -> client.getDofService().isValid())
          .thenAcceptLater(isDofLinxValid -> {
            if (isDofLinxValid) {
              if (!tabPane.getTabs().contains(dofTab)) {
                tabPane.getTabs().add(dofTab);
              }
            }
            else {
              tabPane.getTabs().remove(dofTab);
            }
          });
    }

  }
}