package de.mephisto.vpin.connectors.vps.matcher;

import de.mephisto.vpin.connectors.vps.matcher.TableNameSplitter.TableNameParts;
import de.mephisto.vpin.connectors.vps.model.VpsAuthoredUrls;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import org.jspecify.annotations.Nullable;

import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.text.similarity.CosineDistance;
import org.apache.commons.text.similarity.EditDistance;
import org.apache.commons.text.similarity.JaccardDistance;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class TableMatcher {
  /**
   * for debugging
   */
  private VpsDebug debug;

  private EditDistance<Double> cd = new CosineDistance();
  //private EditDistance<Double> jwd = new JaroWinklerDistance();
  private EditDistance<Double> jd = new JaccardDistance();

  private double THRESHOLD_NOTFOUND = 10;
  private double THRESHOLD_CONFIRM = 2;

  //--------------------------------------

  public TableMatcher(VpsDebug debug) {
    this.debug = debug;
  }

  public VpsTable findClosest(String[] tableFormats, String fileName, String rom, String tableName, String manuf, int year, List<VpsTable> tables) {
    return findClosest(tableFormats, fileName, rom, tableName, manuf, year, tables, null);
  }

  public VpsTable findClosest(String[] tableFormats, String fileName, String rom, String tableName, String manuf, int year, List<VpsTable> tables, @Nullable ScriptHints hints) {
    List<VpsTable> matches = findAllClosest(tableFormats, fileName, rom, tableName, manuf, year, tables, hints);
    return matches.size() > 0 ? matches.getFirst() : null;
  }

  public List<VpsTable> findAllClosest(String[] tableFormats, String fileName, String rom, String tableName, String manuf, int year, List<VpsTable> tables) {
    return findAllClosest(tableFormats, fileName, rom, tableName, manuf, year, tables, null);
  }

  private List<VpsTable> findAllClosest(String[] tableFormats, String fileName, String rom, String tableName, String manuf, int year, List<VpsTable> tables, @Nullable ScriptHints hints) {
    // clean table name
    String cleanTableName = StringUtils.isEmpty(tableName) ? null : cleanTable(tableName);

    final List<Double> distances = new ArrayList<>();
    final List<VpsTable> found = new ArrayList<>();
    final double[] minDist = new double[]{10000};

    tables.stream()
        .forEach(table -> {

          // for debugging purpose and check the matching of a particular table, change id here and add breakpoint
          //if ("uP4_P2lE".equals(table.getId())) {
          //  boolean stop = true;
          //}
          if (!isEmulatorApplicable(tableFormats, table)) {
            return;
          }

          double dist = getTableDistance(table, fileName, cleanTableName, manuf, year, rom, minDist[0]);
          if (hints != null) {
            dist = applyHints(dist, table, rom, hints);
          }
          // new min detected
          if (dist < minDist[0]) {
            if (dist <= THRESHOLD_CONFIRM) {
              if (THRESHOLD_CONFIRM < minDist[0]) {
                distances.clear();
                found.clear();
                minDist[0] = THRESHOLD_CONFIRM;
              }
            }
            else if (dist <= THRESHOLD_NOTFOUND) {
              if (THRESHOLD_NOTFOUND < minDist[0]) {
                distances.clear();
                found.clear();
                minDist[0] = THRESHOLD_NOTFOUND;
              }
            }
            else {
              distances.clear();
              found.clear();
              minDist[0] = dist;
            }

            // No table yet, keep it even if above threshold
            if (found.isEmpty()) {
              distances.add(dist);
              found.add(table);
            }
            else {
              int idx = 0;
              while (idx < distances.size() && distances.get(idx) < dist) {
                idx++;
              }
              distances.add(idx, dist);
              found.add(idx, table);
            }
          }
        });

    // return the matching tables, sorted by distance if the distance is not too high
    return found;
  }

  /**
   * Prefers the table the ROM belongs to among the ones with a similar name. A ROM that is not listed for a table
   * tells nothing, VPS does not know all of them. Tables with a ROM are never EM tables.
   */
  private double applyHints(double dist, VpsTable table, @Nullable String rom, ScriptHints hints) {
    if (ScriptHints.TYPE_SS.equals(hints.type())) {
      if ("EM".equals(table.getType()) || "PM".equals(table.getType())) {
        return dist + 2;
      }
      if (isRomOfTable(rom, table)) {
        return dist * 0.4;
      }
    }
    return dist;
  }

  /**
   * Compares the ROM family, e.g. afm_113 and afm_113b.
   */
  private static boolean isRomOfTable(@Nullable String rom, VpsTable table) {
    if (StringUtils.isEmpty(rom) || table.getRomFiles() == null) {
      return false;
    }
    String family = StringUtils.substringBefore(rom, "_");
    return table.getRomFiles().stream()
        .map(VpsAuthoredUrls::getVersion)
        .filter(Objects::nonNull)
        .anyMatch(version -> version.equalsIgnoreCase(rom)
            || (rom.contains("_") && Strings.CI.equals(StringUtils.substringBefore(version, "_"), family)));
  }

  public static boolean isEmulatorApplicable(String[] gameEmulatorFormats, VpsTable table) {
    if (gameEmulatorFormats != null && gameEmulatorFormats.length > 0) {
      List<String> formats = List.of(gameEmulatorFormats);

      String manufacturer = table.getManufacturer();
      if (manufacturer.equalsIgnoreCase("Zen Studios") &&
          !formats.contains("FX") &&
          !formats.contains("FX2") &&
          !formats.contains("FX3")) {
        return false;
      }

      List<VpsTableVersion> tableFiles = table.getTableFiles();
      List<String> supportedTableFormats = tableFiles.stream()
          .map(VpsTableVersion::getTableFormat)
          .filter(Objects::nonNull).toList();

      for (String supportedTableFormat : supportedTableFormats) {
        if (formats.contains(supportedTableFormat)) {
          return true;
        }
      }

      return false;
    }
    return true;
  }


  /**
   * Take a table display name and a rom and compare it to the given VpsTable
   */
  public boolean isClose(String fileName, String rom, String tableName, String manuf, int year, VpsTable table) {
    // clean table name
    String cleanTableName = StringUtils.isEmpty(tableName) ? null : cleanTable(tableName);

    double dist = getTableDistance(table, fileName, cleanTableName, manuf, year, rom, 10000);
    return dist <= THRESHOLD_CONFIRM;
  }

  public boolean isClose(String filename1, String filename2) {
    TableNameSplitter splitter = new TableNameSplitter();
    TableNameParts parts1 = splitter.parseFilename(filename1);
    String cleanTableName1 = StringUtils.isEmpty(parts1.tableName) ? null : cleanTable(parts1.tableName);

    TableNameParts parts2 = splitter.parseFilename(filename2);
    String cleanTableName2 = StringUtils.isEmpty(parts2.tableName) ? null : cleanTable(parts2.tableName);

    double dist = tableDistance(cleanTableName1, parts1.manufacturer, parts1.year,
        cleanTableName2, parts2.manufacturer, parts2.year,
        debug, null, 10000);
    return dist <= THRESHOLD_CONFIRM;
  }

  public boolean isClose(VpsTable table, String filename) {
    TableNameSplitter splitter = new TableNameSplitter();
    TableNameParts parts = splitter.parseFilename(filename);
    String cleanTableName = StringUtils.isEmpty(parts.tableName) ? null : cleanTable(parts.tableName);

    double dist = getTableDistance(table, filename, cleanTableName, parts.manufacturer, parts.year, null, 10000);
    return dist <= THRESHOLD_CONFIRM;
  }

  private double getTableDistance(VpsTable table, String _fileName, String _tableName, String _manuf, int _year, String rom, double minDist) {
    String tableName = cleanTable(table.getName().toLowerCase());
    String manuf = table.getManufacturer();
    //add null check
    int year = table.getYear() != null ? table.getYear() : 0;

    if (checkRom(rom, table)) {
      // return the minimal distance considering alternative manufacturer
      return _tableName != null ? tableDistance(_tableName, _manuf, _year, tableName, manuf, year, debug, table.getId(), minDist)
          : tableDistance(_fileName, tableName, manuf, year, debug, table.getId(), minDist);
    }
    return 10000;
  }

  private double tableDistance(String _displayName,
                               String tableName, String manuf, int year,
                               VpsDebug debug, String tableId, double minDist) {
    String clean = _displayName;

    double dManuf = 0.2;
    String[] altmanufs = getAlternateManuf(manuf);
    for (String altmanuf : altmanufs) {
      if (Strings.CI.contains(clean, altmanuf)) {
        clean = Strings.CI.remove(clean, altmanuf);
        dManuf = 0;
        if (!Strings.CI.equals(manuf, altmanuf)) {
          manuf += " (" + altmanuf + ")";
        }
      }
    }

    double dYear = 0.2;
    if (clean.contains(Integer.toString(year))) {
      clean = Strings.CI.remove(clean, Integer.toString(year));
      dYear = 0;
    }

    clean = cleanTable(clean);
    double dTable = distance(clean, tableName);

    double dist = calculateDistance(dTable, dManuf, dYear);

    if ((dist < minDist || dist < THRESHOLD_NOTFOUND) && debug != null) {
      appendDebugScores(tableId, dist, tableName, dTable, manuf, dManuf, year, dYear);
    }

    return dist;
  }

  private double tableDistance(String _tableName, String _manuf, int _year,
                               String tableName, String manuf, int year,
                               VpsDebug debug, String tableId, double minDist) {
    double dTable = distance(tableName, _tableName) * 1;

    double dManuf = 0.2;
    if (_manuf != null && manuf != null) {
      String[] altmanufs = getAlternateManuf(manuf);
      String altmanuf = null;
      dManuf = 10000;
      for (String m : altmanufs) {
        double d = distance(_manuf, m);
        if (d < dManuf) {
          dManuf = d;
          altmanuf = m;
        }
      }
      if (!Strings.CI.equals(manuf, altmanuf)) {
        manuf += " (" + altmanuf + ")";
      }
    }

    double dYear = _year > 1900 ? Math.min(Math.abs(_year - year), 5.0) / 5.0 : 0.2;

    double dist = calculateDistance(dTable, dManuf, dYear);

    if ((dist < minDist || dist < THRESHOLD_NOTFOUND) && debug != null) {
      appendDebugScores(tableId, dist, tableName, dTable, manuf, dManuf, year, dYear);
    }
    return dist;
  }

  private double calculateDistance(double dTable, double dManuf, double dYear) {
    return (1 + dTable * 9) * (1 + dManuf * 3) * (1 + dYear * 1.5) - 1;
  }

  private void appendDebugScores(String tableId, double dist, String tableName, double dTable, String manuf, double dManuf, int year, double dYear) {
    debug.startDebug();
    debug.appendDebug(tableId, 12);
    debug.appendDebug(dist, 8);
    debug.appendDebug(tableName, 40);
    debug.appendDebug(dTable, 6);
    debug.appendDebug(manuf, 20);
    debug.appendDebug(dManuf, 6);
    debug.appendDebug(Integer.toString(year), 5);
    debug.appendDebug(dYear, 6);
    debug.endDebug();
  }

  public double distance(String str1, String str2) {
    if (StringUtils.isEmpty(str1) && StringUtils.isEmpty(str2)) {
      return 0;
    }
    else if (StringUtils.isEmpty(str1) || StringUtils.isEmpty(str2)) {
      return 1;
    }

    // continue ignoring the case
    str1 = str1.toLowerCase();
    str2 = str2.toLowerCase();
    if (Strings.CI.equals(str1, str2)) {
      return 0;
    }

    double distance = 10000;
    if (str1.contains(str2)) {
      distance = Math.min(distance, 1.0 - (0.0 + str2.length()) / str1.length()) / 2;
    }
    else if (str2.contains(str1)) {
      distance = Math.min(distance, 1.0 - (0.0 + str1.length()) / str2.length()) / 2;
    }

    // check via real distance
    double ratioCD = cd.apply(str1, str2);
    //double ratioJWD = jwd.apply(str1, str2);
    double ratioJD = jd.apply(str1, str2);
    distance = Math.min(distance, ratioCD * ratioJD);

    return distance;
  }

  // ------------------------------------------------------

  public String cleanTable(String tableName) {
    tableName = VpsAutomatcher.cleanChars(tableName);
    tableName = tableName.replaceAll("the ", "");
    tableName = tableName.replaceAll(", the", "");

    // Remove obvious file hints not related to the actual name.
    //tableName = tableName.replace("VR Room", "");
    //tableName = tableName.replace("VRRoom", "");

    return tableName;
  }

  /**
   * Take a rom and compare it with the one of the table
   * If rom is empty, verify the table does not use a rom
   *
   * @return true if this is same rom
   */
  public boolean checkRom(String rom, VpsTable table) {

    //OLE 2025-05-05:
    // Disconnected the rom filtering as it is too error prone
    // VPS in many cases does not contain the roms or is missing a variant

    /*List<VpsAuthoredUrls> romFiles = table.getRomFiles();
    if (StringUtils.isNotEmpty(rom) && (romFiles != null && romFiles.size() > 0)) {
      // rom should be within the romFiles of the table if present
      boolean found = false;
      for (VpsAuthoredUrls romFile : romFiles) {
        found |= romFile.getVersion() != null
            // do not check equals, cf afm_113 && afm_113b
            && (Strings.CI.startsWith(romFile.getVersion(), rom)
            || Strings.CI.startsWith(rom, romFile.getVersion()));
      }
      return found;
    }*/
    //else
    return true;
  }

  // ------------------------------------------------------

  private String[] getAlternateManuf(String manuf) {
    if (manuf.equalsIgnoreCase("Bally") || manuf.equalsIgnoreCase("Midway")) {
      return new String[]{"Bally", "Midway"};
    }
    else if (manuf.equalsIgnoreCase("Original") || manuf.equalsIgnoreCase("TBA")) {
      return new String[]{"Original", "TBA"};
    }
    else if (manuf.equalsIgnoreCase("Mylstar") || manuf.equalsIgnoreCase("Gottlieb")) {
      return new String[]{"Gottlieb", "Mylstar"};
    }
    else if (manuf.toLowerCase().startsWith("taito")) {
      return new String[]{"Taito do Brasil", "Taito"};
    }
    else if (manuf.toLowerCase().startsWith("spooky")) {
      return new String[]{"Spooky Pinball", "Spooky"};
    }

    return new String[]{manuf};
  }

}
