package de.mephisto.vpin.server.components;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class ComponentTableMigrationTest {
  private Connection connection;

  @BeforeEach
  void setUp() throws SQLException {
    connection = DriverManager.getConnection("jdbc:sqlite::memory:");
  }

  @AfterEach
  void tearDown() throws SQLException {
    connection.close();
  }

  private void execute(String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.executeUpdate(sql);
    }
  }

  @Test
  void removesTheCheckOfHibernate() throws SQLException {
    execute("create table Components (type tinyint not null check ((type between 0 and 7)), lastCheck timestamp, installedVersion varchar(255), primary key (type))");
    execute("insert into Components values (7, null, 'v1')");
    assertThatThrownBy(() -> execute("insert into Components values (8, null, '?')")).isInstanceOf(SQLException.class);

    assertThat(ComponentTableMigration.removeTypeCheck(connection)).isTrue();

    execute("insert into Components values (8, null, '?')");
    assertThatThrownBy(() -> execute("insert into Components values (8, null, '?')")).isInstanceOf(SQLException.class);
    try (Statement statement = connection.createStatement(); ResultSet rs = statement.executeQuery("select installedVersion from Components where type = 7")) {
      assertThat(rs.next()).isTrue();
      assertThat(rs.getString(1)).isEqualTo("v1");
    }
    assertThat(connection.getAutoCommit()).isTrue();
    assertThat(ComponentTableMigration.removeTypeCheck(connection)).isFalse();
  }

  @Test
  void keepsTablesWithoutTheCheck() throws SQLException {
    assertThat(ComponentTableMigration.removeTypeCheck(connection)).isFalse();
    // created by an older version, the check belongs to an unused column
    execute("CREATE TABLE Components (\r\n type integer not null, installedVersion varchar(255), id integer check ((id between 0 and 7)), primary key (type))");
    assertThat(ComponentTableMigration.removeTypeCheck(connection)).isFalse();
    execute("insert into Components values (8, '?', null)");
  }
}
