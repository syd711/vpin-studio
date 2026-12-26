package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

/**
 * The first start of a VPX 10.9 installation, which creates its VPinballX.ini and opens the setup wizard of VPX.
 */
public class VpxFirstStart {
  private boolean required;
  private boolean running;
  @Nullable
  private String version;

  /**
   * @return true if VPX 10.9 (or newer) has not created its own VPinballX.ini yet
   */
  public boolean isRequired() {
    return required;
  }

  public void setRequired(boolean required) {
    this.required = required;
  }

  /**
   * @return true as long as the VPX process started by the Studio for the first start is running
   */
  public boolean isRunning() {
    return running;
  }

  public void setRunning(boolean running) {
    this.running = running;
  }

  /**
   * @return the file version of the VPX executable, null if unknown
   */
  @Nullable
  public String getVersion() {
    return version;
  }

  public void setVersion(@Nullable String version) {
    this.version = version;
  }
}
