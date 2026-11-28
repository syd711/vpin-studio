package de.mephisto.vpin.connectors.vps;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.connectors.vps.model.VPSChanges;
import de.mephisto.vpin.connectors.vps.model.VpsAuthoredUrls;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

public class VPS {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public final static String URL = "https://virtualpinballspreadsheet.github.io/vps-db/db/vpsdb.json";
  public final static String BASE_URL = "https://virtualpinballspreadsheet.github.io";

  private static final ObjectMapper objectMapper;

  private final static boolean skipUpdates = false;

    static {
        objectMapper = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
                .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
                .build();
    }

  private final List<VpsSheetChangedListener> listeners = new ArrayList<>();

  private List<VpsTable> tables = new ArrayList<>();

  /**
   * Progress of a running {@link #update(List)} download, read by pollers from other threads.
   */
  private volatile boolean downloading = false;
  private volatile long downloadedBytes = 0;
  private volatile long totalBytes = -1;

  public boolean isDownloading() {
    return downloading;
  }

  public long getDownloadedBytes() {
    return downloadedBytes;
  }

  /**
   * @return the size of the database file, -1 when the server did not send a content length
   */
  public long getTotalBytes() {
    return totalBytes;
  }

  public void addChangeListener(VpsSheetChangedListener listener) {
    this.listeners.add(listener);
  }

  //----------------- 

  public static String getVpsTableUrl(String tableId, String versionId) {
    String url = getVpsTableUrl(tableId);
    if (versionId != null) {
      url += "#" + versionId;
    }
    return url;
  }

  public static String getVpsTableUrl(String tableId) {
    return BASE_URL + "/?game=" + tableId + "&fileType=table";
  }

  public static boolean isVpsTableUrl(String url) {
    return url.startsWith(BASE_URL);
  }

  public static String getVpsBaseUrl() {
    return BASE_URL;
  }

  //----------------- 

  public VPS() {
    File vpsDbFile = this.getVpsDbFile();
    if (!vpsDbFile.getParentFile().exists()) {
      vpsDbFile.getParentFile().mkdirs();
    }
  }

  public VpsTable getTableById(String id) {
    if (this.tables != null) {
      return this.tables.stream().filter(t -> t.getId() != null && t.getId().equals(id)).findFirst().orElse(null);
    }
    return null;
  }

  public List<VpsTable> getTables() {
    return tables;
  }

  //----------------- FINDERS

  public List<VpsTable> find(String searchTerm) {
    return find(searchTerm, null);
  }

  /**
   * The ROM is only used for the asset search in the asset dialog.
   *
   * @param searchTerm
   * @param rom
   * @return
   */
  public List<VpsTable> find(String searchTerm, String rom) {
    String term = searchTerm;
    term = term.replaceAll("_", " ");
    term = term.replaceAll("'", " ");
    term = term.replaceAll("-", " ");
    term = term.replaceAll("\\.", " ");
    term = term.replaceAll("The ", "");
    term = term.replaceAll(", The", "");
    if (term.contains("(")) {
      term = term.substring(0, term.indexOf("("));
    }
    term = term.toLowerCase().trim();

    List<VpsTable> results = findInternal(term, rom);

    while (results.isEmpty()) {
      if (term.contains(" ")) {
        term = term.substring(0, term.lastIndexOf(" "));
      }
      else {
        break;
      }
      results = findInternal(term, rom);
    }

    return results;
  }

  private List<VpsTable> findInternal(String term, String rom) {
    List<VpsTable> results = new ArrayList<>();
    for (VpsTable table : this.tables) {
      List<VpsAuthoredUrls> romFiles = table.getRomFiles();
      if (romFiles != null && rom != null) {
        for (VpsAuthoredUrls romFile : romFiles) {
          if (romFile.getVersion() != null && romFile.getVersion().equalsIgnoreCase(rom)) {
            results.add(table);
            return results;
          }
        }
      }

      String name = table.getName().toLowerCase();
      name = name.replaceAll("-", " ");
      name = name.replaceAll("'", " ");
      name = name.replaceAll("'", " ");
      name = name.replaceAll("&", "and");
      if (!name.contains(term)) {
        continue;
      }
      results.add(table);
    }

    return results;
  }

  //----------------- LOADERS

    private File vpsDbFile;
    private File getVpsDbFile() {
        if (vpsDbFile != null) {
            return vpsDbFile;
        }
        File folder = new File("./resources");
        if (!folder.exists()) {
            folder = new File("../resources");
        }
        vpsDbFile = new File(folder, "vpsdb.json");
        return vpsDbFile;
    }

  public void loadTables(InputStream in) {
    try {
      VpsTable[] vpsTables = objectMapper.readValue(in, VpsTable[].class);
      this.tables = Arrays.asList(vpsTables);
//          .filter(t -> t.getFeatures() == null || t.getFeatures().isEmpty() || t.getFeatures().contains(VpsFeatures.VPX) || !t.getFeatures().contains(VpsFeatures.FP))
//          .collect(Collectors.toList());
      LOG.info(this.tables.size() + " Tables loaded from database");
    }
    catch (Exception e) {
      LOG.error("Failed to load VPS json: " + e.getMessage(), e);
      this.tables = Collections.emptyList();
    }
  }

