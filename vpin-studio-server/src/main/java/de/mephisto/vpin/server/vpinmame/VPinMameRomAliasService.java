package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.server.textedit.TextFileContent;
import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
public class VPinMameRomAliasService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(VPinMameRomAliasService.class);

  private final static String VPM_ALIAS = "VPMAlias.txt";

  private final Map<Integer, Map<String, String>> aliasNamToRom = new java.util.concurrent.ConcurrentHashMap<>();

  private GameCachingService gameCachingService;

  @Autowired
  private EmulatorService emulatorService;

  @Lazy
  @Autowired
  private FolderLookupService folderLookupService;

  @NonNull
  @JsonIgnore
  public File getVPMAliasFile(@NonNull GameEmulator emulator) {
    return new File(emulator.getMameFolder(), VPM_ALIAS);
  }

  /**
   * VPX 10.9 ignores VPMAlias.txt and only reads the alias file of the PinMAME plugin in the table folder,
   * pinmame/alias.txt, which has the same format (one line per table preferred).
   */
  public static final String TABLE_ALIAS_FILE = "pinmame/alias.txt";

  /**
   * The alias file libpinmame reads from the PinMAME folder of the plugin, see {@link #getPluginAliasFile(GameEmulator)}.
   */
  public static final String PLUGIN_ALIAS_FILE = "alias.txt";

  /**
   * Resolves the alias with the alias file of the table folder (VPX 10.8.1 layout) first, the alias.txt of the PinMAME
   * plugin folder of VPX 10.9 next, VPMAlias.txt last.
   */
  @Nullable
  public String getRomForAlias(@NonNull GameEmulator emulator, @Nullable File gameFolder, @Nullable String romAlias) {
    if (romAlias != null && gameFolder != null) {
      String rom = getTableAliasMapping(gameFolder).get(romAlias.trim());
      if (!StringUtils.isEmpty(rom)) {
        return rom.trim();
      }
    }
    File pluginAliasFile = romAlias != null ? getPluginAliasFile(emulator) : null;
    if (pluginAliasFile != null) {
      String rom = getAliasMapping(pluginAliasFile).get(romAlias.trim());
      if (!StringUtils.isEmpty(rom)) {
        return rom.trim();
      }
    }
    return getRomForAlias(emulator, romAlias);
  }

  /**
   * The alias file the PinMAME plugin of VPX 10.9 reads for tables without a pinmame/roms folder next to them:
   * {@code alias.txt} in its PinMAME folder ({@code PinMAMEPath} or the VPinMAME installation), libpinmame
   * {@code CheckGameAlias}. VPMAlias.txt is not read there.
   *
   * @return null for other VPX versions or if there is no PinMAME folder
   */
  @Nullable
  public File getPluginAliasFile(@NonNull GameEmulator emulator) {
    File folder = folderLookupService != null ? folderLookupService.getPinMamePluginFolder(emulator) : null;
    return folder != null ? new File(folder, PLUGIN_ALIAS_FILE) : null;
  }

  /**
   * The alias file the PinMAME plugin of VPX 10.9 reads for the table: pinmame/alias.txt next to the table if there is a
   * pinmame/roms folder, otherwise the one of its PinMAME folder.
   *
   * @return null for other VPX versions or if there is no PinMAME folder; the file may not exist
   */
  @Nullable
  public File getPluginAliasFile(@NonNull Game game) {
    if (game.getGameFolder() != null && new File(game.getGameFolder(), "pinmame/roms").isDirectory()) {
      return new File(game.getGameFolder(), TABLE_ALIAS_FILE);
    }
    return game.getEmulator() != null ? getPluginAliasFile(game.getEmulator()) : null;
  }

  /**
   * Writes the text of an alias.txt of the PinMAME plugin (the previous version is kept as .bak) and invalidates the games
   * of the previous and the new mappings.
   */
  public void writePluginAliasFile(@NonNull File aliasFile, @NonNull String text) throws IOException {
    Set<String> names = new HashSet<>();
    addNames(names, getAliasMapping(aliasFile));
    TextFileContent.write(aliasFile, text, true);
    LOG.info("Written alias file {}", aliasFile.getAbsolutePath());
    addNames(names, getAliasMapping(aliasFile));

    // the file may be shared by several emulators
    if (gameCachingService != null) {
      for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
        names.forEach(name -> gameCachingService.invalidateByRom(emulator.getId(), name));
      }
    }
  }

  private static void addNames(@NonNull Set<String> names, @NonNull Map<String, String> mapping) {
    names.addAll(mapping.keySet());
    names.addAll(mapping.values());
  }

  /**
   * Adds the alias line to the alias.txt of the PinMAME plugin folder of a VPX 10.9 emulator, see
   * {@link #getPluginAliasFile(GameEmulator)}. The file is shared by all tables and may be edited by hand: the line is
   * appended, the file is otherwise kept as it is. An existing mapping of the alias is never changed. Nothing is done
   * for other emulators.
   *
   * @return true if the line was added
   */
  public boolean writePluginAlias(@NonNull GameEmulator emulator, @Nullable String rom, @Nullable String alias) throws IOException {
    File aliasFile = getPluginAliasFile(emulator);
    return aliasFile != null && appendAliasLine(aliasFile, rom, alias);
  }

  /**
   * Appends the line {@code alias,rom} to the alias file, unless it already maps the alias.
   *
   * @return true if the line was added
   */
  public static boolean appendAliasLine(@NonNull File aliasFile, @Nullable String rom, @Nullable String alias) throws IOException {
    if (StringUtils.isEmpty(rom) || StringUtils.isEmpty(alias)) {
      return false;
    }
    String existing = getAliasMapping(aliasFile).get(alias.trim());
    if (existing != null) {
      if (!existing.trim().equalsIgnoreCase(rom.trim())) {
        LOG.warn("{} maps the alias {} to {}, not to {}, it has not been changed", aliasFile.getAbsolutePath(), alias, existing, rom);
      }
      return false;
    }
    // byte preserving, the file may use any encoding, the names are ASCII
    String content = aliasFile.isFile() ? Files.readString(aliasFile.toPath(), StandardCharsets.ISO_8859_1) : "";
    String separator = content.isEmpty() || content.endsWith("\n") ? "" : "\r\n";
    aliasFile.getParentFile().mkdirs();
    Files.writeString(aliasFile.toPath(), content + separator + alias.trim() + "," + rom.trim() + "\r\n", StandardCharsets.ISO_8859_1);
    LOG.info("Added alias mapping {},{} to {}", alias, rom, aliasFile.getAbsolutePath());
    return true;
  }

  /**
   * @return alias name to ROM name of pinmame/alias.txt in the given table folder, empty if there is none
   */
  @NonNull
  public static Map<String, String> getTableAliasMapping(@NonNull File tableFolder) {
    return getAliasMapping(new File(tableFolder, TABLE_ALIAS_FILE));
  }

  /**
   * @return alias name to ROM name of the given alias file (alias.txt, same format as VPMAlias.txt), empty if there is none
   */
  @NonNull
  public static Map<String, String> getAliasMapping(@NonNull File aliasFile) {
    if (!aliasFile.isFile()) {
      return Map.of();
    }
    try {
      return parseAliasLines(TextFileContent.read(aliasFile).normalizedText().split("\\R"));
    }
    catch (IOException e) {
      LOG.error("Error loading {}: {}", aliasFile.getAbsolutePath(), e.getMessage(), e);
      return Map.of();
    }
  }

  /**
   * Adds (or replaces) the alias line of a table to pinmame/alias.txt of its table folder, where the PinMAME plugin of
   * VPX 10.9 looks for it.
   */
  public static void writeTableAlias(@NonNull File tableFolder, @Nullable String rom, @Nullable String alias) throws IOException {
    writeAliasLine(new File(tableFolder, TABLE_ALIAS_FILE), rom, alias);
  }

  /**
   * Adds (or replaces) an alias line of the given alias file (alias.txt), the other lines are kept.
   */
  public static void writeAliasLine(@NonNull File aliasFile, @Nullable String rom, @Nullable String alias) throws IOException {
    if (StringUtils.isEmpty(rom) || StringUtils.isEmpty(alias)) {
      return;
    }
    Map<String, String> mapping = new LinkedHashMap<>(getAliasMapping(aliasFile));
    mapping.put(alias.trim(), rom.trim());
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<String, String> entry : mapping.entrySet()) {
      builder.append(entry.getKey()).append(",").append(entry.getValue()).append("\r\n");
    }
    aliasFile.getParentFile().mkdirs();
    Files.writeString(aliasFile.toPath(), builder.toString(), StandardCharsets.UTF_8);
    LOG.info("Written alias mapping {},{} to {}", alias, rom, aliasFile.getAbsolutePath());
  }

  /**
   * The format is {@code <Alias_Name>[,<Alias_Name>...],<Real_ROM_Name>}.
   */
  @NonNull
  private static Map<String, String> parseAliasLines(@NonNull String[] lines) {
    Map<String, String> aliasToRomMapping = new LinkedHashMap<>();
    for (String line : lines) {
      String mapping = line.trim();
      if (mapping.isEmpty() || mapping.startsWith("#") || mapping.startsWith(";") || !mapping.contains(",")) {
        continue;
      }
      String[] split = mapping.split(",");
      String originalRom = split[split.length - 1].trim();
      for (int i = 0; i < split.length - 1; i++) {
        aliasToRomMapping.put(split[i].trim(), originalRom);
      }
    }
    return aliasToRomMapping;
  }

  @Nullable
  public String getRomForAlias(@NonNull GameEmulator emulator, @Nullable String romAlias) {
    if (romAlias == null) {
      return null;
    }

    Map<String, String> aliasToRomMapping = aliasNamToRom.get(emulator.getId());
    if (aliasToRomMapping != null) {
      Set<Map.Entry<String, String>> entries = aliasToRomMapping.entrySet();
      for (Map.Entry<String, String> entry : entries) {
        String alias = entry.getKey();
        String romName = entry.getValue();

        if (alias.trim().equals(romAlias.trim())) {
          return romName.trim();
        }
      }
    }

    return null;
  }


  /**
   * Removes the alias from VPMAlias.txt and from the alias files of the PinMAME plugin of VPX 10.9: the one of its PinMAME
   * folder and the one next to the table. All other lines of the files are kept.
   *
   * @param tableFolder the folder of the table, null to keep the alias file next to it
   */
  public boolean deleteAlias(@NonNull GameEmulator gameEmulator, @Nullable File tableFolder, @Nullable String romAlias) {
    if (StringUtils.isBlank(romAlias)) {
      return true;
    }
    boolean result = true;
    try {
      File vpmAliasFile = getVPMAliasFile(gameEmulator);
      if (vpmAliasFile.isFile()) {
        String text = TextFileContent.read(vpmAliasFile).normalizedText();
        String updated = removeAlias(text, romAlias);
        if (!updated.equals(text)) {
          writeAliasFile(gameEmulator, updated);
          LOG.info("Removed alias entry {} from {}", romAlias, vpmAliasFile.getAbsolutePath());
        }
      }
    }
    catch (IOException e) {
      LOG.error("Failed to remove the alias {}: {}", romAlias, e.getMessage(), e);
      result = false;
    }

    List<File> pluginFiles = new ArrayList<>();
    pluginFiles.add(getPluginAliasFile(gameEmulator));
    pluginFiles.add(tableFolder != null ? new File(tableFolder, TABLE_ALIAS_FILE) : null);
    for (File aliasFile : pluginFiles) {
      try {
        if (aliasFile != null && aliasFile.isFile()) {
          String text = TextFileContent.read(aliasFile).normalizedText();
          String updated = removeAlias(text, romAlias);
          if (!updated.equals(text)) {
            writePluginAliasFile(aliasFile, updated);
          }
        }
      }
      catch (IOException e) {
        LOG.error("Failed to remove the alias {} from {}: {}", romAlias, aliasFile.getAbsolutePath(), e.getMessage(), e);
        result = false;
      }
    }
    return result;
  }

  public boolean deleteAlias(@NonNull GameEmulator gameEmulator, @Nullable String romAlias) {
    return deleteAlias(gameEmulator, null, romAlias);
  }

  /**
   * Removes the alias from the lines {@code <Alias_Name>[,<Alias_Name>...],<Real_ROM_Name>}. A line without any alias left is
   * removed, comments and the other lines are kept.
   */
  @NonNull
  static String removeAlias(@NonNull String text, @NonNull String romAlias) {
    List<String> result = new ArrayList<>();
    for (String line : text.split("\n", -1)) {
      String mapping = line.trim();
      if (mapping.startsWith("#") || mapping.startsWith(";") || !mapping.contains(",")) {
        result.add(line);
        continue;
      }
      String[] split = mapping.split(",");
      List<String> aliases = new ArrayList<>(Arrays.asList(split).subList(0, Math.max(0, split.length - 1)));
      if (!aliases.removeIf(alias -> alias.trim().equalsIgnoreCase(romAlias.trim()))) {
        result.add(line);
      }
      else if (!aliases.isEmpty()) {
        aliases.add(split[split.length - 1]);
        result.add(String.join(",", aliases));
      }
    }
    return String.join("\n", result);
  }

  public TextEditorFile loadAliasFile(@NonNull GameEmulator emulator) {
    TextEditorFile textEditorFile = new TextEditorFile();
    File vpmAliasFile = getVPMAliasFile(emulator);
    try {
      if (vpmAliasFile.exists()) {
        TextFileContent content = TextFileContent.read(vpmAliasFile);
        textEditorFile.setSize(vpmAliasFile.length());
        textEditorFile.setLastModified(OffsetDateTime.ofInstant(Instant.ofEpochMilli(vpmAliasFile.lastModified()), ZoneId.systemDefault()));
        textEditorFile.setContent(content.normalizedText());
        textEditorFile.setCharset(content.charset().name());
        textEditorFile.setLineSeparator(content.lineSeparator());
      }
      else {
        textEditorFile.setContent("");
        textEditorFile.setLineSeparator(TextFileContent.CRLF);
      }
      textEditorFile.setPath(vpmAliasFile.getAbsolutePath());
      textEditorFile.setVersion(TextFileContent.version(vpmAliasFile));
    }
    catch (IOException e) {
      LOG.error("Error loading {}: {}", vpmAliasFile.getAbsolutePath(), e.getMessage(), e);
    }
    return textEditorFile;
  }

  public void saveAliasFile(@NonNull GameEmulator emulator, @NonNull Map<String, String> mapping) {
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<String, String> set : mapping.entrySet()) {
      builder.append(set.getKey().trim());
      builder.append(",");
      builder.append(set.getValue().trim());
      builder.append("\n");
    }
    saveAliasFile(emulator, builder.toString());
  }

  public void saveAliasFile(@NonNull GameEmulator emulator, @NonNull String text) {
    try {
      writeAliasFile(emulator, text);
    }
    catch (IOException e) {
      LOG.error("Error saving {}: {}", getVPMAliasFile(emulator).getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * Writes the alias file (the previous version is kept as .bak) and invalidates the affected mappings.
   * VPinMAME is a Windows program: the file is written with CRLF line separators, an existing charset is kept.
   */
  public void writeAliasFile(@NonNull GameEmulator emulator, @NonNull String text) throws IOException {
    File vpmAliasFile = getVPMAliasFile(emulator);
    Charset charset = TextFileContent.WINDOWS_1252;
    boolean bom = false;
    if (vpmAliasFile.exists()) {
      TextFileContent existing = TextFileContent.read(vpmAliasFile);
      charset = existing.charset();
      bom = existing.bom();
    }
    String content = TextFileContent.withLineSeparator(text, TextFileContent.CRLF);
    TextFileContent.writeBytes(vpmAliasFile, TextFileContent.encode(content, TextFileContent.charsetFor(content, charset), bom), true);
    LOG.info("Written alias file {}", vpmAliasFile.getAbsolutePath());

    //the games resolved with an alias that has been removed or changed must be invalidated too
    Map<Integer, Set<String>> previousNames = getMappedNames();
    clearCache(emulatorService.getVpxGameEmulators());
    invalidateAliasMappings(previousNames);
  }

  /**
   * All alias and ROM names of the current mappings, by emulator id.
   */
  private Map<Integer, Set<String>> getMappedNames() {
    Map<Integer, Set<String>> names = new HashMap<>();
    for (Map.Entry<Integer, Map<String, String>> entry : aliasNamToRom.entrySet()) {
      Set<String> emulatorNames = names.computeIfAbsent(entry.getKey(), id -> new HashSet<>());
      emulatorNames.addAll(entry.getValue().keySet());
      emulatorNames.addAll(entry.getValue().values());
    }
    return names;
  }

  /**
   * Invalidates the games of the previous and the current mappings.
   */
  private void invalidateAliasMappings(@NonNull Map<Integer, Set<String>> previousNames) {
    if (gameCachingService == null) {
      return;
    }
    Map<Integer, Set<String>> names = getMappedNames();
    for (Map.Entry<Integer, Set<String>> entry : previousNames.entrySet()) {
      names.computeIfAbsent(entry.getKey(), id -> new HashSet<>()).addAll(entry.getValue());
    }
    for (Map.Entry<Integer, Set<String>> entry : names.entrySet()) {
      Set<String> invalidated = new HashSet<>();
      for (String name : entry.getValue()) {
        //invalidateByRom is case-insensitive
        if (invalidated.add(name.trim().toLowerCase())) {
          gameCachingService.invalidateByRom(entry.getKey(), name);
        }
      }
    }
  }

  private Map<String, String> loadAliasMapping(@NonNull GameEmulator emulator) {
    Map<String, String> aliasToRomMapping = new LinkedHashMap<>();
    File vpmAliasFile = getVPMAliasFile(emulator);
    try {
      if (vpmAliasFile.exists()) {
        FileInputStream fileInputStream = new FileInputStream(vpmAliasFile);
        List<String> mappings = IOUtils.readLines(fileInputStream, "utf8");
        fileInputStream.close();

        for (String mapping : mappings) {
          if (mapping.contains(",")) {
            //the format is <Alias_Name>,<Real_ROM_Name>
            String[] split = mapping.split(",");
            String[] aliases = Arrays.copyOfRange(split, 0, split.length - 1);
            String originalRom = split[split.length - 1];
            for (String alias : aliases) {
              aliasToRomMapping.put(alias, originalRom);
            }
          }
        }
      }
    }
    catch (IOException e) {
      LOG.error("Error loading {}: {}", vpmAliasFile.getAbsolutePath(), e.getMessage(), e);
    }
    return aliasToRomMapping;
  }

  public boolean clearCache(List<GameEmulator> gameEmulators) {
    if (gameEmulators == null) {
      return true;
    }
    for (GameEmulator gameEmulator : gameEmulators) {
      clearCache(gameEmulator);
    }
    return true;
  }

  private void clearCache(GameEmulator gameEmulator) {
    aliasNamToRom.remove(gameEmulator.getId());
    if (gameEmulator.isVpxEmulator()) {
      aliasNamToRom.put(gameEmulator.getId(), loadAliasMapping(gameEmulator));
    }
//    LOG.info("Loaded Alias Mappings:");
    Set<Map.Entry<Integer, Map<String, String>>> entries = aliasNamToRom.entrySet();
    for (Map.Entry<Integer, Map<String, String>> entry : entries) {
//      LOG.info("Alias Mappings for emulator " + entry.getKey() + ": " + entry.getValue().size());
    }
  }

  public void writeAlias(@NonNull GameEmulator gameEmulator, String rom, String alias) {
    if (!StringUtils.isEmpty(rom) && !StringUtils.isEmpty(alias)) {
      Map<String, String> mapping = loadAliasMapping(gameEmulator);
      mapping.put(alias, rom);
      saveAliasFile(gameEmulator, mapping);
      LOG.info("Written alias mapping {},{}", alias, rom);
    }
  }

  public void setGameCachingService(GameCachingService gameCachingService) {
    this.gameCachingService = gameCachingService;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
  }
}
