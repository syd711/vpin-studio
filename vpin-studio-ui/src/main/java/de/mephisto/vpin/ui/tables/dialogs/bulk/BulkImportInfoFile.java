package de.mephisto.vpin.ui.tables.dialogs.bulk;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.File;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The table information file of a table folder in the VPX 10.8.1/10.9 file layout, a JSON file named after the table
 * folder or the table file with the suffix ".info", e.g. {"Info": {"Title": "Twister", "VPSId": "..."}}. The bulk
 * importer only needs the title and the VPS id to match the media of the folder (e.g. "Twister/medias/bg.png").
 * Written by the server, see VpxTableInfoFile.
 */
public class BulkImportInfoFile {
  private static final Logger LOG = LoggerFactory.getLogger(BulkImportInfoFile.class);

  public static final String SUFFIX = "info";
  // folders above the file that are searched when there is no root folder
  private static final int MAX_DEPTH = 3;

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final String title;
  private final String vpsId;

  BulkImportInfoFile(@Nullable String title, @Nullable String vpsId) {
    this.title = title;
    this.vpsId = vpsId;
  }

  @Nullable
  public String getTitle() {
    return title;
  }

  @Nullable
  public String getVpsId() {
    return vpsId;
  }

  /**
   * @return the information file of the folder: the one named after the folder, otherwise the only one in it
   */
  @Nullable
  static File findInFolder(File folder) {
    File[] infoFiles = folder.listFiles(f -> f.isFile() && FilenameUtils.getExtension(f.getName()).equalsIgnoreCase(SUFFIX));
    if (infoFiles == null || infoFiles.length == 0) {
      return null;
    }
    for (File infoFile : infoFiles) {
      if (FilenameUtils.getBaseName(infoFile.getName()).equalsIgnoreCase(folder.getName())) {
        return infoFile;
      }
    }
    return infoFiles.length == 1 ? infoFiles[0] : null;
  }

  @Nullable
  static BulkImportInfoFile read(File infoFile) {
    try {
      JsonNode info = MAPPER.readTree(infoFile).path("Info");
      if (!info.isObject()) {
        return null;
      }
      String title = getString(info, "Title");
      String vpsId = getString(info, "VPSId");
      return title != null || vpsId != null ? new BulkImportInfoFile(title, vpsId) : null;
    }
    catch (Exception e) {
      LOG.warn("Failed to read table information file \"{}\": {}", infoFile.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  @Nullable
  private static String getString(JsonNode node, String field) {
    JsonNode value = node.path(field);
    if (value.isString() || value.isNumber()) {
      String text = value.asString().trim();
      return text.isEmpty() ? null : text;
    }
    return null;
  }

  /**
   * Finds the information file of the table folder a file lies in, reading every folder only once.
   */
  public static class Cache {
    private final Map<File, Optional<BulkImportInfoFile>> folders = new ConcurrentHashMap<>();

    /**
     * @param root the chosen source folder, the search does not go above it. Without one, it goes up a few folders.
     * @return the information file of the nearest folder above the file that has one, or null
     */
    @Nullable
    public BulkImportInfoFile find(File file, @Nullable File root) {
      File folder = file.getParentFile();
      File stop = root != null ? root.getParentFile() : null;
      int depth = 0;
      while (folder != null && !folder.equals(stop) && (root != null || depth < MAX_DEPTH)) {
        Optional<BulkImportInfoFile> info = folders.computeIfAbsent(folder, f -> {
          File infoFile = findInFolder(f);
          return Optional.ofNullable(infoFile != null ? read(infoFile) : null);
        });
        if (info.isPresent()) {
          return info.get();
        }
        if (root != null && folder.equals(root)) {
          break;
        }
        folder = folder.getParentFile();
        depth++;
      }
      return null;
    }
  }
}
