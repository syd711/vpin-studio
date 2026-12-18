package de.mephisto.vpin.connectors.mania.util;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Connects to the mania database, reads a cabinet entry with its matching
 * mania_accounts and mania_highscores, and prints INSERT statements to
 * stdout that can be used to restore those rows.
 *
 * Usage: set CABINET_ID to the cabinet you want to restore, then run main().
 */
public class RestoreCabinetSQL {

  private static final String JDBC_URL = "jdbc:mysql://localhost:3306/test";
  private static final String JDBC_USER = "root";
  private static final String JDBC_PASSWORD = "root";

  private static final int CABINET_ID = 358; // Replace with the target cabinet Id

  public static void main(String[] args) throws Exception {
    Class.forName("com.mysql.cj.jdbc.Driver");
    try (Connection conn = DriverManager.getConnection(JDBC_URL, JDBC_USER, JDBC_PASSWORD)) {
      String sql = generate(conn, CABINET_ID);
      System.out.println(sql);
    }
  }

  public static String generate(Connection conn, int cabinetId) throws SQLException {
    StringBuilder sb = new StringBuilder();

    sb.append("-- ============================================================\n");
    sb.append("-- Restore script for mania_cabinets Id = ").append(cabinetId).append("\n");
    sb.append("-- Generated: ").append(new java.util.Date()).append("\n");
    sb.append("-- ============================================================\n\n");

    sb.append("SET FOREIGN_KEY_CHECKS = 0;\n\n");

    // 1. Cabinet row
    List<Integer> accountIds = new ArrayList<>();
    try (PreparedStatement ps = conn.prepareStatement(
        "SELECT Id, UUID, CreationDate, DisplayName, Status, Settings FROM mania_cabinets WHERE Id = ?")) {
      ps.setInt(1, cabinetId);
      try (ResultSet rs = ps.executeQuery()) {
        sb.append("-- 1. Restore cabinet\n");
        if (!rs.next()) {
          sb.append("-- WARNING: no cabinet found with Id = ").append(cabinetId).append("\n");
        } else {
          sb.append("INSERT INTO `mania_cabinets` (`Id`, `UUID`, `CreationDate`, `Avatar`, `DisplayName`, `Status`, `Settings`, `UserId`) VALUES (");
          sb.append(rs.getInt("Id")).append(", ");
          sb.append(quoted(rs.getString("UUID"))).append(", ");
          sb.append(quoted(rs.getString("CreationDate"))).append(", ");
          sb.append("NULL, "); // Avatar (mediumblob) – restore separately if needed
          sb.append(quoted(rs.getString("DisplayName"))).append(", ");
          sb.append(quotedLong(rs.getString("Status"))).append(", ");
          sb.append(quotedLong(rs.getString("Settings"))).append(", ");
          sb.append("NULL");
          sb.append(");\n\n");
        }
      }
    }

    // 2. Account rows
    try (PreparedStatement ps = conn.prepareStatement(
        "SELECT Id, UUID, CabinetId, CreationDate, AccountType, DisplayName, Initials, Settings, Visibility " +
        "FROM mania_accounts WHERE CabinetId = ?")) {
      ps.setInt(1, cabinetId);
      try (ResultSet rs = ps.executeQuery()) {
        sb.append("-- 2. Restore accounts\n");
        boolean any = false;
        while (rs.next()) {
          any = true;
          int accountId = rs.getInt("Id");
          accountIds.add(accountId);
          sb.append("INSERT INTO `mania_accounts` (`Id`, `UUID`, `CabinetId`, `CreationDate`, `AccountType`, `Avatar`, `DisplayName`, `Initials`, `Settings`, `Visibility`) VALUES (");
          sb.append(accountId).append(", ");
          sb.append(quoted(rs.getString("UUID"))).append(", ");
          sb.append(rs.getInt("CabinetId")).append(", ");
          sb.append(quoted(rs.getString("CreationDate"))).append(", ");
          sb.append(quoted(rs.getString("AccountType"))).append(", ");
          sb.append("NULL, "); // Avatar (mediumblob) – restore separately if needed
          sb.append(quoted(rs.getString("DisplayName"))).append(", ");
          sb.append(quoted(rs.getString("Initials"))).append(", ");
          sb.append(quotedLong(rs.getString("Settings"))).append(", ");
          sb.append(quoted(rs.getString("Visibility")));
          sb.append(");\n");
        }
        if (!any) {
          sb.append("-- No accounts found for CabinetId = ").append(cabinetId).append("\n");
        }
        sb.append("\n");
      }
    }

    // 3. Highscore rows
    if (!accountIds.isEmpty()) {
      String placeholders = repeat("?", accountIds.size(), ", ");
      try (PreparedStatement ps = conn.prepareStatement(
          "SELECT Id, CreationDate, AccountId, TableName, Score, ScoreText, ScoreType, ScoreSource, VPSTableId, VPSVersionId " +
          "FROM mania_highscores WHERE AccountId IN (" + placeholders + ")")) {
        for (int i = 0; i < accountIds.size(); i++) {
          ps.setInt(i + 1, accountIds.get(i));
        }
        try (ResultSet rs = ps.executeQuery()) {
          sb.append("-- 3. Restore highscores\n");
          boolean any = false;
          while (rs.next()) {
            any = true;
            sb.append("INSERT INTO `mania_highscores` (`Id`, `CreationDate`, `AccountId`, `TableName`, `Score`, `ScoreText`, `ScoreType`, `ScoreSource`, `VPSTableId`, `VPSVersionId`) VALUES (");
            sb.append(rs.getLong("Id")).append(", ");
            sb.append(quoted(rs.getString("CreationDate"))).append(", ");
            sb.append(rs.getLong("AccountId")).append(", ");
            sb.append(quoted(rs.getString("TableName"))).append(", ");
            sb.append(rs.getLong("Score")).append(", ");
            sb.append(quoted(rs.getString("ScoreText"))).append(", ");
            sb.append(quoted(rs.getString("ScoreType"))).append(", ");
            sb.append(quoted(rs.getString("ScoreSource"))).append(", ");
            sb.append(quoted(rs.getString("VPSTableId"))).append(", ");
            sb.append(quoted(rs.getString("VPSVersionId")));
            sb.append(");\n");
          }
          if (!any) {
            sb.append("-- No highscores found for the accounts of cabinet ").append(cabinetId).append("\n");
          }
          sb.append("\n");
        }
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

  /** Like quoted() but for potentially very long text fields (Status, Settings). */
  private static String quotedLong(String value) {
    return quoted(value);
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
