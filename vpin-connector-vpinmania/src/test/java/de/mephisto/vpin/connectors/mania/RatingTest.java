package de.mephisto.vpin.connectors.mania;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import de.mephisto.vpin.connectors.mania.model.CabinetSettings;
import de.mephisto.vpin.connectors.mania.model.InstalledTable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;

public class RatingTest extends AbstractDatabaseTest {

  @Test
  public void testRating() throws Exception {

    // Create and execute SQL query
    Statement stmt = connection.createStatement();
    String query = "SELECT * FROM mania_cabinets";
    ResultSet rs = stmt.executeQuery(query);

    // Get column count and names
    int columnCount = rs.getMetaData().getColumnCount();

    int totalRatingSum = 0;
    int ratingCount = 0;
    while (rs.next()) {
      String settings = rs.getString("Settings");


        JsonMapper mapper = JsonMapper.builder()
                .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();

      CabinetSettings cabinetSettings = mapper.readValue(settings, CabinetSettings.class);

      if(cabinetSettings == null) {
        continue;
      }

      List<InstalledTable> installedTables = cabinetSettings.getInstalledTables();
      if(installedTables.isEmpty()) {
        continue;
      }

      for (InstalledTable installedTable : installedTables) {
        if(installedTable.getVpsTableId() == null) {
          continue;
        }
        if(installedTable.getVpsTableId().equals("-5yMpqSy")) {
          if(installedTable.getRating() > 0) {
            ratingCount++;
            totalRatingSum+= installedTable.getRating();
          }
        }
      }
    }

    System.out.println("Avg. Rating: " + (totalRatingSum/ratingCount));

    rs.close();
    stmt.close();
    connection.close();

    assertFalse(ratingCount == 0);
  }
}
