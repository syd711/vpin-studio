package de.mephisto.vpin.connectors.mania;

import org.junit.jupiter.api.BeforeEach;

import java.sql.Connection;
import java.sql.DriverManager;

public class AbstractDatabaseTest {

  protected Connection connection;

  @BeforeEach
  public void setup() throws Exception {
    // Database connection parameters
    String url = "jdbc:mysql://localhost:3306/db100108";
    String user = "root";
    String password = "root";
    // Load MySQL JDBC driver
    Class.forName("com.mysql.cj.jdbc.Driver");
    connection = DriverManager.getConnection(url, user, password);
  }
}
