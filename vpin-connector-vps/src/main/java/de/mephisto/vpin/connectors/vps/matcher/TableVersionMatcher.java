package de.mephisto.vpin.connectors.vps.matcher;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.text.similarity.CosineDistance;
import org.apache.commons.text.similarity.EditDistance;
import org.jspecify.annotations.Nullable;

import de.mephisto.vpin.connectors.vps.model.VpsFeatures;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;

public class TableVersionMatcher {
  /** for debugging */
  private VpsDebug debug;

  private double THRESHOLD_NOTFOUND = 3.5;

  /**
   * The weight of the script hints if the filename or the table info contain a version: these are more reliable, the
   * script then only decides between equally good matches
   */
  private static final double HINT_WEIGHT_KNOWN_VERSION = 0.02;

  /**
   * VPS lists these features only for tables with the matching script code, but not for all of them
   */
  private static final List<String> REQUIRED_CODE = List.of(VpsFeatures.NFOZZY, VpsFeatures.FLEEP, VpsFeatures.LUT,
      VpsFeatures.SSF, VpsFeatures.SCORBIT, VpsFeatures.INCL_PUP);

  EditDistance<Double> ed = new CosineDistance();

  public TableVersionMatcher(VpsDebug debug) {
    this.debug = debug;
  }

  public VpsTableVersion findVersion(VpsTable table, String[] tableFormats, String tableInfoName, String tableInfoAuthor, boolean authorFromTable, String tableInfoVersion, Long lastUpdate) {
    return findVersion(table, tableFormats, tableInfoName, tableInfoAuthor, authorFromTable, tableInfoVersion, lastUpdate, null);
  }

  public VpsTableVersion findVersion(VpsTable table, String[] tableFormats, String tableInfoName, String tableInfoAuthor, boolean authorFromTable, String tableInfoVersion, Long lastUpdate, @Nullable ScriptHints hints) {

    List<VpsTableVersion> tableFiles = tableFormats != null ?
        table.getTableFilesForFormat(tableFormats):
        table.getTableFiles(); 
    
    // one single file, returns it
    if (tableFiles.size()==1) {
        return tableFiles.getFirst();
    }

    // Clean version
    tableInfoVersion = cleanVersion(tableInfoVersion);

    // if nothing is there to determine a version, returns null
    if (StringUtils.isEmpty(tableInfoName) 
            && StringUtils.isEmpty(tableInfoVersion) 
            && StringUtils.isEmpty(tableInfoAuthor)
            && lastUpdate == null
            && hints == null) {
      return null;
    }
      
    // clean tableInfo author field and parse it
    String[] tableInfoAuthors = StringUtils.split(tableInfoAuthor.toLowerCase(), ",/-&");
    for (int i = 0, m = tableInfoAuthors.length; i < m; i++) {
      tableInfoAuthors[i] = tableInfoAuthors[i].trim();
    }

    //------------------------------------

    double distance = 10000;
    VpsTableVersion foundVersion = null;

    for (VpsTableVersion tableVersion : tableFiles) {
      // distance on name
      String name = tableVersion.getComment();
      int pos = Strings.CI.indexOf(name, "Reupload");
      if (pos >= 0) {
        name = name.substring(0, pos);
      }
      double dName = 1;
      if (StringUtils.isNotEmpty(name) && StringUtils.isNotEmpty(tableInfoName)) {
        dName = distance(name, tableInfoName);
      }

      // distance on lastUpdate (nb days between the lastupdate of the Game and the date in VPS)
      double dLastUpdate = 10000;
      if (lastUpdate != null) {
        dLastUpdate = Math.abs(tableVersion.getCreatedAt() - lastUpdate) / 1000.0 / 60.0 / 60.0 / 24.0;
      }

      // distance on version
      double dVersion = 1;
      double dAuthor = 0.5d;

      // if strong match via name OR file last update on same day as VPS last update, disconnect other match
      boolean strongMatch = dName < 0.3 || dLastUpdate < 1;
      if (strongMatch) {
        dVersion = 0;
        dAuthor = 0;
      } 
      else {
        if (StringUtils.isNotEmpty(tableVersion.getVersion()) && StringUtils.isNotEmpty(tableInfoVersion)) {
          dVersion = versionDistance(tableVersion.getVersion(), tableInfoVersion);
        }

        // check match of authors 
        List<String> tableVersionAuthors = tableVersion.getAuthors();
        if (tableInfoAuthors.length > 0 && tableVersionAuthors != null && tableVersionAuthors.size() > 0) {
          double D = tableInfoAuthors.length * tableVersionAuthors.size();
          ArrayList<String> clone = new ArrayList<>(tableVersionAuthors);
          dAuthor = authorDistance(tableInfoAuthors, 0, clone, clone.size()) / D; 
          // reduce importance of dVersion if good rate of authors in exact same position as the VPS table 
          if (dAuthor == 0) {
            dVersion /= 3;
          }
          // reduce influence of the score as it is not real table author
          if (!authorFromTable) {
            dAuthor /= 2;
          }
        }
      }

      // now calculate the distance
      double d = (1 + dName) * (1 + dAuthor) * (1 + dVersion / 3.0)  - 1;
      if (hints != null) {
        double weight = StringUtils.isEmpty(tableInfoVersion) ? 1 : HINT_WEIGHT_KNOWN_VERSION;
        double score = hintScore(tableVersion, hints);
        d -= weight * (strongMatch ? Math.max(0, score) : score);
      }

      if (debug != null) {
        debug.startDebug();
        debug.appendDebug(d, 6);
        debug.appendDebug(tableVersion.getComment(), 30);
        debug.appendDebug(dName, 6);
        debug.appendDebug(StringUtils.join(tableVersion.getAuthors(), ", "), 50);
        debug.appendDebug(dAuthor, 6);
        debug.appendDebug(tableVersion.getVersion(), 10);
        debug.appendDebug(dVersion, 6);
        debug.endDebug();
      }

      if (d < distance) {
        distance = d;
        foundVersion = tableVersion;
      }
    }

    return distance < THRESHOLD_NOTFOUND ? foundVersion : null;
  }

