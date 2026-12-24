package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.frontend.GameEntry;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import tools.jackson.databind.ObjectMapper;

/**
 * The table details of the Standalone mode that have no field in the information file of the table (see VpxTableInfoFile).
 * They are stored as JSON with the {@link GameEntry}. The property names are the ones of the {@link TableDetails}.
 */
public class StandaloneTableData {
  private final static Logger LOG = LoggerFactory.getLogger(StandaloneTableData.class);
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private int status = 1;
  private boolean mod;
  private Integer numberOfPlayers;
  private String gameType;
  private String gameVersion;
  private String gameTheme;
  private String category;
  private String designedBy;
  private String notes;
  private String url;
  private String webLink2Url;
  private String mediaSearch;

  // only for tables without an information file, e.g. of Pinball FX or MAME
  private String manufacturer;
  private Integer gameYear;
  private String author;
  private String IPDBNum;
  private String tags;
  private Integer gameRating;
  private String webGameId;
  private String gameDisplayName;

  /**
   * @param hasInfoFile true if the other values are stored in the information file of the table
   */
  @NonNull
  static StandaloneTableData of(@NonNull TableDetails details, boolean hasInfoFile) {
    StandaloneTableData data = new StandaloneTableData();
    BeanUtils.copyProperties(details, data);
    if (hasInfoFile) {
      data.manufacturer = null;
      data.gameYear = null;
      data.author = null;
      data.IPDBNum = null;
      data.tags = null;
      data.gameRating = null;
      data.webGameId = null;
      data.gameDisplayName = null;
    }
    return data;
  }

  /**
   * @return the data of the entry, null if there is none
   */
  @Nullable
  static StandaloneTableData read(@NonNull GameEntry entry) {
    if (entry.getTableData() == null) {
      return null;
    }
    try {
      return MAPPER.readValue(entry.getTableData(), StandaloneTableData.class);
    }
    catch (Exception e) {
      LOG.error("Failed to read the table data of \"{}\": {}", entry.getFilename(), e.getMessage());
      return null;
    }
  }

  /**
   * @return the JSON to store, null if there are only default values
   */
  @Nullable
  String toJson() {
    String json = MAPPER.writeValueAsString(this);
    return json.equals(MAPPER.writeValueAsString(new StandaloneTableData())) ? null : json;
  }

  /**
   * Empty values keep the ones of the table details, e.g. those of the bundled table lists.
   */
  void applyTo(@NonNull TableDetails details) {
    details.setStatus(status);
    details.setMod(mod);
    if (numberOfPlayers != null) {
      details.setNumberOfPlayers(numberOfPlayers);
    }
    if (gameType != null) {
      details.setGameType(gameType);
    }
    if (gameVersion != null) {
      details.setGameVersion(gameVersion);
    }
    if (gameTheme != null) {
      details.setGameTheme(gameTheme);
    }
    if (category != null) {
      details.setCategory(category);
    }
    if (designedBy != null) {
      details.setDesignedBy(designedBy);
    }
    if (notes != null) {
      details.setNotes(notes);
    }
    if (url != null) {
      details.setUrl(url);
    }
    if (webLink2Url != null) {
      details.setWebLink2Url(webLink2Url);
    }
    if (mediaSearch != null) {
      details.setMediaSearch(mediaSearch);
    }
    if (manufacturer != null) {
      details.setManufacturer(manufacturer);
    }
    if (gameYear != null) {
      details.setGameYear(gameYear);
    }
    if (author != null) {
      details.setAuthor(author);
    }
    if (IPDBNum != null) {
      details.setIPDBNum(IPDBNum);
    }
    if (tags != null) {
      details.setTags(tags);
    }
    if (gameRating != null) {
      details.setGameRating(gameRating);
    }
    if (webGameId != null) {
      details.setWebGameId(webGameId);
    }
    if (gameDisplayName != null) {
      details.setGameDisplayName(gameDisplayName);
    }
  }

  public int getStatus() {
    return status;
  }

  public void setStatus(int status) {
    this.status = status;
  }

  public boolean isMod() {
    return mod;
  }

  public void setMod(boolean mod) {
    this.mod = mod;
  }

  public Integer getNumberOfPlayers() {
    return numberOfPlayers;
  }

  public void setNumberOfPlayers(Integer numberOfPlayers) {
    this.numberOfPlayers = numberOfPlayers;
  }

  public String getGameType() {
    return gameType;
  }

  public void setGameType(String gameType) {
    this.gameType = gameType;
  }

  public String getGameVersion() {
    return gameVersion;
  }

  public void setGameVersion(String gameVersion) {
    this.gameVersion = gameVersion;
  }

  public String getGameTheme() {
    return gameTheme;
  }

  public void setGameTheme(String gameTheme) {
    this.gameTheme = gameTheme;
  }

  public String getCategory() {
    return category;
  }

  public void setCategory(String category) {
    this.category = category;
  }

  public String getDesignedBy() {
    return designedBy;
  }

  public void setDesignedBy(String designedBy) {
    this.designedBy = designedBy;
  }

  public String getNotes() {
    return notes;
  }

  public void setNotes(String notes) {
    this.notes = notes;
  }

  public String getUrl() {
    return url;
  }

  public void setUrl(String url) {
    this.url = url;
  }

  public String getWebLink2Url() {
    return webLink2Url;
  }

  public void setWebLink2Url(String webLink2Url) {
    this.webLink2Url = webLink2Url;
  }

  public String getMediaSearch() {
    return mediaSearch;
  }

  public void setMediaSearch(String mediaSearch) {
    this.mediaSearch = mediaSearch;
  }

  public String getManufacturer() {
    return manufacturer;
  }

  public void setManufacturer(String manufacturer) {
    this.manufacturer = manufacturer;
  }

  public Integer getGameYear() {
    return gameYear;
  }

  public void setGameYear(Integer gameYear) {
    this.gameYear = gameYear;
  }

  public String getAuthor() {
    return author;
  }

  public void setAuthor(String author) {
    this.author = author;
  }

  public String getIPDBNum() {
    return IPDBNum;
  }

  public void setIPDBNum(String IPDBNum) {
    this.IPDBNum = IPDBNum;
  }

  public String getTags() {
    return tags;
  }

  public void setTags(String tags) {
    this.tags = tags;
  }

  public String getGameDisplayName() {
    return gameDisplayName;
  }

  public void setGameDisplayName(String gameDisplayName) {
    this.gameDisplayName = gameDisplayName;
  }

  public String getWebGameId() {
    return webGameId;
  }

  public void setWebGameId(String webGameId) {
    this.webGameId = webGameId;
  }

  public Integer getGameRating() {
    return gameRating;
  }

  public void setGameRating(Integer gameRating) {
    this.gameRating = gameRating;
  }
}
