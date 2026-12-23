package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Nixie plugin of a VPX 10.9 emulator: it draws the DMD and segment displays on the ScoreView.
 */
public class NixieSettings {
  public static final String RENDERER_B2S = "B2S";
  public static final String RENDERER_NIXIE = "Nixie";

  /** styles of the .nix files (vpinball NixieLayoutFile.cpp) */
  public static final List<String> DMD_STYLES = List.of("Auto", "Neon Plasma", "Red LED", "Green LED", "Yellow LED", "Generic Plasma", "Generic LED", "Colorized");
  public static final List<String> SEGMENT_STYLES = List.of("Auto", "Neon Plasma", "Blue VFD", "Green VFD", "Red LED", "Green LED", "Yellow LED", "Generic Plasma", "Generic LED");

  private boolean pluginEnabled;
  private boolean scoreViewEnabled;
  /** false if the layouts of the plugin have not been found, nothing can be changed then */
  private boolean layoutsAvailable;
  private List<String> glassImages = new ArrayList<>();
  /** null without a table */
  private NixieLayout table;
  private NixieLayout global;

  public boolean isPluginEnabled() {
    return pluginEnabled;
  }

  public void setPluginEnabled(boolean pluginEnabled) {
    this.pluginEnabled = pluginEnabled;
  }

  public boolean isScoreViewEnabled() {
    return scoreViewEnabled;
  }

  public void setScoreViewEnabled(boolean scoreViewEnabled) {
    this.scoreViewEnabled = scoreViewEnabled;
  }

  public boolean isLayoutsAvailable() {
    return layoutsAvailable;
  }

  public void setLayoutsAvailable(boolean layoutsAvailable) {
    this.layoutsAvailable = layoutsAvailable;
  }

  public List<String> getGlassImages() {
    return glassImages;
  }

  public void setGlassImages(List<String> glassImages) {
    this.glassImages = glassImages;
  }

  @Nullable
  public NixieLayout getTable() {
    return table;
  }

  public void setTable(@Nullable NixieLayout table) {
    this.table = table;
  }

  public NixieLayout getGlobal() {
    return global;
  }

  public void setGlobal(NixieLayout global) {
    this.global = global;
  }
}
