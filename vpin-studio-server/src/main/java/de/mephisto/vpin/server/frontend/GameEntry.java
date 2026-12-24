package de.mephisto.vpin.server.frontend;

import jakarta.persistence.*;

/**
 * Hold mapping between filename and gameId for connectors that do not manage id
 * pinballX, Standalone
 */
@Entity
@Table(name = "GameEntry")
public class GameEntry {

  @Id
  @Column(name = "id", nullable = false, unique = true)
  private int id;

  @Column(nullable = false)
  private int emuId;

  @Column(nullable = false)
  private String filename;

  /**
   * The competition ids of the table, the counterpart of the "TourneyID" column of PinUP Popper.
   */
  @Column
  private String tourneyId;

  /**
   * The JSON of the StandaloneTableData, null for the other frontends or if the table only has default values.
   */
  @Column(columnDefinition = "TEXT")
  private String tableData;

  /**
   * The play statistics of the Standalone mode, null for the other frontends. The counters of VPX 10.9 in the ".info"
   * file of the table are added to them, as far as they exceed the values that are already included, see
   * StandaloneConnector.
   */
  @Column
  private Integer plays;

  @Column
  private Integer playedSeconds;

  /** epoch milliseconds */
  @Column
  private Long lastPlayed;

  /** The "VPX.RunCount" of the information file that is already included in the plays */
  @Column
  private Integer infoPlays;

  /** The "VPX.RunTime" of the information file that is already included in the played seconds */
  @Column
  private Integer infoSeconds;

  public GameEntry() {
  }

  public GameEntry(int emuId, String filename, int gameId) {
    this.emuId = emuId;
    this.filename = filename;
    this.id = gameId;
  }
  
  @Override
  public int hashCode() {
    return id;
  }
  @Override
  public boolean equals(Object o) {
    return o instanceof GameEntry ? this.id == ((GameEntry) o).id : false;
  }
  
  public int getEmuId() {
    return emuId;
  }
  public void setEmuId(int emuId) {
    this.emuId = emuId;
  }

  public String getFilename() {
    return filename;
  }
  public void setFilename(String filename) {
    this.filename = filename;
  }

  public String getTourneyId() {
    return tourneyId;
  }
  public void setTourneyId(String tourneyId) {
    this.tourneyId = tourneyId;
  }

  public String getTableData() {
    return tableData;
  }
  public void setTableData(String tableData) {
    this.tableData = tableData;
  }

  public Integer getPlays() {
    return plays;
  }
  public void setPlays(Integer plays) {
    this.plays = plays;
  }

  public Integer getPlayedSeconds() {
    return playedSeconds;
  }
  public void setPlayedSeconds(Integer playedSeconds) {
    this.playedSeconds = playedSeconds;
  }

  public Long getLastPlayed() {
    return lastPlayed;
  }
  public void setLastPlayed(Long lastPlayed) {
    this.lastPlayed = lastPlayed;
  }

  public Integer getInfoPlays() {
    return infoPlays;
  }
  public void setInfoPlays(Integer infoPlays) {
    this.infoPlays = infoPlays;
  }

  public Integer getInfoSeconds() {
    return infoSeconds;
  }
  public void setInfoSeconds(Integer infoSeconds) {
    this.infoSeconds = infoSeconds;
  }

  public int getId() {
    return id;
  }
  public void setId(int id) {
    this.id = id;
  }
}