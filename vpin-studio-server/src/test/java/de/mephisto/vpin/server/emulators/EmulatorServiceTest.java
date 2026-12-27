package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.server.AbstractVPinServerTest;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.File;
import java.nio.file.Files;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
public class EmulatorServiceTest extends AbstractVPinServerTest {

  @Autowired
  private EmulatorService emulatorService;

  @BeforeAll
  public void setup() {
    setupSystem();
  }

  @Test
  public void testGetGameEmulators() {
    Collection<GameEmulator> emulators = emulatorService.getGameEmulators();
    assertNotNull(emulators);
    assertFalse(emulators.isEmpty());
  }

  @Test
  public void testGetGameEmulator() {
    GameEmulator emulator = emulatorService.getGameEmulator(1);
    assertNotNull(emulator);
    assertNotNull(emulator.getName());
    assertNotNull(emulator.getGamesDirectory());
  }

  @Test
  public void testGetValidGameEmulators() {
    List<GameEmulator> valid = emulatorService.getValidGameEmulators();
    assertNotNull(valid);
    assertFalse(valid.isEmpty());
  }

  @Test
  public void testGetValidatedGameEmulators() {
    List<GameEmulator> validated = emulatorService.getValidatedGameEmulators();
    assertNotNull(validated);
  }

  @Test
  public void testGetVpxGameEmulators() {
    List<GameEmulator> vpx = emulatorService.getVpxGameEmulators();
    assertNotNull(vpx);
  }

  @Test
  public void testGetBackglassGameEmulators() {
    List<GameEmulator> backglass = emulatorService.getBackglassGameEmulators();
    assertNotNull(backglass);
  }

  @Test
  public void testGetAltExeNamesOfUnknownEmulator() {
    assertEquals(List.of(), emulatorService.getAltExeNames(987654));
  }

  @Test
  public void testGetAltExeNames() {
    List<String> altExeNames = emulatorService.getAltExeNames(1);
    assertNotNull(altExeNames);
  }

  @Test
  public void testClearCache() {
    boolean result = emulatorService.clearCache();
    assertTrue(result);
  }

  @Test
  public void testCreateVpxEmulator(@TempDir File root) throws Exception {
    GameEmulator source = emulatorService.getVpxGameEmulators().getFirst();
    File exe = new File(root, "VisualPinball109/VPinballX_GL64.exe");
    assertTrue(exe.getParentFile().mkdirs());
    Files.writeString(exe.toPath(), "");

    GameEmulator created = emulatorService.createVpxEmulator("10.9", exe, source.getInstallationFolder());
    try {
      assertTrue(created.getId() > 0);
      assertNotEquals(source.getId(), created.getId());
      assertSame(created, emulatorService.getGameEmulator(created.getId()));
      assertTrue(created.isVpxEmulator());
      assertEquals("Visual Pinball X 10.9", created.getName());
      assertEquals(exe.getParentFile(), created.getInstallationFolder());
      assertEquals(new File(exe.getParentFile(), "Tables"), created.getGamesFolder());
      assertTrue(created.getGamesFolder().isDirectory());
      assertEquals(source.getMediaDirectory(), created.getMediaDirectory());
      assertEquals("VPinballX_GL64.exe", created.getExeName());
      assertTrue(created.getLaunchScript().getScript().contains("SET VPXEXE=VPinballX_GL64.exe"));

      // the names are unique
      File other = new File(root, "VisualPinball109_2/VPinballX_GL64.exe");
      assertTrue(other.getParentFile().mkdirs());
      GameEmulator second = emulatorService.createVpxEmulator("10.9", other, source.getInstallationFolder());
      assertEquals("Visual Pinball X 10.9 (2)", second.getName());
      frontendService.getFrontendConnector().deleteEmulator(second.getId());
    }
    finally {
      frontendService.getFrontendConnector().deleteEmulator(created.getId());
      emulatorService.reloadEmulators();
    }
  }
}
