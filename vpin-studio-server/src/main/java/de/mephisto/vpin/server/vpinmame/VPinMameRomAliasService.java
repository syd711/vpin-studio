package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.server.textedit.TextFileContent;
import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameEmulator;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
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
   * Resolves the alias with the alias file of the table folder (VPX 10.8.1 layout) first, VPMAlias.txt next.
   */
  @Nullable
  public String getRomForAlias(@NonNull GameEmulator emulator, @Nullable File gameFolder, @Nullable String romAlias) {
    if (romAlias != null && gameFolder != null) {
      String rom = getTableAliasMapping(gameFolder).get(romAlias.trim());
      if (!StringUtils.isEmpty(rom)) {
        return rom.trim();
      }
    }
    return getRomForAlias(emulator, romAlias);
  }

  /**
   * @return alias name to ROM name of pinmame/alias.txt in the given table folder, empty if there is none
   */
  @NonNull
  public static Map<String, String> getTableAliasMapping(@NonNull File tableFolder) {
    File aliasFile = new File(tableFolder, TABLE_ALIAS_FILE);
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
    if (StringUtils.isEmpty(rom) || StringUtils.isEmpty(alias)) {
      return;
    }
    File aliasFile = new File(tableFolder, TABLE_ALIAS_FILE);
    Map<String, String> mapping = new LinkedHashMap<>(getTableAliasMapping(tableFolder));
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


  public boolean deleteAlias(GameEmulator gameEmulator, String romAlias) {
    if (!StringUtils.isEmpty(romAlias)) {
      Map<String, String> mapping = loadAliasMapping(gameEmulator, romAlias);
      saveAliasFile(gameEmulator, mapping);
      clearCache(gameEmulator);
      LOG.info("Removed alias entry {}", romAlias);
    }
    return true;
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

  private Map<String, String> loadAliasMapping(@NonNull GameEmulator emulator, @Nullable String skipEntry) {
    Map<String, String> aliasToRomMapping = new HashMap<>();
    File vpmAliasFile = getVPMAliasFile(emulator);
    try {
      if (vpmAliasFile.exists()) {
        FileInputStream fileInputStream = new FileInputStream(vpmAliasFile);
        List<String> mappings = IOUtils.readLines(fileInputStream, "utf8");
        fileInputStream.close();

        for (String mapping : mappings) {
          if (mapping.contains(",")) {
            if (skipEntry != null && mapping.contains(skipEntry)) {
              continue;
            }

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
      aliasNamToRom.put(gameEmulator.getId(), loadAliasMapping(gameEmulator, null));
    }
//    LOG.info("Loaded Alias Mappings:");
    Set<Map.Entry<Integer, Map<String, String>>> entries = aliasNamToRom.entrySet();
    for (Map.Entry<Integer, Map<String, String>> entry : entries) {
//      LOG.info("Alias Mappings for emulator " + entry.getKey() + ": " + entry.getValue().size());
    }
  }

  public void writeAlias(@NonNull GameEmulator gameEmulator, String rom, String alias) {
    if (!StringUtils.isEmpty(rom) && !StringUtils.isEmpty(alias)) {
      Map<String, String> mapping = loadAliasMapping(gameEmulator, null);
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
