package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class VPinMameRomAliasServiceTest {

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private FolderLookupService folderLookupService;

  @InjectMocks
  private VPinMameRomAliasService service;

  private GameEmulator emulator;

  @BeforeEach
  void setUp() {
    emulator = new GameEmulator();
    emulator.setId(1);
    emulator.setName("VPX");
    // FuturePinball type is non-VPX — avoids file I/O in clearCache
    emulator.setType(EmulatorType.FuturePinball);
  }

  // ---- getRomForAlias (in-memory cache) ----

  @Test
  void getRomForAlias_returnsNull_whenRomAliasIsNull() {
    String result = service.getRomForAlias(emulator, null);
    assertNull(result);
  }

  @Test
  void getRomForAlias_returnsNull_whenCacheIsEmpty() {
    String result = service.getRomForAlias(emulator, "somealias");
    assertNull(result);
  }

  // ---- alias file of the PinMAME plugin ----

  @Test
  void getPluginAliasFile_prefersTheTableFolderWithRoms(@TempDir Path tempDir) throws Exception {
    File pluginFolder = Files.createDirectories(tempDir.resolve("VPinMAME")).toFile();
    File tableFolder = Files.createDirectories(tempDir.resolve("table")).toFile();
    FolderLookupService folderLookupService = mock(FolderLookupService.class);
    java.lang.reflect.Field field = VPinMameRomAliasService.class.getDeclaredField("folderLookupService");
    field.setAccessible(true);
    field.set(service, folderLookupService);
    when(folderLookupService.getPinMamePluginFolder(emulator)).thenReturn(pluginFolder);
    Game game = mock(Game.class);
    when(game.getGameFolder()).thenReturn(tableFolder);
    when(game.getEmulator()).thenReturn(emulator);

    assertEquals(new File(pluginFolder, "alias.txt"), service.getPluginAliasFile(game));

    Files.createDirectories(tableFolder.toPath().resolve("pinmame/roms"));
    assertEquals(new File(tableFolder, "pinmame/alias.txt"), service.getPluginAliasFile(game));
  }

  @Test
  void writePluginAliasFile_invalidatesOldAndNewNames(@TempDir Path tempDir) throws IOException {
    GameCachingService gameCachingService = mock(GameCachingService.class);
    service.setGameCachingService(gameCachingService);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    File aliasFile = Files.writeString(tempDir.resolve("alias.txt"), "old,rom1\r\n").toFile();

    service.writePluginAliasFile(aliasFile, "# comment\nnew,rom2\n");

    assertEquals("# comment\r\nnew,rom2\r\n", Files.readString(aliasFile.toPath()));
    for (String name : List.of("old", "rom1", "new", "rom2")) {
      verify(gameCachingService).invalidateByRom(1, name);
    }
  }

  // ---- getVPMAliasFile ----

  @Test
  void getVPMAliasFile_pointsToMameFolder(@TempDir Path tempDir) {
    emulator.setMameDirectory(tempDir.toString());

    File aliasFile = service.getVPMAliasFile(emulator);

    assertEquals(tempDir.toFile(), aliasFile.getParentFile());
    assertTrue(aliasFile.getName().endsWith(".txt") || aliasFile.getName().contains("alias"));
  }

  // ---- saveAliasFile (Map form) / loadAliasFile ----

  @Test
  void saveAndLoad_roundTripAliasMappings(@TempDir Path tempDir) throws IOException {
    emulator.setMameDirectory(tempDir.toString());
    // The VPMAliasFile is inside getMameFolder() — set it up
    File mameFolder = tempDir.toFile();
    emulator.setMameDirectory(mameFolder.getAbsolutePath());

    java.util.Map<String, String> mapping = new java.util.LinkedHashMap<>();
    mapping.put("mm_10", "mm_10r");
    mapping.put("godzilla", "gdz_100");

    service.saveAliasFile(emulator, mapping);

    File aliasFile = service.getVPMAliasFile(emulator);
    assertTrue(aliasFile.exists(), "alias file should have been created");

    String content = new String(Files.readAllBytes(aliasFile.toPath()), StandardCharsets.ISO_8859_1);
    assertTrue(content.contains("mm_10") && content.contains("mm_10r"),
        "Expected mm_10 alias in file content");
    assertTrue(content.contains("godzilla") && content.contains("gdz_100"),
        "Expected godzilla alias in file content");
  }

  @Test
  void loadAliasFile_returnsEmptyMonitoredTextFile_whenFileDoesNotExist(@TempDir Path tempDir) {
    emulator.setMameDirectory(tempDir.toString());
    // alias file does not exist yet

    var monitoredFile = service.loadAliasFile(emulator);

    assertNotNull(monitoredFile);
    assertEquals("", monitoredFile.getContent()); // no file → empty content, the editor creates it on save
  }

  // ---- clearCache (with emulator list) ----

  @Test
  void clearCache_returnsTrueForEmptyList() {
    boolean result = service.clearCache(Collections.emptyList());
    assertTrue(result);
  }

  @Test
  void clearCache_returnsTrueForNonVpxEmulator(@TempDir Path tempDir) {
    emulator.setMameDirectory(tempDir.toString());
    // isVpxEmulator() returns false when type is not VisualPinball — default GameEmulator
    boolean result = service.clearCache(List.of(emulator));
    assertTrue(result);
  }

  // ---- writeAlias — blank args are no-ops ----

  @Test
  void writeAlias_doesNothing_whenRomIsBlank(@TempDir Path tempDir) {
    emulator.setMameDirectory(tempDir.toString());
    // Should not throw and should not create a file
    service.writeAlias(emulator, "", "alias");
    assertFalse(service.getVPMAliasFile(emulator).exists());
  }

  @Test
  void writeAlias_doesNothing_whenAliasIsBlank(@TempDir Path tempDir) {
    emulator.setMameDirectory(tempDir.toString());
    service.writeAlias(emulator, "rom", "");
    assertFalse(service.getVPMAliasFile(emulator).exists());
  }

  // ---- deleteAlias ----

  @Test
  void deleteAlias_onlyRemovesTheExactAlias(@TempDir Path tempDir) throws IOException {
    File mameFolder = Files.createDirectory(tempDir.resolve("VPinMAME")).toFile();
    File tableFolder = Files.createDirectories(tempDir.resolve("table/pinmame")).getParent().toFile();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameFolder()).thenReturn(mameFolder);
    when(folderLookupService.getPinMamePluginFolder(emulator)).thenReturn(mameFolder);
    String text = "# afm\r\nafm,afm_113b\r\nafmx,afm\r\nfoo,AFM,bar,rom\r\n";
    Files.writeString(mameFolder.toPath().resolve("VPMAlias.txt"), text);
    Files.writeString(mameFolder.toPath().resolve("alias.txt"), text);
    Files.writeString(tableFolder.toPath().resolve("pinmame/alias.txt"), "afm,afm_113b\r\nx,y\r\n");

    assertTrue(service.deleteAlias(emulator, tableFolder, "afm"));

    String expected = "# afm\r\nafmx,afm\r\nfoo,bar,rom\r\n";
    assertEquals(expected, Files.readString(mameFolder.toPath().resolve("VPMAlias.txt")));
    assertEquals(expected, Files.readString(mameFolder.toPath().resolve("alias.txt")));
    assertEquals("x,y\r\n", Files.readString(tableFolder.toPath().resolve("pinmame/alias.txt")));
  }

  @Test
  void deleteAlias_returnsTrueWhenAliasIsBlank(@TempDir Path tempDir) {
    emulator.setMameDirectory(tempDir.toString());
    boolean result = service.deleteAlias(emulator, "");
    assertTrue(result);
  }

  @Test
  void deleteAlias_returnsTrueWhenAliasFileDoesNotExist(@TempDir Path tempDir) {
    emulator.setMameDirectory(tempDir.toString());
    boolean result = service.deleteAlias(emulator, "nonexistent_alias");
    assertTrue(result);
  }

  // ---------------------------------------------------------------- pinmame/alias.txt of the table folder (VPX 10.9)

  @Test
  void writeTableAliasAddsAndReplacesLines(@TempDir Path tableFolder) throws IOException {
    VPinMameRomAliasService.writeTableAlias(tableFolder.toFile(), "afm_113b", "afm_113b_me");
    VPinMameRomAliasService.writeTableAlias(tableFolder.toFile(), "tz_94h", "tz_mod");
    VPinMameRomAliasService.writeTableAlias(tableFolder.toFile(), "afm_113", "afm_113b_me");

    String content = Files.readString(tableFolder.resolve("pinmame/alias.txt"));
    assertEquals("afm_113b_me,afm_113\r\ntz_mod,tz_94h\r\n", content);
    assertEquals("tz_94h", VPinMameRomAliasService.getTableAliasMapping(tableFolder.toFile()).get("tz_mod"));
  }

  @Test
  void tableAliasWinsOverVpmAlias(@TempDir Path tableFolder) throws IOException {
    Files.createDirectories(tableFolder.resolve("pinmame"));
    Files.writeString(tableFolder.resolve("pinmame/alias.txt"), "# comment\nmyalias, realrom\n");

    assertEquals("realrom", service.getRomForAlias(emulator, tableFolder.toFile(), "myalias"));
    assertNull(service.getRomForAlias(emulator, tableFolder.toFile(), "other"));
    assertNull(service.getRomForAlias(emulator, null, "myalias"));
  }

  @Test
  void writeTableAliasIgnoresEmptyValues(@TempDir Path tableFolder) throws IOException {
    VPinMameRomAliasService.writeTableAlias(tableFolder.toFile(), null, "alias");
    VPinMameRomAliasService.writeTableAlias(tableFolder.toFile(), "rom", "");
    assertFalse(Files.exists(tableFolder.resolve("pinmame/alias.txt")));
  }
}
