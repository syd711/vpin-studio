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

  private static String player(String message) {
    return "2026-12-25 18:16:02.083 INFO  [Main] [Player::Player@311] " + message + "\n";
  }

  @Test
  void closedPlayer_editorPlaysTheTableAgain() throws IOException {
    VpxTableLog log = new VpxTableLog(new File(folder, "vpinball.log"));
    append(START + load("A.vpx") + player("Creating main window"));
    assertEquals("A.vpx", log.readTable());
    append(player("Closing player...") + player("Player closed."));
    assertNull(log.readTable());
    append(player("Creating main window"));
    assertEquals("A.vpx", log.readTable());
  }

  @Test
  void frontendWithNewPlayers() throws IOException {
    VpxTableLog log = new VpxTableLog(new File(folder, "vpinball.log"));
    append(START + player("Creating main window"));
    assertNull(log.readTable());
    append(load("A.vpx"));
    assertNull(log.readTable(), "the player of the frontend is still open");
    append(player("Player closed.") + player("Creating main window"));
    assertEquals("A.vpx", log.readTable());
    append(player("Player closed.") + player("Creating main window"));
    assertNull(log.readTable(), "returned to the frontend");
    append(load("A.vpx") + player("Player closed.") + player("Creating main window"));
    assertEquals("A.vpx", log.readTable());
  }

  @Test
  void frontendWithInPlaceTransitions() throws IOException {
    VpxTableLog log = new VpxTableLog(new File(folder, "vpinball.log"));
    append(START + player("Creating main window") + load("A.vpx") + player("Table switch converted to in-place transition"));
    assertEquals("A.vpx", log.readTable());
    append(player("Table switch converted to in-place transition"));
    assertNull(log.readTable());
    append(load("B.vpx") + player("Table switch converted to in-place transition"));
    assertEquals("B.vpx", log.readTable());
  }

  /** VPX 10.9 build 7546 keeps its windows and logs another text on the start of a player */
  @Test
  void frontendWithReusedWindows() throws IOException {
    VpxTableLog log = new VpxTableLog(new File(folder, "vpinball.log"));
    append(START + player("Setting up main window"));
    assertNull(log.readTable());
    assertTrue(log.isFrontendShown());
    append(load("A.vpx"));
    assertNull(log.readTable(), "the player of the frontend is still open");
    append(player("Table switch converted to in-place transition"));
    assertEquals("A.vpx", log.readTable());
    assertFalse(log.isFrontendShown());
    append(player("Table switch converted to in-place transition"));
    assertNull(log.readTable(), "returned to the frontend");
    assertTrue(log.isFrontendShown());
    append(load("B.vpx") + player("Player closed.") + player("Setting up main window"));
    assertEquals("B.vpx", log.readTable());
    append(player("Player closed.") + player("Setting up main window"));
    assertNull(log.readTable(), "returned to the frontend with a new player");
    assertTrue(log.isFrontendShown());
  }

  @Test
  void closedPlayerWithReusedWindows_editorPlaysTheTableAgain() throws IOException {
    VpxTableLog log = new VpxTableLog(new File(folder, "vpinball.log"));
    append(START + load("A.vpx") + player("Setting up main window"));
    assertEquals("A.vpx", log.readTable());
    append(player("Player closed."));
    assertNull(log.readTable());
    append(player("Setting up main window"));
    assertEquals("A.vpx", log.readTable());
  }
}
