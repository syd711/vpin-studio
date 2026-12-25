package de.mephisto.vpin.server.vpx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

import static org.junit.jupiter.api.Assertions.*;

class VpxTableLogTest {
  private static final String START = "2026-12-09 18:16:01.820 INFO  [2708] [VPApp::InitInstance@630] Starting VPX - v10.8.0 Final\n";

  @TempDir
  File folder;

  private static String load(String path) {
    return "2026-12-09 18:16:02.083 INFO  [2708] [PinTable::LoadGameFromFilename@3496] LoadGameFromFilename " + path + "\r\n"
        + "2026-12-09 18:16:02.293 INFO  [2708] [PinTable::LoadGameFromFilename@3620] LoadData loaded\n";
  }

  private File append(String text) throws IOException {
    File file = new File(folder, "vpinball.log");
    Files.writeString(file.toPath(), text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    return file;
  }

  @Test
  void readsTheTablesOfTheCurrentSession() throws IOException {
    VpxTableLog log = new VpxTableLog(append(START + load("C:\\Tables\\Old.vpx")));
    assertNull(log.readTable(), "not written since the reset");

    append(START);
    assertNull(log.readTable(), "table of the last session");
    append(load("C:\\Tables\\Schüler – 1.vpx"));
    assertEquals("C:\\Tables\\Schüler – 1.vpx", log.readTable());
    assertEquals("C:\\Tables\\Schüler – 1.vpx", log.readTable());
    append(load("C:\\Tables\\Next.vpx"));
    assertEquals("C:\\Tables\\Next.vpx", log.readTable());

    log.reset();
    assertNull(log.readTable());
  }

  @Test
  void sessionStartedBeforeTheReset() throws IOException {
    // the window is shown after the table has been loaded
    VpxTableLog log = new VpxTableLog(append(START + load("A.vpx")));
    append("2026-12-09 18:16:08.990 INFO  [2708] [Player::Init@1745] Startup done\n");
    assertEquals("A.vpx", log.readTable());
  }

  @Test
  void incompleteLineIsReadWithTheNextCall() throws IOException {
    VpxTableLog log = new VpxTableLog(new File(folder, "vpinball.log"));
    append(START + "x] LoadGameFromFilename C:\\Tab");
    assertNull(log.readTable());
    append("les\\A.vpx\n");
    assertEquals("C:\\Tables\\A.vpx", log.readTable());
  }
}
