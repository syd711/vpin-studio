package de.mephisto.vpin.server.highscores.parsing.vpreg;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import com.thoughtworks.xstream.core.util.Base64Encoder;
import de.mephisto.vpin.server.highscores.parsing.ScoreParsingSummary;
import de.mephisto.vpin.server.highscores.parsing.vpreg.adapters.*;
import org.apache.poi.poifs.filesystem.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

public class VPRegFile {
  private final static Logger LOG = LoggerFactory.getLogger(VPRegFile.class);

  public static final String ARCHIVE_FILENAME = "vpreg-stg.json";

  private final File vpregFile;
  private String rom;
  private String tablename;


  private final static Map<String, VPRegHighscoreAdapter> adapters = new LinkedHashMap<>();

  static {
    adapters.put("numericList", new NumericListVPRegHighscoreAdapter());
    adapters.put("numericList2", new NumericList2VPRegHighscoreAdapter("HSName%s", "HSPoints%s"));
    adapters.put("numericList3", new NumericList2VPRegHighscoreAdapter("HighscoreInits(%s)", "Highscore(%s)"));
    adapters.put("numericList4", new NumericList2VPRegHighscoreAdapter("Name%s", "High%s", 1));
    adapters.put("singleAnonymousEntry1", new SingleEntryAnonymousVPRegHighscoreAdapter("madscientist", "Score"));
    adapters.put("singleAnonymousEntry2", new SingleEntryAnonymousVPRegHighscoreAdapter("RaygunRunner", "highscore"));
    adapters.put("singleAnonymousEntry3", new SingleEntryAnonymousVPRegHighscoreAdapter("Heatw", "HS"));
    adapters.put("singleAnonymousEntry4", new SingleEntryAnonymousVPRegHighscoreAdapter("SpEyes", "HS"));
    adapters.put("singleAnonymousEntry5", new SingleEntryAnonymousVPRegHighscoreAdapter("JungleQueen", "HighScore5"));
    adapters.put("multiWithLettersEntry", new MultiEntryWithLettersVPRegHighscoreAdapter(Arrays.asList("Gulfstream", "Mariner", "AirAces", "SeaRay"), 5));
    adapters.put("singleAnonymousEntry", new SingleEntryAnonymousVPRegHighscoreAdapter());
    adapters.put("singleWithLettersEntry", new SingleEntryWithLettersVPRegHighscoreAdapter());
    adapters.put("numericListAnonymous", new NumericListAnonymousVPRegHighscoreAdapter("HighScore%s"));
    adapters.put("numericListAnonymous2", new NumericListAnonymousVPRegHighscoreAdapter("sScore%sP"));
    adapters.put("numericListAnonymous3", new NumericListAnonymousVPRegHighscoreAdapter("hsa%s"));
  }

  private ScoreParsingSummary scoreParsingSummary;


  /**
   * Set while a VPX 10.9 {@code VPReg.ini} is open, see {@link VPRegIni}.
   */
  private VPRegIni ini;

  public VPRegFile(File vpregFile, String rom, String tablename) {
    this.vpregFile = vpregFile;
    this.rom = rom;
    this.tablename = tablename;
    this.readHighscores();
  }

