package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The layout file (.nix) of a table with a single display on the ScoreView, drawn by the Nixie plugin of VPX 10.9.
 */
public class NixieTableLayout {
  public static final String STYLE_LCD = "LCD";
  public static final String STYLE_CRT = "CRT";
  /** the styles of video displays, all other ones ({@link NixieSettings#DMD_STYLES}) are for DMDs */
  public static final List<String> SCREEN_STYLES = List.of(STYLE_LCD, STYLE_CRT);
  public static final int MAX_SIZE = 10000;

  private String style = STYLE_LCD;
  /** the size of the display source, Nixie only uses the layout if the aspect ratio is exactly the same */
  private int sourceWidth;
  private int sourceHeight;
  /** the size of the layout, it is fitted into the ScoreView window */
  private int width;
  private int height;
  /** the bounds of the display on the layout, from the top left */
  private int displayX;
  private int displayY;
  private int displayWidth;
  private int displayHeight;
  /** the path of the background image as written in the file, null if there is none */
  private String backgroundImage;
  /** a new background image (Base64) to save, {@link #backgroundImage} is the name of the selected file then */
  private String backgroundImageData;

  /** a display that fills the whole layout */
  public static NixieTableLayout of(int width, int height, String style) {
    NixieTableLayout layout = new NixieTableLayout();
    layout.setStyle(style);
    layout.setSourceWidth(width);
    layout.setSourceHeight(height);
    layout.setWidth(width);
    layout.setHeight(height);
    layout.setDisplayWidth(width);
    layout.setDisplayHeight(height);
    return layout;
  }

  public String getStyle() {
    return style;
  }

  public void setStyle(String style) {
    this.style = style;
  }

  public int getSourceWidth() {
    return sourceWidth;
  }

  public void setSourceWidth(int sourceWidth) {
    this.sourceWidth = sourceWidth;
  }

  public int getSourceHeight() {
    return sourceHeight;
  }

  public void setSourceHeight(int sourceHeight) {
    this.sourceHeight = sourceHeight;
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

  public int getDisplayX() {
    return displayX;
  }

  public void setDisplayX(int displayX) {
    this.displayX = displayX;
  }

  public int getDisplayY() {
    return displayY;
  }

  public void setDisplayY(int displayY) {
    this.displayY = displayY;
  }

  public int getDisplayWidth() {
    return displayWidth;
  }

  public void setDisplayWidth(int displayWidth) {
    this.displayWidth = displayWidth;
  }

  public int getDisplayHeight() {
    return displayHeight;
  }

  public void setDisplayHeight(int displayHeight) {
    this.displayHeight = displayHeight;
  }

  @Nullable
  public String getBackgroundImage() {
    return backgroundImage;
  }

  public void setBackgroundImage(@Nullable String backgroundImage) {
    this.backgroundImage = backgroundImage;
  }

  @Nullable
  public String getBackgroundImageData() {
    return backgroundImageData;
  }

  public void setBackgroundImageData(@Nullable String backgroundImageData) {
    this.backgroundImageData = backgroundImageData;
  }
}
