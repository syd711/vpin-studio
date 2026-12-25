package de.mephisto.vpin.server.vr;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Enables VR in the VPinballX.ini of VPX 10.9+ while the VR mode is active. The file is not replaced: it also has the
 * plugins, windows and input mappings, which would differ between the VR mode and the desktop otherwise.
 * <p>
 * Only {@code [PlayerVR] AskToTurnOn} and the values of the optional VR ini (resources/vr/&lt;emulatorId&gt;/) are set.
 * The replaced values are recorded in a journal and restored afterwards, everything else VPX or the Studio changed in the
 * meantime is kept. Overridden values that were changed during the VR session are written back to the VR ini.
 */
public class VRIniOverrides {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  static final String VR_SECTION = "PlayerVR";
  /**
   * 0: always use VR, VPX asks to retry if there is no headset, 1: use VR if a headset is found, 2: never (default)
   */
  static final String VR_KEY = "AskToTurnOn";
  private static final String VR_ON = "0";
  private static final String VR_AUTODETECT = "1";

  /**
   * Written by VPX for the file itself, no settings
   */
  private static final Set<String> IGNORED_SECTIONS = Set.of("version", "recentdir");

  /**
   * @param original the value to restore, empty if the key had no value, null if there was no such key
   */
  public record IniValue(String section, String key, @Nullable String original, String applied) {
  }

  /**
   * @param source         the VR ini, null if there is none
   * @param sourceModified the last modified date of the VR ini when its values were applied
   */
  public record Entry(String ini, @Nullable String source, long sourceModified, List<IniValue> overrides) {
  }

  private final File journalFile;

  public VRIniOverrides(@NonNull File journalFile) {
    this.journalFile = journalFile;
  }

