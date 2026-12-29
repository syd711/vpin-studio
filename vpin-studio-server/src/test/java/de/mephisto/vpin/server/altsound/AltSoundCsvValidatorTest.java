package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.validation.AltSoundRowIssue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class AltSoundCsvValidatorTest {
  private static final String G_SOUND = "ID,TYPE,GAIN,,FNAME\n";
  private static final String ALT_SOUND = "ID,CHANNEL,DUCK,GAIN,LOOP,STOP,NAME,FNAME\n";

  @TempDir
  private Path folder;

  private AltSoundCsvValidator.Result validate(String name, String content) throws IOException {
    return AltSoundCsvValidator.validate(write(name, content));
  }

  private File write(String name, String content) throws IOException {
    return Files.writeString(folder.resolve(name), content).toFile();
  }

  @Test
  void gSound_unknownType() throws IOException {
    // the lines of a real package that crashed VPX 10.9, "drain" is read as the ID 0xd
    AltSoundCsvValidator.Result result = validate("g-sound.csv", G_SOUND
        + "# comment\n"
        + "0x0002,music,50.0,1,a.ogg\n"
        + "drain,OGG_Convertis,50.0,1,drain_bonus.cm.ogg\r\n"
        + "quick,music,50.0,1,quick.ogg\n");
    assertNotNull(result);
    assertEquals(AltSoundRowIssue.UNKNOWN_TYPE, result.issue());
    assertEquals("g-sound.csv", result.fileName());
    assertEquals(4, result.line());
    assertEquals("drain,OGG_Convertis,50.0,1,drain_bonus.cm.ogg", result.content());
    assertEquals(2, result.count());
  }

  @ParameterizedTest
  @ValueSource(strings = {"quick,music,50,1,a.ogg", "0x1,music,,1,a.ogg", "0x1,music,50,x,a.ogg", "0x1,music,50,1,", "0x1,music,50,1", "0x1"})
  void gSound_rowsIgnored(String line) throws IOException {
    AltSoundCsvValidator.Result result = validate("g-sound.csv", G_SOUND + line);
    assertNotNull(result);
    assertEquals(AltSoundRowIssue.ROWS_IGNORED, result.issue());
  }

  @ParameterizedTest
  @ValueSource(strings = {"0x1,MUSIC,50.5,1,a.ogg", "\"0x1\", sfx ,50,,\"a.ogg\"", "12ab,solo,.5,0,a.ogg,extra", "#x,y", "  "})
  void gSound_valid(String line) throws IOException {
    assertNull(validate("g-sound.csv", G_SOUND + line));
  }

  @ParameterizedTest
  @ValueSource(strings = {"x,0,100,85,100,0,name,a.ogg", "0x1,x,100,85,100,0,name,a.ogg", "0x1,0,,85,100,0,name,a.ogg", "0x1,0,100,85,,0,name,a.ogg", "0x1,0,100,85,100,0"})
  void altSound_packIgnored(String line) throws IOException {
    AltSoundCsvValidator.Result result = validate("altsound.csv", ALT_SOUND + line);
    assertNotNull(result);
    assertEquals(AltSoundRowIssue.PACK_IGNORED, result.issue());
  }

  @ParameterizedTest
  @ValueSource(strings = {"0x0002,0,100,85,100,0,\"name\",\"a.ogg\",1,,,0,", "0x1,,-1,85.5,0,1,name,", "0x1,,0,85,0,1,,a.ogg"})
  void altSound_valid(String line) throws IOException {
    assertNull(validate("altsound.csv", ALT_SOUND + line));
  }

  @Test
  void csvFile_dependsOnFormat() throws IOException {
    File dir = folder.toFile();
    assertNull(AltSoundCsvValidator.getCsvFile(dir));
    File altSound = write("altsound.csv", ALT_SOUND);
    assertEquals(altSound, AltSoundCsvValidator.getCsvFile(dir));
    File gSound = write("g-sound.csv", G_SOUND);
    assertEquals(gSound, AltSoundCsvValidator.getCsvFile(dir));
    write("altsound.ini", "; format = x\n[system]\n[format]\nformat = AltSound\n");
    assertEquals(altSound, AltSoundCsvValidator.getCsvFile(dir));
    write("altsound.ini", "[format]\nformat=G-Sound\n");
    assertEquals(gSound, AltSoundCsvValidator.getCsvFile(dir));
    write("altsound.ini", "[format]\nformat = legacy\n");
    assertNull(AltSoundCsvValidator.getCsvFile(dir));
  }
}
