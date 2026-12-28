package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.restclient.vpinmame.RomRepairResult;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpinmame.RomSets.RomFile;
import de.mephisto.vpin.server.vpinmame.RomSets.RomSet;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Checks the content of ROM files against the ROM sets of PinMAME, see {@link RomSets}. PinMAME searches the files of a
 * ROM in its zip and in the ones of its parents next to it, by name or checksum, and does not start without all of them.
 * In contrast to the verification of PinMAME.exe, this also works for the ROMs next to the tables and on Linux.
 */
@Service
public class RomSetService {
  private final static Logger LOG = LoggerFactory.getLogger(RomSetService.class);

  /** a PinMAME library has thousands of checksums, a packed one or the plugin around it none */
  private static final int MIN_LIBRARY_CHECKSUMS = 1000;
  private static final Pattern PLUGIN_LIBRARY = Pattern.compile("(lib)?pinmame.*\\.(dll|so|dylib)(\\.[\\d.]+)?", Pattern.CASE_INSENSITIVE);
  private static final List<String> VPINMAME_LIBRARIES = List.of("VPinMAME64.dll", "VPinMAME.dll");

  @Lazy
  @Autowired
  private FolderLookupService folderLookupService;

  @Lazy
  @Autowired
  private EmulatorService emulatorService;

  @Lazy
  @Autowired
  private VPinMameService vPinMameService;

  /**
   * @param missingParents the zips without extension that do not exist and that should have some of the missing files
   * @param missingFiles   the names of all missing files, empty if the zip is damaged
   */
  public record RomCheck(@NonNull String rom, boolean damaged, @NonNull List<String> missingParents, @NonNull List<String> missingFiles) {
  }

  private record Content(@NonNull Set<String> names, @NonNull Set<Long> checksums) {
    boolean contains(@NonNull RomFile file) {
      return checksums.contains(file.crc()) || names.contains(file.name());
    }
  }

  private record Cached<T>(long modified, long size, @Nullable T value) {
  }

  private final Map<File, Cached<Content>> zips = new ConcurrentHashMap<>();
  private final Map<File, Cached<Set<Long>>> libraries = new ConcurrentHashMap<>();

  /**
   * @return null if the ROM is complete, does not exist or is not known by PinMAME
   */
  @Nullable
  public RomCheck check(@NonNull Game game) {
    if (RomSets.get(game.getRom()) == null) {
      return null;
    }
    File romFile = folderLookupService.getRomFile(game);
    return romFile != null && romFile.isFile() ? check(romFile, getInstalledChecksums(game)) : null;
  }

  /**
   * @param installed the checksums the installed PinMAME knows, null if unknown. Other versions may need other files.
   */
  @Nullable
  RomCheck check(@NonNull File romFile, @Nullable Set<Long> installed) {
    String rom = FilenameUtils.getBaseName(romFile.getName()).toLowerCase(Locale.ROOT);
    List<RomSet> chain = RomSets.getChain(rom);
    if (chain.isEmpty()) {
      return null;
    }
    if (getContent(romFile) == null) {
      return new RomCheck(rom, true, List.of(), List.of());
    }
    List<RomFile> missing = getMissing(getRequired(chain.getFirst(), installed), getChainFiles(chain, romFile.getParentFile()).values());
    if (missing.isEmpty()) {
      return null;
    }
    Map<String, File> files = getChainFiles(chain, romFile.getParentFile());
    List<String> parents = chain.stream().skip(1)
        .filter(set -> !files.containsKey(set.name()) && missing.stream().anyMatch(set.files()::contains))
        .map(RomSet::name).toList();
    return new RomCheck(rom, false, parents, names(missing));
  }