  /**
   * @return how well the script fits to the VPS version, 0 if it tells nothing, negative if it contradicts
   */
  double hintScore(VpsTableVersion tableVersion, ScriptHints hints) {
    double score = 0;

    List<String> features = tableVersion.getFeatures();
    if (features != null && !features.isEmpty()) {
      for (String feature : REQUIRED_CODE) {
        if (features.contains(feature) && !hints.features().contains(feature)) {
          score -= 0.3;
        }
      }
      boolean vr = features.contains(VpsFeatures.VR) || features.contains(VpsFeatures.HYBRID);
      score += vr == hints.features().contains(VpsFeatures.VR) ? 0.2 : -0.4;
      if (features.contains(VpsFeatures.NO_ROM) && !hints.features().contains(VpsFeatures.NO_ROM)) {
        score -= 0.4;
      }
    }

    List<String> authors = tableVersion.getAuthors();
    if (authors != null && !authors.isEmpty() && !hints.authors().isEmpty()) {
      long credited = authors.stream().map(ScriptHints::normalizeAuthor).distinct().filter(hints.authors()::contains).count();
      long total = authors.stream().map(ScriptHints::normalizeAuthor).distinct().count();
      score += 0.6 * credited / total;
    }

    String version = cleanVersion(tableVersion.getVersion());
    if (!version.isEmpty() && hints.versions().stream().anyMatch(v -> versionDistance(version, v) == 0)) {
      score += 0.3;
    }
    return score;
  }

  private double authorDistance(String[] tableInfoAuthors, int i, List<String> tableVersionAuthors, int max) {
    if (i < tableInfoAuthors.length) {
      for (int j = 0, n = tableVersionAuthors.size(); j < n; j++) {
        String auth1 = tableInfoAuthors[i];
        String auth2 = tableVersionAuthors.get(j).toLowerCase();
        double r = ed.apply(auth1, auth2);
        if (r < 0.3) {
          // author found, remove it and continue
          tableVersionAuthors.remove(j);
          // distance is the delta in position between the two authors 
          // + distance of the arrays without this author 
          return j + authorDistance(tableInfoAuthors, i + 1, tableVersionAuthors, max);
        }
      }
      // author not found in the array
      return max + authorDistance(tableInfoAuthors, i + 1, tableVersionAuthors, max);
    }
    // end of iteration
    return 0;
  }

