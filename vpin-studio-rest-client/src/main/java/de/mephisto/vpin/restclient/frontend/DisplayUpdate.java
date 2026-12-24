package de.mephisto.vpin.restclient.frontend;

/**
 * The new size and position of a display of the screenres.txt or a window of VPX 10.9.
 */
public class DisplayUpdate {

  public enum Target {
    /**
     * the global screenres.txt of the B2S server
     */
    ScreenRes,
    /**
     * the VPinballX.ini of a VPX 10.9 emulator
     */
    VpxIni
  }

  private Target target;
  /**
   * only for {@link Target#VpxIni}
   */
  private int emulatorId;
  private VPinScreen screen;

  /**
   * The id of the {@link DisplayArea}, x and y are relative to it
   */
  private int areaId;
  private int x;
  private int y;
  private int width;
  private int height;

  /**
   * The size and position are ignored for fullscreen windows
   */
  private boolean fullscreen;

  public Target getTarget() {
    return target;
  }

  public void setTarget(Target target) {
    this.target = target;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public VPinScreen getScreen() {
    return screen;
  }

  public void setScreen(VPinScreen screen) {
    this.screen = screen;
  }

  public int getAreaId() {
    return areaId;
  }

  public void setAreaId(int areaId) {
    this.areaId = areaId;
  }

  public int getX() {
    return x;
  }

  public void setX(int x) {
    this.x = x;
  }

  public int getY() {
    return y;
  }

  public void setY(int y) {
    this.y = y;
  }

  public int getWidth() {
    return width;
  }

  public void setWidth(int width) {
    this.width = width;
  }

  public int getHeight() {
    return height;
  }

  public void setHeight(int height) {
    this.height = height;
  }

  public boolean isFullscreen() {
    return fullscreen;
  }

  public void setFullscreen(boolean fullscreen) {
    this.fullscreen = fullscreen;
  }

  @Override
  public String toString() {
    return target + " " + screen + " [area " + areaId + ", " + (fullscreen ? "fullscreen" : x + "/" + y + " - " + width + "x" + height) + "]";
  }
}
