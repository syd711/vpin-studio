package de.mephisto.vpin.connectors.mania.util;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Connects to the mania database, reads all highscores for all accounts
 * belonging to a given cabinet, and prints INSERT statements that reassign
 * those highscores to a different target account id.
 *
 * Usage: set CABINET_ID and TARGET_ACCOUNT_ID, then run main().
 */
public class RestoreHighscoresSQL {

  private static final String JDBC_URL = "jdbc:mysql://localhost:3306/test";
  private static final String JDBC_USER = "root";
  private static final String JDBC_PASSWORD = "root";

  private static final int CABINET_ID = 358;       // Replace with the source cabinet Id
  private static final int TARGET_ACCOUNT_ID = 803;  // Replace with the target account Id

  public static void main(String[] args) throws Exception {
    Class.forName("com.mysql.cj.jdbc.Driver");
    try (Connection conn = DriverManager.getConnection(JDBC_URL, JDBC_USER, JDBC_PASSWORD)) {
      String sql = generate(conn, CABINET_ID, TARGET_ACCOUNT_ID);
      System.out.println(sql);
    }
  }

  public static String generate(Connection conn, int cabinetId, int targetAccountId) throws SQLException {
    StringBuilder sb = new StringBuilder();

    sb.append("-- ============================================================\n");
    sb.append("-- Restore highscores for cabinet Id = ").append(cabinetId)
      .append(" -> target account Id = ").append(targetAccountId).append("\n");
    sb.append("-- Generated: ").append(new java.util.Date()).append("\n");
    sb.append("-- ============================================================\n\n");

    sb.append("SET FOREIGN_KEY_CHECKS = 0;\n\n");

    // 1. Collect account ids for the cabinet
    List<Integer> accountIds = new ArrayList<>();
    try (PreparedStatement ps = conn.prepareStatement(
        "SELECT Id FROM mania_accounts WHERE CabinetId = ?")) {
      ps.setInt(1, cabinetId);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          accountIds.add(rs.getInt("Id"));
        }
      }
    }

    if (accountIds.isEmpty()) {
      sb.append("-- WARNING: no accounts found for CabinetId = ").append(cabinetId).append("\n");
      sb.append("SET FOREIGN_KEY_CHECKS = 1;\n");
      return sb.toString();
    }

    sb.append("-- Source account ids: ").append(accountIds).append("\n\n");

    // 2. Highscore rows, AccountId replaced with targetAccountId
    String placeholders = repeat("?", accountIds.size(), ", ");
    try (PreparedStatement ps = conn.prepareStatement(
        "SELECT Id, CreationDate, TableName, Score, ScoreText, ScoreType, ScoreSource, VPSTableId, VPSVersionId " +
        "FROM mania_highscores WHERE AccountId IN (" + placeholders + ")")) {
      for (int i = 0; i < accountIds.size(); i++) {
        ps.setInt(i + 1, accountIds.get(i));
      }
      try (ResultSet rs = ps.executeQuery()) {
        sb.append("-- Restore highscores (AccountId remapped to ").append(targetAccountId).append(")\n");
        boolean any = false;
        while (rs.next()) {
          any = true;
          sb.append("INSERT INTO `mania_highscores` (`Id`, `CreationDate`, `AccountId`, `TableName`, `Score`, `ScoreText`, `ScoreType`, `ScoreSource`, `VPSTableId`, `VPSVersionId`) VALUES (");
          sb.append(rs.getLong("Id")).append(", ");
          sb.append(quoted(rs.getString("CreationDate"))).append(", ");
          sb.append(targetAccountId).append(", ");
          sb.append(quoted(rs.getString("TableName"))).append(", ");
          sb.append(rs.getLong("Score")).append(", ");
          sb.append(quoted(rs.getString("ScoreText"))).append(", ");
          sb.append(quoted(rs.getString("ScoreType"))).append(", ");
          sb.append(quoted(rs.getString("ScoreSource"))).append(", ");
          sb.append(quoted(rs.getString("VPSTableId"))).append(", ");
          sb.append(quoted(rs.getString("VPSVersionId")));
          sb.append(") AS new_row\n");
          sb.append("ON DUPLICATE KEY UPDATE\n");
          sb.append("  `AccountId` = new_row.`AccountId`,\n");
          sb.append("  `TableName` = new_row.`TableName`,\n");
          sb.append("  `Score` = new_row.`Score`,\n");
          sb.append("  `ScoreText` = new_row.`ScoreText`,\n");
          sb.append("  `ScoreType` = new_row.`ScoreType`,\n");
          sb.append("  `ScoreSource` = new_row.`ScoreSource`,\n");
          sb.append("  `VPSTableId` = new_row.`VPSTableId`,\n");
          sb.append("  `VPSVersionId` = new_row.`VPSVersionId`;\n");
        }
        if (!any) {
          sb.append("-- No highscores found for the accounts of cabinet ").append(cabinetId).append("\n");
        }
        sb.append("\n");
      }
    }

    sb.append("SET FOREIGN_KEY_CHECKS = 1;\n");
    return sb.toString();
  }

  /** Wraps a value in single quotes, escaping contained quotes, or returns NULL. */
  private static String quoted(String value) {
    if (value == null) return "NULL";
    return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'";
  }

  /** Repeats a token n times, joined by the given separator. */
  private static String repeat(String token, int n, String sep) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < n; i++) {
      if (i > 0) sb.append(sep);
      sb.append(token);
    }
    return sb.toString();
  }
}