  public List<String> getEntries() {
    List<String> result = new ArrayList<>();
    POIFSFileSystem fs = null;
    try {
      fs = open(false);
      DirectoryEntry root = fs.getRoot();
      if (root != null) {
        Iterator<Entry> entries = root.getEntries();
        while (entries.hasNext()) {
          result.add(entries.next().getName());
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read VPReg: {}", e.getMessage(), e);
    }
    finally {
      if (fs != null) {
        try {
          fs.close();
        }
        catch (IOException e) {
          //ignore
        }
      }
    }
    return result;
  }

  public void dump() {
    POIFSFileSystem fs = null;
    try {
      fs = open(false);
      DirectoryEntry root = fs.getRoot();
      if (root != null) {
        Iterator<Entry> entries = root.getEntries();
        while (entries.hasNext()) {
          Entry next = entries.next();
          String folder = next.getName();
          System.out.println("/" + folder);
          if (next.isDirectoryEntry()) {
            DirectoryEntry child = (DirectoryEntry) next;
            Iterator<Entry> childEntries = child.getEntries();
            while (childEntries.hasNext()) {
              Entry childNext = childEntries.next();
              String childName = childNext.getName();

              DocumentNode scoreEntry = (DocumentNode) child.getEntry(childName);
              DocumentInputStream scoreEntryStream = new DocumentInputStream(scoreEntry);
              byte[] scoreContent = new byte[scoreEntryStream.available()];
              scoreEntryStream.read(scoreContent);
              scoreEntryStream.close();

              System.out.println("/" + folder + "/" + childName + " => " + new String(scoreContent));
            }
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read VPReg: {}", e.getMessage(), e);
    }
    finally {
      if (fs != null) {
        try {
          fs.close();
        }
        catch (IOException e) {
          //ignore
        }
      }
    }
  }

  public boolean resetHighscores(long score) {
    POIFSFileSystem fs = null;
    try {
      fs = open(false);
      DirectoryEntry root = fs.getRoot();
      DirectoryEntry gameFolder = getGameDirectory(root);
      if (gameFolder != null) {
        for (VPRegHighscoreAdapter adapter : adapters.values()) {
          if (adapter.isApplicable(gameFolder)) {
            LOG.info("Resetting highscore using {}", adapter.getClass().getSimpleName());
            boolean result = adapter.resetHighscore(fs, gameFolder, score);
            if (ini != null) {
              commit(fs);
            }
            return result;
          }
        }
        commit(fs);
        return true;
      }
    }
    catch (IOException e) {
      throw new RuntimeException(e);
    }
    finally {
      if (fs != null) {
        try {
          fs.close();
        }
        catch (IOException e) {
          //ignore
        }
      }
    }
    return false;
  }

  public String toJson() {
    POIFSFileSystem fs = null;
    try {
      fs = open(true);
      DirectoryEntry root = fs.getRoot();

      DirectoryEntry gameFolder = getGameDirectory(root);
      Map<String, String> target = new LinkedHashMap<>();
      if (gameFolder != null) {
        Set<String> entryNames = gameFolder.getEntryNames();
        for (String entryName : entryNames) {
          DocumentEntry documentEntry = (DocumentEntry) gameFolder.getEntry(entryName);

          DocumentInputStream documentInputStream = new DocumentInputStream(documentEntry);
          byte[] fieldContent = new byte[documentInputStream.available()];
          documentInputStream.read(fieldContent);
          documentInputStream.close();

          target.put(entryName, new Base64Encoder().encode(fieldContent));
        }
      }

      ObjectMapper objectMapper = JsonMapper.builder()
          .enable(SerializationFeature.INDENT_OUTPUT)
          .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
          .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
          .build();
      return objectMapper.writeValueAsString(target);
    }
    catch (Exception e) {
      LOG.error("Failed to read VPReg.stg: {}", e.getMessage(), e);
    }
    finally {
      if (fs != null) {
        try {
          fs.close();
        }
        catch (IOException e) {
          //ignore
        }
      }
    }
    return null;
  }

  public void restore(String data) {
    POIFSFileSystem fs = null;
    try {
      ObjectMapper objectMapper = JsonMapper.builder()
          .enable(SerializationFeature.INDENT_OUTPUT)
          .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
          .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
          .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .build();
      TypeReference<HashMap<String, String>> typeRef = new TypeReference<HashMap<String, String>>() {
      };
      HashMap<String, String> values = objectMapper.readValue(data, typeRef);

      fs = open(false);
      DirectoryEntry root = fs.getRoot();
      DirectoryEntry gameFolder = getOrCreateGameDirectory(root);
      Set<String> entryNames = gameFolder.getEntryNames();

      Set<Map.Entry<String, String>> entries = values.entrySet();
      for (Map.Entry<String, String> entry : entries) {
        String name = entry.getKey();
        byte[] value = new Base64Encoder().decode(entry.getValue());
        if (entryNames.contains(name)) {
          DocumentNode documentEntry = (DocumentNode) gameFolder.getEntry(name);
          POIFSDocument scoreDocument = new POIFSDocument(documentEntry);
          scoreDocument.replaceContents(new ByteArrayInputStream(value));
        }
        else {
          gameFolder.createDocument(entry.getKey(), new ByteArrayInputStream(value));
        }
      }

      commit(fs);
    }
    catch (Exception e) {
      LOG.error("Failed to read VPReg.stg: {}", e.getMessage(), e);
    }
    finally {
      if (fs != null) {
        try {
          fs.close();
        }
        catch (IOException e) {
          //ignore
        }
      }
    }
  }

  public void readHighscores() {
    if (!vpregFile.exists()) {
      return;
    }

    POIFSFileSystem fs = null;
    try {
      fs = open(true);
      DirectoryEntry root = fs.getRoot();
      DirectoryEntry gameFolder = getGameDirectory(root);
      if (gameFolder != null) {
        for (VPRegHighscoreAdapter adapter : adapters.values()) {
          if (adapter.isApplicable(gameFolder)) {
            scoreParsingSummary = adapter.readHighscore(gameFolder);
            break;
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read VPReg.stg: {}", e.getMessage(), e);
    }
    finally {
      if (fs != null) {
        try {
          fs.close();
        }
        catch (IOException e) {
          //ignore
        }
      }
    }
  }

  public void deleteEntry(String amh) {
    POIFSFileSystem fs = null;
    try {
      fs = open(false);
      DirectoryEntry root = fs.getRoot();
      DirectoryEntry gameFolder = getGameDirectory(root);
      if (gameFolder != null) {
        List<String> entryNames = new ArrayList<>(gameFolder.getEntryNames());
        for (String entryName : entryNames) {
          Entry next = gameFolder.getEntry(entryName);
          next.delete();
          LOG.info("Deleted {}", next.getName());
        }
        gameFolder.delete();
        LOG.info("Deleted all entries for {}", gameFolder.getName());
      }

      commit(fs);
    }
    catch (Exception e) {
      LOG.error("Failed to deleting entry from VPReg.stg: {}", e.getMessage(), e);
    }
    finally {
      if (fs != null) {
        try {
          fs.close();
        }
        catch (IOException e) {
          //ignore
        }
      }
    }
  }

  /**
   * Checks if the VPReg.stg has a subfolder that matches the game's ROM name.
   *
   * @param root the root folder of the archive
   * @throws FileNotFoundException
   */
  private DirectoryEntry getGameDirectory(DirectoryEntry root) throws FileNotFoundException {
    Set<String> entryNames = root.getEntryNames();
    for (String entryName : entryNames) {
      if (entryName.equalsIgnoreCase(rom)) {
        return (DirectoryEntry) root.getEntry(entryName);
      }
    }

    for (String entryName : entryNames) {
      if (entryName.equalsIgnoreCase(rom + "_VPX")) {
        return (DirectoryEntry) root.getEntry(entryName);
      }
    }

    if (tablename != null) {
      for (String entryName : entryNames) {
        if (entryName.equalsIgnoreCase(tablename)) {
          return (DirectoryEntry) root.getEntry(entryName);
        }
      }
    }

    return null;
  }

  /**
   * Checks if the VPReg.stg has a subfolder that matches the game's ROM name.
   *
   * @param root the root folder of the archive
   * @throws FileNotFoundException
   */
  private DirectoryEntry getOrCreateGameDirectory(DirectoryEntry root) throws IOException {
    if (root.hasEntry(rom)) {
      return (DirectoryEntry) root.getEntry(rom);
    }

    if (tablename != null && root.hasEntry(tablename)) {
      return (DirectoryEntry) root.getEntry(tablename);
    }

    return root.createDirectory(rom);
  }

  /**
   * Opens the OLE storage of a {@code VPReg.stg}, or the in-memory storage a {@code VPReg.ini} is mapped onto.
   */
  private POIFSFileSystem open(boolean readOnly) throws IOException {
    if (VPRegIni.isIni(vpregFile)) {
      ini = VPRegIni.read(vpregFile);
      return ini.toFileSystem();
    }
    ini = null;
    return new POIFSFileSystem(vpregFile, readOnly);
  }

  private void commit(POIFSFileSystem fs) throws IOException {
    if (ini != null) {
      ini.write(fs);
    }
    else {
      fs.writeFilesystem();
    }
  }

  /**
   * @return true for the {@code VPReg.ini} of VPX 10.9, false for a legacy {@code VPReg.stg}
   */
  public boolean isIni() {
    return VPRegIni.isIni(vpregFile);
  }

  public ScoreParsingSummary getScoreParsingSummary() {
    return scoreParsingSummary;
  }

  public String getCanonicalPath() throws IOException {
    return vpregFile.getCanonicalPath();
  }

  public OffsetDateTime getLastModified() {
    return OffsetDateTime.ofInstant(Instant.ofEpochMilli(vpregFile.lastModified()), ZoneId.systemDefault());
  }

  public boolean isValid() {
    return scoreParsingSummary != null;
  }

  public File getFile() {
    return vpregFile;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof VPRegFile)) return false;

    VPRegFile vpRegFile = (VPRegFile) o;

    return vpregFile.equals(vpRegFile.vpregFile);
  }

  @Override
  public int hashCode() {
    return vpregFile.hashCode();
  }
}
