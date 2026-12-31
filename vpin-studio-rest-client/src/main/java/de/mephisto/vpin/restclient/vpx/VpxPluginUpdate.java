package de.mephisto.vpin.restclient.vpx;

import java.util.ArrayList;
import java.util.List;

/**
 * An available update of an installed plugin that is not part of VPX, see {@link BackglassPluginStatus}.
 */
public class VpxPluginUpdate {
  private String pluginId;
  /** the VPX emulators that load the plugin from the same folder, one installation updates all of them */
  private List<Integer> emulatorIds = new ArrayList<>();

  public String getPluginId() {
    return pluginId;
  }

  public void setPluginId(String pluginId) {
    this.pluginId = pluginId;
  }

  public List<Integer> getEmulatorIds() {
    return emulatorIds;
  }

  public void setEmulatorIds(List<Integer> emulatorIds) {
    this.emulatorIds = emulatorIds;
  }
}
