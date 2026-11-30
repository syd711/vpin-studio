package de.mephisto.vpin.server.scripteval;

import de.mephisto.vpin.server.roms.ScanResult;
import de.mephisto.vpin.server.util.VPXFileScanner;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests for the bugs found in the scripteval analysis (TODO.md, 2026-11-30)
 */
public class EvaluationRegressionTest {

  @Test
  public void testPendingExpressionsWithSameText() {
    EvaluationContext evalctxt = new EvaluationContext();
    String[] res = { null, null };
    evalctxt.onEvaluateString("y", s -> res[0] = s);
    evalctxt.onEvaluateString("y", s -> res[1] = s);
    evalctxt.setVarValue("y", "v");
    assertEquals("v", res[0]);
    assertEquals("v", res[1]);

    evalctxt = new EvaluationContext();
    evalctxt.setVarExpression("x1", "z");
    evalctxt.setVarExpression("x2", "z");
    evalctxt.setVarValue("z", "w");
    assertEquals("w", evalctxt.getVarValue("x1"));
    assertEquals("w", evalctxt.getVarValue("x2"));
  }

  @Test
  public void testNewAssignmentReplacesPendingExpression() {
    EvaluationContext evalctxt = new EvaluationContext();
    evalctxt.setVarExpression("x", "y");
    evalctxt.setVarExpression("x", "\"abc\"");
    evalctxt.setVarValue("y", "late");
    assertEquals("abc", evalctxt.getVarValue("x"));

    // the last assignment wins, also over a value
    evalctxt.setVarValue("a", "first");
    evalctxt.setVarExpression("a", "b");
    assertNull(evalctxt.getVarValue("a"));
    evalctxt.setVarValue("b", "second");
    assertEquals("second", evalctxt.getVarValue("a"));
  }

  @Test
  public void testPendingConsumerGetsLastValue() {
    EvaluationContext evalctxt = new EvaluationContext();
    List<String> received = new ArrayList<>();
    evalctxt.onEvaluateString("cGameName", received::add);
    evalctxt.setVarExpression("cGameName", "\"tz_94ch\"");
    evalctxt.setVarExpression("cGameName", "\"tz_94h\"");
    assertEquals(List.of("tz_94ch", "tz_94h"), received);
    assertEquals("tz_94h", evalctxt.getVarValue("cGameName"));
  }

  @Test
  public void testScannerRomAndGameNameAgree() {
    String script = """
        With Controller
          .GameName = cGameName
        End With
        Dim cGameName
        Select Case Romset
          Case 0: cGameName = "tz_94ch"
          Case 1: cGameName = "tz_94h"
        End Select
        """;
    ScanResult result = scan(script);
    assertEquals("tz_94h", result.getRom());
    assertEquals("tz_94h", result.getGameName());
  }

  @Test
  public void testAssignmentCopiesValue() {
    EvaluationContext evalctxt = new EvaluationContext();
    evalctxt.setVarExpression("x", "y");
    evalctxt.setVarValue("y", "first");
    evalctxt.setVarValue("y", "second");
    assertEquals("first", evalctxt.getVarValue("x"));
  }

  @Test
  public void testCyclicAssignmentsTerminate() {
    // Iron Maiden (Original 2022) VPW: assignments of different Subs referencing each other
    EvaluationContext evalctxt = new EvaluationContext();
    evalctxt.setVarExpression("NextPlayer", "CurrentPlayer + 1");
    evalctxt.setVarExpression("CurrentPlayer", "NextPlayer");
    evalctxt.setVarExpression("CurrentPlayer", "0");
    assertEquals(0, evalctxt.<BigDecimal>getVarValue("CurrentPlayer").intValue());
    assertEquals(1, evalctxt.<BigDecimal>getVarValue("NextPlayer").intValue());

    long start = System.currentTimeMillis();
    ScanResult result = scan("""
        Dim NextPlayer:NextPlayer = CurrentPlayer + 1
        Sub EndOfBall
          CurrentPlayer = NextPlayer
        End Sub
        CurrentPlayer = 0
        Const cGameName = "im_lotb"
        """);
    assertEquals("im_lotb", result.getRom());
    assertTrue(System.currentTimeMillis() - start < 1000);
  }

  @Test
  public void testPendingAssignmentNeverDeliversAstNode() {
    EvaluationContext evalctxt = new EvaluationContext();
    String[] res = { null };
    evalctxt.onEvaluateString("a = b", s -> res[0] = s);
    assertNull(res[0]);
    evalctxt.setVarValue("unrelated", 1);
    assertNull(res[0]);
    evalctxt.setVarValue("b", "x");
    assertEquals("x", res[0]);
    assertEquals("x", evalctxt.getVarValue("a"));
  }

