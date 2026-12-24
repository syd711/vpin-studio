package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.textedit.TextFileContent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.util.Map;
import java.util.Set;

import static de.mephisto.vpin.server.AbstractVPinServerTest.TABLE_NAMES;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;


public class VPXUtilTest {

  @Test
  public void testScript() {
    for (String tableName : TABLE_NAMES) {
      File table = new File("../testsystem/vPinball/VisualPinball/Tables/" + tableName);
      String script = VPXUtil.readScript(table);
      assertNotNull(script);
    }
  }

  @Test
  public void testInfo() throws Exception {
    for (String tableName : TABLE_NAMES) {
      File table = new File("../testsystem/vPinball/VisualPinball/Tables/" + tableName);
      Map<String, Object> data = VPXUtil.readTableInfo(table);
      Set<Map.Entry<String, Object>> entries = data.entrySet();
      for (Map.Entry<String, Object> entry : entries) {
        System.out.println(entry.getKey() + " => " + entry.getValue());
      }

      assertNotNull(data);
    }
  }

  /**
   * VPX runs the .vbs next to a table, so it must neither be lost by reading nor by importing the table script.
   */
  @Test
  public void scriptOverride_isKept(@TempDir File dir) throws Exception {
    assumeTrue(OSUtil.isWindows() && new File("../resources/vpxtool.exe").exists());
    File table = new File(dir, "table.vpx");
    Files.copy(new File("../testsystem/vPinball/VisualPinball/Tables/" + TABLE_NAMES.get(0)).toPath(), table.toPath());
    File vbs = new File(dir, "table.vbs");

    String script = VPXUtil.exportVBSContent(table).text();
    assertTrue(script.toLowerCase().contains("sub table"), script.substring(0, Math.min(300, script.length())));
    assertFalse(vbs.exists());

    Files.writeString(vbs.toPath(), "' override");
    assertEquals(script, VPXUtil.exportVBSContent(table).text());
    assertTrue(VPXUtil.isScriptOverride(table, vbs));
    for (boolean keep : new boolean[]{true, false}) {
      VPXUtil.importVBS(table, script + "\r\n' " + keep, keep);
      assertEquals("' override", Files.readString(vbs.toPath()));
      assertTrue(VPXUtil.exportVBSContent(table).text().contains("' " + keep));
    }

    // a copy of the table script is updated or removed with it
    Files.delete(vbs.toPath());
    VPXUtil.importVBS(table, script + "\r\n' copy", true);
    assertTrue(vbs.exists());
    assertFalse(VPXUtil.isScriptOverride(table, vbs));
    VPXUtil.importVBS(table, script + "\r\n' copy2", true);
    assertTrue(Files.readString(vbs.toPath(), TextFileContent.WINDOWS_1252).contains("' copy2"));
    VPXUtil.importVBS(table, script, false);
    assertFalse(vbs.exists());
  }

//  @Test
//  public void testInfo2() throws Exception {
////    File table = new File("C:\\vPinball\\VisualPinball\\Tables\\Screen Size Calibration.vpx");
////    File table = new File("C:\\vPinball\\VisualPinball\\Tables\\The Addams FamilyV2.vpx");
//    File table = new File("C:\\vPinball\\VisualPinball\\Tables\\Blood Machines 2.0.vpx");
//    byte[] bytes = VPXUtil.readScreenshot(table);
//    File file = new File("C:\\temp\\out.png");
//    file.delete();
//    IOUtils.write(bytes, new FileOutputStream(file));
//    System.out.println("Written " + file.getName());
//    assertNotNull(bytes);
//  }
}
