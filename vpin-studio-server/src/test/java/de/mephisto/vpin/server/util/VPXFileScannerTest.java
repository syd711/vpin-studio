package de.mephisto.vpin.server.util;

import de.mephisto.vpin.server.roms.ScanResult;
import de.mephisto.vpin.server.vpx.VPXUtil;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.springframework.util.StreamUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

public class VPXFileScannerTest {

  private final static File scripts = new File("../testsystem/vPinball/VisualPinball/scripts");
  private final static File folder = new File("../testsystem/vPinball/VisualPinball/Tables");
//  private final static File folder = new File("C:\\vPinball\\VisualPinball\\Tables");
//  private final static File folder = new File("C:\\Visual Pinball\\tables");

  @Test
  public void testScan() throws IOException {
    if (folder.exists()) {
      StringBuilder bld = new StringBuilder();
      try (Stream<Path> walkStream = Files.walk(folder.toPath())) {
        walkStream
            .filter(p -> p.getFileName().toString().endsWith("vpx"))
            .forEach(p -> {
              doScan(bld, p);
            });
      }

      try (InputStream in = getClass().getResourceAsStream("scanresult.txt")) {
        String expected = StreamUtils.copyToString(in, Charset.defaultCharset());
        expected = StringUtils.remove(expected, '\r');
        assertEquals(expected, bld.toString());
      }
    }
  }

  @Test
  public void testScriptOverride(@org.junit.jupiter.api.io.TempDir File tempDir) throws IOException {
    File table = new File(folder, "Baby Pacman (Bally 1982).vpx");
    if (!table.isFile()) {
      try (Stream<Path> walk = Files.walk(folder.toPath())) {
        table = walk.map(Path::toFile).filter(f -> f.getName().endsWith(".vpx")).findFirst().orElseThrow();
      }
    }
    File override = new File(tempDir, "table.vbs");
    Files.writeString(override.toPath(), "Const cGameName = \"override_rom\"\r\nPlayMusic \"override.mp3\"\r\n");

    ScanResult result = VPXFileScanner.scan(table, scripts, override);
    assertEquals("override_rom", result.getRom());
    assertEquals(List.of("override.mp3"), List.copyOf(result.getAssets()));

    // without the file, the script of the table is scanned
    String rom = VPXFileScanner.scan(table, scripts).getRom();
    assertEquals(rom, VPXFileScanner.scan(table, scripts, new File(tempDir, "missing.vbs")).getRom());
  }

  @Test
  public void testExternal() {
    File file = new File("C:/temp/Dark Crystal Pup.vpx");
    File scriptsFolder = new File("C:\\vPinball\\VisualPinball\\Scripts");

    if (file.exists() && scriptsFolder.exists()) {
      ScanResult scan = VPXFileScanner.scan(file, scriptsFolder);
      assertNotNull(scan);
      System.out.println(scan.getAssets());
    }
  }

  private void doScan(StringBuilder bld, Path p) {
    try {
      ScanResult scan = new ScanResult();

      String script = VPXUtil.readScript(p.toFile());
      VPXFileScanner.scanLines(p.toFile(), scripts, scan, script);

      // now log ScanResult
      bld.append(p.getFileName().toFile() + "\n");
      logScan(bld, p, "Rom", scan.getRom());
      logScan(bld, p, "TableName", scan.getTableName());
      logScan(bld, p, "pGameName", scan.getPupPackName());
      String vrroom = scan.isVrRoomSupport() + " / " + scan.isVrRoomDisabled();
      logScan(bld, p, "vrroom", vrroom);
      if (scan.getDMDType() != null) {
        logScan(bld, p, "dmdtype", scan.getDMDType() + ", " + scan.getDMDGameName() + ", " + scan.getDMDProjectFolder());
      }
      bld.append("\n");
    }
    catch (Exception e) {
      fail("Failed to read " + p.toFile().getName());
    }
  }

  private void logScan(StringBuilder bld, Path p, String name, String newWay) {
    bld.append(/*"For " + p.toString() + ", " +*/ name + " = " + newWay).append("\n");
  }

  @Test
  public void testSingleScan() {
//    File f = new File("C:\\vPinball\\VisualPinball\\Tables\\MF DOOM (GOILL773 2024) v1.1.vpx");
    File f = new File(folder, "Twister (1996).vpx");
    //File f = new File(folder,"Austin Powers (Stern 2001).vpx");
    //File f = new File(folder,"Batman (Data East 1991).vpx");

    if (f.exists()) {
      ScanResult scan = VPXFileScanner.scan(f, scripts);
//      assertTrue(scan.isFoundControllerStop());
      assertNotNull(scan.getRom());
//      assertTrue(scan.isFoundTableExit());

      StringBuilder bld = new StringBuilder();
      doScan(bld, f.toPath());
      System.out.println(bld.toString());
    }
  }

  @Test
  public void testScriptScan() throws IOException {
    File f = File.createTempFile("test", ".vpx");
    String script = "'********************\n" +
        "' Standard definitions\n" +
        "'********************\n" +
        "\n" +
        "Const cGameName = \"avs_170c\" 'Colour Rom\n" +
        "'Const cGameName = \"avs_170\"\n" +
        "\n" +
        "Const UseSolenoids = 1\n" +
        "Const UseLamps = 1\n" +
        "Const UseSync = 1\n" +
        "Const HandleMech = 0";

    ScanResult result = new ScanResult();
    VPXFileScanner.scanLines(f, scripts, result, script);
    FileOutputStream fileOutputStream = new FileOutputStream(f);
    IOUtils.write(script.getBytes(), fileOutputStream);
    fileOutputStream.close();

    assertNotNull(result.getRom());
    assertEquals("avs_170c", result.getRom());
    f.delete();
  }

