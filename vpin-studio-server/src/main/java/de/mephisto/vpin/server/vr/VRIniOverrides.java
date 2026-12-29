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
 * meantime is kept. Overridden values and other VR and graphics settings (see {@link VRIniSettings}) that were changed
 * during the VR session are written back to the VR ini.
 */
public class VRIniOverrides {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  static final String VR_SECTION = VRIniSettings.VR_SECTION;
  static final String VR_KEY = VRIniSettings.VR_KEY;
  private static final String PROFILE_SECTION = "Global";
  private static final String PROFILE_KEY = "ProfileName";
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
   * @param source         the VR ini, it may not exist (yet), null if there is none
   * @param sourceModified the last modified date of the VR ini when its values were applied, 0 if it did not exist
   * @param desktop        the VR and graphics settings of the desktop, null in entries of older versions
   */
  public record Entry(String ini, @Nullable String source, long sourceModified, List<IniValue> overrides,
                      @Nullable Map<String, Map<String, String>> desktop) {
  }

  private final File journalFile;

  public VRIniOverrides(@NonNull File journalFile) {
    this.journalFile = journalFile;
  }

  /**
   * Sets the VR values, the ones of an older version of the VR ini are reverted before.
   *
   * @param source the VR ini, null if there is none. If it does not exist, it is created for the settings changed in VR.
   * @return true if the VR values are set afterwards
   */
  public synchronized boolean apply(@NonNull File ini, @Nullable File source) {
    File vrIni = source != null ? source.getAbsoluteFile() : null;
    boolean vrIniExists = vrIni != null && vrIni.isFile();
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
      Map<String, Map<String, String>> desktop = VpxIni.readSections(ini);
      List<IniValue> overrides = createOverrides(desktop, vrIniExists ? VpxIni.readSections(vrIni) : Map.of());
      //written first, so that the values can be restored after a crash
      List<Entry> entries = readJournal();
      entries.add(new Entry(ini.getAbsolutePath(), vrIni != null ? vrIni.getPath() : null, vrIniExists ? vrIni.lastModified() : 0, overrides, VRIniSettings.collect(desktop)));
      writeJournal(entries);
      setValues(ini, overrides, true);
      LOG.info("[VR ini values] Set {} VR value(s) in {}{}", overrides.size(), ini.getAbsolutePath(), vrIniExists ? " from " + vrIni : "");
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
        Map<String, Map<String, String>> current = VpxIni.readSections(ini);
        List<IniValue> changes = findChanges(entry, current);
        saveChanges(entry, current);
        //without a VR ini to save them, the changes stay in the VPinballX.ini
        if (!changes.isEmpty() && saveNewValues(entry, changes)) {
          setValues(ini, changes, false);
        }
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
    return entry != null && entry.source() != null && entry.sourceModified() > 0 ? new File(entry.source()) : null;
  }

  /**
   * @return true if there are VR values that could not be reverted
   */
  public synchronized boolean hasActive() {
    return !readJournal().isEmpty();
  }

