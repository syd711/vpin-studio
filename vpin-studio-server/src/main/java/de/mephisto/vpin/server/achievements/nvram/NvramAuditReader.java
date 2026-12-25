package de.mephisto.vpin.server.achievements.nvram;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import net.nvrams.mapping.map.NVRamGameState;
import net.nvrams.mapping.map.NVRamMap;
import net.nvrams.mapping.map.NVRamMapParser;
import net.nvrams.mapping.map.NVRamMapping;
import net.nvrams.mapping.map.SparseMemory;
import net.nvrams.mapping.spike.SpikeAuditMemory;
import net.nvrams.mapping.spike.SpikeGameReader;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Reads the audits of a .nv file the way the Achievement Watcher sees them (labels from {@link MapFieldExtractor}),
 * but decodes the values with the java-pinmame-nvmaps library, which respects the platform memory layout.
 */
public class NvramAuditReader {
  private static final Logger LOG = LoggerFactory.getLogger(NvramAuditReader.class);

  private static final Set<String> TEXT_ENCODINGS = Set.of("ch", "wpc_rtc", "raw");
  /** larger than the NVRAM of every platform, the rest is passed as PinMAME data and ignored */
  private static final int EMPTY_NVRAM_SIZE = 0x100000;

  private final ObjectMapper mapper = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  private final File mapFolder;
  private final NVRamMapParser parser;
  private final RomMapResolver resolver;
  private final int romCount;
  private final Map<String, List<MapField>> fieldCache = new ConcurrentHashMap<>();

  public NvramAuditReader(@NonNull File mapFolder) {
    this.mapFolder = mapFolder;
    this.parser = new NVRamMapParser(mapFolder.getAbsolutePath() + File.separator);
    Set<String> roms = parser.getSupportedRoms().stream().filter(r -> !r.startsWith("_")).collect(Collectors.toSet());
    this.resolver = new RomMapResolver(roms);
    this.romCount = roms.size();
  }

  /**
   * @return the number of ROMs listed in the map index.
   */
  public int getSupportedRomCount() {
    return romCount;
  }

  /**
   * @return the ROM whose map is used for the given ROM (exact or family fallback), null if not supported.
   */
  @Nullable
  public String resolveMapRom(@Nullable String rom) {
    String resolved = resolver.resolve(rom);
    if (resolved == null) {
      return null;
    }
    // A SPIKE layout is exact-ROM data, never a family alias.
    if (rom != null && !rom.equalsIgnoreCase(resolved)) {
      try {
        if (SpikeAuditMemory.isSpikeMap(parser.getMap(resolved))
            || SpikeGameReader.supportedRoms().contains(rom.toLowerCase(Locale.ROOT))) {
          return null;
        }
      }
      catch (IOException e) {
        return null;
      }
    }
    return resolved;
  }

  public boolean isSupported(@Nullable String rom) {
    return resolveMapRom(rom) != null;
  }

  /**
   * The fields of the map used for the ROM, in Watcher order.
   */
  @NonNull
  public List<MapField> getFields(@NonNull String rom) {
    String mapRom = resolveMapRom(rom);
    if (mapRom == null) {
      return Collections.emptyList();
    }
    return fieldCache.computeIfAbsent(mapRom, r -> {
      try {
        String mapPath = parser.mapPathForRom(r);
        if (mapPath == null) {
          return Collections.emptyList();
        }
        JsonNode json = mapper.readTree(new File(mapFolder, mapPath));
        return MapFieldExtractor.extract(json);
      }
      catch (Exception e) {
        LOG.error("Failed to read NVRAM map fields for {}: {}", r, e.getMessage());
        return Collections.emptyList();
      }
    });
  }

  /**
   * The audits decoded from an empty NVRAM. Rule generation only looks at which fields decode to numbers, so the
   * rules generated from these audits are the same as the ones generated from a real .nv file, but they only
   * depend on the map.
   */
  @NonNull
  public Map<String, Object> getSyntheticAudits(@NonNull String rom) {
    String mapRom = resolveMapRom(rom);
    if (mapRom == null) {
      return Collections.emptyMap();
    }
    try {
      NVRamMap map = parser.getMap(mapRom);
      if (SpikeAuditMemory.isSpikeMap(map)) {
        return decodeFields(mapRom, SpikeAuditMemory.synthetic(map));
      }
    }
    catch (IOException e) {
      LOG.warn("Cannot generate SPIKE-1 rules for {}: {}", mapRom, e.getMessage());
      return Collections.emptyMap();
    }
    return read(mapRom, new byte[EMPTY_NVRAM_SIZE]).audits();
  }

