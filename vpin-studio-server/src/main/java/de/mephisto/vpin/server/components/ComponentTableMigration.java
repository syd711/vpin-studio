package de.mephisto.vpin.server.components;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hibernate creates the "Components" table with a check of the ordinals of the component types, e.g.
 * {@code type tinyint not null check ((type between 0 and 7))}, but does not update it: rows of new component types could
 * not be inserted. SQLite can't drop a check, so the table is created again without it.
 */
class ComponentTableMigration {
  private final static Logger LOG = LoggerFactory.getLogger(ComponentTableMigration.class);

  private static final String BACKUP_TABLE = "Components_migration";
  private static final Pattern TYPE_CHECK = Pattern.compile("\\s*check\\s*\\(\\s*\\(?\\s*[\"`\\[]?type[\"`\\]]?\\s+between\\s+\\d+\\s+and\\s+\\d+\\s*\\)?\\s*\\)", Pattern.CASE_INSENSITIVE);
  private static final Pattern CREATE_TABLE = Pattern.compile("^\\s*create\\s+table\\s+[\"`\\[]?Components[\"`\\]]?", Pattern.CASE_INSENSITIVE);

  private ComponentTableMigration() {
  }

  /**
   * @return true if the table had the check
   */
  static boolean removeTypeCheck(@NonNull Connection connection) throws SQLException {
    String sql = readTableSql(connection);
    if (sql == null) {
      return false;
    }
    Matcher check = TYPE_CHECK.matcher(sql);
    if (!check.find()) {
      return false;
    }
    Matcher create = CREATE_TABLE.matcher(check.replaceAll(""));
    if (!create.find()) {
      throw new SQLException("Unexpected definition of the Components table: " + sql);
    }

    boolean autoCommit = connection.getAutoCommit();
    connection.setAutoCommit(false);
    try (Statement statement = connection.createStatement()) {
      // the new table has the same columns in the same order
      statement.executeUpdate(create.replaceFirst("CREATE TABLE " + BACKUP_TABLE));
      statement.executeUpdate("INSERT INTO " + BACKUP_TABLE + " SELECT * FROM Components");
      statement.executeUpdate("DROP TABLE Components");
      statement.executeUpdate("ALTER TABLE " + BACKUP_TABLE + " RENAME TO Components");
      connection.commit();
      LOG.info("Removed the check of the component types from the Components table.");
      return true;
    }
    catch (SQLException e) {
      connection.rollback();
      throw e;
    }
    finally {
      connection.setAutoCommit(autoCommit);
    }
  }

  @Nullable
  private static String readTableSql(@NonNull Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement();
         ResultSet result = statement.executeQuery("SELECT sql FROM sqlite_master WHERE type = 'table' AND name = 'Components' COLLATE NOCASE")) {
      return result.next() ? result.getString(1) : null;
    }
  }
}
