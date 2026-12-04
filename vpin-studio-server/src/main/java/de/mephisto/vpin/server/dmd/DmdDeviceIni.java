package de.mephisto.vpin.server.dmd;

import de.mephisto.vpin.server.textedit.TextFileContent;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Line based access to a DmdDevice.ini: only the changed lines are touched, so comments, order, encoding and line
 * separators of the file are kept. Section and key names are matched exactly, like dmdext does.
 */
class DmdDeviceIni {
  // indent + key, separator, value, optional inline comment
  private static final Pattern ENTRY = Pattern.compile("^(\\s*[^\\s=;\\[][^=]*?)(\\s*=\\s*)(.*?)(\\s+;.*)?$");

  private final File file;
  private final List<String> lines;
  private boolean modified = false;

  private DmdDeviceIni(@NonNull File file, @NonNull List<String> lines) {
    this.file = file;
    this.lines = lines;
  }

  @NonNull
  static DmdDeviceIni read(@NonNull File file) throws IOException {
    String text = TextFileContent.read(file).normalizedText();
    return new DmdDeviceIni(file, new ArrayList<>(Arrays.asList(text.split("\n", -1))));
  }

  /**
   * Writes the file if there are changes.
   */
  void save() throws IOException {
    if (modified) {
      TextFileContent.write(file, String.join("\n", lines));
      modified = false;
    }
  }

  @Nullable
  String get(@Nullable String section, @NonNull String key) {
    String current = null;
    for (String line : lines) {
      String header = getSectionName(line);
      if (header != null) {
        current = header;
      }
      else if (current != null && current.equals(section)) {
        Matcher entry = ENTRY.matcher(line);
        if (entry.matches() && entry.group(1).trim().equals(key)) {
          return entry.group(3).trim();
        }
      }
    }
    return null;
  }

  boolean contains(@Nullable String section, @NonNull String key) {
    return get(section, key) != null;
  }

  /**
   * @return null if the value is not set or not a boolean
   */
  @Nullable
  Boolean getBoolean(@Nullable String section, @NonNull String key) {
    String value = get(section, key);
    return "true".equalsIgnoreCase(value) ? Boolean.TRUE : "false".equalsIgnoreCase(value) ? Boolean.FALSE : null;
  }

  boolean getBoolean(@Nullable String section, @NonNull String key, boolean defaultValue) {
    Boolean value = getBoolean(section, key);
    return value != null ? value : defaultValue;
  }

  /**
   * @return null if the value is not set or not a number
   */
  @Nullable
  Integer getInt(@Nullable String section, @NonNull String key) {
    String value = get(section, key);
    try {
      return StringUtils.isEmpty(value) ? null : Integer.valueOf((int) Double.parseDouble(value));
    }
    catch (NumberFormatException e) {
      return null;
    }
  }

  int getInt(@Nullable String section, @NonNull String key, int defaultValue) {
    Integer value = getInt(section, key);
    return value != null ? value : defaultValue;
  }

  void set(@NonNull String section, @NonNull String key, @NonNull Object newValue) {
    if (StringUtils.isBlank(section)) {
      throw new IllegalArgumentException("No section given for DmdDevice.ini key \"" + key + "\"");
    }

    String value = String.valueOf(newValue);
    String current = null;
    int insertAt = -1;
    for (int i = 0; i < lines.size(); i++) {
      String header = getSectionName(lines.get(i));
      if (header != null) {
        current = header;
        if (header.equals(section)) {
          insertAt = i + 1;
        }
      }
      else if (section.equals(current)) {
        Matcher entry = ENTRY.matcher(lines.get(i));
        if (entry.matches()) {
          if (entry.group(1).trim().equals(key)) {
            if (!entry.group(3).trim().equals(value)) {
              lines.set(i, entry.group(1) + entry.group(2) + value + StringUtils.defaultString(entry.group(4)));
              modified = true;
            }
            return;
          }
          insertAt = i + 1;
        }
      }
    }

    if (insertAt < 0) {
      while (!lines.isEmpty() && lines.getLast().isBlank()) {
        lines.removeLast();
      }
      if (!lines.isEmpty()) {
        lines.add("");
      }
      lines.add("[" + section + "]");
      insertAt = lines.size();
      lines.add("");
    }
    lines.add(insertAt, key + " = " + value);
    modified = true;
  }

  /**
   * Sets the value or removes the key if the value is null or empty.
   */
  void setOrRemove(@NonNull String section, @NonNull String key, @Nullable Object value) {
    if (value == null || value.toString().isEmpty()) {
      remove(section, key);
    }
    else {
      set(section, key, value);
    }
  }

  void remove(@Nullable String section, @NonNull String... keys) {
    List<String> keyList = Arrays.asList(keys);
    String current = null;
    for (int i = 0; i < lines.size(); i++) {
      String header = getSectionName(lines.get(i));
      if (header != null) {
        current = header;
      }
      else if (current != null && current.equals(section)) {
        Matcher entry = ENTRY.matcher(lines.get(i));
        if (entry.matches() && keyList.contains(entry.group(1).trim())) {
          lines.remove(i--);
          modified = true;
        }
      }
    }
  }

  /**
   * Removes the section with all its entries. Comments behind the last entry are kept, they usually belong to the next section.
   */
  void removeSection(@Nullable String section) {
    for (int start = 0; start < lines.size(); start++) {
      String header = getSectionName(lines.get(start));
      if (header == null || !header.equals(section)) {
        continue;
      }
      int end = start + 1;
      for (int i = end; i < lines.size() && getSectionName(lines.get(i)) == null; i++) {
        if (ENTRY.matcher(lines.get(i)).matches()) {
          end = i + 1;
        }
      }
      while (end < lines.size() - 1 && lines.get(end).isBlank()) {
        end++;
      }
      lines.subList(start, end).clear();
      modified = true;
      start--;
    }
  }

  @Nullable
  private static String getSectionName(@NonNull String line) {
    String trimmed = line.trim();
    int end = trimmed.lastIndexOf(']');
    return trimmed.startsWith("[") && end > 0 ? trimmed.substring(1, end).trim() : null;
  }
}