  /**
   * Black Hole (Gottlieb 1981) selects its ROM with single line If statements,
   * only the one matching the RomSet option must be taken.
   */
  @Test
  public void testSingleLineIfRomSelector() throws IOException {
    for (int romSet : new int[]{1, 2, 5, 6}) {
      String script = """
          RomSet = %d
          If RomSet = 1 then cGameName="blckhole":DisplayTimer6.Enabled = true  End If
          If RomSet = 2 then cGameName="blkhole2":DisplayTimer6.Enabled = true  End If
          If RomSet = 5 then cGameName="blkhole7":DisplayTimer7.Enabled = true End If
          If RomSet = 6 then cGameName="blkhol7s":DisplayTimer7.Enabled = true End If
          Sub Table1_Init
            With Controller
              .GameName = cGameName
            End With
          End Sub
          """.formatted(romSet);
      String expected = switch (romSet) {
        case 1 -> "blckhole";
        case 2 -> "blkhole2";
        case 5 -> "blkhole7";
        default -> "blkhol7s";
      };

      ScanResult result = new ScanResult();
      VPXFileScanner.scanLines(new File("test.vpx"), scripts, result, script);
      assertEquals(expected, result.getRom(), "RomSet " + romSet);
      assertEquals(expected, result.getGameName(), "RomSet " + romSet);
    }
  }

  @Test
  public void testFindRomCandidates() {
    String script = """
        Const UseVPMDMD = True
        Select Case RomSet
          Case 0: cGameName = "tz_94ch"
          Case 1: cGameName = "tz_94h"
        End Select
        If RomSet = 2 Then cGameName="TZ_92" : DisplayTimer.Enabled = True
        'cGameName = "tz_l4"
        Controller.GameName = "tz_94ch"
        pGameName = "tzpup"
        B2SGameName = "nope"
        .GameName = cGameName
        """;
    assertEquals(List.of("tz_94ch", "tz_94h", "TZ_92"), VPXFileScanner.findRomCandidates(script));
    assertTrue(VPXFileScanner.findRomCandidates(null).isEmpty());
  }

  @Test
  public void testFindStringLiterals() {
    String script = """
        Const HSFile = "AFM_settings.txt" ' "commented.txt"
        x = "say ""hi""\" : y = ""
        LoadValue "AFM_settings.txt", "x"
        """;
    assertEquals(List.of("AFM_settings.txt", "say \"hi\"", "x"), VPXFileScanner.findStringLiterals(script));
  }

  @Test
  public void testContainsCode() {
    assertTrue(VPXFileScanner.containsCode("Set Controller = CreateObject(\"VPinSPA.Controller\")", "vpinspa.controller"));
    assertFalse(VPXFileScanner.containsCode("'Set Controller = CreateObject(\"VPinSPA.Controller\")", "VPinSPA.Controller"));
    assertFalse(VPXFileScanner.containsCode(null, "VPinSPA.Controller"));

    ScanResult result = new ScanResult();
    VPXFileScanner.scanLines(new File("Table.vpx"), new File("scripts"), result, "'CreateObject(\"VPinSPA.Controller\")");
    assertFalse(result.isVpinSpa());
    VPXFileScanner.scanLines(new File("Table.vpx"), new File("scripts"), result, "Set Controller = CreateObject(\"VPinSPA.Controller\")");
    assertTrue(result.isVpinSpa());
  }

  @Test
  public void testNvOffsetIgnoresComments() {
    ScanResult result = new ScanResult();
    VPXFileScanner.scanLines(new File("Table.vpx"), new File("scripts"), result, "With Controller\r\n    ' NVOffset (2)\r\n'NVOffset (3)\r\nEnd With");
    assertEquals(0, result.getNvOffset());
    VPXFileScanner.scanLines(new File("Table.vpx"), new File("scripts"), result, "    NVOffset (2) ' comment");
    assertEquals(2, result.getNvOffset());
  }

  @Test
  public void testScriptsKeepsAllIncludes() {
    String script = """
        ExecuteGlobal GetTextFile("controller.vbs")
        ExecuteGlobal GetTextFile("sys80.vbs")
        ExecuteGlobal GetTextFile("myhelpers.vbs")
        ExecuteGlobal GetTextFile("Controller.vbs")
        """;
    ScanResult result = new ScanResult();
    VPXFileScanner.scanLines(new File("test.vpx"), new File("does-not-exist"), result, script);
    assertEquals(List.of("controller.vbs", "sys80.vbs", "myhelpers.vbs"), result.getScripts());
  }

  @Test
  public void testMusicIgnoresLogOutput() throws IOException {
    String script = """
        debug.print "Setting BG Music:" & TmpStr & ".mp3"
        Debug.Print "now playing " & song & ".mp3"
        Debug.Print "start: intro" : PlayMusic "intro.mp3"
        MsgBox "Missing file: " & song & ".mp3"
        PlayMusic "m_end.mp3"
        """;

    ScanResult result = new ScanResult();
    VPXFileScanner.scanLines(new File("test.vpx"), scripts, result, script);
    assertEquals(List.of("intro.mp3", "m_end.mp3"), result.getAssets());
  }

  @Test
  public void testIsValidDMDProjectFolder() {
    assertTrue(VPXFileScanner.isValidDMDProjectFolder("MyTable.FlexDMD"));
    assertTrue(VPXFileScanner.isValidDMDProjectFolder("DMDs\\MyTable"));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder(null));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder(""));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder("."));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder(".\\"));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder(".."));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder("..\\Other"));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder("C:\\vPinball"));
    assertFalse(VPXFileScanner.isValidDMDProjectFolder("/tmp"));
  }
}
