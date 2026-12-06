package de.mephisto.vpin.server.highscores.parsing.vpreg;

import de.mephisto.vpin.server.highscores.parsing.ScoreParsingSummary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class VPRegIniTest {

  private static final String INI = """
      [OtherTable]
      HighScore = 42
      ; a comment
      [AFM]
      HSName0 = ABC
      HSPoints0 = 1500000
      HSName1 = DEF
      HSPoints1 = 900000
      ThisValueNameIsLongerThanThirtyOneCharacters = keep me
      """;

  @Test
  public void readHighscores(@TempDir File dir) throws Exception {
    File ini = write(dir, INI);
    VPRegFile reg = new VPRegFile(ini, "afm", null);
    assertTrue(reg.isIni());
    assertTrue(reg.isValid());
    ScoreParsingSummary summary = reg.getScoreParsingSummary();
    assertEquals(2, summary.getScores().size());
    assertEquals("ABC", summary.getScores().get(0).getInitials());
    assertEquals(1500000, summary.getScores().get(0).getScore());
    assertEquals(List.of("OtherTable", "AFM"), reg.getEntries());
  }

  @Test
  public void tableNameFallback(@TempDir File dir) throws Exception {
    File ini = write(dir, INI);
    assertFalse(new VPRegFile(ini, "unknown", null).isValid());
    assertTrue(new VPRegFile(ini, "unknown", "afm").isValid());
  }

  @Test
  public void resetKeepsOtherValues(@TempDir File dir) throws Exception {
    File ini = write(dir, INI);
    VPRegFile reg = new VPRegFile(ini, "AFM", null);
    assertTrue(reg.resetHighscores(100));

    VPRegIni read = VPRegIni.read(ini);
    Map<String, String> afm = read.getSection("afm");
    assertNotNull(afm);
    assertEquals("100", afm.get("HSPoints0"));
    assertEquals("keep me", afm.get("ThisValueNameIsLongerThanThirtyOneCharacters"));
    assertEquals("42", read.getSection("OtherTable").get("HighScore"));
    assertTrue(Files.readString(ini.toPath()).contains("HSPoints0 = 100"));
  }

  @Test
  public void backupAndRestore(@TempDir File dir) throws Exception {
    File ini = write(dir, INI);
    String json = new VPRegFile(ini, "AFM", null).toJson();
    assertNotNull(json);

    File restored = new File(dir, "restored/user/VPReg.ini");
    new VPRegFile(restored, "AFM", null).restore(json);
    VPRegFile reg = new VPRegFile(restored, "AFM", null);
    assertTrue(reg.isValid());
    assertEquals(1500000, reg.getScoreParsingSummary().getScores().get(0).getScore());
  }

  @Test
  public void deleteEntry(@TempDir File dir) throws Exception {
    File ini = write(dir, INI);
    new VPRegFile(ini, "AFM", null).deleteEntry("AFM");
    VPRegIni read = VPRegIni.read(ini);
    assertNull(read.getSection("AFM"));
    assertNotNull(read.getSection("OtherTable"));
  }

  private static File write(File dir, String content) throws Exception {
    File ini = new File(dir, "user/" + VPRegIni.FILE_NAME);
    ini.getParentFile().mkdirs();
    Files.writeString(ini.toPath(), content.replace("\n", "\r\n"), StandardCharsets.UTF_8);
    return ini;
  }
}
