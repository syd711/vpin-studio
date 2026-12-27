package de.mephisto.vpin.restclient.vpx;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jspecify.annotations.Nullable;

/**
 * The windows that can show a DMD for a VPX 10.9 emulator: the ScoreView of VPX and the ones of the legacy components,
 * which are only opened for tables whose DMD is not drawn by the plugins of VPX.
 */
public class DmdWindows {
  /** ScoreViewOutput of the VPinballX.ini, the ini of a table overrides it */
  public static final int OUTPUT_DISABLED = 0;
  public static final int OUTPUT_FLOATING = 1;
  public static final int OUTPUT_EMBEDDED = 2;
  /** the table uses the value of all tables */
  public static final int INHERITED = -1;

  public enum Target {
    /** ScoreView of all tables of the emulator: {@code OUTPUT_*} */
    ScoreView,
    /** ScoreView of the table: {@code OUTPUT_*} or {@link #INHERITED} */
    TableScoreView,
    /** VPinMAME window of the ROM: 0 or 1 */
    VPinMame,
    /** virtual DMD of freezy (dmdext) of the table: 0 or 1 */
    VirtualDmd
  }

  private int scoreViewOutput;
  private Integer tableScoreViewOutput;
  private String rom;
  private Boolean vpinMameWindow;
  private Boolean virtualDmd;
  private boolean legacyVPinMameUsed;
  private boolean legacyFlexDmdUsed;

  public int getScoreViewOutput() {
    return scoreViewOutput;
  }

  public void setScoreViewOutput(int scoreViewOutput) {
    this.scoreViewOutput = scoreViewOutput;
  }

  /** null without a table, {@link #INHERITED} if the table does not override the value */
  @Nullable
  public Integer getTableScoreViewOutput() {
    return tableScoreViewOutput;
  }

  public void setTableScoreViewOutput(@Nullable Integer tableScoreViewOutput) {
    this.tableScoreViewOutput = tableScoreViewOutput;
  }

  /** the ROM name VPinMAME stores its settings with */
  @Nullable
  public String getRom() {
    return rom;
  }

  public void setRom(@Nullable String rom) {
    this.rom = rom;
  }

  /** null if the table does not use the legacy VPinMAME */
  @Nullable
  public Boolean getVpinMameWindow() {
    return vpinMameWindow;
  }

  public void setVpinMameWindow(@Nullable Boolean vpinMameWindow) {
    this.vpinMameWindow = vpinMameWindow;
  }

  /** null if the table does not use the DmdDevice.dll of freezy */
  @Nullable
  public Boolean getVirtualDmd() {
    return virtualDmd;
  }

  public void setVirtualDmd(@Nullable Boolean virtualDmd) {
    this.virtualDmd = virtualDmd;
  }

  /** false without a table and if the PinMAME plugin of VPX runs the ROM, which ignores the settings of VPinMAME */
  public boolean isLegacyVPinMameUsed() {
    return legacyVPinMameUsed;
  }

  public void setLegacyVPinMameUsed(boolean legacyVPinMameUsed) {
    this.legacyVPinMameUsed = legacyVPinMameUsed;
  }

  /** false without a table and if the table has no FlexDMD or uses the FlexDMD plugin of VPX */
  public boolean isLegacyFlexDmdUsed() {
    return legacyFlexDmdUsed;
  }

  public void setLegacyFlexDmdUsed(boolean legacyFlexDmdUsed) {
    this.legacyFlexDmdUsed = legacyFlexDmdUsed;
  }

  /** the DmdDevice.dll of freezy and its DmdDevice.ini are only used by the legacy VPinMAME and FlexDMD */
  @JsonIgnore
  public boolean isDmdDeviceUsed() {
    return legacyVPinMameUsed || legacyFlexDmdUsed;
  }
}
