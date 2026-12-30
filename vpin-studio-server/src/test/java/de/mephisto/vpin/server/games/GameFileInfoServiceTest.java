package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.games.GameFileType;
import de.mephisto.vpin.restclient.system.FileInfo;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class GameFileInfoServiceTest {

  @TempDir
  File tables;

  @Test
  public void testFileFallbackIsClosestExistingFolder() {
    // VPX 10.8.1 table folder without a pinmame/nvram folder yet
    File tableFolder = new File(tables, "Twister");
    assertTrue(new File(tableFolder, "pinmame").mkdirs());
    File nvram = new File(tableFolder, "pinmame/nvram/twst_405.nv");

    FileInfo info = GameFileInfoService.file(nvram, nvram.getParentFile());
    assertNotNull(info);
    assertTrue(info.isFile());
    assertEquals(nvram, info.getFile());
    assertEquals(new File(tableFolder, "pinmame"), info.getFallback());
  }

  @Test
  public void testMissingFolderIsReplacedByFallback() {
    File tableFolder = new File(tables, "Twister");
    assertTrue(tableFolder.mkdirs());

    FileInfo info = GameFileInfoService.folder(new File(tableFolder, "altsound/twst_405"), tableFolder);
    assertNotNull(info);
    assertFalse(info.isFile());
    assertEquals(tableFolder, info.getFile());
  }

  @Test
  public void testExistingFolderIsKept() {
    File altsound = new File(tables, "Twister/altsound/twst_405");
    assertTrue(altsound.mkdirs());

    FileInfo info = GameFileInfoService.folder(altsound, new File(tables, "Twister"));
    assertNotNull(info);
    assertEquals(altsound, info.getFile());
  }

  @Test
  public void testMissingFolderWithoutFallbackUsesClosestParent() {
    FileInfo info = GameFileInfoService.folder(new File(tables, "Twister/altsound"), null);
    assertNotNull(info);
    assertEquals(tables, info.getFile());
    assertNull(GameFileInfoService.folder(null, null));
  }

  @Test
  public void testRomFileOrRomFolder() throws Exception {
    File roms = new File(tables, "roms");
    assertTrue(roms.mkdirs());
    File rom = new File(roms, "afm_113b.zip");

    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(mock(GameEmulator.class));
    FolderLookupService folderLookupService = mock(FolderLookupService.class);
    when(folderLookupService.getRomFolder(game)).thenReturn(roms);
    when(folderLookupService.getRomFile(game)).thenReturn(rom);
    GameFileInfoService service = new GameFileInfoService();
    ReflectionTestUtils.setField(service, "folderLookupService", folderLookupService);

    // the ROM is missing: its folder is opened
    FileInfo info = service.getFileInfo(game, GameFileType.ROM);
    assertNotNull(info);
    assertFalse(info.isFile());
    assertEquals(roms, info.getFile());

    assertTrue(rom.createNewFile());
    info = service.getFileInfo(game, GameFileType.ROM);
    assertNotNull(info);
    assertTrue(info.isFile());
    assertEquals(rom, info.getFile());
  }
}
