package de.mephisto.vpin.connectors.mania.utils;

import java.sql.*;
import java.util.*;

public class SystemIdOverlapChecker {
  // Update these with your DB info
  private static final String URL = "jdbc:mysql://localhost:3306/db100108";
  private static final String USER = "root";
  private static final String PASSWORD = "root";

  // Represents one row of your dataset
  static class Record {
    String id;
    String uuid;
    String creationDate;
    String systemId;
    private final String displayName;

    Record(String id, String uuid, String creationDate, String systemId, String displayName) {
      this.id = id;
      this.uuid = uuid;
      this.creationDate = creationDate;
      this.systemId = systemId;
      this.displayName = displayName;
    }

    @Override
    public String toString() {
      return "Record{id=" + id + ", systemId=" + systemId + ", name=" + displayName + "}";
    }
  }

  /**
   * Reads records from mania_cabinets table
   */
  public static List<Record> loadRecords() throws Exception {
    List<Record> records = new ArrayList<>();
    try (Connection conn = DriverManager.getConnection(URL, USER, PASSWORD);
         Statement stmt = conn.createStatement();
         ResultSet rs = stmt.executeQuery("SELECT * FROM mania_cabinets")) {

      while (rs.next()) {
        String id = rs.getString("id");
        String uuid = rs.getString("uuid");
        String displayName = rs.getString("DisplayName");
        String systemId = rs.getString("systemId");
        String creationDate = rs.getString("creationDate");

        Record cabinet = new Record(id, uuid, creationDate, systemId, displayName);
        records.add(cabinet);
      }

    }
    catch (SQLException e) {
      e.printStackTrace();
    }
    return records;
  }

  /**
   * Handles simple CSV parsing with quoted values
   */
  private static String[] parseCsvLine(String line) {
    List<String> tokens = new ArrayList<>();
    StringBuilder sb = new StringBuilder();
    boolean inQuotes = false;

    for (char c : line.toCharArray()) {
      if (c == '\"') {
        inQuotes = !inQuotes; // toggle quotes
      }
      else if (c == ',' && !inQuotes) {
        tokens.add(sb.toString());
        sb.setLength(0);
      }
      else {
        sb.append(c);
      }
    }
    tokens.add(sb.toString()); // last token
    return tokens.toArray(new String[0]);
  }

  /**
   * Finds overlapping segments between records
   *
   * @param records list of records
   * @return map of recordId -> (map of overlappingSegment -> set of other record IDs containing it)
   */
  public static Map<String, Map<String, Set<String>>> findOverlaps(List<Record> records) {
    Map<String, Map<String, Set<String>>> result = new HashMap<>();

    // Pre-split all systemIds into sets of segments
    Map<String, Set<String>> recordSegments = new HashMap<>();
    for (Record rec : records) {
      Set<String> segments = new HashSet<>(Arrays.asList(rec.systemId.split("~")));
      recordSegments.put(rec.id, segments);
    }

    // Compare each record to others
    for (Record rec : records) {
      Map<String, Set<String>> overlapsForRecord = new HashMap<>();

      for (Record other : records) {
        if (rec.id.equals(other.id)) continue; // skip self

        Set<String> otherSegments = recordSegments.get(other.id);

        for (String seg : recordSegments.get(rec.id)) {
          if (seg.equals("#") || seg.isBlank()) continue; // ignore placeholders

          if (otherSegments.contains(seg)) {
            System.out.println("Found duplicate: " + rec.systemId + " <-> " + other.systemId);
            overlapsForRecord
                .computeIfAbsent(seg, k -> new HashSet<>())
                .add(other.id);
          }
        }
      }

      result.put(rec.id, overlapsForRecord);
    }

    return result;
  }

  public static void main(String[] args) {
    try {
      List<Record> records = loadRecords();

      Map<String, Map<String, Set<String>>> overlaps = findOverlaps(records);

      int count = 0;

      List<String> toDelete = new ArrayList<>();
      List<String> toIgnore = new ArrayList<>();
      for (Record rec : records) {
        Map<String, Set<String>> recOverlaps = overlaps.get(rec.id);
        if (recOverlaps.isEmpty()) {
          continue;
        }
        else {
          count++;
          System.out.println("Record ID=" + rec.id + "/" + rec.displayName + " overlaps:");
          for (Map.Entry<String, Set<String>> entry : recOverlaps.entrySet()) {
            System.out.println("   Segment \"" + entry.getKey() + "\" found in record(s) " + entry.getValue());
            toIgnore.addAll(entry.getValue());
          }

          if (!toIgnore.contains(rec.id)) {
            toDelete.add(rec.id);
          }
        }
      }

      System.out.println("Found " + count + " entries with overlaps");
      System.out.println("Deleting: " + toDelete);

      for (String s : toDelete) {
        DeleteCabinet.delete(Long.parseLong(s));
      }
    }
    catch (Exception e) {
      e.printStackTrace();
    }
  }
}