  /**
   * Version 1 is the version from the VPS table
   * the version 2 (matched table version) 
   * version2 cannot be anterior to the VPS table, so penalize distance
   */
  public double versionDistance(String version1, String version2) {

    if (StringUtils.isEmpty(version1) && StringUtils.isEmpty(version2)) {
      return 0;
    }

    VersionTokenizer tokenizer1 = new VersionTokenizer(cleanVersion(version1));
    VersionTokenizer tokenizer2 = new VersionTokenizer(cleanVersion(version2));

    int number1 = 0, number2 = 0;
    int depth = 0;

    while (tokenizer1.MoveNext()) {
      if (!tokenizer2.MoveNext()) {
        // Version1 is longer than version2
        return 0.3 / Math.pow(10.0, depth);
      }
      number1 = tokenizer1.getNumber();
      number2 = tokenizer2.getNumber();

      // release
      if (number1 < number2) {
        // the more deep we are and the lesser the difference has an impact
        return Math.max(3 - depth, 1);  
      } 
      else if (number1 > number2) {
        // calculate number of release difference
        return Math.min((number1 - number2) / Math.pow(10.0, depth), 0.3);
      }
      depth++;
    }
    if (tokenizer2.MoveNext()) {
      // Version2 is longer than version1
      return 0.3 / Math.pow(10.0, depth);
    }

    String suffix1 = tokenizer1.getSuffix();
    String suffix2 = tokenizer2.getSuffix();
    if (Strings.CI.startsWithAny(suffix1, "-", "r", "/", ":") && Strings.CI.startsWithAny(suffix2, "-", "r", "/", ":")) {
      return versionDistance(suffix1.substring(1), suffix2.substring(1)) / 4;
    } else {
      if (StringUtils.isNotEmpty(suffix1) && StringUtils.isEmpty(suffix2)) {
        return 0.2;
      }
      if (StringUtils.isEmpty(suffix1) && StringUtils.isNotEmpty(suffix2)) {
        return 0.2;
      }

      int diff = Strings.CI.compare(suffix1, suffix2);
      if (diff<0) {
        return 1;
      } else if (diff==0) {
        return 0;
      } else {
        return 0.1;
      }
    }
  }

  public double distance(String str1, String str2) {

    if (StringUtils.isEmpty(str1) && StringUtils.isEmpty(str2)) {
      return 0;
    }
    else if (StringUtils.isEmpty(str1) || StringUtils.isEmpty(str2)) {
      return 5;
    }

    double ratioCosine = ed.apply(str1.toLowerCase(), str2.toLowerCase());
    double ratio = ratioCosine;
    return ratio;

    //int ratio = FuzzySearch.weightedRatio(str1, str2);
    //return ratio > 0 ? (100.0 / ratio - 1) : 100;

    // Score 100 => distance = 0
    // Score 75 => distance = 3
  }

  private String cleanVersion(String version) {
    if (version==null) {
      return "";
    }
    if (Strings.CI.startsWith(version, "VP")) {
      int p = 2, l = version.length();
      while (p<l && StringUtils.indexOf("XS0123456789.", version.charAt(p))>=0) {
        p++;
      }
      version = version.substring(p);
    }
    return version.toLowerCase().trim();
  }

  public static class VersionTokenizer {
    private final String _versionString;
    private final int _length;

    private int _position;
    private int _number;

    public int getNumber() {
      return _number;
    }

    public String getSuffix() {
      return _versionString.substring(_position);
    }

    public VersionTokenizer(String versionString) {
      if (versionString == null) {
        throw new IllegalArgumentException("versionString is null");
      }
      _versionString = versionString;
      _length = versionString.length();

      // remove all non first non numeric characters
      while (_position < _length) {
        char c = _versionString.charAt(_position);
        if (c >= '0' && c <= '9') break;
        _position++;
      }
    }

    public boolean MoveNext() {
      _number = 0;
      boolean hasValue = false;

      // No more characters ?
      while (_position < _length) {
        char c = _versionString.charAt(_position);
        if (c == '.') {
            _position++;
            break;
        }
        if (c < '0' || c > '9') { 
            break;
        }
        _number = _number * 10 + (c - '0');
        _position++;
        hasValue = true;
      }
      return hasValue;
    }
  }
}