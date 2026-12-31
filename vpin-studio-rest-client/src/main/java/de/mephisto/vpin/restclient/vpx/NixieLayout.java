package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

/**
 * The look of the score displays the Nixie plugin of VPX 10.9 draws, for one table or for all tables of an emulator.
 * Values are null if the layouts use different ones, saving null keeps them.
 */
public class NixieLayout {
  /** the layouts are customized for this table / emulator, otherwise the values are the inherited ones */
  private boolean custom;
  /** the .nix file of the table or the layout folder of the emulator, null if not customized */
  private String path;
  private String dmdStyle;
  private String segmentStyle;
  /** "#RRGGBB", white = the color of the style */
  private String tint;
  /** file name of the glass image */
  private String glassImage;
  /**
   * The plugin that draws the ScoreView. For a table: B2S, Nixie or PUP, null = the setting of the emulator. For all
   * tables: B2S or Nixie, PUP packs can be shown before both, see {@link NixieSettings#isPupFirst()}.
   */
  private String renderer;

  public boolean isCustom() {
    return custom;
  }

  public void setCustom(boolean custom) {
    this.custom = custom;
  }

  @Nullable
  public String getPath() {
    return path;
  }

  public void setPath(@Nullable String path) {
    this.path = path;
  }

  @Nullable
  public String getDmdStyle() {
    return dmdStyle;
  }

  public void setDmdStyle(@Nullable String dmdStyle) {
    this.dmdStyle = dmdStyle;
  }

  @Nullable
  public String getSegmentStyle() {
    return segmentStyle;
  }

  public void setSegmentStyle(@Nullable String segmentStyle) {
    this.segmentStyle = segmentStyle;
  }

  @Nullable
  public String getTint() {
    return tint;
  }

  public void setTint(@Nullable String tint) {
    this.tint = tint;
  }

  @Nullable
  public String getGlassImage() {
    return glassImage;
  }

  public void setGlassImage(@Nullable String glassImage) {
    this.glassImage = glassImage;
  }

  @Nullable
  public String getRenderer() {
    return renderer;
  }

  public void setRenderer(@Nullable String renderer) {
    this.renderer = renderer;
  }
}