  /**
   * Sets the VR values, the ones of an older version of the VR ini are reverted before.
   *
   * @param source the VR ini, null if there is none
   * @return true if the VR values are set afterwards
   */
  public synchronized boolean apply(@NonNull File ini, @Nullable File source) {
    File vrIni = source != null && source.isFile() ? source.getAbsoluteFile() : null;
    if (!ini.isFile()) {
      LOG.warn("[VR ini values] VR can not be enabled, {} does not exist. Start VPX once to create it.", ini.getAbsolutePath());
      return false;
    }
    Entry entry = find(ini);
    if (entry != null) {
      if (isUpToDate(entry, vrIni)) {
        return true;
      }
      if (!revert(ini)) {
        return false;
      }
    }

    try {
      List<IniValue> overrides = createOverrides(VpxIni.readSections(ini), vrIni != null ? VpxIni.readSections(vrIni) : Map.of());
      //written first, so that the values can be restored after a crash
      List<Entry> entries = readJournal();
      entries.add(new Entry(ini.getAbsolutePath(), vrIni != null ? vrIni.getPath() : null, vrIni != null ? vrIni.lastModified() : 0, overrides));
      writeJournal(entries);
      setValues(ini, overrides, true);
      LOG.info("[VR ini values] Set {} VR value(s) in {}{}", overrides.size(), ini.getAbsolutePath(), vrIni != null ? " from " + vrIni : "");
      return true;
    }
    catch (Exception e) {
      LOG.error("[VR ini values] Failed to set the VR values in {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
      revert(ini);
      return false;
    }
  }

  /**
   * Restores the desktop values.
   *
   * @return true if there are no VR values afterwards
   */
  public synchronized boolean revert(@NonNull File ini) {
    Entry entry = find(ini);
    if (entry == null) {
      return true;
    }
    try {
      if (ini.isFile()) {
        saveChanges(entry, VpxIni.readSections(ini));
        setValues(ini, entry.overrides(), false);
        LOG.info("[VR ini values] Restored {} desktop value(s) in {}", entry.overrides().size(), ini.getAbsolutePath());
      }
      List<Entry> entries = readJournal();
      entries.removeIf(e -> isSame(e, ini));
      writeJournal(entries);
      return true;
    }
    catch (Exception e) {
      LOG.error("[VR ini values] Failed to restore the desktop values in {}, trying again later: {}", ini.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  public synchronized void revertAll() {
    for (Entry entry : readJournal()) {
      revert(new File(entry.ini()));
    }
  }

  public synchronized boolean isApplied(@NonNull File ini) {
    return find(ini) != null;
  }

  /**
   * @return the VR ini whose values are set, null if there is none
   */
  @Nullable
  public synchronized File getActiveSource(@NonNull File ini) {
    Entry entry = find(ini);
    return entry != null && entry.source() != null ? new File(entry.source()) : null;
  }

  @NonNull
  private static List<IniValue> createOverrides(@NonNull Map<String, Map<String, String>> desktop, @NonNull Map<String, Map<String, String>> vr) {
    List<IniValue> result = new ArrayList<>();
    //VR stays off with the default value, also a VR ini that was copied from the desktop has it
    String vrMode = getValue(vr, VR_SECTION, VR_KEY);
    result.add(new IniValue(VR_SECTION, VR_KEY, getValue(desktop, VR_SECTION, VR_KEY), VR_AUTODETECT.equals(vrMode) ? VR_AUTODETECT : VR_ON));

    vr.forEach((section, values) -> values.forEach((key, value) -> {
      //VPX writes all settings, the ones without a value are not set
      if (value.isEmpty() || IGNORED_SECTIONS.contains(section.toLowerCase()) || (VR_SECTION.equalsIgnoreCase(section) && VR_KEY.equalsIgnoreCase(key))) {
        return;
      }
      String original = getValue(desktop, section, key);
      if (!value.equals(original)) {
        result.add(new IniValue(section, key, original, value));
      }
    }));
    return result;
  }

  /**
   * @param vr true to set the VR values, false to restore the original ones
   */
  private static void setValues(@NonNull File ini, @NonNull List<IniValue> overrides, boolean vr) throws IOException {
    Map<String, Map<String, String>> values = new LinkedHashMap<>();
    Map<String, List<String>> added = new LinkedHashMap<>();
    for (IniValue override : overrides) {
      String value = vr ? override.applied() : override.original();
      if (value != null) {
        values.computeIfAbsent(override.section(), s -> new LinkedHashMap<>()).put(override.key(), value);
      }
      else {
        added.computeIfAbsent(override.section(), s -> new ArrayList<>()).add(override.key());
      }
    }
    for (Map.Entry<String, Map<String, String>> section : values.entrySet()) {
      VpxIni.setValues(ini, section.getKey(), section.getValue());
    }
    for (Map.Entry<String, List<String>> section : added.entrySet()) {
      VpxIni.removeValues(ini, section.getKey(), section.getValue());
    }
  }

  /**
   * Keeps the overridden values the user changed in VR, e.g. the room position, in the VR ini.
   */
  private static void saveChanges(@NonNull Entry entry, @NonNull Map<String, Map<String, String>> current) throws IOException {
    File source = entry.source() != null ? new File(entry.source()) : null;
    if (source == null || !source.isFile()) {
      return;
    }
    Map<String, Map<String, String>> sourceValues = VpxIni.readSections(source);
    for (IniValue override : entry.overrides()) {
      String value = getValue(current, override.section(), override.key());
      //only values that still have the applied value in the VR ini, it may have been edited in the meantime
      if (value != null && !value.isEmpty() && !value.equals(override.applied())
          //the VR values were never set, or already restored
          && !value.equals(override.original())
          && override.applied().equals(getValue(sourceValues, override.section(), override.key()))) {
        VpxIni.setValues(source, override.section(), Map.of(override.key(), value));
      }
    }
  }

  @Nullable
  private static String getValue(@NonNull Map<String, Map<String, String>> sections, @NonNull String section, @NonNull String key) {
    for (Map.Entry<String, Map<String, String>> entry : sections.entrySet()) {
      if (entry.getKey().equalsIgnoreCase(section)) {
        Map<String, String> values = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        values.putAll(entry.getValue());
        return values.get(key);
      }
    }
    return null;
  }

  private static boolean isUpToDate(@NonNull Entry entry, @Nullable File source) {
    if (source == null) {
      return entry.source() == null;
    }
    return source.getPath().equalsIgnoreCase(entry.source()) && source.lastModified() == entry.sourceModified();
  }

  private static boolean isSame(@NonNull Entry entry, @NonNull File ini) {
    return new File(entry.ini()).equals(ini.getAbsoluteFile());
  }

  @Nullable
  private Entry find(@NonNull File ini) {
    return readJournal().stream().filter(e -> isSame(e, ini)).findFirst().orElse(null);
  }

  //------------------------------------- Journal ---------------------------------------------------------------------

  @NonNull
  private List<Entry> readJournal() {
    if (journalFile.isFile()) {
      try {
        String json = FileUtils.readFileToString(journalFile, StandardCharsets.UTF_8);
        return new ArrayList<>(Arrays.asList(JsonSettings.objectMapper.readValue(json, Entry[].class)));
      }
      catch (Exception e) {
        LOG.error("[VR ini values] Failed to read the journal {}: {}", journalFile.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return new ArrayList<>();
  }

  private void writeJournal(@NonNull List<Entry> entries) throws IOException {
    if (entries.isEmpty()) {
      if (journalFile.exists() && !journalFile.delete()) {
        throw new IOException("Failed to delete " + journalFile.getAbsolutePath());
      }
      return;
    }
    FileUtils.writeStringToFile(journalFile, JsonSettings.objectMapper.writeValueAsString(entries), StandardCharsets.UTF_8);
  }
}