  public List<VpsDiffer> update() {
    return this.update(Collections.emptyList());
  }

  public List<VpsDiffer> update(List<String> authorDenyList) {
    if (skipUpdates) {
      LOG.warn("VPS updates are skipped.");
      return Collections.emptyList();
    }

    File vpsDbFile = getVpsDbFile();

    downloadedBytes = 0;
    totalBytes = -1;
    downloading = true;
    try {
      LOG.info("Downloading " + VPS.URL);
      java.net.URL url = URI.create(VPS.URL).toURL();
      HttpURLConnection connection = (HttpURLConnection) url.openConnection();
      totalBytes = connection.getContentLengthLong();
      File tmp = new File(vpsDbFile.getParentFile(), vpsDbFile.getName() + ".tmp");
      if (tmp.exists() && !tmp.delete()) {
        LOG.error("Failed to delete existing tmp file vpsdb.json.tmp");
      }
      try (BufferedInputStream in = new BufferedInputStream(connection.getInputStream());
           FileOutputStream fileOutputStream = new FileOutputStream(tmp)) {
        byte[] dataBuffer = new byte[8192];
        int bytesRead;
        while ((bytesRead = in.read(dataBuffer, 0, dataBuffer.length)) != -1) {
          fileOutputStream.write(dataBuffer, 0, bytesRead);
          downloadedBytes += bytesRead;
        }
      }

      long oldSize = 0;
      if (vpsDbFile.exists()) {
        oldSize = vpsDbFile.length();
      }

      if (vpsDbFile.exists() && !vpsDbFile.delete()) {
        LOG.error("Failed to delete vpsdb.json");
      }

      if (!tmp.renameTo(vpsDbFile)) {
        LOG.error("Failed to rename vpsdb.json");
        return Collections.emptyList();
      }

      LOG.info("Written " + vpsDbFile.getAbsolutePath() + ", (" + oldSize + " vs " + vpsDbFile.length() + " bytes)");
    }
    catch (IOException e) {
      LOG.error("VPS download failed: " + e.getMessage());
    }
    finally {
      downloading = false;
    }

    // save old tables
    List<VpsTable> oldTables = this.tables;

    if (reload() && !oldTables.isEmpty() && !this.tables.isEmpty()) {
      List<VpsDiffer> diffs = this.diff(oldTables, this.tables, authorDenyList);
      if (!diffs.isEmpty()) {
        LOG.info("VPS download detected " + diffs.size() + " changes, notifying " + listeners.size() + " listeners...");
        for (VpsSheetChangedListener listener : listeners) {
          listener.vpsSheetChanged(diffs);
          LOG.info("Notified VPS change listener \"" + listener.getClass().getName() + "\"");
        }
      }
      else {
        LOG.info("VPS had no changes, skipped update listeners.");
      }
      return diffs;
    }
    return Collections.emptyList();
  }

    public OffsetDateTime getChangeDate() {
        return OffsetDateTime.ofInstant(Instant.ofEpochMilli(getVpsDbFile().lastModified()), ZoneId.systemDefault());
    }

  public boolean reload() {
    File vpsDbFile = getVpsDbFile();
    if (vpsDbFile.exists()) {
      try (InputStream fin = new FileInputStream(vpsDbFile)) {
        loadTables(fin);
        return true;
      }
      catch (IOException e) {
        LOG.error("Failed to reload VPS file: " + e.getMessage(), e);
      }
    }
    return false;
  }

  //----------------- DIFFS

  public List<VpsDiffer> diff(List<VpsTable> oldTables, List<VpsTable> newTables, List<String> authorDenyList) {
    if (oldTables == null || newTables == null) {
      LOG.info("Skipping VPS diff, because lists are empty.");
      return Collections.emptyList();
    }

    LOG.info("Differing " + oldTables.size() + " old tables against " + newTables.size() + " new tables.");
    List<VpsDiffer> diff = new ArrayList<>();
    for (VpsTable newTable : newTables) {
      Optional<VpsTable> oldTable = oldTables.stream().filter(t -> t.getId() != null && t.getId().equalsIgnoreCase(newTable.getId())).findFirst();
      VpsDiffer tableDiff = new VpsDiffer(newTable, oldTable.orElse(null), authorDenyList);
      VPSChanges changes = tableDiff.getChanges();
      if (!changes.isEmpty()) {
        LOG.info("Updates for \"" + newTable.getDisplayName() + "\": " + changes.getChanges().stream().map(c -> c.getDiffType().toString()).collect(Collectors.joining(", ")));
        diff.add(tableDiff);
      }
    }

    Collections.sort(diff, Comparator.comparing(VpsDiffer::getDisplayName));
    return diff;
  }
}
