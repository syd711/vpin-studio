package de.mephisto.vpin.server.frontend.standalone;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A playlist of the Standalone mode, which has no frontend that stores it.
 */
@Entity
@Table(name = "Playlists")
public class StandalonePlaylist {
  @Id
  @Column(name = "id", nullable = false, unique = true)
  private int id;

  private String name;

  private String mediaName;

  /**
   * null if the playlist has tables of all emulators
   */
  private Integer emulatorId;

  private Integer menuColor;

  /**
   * comma separated, in the order of the playlist
   */
  @Column(columnDefinition = "TEXT")
  private String gameIds;

  public int getId() {
    return id;
  }

  public void setId(int id) {
    this.id = id;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getMediaName() {
    return mediaName;
  }

  public void setMediaName(String mediaName) {
    this.mediaName = mediaName;
  }

  public Integer getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(Integer emulatorId) {
    this.emulatorId = emulatorId;
  }

  public Integer getMenuColor() {
    return menuColor;
  }

  public void setMenuColor(Integer menuColor) {
    this.menuColor = menuColor;
  }

  public String getGameIds() {
    return gameIds;
  }

  public void setGameIds(String gameIds) {
    this.gameIds = gameIds;
  }
}
