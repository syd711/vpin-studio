package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.ComponentActionLogRepresentation;
import de.mephisto.vpin.restclient.components.ComponentInstallation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class ComponentInstallProgressModel extends ProgressModel<ComponentInstallation> {
  private final static Logger LOG = LoggerFactory.getLogger(ComponentInstallProgressModel.class);

  private final List<ComponentInstallation> components;
  private final Iterator<ComponentInstallation> iterator;
  private final boolean simulate;
  private final boolean newEmulator;

  public ComponentInstallProgressModel(ComponentInstallation component, boolean simulate) {
    this(component, simulate, false);
  }

  /**
   * @param newEmulator installs the VPX release into a new folder and creates an emulator for it
   */
  public ComponentInstallProgressModel(ComponentInstallation component, boolean simulate, boolean newEmulator) {
    super("");
    if(simulate) {
      super.setTitle(Messages.get("dialog.installing_component_simulator", component.getArtifactName()));
    }
    else {
      super.setTitle(Messages.get("dialog.installing_component", component.getArtifactName()));
    }

    this.components = Arrays.asList(component);
    this.iterator = components.iterator();
    this.simulate = simulate;
    this.newEmulator = newEmulator;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public ComponentInstallation getNext() {
    return iterator.next();
  }

  @Override
  public boolean isIndeterminate() {
    return false;
  }

  @Override
  public String nextToString(ComponentInstallation c) {
    if (simulate) {
      return Messages.get("dialog.simulating_installation_of", c.getArtifactName());
    }
    return Messages.get("dialog.updating_named", c.getArtifactName());
  }

  @Override
  public int getMax() {
    return components.size();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, ComponentInstallation next) {
    try {
      ComponentActionLogRepresentation install = null;
      try (ComponentProgressPoller poller = new ComponentProgressPoller(next.getComponent(), progressResultModel)) {
        if (simulate) {
          install = client.getComponentService().simulate(next);
        }
        else if (newEmulator) {
          install = client.getComponentService().installVpxEmulator(next);
        }
        else {
          install = client.getComponentService().install(next);
        }
      }
      if (install.getEmulator() != null) {
        // the cached emulators do not contain the new one
        client.getEmulatorService().clearCache();
        client.getGameService().clearCache(install.getEmulator().getId());
      }
      progressResultModel.getResults().add(install);
    } catch (Exception e) {
      LOG.error("Failed to run installation: " + e.getMessage(), e);
      Platform.runLater(() -> {
        if (simulate) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.component_installation_simulation_failed"), Messages.get("msg.failed_to_simulate_installation_update_for", String.valueOf(next), e.getMessage()));
        }
        else {
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.component_installation_failed"), Messages.get("msg.failed_install_update_for", String.valueOf(next), e.getMessage()));
        }
      });
    }
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }
}