  @Test
  public void testEscapedQuotes() {
    EvaluationContext evalctxt = new EvaluationContext();
    assertEquals("ex\"otic", evalctxt.evaluateString("\"ex\"\"otic\""));
    assertEquals("\"", evalctxt.evaluateString("\"\"\"\""));
    assertEquals("", evalctxt.evaluateString("\"\""));
    assertEquals("a\"b\"c", evalctxt.evaluateString("\"a\"\"b\" & \"\"\"c\""));
  }

  @Test
  public void testHexOnlyOutsideStrings() {
    EvaluationContext evalctxt = new EvaluationContext();
    assertEquals("Tom&harry", evalctxt.evaluateString("\"Tom&harry\""));
    assertEquals("&H10", evalctxt.evaluateString("\"&H10\""));
    assertEquals(31, evalctxt.evaluateNumber("&H1F&").intValue());
    assertEquals(17, evalctxt.evaluateNumber("&h10 + 1").intValue());
    assertEquals(".\\FlexDMD\\", evalctxt.evaluateString("\".\\FlexDMD\\\""));
    // concatenation without spaces is no hex literal when no hex digit follows
    evalctxt.setVarValue("hz", "9000");
    assertEquals("x9000", evalctxt.evaluateString("\"x\"&hz"));
  }

  @Test
  public void testNestedEqualsIsComparison() {
    EvaluationContext evalctxt = new EvaluationContext();
    evalctxt.setVarValue("RomSet", 2);
    assertEquals("xFalse", evalctxt.evaluateString("\"x\" & (RomSet = 3)"));
    assertEquals("xTrue", evalctxt.evaluateString("\"x\" & (RomSet = 2)"));
    assertEquals(2, evalctxt.<BigDecimal>getVarValue("RomSet").intValue());

    // a = b = c assigns the comparison
    evalctxt.setVarExpression("same", "RomSet = 2");
    assertEquals(Boolean.TRUE, evalctxt.getVarValue("same"));
    assertEquals(2, evalctxt.<BigDecimal>getVarValue("RomSet").intValue());

    // top level and Const lists are assignments
    assertEquals(3, evalctxt.evaluateNumber("RomSet = 3").intValue());
    assertEquals(3, evalctxt.<BigDecimal>getVarValue("RomSet").intValue());
    evalctxt.evaluateList("TO_ARRAY(c1 = 1, c2 = (c1 = 1))");
    assertEquals(1, evalctxt.<BigDecimal>getVarValue("c1").intValue());
    assertEquals(Boolean.TRUE, evalctxt.getVarValue("c2"));
  }

  @Test
  public void testOnlyVariablesCanBeAssigned() {
    EvaluationContext evalctxt = new EvaluationContext();
    evalctxt.setVarValue("a", 1);
    evalctxt.setVarValue("b", 2);
    assertNull(evalctxt.evaluateNumber("(a + b) = 3"));
    assertNull(evalctxt.getVarValue("+"));
  }

  @Test
  public void testConcatPrecedence() {
    EvaluationContext evalctxt = new EvaluationContext();
    assertEquals("a3", evalctxt.evaluateString("\"a\" & 1 + 2"));
    assertEquals("a6", evalctxt.evaluateString("\"a\" & 2 * 3"));
    assertEquals("3a", evalctxt.evaluateString("1 + 2 & \"a\""));
    assertEquals("xTrue", evalctxt.evaluateString("\"x\" & (\"a\" & 1 = \"a1\")"));
  }

  @Test
  public void testStructureAccessIsCaseInsensitive() {
    EvaluationContext evalctxt = new EvaluationContext();
    Map<String, String> table1 = new HashMap<>();
    table1.put("Filename", "mytable");
    evalctxt.setVarValue("Table1", table1);
    assertEquals("mytable", evalctxt.evaluateString("Table1.Filename"));
    assertEquals("mytable", evalctxt.evaluateString("table1.FileName"));

    // a member is not reported as undefined variable
    assertNull(evalctxt.evaluateString("Table2.Filename"));
    assertTrue(evalctxt.isUndefinedVar("Table2"));
    assertFalse(evalctxt.isUndefinedVar("Filename"));
  }

  @Test
  public void testScannerTable1FileName() {
    ScanResult result = scan("Const cGameName = Table1.FileName\n");
    assertEquals("mytable", result.getRom());
  }

  @Test
  public void testVBScriptVariablesNotShadowedByConstants() {
    EvaluationContext evalctxt = new EvaluationContext();
    evalctxt.setVarExpression("e", "5");
    evalctxt.setVarExpression("pi", "\"cake\"");
    evalctxt.setVarExpression("DT_FORMAT_LOCAL_DATE", "1");
    assertEquals(5, evalctxt.evaluateNumber("e").intValue());
    assertEquals("cake", evalctxt.evaluateString("pi"));
    assertEquals(1, evalctxt.evaluateNumber("DT_FORMAT_LOCAL_DATE").intValue());
    // VBScript constants still work
    assertEquals("xTrue", evalctxt.evaluateString("\"x\" & True"));
    assertEquals("xFalse", evalctxt.evaluateString("\"x\" & false"));
  }

