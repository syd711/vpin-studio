package de.mephisto.vpin.server.highscores.parsing.vpreg;

import org.apache.commons.lang3.StringUtils;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.Entry;
import org.apache.poi.poifs.filesystem.EntryUtils;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Copies the entries of single tables from one {@code VPReg.stg} (or VPX 10.9 {@code VPReg.ini}) into another one.
 * <p>
 * Up to VPX 10.8 all tables share the {@code User/VPReg.stg} of the installation: one storage per name the scripts
 * pass to {@code SaveValue}/{@code LoadValue}. In the per table layout every table has its own {@code user} folder,
 * so a moved table must only take its own storages along instead of a copy of the scores of all tables.
 */
public class VPRegSplitter {
  private final static Logger LOG = LoggerFactory.getLogger(VPRegSplitter.class);

  /** SaveValue "name", ... / LoadValue(name, ...): the first argument, a string literal or an identifier */
  private static final Pattern SAVE_LOAD_VALUE = Pattern.compile("\\b(?:SaveValue|LoadValue)\\s*\\(?\\s*(?:\"([^\"]*)\"|([A-Za-z_]\\w*))", Pattern.CASE_INSENSITIVE);

  private VPRegSplitter() {
  }

  /**
   * @return true if the script stores values in the VPReg file
   */
  public static boolean usesVPReg(@Nullable String script) {
    return script != null && SAVE_LOAD_VALUE.matcher(script).find();
  }

