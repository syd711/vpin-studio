package de.mephisto.vpin.server.vpx;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * The information file of a table in the VPX 10.8.1 file layout (also used by VPX 10.9), see the "Zero install table
 * deployment guidelines" of VPX-10.8.1-FileLayout.md. It is a JSON file next to the table, named after the table file or
 * its folder with the suffix ".info", e.g.
 * <pre>
 * {"Info": {"Title": "Twister", "Authors": ["xxx"], "Manufacturer": "Sega", "Year": 1996, "VPSId": "...", "IPDBId": "..."}}
 * </pre>
 * Only the static "Info" part is read, the "User" part belongs to the frontends.
 */
public class VpxTableInfoFile {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String SUFFIX = "info";

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private String title;
  private String description;
  private final List<String> authors = new ArrayList<>();
  private String manufacturer;
  private Integer year;
  private String vpsId;
  private String ipdbId;

  /**
   * @return the information file next to the given table file, named after the table file first, after its folder
   * second, or null if there is none
   */
  @Nullable
  public static File find(@NonNull File tableFile) {
    File folder = tableFile.getAbsoluteFile().getParentFile();
    if (folder == null) {
      return null;
    }
    List<String> names = List.of(FilenameUtils.getBaseName(tableFile.getName()) + "." + SUFFIX, folder.getName() + "." + SUFFIX);
    for (String name : names) {
      File infoFile = FolderLookupService.findIgnoreCase(folder, name);
      if (infoFile.isFile()) {
        return infoFile;
      }
    }
    return null;
  }

  /**
   * @return the information of the given table file, or null if there is no information file or it can't be read
   */
  @Nullable
  public static VpxTableInfoFile read(@NonNull File tableFile) {
    File infoFile = find(tableFile);
    if (infoFile == null) {
      return null;
    }
    try {
      VpxTableInfoFile info = parse(MAPPER.readTree(infoFile));
      LOG.info("Read table information file \"{}\"", infoFile.getAbsolutePath());
      return info;
    }
    catch (Exception e) {
      LOG.warn("Failed to read table information file \"{}\": {}", infoFile.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  @Nullable
  static VpxTableInfoFile parse(@Nullable JsonNode root) {
    if (root == null || !root.isObject()) {
      return null;
    }
    JsonNode info = root.path("Info");
    if (!info.isObject()) {
      return null;
    }

    VpxTableInfoFile result = new VpxTableInfoFile();
    result.title = getString(info, "Title");
    result.description = getString(info, "Description");
    result.manufacturer = getString(info, "Manufacturer");
    result.vpsId = getString(info, "VPSId");
    result.ipdbId = getString(info, "IPDBId");

    JsonNode year = info.path("Year");
    if (year.isNumber()) {
      result.year = year.asInt();
    }
    else if (year.isString() && StringUtils.isNumeric(year.asString().trim())) {
      result.year = Integer.parseInt(year.asString().trim());
    }

    JsonNode authors = info.path("Authors");
    if (authors.isArray()) {
      for (JsonNode author : authors) {
        if (author.isString() && !StringUtils.isBlank(author.asString())) {
          result.authors.add(author.asString().trim());
        }
      }
    }
    else if (authors.isString() && !StringUtils.isBlank(authors.asString())) {
      result.authors.add(authors.asString().trim());
    }
    return result;
  }

  @Nullable
  private static String getString(@NonNull JsonNode node, @NonNull String field) {
    JsonNode value = node.path(field);
    if (value.isString() || value.isNumber()) {
      String text = value.asString().trim();
      return text.isEmpty() ? null : text;
    }
    return null;
  }

  @Nullable
  public String getTitle() {
    return title;
  }

  @Nullable
  public String getDescription() {
    return description;
  }

  @NonNull
  public List<String> getAuthors() {
    return authors;
  }

  @Nullable
  public String getManufacturer() {
    return manufacturer;
  }

  @Nullable
  public Integer getYear() {
    return year;
  }

  @Nullable
  public String getVpsId() {
    return vpsId;
  }

  @Nullable
  public String getIpdbId() {
    return ipdbId;
  }
}
