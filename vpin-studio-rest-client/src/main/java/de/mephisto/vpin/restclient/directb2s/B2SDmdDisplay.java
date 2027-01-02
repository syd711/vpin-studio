package de.mephisto.vpin.restclient.directb2s;

/**
 * A DMD placed on a backglass for the B2S plugin of VPX 10.9 (a {@code <Displays><DMD>} element). The position is in
 * pixels of the image it is placed on, from the top left: the DMD image (ScoreView) or the backglass image.
 */
public class B2SDmdDisplay {

  /** the index of a DMD that is not in the file yet */
  public static final int NEW = -1;

  private int index = NEW;
  private boolean scoreView;
  private int x;
  private int y;
  private int width;
  private int height;
  private boolean estimated;
  private boolean uncertain;

  public B2SDmdDisplay() {
  }

  public B2SDmdDisplay(int index, boolean scoreView, int x, int y, int width, int height) {
    this.index = index;
    this.scoreView = scoreView;
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
  }

  /**
   * @return the position of the element in the file, {@link #NEW} for an added DMD
   */
  public int getIndex() {
    return index;
  }

  public void setIndex(int index) {
    this.index = index;
  }

  /**
   * @return true for the DMD image shown on the ScoreView, false for the backglass image
   */
  public boolean isScoreView() {
    return scoreView;
  }

  public void setScoreView(boolean scoreView) {
    this.scoreView = scoreView;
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

  /**
   * @return true if the position should be checked, until it is saved by the user: the DMD area was not detected and the
   * DMD has only been centered on the image, or the detected area is {@link #isUncertain()}
   */
  public boolean isEstimated() {
    return estimated;
  }

  public void setEstimated(boolean estimated) {
    this.estimated = estimated;
  }

  /**
   * @return true for an estimated position on a dark area without clear edges, it may be a part of the artwork
   */
  public boolean isUncertain() {
    return uncertain;
  }

  public void setUncertain(boolean uncertain) {
    this.uncertain = uncertain;
  }

  @Override
  public String toString() {
    return (scoreView ? "ScoreView" : "Backglass") + "[" + index + ": " + x + "," + y + " " + width + "x" + height + "]";
  }
}
