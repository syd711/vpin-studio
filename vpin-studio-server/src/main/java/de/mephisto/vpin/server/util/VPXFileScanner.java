package de.mephisto.vpin.server.util;

import de.mephisto.vpin.connectors.vps.matcher.ScriptHintsParser;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.roms.ScanResult;
import de.mephisto.vpin.server.scripteval.EvaluationContext;
import de.mephisto.vpin.server.vpx.VPXUtil;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.math.BigDecimal;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the different lines that are in the vpx file.
 * Usually the variable not does differ that much.
 * We read the file from the end to save time.
 */
public class VPXFileScanner {
  private final static Logger LOG = LoggerFactory.getLogger(VPXFileScanner.class);

  //private final static int MAX_ROM_FILENAME_LENGTH = 32;
  private final static int MAX_FILENAME_LENGTH = 128;

  private final static List<String> PATTERN_TABLENAME = List.of("TableName");
  private final static List<String> PATTERN_ROM = Arrays.asList("cGameName", "cgamename", "RomSet1", "GameName");
  //private final static List<String> PATTERN_PUP_PACK = Arrays.asList("pGameName", "pgamename");

  private final static List<Pattern> romNamePatternList = new ArrayList<>();
  private final static List<Pattern> tableNamePatternList = new ArrayList<>();
  //private final static List<Pattern> pupPackPatternList = new ArrayList<>();

  static {
    PATTERN_ROM.forEach(p -> romNamePatternList.add(Pattern.compile(".*" + p + ".*=.*\".*\".*")));
    PATTERN_TABLENAME.forEach(p -> tableNamePatternList.add(Pattern.compile(".*" + p + ".*=.*\".*\".*")));
    //PATTERN_PUP_PACK.forEach(p -> pupPackPatternList.add(Pattern.compile(".*" + p + ".*=.*\".*\".*")));
  }

  private static final Pattern HS_FILENAME_PATTERN = Pattern.compile(".*HSFileName.*=.*\".*\".*");
  private static final Pattern TXT_FILENAME_PATTERN = Pattern.compile(".*\".*\\.txt\".*");
  // Matches a Debug.Print statement up to the next statement separator
  private static final Pattern DEBUG_PRINT_PATTERN = Pattern.compile("\\bDebug\\.Print\\b(?:\"[^\"]*\"|[^\":]++)*+", Pattern.CASE_INSENSITIVE);
  // Matches a VBScript string-concat expression: sequence of quoted strings and identifiers joined by & or +
  // e.g. "MFDOOM\Attract" & i & ".mp3"  or  "Jingel1" + ".mp3"  or  "intro.mp3"
  private static final Pattern MP3_EXPRESSION_PATTERN = Pattern.compile(
      "(?:\"[^\"]*\"|\\w+)(?:\\s*[&+]\\s*(?:\"[^\"]*\"|\\w+))*",
      Pattern.CASE_INSENSITIVE);

  // MusicDirectory = GetMusicFolder & "\Blood Machines OST"  (variable name contains "music" and "dir"/"folder"/"path")
  private static final Pattern MUSIC_DIR_PATTERN = Pattern.compile(
      "^\\s*(?:Dim\\s+)?\\w*music\\w*(?:dir|folder|path)\\w*\\s*=\\s*(?:[\\w.()]+\\s*&\\s*)?\"([^\"]+)\"\\s*(?:'.*)?$",
      Pattern.CASE_INSENSITIVE);

  private static final Pattern STRING_LITERAL_PATTERN = Pattern.compile("\"((?:[^\"]|\"\")*)\"");
  private static final Pattern ROM_CANDIDATE_PATTERN = Pattern.compile("(?<![\\w])c?GameName\\s*=\\s*\"([^\"]*)\"", Pattern.CASE_INSENSITIVE);
  private static final Pattern SINGLE_LINE_IF_PATTERN = Pattern.compile("If\\s+(.+?)\\s+Then\\s+(.+)", Pattern.CASE_INSENSITIVE);
  private static final Pattern END_IF_SUFFIX_PATTERN = Pattern.compile("(?:^|\\s)End\\s+If$", Pattern.CASE_INSENSITIVE);
  private static final Pattern CONDITION_PATTERN = Pattern.compile("\\(?\\s*(\\w+)\\s*(=|<>)\\s*([^()]+?)\\s*\\)?");
  private static final Pattern VAR_PATTERN = Pattern.compile("(?:Set\\s+)?(\\w*)\\s*=\\s*(.*)", Pattern.CASE_INSENSITIVE);
  private static final Pattern CONST_PATTERN = Pattern.compile("(?:(?:Private|Public)\\s+)?Const\\s+(.*)", Pattern.CASE_INSENSITIVE);
  private static final Pattern SELECT_CASE_PATTERN = Pattern.compile("Select\\s+Case\\s+(.+)", Pattern.CASE_INSENSITIVE);
  private static final Pattern CASE_ELSE_PATTERN = Pattern.compile("Case\\s+Else", Pattern.CASE_INSENSITIVE);
  private static final Pattern CASE_PATTERN = Pattern.compile("Case\\s+(.+)", Pattern.CASE_INSENSITIVE);
  private static final Pattern END_SELECT_PATTERN = Pattern.compile("End\\s+Select", Pattern.CASE_INSENSITIVE);
  private static final Pattern END_PROCEDURE_PATTERN = Pattern.compile("End\\s+(Sub|Function|Property)", Pattern.CASE_INSENSITIVE);

