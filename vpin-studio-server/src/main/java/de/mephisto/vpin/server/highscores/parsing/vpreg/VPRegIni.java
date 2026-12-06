package de.mephisto.vpin.server.highscores.parsing.vpreg;

import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.DocumentEntry;
import org.apache.poi.poifs.filesystem.DocumentInputStream;
import org.apache.poi.poifs.filesystem.Entry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@code user/VPReg.ini} file of VPX 10.9, the successor of the {@code VPReg.stg} OLE storage: the values a table
 * script saves with {@code SaveValue "TableName", "ValueName", value} are written into the section {@code [TableName]}
 * as {@code ValueName=value} (VPX matches both names case-insensitively). VPX still reads a legacy {@code VPReg.stg}
 * when a value is missing in the ini.
 * <p>
 * The highscore adapters work on the OLE structure of {@code VPReg.stg}, so the ini is mapped onto an in-memory
 * {@link POIFSFileSystem}: a directory per section and a document per value, encoded as UTF-16LE like VPX wrote them
 * into the storage. Changes are written back with {@link #write(POIFSFileSystem)}.
 */
public class VPRegIni {

  public static final String FILE_NAME = "VPReg.ini";

  /**
   * OLE entry names are limited to 31 characters, longer ini names are mapped back by their truncated name.
   */
  private static final int MAX_ENTRY_NAME = 31;

  private final File file;
  private final Map<String, Map<String, String>> sections = new LinkedHashMap<>();
  private String separator = "=";
  private String lineSeparator = "\r\n";

  private VPRegIni(@NonNull File file) {
    this.file = file;
  }

  public static boolean isIni(@Nullable File file) {
    return file != null && file.getName().toLowerCase().endsWith(".ini");
  }

  @NonNull
  public static VPRegIni read(@NonNull File file) throws IOException {
    VPRegIni ini = new VPRegIni(file);
    if (file.isFile()) {
      ini.parse(Files.readString(file.toPath(), StandardCharsets.UTF_8));
    }
    return ini;
  }

  void parse(@NonNull String text) {
    if (text.startsWith("﻿")) {
      text = text.substring(1);
    }
    lineSeparator = text.contains("\r\n") ? "\r\n" : "\n";
    Map<String, String> current = null;
    for (String line : text.split("\\r?\\n")) {
      String s = line.strip();
      if (s.isEmpty() || s.startsWith(";") || s.startsWith("#")) {
        continue;
      }
      if (s.startsWith("[") && s.endsWith("]")) {
        String name = s.substring(1, s.length() - 1).strip();
        current = sections.computeIfAbsent(name, k -> new LinkedHashMap<>());
        continue;
      }
      int idx = s.indexOf('=');
      if (idx <= 0 || current == null) {
        continue;
      }
      if (line.contains(" = ")) {
        separator = " = ";
      }
      current.put(s.substring(0, idx).strip(), s.substring(idx + 1).strip());
    }
  }

  @NonNull
  public Map<String, Map<String, String>> getSections() {
    return sections;
  }

  /**
   * @return the section with the given name, matched case-insensitively like VPX does
   */
  @Nullable
  public Map<String, String> getSection(@Nullable String name) {
    String key = findName(sections.keySet(), name);
    return key != null ? sections.get(key) : null;
  }

  @Nullable
  private static String findName(@NonNull Iterable<String> names, @Nullable String name) {
    if (name == null) {
      return null;
    }
    for (String n : names) {
      if (n.equalsIgnoreCase(name.strip())) {
        return n;
      }
    }
    return null;
  }

  /**
   * Maps the ini onto an in-memory OLE storage, see class comment.
   */
  @NonNull
  public POIFSFileSystem toFileSystem() throws IOException {
    //the adapters call writeFilesystem() after their changes, which only works for a file based storage:
    //the ini is written by write(POIFSFileSystem) instead
    POIFSFileSystem fs = new POIFSFileSystem() {
      @Override
      public void writeFilesystem() {
        //see above
      }
    };
    DirectoryEntry root = fs.getRoot();
    for (Map.Entry<String, Map<String, String>> section : sections.entrySet()) {
      String dirName = entryName(section.getKey());
      if (hasEntry(root, dirName)) {
        continue;
      }
      DirectoryEntry dir = root.createDirectory(dirName);
      for (Map.Entry<String, String> value : section.getValue().entrySet()) {
        String docName = entryName(value.getKey());
        if (!hasEntry(dir, docName)) {
          dir.createDocument(docName, new ByteArrayInputStream(value.getValue().getBytes(StandardCharsets.UTF_16LE)));
        }
      }
    }
    return fs;
  }

  /**
   * Takes over the content of the given in-memory storage (sections deleted, values changed or added) and writes the
   * ini file. Names that were truncated for the storage keep their original spelling.
   */
  public void write(@NonNull POIFSFileSystem fs) throws IOException {
    Map<String, Map<String, String>> updated = new LinkedHashMap<>();
    Iterator<Entry> dirs = fs.getRoot().getEntries();
    while (dirs.hasNext()) {
      Entry entry = dirs.next();
      if (!(entry instanceof DirectoryEntry dir)) {
        continue;
      }
      String sectionName = originalName(sections.keySet(), dir.getName());
      Map<String, String> original = sections.getOrDefault(sectionName, Map.of());
      Map<String, String> values = new LinkedHashMap<>();
      Iterator<Entry> docs = dir.getEntries();
      while (docs.hasNext()) {
        Entry doc = docs.next();
        if (doc instanceof DocumentEntry documentEntry) {
          values.put(originalName(original.keySet(), doc.getName()), readValue(documentEntry));
        }
      }
      updated.put(sectionName, values);
    }
    sections.clear();
    sections.putAll(updated);
    write();
  }

  public void write() throws IOException {
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<String, Map<String, String>> section : sections.entrySet()) {
      if (!builder.isEmpty()) {
        builder.append(lineSeparator);
      }
      builder.append("[").append(section.getKey()).append("]").append(lineSeparator);
      for (Map.Entry<String, String> value : section.getValue().entrySet()) {
        builder.append(value.getKey()).append(separator).append(value.getValue()).append(lineSeparator);
      }
    }
    if (file.getParentFile() != null) {
      file.getParentFile().mkdirs();
    }
    Files.writeString(file.toPath(), builder.toString(), StandardCharsets.UTF_8);
  }

  @NonNull
  private static String originalName(@NonNull Iterable<String> names, @NonNull String entryName) {
    List<String> candidates = new ArrayList<>();
    for (String name : names) {
      if (name.equalsIgnoreCase(entryName)) {
        return name;
      }
      if (name.length() > MAX_ENTRY_NAME && entryName(name).equalsIgnoreCase(entryName)) {
        candidates.add(name);
      }
    }
    return candidates.size() == 1 ? candidates.get(0) : entryName;
  }

  @NonNull
  private static String entryName(@NonNull String name) {
    return name.length() > MAX_ENTRY_NAME ? name.substring(0, MAX_ENTRY_NAME) : name;
  }

  @NonNull
  private static String readValue(@NonNull DocumentEntry entry) throws IOException {
    try (DocumentInputStream in = new DocumentInputStream(entry)) {
      byte[] bytes = in.readAllBytes();
      String value = looksLikeUtf16(bytes) ? new String(bytes, StandardCharsets.UTF_16LE) : new String(bytes, StandardCharsets.UTF_8);
      return value.replace("\0", "").strip();
    }
  }

  /**
   * The adapters write UTF-16LE, an empty value may also be written as plain bytes ({@code "".getBytes()}).
   */
  private static boolean looksLikeUtf16(byte[] bytes) {
    return bytes.length >= 2 && bytes.length % 2 == 0;
  }

  private static boolean hasEntry(@NonNull DirectoryEntry dir, @NonNull String name) {
    return findName(dir.getEntryNames(), name) != null;
  }
}