  /**
   * With a profile name, VPX reads the ini {@code <table><profile>.ini} of a table instead of {@code <table>.ini}, so the
   * VR ini of a table is used without renaming files.
   *
   * @param profile the profile name for the table that is started next, null for the one of the desktop
   * @return true if VPX uses the given profile
   */
  public synchronized boolean setTableProfile(@NonNull File ini, @Nullable String profile) {
    Entry entry = find(ini);
    if (entry == null || !ini.isFile()) {
      return false;
    }
    try {
      IniValue override = entry.overrides().stream().filter(VRIniOverrides::isProfileName).findFirst().orElse(null);
      if (profile == null && override == null) {
        return true;
      }
      String current = getValue(VpxIni.readSections(ini), PROFILE_SECTION, PROFILE_KEY);
      String original = override != null ? override.original() : current;
      IniValue updated = new IniValue(PROFILE_SECTION, PROFILE_KEY, original, profile);

      List<IniValue> overrides = new ArrayList<>(entry.overrides());
      overrides.removeIf(VRIniOverrides::isProfileName);
      if (profile != null) {
        overrides.add(updated);
        replace(entry, overrides);
        setValues(ini, List.of(updated), true);
      }
      else {
        setValues(ini, List.of(updated), false);
        replace(entry, overrides);
      }
      LOG.info("[VR ini values] Set the profile \"{}\" in {}", profile != null ? profile : original, ini.getAbsolutePath());
      return true;
    }
    catch (Exception e) {
      LOG.error("[VR ini values] Failed to set the profile in {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * @return the profile name of the desktop, empty string or null if there is none
   */
  @Nullable
  public synchronized String getDesktopProfile(@NonNull File ini, @Nullable String current) {
    Entry entry = find(ini);
    if (entry != null) {
      for (IniValue override : entry.overrides()) {
        if (isProfileName(override) && override.applied().equals(current)) {
          return override.original() == null || override.original().isBlank() ? null : override.original().trim();
        }
      }
    }
    return current;
  }

  /**
   * The current VR settings, to be saved as VR ini: while the VR values are set the ones that are different from the
   * desktop, otherwise all VR and graphics settings that have a value.
   */
  @NonNull
  public synchronized Map<String, Map<String, String>> getCurrentSettings(@NonNull File ini) throws IOException {
    Map<String, Map<String, String>> current = VpxIni.readSections(ini);
    Entry entry = find(ini);
    if (entry == null) {
      Map<String, Map<String, String>> result = VRIniSettings.collect(current);
      if (VR_AUTODETECT.equals(getValue(current, VR_SECTION, VR_KEY))) {
        result.computeIfAbsent(VR_SECTION, s -> new LinkedHashMap<>()).put(VR_KEY, VR_AUTODETECT);
      }
      return result;
    }
    Map<String, Map<String, String>> result = new LinkedHashMap<>();
    for (IniValue override : entry.overrides()) {
      String value = getValue(current, override.section(), override.key());
      boolean vrOn = VR_KEY.equalsIgnoreCase(override.key()) && !VR_AUTODETECT.equals(value);
      if (value != null && !value.isEmpty() && !isProfileName(override) && !vrOn) {
        result.computeIfAbsent(override.section(), s -> new LinkedHashMap<>()).put(override.key(), value);
      }
    }
    for (IniValue change : findChanges(entry, current)) {
      result.computeIfAbsent(change.section(), s -> new LinkedHashMap<>()).put(change.key(), change.applied());
    }
    return result;
  }

  /**
   * Replaces the VR and graphics settings of the VR ini, its other settings are kept.
   */
  public static void writeSettings(@NonNull File vrIni, @NonNull Map<String, Map<String, String>> settings) throws IOException {
    if (vrIni.isFile()) {
      for (Map.Entry<String, Map<String, String>> section : VpxIni.readSections(vrIni).entrySet()) {
        List<String> obsolete = section.getValue().keySet().stream()
            .filter(key -> VRIniSettings.isVRSetting(section.getKey(), key) && getValue(settings, section.getKey(), key) == null)
            .toList();
        if (!obsolete.isEmpty()) {
          VpxIni.removeValues(vrIni, section.getKey(), obsolete);
        }
      }
      for (Map.Entry<String, Map<String, String>> section : settings.entrySet()) {
        VpxIni.setValues(vrIni, section.getKey(), section.getValue());
      }
      return;
    }
    StringBuilder text = new StringBuilder();
    settings.forEach((section, values) -> {
      text.append(text.isEmpty() ? "" : "\r\n").append("[").append(section).append("]\r\n");
      values.forEach((key, value) -> text.append(key).append(" = ").append(value).append("\r\n"));
    });
    FileUtils.writeStringToFile(vrIni, text.toString(), StandardCharsets.UTF_8);
  }

  /**
   * For the VPinballX.ini of VPX 10.8, which is replaced: VR must be enabled in the VR version, autodetect is kept.
   */
  public static void enableVR(@NonNull File vrIni) throws IOException {
    if (!VR_AUTODETECT.equals(getValue(VpxIni.readSections(vrIni), VR_SECTION, VR_KEY))) {
      VpxIni.setValues(vrIni, VR_SECTION, Map.of(VR_KEY, VR_ON));
    }
  }

  private static boolean isProfileName(@NonNull IniValue value) {
    return PROFILE_SECTION.equalsIgnoreCase(value.section()) && PROFILE_KEY.equalsIgnoreCase(value.key());
  }

  /**
   * The VR and graphics settings that were changed since the VR values were set, without the overridden ones.
   */
  @NonNull
  private static List<IniValue> findChanges(@NonNull Entry entry, @NonNull Map<String, Map<String, String>> current) {
    List<IniValue> result = new ArrayList<>();
    if (entry.desktop() == null) {
      return result;
    }
    VRIniSettings.collect(current).forEach((section, values) -> values.forEach((key, value) -> {
      String original = getValue(entry.desktop(), section, key);
      boolean overridden = entry.overrides().stream().anyMatch(o -> o.section().equalsIgnoreCase(section) && o.key().equalsIgnoreCase(key));
      if (!overridden && !VRIniSettings.isSameValue(value, original)) {
        result.add(new IniValue(section, key, original, value));
      }
    }));
    return result;
  }

  /**
   * @return true if the settings are saved in the VR ini, so that the desktop values can be restored
   */
  private static boolean saveNewValues(@NonNull Entry entry, @NonNull List<IniValue> changes) {
    if (entry.source() == null) {
      return false;
    }
    File source = new File(entry.source());
    if (!source.isFile() && entry.sourceModified() > 0) {
      //deleted by the user in the meantime
      return false;
    }
    try {
      Map<String, Map<String, String>> values = new LinkedHashMap<>();
      changes.forEach(c -> values.computeIfAbsent(c.section(), s -> new LinkedHashMap<>()).put(c.key(), c.applied()));
      if (source.isFile()) {
        for (Map.Entry<String, Map<String, String>> section : values.entrySet()) {
          VpxIni.setValues(source, section.getKey(), section.getValue());
        }
      }
      else {
        writeSettings(source, values);
      }
      LOG.info("[VR ini values] Saved {} setting(s) changed in VR in {}", changes.size(), source.getAbsolutePath());
      return true;
    }
    catch (Exception e) {
      LOG.error("[VR ini values] Failed to save the settings changed in VR in {}: {}", source.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  private void replace(@NonNull Entry entry, @NonNull List<IniValue> overrides) throws IOException {
    List<Entry> entries = readJournal();
    entries.replaceAll(e -> e.ini().equals(entry.ini()) ? new Entry(e.ini(), e.source(), e.sourceModified(), overrides, e.desktop()) : e);
    writeJournal(entries);
  }

  @NonNull
  private static List<IniValue> createOverrides(@NonNull Map<String, Map<String, String>> desktop, @NonNull Map<String, Map<String, String>> vr) {
    List<IniValue> result = new ArrayList<>();
    //VR stays off with the default value, also a VR ini that was copied from the desktop has it
    String vrMode = getValue(vr, VR_SECTION, VR_KEY);
    result.add(new IniValue(VR_SECTION, VR_KEY, getValue(desktop, VR_SECTION, VR_KEY), VR_AUTODETECT.equals(vrMode) ? VR_AUTODETECT : VR_ON));

    vr.forEach((section, values) -> values.forEach((key, value) -> {
      //VPX writes all settings, the ones without a value are not set
      //the profile name is set per table, see setTableProfile()
      if (value.isEmpty() || (PROFILE_SECTION.equalsIgnoreCase(section) && PROFILE_KEY.equalsIgnoreCase(key)) || IGNORED_SECTIONS.contains(section.toLowerCase()) || (VR_SECTION.equalsIgnoreCase(section) && VR_KEY.equalsIgnoreCase(key))) {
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
    return source.getPath().equalsIgnoreCase(entry.source()) && (source.isFile() ? source.lastModified() : 0) == entry.sourceModified();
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
