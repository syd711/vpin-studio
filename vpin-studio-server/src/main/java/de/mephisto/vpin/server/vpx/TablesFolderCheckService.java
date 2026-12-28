package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.vpx.TablesFolderCheck;
import de.mephisto.vpin.restclient.vpx.TablesFolderCheck.Entry;
import de.mephisto.vpin.restclient.vpx.TablesFolderCheck.Type;
import de.mephisto.vpin.server.games.Game;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Searches the games folder of a VPX emulator for damaged tables and leftover folders and files, e.g. of deleted or
 * renamed tables. Report only, nothing is changed. Files that may be used are never reported, so it does not find everything.
 */
@Service
public class TablesFolderCheckService {
  private final static Logger LOG = LoggerFactory.getLogger(TablesFolderCheckService.class);

  private static final int MAX_DEPTH = 6;

  /** the signature of the OLE compound files VPX saves */
  private static final byte[] TABLE_SIGNATURE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0};

  private static final Set<String> TABLE_SUFFIXES = Set.of("vpx", "vpt");
  private static final Set<String> TABLE_FILE_SUFFIXES = Set.of("directb2s", "ini", "vbs", "info", "pov", "res");

  /** folders of VPX, its plugins and the tables, they hold no tables */
  private static final Set<String> ASSET_FOLDERS = Set.of("pinmame", "vpinmame", "medias", "music", "pupvideos", "altsound", "altcolor", "serum",
      "vni", "scripts", "user", "users", "cache", "assets", "logs", "roms", "nvram", "docs");

  /**
   * @param games the tables of the emulator
   */
  @NonNull
  public TablesFolderCheck check(@NonNull File gamesFolder, @NonNull Collection<Game> games) {
    long start = System.currentTimeMillis();
    TablesFolderCheck check = new TablesFolderCheck();
    check.setFolder(gamesFolder.getAbsolutePath());
    Context context = new Context(gamesFolder.getAbsoluteFile(), getUsedNames(games), new ArrayList<>(), new TreeMap<>(String.CASE_INSENSITIVE_ORDER));
    checkFolder(context, context.root(), 0);

    for (List<File> files : context.tables().values()) {
      check.setTables(check.getTables() + files.size());
      if (files.size() > 1) {
        add(context, Type.DUPLICATE_TABLE, files, 0, files.stream().mapToLong(File::length).sum());
      }
    }
    context.entries().sort(Comparator.comparing(Entry::getType).thenComparing(e -> e.getPaths().getFirst(), String.CASE_INSENSITIVE_ORDER));
    check.setEntries(context.entries());
    LOG.info("Check of the tables folder \"{}\" finished in {}ms: {} table(s), {} finding(s)", gamesFolder, System.currentTimeMillis() - start,
        check.getTables(), check.getEntries().size());
    return check;
  }

  /**
   * @param usedNames the names (lowercase) of the scripts, ROMs and PUP packs of the tables
   * @param tables    the table files by their name
   */
  private record Context(@NonNull File root, @NonNull Set<String> usedNames, @NonNull List<Entry> entries, @NonNull Map<String, List<File>> tables) {
  }

  @NonNull
  private static Set<String> getUsedNames(@NonNull Collection<Game> games) {
    Set<String> result = new HashSet<>();
    for (Game game : games) {
      for (String name : new String[]{game.getRom(), game.getScannedRom(), game.getRomAlias(), game.getPupPackName(), game.getScannedPupPackName()}) {
        if (!StringUtils.isEmpty(name)) {
          result.add(name.toLowerCase(Locale.ROOT));
        }
      }
      if (game.getScripts() != null) {
        Arrays.stream(game.getScripts()).filter(s -> s != null).map(s -> FilenameUtils.getName(s).toLowerCase(Locale.ROOT)).forEach(result::add);
      }
    }
    return result;
  }

  /**
   * @return true if the folder or one of its subfolders has a table
   */
  private boolean checkFolder(@NonNull Context context, @NonNull File folder, int depth) {
    File[] children = folder.listFiles();
    if (children == null) {
      // not readable, nothing is known about it
      return true;
    }
    Arrays.sort(children, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
    List<File> files = Arrays.stream(children).filter(File::isFile).toList();
    List<File> tables = files.stream().filter(f -> TABLE_SUFFIXES.contains(suffix(f))).toList();
    for (File table : tables) {
      if (!"vpx".equals(suffix(table))) {
        continue;
      }
      context.tables().computeIfAbsent(table.getName(), key -> new ArrayList<>()).add(table);
      if (isDamaged(table)) {
        add(context, Type.DAMAGED_TABLE, List.of(table), 0, table.length());
      }
    }

    boolean root = depth == 0;
    if (!tables.isEmpty()) {
      checkFiles(context, folder, files, tables, root);
    }
    // the subfolders of a table belong to it, whatever they are named
    boolean found = !tables.isEmpty();
    if (depth >= MAX_DEPTH) {
      return true;
    }
    for (File child : children) {
      if (!child.isDirectory() || isIgnored(context, child)) {
        continue;
      }
      int entries = context.entries().size();
      if (checkFolder(context, child, depth + 1)) {
        found = true;
      }
      else if (root || tables.isEmpty()) {
        // the finding of the outer folder includes the inner ones
        context.entries().subList(entries, context.entries().size()).clear();
        long[] content = new long[2];
        count(child, content, 0);
        add(context, content[0] == 0 ? Type.EMPTY_FOLDER : Type.FOLDER_WITHOUT_TABLE, List.of(child), (int) content[0], content[1]);
      }
    }
    return found;
  }

  private static boolean isIgnored(@NonNull Context context, @NonNull File folder) {
    String name = folder.getName().toLowerCase(Locale.ROOT);
    // UltraDMD and FlexDMD projects, e.g. "AFM.UltraDMD" or "AFM.Flex", are read by the scripts of the tables
    return name.startsWith(".") || name.startsWith("$") || name.contains("dmd") || name.endsWith(".flex") || name.contains("backup")
        // the B2S server is often installed in the tables folder
        || name.startsWith("b2s") || name.startsWith("plugins") || name.startsWith("screenres")
        || ASSET_FOLDERS.contains(name) || context.usedNames().contains(name);
  }

  private static void checkFiles(@NonNull Context context, @NonNull File folder, @NonNull List<File> files, @NonNull List<File> tables, boolean root) {
    List<String> names = new ArrayList<>(tables.stream().map(f -> FilenameUtils.getBaseName(f.getName())).toList());
    if (!root) {
      names.add(folder.getName());
    }
    for (File file : files) {
      String suffix = suffix(file);
      if (!TABLE_FILE_SUFFIXES.contains(suffix) || isNamedAfter(FilenameUtils.getBaseName(file.getName()), names)) {
        continue;
      }
      // scripts are shared by the tables, the root folder often has the core scripts of VPX
      if ("vbs".equals(suffix) && (root || context.usedNames().contains(file.getName().toLowerCase(Locale.ROOT)))) {
        continue;
      }
      // the settings of VPX, its plugins and the scripts
      if ("ini".equals(suffix) && isSettingsFile(file)) {
        continue;
      }
      add(context, Type.STRAY_FILE, List.of(file), 0, file.length());
    }

    File[] medias = new File(folder, VpxMediaFiles.FOLDER).listFiles(File::isFile);
    if (medias == null) {
      return;
    }
    for (File file : medias) {
      VpxMediaFiles.MediaFile media = VpxMediaFiles.parse(file.getName());
      // VPX also shows media with any other name if the folder has a single table, but prefers the ones named after it
      if (media != null && !media.name().isEmpty() && !isNamedAfter(media.name(), names)) {
        add(context, Type.STRAY_FILE, List.of(file), 0, file.length());
      }
    }
  }

  /**
   * Also true for longer names: numbered media, backups and the .ini files of a profile.
   */
  private static boolean isNamedAfter(@NonNull String fileName, @NonNull List<String> names) {
    return names.stream().anyMatch(name -> StringUtils.startsWithIgnoreCase(fileName, name.trim()));
  }

  private static boolean isSettingsFile(@NonNull File file) {
    String name = file.getName().toLowerCase(Locale.ROOT);
    // "_glf.ini": written by the scripts of the tables that use the GLF framework
    return name.endsWith("_glf.ini") || name.startsWith("vpinball") || name.startsWith("dmddevice") || name.equals("desktop.ini");
  }

  private static boolean isDamaged(@NonNull File table) {
    try (InputStream in = new FileInputStream(table)) {
      return !Arrays.equals(in.readNBytes(TABLE_SIGNATURE.length), TABLE_SIGNATURE);
    }
    catch (IOException e) {
      LOG.info("Table \"{}\" is not readable: {}", table.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  private static void count(@NonNull File folder, long @NonNull [] result, int depth) {
    File[] files = folder.listFiles();
    if (files == null || depth > 20) {
      return;
    }
    for (File file : files) {
      if (file.isDirectory()) {
        count(file, result, depth + 1);
      }
      else {
        result[0]++;
        result[1] += file.length();
      }
    }
  }

  private static void add(@NonNull Context context, @NonNull Type type, @NonNull List<File> files, int count, long size) {
    List<String> paths = files.stream().map(f -> context.root().toPath().relativize(f.toPath()).toString()).toList();
    context.entries().add(new Entry(type, paths, count, size));
  }

  @NonNull
  private static String suffix(@NonNull File file) {
    return StringUtils.defaultString(FilenameUtils.getExtension(file.getName())).toLowerCase(Locale.ROOT);
  }
}