  /**
   * The storage names the script passes to {@code SaveValue}/{@code LoadValue}. Identifiers are resolved through the
   * string assignments of the script ({@code Const cGameName = "afm_113b"}), all values assigned to them are returned,
   * as the script may set them conditionally.
   */
  @NonNull
  public static Set<String> getStorageNames(@Nullable String script) {
    Set<String> result = new LinkedHashSet<>();
    if (script == null) {
      return result;
    }
    String code = stripComments(script);
    Set<String> identifiers = new LinkedHashSet<>();
    Matcher matcher = SAVE_LOAD_VALUE.matcher(code);
    while (matcher.find()) {
      if (matcher.group(1) != null) {
        if (!matcher.group(1).isBlank()) {
          result.add(matcher.group(1).trim());
        }
      }
      else {
        identifiers.add(matcher.group(2));
      }
    }
    for (String identifier : identifiers) {
      Pattern assignment = Pattern.compile("\\b" + Pattern.quote(identifier) + "\\s*=\\s*\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
      Matcher m = assignment.matcher(code);
      while (m.find()) {
        if (!m.group(1).isBlank()) {
          result.add(m.group(1).trim());
        }
      }
    }
    return result;
  }

  /**
   * Removes the VBScript comments ({@code '} outside of strings, {@code Rem}), so that commented out calls are ignored.
   */
  @NonNull
  static String stripComments(@NonNull String script) {
    StringBuilder builder = new StringBuilder(script.length());
    for (String line : script.split("\\r?\\n")) {
      String trimmed = line.stripLeading();
      if (trimmed.regionMatches(true, 0, "rem ", 0, 4)) {
        builder.append('\n');
        continue;
      }
      boolean inString = false;
      int end = line.length();
      for (int i = 0; i < line.length(); i++) {
        char c = line.charAt(i);
        if (c == '"') {
          inString = !inString;
        }
        else if (c == '\'' && !inString) {
          end = i;
          break;
        }
      }
      builder.append(line, 0, end).append('\n');
    }
    return builder.toString();
  }

  /**
   * Copies the top-level storages (sections of a {@code VPReg.ini}) with one of the given names from the source into
   * the target file, which is created if it does not exist. Storages that already exist in the target are kept, they
   * may hold newer values. Both files must be of the same kind, the target is written with the name given.
   *
   * @param names the storage names, matched case-insensitively like VPX does
   * @return the names of the storages found in the source (copied or already present in the target), empty if none
   * of them exists in the source
   */
  @NonNull
  public static List<String> copyStorages(@NonNull File source, @NonNull File target, @NonNull Collection<String> names) throws IOException {
    if (VPRegIni.isIni(source)) {
      return copySections(source, target, names);
    }
    return copyOleStorages(source, target, names);
  }

  @NonNull
  private static List<String> copySections(@NonNull File source, @NonNull File target, @NonNull Collection<String> names) throws IOException {
    VPRegIni sourceIni = VPRegIni.read(source);
    VPRegIni targetIni = VPRegIni.read(target);
    List<String> found = new ArrayList<>();
    boolean changed = false;
    for (Map.Entry<String, Map<String, String>> section : sourceIni.getSections().entrySet()) {
      if (!containsIgnoreCase(names, section.getKey())) {
        continue;
      }
      found.add(section.getKey());
      if (targetIni.getSection(section.getKey()) != null) {
        LOG.info("Kept the existing section [{}] of {}", section.getKey(), target.getAbsolutePath());
        continue;
      }
      targetIni.getSections().put(section.getKey(), new LinkedHashMap<>(section.getValue()));
      changed = true;
    }
    if (changed) {
      targetIni.write();
      LOG.info("Copied the section(s) {} of \"{}\" to \"{}\"", found, source.getAbsolutePath(), target.getAbsolutePath());
    }
    return found;
  }

  @NonNull
  private static List<String> copyOleStorages(@NonNull File source, @NonNull File target, @NonNull Collection<String> names) throws IOException {
    List<String> found = new ArrayList<>();
    try (POIFSFileSystem sourceFs = new POIFSFileSystem(source, true)) {
      List<DirectoryEntry> matches = new ArrayList<>();
      Iterator<Entry> entries = sourceFs.getRoot().getEntries();
      while (entries.hasNext()) {
        Entry entry = entries.next();
        if (entry instanceof DirectoryEntry dir && containsIgnoreCase(names, entry.getName())) {
          matches.add(dir);
          found.add(entry.getName());
        }
      }
      if (matches.isEmpty()) {
        return found;
      }

      // the target is written into a temporary file first, a failed write must not destroy an existing VPReg.stg
      try (POIFSFileSystem targetFs = target.isFile() ? new POIFSFileSystem(Files.newInputStream(target.toPath())) : new POIFSFileSystem()) {
        DirectoryEntry targetRoot = targetFs.getRoot();
        boolean changed = false;
        for (DirectoryEntry match : matches) {
          if (StringUtils.isNotEmpty(findIgnoreCase(targetRoot, match.getName()))) {
            LOG.info("Kept the existing storage \"{}\" of {}", match.getName(), target.getAbsolutePath());
            continue;
          }
          EntryUtils.copyNodeRecursively(match, targetRoot);
          changed = true;
        }
        if (changed) {
          if (target.getParentFile() != null) {
            target.getParentFile().mkdirs();
          }
          File tmp = new File(target.getParentFile(), target.getName() + ".studio.tmp");
          try (OutputStream out = new FileOutputStream(tmp)) {
            targetFs.writeFilesystem(out);
          }
          Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
          LOG.info("Copied the storage(s) {} of \"{}\" to \"{}\"", found, source.getAbsolutePath(), target.getAbsolutePath());
        }
      }
    }
    return found;
  }

  @Nullable
  private static String findIgnoreCase(@NonNull DirectoryEntry dir, @NonNull String name) {
    for (String entryName : dir.getEntryNames()) {
      if (entryName.equalsIgnoreCase(name)) {
        return entryName;
      }
    }
    return null;
  }

  private static boolean containsIgnoreCase(@NonNull Collection<String> names, @NonNull String name) {
    String lower = name.toLowerCase(Locale.ROOT);
    for (String n : names) {
      if (n != null && n.toLowerCase(Locale.ROOT).equals(lower)) {
        return true;
      }
    }
    return false;
  }
}
