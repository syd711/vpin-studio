package de.mephisto.vpin.restclient.frontend;

import de.mephisto.vpin.restclient.textedit.TextEditorFile;

import java.util.List;
import java.util.Objects;

public class FrontendPlayerDisplay {
  /**
   * The position of the monitor in MonitorInfoUtils.getMonitors()
   */
  private int monitor;
  private VPinScreen screen;
  private String technicalName;
  private String name;
  private int x;
  private int y;
  private int width;
  private int height;
  private int rotation;

  /**
   * For pinballX, playfield videos are inverted
   * TODO check how much this is redundant with rotation=270
   */
  private boolean inverted;

  /**
   * True for a window of VPX 10.9 that is drawn inside the playfield window
   */
  private boolean embedded;

  /**
   * The clockwise rotation (0, 90, 180, 270) VPX 10.9 applies to the content of its backglass, score view or topper
   * window. It is applied to the media shown there too, so recordings have to be turned back.
   */
  private int contentRotation;

  /**
   * The file this display is configured in, without its content. Only set for the screen summary.
   */
  private TextEditorFile configFile;

  /**
   * How the size and position can be changed, null if they can't. Only set for the screen summary.
   */
  private DisplayEditing editing;

  /**
   * The VPinballX.ini VPX creates on its first start: the window can't be configured until then. Null for all other
   * displays. Only set for the screen summary.
   */
  private String missingIniPath;

  public FrontendPlayerDisplay() {
  }

  public FrontendPlayerDisplay(VPinScreen screen) {
    setName(screen.name());
    setScreen(screen);
  }

  public static FrontendPlayerDisplay valueOfScreen(List<FrontendPlayerDisplay> displays, VPinScreen screen) {
    if (displays != null) {
      for (FrontendPlayerDisplay display : displays) {
        if (display.getScreen() != null && display.getScreen().equals(screen)) {
          return display;
        }
      }
    }
    return null;
  }

  public String getTechnicalName() {
    return technicalName;
  }

  public void setTechnicalName(String technicalName) {
    this.technicalName = technicalName;
  }

  public int getMonitor() {
    return monitor;
  }

  public void setMonitor(int monitor) {
    this.monitor = monitor;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public VPinScreen getScreen() {
    return screen;
  }

  public void setScreen(VPinScreen screen) {
    this.screen = screen;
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

  public int getRotation() {
    return rotation;
  }

  public void setRotation(int rotation) {
    this.rotation = rotation;
  }

	public boolean isInverted() {
		return inverted;
	}

	public void setInverted(boolean inverted) {
		this.inverted = inverted;
	}

  public boolean isEmbedded() {
    return embedded;
  }

  public void setEmbedded(boolean embedded) {
    this.embedded = embedded;
  }

  public int getContentRotation() {
    return contentRotation;
  }

  public void setContentRotation(int contentRotation) {
    this.contentRotation = contentRotation;
  }

  public TextEditorFile getConfigFile() {
    return configFile;
  }

  public void setConfigFile(TextEditorFile configFile) {
    this.configFile = configFile;
  }

  public String getMissingIniPath() {
    return missingIniPath;
  }

  public void setMissingIniPath(String missingIniPath) {
    this.missingIniPath = missingIniPath;
  }

  public DisplayEditing getEditing() {
    return editing;
  }

  public void setEditing(DisplayEditing editing) {
    this.editing = editing;
  }

  /**
   * Return true if the _x, _y point is within the bounds of that display
   */
  public boolean contains(double _x, double _y) {
    return _x >= getMinX() && _x <= getMaxX() && _y >= getMinY() && _y <= getMaxY();
  }
    
  public int getMinX() {
    return getX();
  }

  public int getMaxX() {
    return getX() + getWidth();
  }

  public int getMinY() {
    return getY();
  }

  public int getMaxY() {
    return getY() + getHeight();
  }
          
  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    FrontendPlayerDisplay display = (FrontendPlayerDisplay) o;
    return Objects.equals(name, display.name);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name);
  }

  @Override
  public String toString() {
    return name + " [" + x + "/" + y + " - " + width + "x" + height + "]";
  }

}
