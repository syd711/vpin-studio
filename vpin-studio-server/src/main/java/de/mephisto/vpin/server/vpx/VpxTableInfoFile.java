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
import java.time.Instant;
import java.time.format.DateTimeParseException;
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
 * "VPSVersionId" is an additional field of the Studio next to the "VPSId": the id of the VPS table version.
 * The "User" part belongs to the frontends: its tags, rating and favorite flag are only written in Standalone mode, see
 * {@link UserData}. The "VPX" part has the play counters of VPX 10.9 and is only read. The file is written for
 * tables of VPX 10.8.1+ emulators from their {@link TableDetails}, see {@link #write(File, File, TableDetails, String, String)}.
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
  private String vpsVersionId;
  private String ipdbId;
  private final List<String> tags = new ArrayList<>();
  private int rating;
  private boolean favorite;
  private int runCount;
  private int runTime;
  private Instant lastRun;

  /**
   * The values of the "User" part to write. Null values are kept.
   *
   * @param tags   the tags that replace the existing ones, an empty list removes them
   * @param rating 0 (not rated) to 10
   */
  public record UserData(@Nullable List<String> tags, @Nullable Integer rating, @Nullable Boolean favorite) {
  }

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
   * @return true if the information file is named after the table folder and the folder has several tables. The tables
   * have the same VPS table then, but usually not the same version of it.
   */
  public static boolean isShared(@NonNull File tableFile) {
    File infoFile = find(tableFile);
    if (infoFile == null || FilenameUtils.getBaseName(infoFile.getName()).equalsIgnoreCase(FilenameUtils.getBaseName(tableFile.getName()))) {
      return false;
    }
    String[] tables = infoFile.getParentFile().list((dir, name) -> FilenameUtils.isExtension(name.toLowerCase(), "vpx", "vpt", "fpt"));
    return tables != null && tables.length > 1;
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
   */
  @Nullable
  public static File write(@NonNull File tableFile, @Nullable File gamesFolder, @NonNull TableDetails tableDetails, @Nullable String vpsId,
                           @Nullable String vpsVersionId) throws Exception {
    return write(tableFile, gamesFolder, tableDetails, vpsId, vpsVersionId, null);
  }

  /**
   * @param vpsVersionId the version of the given VPS table, null to keep the existing one if the VPS table is still the
   *                     same, empty to remove it
   * @param userData the values to write into the "User" part, if any. Only for Standalone mode, the other frontends store
   *                 them in their own database.
   * @return the written file, or null if it is already up to date
   */
  @Nullable
  public static File write(@NonNull File tableFile, @Nullable File gamesFolder, @NonNull TableDetails tableDetails, @Nullable String vpsId,
                           @Nullable String vpsVersionId, @Nullable UserData userData) throws Exception {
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
    if (!StringUtils.isBlank(vpsId)) {
      if (!StringUtils.isBlank(vpsVersionId)) {
        info.put("VPSVersionId", vpsVersionId.trim());
      }
      else if (vpsVersionId != null || !vpsId.trim().equals(getString(info, "VPSId"))) {
        info.remove("VPSVersionId");
      }
      info.put("VPSId", vpsId.trim());
    }
    putIfNotEmpty(info, "IPDBId", tableDetails.getIPDBNum());
    if (userData != null) {
      putUserData(root, userData);
    }

    if (infoFile.isFile() && root.equals(original)) {
      return null;
    }
    Files.writeString(infoFile.toPath(), MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root), StandardCharsets.UTF_8);
    LOG.info("Wrote table information file \"{}\"", infoFile.getAbsolutePath());
    return infoFile;
  }

  /**
   * Removes the VPS ids (table and version) from the information file of the given table, all other values are kept. {@link #write} never
   * does this, it keeps the existing id when no VPS id is given.
   *
   * @return true if the file had one of the ids
   */
  public static boolean removeVpsId(@NonNull File tableFile) throws Exception {
    File infoFile = find(tableFile);
    if (infoFile == null) {
      return false;
    }
    JsonNode root = MAPPER.readTree(infoFile);
    if (root == null || !(root.get("Info") instanceof ObjectNode info)) {
      return false;
    }
    boolean hadTableId = info.remove("VPSId") != null;
    boolean hadVersionId = info.remove("VPSVersionId") != null;
    if (!hadTableId && !hadVersionId) {
      return false;
    }
    Files.writeString(infoFile.toPath(), MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root), StandardCharsets.UTF_8);
    LOG.info("Removed the VPS id from table information file \"{}\"", infoFile.getAbsolutePath());
    return true;
  }

  /**
   * Default values are only written to replace existing ones.
   */
  private static void putUserData(@NonNull ObjectNode root, @NonNull UserData userData) {
    ObjectNode user = root.get("User") instanceof ObjectNode node ? node : MAPPER.createObjectNode();
    if (userData.rating() != null && (userData.rating() > 0 || user.has("Rating"))) {
      user.put("Rating", userData.rating());
    }
    if (userData.favorite() != null && (userData.favorite() || user.has("Favorite"))) {
      user.put("Favorite", userData.favorite());
    }
    if (userData.tags() != null) {
      user.remove("Tags");
      if (!userData.tags().isEmpty()) {
        ArrayNode tagsNode = user.putArray("Tags");
        userData.tags().stream().distinct().forEach(tagsNode::add);
      }
    }
    if (!user.isEmpty()) {
      root.set("User", user);
    }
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
   * number. Missing values keep the ones of the table details. The VPS id and the tags are not copied, see
   * {@link #getVpsId()} and {@link #getTags()}.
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
    result.vpsVersionId = getString(info, "VPSVersionId");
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

    for (JsonNode tag : root.path("User").path("Tags")) {
      if (tag.isString() && !StringUtils.isBlank(tag.asString())) {
        result.tags.add(tag.asString().trim());
      }
    }
    result.rating = Math.min(getInt(root.path("User"), "Rating"), 10);
    // VPX writes a boolean, other frontends 1 and 0
    JsonNode favorite = root.path("User").path("Favorite");
    result.favorite = favorite.isBoolean() ? favorite.asBoolean() : getInt(root.path("User"), "Favorite") != 0;

    JsonNode vpx = root.path("VPX");
    result.runCount = getInt(vpx, "RunCount");
    result.runTime = getInt(vpx, "RunTime");
    String lastRun = getString(vpx, "LastRun");
    if (lastRun != null) {
      try {
        result.lastRun = Instant.parse(lastRun);
      }
      catch (DateTimeParseException e) {
        LOG.debug("Invalid last run date \"{}\"", lastRun);
      }
    }
    return result;
  }

  /**
   * @return the value of the field, 0 if there is none or if it is negative
   */
  private static int getInt(@NonNull JsonNode node, @NonNull String field) {
    JsonNode value = node.path(field);
    return value.isNumber() ? (int) Math.clamp(value.asLong(0), 0, Integer.MAX_VALUE) : 0;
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

  /**
   * @return the id of the VPS table version, only valid if it belongs to the VPS table of {@link #getVpsId()}
   */
  @Nullable
  public String getVpsVersionId() {
    return vpsVersionId;
  }

  @Nullable
  public String getIpdbId() {
    return ipdbId;
  }

  /**
   * @return the rating of the "User" part, 0 (not rated) to 10
   */
  public int getRating() {
    return rating;
  }

  public boolean isFavorite() {
    return favorite;
  }

  /**
   * @return the number of games started with VPX 10.9 since the information file exists
   */
  public int getRunCount() {
    return runCount;
  }

  /**
   * @return the seconds played with VPX 10.9 since the information file exists, without pauses
   */
  public int getRunTime() {
    return runTime;
  }

  @Nullable
  public Instant getLastRun() {
    return lastRun;
  }

  /**
   * @return the tags of the "User" part
   */
  @NonNull
  public List<String> getTags() {
    return tags;
  }
}