  /**
   * Searches the missing files of the ROM of the table in the ROM folders of all tables and copies them next to it:
   * <ol>
   *   <li>the missing parents, if they complete the ROM</li>
   *   <li>a complete set that has another name, e.g. sc_18.zip for sc_18n11. An existing incomplete zip is only replaced
   *   if all of its files are part of it.</li>
   * </ol>
   *
   * @param games the tables whose ROM folders are searched
   */
  @NonNull
  public RomRepairResult repair(@NonNull Game game, @NonNull Collection<Game> games) throws IOException {
    RomRepairResult result = new RomRepairResult();
    result.setRom(game.getRom());
    List<RomSet> chain = RomSets.getChain(game.getRom());
    if (chain.isEmpty()) {
      result.setStatus(RomRepairResult.Status.UNKNOWN_ROM);
      return result;
    }

    File existing = folderLookupService.getRomFile(game);
    File target = existing != null && existing.isFile() ? existing.getParentFile() : folderLookupService.getRomFolder(game);
    List<RomFile> required = getRequired(chain.getFirst(), getInstalledChecksums(game));
    Map<String, File> present = getChainFiles(chain, target);
    List<RomFile> missing = getMissing(required, present.values());
    boolean romExists = present.containsKey(chain.getFirst().name());
    if (romExists && missing.isEmpty()) {
      result.setStatus(RomRepairResult.Status.COMPLETE);
      return result;
    }

    Set<File> folders = getRomFolders(games);
    folders.remove(target.getAbsoluteFile());
    Map<File, File> copies = findChainFiles(chain, required, present, target, folders);
    if (copies == null) {
      folders.add(target.getAbsoluteFile());
      copies = findCompleteSet(chain.getFirst(), required, present, target, folders);
    }
    if (copies == null) {
      result.setStatus(RomRepairResult.Status.NOT_FOUND);
      result.setMissingFiles(names(missing));
      return result;
    }

    Files.createDirectories(target.toPath());
    for (Map.Entry<File, File> copy : copies.entrySet()) {
      Path temp = Files.createTempFile(target.toPath(), "rom", ".tmp");
      try {
        Files.copy(copy.getKey().toPath(), temp, StandardCopyOption.REPLACE_EXISTING);
        Files.move(temp, copy.getValue().toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      finally {
        Files.deleteIfExists(temp);
      }
      LOG.info("Copied \"{}\" to \"{}\" for ROM \"{}\"", copy.getKey().getAbsolutePath(), copy.getValue().getAbsolutePath(), game.getRom());
      result.getSources().add(copy.getKey().getAbsolutePath());
      result.getTargets().add(copy.getValue().getAbsolutePath());
    }
    vPinMameService.clearValidation(game.getRom());
    result.setStatus(RomRepairResult.Status.REPAIRED);
    return result;
  }

  /**
   * @return the zips of the ROM and its parents that do not exist in the target folder, null if they do not complete it
   */
  @Nullable
  private Map<File, File> findChainFiles(@NonNull List<RomSet> chain, @NonNull List<RomFile> required, @NonNull Map<String, File> present,
                                         @NonNull File target, @NonNull Set<File> folders) {
    Map<File, File> copies = new LinkedHashMap<>();
    List<File> files = new ArrayList<>(present.values());
    for (int i = 0; i < chain.size(); i++) {
      RomSet set = chain.get(i);
      List<RomFile> missing = getMissing(required, files);
      if (present.containsKey(set.name()) || (i > 0 && missing.isEmpty())) {
        continue;
      }
      // the one with the most missing files, e.g. a full set instead of a split one
      File best = folders.stream().map(folder -> findZip(folder, set.name()))
          .filter(file -> file != null && getContent(file) != null)
          .min(Comparator.comparingInt(file -> getMissing(missing, List.of(file)).size())).orElse(null);
      if (i == 0 && best == null) {
        return null;
      }
      if (best != null && (i == 0 || getMissing(missing, List.of(best)).size() < missing.size())) {
        copies.put(best, new File(target, set.name() + ".zip"));
        files.add(best);
      }
    }
    return !copies.isEmpty() && getMissing(required, files).isEmpty() ? copies : null;
  }

  @Nullable
  private Map<File, File> findCompleteSet(@NonNull RomSet set, @NonNull List<RomFile> required, @NonNull Map<String, File> present,
                                          @NonNull File target, @NonNull Set<File> folders) {
    if (required.isEmpty()) {
      return null;
    }
    File own = present.get(set.name());
    Content ownContent = own != null ? getContent(own) : null;
    for (File folder : folders) {
      File[] files = folder.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".zip"));
      if (files == null) {
        continue;
      }
      for (File file : files) {
        Content content = file.equals(own) ? null : getContent(file);
        // by checksum only: other sets have other files with the same name
        if (content == null || !required.stream().allMatch(f -> content.checksums().contains(f.crc()))) {
          continue;
        }
        if (ownContent != null && !content.checksums().containsAll(ownContent.checksums())) {
          continue;
        }
        return Map.of(file, own != null ? own : new File(target, set.name() + ".zip"));
      }
    }
    return null;
  }

