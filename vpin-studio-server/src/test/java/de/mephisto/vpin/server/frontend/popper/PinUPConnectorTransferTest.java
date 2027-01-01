package de.mephisto.vpin.server.frontend.popper;

import de.mephisto.vpin.server.playlists.Playlist;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a move hands over inside the Popper database, on a database with the tables of Popper.
 */
public class PinUPConnectorTransferTest {
  private static final int SOURCE = 10;
  private static final int TARGET = 20;

  @TempDir
  File folder;

  private final PinUPConnector connector = new PinUPConnector();

  @BeforeEach
  void setup() throws SQLException {
    connector.dbFilePath = new File(folder, "PUPDatabase.db").getAbsolutePath().replace('\\', '/');
    execute("CREATE TABLE Games (GameID INTEGER PRIMARY KEY, EMUID INTEGER, DateAdded DATETIME)",
        "CREATE TABLE GamesStats (UniqueID INTEGER PRIMARY KEY AUTOINCREMENT, GameID INTEGER, LastPlayed DATETIME, NumberPlays INTEGER DEFAULT (0), TimePlayedSecs INTEGER, HighScores TEXT)",
        "CREATE TABLE PlayLists (PlayListID INTEGER PRIMARY KEY, PlayName TEXT, PlayListType INTEGER, PlayListSQL TEXT, Notes TEXT)",
        "CREATE TABLE PlayListDetails (UniqueID INTEGER PRIMARY KEY AUTOINCREMENT, PlayListID INTEGER, GameID INTEGER NOT NULL, Visible INTEGER DEFAULT (1), DisplayOrder INTEGER DEFAULT (0), LastPlayed DATETIME, NumPlayed INTEGER DEFAULT (0), isFav INTEGER)",
        "INSERT INTO Games VALUES (10, 1, '2022-01-01 10:00:00.000'), (20, 7, '2027-01-01 10:00:00.000')");
  }

  @Test
  void transfer_newEntry() throws SQLException {
    execute("INSERT INTO GamesStats (GameID, LastPlayed, NumberPlays, TimePlayedSecs) VALUES (10, '2026-05-01 10:00:00.000', 12, 3600)",
        "INSERT INTO PlayListDetails (PlayListID, GameID, DisplayOrder, isFav) VALUES (3, 10, 5, 1), (4, 10, 0, 0), (4, 99, 1, 0)");

    connector.transferGameData(SOURCE, TARGET);

    assertThat(query("SELECT NumberPlays || '|' || TimePlayedSecs || '|' || LastPlayed FROM GamesStats WHERE GameID = 20")).isEqualTo("12|3600|2026-05-01 10:00:00.000");
    assertThat(query("SELECT group_concat(PlayListID || ':' || DisplayOrder || ':' || isFav) FROM PlayListDetails WHERE GameID = 20")).isEqualTo("3:5:1,4:0:0");
    assertThat(query("SELECT COUNT(*) FROM PlayListDetails WHERE GameID = 10")).isEqualTo("0");
    assertThat(query("SELECT COUNT(*) FROM PlayListDetails WHERE GameID = 99")).isEqualTo("1");
    assertThat(query("SELECT DateAdded FROM Games WHERE GameID = 20")).isEqualTo("2022-01-01 10:00:00.000");
  }

  @Test
  void transfer_existingEntry_isMerged() throws SQLException {
    execute("INSERT INTO GamesStats (GameID, LastPlayed, NumberPlays, TimePlayedSecs) VALUES (10, '2026-05-01 10:00:00.000', 12, 3600), (20, '2026-12-01 10:00:00.000', 3, NULL)",
        "INSERT INTO PlayListDetails (PlayListID, GameID, isFav) VALUES (3, 10, 1), (3, 20, 0)");

    connector.transferGameData(SOURCE, TARGET);

    assertThat(query("SELECT NumberPlays || '|' || TimePlayedSecs || '|' || LastPlayed FROM GamesStats WHERE GameID = 20")).isEqualTo("15|3600|2026-12-01 10:00:00.000");
    assertThat(query("SELECT COUNT(*) || ':' || MAX(isFav) FROM PlayListDetails WHERE GameID = 20")).isEqualTo("1:1");
  }

  @Test
  void sqlPlaylists_onlyTheQueryIsChanged() throws SQLException {
    execute("INSERT INTO PlayLists VALUES (1, 'VPX', 1, 'SELECT * FROM Games WHERE EMUID=1', 'my notes'), (2, 'FP', 1, 'SELECT * FROM Games WHERE EMUID=4', NULL), (3, 'Mine', 0, '', NULL)");

    assertThat(connector.getSqlPlaylistsToExtend(1, 7)).extracting(Playlist::getName).containsExactly("VPX");
    connector.extendSqlPlaylists(1, 7);

    assertThat(query("SELECT PlayListSQL || '|' || Notes FROM PlayLists WHERE PlayListID = 1")).isEqualTo("SELECT * FROM Games WHERE (EMUID=1 OR EMUID=7)|my notes");
    assertThat(query("SELECT PlayListSQL FROM PlayLists WHERE PlayListID = 2")).isEqualTo("SELECT * FROM Games WHERE EMUID=4");
    assertThat(connector.getSqlPlaylistsToExtend(1, 7)).isEmpty();
  }

  private void execute(String... sql) throws SQLException {
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + connector.dbFilePath); Statement statement = connection.createStatement()) {
      for (String s : sql) {
        statement.execute(s);
      }
    }
  }

  private String query(String sql) throws SQLException {
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + connector.dbFilePath); Statement statement = connection.createStatement();
         ResultSet rs = statement.executeQuery(sql)) {
      return rs.next() ? rs.getString(1) : null;
    }
  }
}
