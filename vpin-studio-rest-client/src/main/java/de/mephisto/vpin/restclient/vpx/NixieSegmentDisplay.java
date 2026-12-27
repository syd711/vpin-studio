package de.mephisto.vpin.restclient.vpx;

/**
 * A segment display of a layout file (.nix), the bounds are relative (0..1) to the area of all segment displays.
 */
public class NixieSegmentDisplay {
  /** the index of the display of the ROM */
  private int id;
  /** the number of digits */
  private int elements;
  private double x;
  private double y;
  private double width;
  private double height;

  public int getId() {
    return id;
  }

  public void setId(int id) {
    this.id = id;
  }

  public int getElements() {
    return elements;
  }

  public void setElements(int elements) {
    this.elements = elements;
  }

  public double getX() {
    return x;
  }

  public void setX(double x) {
    this.x = x;
  }

  public double getY() {
    return y;
  }

  public void setY(double y) {
    this.y = y;
  }

  public double getWidth() {
    return width;
  }

  public void setWidth(double width) {
    this.width = width;
  }

  public double getHeight() {
    return height;
  }

  public void setHeight(double height) {
    this.height = height;
  }
}
