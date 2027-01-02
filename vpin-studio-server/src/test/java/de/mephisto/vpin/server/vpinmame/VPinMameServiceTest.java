package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.dmd.DMDInfoZone;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class VPinMameServiceTest {

  @Mock
  private SystemService systemService;

  @Mock
  private FolderLookupService folderLookupService;

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private ComponentRepository componentRepository;

  @InjectMocks
  private VPinMameService service;

  // ---- resetPinSoundMode ----

  @Test
  void resetPinSoundMode_resetsTheFirstRomWithOptions() {
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + "alias")).thenReturn(Map.of());
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + "rom")).thenReturn(Map.of("sound_mode", 3));

    assertEquals("rom", service.resetPinSoundMode(null, "alias", "rom", "other"));
    verify(systemService).setUserIntValue(VPinMameService.MAME_REG_FOLDER_KEY + "rom", "sound_mode", 0);
  }

  @Test
  void resetPinSoundMode_keepsAltSound() {
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + "rom")).thenReturn(Map.of("sound_mode", 1));

    assertNull(service.resetPinSoundMode("rom"));
    verify(systemService, never()).setUserIntValue(any(), any(), anyInt());
  }

  // ---- clearCacheFor ----

  @Test
  void clearCacheFor_alwaysReturnsFalse() {
    assertFalse(service.clearCacheFor("myrom"));
  }

  @Test
  void clearCacheFor_handlesNull() {
    assertFalse(service.clearCacheFor(null));
  }

  // ---- isValidRom ----

  @Test
  void isValidRom_onlyAppliesToTheVerifiedFolder(@TempDir Path folder) throws IOException {
    Path shared = Files.createDirectories(folder.resolve("VPinMAME/roms")).resolve("afm.zip");
    Path own = Files.createDirectories(folder.resolve("table/pinmame/roms")).resolve("afm.zip");
    Files.createFile(shared);
    Files.createFile(own);
    Game game = new Game();
    game.setRom("afm");
    assertTrue(service.isValidRom(game));

    ReflectionTestUtils.setField(service, "romValidationCache", new HashMap<>(Map.of("afm", Set.of(folder.resolve("VPinMAME").toFile()))));
    when(folderLookupService.getRomFile(game)).thenReturn(shared.toFile(), own.toFile(), null);
    assertFalse(service.isValidRom(game));
    assertTrue(service.isValidRom(game));
    assertFalse(service.isValidRom(game));
  }

  // ---- getOptionsRaw ----

  @Test
  void getOptionsRaw_returnsNull_whenRomIsNull() {
    assertNull(service.getOptionsRaw(null));
  }

  @Test
  void getOptionsRaw_returnsNull_whenRomNotInRegistry() {
    when(systemService.getCurrentUserKeys(VPinMameService.MAME_REG_FOLDER_KEY))
        .thenReturn(Collections.emptyList());

    assertNull(service.getOptionsRaw("myrom"));
  }

  @Test
  void getOptionsRaw_returnsMap_whenRomExistsInRegistry() {
    String rom = "myrom";
    Map<String, Object> registryData = new HashMap<>();
    registryData.put("sound", 1);

    when(systemService.getCurrentUserKeys(VPinMameService.MAME_REG_FOLDER_KEY))
        .thenReturn(Arrays.asList(rom));
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + rom))
        .thenReturn(registryData);

    Map<String, Object> result = service.getOptionsRaw(rom);

    assertNotNull(result);
    assertEquals(1, result.get("sound"));
  }

  // ---- getOptions ----

  @Test
  void getOptions_returnsOptions_withDefaultsFromRegistry() {
    String rom = "testrom";
    Map<String, Object> values = new HashMap<>();
    values.put("sound", 1);
    values.put("cheat", 1);

    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + rom))
        .thenReturn(values);

    VPinMameOptions options = service.getOptions(rom);

    assertNotNull(options);
    assertEquals(rom, options.getRom());
    assertTrue(options.isUseSound());
    assertTrue(options.isSkipPinballStartupTest());
  }

  @Test
  void getOptions_usesDefaultKey_whenRomValuesEmpty() {
    String rom = "unknownrom";
    Map<String, Object> defaultValues = new HashMap<>();
    defaultValues.put("samples", 1);

    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + rom))
        .thenReturn(Collections.emptyMap());
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + VPinMameOptions.DEFAULT_KEY))
        .thenReturn(defaultValues);

    VPinMameOptions options = service.getOptions(rom);

    assertNotNull(options);
    assertFalse(options.isExistInRegistry());
    assertTrue(options.isUseSamples());
  }

  // ---- deleteOptions ----

  @Test
  void deleteOptions_callsDeleteUserKey() {
    String rom = "myrom";
    service.deleteOptions(rom);

    verify(systemService).deleteUserKey(VPinMameService.MAME_REG_FOLDER_KEY + rom);
  }

  // ---- getMameFolder ----

  @Test
  void getMameFolder_prefersConfiguredOverride(@TempDir Path tempDir) throws IOException {
    File overrideFolder = tempDir.resolve("MyVPinMAME").toFile();
    Files.createDirectories(overrideFolder.toPath());
    Component component = new Component();
    component.setTargetFolder(overrideFolder.getAbsolutePath());
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));

    File result = service.getMameFolder();

    assertEquals(overrideFolder, result);
    verifyNoInteractions(systemService, emulatorService);
  }

  @Test
  void getMameFolder_ignoresOverride_whenItDoesNotExist() {
    Component component = new Component();
    component.setTargetFolder("C:/does/not/exist");
    when(componentRepository.findByType(ComponentType.vpinmame)).thenReturn(Optional.of(component));
    when(systemService.resolveVpx64InstallFolder()).thenReturn(null);

    assertNull(service.getMameFolder());
  }

  @Test
  void getMameFolder_returnsNull_whenVpxFolderIsNull() {
    when(systemService.resolveVpx64InstallFolder()).thenReturn(null);

    assertNull(service.getMameFolder());
  }

  @Test
  void getMameFolder_returnsMameFolderUnderVpxInstall() {
    // use java.io.tmpdir which is guaranteed to exist
    File vpxFolder = new File(System.getProperty("java.io.tmpdir"));
    when(systemService.resolveVpx64InstallFolder()).thenReturn(vpxFolder);

    File result = service.getMameFolder();

    assertNotNull(result);
    assertEquals("VPinMAME", result.getName());
    assertEquals(vpxFolder, result.getParentFile());
  }

  @Test
  void getMameFolder_fallsBackToConfiguredEmulator_whenNoFileAssociationAndVpxFolderMissing(@TempDir Path tempDir) throws IOException {
    // no ".vpx" file association: resolveVpx64InstallFolder() falls back to a hardcoded default that does not exist
    when(systemService.resolveVpx64InstallFolder()).thenReturn(new File("C:/does/not/exist"));

    File mameFolder = tempDir.resolve("VPinMAME").toFile();
    Files.createDirectories(mameFolder.toPath());
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameDirectory()).thenReturn(mameFolder.getAbsolutePath());
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));

    File result = service.getMameFolder();

    assertEquals(mameFolder, result);
  }

  @Test
  void getMameFolder_ignoresConfiguredEmulator_whenItsMameDirectoryDoesNotExist() {
    when(systemService.resolveVpx64InstallFolder()).thenReturn(null);

    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameDirectory()).thenReturn("C:/does/not/exist");
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));

    assertNull(service.getMameFolder());
  }

  // ---- getNvRamFolder / getCfgFolder / getRomsFolder ----

  @Test
  void getNvRamFolder_returnsFolder_fromRegistry() {
    File expected = new File("C:/mame/nvram");
    Map<String, Object> values = new HashMap<>();
    values.put(VPinMameService.NVRAM_DIRECTORY, expected.getPath());

    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + VPinMameOptions.GLOBALS_KEY))
        .thenReturn(values);

    File result = service.getNvRamFolder();

    assertNotNull(result);
    assertEquals(expected, result);
  }

  @Test
  void getCfgFolder_returnsNull_whenNotInRegistry() {
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + VPinMameOptions.GLOBALS_KEY))
        .thenReturn(Collections.emptyMap());

    assertNull(service.getCfgFolder());
  }

  // ---- fillDmdPosition ----

  @Test
  void fillDmdPosition_returnsFalse_whenRomNotInRegistry() {
    String rom = "norom";
    DMDInfoZone zone = new DMDInfoZone();

    when(systemService.getCurrentUserKeys(VPinMameService.MAME_REG_FOLDER_KEY))
        .thenReturn(Collections.emptyList());
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + VPinMameOptions.DEFAULT_KEY))
        .thenReturn(Collections.emptyMap());

    boolean result = service.fillDmdPosition(rom, zone);

    assertFalse(result);
  }

  @Test
  void fillDmdPosition_returnsTrue_whenRomExistsInRegistry() {
    String rom = "somerom";
    DMDInfoZone zone = new DMDInfoZone();
    Map<String, Object> dmdValues = new HashMap<>();
    dmdValues.put("dmd_pos_x", 10);
    dmdValues.put("dmd_pos_y", 20);
    dmdValues.put("dmd_width", 300);
    dmdValues.put("dmd_height", 100);

    when(systemService.getCurrentUserKeys(VPinMameService.MAME_REG_FOLDER_KEY))
        .thenReturn(Arrays.asList(rom.toLowerCase()));
    when(systemService.getCurrentUserValues(VPinMameService.MAME_REG_FOLDER_KEY + rom))
        .thenReturn(dmdValues);

    boolean result = service.fillDmdPosition(rom, zone);

    assertTrue(result);
    assertEquals(10, zone.getX());
    assertEquals(20, zone.getY());
  }

  // ---- MAME_REG_FOLDER_KEY constant ----

  @Test
  void mameRegFolderKey_hasExpectedValue() {
    assertEquals("SOFTWARE\\Freeware\\Visual PinMame\\", VPinMameService.MAME_REG_FOLDER_KEY);
  }

  // ---- install into the table folder or the shared VPinMAME folder ----

  @Test
  void installRom_withTable_installsNextToTheTable(@TempDir Path tempDir) throws IOException {
    File romFolder = tempDir.resolve("Twister/pinmame/roms").toFile();
    Game game = mock(Game.class);
    when(folderLookupService.getRomFolder(game)).thenReturn(romFolder);

    service.installRom(upload(tempDir, "twst_405.zip"), game, mock(GameEmulator.class), tempDir.resolve("twst_405.zip").toFile(), mock(UploaderAnalysis.class));

    assertThat(new File(romFolder, "twst_405.zip")).exists();
  }

  @Test
  void installRom_withoutTableInPerTableLayout_failsInsteadOfWritingIntoTheWorkingDirectory(@TempDir Path tempDir) throws IOException {
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameDirectory()).thenReturn(null);

    assertThrows(IOException.class, () ->
        service.installRom(upload(tempDir, "twst_405.zip"), null, emulator, tempDir.resolve("twst_405.zip").toFile(), mock(UploaderAnalysis.class)));

    assertThat(new File("twst_405.zip")).doesNotExist();
  }

  @Test
  void installNvRam_withoutTableInLegacyLayout_usesTheVPinMameFolder(@TempDir Path tempDir) throws IOException {
    Path mameFolder = tempDir.resolve("VPinMAME");
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameDirectory()).thenReturn(mameFolder.toString());

    service.installNvRam(upload(tempDir, "twst_405.nv"), null, emulator, tempDir.resolve("twst_405.nv").toFile(), mock(UploaderAnalysis.class));

    assertThat(mameFolder.resolve("nvram/twst_405.nv")).exists();
  }

  @Test
  void installCfg_withoutTableInPerTableLayout_fails(@TempDir Path tempDir) throws IOException {
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameDirectory()).thenReturn("");

    assertThrows(IOException.class, () ->
        service.installCfg(upload(tempDir, "twst_405.cfg"), null, emulator, tempDir.resolve("twst_405.cfg").toFile(), mock(UploaderAnalysis.class)));
  }

  @Test
  void installCfg_godotOverrideIsInstalledNextToTheRom(@TempDir Path tempDir) throws IOException {
    Path romFolder = tempDir.resolve("table/pinmame/roms");
    Path cfgFolder = tempDir.resolve("table/pinmame/cfg");
    Game game = mock(Game.class);
    when(game.getRom()).thenReturn("winchester_261112");
    when(folderLookupService.getRomFolder(game)).thenReturn(romFolder.toFile());
    lenient().when(folderLookupService.getCfgFolder(game)).thenReturn(cfgFolder.toFile());

    installCfgArchive(tempDir, game, "Foo/Foo.vpx", "Foo/override.cfg");
    assertThat(romFolder.resolve("override.cfg")).hasContent("Foo/override.cfg");
    assertThat(cfgFolder.resolve("override.cfg")).doesNotExist();

    // the .cfg file of PinMAME is still installed, in any order
    installCfgArchive(tempDir, game, "Bar/Foo.vpx", "Bar/override.cfg", "Bar/other.cfg");
    assertThat(romFolder.resolve("override.cfg")).hasContent("Bar/override.cfg");
    assertThat(cfgFolder.toFile().list()).containsExactly("other.cfg");
  }

  @Test
  void installCfg_singleGodotOverrideIsInstalledNextToTheRom(@TempDir Path tempDir) throws IOException {
    Path romFolder = tempDir.resolve("table/pinmame/roms");
    Game game = mock(Game.class);
    when(folderLookupService.getRomFolder(game)).thenReturn(romFolder.toFile());

    service.installCfg(upload(tempDir, "override.cfg"), game, mock(GameEmulator.class), tempDir.resolve("override.cfg").toFile(), mock(UploaderAnalysis.class));

    assertThat(romFolder.resolve("override.cfg")).exists();
  }

  private void installCfgArchive(Path tempDir, Game game, String... entries) throws IOException {
    File zip = tempDir.resolve("table.zip").toFile();
    try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zip))) {
      for (String name : entries) {
        out.putNextEntry(new java.util.zip.ZipEntry(name));
        out.write(name.getBytes());
        out.closeEntry();
      }
    }
    UploaderAnalysis analysis = new UploaderAnalysis(true, zip);
    analysis.analyze();
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setOriginalUploadFileName("table.zip");
    service.installCfg(descriptor, game, mock(GameEmulator.class), zip, analysis);
  }

  private static UploadDescriptor upload(Path tempDir, String name) throws IOException {
    Files.writeString(tempDir.resolve(name), "content");
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setOriginalUploadFileName(name);
    return descriptor;
  }

  @Test
  void installNvRam_replacedTableKeepsItsHighscores(@TempDir Path tempDir) throws IOException {
    File zip = tempDir.resolve("table.zip").toFile();
    try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zip))) {
      for (String name : new String[]{"Foo/Foo.vpx", "Foo/pinmame/nvram/foo.nv"}) {
        out.putNextEntry(new java.util.zip.ZipEntry(name));
        out.write("archive".getBytes());
        out.closeEntry();
      }
    }
    UploaderAnalysis analysis = new UploaderAnalysis(true, zip);
    analysis.analyze();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getMameDirectory()).thenReturn(tempDir.resolve("VPinMAME").toString());
    Path nvram = tempDir.resolve("VPinMAME/nvram/foo.nv");
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setOriginalUploadFileName("table.zip");
    descriptor.setUploadType(de.mephisto.vpin.restclient.games.descriptors.UploadType.uploadAndReplace);

    // installed if the table has none
    service.installNvRam(descriptor, null, emulator, zip, analysis);
    assertThat(nvram).hasContent("archive");

    Files.writeString(nvram, "own scores");
    service.installNvRam(descriptor, null, emulator, zip, analysis);
    assertThat(nvram).hasContent("own scores");

    // a restored backup still replaces it
    descriptor.setBackupRestoreMode(true);
    service.installNvRam(descriptor, null, emulator, zip, analysis);
    assertThat(nvram).hasContent("archive");
  }
}
