package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The information file of a table in the VPX 10.8.1 file layout (also used by VPX 10.9), see the "Zero install table
 * deployment guidelines" of VPX-10.8.1-FileLayout.md. It is a JSON file next to the table, named after the table file or
 * its folder with the suffix ".info", e.g.
 * <pre>
 * {"Info": {"Title": "Twister", "Authors": ["xxx"], "Manufacturer": "Sega", "Year": 1996, "VPSId": "...", "IPDBId": "..."}}
 * </pre>
 * Only the static "Info" part is read and written, the "User" part belongs to the frontends. The file is written for
 * tables of VPX 10.8.1+ emulators from their {@link TableDetails}, see {@link #write(File, File, TableDetails, String)}.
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
   * @return the information file to write for the given table: the existing one, otherwise one named after the table
   * folder, or after the table file when the table lies directly in the games folder
   */
  @NonNull
  public static File resolveTarget(@NonNull File tableFile, @Nullable File gamesFolder) {
    File existing = find(tableFile);
    if (existing != null) {
      return existing;
    }
    File folder = tableFile.getAbsoluteFile().getParentFile();
    boolean ownFolder = gamesFolder == null || !folder.equals(gamesFolder.getAbsoluteFile());
    String baseName = ownFolder ? folder.getName() : FilenameUtils.getBaseName(tableFile.getName());
    return new File(folder, baseName + "." + SUFFIX);
  }

  /**
   * Creates or updates the information file of the given table with the values of its table details (which are
   * filled from the VPS data sheet by the auto fill) and its VPS id. Other fields of the "Info" part and the "User"
   * part of an existing file are kept, as are the values that are empty in the table details.
   *
   * @return the written file, or null if it is already up to date
   */
  @Nullable
  public static File write(@NonNull File tableFile, @Nullable File gamesFolder, @NonNull TableDetails tableDetails, @Nullable String vpsId) throws Exception {
    File infoFile = resolveTarget(tableFile, gamesFolder);

    ObjectNode root = null;
    if (infoFile.isFile()) {
      try {
        JsonNode existing = MAPPER.readTree(infoFile);
        if (existing != null && existing.isObject()) {
          root = (ObjectNode) existing;
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to read table information file \"{}\", it is recreated: {}", infoFile.getAbsolutePath(), e.getMessage());
      }
    }
    if (root == null) {
      root = MAPPER.createObjectNode();
    }
    ObjectNode original = root.deepCopy();

    ObjectNode info = root.get("Info") instanceof ObjectNode node ? node : root.putObject("Info");
    putIfNotEmpty(info, "Title", tableDetails.getGameDisplayName());
    List<String> authors = splitAuthors(tableDetails.getAuthor());
    if (!authors.isEmpty()) {
      ArrayNode authorsNode = info.putArray("Authors");
      authors.forEach(authorsNode::add);
    }
    putIfNotEmpty(info, "Manufacturer", tableDetails.getManufacturer());
    if (tableDetails.getGameYear() != null && tableDetails.getGameYear() > 0) {
      info.put("Year", tableDetails.getGameYear());
    }
    putIfNotEmpty(info, "VPSId", vpsId);
    putIfNotEmpty(info, "IPDBId", tableDetails.getIPDBNum());

    if (infoFile.isFile() && root.equals(original)) {
      return null;
    }
    Files.writeString(infoFile.toPath(), MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root), StandardCharsets.UTF_8);
    LOG.info("Wrote table information file \"{}\"", infoFile.getAbsolutePath());
    return infoFile;
  }

  /**
   * Removes the VPS id from the information file of the given table, all other values are kept. {@link #write} never
   * does this, it keeps the existing id when no VPS id is given.
   *
   * @return true if the file had a VPS id
   */
  public static boolean removeVpsId(@NonNull File tableFile) throws Exception {
    File infoFile = find(tableFile);
    if (infoFile == null) {
      return false;
    }
    JsonNode root = MAPPER.readTree(infoFile);
    if (root == null || !(root.get("Info") instanceof ObjectNode info) || info.remove("VPSId") == null) {
      return false;
    }
    Files.writeString(infoFile.toPath(), MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root), StandardCharsets.UTF_8);
    LOG.info("Removed the VPS id from table information file \"{}\"", infoFile.getAbsolutePath());
    return true;
  }

  private static void putIfNotEmpty(@NonNull ObjectNode node, @NonNull String field, @Nullable String value) {
    if (!StringUtils.isBlank(value)) {
      node.put(field, value.trim());
    }
  }

  @NonNull
  static List<String> splitAuthors(@Nullable String authors) {
    if (StringUtils.isBlank(authors)) {
      return List.of();
    }
    return Arrays.stream(authors.split("[,;]")).map(String::trim).filter(a -> !a.isEmpty()).toList();
  }

  /**
   * @return the information of the given table file, or null if there is no information file or it can't be read
   */
  @Nullable
  public static VpxTableInfoFile read(@NonNull File tableFile) {
    File infoFile = find(tableFile);
    return infoFile != null ? readInfoFile(infoFile) : null;
  }

  /**
   * @param infoFile the information file itself, see {@link #find(File)}
   * @return its information, or null if it can't be read
   */
  @Nullable
  public static VpxTableInfoFile readInfoFile(@NonNull File infoFile) {
    try {
      VpxTableInfoFile info = parse(MAPPER.readTree(infoFile));
      LOG.debug("Read table information file \"{}\"", infoFile.getAbsolutePath());
      return info;
    }
    catch (Exception e) {
      LOG.warn("Failed to read table information file \"{}\": {}", infoFile.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  /**
   * Copies the values of the "Info" part into the given table details: title, manufacturer, year, authors and IPDB
   * number. Missing values keep the ones of the table details. The VPS id is not copied, see {@link #getVpsId()}.
   */
  public void applyTo(@NonNull TableDetails tableDetails) {
    if (!StringUtils.isEmpty(title)) {
      tableDetails.setGameDisplayName(title);
    }
    if (!StringUtils.isEmpty(manufacturer)) {
      tableDetails.setManufacturer(manufacturer);
    }
    if (year != null) {
      tableDetails.setGameYear(year);
    }
    if (!authors.isEmpty()) {
      tableDetails.setAuthor(String.join(", ", authors));
    }
    if (!StringUtils.isEmpty(ipdbId)) {
      tableDetails.setIPDBNum(ipdbId);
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
