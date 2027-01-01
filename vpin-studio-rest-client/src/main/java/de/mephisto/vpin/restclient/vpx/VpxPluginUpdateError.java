package de.mephisto.vpin.restclient.vpx;

import java.util.ArrayList;
import java.util.List;

/**
 * An installed plugin that is not part of VPX and whose latest release could not be loaded.
 */
public class VpxPluginUpdateError {
  private String pluginId;
  private String error;
  /** the VPX emulators that have the plugin installed */
  private List<Integer> emulatorIds = new ArrayList<>();

  public String getPluginId() {
    return pluginId;
  }

  public void setPluginId(String pluginId) {
    this.pluginId = pluginId;
  }

  public String getError() {
    return error;
  }

  public void setError(String error) {
    this.error = error;
  }

  public List<Integer> getEmulatorIds() {
    return emulatorIds;
  }

  public void setEmulatorIds(List<Integer> emulatorIds) {
    this.emulatorIds = emulatorIds;
  }
}
