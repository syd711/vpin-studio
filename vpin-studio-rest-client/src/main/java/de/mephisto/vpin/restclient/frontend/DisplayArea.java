package de.mephisto.vpin.restclient.frontend;

/**
 * The area a display can be placed in: a monitor, or the playfield window for embedded windows of VPX.
 */
public class DisplayArea {
  /**
   * The id of the area for windows that are embedded in the playfield window
   */
  public static final int PLAYFIELD = -1;

  private int id;
  private int x;
  private int y;
  private int width;
  private int height;

  public DisplayArea() {
  }

  public DisplayArea(int id, int x, int y, int width, int height) {
    this.id = id;
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
  }

  /**
   * @return the id of the monitor or {@link #PLAYFIELD}
   */
  public int getId() {
    return id;
  }

  public void setId(int id) {
    this.id = id;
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
}