  @NonNull
  private Set<File> getRomFolders(@NonNull Collection<Game> games) {
    Set<File> result = new LinkedHashSet<>();
    add(result, vPinMameService.getRomsFolder());
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      if (!StringUtils.isEmpty(emulator.getMameDirectory())) {
        add(result, new File(emulator.getMameFolder(), "roms"));
      }
      File pluginFolder = folderLookupService.getPinMamePluginFolder(emulator);
      add(result, pluginFolder != null ? new File(pluginFolder, "roms") : null);
    }
    for (Game game : games) {
      if (game.isVpxGame() && game.getGameFolder() != null) {
        add(result, new File(game.getGameFolder(), "pinmame/roms"));
      }
    }
    return result;
  }

  private static void add(@NonNull Set<File> folders, @Nullable File folder) {
    if (folder != null && folder.isDirectory()) {
      folders.add(folder.getAbsoluteFile());
    }
  }

  //------------------------------------------- files ----------------------------------------------------------------

  @NonNull
  private static List<RomFile> getRequired(@NonNull RomSet set, @Nullable Set<Long> installed) {
    return set.files().stream().filter(f -> installed == null || installed.contains(f.crc())).toList();
  }

  @NonNull
  private List<RomFile> getMissing(@NonNull List<RomFile> required, @NonNull Collection<File> files) {
    List<Content> contents = files.stream().map(this::getContent).filter(c -> c != null).toList();
    return required.stream().filter(f -> contents.stream().noneMatch(c -> c.contains(f))).toList();
  }

  @NonNull
  private static List<String> names(@NonNull List<RomFile> files) {
    return files.stream().map(f -> f.name().replace('?', ' ')).distinct().sorted().toList();
  }

  /**
   * @return the existing zips of the chain by the name of the set
   */
  @NonNull
  private static Map<String, File> getChainFiles(@NonNull List<RomSet> chain, @NonNull File folder) {
    Map<String, File> result = new LinkedHashMap<>();
    for (RomSet set : chain) {
      File file = findZip(folder, set.name());
      if (file != null) {
        result.put(set.name(), file);
      }
    }
    return result;
  }

  @Nullable
  private static File findZip(@NonNull File folder, @NonNull String rom) {
    File file = FolderLookupService.findIgnoreCase(folder, rom + ".zip");
    return file.isFile() ? file : null;
  }

  /**
   * @return the names and checksums of the files, null if the file is no valid zip
   */
  @Nullable
  private Content getContent(@NonNull File file) {
    return cached(zips, file, f -> {
      // only the directory at the end of the file is read, nothing is unpacked
      try (ZipFile zip = new ZipFile(f, StandardCharsets.ISO_8859_1)) {
        Set<String> names = new HashSet<>();
        Set<Long> checksums = new HashSet<>();
        zip.stream().filter(e -> !e.isDirectory()).forEach(e -> {
          names.add(FilenameUtils.getName(e.getName()).toLowerCase(Locale.ROOT).replace(' ', '?'));
          checksums.add(e.getCrc());
        });
        return new Content(names, checksums);
      }
      catch (Exception e) {
        LOG.info("ROM file \"{}\" is not readable: {}", f.getAbsolutePath(), e.getMessage());
        return null;
      }
    });
  }

  //------------------------------------------- installed PinMAME ----------------------------------------------------

  /**
   * @return the checksums of all ROM files the PinMAME of the table knows, null if they are not available
   */
  @Nullable
  private Set<Long> getInstalledChecksums(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null) {
      return null;
    }
    List<File> files = new ArrayList<>();
    if (folderLookupService.isPinMamePluginUsed(game)) {
      File[] plugin = emulator.getInstallationFolder() != null
          ? new File(emulator.getInstallationFolder(), "plugins/pinmame").listFiles((dir, name) -> PLUGIN_LIBRARY.matcher(name).matches()) : null;
      if (plugin != null) {
        files.addAll(List.of(plugin));
      }
    }
    else if (!StringUtils.isEmpty(emulator.getMameDirectory())) {
      VPINMAME_LIBRARIES.forEach(name -> files.add(new File(emulator.getMameFolder(), name)));
    }
    Set<Long> result = new HashSet<>();
    for (File file : files) {
      Set<Long> checksums = file.isFile() ? cached(libraries, file, RomSetService::readLibrary) : null;
      if (checksums != null) {
        result.addAll(checksums);
      }
    }
    return result.isEmpty() ? null : result;
  }

  /**
   * The hashes of the ROM files are compiled into PinMAME as text: {@code c:34fd2d7d#s:<sha1>#}
   */
  @Nullable
  static Set<Long> readLibrary(@NonNull File file) {
    try {
      byte[] bytes = Files.readAllBytes(file.toPath());
      Set<Long> result = new HashSet<>();
      for (int i = 0; i < bytes.length - 3; i++) {
        if (bytes[i] != 'c' || bytes[i + 1] != ':') {
          continue;
        }
        long value = 0;
        int end = i + 2;
        while (end < bytes.length && end < i + 10 && Character.digit(bytes[end], 16) >= 0) {
          value = value << 4 | Character.digit(bytes[end], 16);
          end++;
        }
        if (end > i + 2 && end < bytes.length && bytes[end] == '#') {
          result.add(value);
        }
      }
      return result.size() >= MIN_LIBRARY_CHECKSUMS ? result : null;
    }
    catch (IOException e) {
      LOG.warn("Failed to read the ROM checksums of \"{}\": {}", file.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  @Nullable
  private static <T> T cached(@NonNull Map<File, Cached<T>> cache, @NonNull File file, java.util.function.@NonNull Function<File, @Nullable T> reader) {
    File key = file.getAbsoluteFile();
    long modified = key.lastModified();
    long size = key.length();
    Cached<T> cached = cache.get(key);
    if (cached == null || cached.modified() != modified || cached.size() != size) {
      cached = new Cached<>(modified, size, reader.apply(key));
      cache.put(key, cached);
    }
    return cached.value();
  }
}