  /**
   * all lower case !
   */
  private final static List<String> IGNORED_SCRIPTS = Arrays.asList("core.vbs", "controller.vbs", "vpmkeys.vbs");

  /**
   * Number of table files that can be scanned at the same time. The scan only reads files, no database is involved,
   * so callers may run up to this many scans in parallel.
   */
  public static final int MAX_PARALLEL_SCANS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));

  private static final AtomicInteger threadCounter = new AtomicInteger();

  private static final ExecutorService scheduler = Executors.newFixedThreadPool(MAX_PARALLEL_SCANS, r -> {
    Thread thread = new Thread(r, "vpx-file-scanner-" + threadCounter.incrementAndGet());
    thread.setDaemon(true);
    return thread;
  });

  VPXFileScanner() {
    //force scan method
  }

  public static ScanResult scan(@NonNull File gameFile, @NonNull File scriptFolder) {
    return scan(gameFile, scriptFolder, null);
  }

  /**
   * @param scriptOverride the .vbs file VPX runs instead of the script of the table, it may not exist
   */
  public static ScanResult scan(@NonNull File gameFile, @NonNull File scriptFolder, @Nullable File scriptOverride) {
    ScanResult result = new ScanResult();
    Future<ScanResult> future = scheduler.submit(() -> {
      long start = System.currentTimeMillis();

      String override = VPXUtil.readScriptOverride(scriptOverride);
      if (override != null) {
        LOG.info("Scanning {}, VPX runs it instead of the script of {}", scriptOverride.getAbsolutePath(), gameFile.getName());
      }
      String script = override != null ? override : VPXUtil.readScript(gameFile);
      result.setScriptHints(ScriptHintsParser.parse(script));
      List<String> allLines = scanLines(gameFile, scriptFolder, result, script);

      //---------------------
      // Post manupulations

      if (StringUtils.isNotEmpty(result.getGameName())) {
        result.setRom(result.getGameName());
      }

      //apply table name as ROM name, e.g. for EM tables
      if (StringUtils.isEmpty(result.getRom()) && !StringUtils.isEmpty(result.getTableName())) {
        result.setRom(result.getTableName());
      }

      // the deep scan reads the script of the table file, which is not used if there is an override
      if (override == null && StringUtils.isEmpty(result.getRom()) && allLines.size() > 1) {
        LOG.info("Regular scan failed, running deep scan for {}", gameFile.getAbsolutePath());
        runDeepScan(gameFile, result);
      }

      if (!StringUtils.isEmpty(result.getRom())) {
        LOG.info("Finished scan of table {}, found ROM '{}', took {} ms for {} lines.", gameFile.getAbsolutePath(), result.getRom(), (System.currentTimeMillis() - start), allLines.size());
      }
      else if (StringUtils.isEmpty(result.getRom()) && StringUtils.isEmpty(result.getTableName()) && !StringUtils.isEmpty(result.getHsFileName())) {
        result.setTableName(FilenameUtils.getBaseName(result.getHsFileName()));
        LOG.info("Finished scan of table {}, found EM highscore filename '{}', took {} ms for {} lines.", gameFile.getAbsolutePath(), result.getHsFileName(), (System.currentTimeMillis() - start), allLines.size());
      }
      else {
        LOG.info("Finished scan of table {}, no ROM found', took {} ms for {} lines.", gameFile.getAbsolutePath(), (System.currentTimeMillis() - start), allLines.size());
      }

//        if (!result.isFoundControllerStop()) {
//      LOG.warn("No 'Controller.stop' call found for \"" + gameFile.getAbsolutePath() + "\"");
//        }

      if (!StringUtils.isEmpty(result.getSomeTextFile()) && StringUtils.isEmpty(result.getHsFileName())) {
        result.setHsFileName(result.getSomeTextFile());
      }

      if (StringUtils.isEmpty(result.getRom()) && !StringUtils.isEmpty(result.getHsFileName())) {
        result.setRom(FilenameUtils.getBaseName(result.getHsFileName()));
      }

      return result;
    });

    try {
      return future.get(130, TimeUnit.SECONDS);
    }
    catch (TimeoutException e) {
      LOG.error("Failed to read {}: {}", gameFile.getAbsolutePath(), "read timed out");
      return result;
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", gameFile.getAbsolutePath(), e.getMessage(), e);
      return result;
    }
  }

  private static void runDeepScan(File gameFile, ScanResult result) {
    BufferedReader bufferedReader = null;
    ReverseLineInputStream reverseLineInputStream = null;
    String line = null;
    try {
      reverseLineInputStream = new ReverseLineInputStream(gameFile);
      bufferedReader = new BufferedReader(new InputStreamReader(reverseLineInputStream));

      bufferedReader.readLine();//skip last line if empty
      while (true) {
        line = bufferedReader.readLine();
        if (line == null) {
          line = bufferedReader.readLine();
          line = bufferedReader.readLine();
          if (line == null) {
            break;
          }
        }

        if (result.isScanComplete() || line.trim().equals("Option Explicit")) {
          break;
        }

        lineSearchRom(result, line);
        lineSearchTableName(result, line);
        lineSearchNvOffset(result, line);
        lineSearchHsFileName(result, line);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read rom line '{}' for  {}: {}", line, gameFile.getAbsolutePath(), e.getMessage(), e);
    }
    finally {
      try {
        if (reverseLineInputStream != null) {
          reverseLineInputStream.close();
        }

        if (bufferedReader != null) {
          bufferedReader.close();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to close vpx file stream: {}", e.getMessage(), e);
      }
    }
  }

  private static void lineSearchHsFileName(ScanResult result, String line) {
    if (HS_FILENAME_PATTERN.matcher(line).matches()) {
      String pattern = "HSFileName";
      if (line.contains("'") && line.trim().indexOf("'") < line.indexOf(pattern)) {
        return;
      }

      String hsFileName = extractLineValue(line, pattern);
      result.setHsFileName(hsFileName);
    }
  }

  private static void lineSearchTextFileName(ScanResult result, String line) {
    if (!line.contains("Array(") && TXT_FILENAME_PATTERN.matcher(line).matches()) {
      String pattern = ".txt";
      if (line.contains("'") && line.trim().indexOf("'") < line.indexOf(pattern)) {
        return;
      }

      String hsFileName = line.substring(0, line.indexOf(".txt") + 4);
      if (hsFileName.contains("\"")) {
        hsFileName = hsFileName.substring(hsFileName.lastIndexOf("\"") + 1);
        if (hsFileName.equals(".txt")) {
          return;
        }
        if (hsFileName.endsWith("LUT.txt") || hsFileName.toLowerCase().contains("debug") || hsFileName.contains("/")) {
          return;
        }

        result.setSomeTextFile(hsFileName);
      }
    }
  }

  /**
   * Detects a music folder variable, e.g. MusicDirectory = GetMusicFolder & "\Blood Machines OST"
   * so that following relative music filenames are resolved against that subfolder.
   */
  private static void lineSearchMusicSubFolder(ScanResult result, String line) {
    Matcher matcher = MUSIC_DIR_PATTERN.matcher(line);
    if (!matcher.matches()) {
      return;
    }
    String folder = matcher.group(1).replace('\\', '/').replaceAll("/+", "/");
    folder = StringUtils.strip(folder, "/ ");
    if (!folder.isEmpty() && !folder.contains(":") && !folder.contains("..")) {
      result.setMusicSubFolder(folder);
    }
  }

  private static void lineSearchMp3FileName(ScanResult result, String line) {
    if (!line.toLowerCase().contains(".mp3") && !line.toLowerCase().contains(".wav") && !line.toLowerCase().contains(".ogg")) {
      return;
    }
    // script-coded PUP packs (e.g. Orbital) play their audio via PuPlayer, these files are not part of the music folder
    if (Strings.CI.contains(line, "PuPlayer")) {
      return;
    }
    // log output is not a music reference
    line = DEBUG_PRINT_PATTERN.matcher(line).replaceAll("");
    Matcher matcher = MP3_EXPRESSION_PATTERN.matcher(line);
    while (matcher.find()) {
      String expr = matcher.group();
      if (!Strings.CI.contains(expr, ".mp3") && !Strings.CI.contains(expr, ".wav") && !Strings.CI.contains(expr, ".ogg")) {
        continue;
      }
      String filename = buildMusicWildcard(expr);
      // a colon is not allowed in file names, the expression is a text or an absolute path
      if (filename != null && !filename.contains(":")) {
        if (filename.equalsIgnoreCase(".mp3")
            || filename.equalsIgnoreCase("*.mp3")
            || filename.equalsIgnoreCase(".wav")
            || filename.equalsIgnoreCase("*.wav")
            || filename.equalsIgnoreCase(".ogg")
            || filename.equalsIgnoreCase("*.ogg")
        ) {
          continue;
        }
        filename = filename.replaceAll("\\\\", "/");
        if (result.getMusicSubFolder() != null && !filename.contains("/")) {
          filename = result.getMusicSubFolder() + "/" + filename;
        }
        addAsset(result, filename);
      }
    }
  }

  /**
   * Adds an mp3 asset path to the result, deduplicating by filename.
   * If the same filename (basename) is already present, the entry with the path wins over
   * the plain filename — i.e. "sounds/intro.mp3" replaces "intro.mp3", but not vice versa.
   */
  private static void addAsset(ScanResult result, String newAsset) {
    String newName = FilenameUtils.getName(newAsset);
    boolean newHasPath = !newName.equals(newAsset);
    List<String> assets = result.getAssets();
    for (int i = 0; i < assets.size(); i++) {
      String existing = assets.get(i);
      if (FilenameUtils.getName(existing).equalsIgnoreCase(newName)) {
        // Same base filename already present — upgrade to the path-qualified version if needed
        boolean existingHasPath = !FilenameUtils.getName(existing).equals(existing);
        if (newHasPath && !existingHasPath) {
          assets.set(i, newAsset);
        }
        return;
      }
    }
    assets.add(newAsset);
  }

  /**
   * Converts a VBScript concat expression into a wildcard filename.
   * Quoted parts contribute their literal content; variable tokens become *.
   * e.g. "MFDOOM\Attract" & i & ".mp3"  ->  MFDOOM\Attract*.mp3
   */
  private static String buildMusicWildcard(String expr) {
    StringBuilder sb = new StringBuilder();
    for (String part : splitOnAmpersandOutsideQuotes(expr)) {
      if (part.startsWith("\"") && part.endsWith("\"") && part.length() >= 2) {
        sb.append(part, 1, part.length() - 1);
      }
      else {
        // variable or number — use wildcard, but don't double up
        if (sb.isEmpty() || sb.charAt(sb.length() - 1) != '*') {
          sb.append('*');
        }
      }
    }
    String result = sb.toString();
    return (Strings.CI.contains(result, ".mp3") || Strings.CI.contains(result, ".wav") || Strings.CI.contains(result, ".ogg")) ? result : null;
  }

  /**
   * Splits a VBScript concat expression by & or + while respecting quoted strings.
   * e.g. "bgout_T&Jfoo" & var & ".mp3"  ->  ["\"bgout_T&Jfoo\"", "var", "\".mp3\""]
   * e.g. "Jingel1" + ".mp3"             ->  ["\"Jingel1\"", "\".mp3\""]
   */
  private static List<String> splitOnAmpersandOutsideQuotes(String expr) {
    List<String> parts = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean inString = false;
    for (int i = 0; i < expr.length(); i++) {
      char c = expr.charAt(i);
      if (c == '"') {
        inString = !inString;
        current.append(c);
      }
      else if ((c == '&' || c == '+') && !inString) {
        String part = current.toString().trim();
        if (!part.isEmpty()) {
          parts.add(part);
        }
        current.setLength(0);
      }
      else {
        current.append(c);
      }
    }
    String last = current.toString().trim();
    if (!last.isEmpty()) {
      parts.add(last);
    }
    return parts;
  }

  public static List<String> scanLines(File gameFile, File scriptFolder, ScanResult result, String script) {
    EvaluationContext evalctxt = new EvaluationContext();

    // so that curDir can be resolved 
    evalctxt.setVarValue("curdir", ".");
    // simulate Table1 object
    Map<String, String> table1 = new HashMap<>();
    table1.put("Filename", FilenameUtils.getBaseName(gameFile.getName()));
    evalctxt.setVarValue("Table1", table1);

    return scanLines(evalctxt, gameFile, scriptFolder, result, script);
  }

  /**
   * Recursive, sharing EvaluationContext
   */
  private static List<String> scanLines(EvaluationContext evalctxt, File gameFile, File scriptFolder, ScanResult result, String script) {
    script = script.replaceAll("\r\n", "\n");
    script = script.replaceAll("\r", "\n");
    List<String> allLines = new ArrayList<>(Arrays.asList(script.split("\n")));
    LOG.info("Scanning {} lines for {}", allLines.size(), gameFile.getName());
    List<String> includedScripts = new ArrayList<>();

    int nbline = 0;
    String prevLine = "";
    Deque<SelectCase> selects = new ArrayDeque<>();
    for (String fulline : allLines) {
      String[] statements = stripComments(fulline);
      if (prevLine.isEmpty()) {
        statements = applySingleLineIf(statements, evalctxt);
      }
      for (String statement : statements) {
        if (statement.endsWith("_")) {
          prevLine += statement.substring(0, statement.length() - 1) + " ";
        }
        else {
          prevLine += statement;
          if (!applySelectCase(prevLine, selects, evalctxt)) {
            boolean selected = selects.stream().allMatch(select -> select.active);
            detectLine(result, includedScripts, evalctxt, nbline, prevLine, selected);
          }
          // new real line
          prevLine = "";
        }
      }
      nbline++;
    }

    // now parse included scripts
    for (String included : includedScripts) {
      if (!IGNORED_SCRIPTS.contains(included.toLowerCase())) {
        // search first in the table folder
        File includedFile = new File(gameFile.getParentFile(), included);
        if (!includedFile.exists()) {
          includedFile = new File(scriptFolder, included);
        }
        if (includedFile.exists()) {
          try (InputStream in = new FileInputStream(includedFile)) {
            String includedScript = IOUtils.toString(in, StandardCharsets.UTF_8);
            scanLines(evalctxt, gameFile, scriptFolder, result, includedScript);
          }
          catch (IOException ioe) {
            LOG.error("Cannot open included script {}", included, ioe);
          }
        }
      }
      // a script may be included by several scripts, every table includes core.vbs
      if (result.getScripts().stream().noneMatch(included::equalsIgnoreCase)) {
        result.getScripts().add(included);
      }
    }

    //-------------------
    // Copy discovered variables into Scanresult

    String cGameName = Objects.toString(evalctxt.getVarValue("cGameName"), evalctxt.getVarValue("GameName"));
    if (StringUtils.isNotEmpty(cGameName)) {
      result.setRom(cGameName);
    }

    String tableName = Objects.toString(evalctxt.getVarValue("TableName"), evalctxt.getVarValue("B2STableName"));
    if (StringUtils.isNotEmpty(tableName)) {
      result.setTableName(tableName);
    }

    String pGameName = evalctxt.getVarValue("pGameName");
    if (StringUtils.isNotEmpty(pGameName)) {
      result.setPupPackName(pGameName);
    }
    pGameName = evalctxt.getVarValue("cPuPPack");
    if (StringUtils.isNotEmpty(pGameName)) {
      result.setPupPackName(pGameName);
    }

    Object vrroom = ObjectUtils.firstNonNull(evalctxt.getVarValue("vrroom"), evalctxt.getVarValue("vr_room"));
    if (vrroom != null) {
      result.setVrRoomSupport(true);
      result.setVrRoomDisabled(vrroom.toString().equals("0"));
    }

    return allLines;
  }

  /**
   * Resolve a single line If statement, e.g. used as ROM selector:
   * <pre>If RomSet = 2 then cGameName="blkhole2":DisplayTimer6.Enabled = true End If</pre>
   * When the condition can be evaluated, only the statements of the matching branch are returned.
   * When it cannot, the statements of the Then branch are returned, as the scanner did before.
   */
  static String[] applySingleLineIf(String[] statements, EvaluationContext evalctxt) {
    if (statements.length == 0 || statements[statements.length - 1].endsWith("_")) {
      return statements;
    }
    Matcher matcher = SINGLE_LINE_IF_PATTERN.matcher(statements[0]);
    if (!matcher.matches()) {
      return statements;
    }

    List<String> thenPart = new ArrayList<>();
    List<String> elsePart = new ArrayList<>();
    List<String> current = thenPart;
    List<String> body = new ArrayList<>();
    body.add(matcher.group(2));
    body.addAll(Arrays.asList(statements).subList(1, statements.length));
    for (String statement : body) {
      statement = END_IF_SUFFIX_PATTERN.matcher(statement).replaceFirst("").trim();
      int elseIdx = indexOfKeyword(statement, "Else");
      if (elseIdx >= 0 && current == thenPart) {
        addStatement(thenPart, statement.substring(0, elseIdx));
        current = elsePart;
        statement = statement.substring(elseIdx + "Else".length());
      }
      addStatement(current, statement);
    }

    Boolean condition = evaluateCondition(matcher.group(1), evalctxt);
    List<String> selected = Boolean.FALSE.equals(condition) ? elsePart : thenPart;
    return selected.toArray(new String[0]);
  }

  private static void addStatement(List<String> statements, String statement) {
    statement = statement.trim();
    if (!statement.isEmpty()) {
      statements.add(statement);
    }
  }

  /**
   * @return the index of the keyword as a whole word outside a string, -1 if not found
   */
  private static int indexOfKeyword(String statement, String keyword) {
    boolean inString = false;
    for (int i = 0; i < statement.length(); i++) {
      char c = statement.charAt(i);
      if (c == '"') {
        inString = !inString;
      }
      else if (!inString && statement.regionMatches(true, i, keyword, 0, keyword.length())) {
        boolean startOk = i == 0 || !Character.isLetterOrDigit(statement.charAt(i - 1)) && statement.charAt(i - 1) != '_';
        int end = i + keyword.length();
        boolean endOk = end == statement.length() || !Character.isLetterOrDigit(statement.charAt(end)) && statement.charAt(end) != '_';
        if (startOk && endOk) {
          return i;
        }
      }
    }
    return -1;
  }

  /**
   * Evaluate simple conditions like <code>RomSet = 2</code>, <code>Mode &lt;&gt; "abc"</code>
   * @return null when the condition cannot be evaluated
   */
  static Boolean evaluateCondition(String condition, EvaluationContext evalctxt) {
    Matcher matcher = CONDITION_PATTERN.matcher(condition.trim());
    if (!matcher.matches()) {
      return null;
    }
    Object left = evalctxt.getVarValue(matcher.group(1));
    Object right = evaluateOperand(matcher.group(3).trim(), evalctxt);
    if (left == null || right == null) {
      return null;
    }

    return "=".equals(matcher.group(2)) == valuesEqual(left, right);
  }

  private static boolean valuesEqual(Object left, Object right) {
    BigDecimal leftNumber = toNumber(left);
    BigDecimal rightNumber = toNumber(right);
    if (leftNumber != null && rightNumber != null) {
      return leftNumber.compareTo(rightNumber) == 0;
    }
    return left.toString().equalsIgnoreCase(right.toString());
  }

  /**
   * State of a Select Case block
   */
  static class SelectCase {
    /** the selector value, null when it cannot be evaluated */
    final Object selector;
    /** true when a previous Case matched */
    boolean matched;
    /** true when a Case could not be evaluated, the following branches can then not be excluded */
    boolean uncertain;
    /** true when the statements of the current branch are (or may be) executed */
    boolean active = false;

    SelectCase(Object selector) {
      this.selector = selector;
      this.uncertain = selector == null;
    }
  }

  /**
   * Track Select Case blocks, e.g. used as ROM selector:
   * <pre>Select Case RomSet
   *   Case 0: cGameName = "tz_94ch"
   *   Case 1: cGameName = "tz_94h"
   * End Select</pre>
   * When the selector and the Case values can be evaluated, only the matching branch is active.
   * Else every branch is active, as the scanner did before.
   * @return true if the statement is a Select / Case / End Select statement
   */
  static boolean applySelectCase(String statement, Deque<SelectCase> selects, EvaluationContext evalctxt) {
    statement = statement.trim();
    Matcher matcher = SELECT_CASE_PATTERN.matcher(statement);
    if (matcher.matches()) {
      selects.push(new SelectCase(evaluateOperand(matcher.group(1).trim(), evalctxt)));
      return true;
    }
    if (END_SELECT_PATTERN.matcher(statement).matches()) {
      selects.poll();
      return true;
    }
    if (END_PROCEDURE_PATTERN.matcher(statement).matches()) {
      // a Select block never spans procedures, protects against a missed End Select
      selects.clear();
      return false;
    }
    SelectCase select = selects.peek();
    if (select == null) {
      return false;
    }
    if (CASE_ELSE_PATTERN.matcher(statement).matches()) {
      select.active = !select.matched || select.uncertain;
      return true;
    }
    matcher = CASE_PATTERN.matcher(statement);
    if (matcher.matches()) {
      if (select.uncertain) {
        select.active = true;
        return true;
      }
      Boolean matches = false;
      for (String value : splitCaseValues(matcher.group(1))) {
        Object caseValue = evaluateOperand(value, evalctxt);
        if (caseValue == null) {
          // e.g. Case Is > 2 or Case 1 To 5
          matches = null;
          break;
        }
        if (valuesEqual(select.selector, caseValue)) {
          matches = true;
          break;
        }
      }
      if (matches == null) {
        select.uncertain = true;
        select.active = true;
      }
      else {
        select.active = matches && !select.matched;
        select.matched |= matches;
      }
      return true;
    }
    return false;
  }

  private static List<String> splitCaseValues(String values) {
    List<String> parts = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean inString = false;
    for (char c : values.toCharArray()) {
      if (c == '"') {
        inString = !inString;
      }
      if (c == ',' && !inString) {
        parts.add(current.toString().trim());
        current.setLength(0);
      }
      else {
        current.append(c);
      }
    }
    parts.add(current.toString().trim());
    return parts;
  }

  private static Object evaluateOperand(String operand, EvaluationContext evalctxt) {
    if (operand.length() >= 2 && operand.startsWith("\"") && operand.endsWith("\"")) {
      return operand.substring(1, operand.length() - 1).replace("\"\"", "\"");
    }
    if (operand.equalsIgnoreCase("true") || operand.equalsIgnoreCase("false")) {
      return Boolean.valueOf(operand);
    }
    BigDecimal number = toNumber(operand);
    if (number != null) {
      return number;
    }
    if (operand.matches("\\w+")) {
      return evalctxt.getVarValue(operand);
    }
    return null;
  }

  private static BigDecimal toNumber(Object value) {
    if (value instanceof BigDecimal bd) {
      return bd;
    }
    if (value instanceof Number n) {
      return new BigDecimal(n.toString());
    }
    if (value instanceof String s) {
      try {
        return new BigDecimal(s.trim());
      }
      catch (NumberFormatException e) {
        return null;
      }
    }
    return null;
  }

  /**
   * @param selected false when the line is in a Case branch that is not selected, its assignments are then ignored
   */
  /**
   * The COM object of the old PinMAME for Spinball tables, the PinMAME plugin of VPX 10.9 only replaces VPinMAME.Controller.
   */
  private static final String VPINSPA_CONTROLLER = "VPinSPA.Controller";

  private static void detectLine(ScanResult result, List<String> includedScripts, EvaluationContext evalctxt, int nbline, String line, boolean selected) {
    try {
      if (Strings.CI.contains(line, VPINSPA_CONTROLLER)) {
        result.setVpinSpa(true);
      }
      lineDetectWith(line, evalctxt);
      if (selected) {
        lineEvaluateVars(line, evalctxt);
        lineSearchGameName(result, line, evalctxt);
      }

//      lineSearchRom(result, line);
//      lineSearchPupPack(result, line);
//      lineSearchTableName(result, line);

      lineSearchNvOffset(result, line);
      lineSearchHsFileName(result, line);
      lineSearchTextFileName(result, line);
      lineSearchMusicSubFolder(result, line);
      lineSearchMp3FileName(result, line);
      lineSearchControllerStop(result, line);

      //lineSearchVRRoom(result, line);
      lineSearchDMDType(result, line);
      lineSearchInitUltraDmd(result, line, evalctxt);
      lineSearchDMDProjectFolder(result, line, evalctxt);
      lineSearchScript(includedScripts, line, evalctxt);
    }
    catch (Exception e) {
      LOG.error("error on line {}", nbline, e);
    }
  }

  /**
   * All ROM names the script assigns as string literals to {@code cGameName}, {@code GameName} or
   * {@code Controller.GameName}, in every branch: tables that let the player choose the ROM version
   * ({@code Select Case RomSet}, {@code If .. Then cGameName = ..}) need all of them. Commented out assignments are
   * ignored.
   *
   * @return the distinct names (case-insensitive), in the order of the script
   */
  @NonNull
  public static List<String> findRomCandidates(@Nullable String script) {
    List<String> roms = new ArrayList<>();
    if (StringUtils.isEmpty(script)) {
      return roms;
    }
    for (String line : script.split("\\r?\\n|\\r")) {
      for (String statement : stripComments(line)) {
        Matcher matcher = ROM_CANDIDATE_PATTERN.matcher(statement);
        while (matcher.find()) {
          String rom = matcher.group(1).trim();
          if (!rom.isEmpty() && !rom.contains(" ") && roms.stream().noneMatch(rom::equalsIgnoreCase)) {
            roms.add(rom);
          }
        }
      }
    }
    return roms;
  }

  /**
   * The string literals of the script outside comments, e.g. to find the files a table reads or writes by name.
   * Doubled quotes ({@code ""}) are an escaped quote.
   *
   * @return the distinct literals, in the order of the script, empty ones left out
   */
  @NonNull
  public static List<String> findStringLiterals(@Nullable String script) {
    Set<String> literals = new LinkedHashSet<>();
    if (StringUtils.isEmpty(script)) {
      return new ArrayList<>();
    }
    for (String line : script.split("\\r?\\n|\\r")) {
      for (String statement : stripComments(line)) {
        Matcher matcher = STRING_LITERAL_PATTERN.matcher(statement);
        while (matcher.find()) {
          String literal = matcher.group(1).replace("\"\"", "\"");
          if (!literal.isBlank()) {
            literals.add(literal);
          }
        }
      }
    }
    return new ArrayList<>(literals);
  }

  /**
   * @return true if the script, outside comments, contains the given text (case-insensitive), e.g. a COM object name
   */
  public static boolean containsCode(@Nullable String script, @NonNull String text) {
    if (StringUtils.isEmpty(script) || !Strings.CI.contains(script, text)) {
      return false;
    }
    for (String line : script.split("\\r?\\n|\\r")) {
      for (String statement : stripComments(line)) {
        if (Strings.CI.contains(statement, text)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Complex case
   * Const tableName = "ex""'otic" & " 'and' " & "com'""plex" ' with a "comment" at the end
   * => ex"'otic 'and' com'"plex
   */
  public static String[] stripComments(String line) {
    ArrayList<String> statements = new ArrayList<>();
    int idx = 0;
    boolean inString = false;
    StringBuilder bld = new StringBuilder();
    while (idx < line.length()) {
      char c = line.charAt(idx);
      if (c == '\'' && !inString) {
        // start of comment then end of statements
        break;
      }
      // detection of a column outside a string => capture statement and re-init buffer
      if (c == ':' && !inString) {
        String statement = bld.toString().trim();
        if (!statement.isEmpty()) {
          statements.add(statement);
        }
        bld.setLength(0);
      }
      else {
        // this is a character to keep
        if (c == '\"') {
          // detection of String
          inString = !inString;
        }
        bld.append(c);
      }
      idx++;
    }
    // end of the line, capture latest statement
    String statement = bld.toString().trim();
    if (!statement.isEmpty()) {
      statements.add(statement);
    }
    return statements.toArray(new String[0]);
  }

  private static void lineEvaluateVars(String line, EvaluationContext evalctxt) {
    Matcher constMatcher = CONST_PATTERN.matcher(line);
    if (constMatcher.matches()) {
      final String varargs = constMatcher.group(1);
      evalctxt.onEvaluateList("TO_ARRAY(" + varargs + ")", list -> {
        //LOG.info("line parsed {}", varargs);
      });
    }
    else {
      Matcher matcher = VAR_PATTERN.matcher(line);
      if (matcher.matches()) {
        String var = matcher.group(1);
        String varExp = matcher.group(2).trim();
        evalctxt.setVarExpression(var, varExp);
      }
    }
  }

  private static void lineSearchNvOffset(@NonNull ScanResult result, @NonNull String line) {
    if (result.getNvOffset() > 0) {
      return;
    }

    if (line.trim().startsWith("NVOffset") && line.contains("(") && line.contains(")")) {
      String nvOffsetString = null;
      try {
        nvOffsetString = line.substring(line.indexOf("(") + 1, line.indexOf(")"));
        int i = Integer.parseInt(nvOffsetString);
        if (i >= 0) {
          result.setNvOffset(i);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to read NVOffset from line \"{}\" and segment \"{}\": {}", line, nvOffsetString, e.getMessage());
      }
    }
  }

  private static void lineSearchTableName(@NonNull ScanResult result, @NonNull String line) {
    if (!StringUtils.isEmpty(result.getTableName())) {
      return;
    }

    int patternMatch = matchesPatterns(tableNamePatternList, line);
    if (patternMatch != -1) {
      String pattern = PATTERN_TABLENAME.get(patternMatch);
      result.setTableName(extractLineValue(line, pattern));
    }
  }

  private static void lineSearchControllerStop(@NonNull ScanResult result, @NonNull String line) {
    //for some reason there are 2x variants with upper and lower case
    if (line.toLowerCase().contains("controller.stop")) {
      result.setFoundControllerStop(true);
    }
    //for some reason there are 2x variants with upper and lower case
    if (line.toLowerCase().contains("table1_exit")) {
      result.setFoundTableExit(true);
    }
  }

  /**
   * Single line eval for rom name
   */
  private static void lineSearchRom(@NonNull ScanResult result, @NonNull String line) {
    if (!StringUtils.isEmpty(result.getRom())) {
      if (!line.toLowerCase().startsWith("const cgamename")) {
        return;
      }
    }

    int patternMatch = matchesPatterns(romNamePatternList, line);
    if (patternMatch != -1) {
      String pattern = PATTERN_ROM.get(patternMatch);
      result.setRom(extractLineValue(line, pattern));
    }
  }

  private static void lineDetectWith(@NonNull String line, EvaluationContext evalctxt) {
    if (line.startsWith("With ")) {
      String object = null;
      if (Strings.CI.startsWith(line, "With Controller")) {
        object = "Controller";
      }
      else if (Strings.CI.startsWith(line, "With FlexDMD")) {
        object = "FlexDMD";
      }
      if (object != null) {
        evalctxt.setTempValue("withCurrentObject", object);
      }
    }
    else if (line.startsWith("End With")) {
      evalctxt.removeTempValue("withCurrentObject");
    }
  }

  /**
   * Single line eval for rom name
   */
  private static void lineSearchGameName(@NonNull ScanResult result, @NonNull String line, EvaluationContext evalctxt) {
    if (line.contains(".GameName")) {
      String gameName = extractAfterPatternsValue(line, ".GameName", "=");
      gameName = StringUtils.substringBefore(gameName, ":");
      // object if specified before
      String object = StringUtils.substringBefore(line, ".GameName").trim();
      if (StringUtils.isEmpty(object)) {
        // object is not specified, get the With Object statement
        object = evalctxt.getTempValue("withCurrentObject");
      }

      // handler when gameName is computed
      if (StringUtils.isNotEmpty(object)) {
        final String with = object;
        evalctxt.onEvaluateString(gameName, res -> {
          if ("Controller".equalsIgnoreCase(with)) {
            result.setGameName(res);
          }
          else if ("FlexDMD".equalsIgnoreCase(with)) {
            result.setDMDGameName(res);
          }
        });
      }
    }
  }

  /*
   * Single line eval for rom name
   */
  /*private static void lineSearchVRRoom(@NonNull ScanResult result, @NonNull String line) {
    if (result.isVrRoomSupport()) {
      return;
    }

    if (line.toLowerCase().contains("const vrroom ") || line.toLowerCase().contains("const vr_room ")) {
      result.setVrRoomSupport(true);

      if (line.toLowerCase().contains("const vrroom = 0")
          || line.toLowerCase().contains("const vrroom=0")
          || line.toLowerCase().contains("const vr_room=0")
          || line.toLowerCase().contains("const vr_room = 0")
      ) {
        result.setVrRoomDisabled(true);
      }
    }
  }*/

  /**
   * Single line eval for rom name
   */
  /*private static void lineSearchPupPack(@NonNull ScanResult result, @NonNull String line) {
    if (!StringUtils.isEmpty(result.getPupPackName()) || line.startsWith("'")) {
      return;
    }

    int patternMatch = matchesPatterns(pupPackPatternList, line);
    if (patternMatch != -1) {
      String pattern = PATTERN_PUP_PACK.get(patternMatch);
      result.setPupPackName(extractLineValue(line, pattern));
    }
  }*/
  private static void lineSearchDMDType(ScanResult result, String line) {
    if (Strings.CI.contains(line, "CreateObject(\"UltraDMD.DMDObject\")")) {
      result.setDMDType("UltraDMD");
    }
    else if (Strings.CI.contains(line, "CreateObject(\"FlexDMD.FlexDMD\")")) {
      result.setDMDType("FlexDMD");
    }
  }

  private static void lineSearchInitUltraDmd(ScanResult result, String line, EvaluationContext evalctxt) {
    if (Strings.CI.startsWith(line, "InitUltraDMD")) {
      int idx = line.indexOf(",");
      String folder = line.substring(12, idx);
      //String tableName = line.substring(idx + 1);

      // cf UltraDMD_Options.vbs
      result.setDMDType("UltraDMD");
      evalctxt.onEvaluateString(folder, res -> {
        String prjFolder = res + ".UltraDMD";
        if (isValidDMDProjectFolder(prjFolder)) {
          result.setDMDProjectFolder(prjFolder);
        }
      });
    }
  }

  private static void lineSearchDMDProjectFolder(ScanResult result, String line, EvaluationContext evalctxt) {
    String prjFolder = null;
    if (Strings.CI.contains(line, ".SetProjectFolder")) {
      prjFolder = extractAfterPatternsValue(line, ".SetProjectFolder");
    }
    else if (Strings.CI.contains(line, ".ProjectFolder")) {
      prjFolder = extractAfterPatternsValue(line, ".ProjectFolder", "=");
    }
    else if (Strings.CI.contains(line, ".FlexDMD\\")) {
      int idx = StringUtils.indexOfIgnoreCase(line, ".FlexDMD\\");
      String upToFolder = line.substring(0, idx + ".FlexDMD".length());
      int quoteIdx = upToFolder.lastIndexOf('"');
      if (quoteIdx != -1) {
        String folder = upToFolder.substring(quoteIdx + 1);
        if (isValidDMDProjectFolder(folder)) {
          result.setDMDProjectFolder(folder);
        }
      }
    }

    if (prjFolder != null) {
      evalctxt.onEvaluateString(prjFolder, res -> {
        if (res.startsWith(".\\")) {
          res = StringUtils.substring(res, 2);
          res = Strings.CI.removeEnd(res, "\\");
        }
        else if (res.startsWith("./")) {
          res = StringUtils.substring(res, 2);
          res = Strings.CI.removeEnd(res, "/");
        }
        if (isValidDMDProjectFolder(res)) {
          result.setDMDProjectFolder(res);
        }
      });
    }
  }

  /**
   * The DMD project folder must be a sub folder of the tables folder, never the tables folder itself or anything outside.
   */
  static boolean isValidDMDProjectFolder(String folder) {
    return FileUtils.isSafeRelativePath(folder);
  }


  private static void lineSearchScript(List<String> includedScripts, String line, EvaluationContext evalctxt) {
    if (Strings.CI.contains(line, "GetTextFile")) {
      String script = StringUtils.substringAfter(line, "GetTextFile");
      script = StringUtils.substringBetween(script, "(", ")").trim();
      // the consumer is called again when the value changes, the latest value replaces the previous one
      String[] previous = {null};
      evalctxt.onEvaluateString(script, res -> {
        if (previous[0] != null) {
          includedScripts.remove(previous[0]);
        }
        includedScripts.add(res);
        previous[0] = res;
      });
    }
  }

  //------------------------------------------------------------

  private static String extractLineValue(String line, String pattern) {
    //check if pattern match is behind a comment, then we ignore the line
    if (line.contains("'") && line.trim().indexOf("'") < line.indexOf(pattern)) {
      return null;
    }

    //remove leading quote
    String extract = line.substring(line.indexOf(pattern) + pattern.length() + 1);
    int start = extract.indexOf("\"") + 1;
    String value = extract.substring(start);
    int end = value.indexOf("\"");

    //check if the name matches with the allowed length of the filename
    //this may differ: EM highscore filenames are usually longer that nvram names, this is not differed here!
    if (end - start < MAX_FILENAME_LENGTH) {
      value = value.substring(0, end).trim();
    }
    return value;
  }

  private static String extractAfterPatternsValue(String line, String... patterns) {
    String extract = line;
    for (String pattern : patterns) {
      int idx = Strings.CI.indexOf(extract, pattern);
      // pattern not found
      if (idx < 0) {
        return extract;
      }
      extract = extract.substring(idx + pattern.length()).trim();
    }
    return extract;
  }

  private static int matchesPatterns(List<Pattern> patternList, String line) {
    for (int i = 0; i < patternList.size(); i++) {
      Pattern pattern = patternList.get(i);
      if (pattern.matcher(line).matches()) {
        return i;
      }
    }
    return -1;
  }
}
