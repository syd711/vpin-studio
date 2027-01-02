package de.mephisto.vpin.server.achievements.scoreserver;

import de.mephisto.vpin.commons.utils.AtomicFileWriter;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.server.vpx.VpxLaunchOptions;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal text edits of VPinballX.ini (plugin sections, display renderer priorities), the rest of the file (comments,
 * order, line endings) is left as it is.
 */
public class VpxIni {
  public static final String INI = "VPinballX.ini";
  private static final Pattern ENABLE = Pattern.compile("^\\s*enable\\s*=\\s*(.*)$", Pattern.CASE_INSENSITIVE);
  private static final Map<Charset, byte[]> BOMS = Map.of(
      StandardCharsets.UTF_8, new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF},
      StandardCharsets.UTF_16BE, new byte[]{(byte) 0xFE, (byte) 0xFF},
      StandardCharsets.UTF_16LE, new byte[]{(byte) 0xFF, (byte) 0xFE});
  private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
  private static final Pattern SPACED_KEY = Pattern.compile("^\\s*[\\w.]+\\s+=", Pattern.MULTILINE);
  private static final Pattern COMPACT_KEY = Pattern.compile("^\\s*[\\w.]+=", Pattern.MULTILINE);

  private VpxIni() {
  }

  /**
   * The VPinballX.ini VPX uses (VPX's own lookup): {@code %APPDATA%/VPinballX/<major>.<minor>/VPinballX.ini} (10.8.1+),
   * the ini next to the executable, {@code %APPDATA%/VPinballX/VPinballX.ini} (10.8.0).
   */
  @Nullable
  public static File find(@NonNull File appData, @Nullable File vpxFolder, @Nullable String vpxVersion) {
    return find(appData, vpxFolder, vpxVersion, VpxLaunchOptions.NONE);
  }

  /**
   * Like {@link #find(File, File, String)}, with the settings options of the emulator's launch line: {@code -Ini}
   * names the file, {@code -PrefPath} replaces the version folder in {@code %APPDATA%} (VPX's own lookup, VPApp).
   */
  @Nullable
  public static File find(@NonNull File appData, @Nullable File vpxFolder, @Nullable String vpxVersion, @NonNull VpxLaunchOptions options) {
    Location location = locate(appData, vpxFolder, vpxVersion, options);
    return location != null ? location.file() : null;
  }

  /**
   * An ini file and where VPX's lookup found it.
   */
  public record Location(@NonNull File file, VpxSettingsCheck.@NonNull IniSource source) {
  }

  /**
   * Like {@link #find(File, File, String, VpxLaunchOptions)}, with the source of the found ini.
   *
   * @return null if VPX finds no ini (it creates one on its first start, see {@link #expected})
   */
  @Nullable
  public static Location locate(@NonNull File appData, @Nullable File vpxFolder, @Nullable String vpxVersion, @NonNull VpxLaunchOptions options) {
    for (Location candidate : lookupOrder(appData, vpxFolder, vpxVersion, options)) {
      if (candidate.file().isFile()) {
        return candidate;
      }
    }
    return null;
  }

  /**
   * The ini VPX creates on its first start when it finds none: the {@code -Ini} file, the one in the {@code -PrefPath}
   * folder, otherwise the AppData version folder (10.8.1+) or the AppData folder (older versions).
   *
   * @return null if the version is unknown and no launch option sets the location
   */
  @Nullable
  public static Location expected(@NonNull File appData, @Nullable String vpxVersion, @NonNull VpxLaunchOptions options) {
    if (options.iniFile() != null) {
      return new Location(options.iniFile(), VpxSettingsCheck.IniSource.INI_OPTION);
    }
    if (options.prefPath() != null) {
      return new Location(new File(options.prefPath(), INI), VpxSettingsCheck.IniSource.PREF_PATH);
    }
    File base = new File(appData, "VPinballX");
    String[] v = vpxVersion != null ? vpxVersion.split("\\.") : new String[0];
    if (v.length < 2) {
      return null;
    }
    if (compareVersion(vpxVersion, "10.8.1") >= 0) {
      return new Location(new File(base, v[0] + "." + v[1] + "/" + INI), VpxSettingsCheck.IniSource.APPDATA_VERSION);
    }
    return new Location(new File(base, INI), VpxSettingsCheck.IniSource.APPDATA_LEGACY);
  }

  /**
   * All existing VPinballX.ini files of the known locations (every AppData version folder, next to the executable, the
   * AppData folder and the folders of the launch options), whether this VPX reads them or not.
   */
  @NonNull
  public static List<File> existingInis(@NonNull File appData, @Nullable File vpxFolder, @NonNull VpxLaunchOptions options) {
    List<File> candidates = new ArrayList<>();
    if (options.iniFile() != null) {
      candidates.add(options.iniFile());
    }
    if (options.prefPath() != null) {
      candidates.add(new File(options.prefPath(), INI));
    }
    File base = new File(appData, "VPinballX");
    for (File f : versionFolders(base)) {
      candidates.add(new File(f, INI));
    }
    if (vpxFolder != null) {
      candidates.add(new File(vpxFolder, INI));
    }
    candidates.add(new File(base, INI));
    return candidates.stream().filter(File::isFile).map(File::getAbsoluteFile).distinct().toList();
  }

  @NonNull
  private static List<Location> lookupOrder(@NonNull File appData, @Nullable File vpxFolder, @Nullable String vpxVersion, @NonNull VpxLaunchOptions options) {
    List<Location> candidates = new ArrayList<>();
    if (options.iniFile() != null) {
      candidates.add(new Location(options.iniFile(), VpxSettingsCheck.IniSource.INI_OPTION));
      return candidates;
    }
    if (options.prefPath() != null) {
      candidates.add(new Location(new File(options.prefPath(), INI), VpxSettingsCheck.IniSource.PREF_PATH));
      if (vpxFolder != null) {
        candidates.add(new Location(new File(vpxFolder, INI), VpxSettingsCheck.IniSource.EXE_FOLDER));
      }
      return candidates;
    }

    File base = new File(appData, "VPinballX");
    String[] v = vpxVersion != null ? vpxVersion.split("\\.") : new String[0];
    if (v.length >= 2) {
      candidates.add(new Location(new File(base, v[0] + "." + v[1] + "/" + INI), VpxSettingsCheck.IniSource.APPDATA_VERSION));
    }
    else {
      for (File f : versionFolders(base)) {
        candidates.add(new Location(new File(f, INI), VpxSettingsCheck.IniSource.APPDATA_VERSION));
      }
    }
    if (vpxFolder != null) {
      candidates.add(new Location(new File(vpxFolder, INI), VpxSettingsCheck.IniSource.EXE_FOLDER));
    }
    candidates.add(new Location(new File(base, INI), VpxSettingsCheck.IniSource.APPDATA_LEGACY));
    return candidates;
  }

  /**
   * The {@code <major>.<minor>} folders of {@code %APPDATA%/VPinballX}, newest first.
   */
  @NonNull
  private static List<File> versionFolders(@NonNull File base) {
    File[] versions = base.listFiles(f -> f.isDirectory() && f.getName().matches("\\d+\\.\\d+"));
    if (versions == null) {
      return List.of();
    }
    Arrays.sort(versions, (a, b) -> compareVersion(b.getName(), a.getName()));
    return Arrays.asList(versions);
  }

  public static boolean isPluginEnabled(@NonNull File ini, @NonNull String pluginId) throws IOException {
    return isPluginEnabled(read(ini).text, pluginId);
  }

  static boolean isPluginEnabled(@NonNull String text, @NonNull String pluginId) {
    String header = ("[plugin." + pluginId + "]").toLowerCase();
    boolean inSection = false;
    boolean enabled = false;
    for (String line : text.split("\\r?\\n", -1)) {
      String s = line.strip();
      if (s.startsWith("[")) {
        inSection = s.toLowerCase().equals(header);
        continue;
      }
      if (inSection) {
        Matcher m = ENABLE.matcher(s);
        if (m.matches()) {
          //VPX uses the last one of a repeated key
          enabled = Boolean.TRUE.equals(parseBool(m.group(1)));
        }
      }
    }
    return enabled;
  }

  /**
   * Parses a boolean ini value like VPX does ({@code LayeredINIPropertyStore}): a number (not 0 = true),
   * {@code true/on/enable} or {@code false/off/disable}, case ignored.
   *
   * @return null for an empty or invalid value, VPX then keeps the default of the setting
   */
  @Nullable
  public static Boolean parseBool(@Nullable String value) {
    if (value == null) {
      return null;
    }
    String v = value.strip();
    try {
      return Integer.parseInt(v) != 0;
    }
    catch (NumberFormatException e) {
      // not a number
    }
    if (v.equalsIgnoreCase("true") || v.equalsIgnoreCase("on") || v.equalsIgnoreCase("enable")) {
      return true;
    }
    if (v.equalsIgnoreCase("false") || v.equalsIgnoreCase("off") || v.equalsIgnoreCase("disable")) {
      return false;
    }
    return null;
  }

  /**
   * Sets {@code Enable = 1|0} in {@code [Plugin.<id>]}. A backup {@code VPinballX.ini.studio.bak} is written before
   * the first change.
   *
   * @return true if the file was changed
   */
  public static boolean setPluginEnabled(@NonNull File ini, @NonNull String pluginId, boolean enabled) throws IOException {
    Content content = read(ini);
    String updated = setPluginEnabled(content.text, pluginId, enabled);
    if (updated.equals(content.text)) {
      return false;
    }
    write(ini, content, updated);
    return true;
  }

  /**
   * Sets the given values in the given section, the keys are matched case-insensitively and keep their spelling,
   * missing keys are added at the end of the section, a missing section at the end of the file. A backup
   * {@code VPinballX.ini.studio.bak} is written before the first change. Also used for the settings files of frontends.
   *
   * @param section empty for files without sections
   * @return true if the file was changed
   */
  public static boolean setValues(@NonNull File ini, @NonNull String section, @NonNull Map<String, String> values) throws IOException {
    Content content = read(ini);
    String updated = setValues(content.text, section, values);
    if (updated.equals(content.text)) {
      return false;
    }
    write(ini, content, updated);
    return true;
  }

  /**
   * All occurrences of a repeated key are changed: VPX uses the last one, also if the section is repeated or the spelling
   * differs.
   */
  @NonNull
  static String setValues(@NonNull String text, @NonNull String section, @NonNull Map<String, String> values) {
    String nl = text.contains("\r\n") ? "\r\n" : "\n";
    List<String> lines = new ArrayList<>(Arrays.asList(text.split("\\r?\\n", -1)));
    boolean endsWithNl = !lines.isEmpty() && lines.get(lines.size() - 1).isEmpty();
    if (endsWithNl) {
      lines.remove(lines.size() - 1);
    }
    String header = ("[" + section + "]").toLowerCase(Locale.ROOT);
    // new keys are written like the existing ones
    String newSeparator = COMPACT_KEY.matcher(text).find() && !SPACED_KEY.matcher(text).find() ? "=" : " = ";

    boolean noSections = section.isEmpty();
    int start = -1;
    for (int i = 0; i < lines.size() && !noSections; i++) {
      if (lines.get(i).strip().toLowerCase(Locale.ROOT).equals(header)) {
        start = i;
        break;
      }
    }
    boolean changed = false;
    if (start < 0 && !noSections) {
      if (!lines.isEmpty() && !lines.get(lines.size() - 1).isBlank()) {
        lines.add("");
      }
      lines.add("[" + section + "]");
      for (Map.Entry<String, String> value : values.entrySet()) {
        lines.add(value.getKey() + newSeparator + value.getValue());
      }
      changed = true;
    }
    else {
      int end = lines.size();
      for (int j = start + 1; j < lines.size() && !noSections; j++) {
        if (lines.get(j).strip().startsWith("[")) {
          end = j;
          break;
        }
      }
      // the last non-blank line of the section, new keys go below it
      int insertAt = start + 1;
      for (int j = start + 1; j < end; j++) {
        if (!lines.get(j).isBlank()) {
          insertAt = j + 1;
        }
      }
      for (Map.Entry<String, String> value : values.entrySet()) {
        boolean found = false;
        boolean inSection = true;
        for (int j = start + 1; j < lines.size(); j++) {
          String line = lines.get(j);
          String s = line.strip();
          if (!noSections && s.startsWith("[")) {
            inSection = s.toLowerCase(Locale.ROOT).equals(header);
          }
          if (!inSection) {
            continue;
          }
          int eq = s.indexOf('=');
          if (s.startsWith(";") || s.startsWith("#") || eq <= 0) {
            continue;
          }
          String key = s.substring(0, eq).strip();
          if (key.equalsIgnoreCase(value.getKey())) {
            found = true;
            if (!s.substring(eq + 1).strip().equals(value.getValue())) {
              String separator = line.contains(" = ") ? " = " : "=";
              lines.set(j, key + separator + value.getValue());
              changed = true;
            }
          }
        }
        if (!found) {
          lines.add(insertAt, value.getKey() + newSeparator + value.getValue());
          insertAt++;
          changed = true;
        }
      }
    }
    if (!changed) {
      return text;
    }
    return String.join(nl, lines) + (endsWithNl || (start < 0 && !noSections) ? nl : "");
  }

  /**
   * VPX trims the values of its ini files. Newer VPX 10.9 builds (7546 at least) keep outer spaces of quoted values, e.g.
   * of X11 display names. Older builds don't find such a display either way.
   */
  @NonNull
  public static String quoteOuterSpaces(@NonNull String value) {
    return value.equals(value.strip()) ? value : '"' + value + '"';
  }

  /**
   * Removes the given keys (matched case-insensitively) from the given section, everything else is kept.
   *
   * @return true if the file was changed
   */
  public static boolean removeValues(@NonNull File ini, @NonNull String section, @NonNull Collection<String> keys) throws IOException {
    Content content = read(ini);
    String updated = removeValues(content.text, section, keys);
    if (updated.equals(content.text)) {
      return false;
    }
    write(ini, content, updated);
    return true;
  }

  @NonNull
  static String removeValues(@NonNull String text, @NonNull String section, @NonNull Collection<String> keys) {
    String nl = text.contains("\r\n") ? "\r\n" : "\n";
    String header = ("[" + section + "]").toLowerCase(Locale.ROOT);
    List<String> lines = new ArrayList<>();
    boolean inSection = false;
    for (String line : text.split("\\r?\\n", -1)) {
      String s = line.strip();
      if (s.startsWith("[")) {
        inSection = s.toLowerCase(Locale.ROOT).equals(header);
      }
      int eq = s.indexOf('=');
      if (inSection && eq > 0 && !s.startsWith(";") && !s.startsWith("#")) {
        String key = s.substring(0, eq).strip();
        if (keys.stream().anyMatch(key::equalsIgnoreCase)) {
          continue;
        }
      }
      lines.add(line);
    }
    return String.join(nl, lines);
  }

  private static void write(@NonNull File ini, @NonNull Content content, @NonNull String updated) throws IOException {
    File backup = new File(ini.getParentFile(), ini.getName() + ".studio.bak");
    if (!backup.exists()) {
      Files.copy(ini.toPath(), backup.toPath());
    }
    byte[] body = content.rawLines.isEmpty() ? updated.getBytes(content.charset) : encodeLines(updated, content);
    byte[] data = body;
    if (content.bom) {
      byte[] bom = BOMS.get(content.charset);
      data = new byte[bom.length + body.length];
      System.arraycopy(bom, 0, data, 0, bom.length);
      System.arraycopy(body, 0, data, bom.length, body.length);
    }
    AtomicFileWriter.write(ini, data);
  }

  @NonNull
  static String setPluginEnabled(@NonNull String text, @NonNull String pluginId, boolean enabled) {
    String nl = text.contains("\r\n") ? "\r\n" : "\n";
    String value = enabled ? "1" : "0";
    List<String> lines = new ArrayList<>(Arrays.asList(text.split("\\r?\\n", -1)));
    boolean endsWithNl = !lines.isEmpty() && lines.get(lines.size() - 1).isEmpty();
    if (endsWithNl) {
      lines.remove(lines.size() - 1);
    }
    String header = ("[plugin." + pluginId + "]").toLowerCase();

    int start = -1;
    for (int i = 0; i < lines.size(); i++) {
      if (lines.get(i).strip().toLowerCase().equals(header)) {
        start = i;
        break;
      }
    }
    if (start < 0) {
      if (!enabled) {
        return text; // not there means disabled
      }
      if (!lines.isEmpty() && !lines.get(lines.size() - 1).isBlank()) {
        lines.add("");
      }
      lines.add("[Plugin." + pluginId + "]");
      lines.add("Enable = " + value);
    }
    else {
      boolean found = false;
      boolean changed = false;
      boolean inSection = true;
      for (int j = start + 1; j < lines.size(); j++) {
        if (lines.get(j).strip().startsWith("[")) {
          inSection = lines.get(j).strip().toLowerCase().equals(header);
        }
        Matcher m = ENABLE.matcher(lines.get(j));
        if (inSection && m.matches()) {
          found = true;
          if (!m.group(1).strip().equals(value)) {
            lines.set(j, "Enable = " + value);
            changed = true;
          }
        }
      }
      if (found && !changed) {
        return text;
      }
      if (!found) {
        if (!enabled) {
          return text;
        }
        lines.add(start + 1, "Enable = " + value);
      }
    }
    return String.join(nl, lines) + (endsWithNl || start < 0 ? nl : "");
  }

  /**
   * All values of the ini, by lowercase section and lowercase key. Comments ({@code ;}) and blank values are left out.
   */
  @NonNull
  public static Map<String, Map<String, String>> readValues(@NonNull File ini) throws IOException {
    return readValues(read(ini).text);
  }

  @NonNull
  static Map<String, Map<String, String>> readValues(@NonNull String text) {
    Map<String, Map<String, String>> values = new HashMap<>();
    Map<String, String> section = null;
    for (String line : text.split("\\r?\\n")) {
      String s = line.strip();
      if (s.isEmpty() || s.startsWith(";") || s.startsWith("#")) {
        continue;
      }
      if (s.startsWith("[") && s.endsWith("]")) {
        section = values.computeIfAbsent(s.substring(1, s.length() - 1).strip().toLowerCase(Locale.ROOT), k -> new HashMap<>());
        continue;
      }
      int eq = s.indexOf('=');
      if (section != null && eq > 0) {
        String value = s.substring(eq + 1).strip();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
          value = value.substring(1, value.length() - 1);
        }
        if (!value.isEmpty()) {
          section.put(s.substring(0, eq).strip().toLowerCase(Locale.ROOT), value);
        }
      }
    }
    return values;
  }

  /**
   * All sections of the ini in the order and spelling of the file, blank values (VPX uses its default) as empty strings.
   * Sections and keys are looked up case-insensitively, repeated ones are merged like in {@link #readValues(File)}.
   */
  @NonNull
  public static Map<String, Map<String, String>> readSections(@NonNull File ini) throws IOException {
    return readSections(read(ini).text);
  }

  @NonNull
  static Map<String, Map<String, String>> readSections(@NonNull String text) {
    Map<String, Map<String, String>> sections = new LinkedHashMap<>();
    // the spelling of the first occurrence
    Map<String, String> sectionNames = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    Map<String, Map<String, String>> keyNames = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    String section = null;
    for (String line : text.split("\\r?\\n")) {
      String s = line.strip();
      if (s.isEmpty() || s.startsWith(";") || s.startsWith("#")) {
        continue;
      }
      if (s.startsWith("[") && s.endsWith("]")) {
        String name = s.substring(1, s.length() - 1).strip();
        section = sectionNames.computeIfAbsent(name, n -> n);
        sections.computeIfAbsent(section, n -> new LinkedHashMap<>());
        keyNames.computeIfAbsent(section, n -> new TreeMap<>(String.CASE_INSENSITIVE_ORDER));
        continue;
      }
      int eq = s.indexOf('=');
      if (section != null && eq > 0) {
        String value = s.substring(eq + 1).strip();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
          value = value.substring(1, value.length() - 1);
        }
        String key = keyNames.get(section).computeIfAbsent(s.substring(0, eq).strip(), k -> k);
        sections.get(section).merge(key, value, (previous, v) -> v.isEmpty() ? previous : v);
      }
    }
    return sections;
  }

  /**
   * @param charset  the charset of new and changed lines
   * @param rawLines the original bytes by decoded line (without line break), only set if the lines are decoded one by one
   */
  private record Content(String text, Charset charset, boolean bom, Map<String, Deque<byte[]>> rawLines) {
    private Content(String text, Charset charset, boolean bom) {
      this(text, charset, bom, Map.of());
    }
  }

  private static Content read(File ini) throws IOException {
    byte[] raw = Files.readAllBytes(ini.toPath());
    for (Map.Entry<Charset, byte[]> entry : BOMS.entrySet()) {
      byte[] mark = entry.getValue();
      if (raw.length >= mark.length && Arrays.equals(raw, 0, mark.length, mark, 0, mark.length) && !StandardCharsets.UTF_8.equals(entry.getKey())) {
        // the PinballX.ini
        return new Content(new String(raw, mark.length, raw.length - mark.length, entry.getKey()), entry.getKey(), true);
      }
    }
    if (raw.length >= 2 && (raw[0] == 0 || raw[1] == 0)) {
      Charset utf16 = raw[0] == 0 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_16LE;
      return new Content(new String(raw, utf16), utf16, false);
    }
    byte[] utf8 = BOMS.get(StandardCharsets.UTF_8);
    boolean bom = raw.length >= 3 && Arrays.equals(raw, 0, 3, utf8, 0, 3);
    byte[] body = bom ? Arrays.copyOfRange(raw, 3, raw.length) : raw;
    String text = decode(body, StandardCharsets.UTF_8);
    return text != null ? new Content(text, StandardCharsets.UTF_8, bom) : decodeLines(body, bom);
  }

  /**
   * VPX 10.9 stores picked folders as UTF-8 and keeps the values of older builds, which used the Windows code page, so one
   * ini can contain both encodings. VPX decodes every value separately ({@code PathFromUTF8OrString}).
   */
  @NonNull
  private static Content decodeLines(byte @NonNull [] body, boolean bom) {
    List<String> lines = new ArrayList<>();
    Map<String, Deque<byte[]>> rawLines = new HashMap<>();
    boolean utf8 = bom;
    int start = 0;
    for (int i = 0; i <= body.length; i++) {
      if (i < body.length && body[i] != '\n') {
        continue;
      }
      boolean cr = i > start && body[i - 1] == '\r';
      byte[] raw = Arrays.copyOfRange(body, start, cr ? i - 1 : i);
      String line = decode(raw, StandardCharsets.UTF_8);
      if (line == null) {
        line = decode(raw, WINDOWS_1252);
      }
      else if (line.length() != raw.length) {
        utf8 = true;
      }
      if (line == null) {
        // maps all bytes
        line = new String(raw, StandardCharsets.ISO_8859_1);
      }
      rawLines.computeIfAbsent(line, l -> new ArrayDeque<>()).add(raw);
      lines.add(cr ? line + "\r" : line);
      start = i + 1;
    }
    return new Content(String.join("\n", lines), utf8 ? StandardCharsets.UTF_8 : WINDOWS_1252, bom, rawLines);
  }

  /**
   * Unchanged lines keep their original bytes.
   */
  private static byte @NonNull [] encodeLines(@NonNull String text, @NonNull Content content) {
    Map<String, Deque<byte[]>> rawLines = new HashMap<>();
    content.rawLines.forEach((line, raw) -> rawLines.put(line, new ArrayDeque<>(raw)));
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    String[] lines = text.split("\n", -1);
    for (int i = 0; i < lines.length; i++) {
      boolean cr = lines[i].endsWith("\r");
      String line = cr ? lines[i].substring(0, lines[i].length() - 1) : lines[i];
      Deque<byte[]> raw = rawLines.get(line);
      out.writeBytes(raw != null && !raw.isEmpty() ? raw.poll() : line.getBytes(content.charset));
      if (cr) {
        out.write('\r');
      }
      if (i < lines.length - 1) {
        out.write('\n');
      }
    }
    return out.toByteArray();
  }

  /**
   * @return null if the bytes are not valid in the charset
   */
  @Nullable
  private static String decode(byte @NonNull [] bytes, @NonNull Charset charset) {
    try {
      return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes)).toString();
    }
    catch (CharacterCodingException e) {
      return null;
    }
  }

  /**
   * Compares dotted version strings numerically ("10.8.1.3788" vs "10.8.1"), missing segments are 0.
   */
  public static int compareVersion(@Nullable String a, @Nullable String b) {
    String[] x = a != null ? a.trim().split("\\.") : new String[0];
    String[] y = b != null ? b.trim().split("\\.") : new String[0];
    for (int i = 0; i < Math.max(x.length, y.length); i++) {
      int c = Integer.compare(segment(x, i), segment(y, i));
      if (c != 0) {
        return c;
      }
    }
    return 0;
  }

  /**
   * @return true if both versions have the same major.minor.revision
   */
  public static boolean sameRevision(@Nullable String a, @Nullable String b) {
    if (a == null || b == null || a.isBlank() || b.isBlank()) {
      return false;
    }
    String[] x = a.trim().split("\\.");
    String[] y = b.trim().split("\\.");
    for (int i = 0; i < 3; i++) {
      if (segment(x, i) != segment(y, i)) {
        return false;
      }
    }
    return true;
  }

  /**
   * The VPX plugin API changed several times during the 10.8.1 betas, a plugin only loads into the VPX build it was
   * compiled against or a newer one of the same revision (a 10.8.1 build 5436 plugin crashes VPX 10.8.1 build 3788).
   *
   * @param installed the installed VPX version, e.g. "10.8.1.3788"
   * @param plugin    the VPX version the plugin was built against, e.g. "10.8.1.5436"
   * @return true if both are the same major.minor.revision and the installed build is not older than the plugin
   * build. An unknown build number (only three segments) is only accepted if both are unknown.
   */
  public static boolean isPluginCompatible(@Nullable String installed, @Nullable String plugin) {
    if (!sameRevision(installed, plugin)) {
      return false;
    }
    int installedBuild = segment(installed.trim().split("\\."), 3);
    int pluginBuild = segment(plugin.trim().split("\\."), 3);
    if (pluginBuild == 0) {
      return installedBuild == 0;
    }
    return installedBuild >= pluginBuild;
  }

  private static int segment(String[] parts, int i) {
    if (i >= parts.length) {
      return 0;
    }
    try {
      return Integer.parseInt(parts[i].replaceAll("\\D.*", ""));
    }
    catch (NumberFormatException e) {
      return 0;
    }
  }
}
