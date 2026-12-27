package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The layout file (.nix) of a table with a DMD, a video screen or the segment displays of the table on the ScoreView,
 * drawn by the Nixie plugin of VPX 10.9.
 */
public class NixieTableLayout {
  public static final String STYLE_LCD = "LCD";
  public static final String STYLE_CRT = "CRT";
  /** the styles of video displays, all other ones ({@link NixieSettings#DMD_STYLES}) are for DMDs */
  public static final List<String> SCREEN_STYLES = List.of(STYLE_LCD, STYLE_CRT);
  public static final int MAX_SIZE = 10000;
  /** {@link #template} for the segment displays of the ROM, if the plugin has no layout for them */
  public static final String TEMPLATE_ROM = "rom";

  /** null if the segment displays have different styles, they are kept then */
  private String style = STYLE_LCD;
  /** the size of the display source, Nixie only uses the layout if the aspect ratio is exactly the same.
   * For segment displays only the aspect ratio of the area they need, it can't be changed. */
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
  /** all segment displays, moved and resized together, empty for a DMD or video screen */
  private List<NixieSegmentDisplay> segmentDisplays = new ArrayList<>();
  /**
   * The layout file of the plugin the displays are copied from (with their glass), or {@link #TEMPLATE_ROM}. Null for the
   * displays of the current file, or a plain display if there is none.
   */
  private String template;
  /** the display is not the default one of the table, e.g. the one of another plugin */
  private boolean customSource;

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

  /** no getter, it is not part of the JSON */
  public boolean hasSegments() {
    return !segmentDisplays.isEmpty();
  }

  /** @return true if the display hides the whole background */
  public boolean fillsLayout() {
    return displayWidth >= width && displayHeight >= height;
  }

  public List<NixieSegmentDisplay> getSegmentDisplays() {
    return segmentDisplays;
  }

  public void setSegmentDisplays(List<NixieSegmentDisplay> segmentDisplays) {
    this.segmentDisplays = segmentDisplays;
  }

  @Nullable
  public String getTemplate() {
    return template;
  }

  public void setTemplate(@Nullable String template) {
    this.template = template;
  }

  public boolean isCustomSource() {
    return customSource;
  }

  public void setCustomSource(boolean customSource) {
    this.customSource = customSource;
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
