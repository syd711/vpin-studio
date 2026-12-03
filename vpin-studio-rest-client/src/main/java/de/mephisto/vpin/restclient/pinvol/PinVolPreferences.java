package de.mephisto.vpin.restclient.pinvol;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.apache.commons.io.FilenameUtils;

import java.util.ArrayList;
import java.util.List;

public class PinVolPreferences {
  public static final String SYSTEM = "System";
  /** the default volume of PinVol itself */
  public static final int DEFAULT_VOLUME = 66;

  private List<PinVolTableEntry> tableEntries = new ArrayList<>();
  private int global = 0;
  private int night = 0;
  private int defaultVol = DEFAULT_VOLUME;
  private int ssfDbLimit = 10;

  public int getSsfDbLimit() {
    return ssfDbLimit;
  }

  public void setSsfDbLimit(int ssfDbLimit) {
    this.ssfDbLimit = ssfDbLimit;
  }

  public int getGlobal() {
    return global;
  }

  public void setGlobal(int global) {
    this.global = global;
  }

  public int getNight() {
    return night;
  }

  public void setNight(int night) {
    this.night = night;
  }

  public int getDefaultVol() {
    return defaultVol;
  }

  public void setDefaultVol(int defaultVol) {
    this.defaultVol = defaultVol;
  }

  public List<PinVolTableEntry> getTableEntries() {
    return tableEntries;
  }

  public void setTableEntries(List<PinVolTableEntry> tableEntries) {
    this.tableEntries = tableEntries;
  }

  /**
   * The volume that PinVol uses for everything that is not a known application or table.
   * Without a saved entry, the same defaults as in PinVol are returned.
   */
  @JsonIgnore
  public PinVolTableEntry getSystemVolume() {
    PinVolTableEntry entry = getTableEntry(SYSTEM);
    return entry != null ? entry : createDefaultEntry(SYSTEM);
  }

  /**
   * Returns the values PinVol applies when there is no entry for the given name.
   */
  public PinVolTableEntry createDefaultEntry(String name) {
    PinVolTableEntry entry = new PinVolTableEntry();
    entry.setName(name);
    entry.setPrimaryVolume(defaultVol);
    entry.setSecondaryVolume(defaultVol);
    return entry;
  }

  public PinVolTableEntry getTableEntry(String fileName, boolean vpxGame, boolean fpGame) {
    String key = getKey(fileName, vpxGame, fpGame);
    return getTableEntry(key);
  }

  public PinVolTableEntry getTableEntry(String key) {
    for (PinVolTableEntry tableEntry : tableEntries) {
      if (tableEntry != null && tableEntry.getName() != null && tableEntry.getName().equals(key)) {
        return tableEntry;
      }
    }
    return null;
  }

  public boolean contains(String key) {
    return getTableEntry(key) != null;
  }

  /**
   * Returns the name PinVol uses for the table. PinVol reads it from the window title, "Visual Pinball - [&lt;name&gt;]",
   * and cuts off all closing brackets and asterisks at the end, including those of the table name.
   */
  public static String getKey(String fileName, boolean vpxGame, boolean fpGame) {
    String name = FilenameUtils.getBaseName(String.valueOf(fileName));
    String prefix = "";
    if (vpxGame) {
      prefix = "VP.";
      name = name.replaceAll("[\\]*]+$", "");
    }
    else if (fpGame) {
      prefix = "FP.";
    }

    return prefix + name;
  }
}
