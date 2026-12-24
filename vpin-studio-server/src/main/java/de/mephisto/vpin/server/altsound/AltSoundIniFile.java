package de.mephisto.vpin.server.altsound;

import org.jspecify.annotations.NonNull;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Text edits of an altsound.ini. Comments (the generated file documents all of its options), the order and unknown
 * keys are left as they are.
 */
class AltSoundIniFile {
  private final File file;
  private final Charset charset;
  private final String newLine;
  private final List<String> lines;

  AltSoundIniFile(@NonNull File file) throws IOException {
    this.file = file;
    byte[] data = Files.readAllBytes(file.toPath());
    String content;
    Charset detected = StandardCharsets.UTF_8;
    try {
      content = detected.newDecoder().decode(ByteBuffer.wrap(data)).toString();
    }
    catch (CharacterCodingException e) {
      detected = StandardCharsets.ISO_8859_1;
      content = new String(data, detected);
    }
    this.charset = detected;
    this.newLine = content.contains("\r\n") ? "\r\n" : "\n";
    this.lines = new ArrayList<>(Arrays.asList(content.split("\\r?\\n", -1)));
  }

  boolean contains(@NonNull String section, @NonNull String key) {
    return findKey(section, key) >= 0;
  }

  /**
   * Sets the value, a missing key is added at the end of its section, a missing section at the end of the file.
   */
  void set(@NonNull String section, @NonNull String key, @NonNull String value) {
    int index = findKey(section, key);
    if (index >= 0) {
      String line = lines.get(index);
      int eq = line.indexOf('=');
      if (!line.substring(eq + 1).strip().equals(value)) {
        lines.set(index, line.substring(0, eq).stripTrailing() + (line.contains(" =") ? " = " : "=") + value);
      }
      return;
    }

    int start = findSection(section);
    if (start < 0) {
      while (!lines.isEmpty() && lines.getLast().isBlank()) {
        lines.removeLast();
      }
      if (!lines.isEmpty()) {
        lines.add("");
      }
      lines.add("[" + section + "]");
      lines.add(key + " = " + value);
      lines.add("");
      return;
    }
    // below the last key: the comments at the end of a section belong to the next one
    int insertAt = start + 1;
    for (int i = start + 1; i < findSectionEnd(start); i++) {
      if (isKeyLine(lines.get(i))) {
        insertAt = i + 1;
      }
    }
    lines.add(insertAt, key + " = " + value);
  }

  /**
   * Removes the keys of the section that match the filter.
   */
  void removeKeys(@NonNull String section, @NonNull Predicate<String> filter) {
    int start = findSection(section);
    if (start < 0) {
      return;
    }
    for (int i = findSectionEnd(start) - 1; i > start; i--) {
      if (isKeyLine(lines.get(i)) && filter.test(getKey(lines.get(i)))) {
        lines.remove(i);
      }
    }
  }

  void write() throws IOException {
    Files.write(file.toPath(), String.join(newLine, lines).getBytes(charset));
  }

  private int findKey(@NonNull String section, @NonNull String key) {
    int start = findSection(section);
    if (start >= 0) {
      for (int i = start + 1; i < findSectionEnd(start); i++) {
        if (isKeyLine(lines.get(i)) && getKey(lines.get(i)).equalsIgnoreCase(key)) {
          return i;
        }
      }
    }
    return -1;
  }

  private int findSection(@NonNull String section) {
    String header = "[" + section.toLowerCase(Locale.ROOT) + "]";
    for (int i = 0; i < lines.size(); i++) {
      if (lines.get(i).strip().toLowerCase(Locale.ROOT).equals(header)) {
        return i;
      }
    }
    return -1;
  }

  private int findSectionEnd(int start) {
    for (int i = start + 1; i < lines.size(); i++) {
      if (lines.get(i).strip().startsWith("[")) {
        return i;
      }
    }
    return lines.size();
  }

  private static boolean isKeyLine(@NonNull String line) {
    String s = line.strip();
    return !s.startsWith(";") && !s.startsWith("#") && s.indexOf('=') > 0;
  }

  @NonNull
  private static String getKey(@NonNull String line) {
    return line.substring(0, line.indexOf('=')).strip();
  }
}