  /**
   * @return the path of the map file used for the ROM, relative to the map folder, e.g. "maps/williams/wpc/afm_113.map.json".
   */
  @Nullable
  public String getMapPath(@Nullable String rom) {
    String mapRom = resolveMapRom(rom);
    if (mapRom == null) {
      return null;
    }
    try {
      return parser.mapPathForRom(mapRom);
    }
    catch (IOException e) {
      return null;
    }
  }

  @NonNull
  public File getMapFolder() {
    return mapFolder;
  }

  /**
   * Reads all field values of the .nv file. Numbers are returned as {@link Long}, text fields as {@link String}.
   */
  @NonNull
  public NvramSnapshot read(@NonNull String rom, @Nullable File nvFile) {
    String mapRom = resolveMapRom(rom);
    if (mapRom == null || nvFile == null || !nvFile.exists()) {
      return NvramSnapshot.empty();
    }
    try {
      byte[] data = Files.readAllBytes(nvFile.toPath());
      return read(mapRom, data);
    }
    catch (IOException e) {
      LOG.error("Failed to read {}: {}", nvFile.getAbsolutePath(), e.getMessage());
      return NvramSnapshot.empty();
    }
  }

  @NonNull
  public NvramSnapshot read(@NonNull String mapRom, byte[] data) {
    try {
      NVRamMap map = parser.getMap(mapRom);
      if (map == null) {
        return NvramSnapshot.empty();
      }
      SparseMemory memory = parser.getMemory(map, data);
      return new NvramSnapshot(decodeFields(mapRom, memory), readPlayerCount(map, memory));
    }
    catch (Exception e) {
      LOG.error("Failed to decode NVRAM for {}: {}", mapRom, e.getMessage(), e);
      return NvramSnapshot.empty();
    }
  }

  public boolean isSpikeRom(@NonNull String rom) throws IOException {
    // the parser only knows the ROMs of the index and logs a warning for aliases
    String mapRom = resolveMapRom(rom);
    return mapRom != null && SpikeAuditMemory.isSpikeMap(parser.getMap(mapRom));
  }

  /** Read a confirmed boundary with the same map and field labels used by the rule evaluator. */
  @NonNull
  public NvramSnapshot readSpike(@NonNull String rom, SpikeGameReader.AuditSnapshot snapshot,
                                 int generation) throws IOException {
    if (!rom.equals(resolveMapRom(rom))) {
      throw new IOException("No exact SPIKE-1 map for " + rom);
    }
    SparseMemory memory = SpikeAuditMemory.read(parser.getMap(rom), snapshot, generation);
    return new NvramSnapshot(decodeFields(rom, memory), 1);
  }

  private Map<String, Object> decodeFields(String rom, SparseMemory memory) {
    Map<String, Object> values = new LinkedHashMap<>();
    for (MapField field : getFields(rom)) {
      Object value = decode(field.node(), memory);
      if (value != null) {
        values.put(field.label(), value);
      }
    }
    return values;
  }

  @Nullable
  private Object decode(@NonNull JsonNode node, @NonNull SparseMemory memory) {
    try {
      JsonNode n = node;
      String encoding = node.has("encoding") ? node.get("encoding").asString() : null;
      if (encoding == null) {
        // the Watcher decodes fields without encoding as unsigned integers
        ObjectNode copy = ((ObjectNode) node).deepCopy();
        copy.put("encoding", "int");
        n = copy;
        encoding = "int";
      }
      NVRamMapping mapping = mapper.treeToValue(n, NVRamMapping.class);
      if (TEXT_ENCODINGS.contains(encoding)) {
        String text = "ch".equals(encoding) ? mapping.getTextValue(memory) : mapping.formatEntry(memory, Locale.ENGLISH);
        return text != null ? text.trim() : null;
      }
      return mapping.getValue(memory);
    }
    catch (Exception e) {
      return null;
    }
  }

  @Nullable
  private Integer readPlayerCount(NVRamMap map, SparseMemory memory) {
    try {
      NVRamGameState gameState = map.getGameState();
      if (gameState != null && gameState.getPlayerCount() != null) {
        Long v = gameState.getPlayerCount().getValue(memory);
        return v != null ? v.intValue() : null;
      }
    }
    catch (Exception e) {
      //ignore
    }
    return null;
  }
}