  @Test
  public void testVBScriptValueFormatting() {
    EvaluationContext evalctxt = new EvaluationContext();
    assertEquals("v5", evalctxt.evaluateString("\"v\" & 2.50*2"));
    assertEquals("v0.333333333333333", evalctxt.evaluateString("\"v\" & 1/3"));
    assertEquals("v0", evalctxt.evaluateString("\"v\" & 0.00"));
    assertEquals("v100", evalctxt.evaluateString("\"v\" & 100"));
    assertEquals("v-1.5", evalctxt.evaluateString("\"v\" & -1.50"));
    assertEquals("x", evalctxt.evaluateString("\"x\" & Null"));
    assertEquals("5", evalctxt.evaluateString("2.5 * 2"));

    String[] res = { null };
    evalctxt.onEvaluateString("10 / 4 * 2", s -> res[0] = s);
    assertEquals("5", res[0]);
  }

  //------------------------------------------ Select Case

  private static final String TZ_SCRIPT = """
      Romset = %s
      With Controller
        .GameName = cGameName
      End With
      Dim cGameName
      Select Case Romset
          Case 0: cGameName = "tz_94ch"	'Coin Based Home Version
          Case 1: cGameName = "tz_94h"	'Free Play Home Version
          Case 2: cGameName = "tz_92"		'Last Arcade Romset
      End Select
      """;

  @Test
  public void testSelectCaseRomSelector() {
    for (String[] expected : new String[][] { { "0", "tz_94ch" }, { "1", "tz_94h" }, { "2", "tz_92" } }) {
      ScanResult result = scan(TZ_SCRIPT.formatted(expected[0]));
      assertEquals(expected[1], result.getRom(), "Romset " + expected[0]);
      assertEquals(expected[1], result.getGameName(), "Romset " + expected[0]);
    }
  }

  @Test
  public void testSelectCaseUnknownSelectorKeepsLastBranch() {
    // Romset from table options cannot be evaluated: as before, the last assignment wins
    ScanResult result = scan(TZ_SCRIPT.formatted("Table1.Option(\"ROM\", 0, 2, 1, 0, 0)"));
    assertEquals("tz_92", result.getRom());
  }

  @Test
  public void testSelectCaseElseAndMultipleValues() {
    String script = """
        Const RomVersion = "b"
        Select Case RomVersion
          Case "a", "B"
            cGameName = "rom_ab"
          Case Else
            cGameName = "rom_else"
        End Select
        """;
    assertEquals("rom_ab", scan(script).getRom());
    assertEquals("rom_else", scan(script.replace("\"b\"", "\"z\"")).getRom());
  }

  @Test
  public void testSelectCaseUncertainCase() {
    // Case Is / To cannot be evaluated, the following branches stay active
    String script = """
        Const RomSet = 3
        Select Case RomSet
          Case 1 To 2
            cGameName = "rom_range"
          Case 3
            cGameName = "rom_3"
          Case Else
            cGameName = "rom_else"
        End Select
        """;
    assertEquals("rom_else", scan(script).getRom());
  }

  @Test
  public void testNestedSelectCase() {
    String script = """
        Const Mode = 1
        Const Variant = 2
        Select Case Mode
          Case 1
            Select Case Variant
              Case 1: cGameName = "m1v1"
              Case 2: cGameName = "m1v2"
            End Select
          Case 2
            cGameName = "m2"
        End Select
        TableName = "after"
        """;
    ScanResult result = scan(script);
    assertEquals("m1v2", result.getRom());
    assertEquals("after", result.getTableName());
  }

  @Test
  public void testSelectCaseInProcedureDoesNotLeak() {
    // a Select in a Sub with an unknown selector, and a missing End Select, must not disable later assignments
    String script = """
        Sub Table1_KeyDown(ByVal keycode)
          Select Case keycode
            Case 1: x = 1
        End Sub
        Const cGameName = "rom_after"
        """;
    assertEquals("rom_after", scan(script).getRom());

    script = """
        Const Mode = 1
        Sub Test
          Select Case Mode
            Case 2: y = 1
        End Sub
        Const cGameName = "rom_after"
        """;
    assertEquals("rom_after", scan(script).getRom());
  }

  //------------------------------------------ Declarations

  @Test
  public void testPrivatePublicConstAndLowerCaseSet() {
    ScanResult result = scan("""
        Private Const cGameName = "private_rom"
        Public Const TableName = "public_table"
        set pGameName = "pup"
        Setting = "not a set"
        """);
    assertEquals("private_rom", result.getRom());
    assertEquals("public_table", result.getTableName());
    assertEquals("pup", result.getPupPackName());
  }

  //------------------------------------------

  private ScanResult scan(String script) {
    ScanResult result = new ScanResult();
    VPXFileScanner.scanLines(new File("c:/fake/tables/mytable.vpx"), new File("c:/fake/scripts"), result, script);
    return result;
  }
}
