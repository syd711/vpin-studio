package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

public class ManiaVpsTableData {
  private List<ManiaVpsTable> tables = new ArrayList<>();

  public double getTotalRating() {
    double total = 0;
    for (ManiaVpsTable table : tables) {
      total += table.getRating();
    }

    return total / tables.size();
  }

  public int getTotalRatingCount() {
    int count = 0;
    for (ManiaVpsTable table : tables) {
      count += table.getRatingCount();
    }
    return count;
  }

  public int getTotalScored() {
    int count = 0;
    for (ManiaVpsTable table : tables) {
      count += table.getScored();
    }
    return count;
  }

  public void setTables(List<ManiaVpsTable> tables) {
    this.tables = tables;
  }

  public List<ManiaVpsTable> getTables() {
    return tables;
  }
}
