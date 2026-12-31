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
  public static final String RENDERER_PUP = "PUP";

  /** styles of the .nix files (vpinball NixieLayoutFile.cpp) */
  public static final List<String> DMD_STYLES = List.of("Auto", "Neon Plasma", "Red LED", "Green LED", "Yellow LED", "Generic Plasma", "Generic LED", "Colorized");
  public static final List<String> SEGMENT_STYLES = List.of("Auto", "Neon Plasma", "Blue VFD", "Green VFD", "Red LED", "Green LED", "Yellow LED", "Generic Plasma", "Generic LED");

  private boolean pluginEnabled;
  private boolean scoreViewEnabled;
  private boolean pupPluginEnabled;
  /** all tables: PUP packs that use the ScoreView are shown before B2S and Nixie */
  private boolean pupFirst;
  /** false if the layouts of the plugin have not been found, nothing can be changed then */
  private boolean layoutsAvailable;
  private List<String> glassImages = new ArrayList<>();
  /** null without a table */
  private NixieLayout table;
  private NixieLayout global;
  /** the displays of the .nix file of the table, a suggestion if there is no file, null if it can't be edited */
  private NixieTableLayout tableLayout;
  /** the table has a .nix file that can be edited */
  private boolean tableLayoutCustom;
  /** false if the .nix file of the table has several layouts or different displays */
  private boolean tableLayoutEditable;
  /** the layouts that can be edited: the current one or the best one for the table first, then all other ones */
  private List<NixieTableLayout> tableLayouts = new ArrayList<>();
  /** the displays of the ROM of the table, null if they are not known */
  private NixieRomDisplays romDisplays;
  /** the table has a .nix file, but no layout for the displays of its ROM: Nixie draws nothing */
  private boolean tableLayoutMismatch;
  /** marked as LCD table, or detected by its .nix file */
  private boolean lcdTable;
  /** the .nix file of the table has been made for its display, B2S should not draw the ScoreView */
  private boolean ownLayout;

  public boolean isPupPluginEnabled() {
    return pupPluginEnabled;
  }

  public void setPupPluginEnabled(boolean pupPluginEnabled) {
    this.pupPluginEnabled = pupPluginEnabled;
  }

  public boolean isPupFirst() {
    return pupFirst;
  }

  public void setPupFirst(boolean pupFirst) {
    this.pupFirst = pupFirst;
  }

  public List<NixieTableLayout> getTableLayouts() {
    return tableLayouts;
  }

  public void setTableLayouts(List<NixieTableLayout> tableLayouts) {
    this.tableLayouts = tableLayouts;
  }

  @Nullable
  public NixieRomDisplays getRomDisplays() {
    return romDisplays;
  }

  public void setRomDisplays(@Nullable NixieRomDisplays romDisplays) {
    this.romDisplays = romDisplays;
  }

  public boolean isTableLayoutMismatch() {
    return tableLayoutMismatch;
  }

  public void setTableLayoutMismatch(boolean tableLayoutMismatch) {
    this.tableLayoutMismatch = tableLayoutMismatch;
  }

  @Nullable
  public NixieTableLayout getTableLayout() {
    return tableLayout;
  }

  public void setTableLayout(NixieTableLayout tableLayout) {
    this.tableLayout = tableLayout;
  }

  public boolean isTableLayoutCustom() {
    return tableLayoutCustom;
  }

  public void setTableLayoutCustom(boolean tableLayoutCustom) {
    this.tableLayoutCustom = tableLayoutCustom;
  }

  public boolean isTableLayoutEditable() {
    return tableLayoutEditable;
  }

  public void setTableLayoutEditable(boolean tableLayoutEditable) {
    this.tableLayoutEditable = tableLayoutEditable;
  }

  public boolean isLcdTable() {
    return lcdTable;
  }

  public void setLcdTable(boolean lcdTable) {
    this.lcdTable = lcdTable;
  }

  public boolean isOwnLayout() {
    return ownLayout;
  }

  public void setOwnLayout(boolean ownLayout) {
    this.ownLayout = ownLayout;
  }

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
