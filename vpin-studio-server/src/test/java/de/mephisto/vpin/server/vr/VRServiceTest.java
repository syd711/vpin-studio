package de.mephisto.vpin.server.vr;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.vr.VRFilesInfo;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorDetailsService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class VRServiceTest {

  @TempDir
  Path tempDir;

  @Mock
  private PreferencesService preferencesService;

  @Mock
  private EmulatorDetailsService emulatorDetailsService;

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private VPXService vpxService;

  @Mock
  private VpxSettingsService vpxSettingsService;

  @Mock
  private DMDDeviceIniService dmdDeviceIniService;

  @Mock
  private de.mephisto.vpin.server.frontend.FrontendStatusService frontendStatusService;

  @Mock
  private de.mephisto.vpin.server.vpx.VPXCommandLineService vpxCommandLineService;

  @InjectMocks
  private VRService vrService;

  /**
   * The settings as stored in the preferences.
   */
  private VRSettings stored;

  private GameEmulator emulator;
  private File dmdDeviceIni;
  private File vpxIni;
  private File vrFolder;

  private final GameEmulatorScript desktopScript = script("desktop.bat");
  private final GameEmulatorScript vrScript = script("vr.bat");

  @BeforeEach
  void setUp() throws Exception {
    stored = new VRSettings();
    when(preferencesService.getJsonPreference(eq(PreferenceNames.VR_SETTINGS), eq(VRSettings.class))).thenAnswer(i -> copy(stored));
    when(preferencesService.savePreference(any(VRSettings.class), anyBoolean())).thenAnswer(i -> {
      stored = copy(i.getArgument(0));
      return true;
    });
    when(emulatorDetailsService.cloneScript(any())).thenAnswer(i -> script(((GameEmulatorScript) i.getArgument(0)).getScript()));

    vrFolder = tempDir.resolve("vr").toFile();
    ReflectionTestUtils.setField(vrService, "vrFolder", vrFolder);
    ReflectionTestUtils.setField(vrService, "tableIniSwapper", new VRTableIniSwapper(new File(vrFolder, "table-journal.txt")));
    ReflectionTestUtils.setField(vrService, "fileSwapper", new VRFileSwapper(new File(vrFolder, "file-journal.txt")));
    ReflectionTestUtils.setField(vrService, "iniOverrides", new VRIniOverrides(new File(vrFolder, "ini-journal.json")));
    ReflectionTestUtils.setField(vrService, "vrSettings", copy(stored));

    dmdDeviceIni = tempDir.resolve("DmdDevice.ini").toFile();
    vpxIni = tempDir.resolve("VPinballX.ini").toFile();

    emulator = mock(GameEmulator.class);
    when(emulator.getId()).thenReturn(1);
    when(emulator.getName()).thenReturn("VPX");
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulatorService.getGameEmulator(1)).thenReturn(emulator);
    when(emulatorService.getGameEmulators()).thenReturn(List.of(emulator));
    when(dmdDeviceIniService.getDmdDeviceIniFile(emulator)).thenReturn(dmdDeviceIni);
    when(vpxService.getVPXFile(emulator)).thenReturn(vpxIni);
  }

  // ---- toggleVRMode ----

  @Test
  void toggleVRMode_returnsFalse_whenVRNotEnabled() throws Exception {
    assertFalse(vrService.toggleVRMode());
    verify(preferencesService, never()).savePreference(any(VRSettings.class), anyBoolean());
  }

  @Test
  void toggleVRMode_changesNothingWhileVpxIsRunning() throws Exception {
    enableFeature();
    write(dmdDeviceIni, "desktop dmd");
    write(new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini"), "vr dmd");
    when(vpxSettingsService.isVpxRunning()).thenReturn(true);

    assertThrows(IllegalStateException.class, () -> vrService.toggleVRMode());

    assertFalse(vrService.isVRModeActive());
    assertEquals("desktop dmd", read(dmdDeviceIni));
  }

  @Test
  void getVRFiles_namesTheEmulatorWhoseVersionOfASharedFileIsUsed() throws Exception {
    GameEmulator second = mock(GameEmulator.class);
    when(second.getId()).thenReturn(2);
    when(second.getName()).thenReturn("VPX 10.9");
    when(second.isVpxEmulator()).thenReturn(true);
    when(emulatorService.getGameEmulator(2)).thenReturn(second);
    when(emulatorService.getGameEmulators()).thenReturn(List.of(emulator, second));
    when(dmdDeviceIniService.getDmdDeviceIniFile(second)).thenReturn(dmdDeviceIni);
    when(vpxService.getVPXFile(second)).thenReturn(tempDir.resolve("10.9/VPinballX.ini").toFile());

    VRFilesInfo files = vrService.getVRFiles(2);
    assertEquals(List.of("VPX"), files.getDmdDeviceIniSharedWith());
    assertNull(files.getDmdDeviceIniVrUsedOf());
    assertEquals(List.of(), files.getvPinballXIniSharedWith());

    write(new File(vrService.getVRResourcesFolder(2), "DmdDevice.ini"), "vr dmd 2");
    assertEquals("VPX 10.9", vrService.getVRFiles(1).getDmdDeviceIniVrUsedOf());
    write(new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini"), "vr dmd 1");
    assertEquals("VPX", vrService.getVRFiles(2).getDmdDeviceIniVrUsedOf());
  }

  @Test
  void toggleVRMode_switchesScriptsAndFiles() throws Exception {
    enableFeature();
    write(dmdDeviceIni, "desktop dmd");
    write(new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini"), "vr dmd");
    when(emulator.getLaunchScript()).thenReturn(desktopScript);
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(vrScript);

    assertTrue(vrService.toggleVRMode());

    assertTrue(stored.isVrEnabled());
    assertTrue(vrService.isVRModeActive());
    verify(emulatorDetailsService).saveEmulatorLaunchScript(eq(1), argThat(s -> "desktop.bat".equals(s.getScript())));
    verify(emulator).setLaunchScript(vrScript);
    verify(emulatorService).save(emulator);
    assertEquals("vr dmd", read(dmdDeviceIni));

    //VR off
    write(dmdDeviceIni, "vr dmd changed");
    when(emulator.getLaunchScript()).thenReturn(vrScript);
    when(emulatorDetailsService.getGameEmulatorLaunchScript(1)).thenReturn(desktopScript);

    assertFalse(vrService.toggleVRMode());

    assertFalse(stored.isVrEnabled());
    verify(emulator).setLaunchScript(desktopScript);
    assertEquals("desktop dmd", read(dmdDeviceIni));
    assertEquals("vr dmd changed", read(new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini")));
  }

  @Test
  void enable_neverBacksUpTheVRScriptAsOriginal() throws Exception {
    enableFeature();
    //the VR script is still applied, e.g. the VR flag got lost
    when(emulator.getLaunchScript()).thenReturn(script("vr.bat"));
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(vrScript);

    assertTrue(vrService.toggleVRMode());

    verify(emulatorDetailsService, never()).saveEmulatorLaunchScript(anyInt(), any());
    verify(emulatorService, never()).save(any());
  }

  @Test
  void disable_keepsLaunchScript_whenVRScriptIsNotApplied() throws Exception {
    enableFeature();
    activateVR();
    when(emulator.getLaunchScript()).thenReturn(script("changed in the frontend.bat"));
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(vrScript);
    when(emulatorDetailsService.getGameEmulatorLaunchScript(1)).thenReturn(desktopScript);

    assertFalse(vrService.toggleVRMode());

    verify(emulator, never()).setLaunchScript(any());
  }

  @Test
  void toggle_continuesWithOtherEmulators_whenOneFails() throws Exception {
    enableFeature();
    GameEmulator broken = mock(GameEmulator.class);
    when(broken.isVpxEmulator()).thenReturn(true);
    when(broken.getName()).thenReturn("broken");
    when(broken.getLaunchScript()).thenThrow(new IllegalStateException("broken"));
    when(emulatorService.getGameEmulators()).thenReturn(List.of(broken, emulator));
    when(emulator.getLaunchScript()).thenReturn(desktopScript);
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(anyInt())).thenReturn(vrScript);

    assertTrue(vrService.toggleVRMode());

    verify(emulator).setLaunchScript(vrScript);
  }

  // ---- VPX 10.9 ----

  @Test
  void toggleVRMode_onlyEnablesVRInTheIniOfVpx109() throws Exception {
    enableFeature();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    write(vpxIni, "[PlayerVR]\nAskToTurnOn = 2\n");

    assertTrue(vrService.toggleVRMode());
    assertEquals("[PlayerVR]\nAskToTurnOn = 0\n", read(vpxIni));
    assertTrue(vrService.getVRFiles(1).isvPinballXIniOverridden());

    write(vpxIni, read(vpxIni) + "[Plugin.PUP]\nEnable = 1\n");
    assertFalse(vrService.toggleVRMode());
    assertEquals("[PlayerVR]\nAskToTurnOn = 2\n[Plugin.PUP]\nEnable = 1\n", read(vpxIni));
  }

  @Test
  void toggleVRMode_usesTheIniOfTheVersionTheVRScriptStarts() throws Exception {
    enableFeature();
    File ini109 = tempDir.resolve("10.9/VPinballX.ini").toFile();
    write(vpxIni, "[PlayerVR]\nAskToTurnOn = 2\n");
    write(ini109, "[PlayerVR]\nAskToTurnOn = 2\n");
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0.2051");
    when(emulator.getLaunchScript()).thenReturn(desktopScript);
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(vrScript);
    GameEmulator reloaded = mock(GameEmulator.class);
    when(reloaded.getId()).thenReturn(1);
    when(reloaded.isVpxEmulator()).thenReturn(true);
    when(reloaded.getEmulatorVersion()).thenReturn("10.9.0.7482");
    when(vpxService.getVPXFile(reloaded)).thenReturn(ini109);
    doAnswer(i -> {
      when(emulatorService.getGameEmulators()).thenReturn(List.of(reloaded));
      return true;
    }).when(emulatorService).clearCache();

    assertTrue(vrService.toggleVRMode());

    assertEquals("[PlayerVR]\nAskToTurnOn = 0\n", read(ini109));
    assertEquals("[PlayerVR]\nAskToTurnOn = 2\n", read(vpxIni));
  }

  @Test
  void defaultVRScriptOfVpx109_waitsForTheVRWindow() throws Exception {
    enableFeature();
    String desktop = "for %%F in (\"[GAMEFULLNAME]\") do SET \"VPXTITLE=%%~nxF - Visual Pinball\"\nSTART \"\" VPXSTARTER.exe 30 \"Visual Pinball Player\" 2\n";
    String vr = "for %%F in (\"[GAMEFULLNAME]\") do SET \"VPXTITLE=Visual Pinball Desktop Display\"\nSTART \"\" VPXSTARTER.exe 30 \"Visual Pinball Desktop Display\" 2\n";
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    when(emulator.getLaunchScript()).thenReturn(script(desktop));

    assertEquals(vr, vrService.getEmulatorVRLaunchScript(1).getScript());

    assertTrue(vrService.toggleVRMode());
    verify(emulatorDetailsService).saveEmulatorLaunchScript(eq(1), argThat(s -> desktop.equals(s.getScript())));
    verify(emulator).setLaunchScript(argThat(s -> vr.equals(s.getScript())));

    when(emulator.getLaunchScript()).thenReturn(script(vr));
    when(emulatorDetailsService.getGameEmulatorLaunchScript(1)).thenReturn(script(desktop));
    assertFalse(vrService.toggleVRMode());
    verify(emulator).setLaunchScript(argThat(s -> desktop.equals(s.getScript())));
  }

  @Test
  void savedCopyOfTheDesktopScript_waitsForTheVRWindowToo() throws Exception {
    enableFeature();
    String desktop = "SET \"VPXTITLE=%%~nxF - Visual Pinball\"\n";
    String vr = "SET \"VPXTITLE=Visual Pinball Desktop Display\"\n";
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    when(emulator.getLaunchScript()).thenReturn(script(desktop));
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(script(desktop));

    assertEquals(vr, vrService.getEmulatorVRLaunchScript(1).getScript());
    assertTrue(vrService.toggleVRMode());
    verify(emulator).setLaunchScript(argThat(s -> vr.equals(s.getScript())));

    when(emulator.getLaunchScript()).thenReturn(script(vr));
    when(emulatorDetailsService.getGameEmulatorLaunchScript(1)).thenReturn(script(desktop));
    assertEquals(vr, vrService.getEmulatorVRLaunchScript(1).getScript());
    assertFalse(vrService.toggleVRMode());
    verify(emulator).setLaunchScript(argThat(s -> desktop.equals(s.getScript())));
  }

  @Test
  void findsBuildsWithoutVR() {
    assertTrue(VRService.isBuildWithoutVR("VPinballX_GL64.exe", "10.9.0.7482"));
    assertTrue(VRService.isBuildWithoutVR("VPinballX64.exe", "10.9.0.7482"));
    assertFalse(VRService.isBuildWithoutVR("VPinballX_BGFX64.exe", "10.9.0.7482"));
    assertFalse(VRService.isBuildWithoutVR("VPinballX64_10.9.exe", "10.9.0.7482"));
    assertFalse(VRService.isBuildWithoutVR("VPinballX_GL64.exe", "10.8.0.2051"));

    enableFeature();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    when(emulator.getExeName()).thenReturn("VPinballX_BGFX64.exe");
    when(emulator.getInstallationFolder()).thenReturn(tempDir.toFile());
    assertNull(vrService.findExeWithoutVR(emulator));
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(script("rem VR\nSET VPXEXE=VPinballX_GL64\n"));
    assertEquals("VPinballX_GL64.exe", vrService.findExeWithoutVR(emulator));
  }

  @Test
  void useCurrentFile_ofVpx109_savesTheChangesOfTheVRSession() throws Exception {
    enableFeature();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    write(vpxIni, "[Player]\nMSAASamples = 4\nMaxFramerate = 60\n[PlayerVR]\nAskToTurnOn = 2\n");
    vrService.toggleVRMode();
    write(vpxIni, read(vpxIni).replace("MSAASamples = 4", "MSAASamples = 1"));

    vrService.useCurrentFile(1, true);

    File vrIni = new File(vrService.getVRResourcesFolder(1), "VPinballX.ini");
    assertEquals("[Player]\r\nMSAASamples = 1\r\n", read(vrIni));
    assertTrue(read(vpxIni).contains("MSAASamples = 1"));
    assertTrue(read(vpxIni).contains("AskToTurnOn = 0"));
    vrService.toggleVRMode();
    assertEquals("[Player]\nMSAASamples = 4\nMaxFramerate = 60\n[PlayerVR]\nAskToTurnOn = 2\n", read(vpxIni));
  }

  @Test
  void useCurrentFile_ofVpx108_copiesTheFileAndEnablesVR() throws Exception {
    enableFeature();
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0.2051");
    write(vpxIni, "[Player]\nBGSet = 1\n[PlayerVR]\nAskToTurnOn = 2\n");
    write(dmdDeviceIni, "dmd");

    vrService.useCurrentFile(1, true);
    vrService.useCurrentFile(1, false);

    assertEquals("[Player]\nBGSet = 1\n[PlayerVR]\nAskToTurnOn = 0\n", read(new File(vrService.getVRResourcesFolder(1), "VPinballX.ini")));
    assertEquals("dmd", read(new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini")));
    assertTrue(read(vpxIni).contains("AskToTurnOn = 2"));
  }

  @Test
  void useCurrentFile_refusedWhileVpxIsRunning() throws Exception {
    write(vpxIni, "[Player]\nMSAASamples = 4\n");
    when(vpxSettingsService.isVpxRunning()).thenReturn(true);
    assertThrows(IllegalStateException.class, () -> vrService.useCurrentFile(1, true));
  }

  // ---- profiles ----

  @Test
  void profiles_haveTheirOwnFiles() throws Exception {
    enableFeature();
    write(dmdDeviceIni, "desktop");
    write(new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini"), "default");
    vrService.toggleVRMode();

    vrService.createProfile("Größe 2");
    String id = stored.getActiveProfileId();
    assertEquals("gro-e-2", id);
    assertEquals("Größe 2", vrService.getActiveProfileName());
    assertEquals("default", read(dmdDeviceIni));
    write(dmdDeviceIni, "changed");

    vrService.activateProfile("default");
    assertEquals("default", read(dmdDeviceIni));
    vrService.activateProfile(id);
    assertEquals("changed", read(dmdDeviceIni));

    vrService.renameProfile(id, "Wife");
    assertEquals(id, stored.getActiveProfileId());
    assertEquals("Wife", stored.getActiveProfileName());

    vrService.deleteProfile(id);
    assertEquals("default", stored.getActiveProfileId());
    assertTrue(stored.getProfiles().isEmpty());
    assertFalse(new File(vrFolder, "1/profiles/" + id).exists());
    assertEquals("default", read(dmdDeviceIni));

    vrService.toggleVRMode();
    assertEquals("desktop", read(dmdDeviceIni));
  }

  @Test
  void profiles_invalidNamesAndRunningVpx() {
    enableFeature();
    vrService.createProfile("Wife");
    assertThrows(IllegalArgumentException.class, () -> vrService.createProfile(" "));
    assertThrows(IllegalArgumentException.class, () -> vrService.createProfile("wife"));
    assertThrows(IllegalArgumentException.class, () -> vrService.activateProfile("../x"));
    assertThrows(IllegalArgumentException.class, () -> vrService.deleteProfile("default"));
    vrService.createProfile("Default");
    assertEquals("default-2", stored.getActiveProfileId());

    when(vpxSettingsService.isVpxRunning()).thenReturn(true);
    assertThrows(IllegalStateException.class, () -> vrService.activateProfile("wife"));
    assertEquals("default-2", vrService.getActiveProfileId());
  }

  @Test
  void preferenceChanged_ignoresProfilesOfSavedSettings() throws Exception {
    enableFeature();
    vrService.createProfile("Wife");
    stored = new VRSettings();
    stored.setEnabled(true);

    vrService.preferenceChanged(PreferenceNames.VR_SETTINGS, null, null);

    assertEquals("wife", stored.getActiveProfileId());
    assertEquals(1, stored.getProfiles().size());
  }

  // ---- table inis of VPX 10.9 ----

  @Test
  void tableLaunching_vpx109ReadsTheVRIniByItsProfileName() throws Exception {
    enableFeature();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    write(vpxIni, "[PlayerVR]\nAskToTurnOn = 2\n");
    vrService.toggleVRMode();
    File tableIni = tempDir.resolve("Table.ini").toFile();
    File vrIni = tempDir.resolve("Table.vr.ini").toFile();
    write(tableIni, "desktop");
    write(vrIni, "vr");
    Game game = mock(Game.class);
    when(game.isVpxGame()).thenReturn(true);
    when(game.getEmulatorId()).thenReturn(1);
    when(game.getIniFile()).thenReturn(tableIni);
    when(game.getTableIniFile()).thenReturn(tableIni);
    when(game.getVRIniFile()).thenAnswer(i -> VRTableIniSwapper.getVRIniFile(tableIni, VRTableIniSwapper.getSuffix(vrService.getActiveProfileId())));

    vrService.tableLaunching(game);
    assertTrue(read(vpxIni).contains("ProfileName = .vr\n"));
    assertEquals("desktop", read(tableIni));
    assertEquals("vr", read(vrIni));

    //without its own VR ini, a profile uses the one of the default profile
    vrService.createProfile("Wife");
    assertFalse(read(vpxIni).contains("ProfileName"));
    vrService.tableLaunching(game);
    assertTrue(read(vpxIni).contains("ProfileName = .vr\n"));
    assertTrue(vrService.createTableVRIni(game));
    assertEquals("vr", read(tempDir.resolve("Table.vr-wife.ini").toFile()));
    vrService.tableLaunching(game);
    assertTrue(read(vpxIni).contains("ProfileName = .vr-wife\n"));

    //the previous VPX has not exited yet: the VPinballX.ini can not be changed
    when(vpxSettingsService.isVpxRunning()).thenReturn(true);
    vrService.tableLaunching(game);
    assertEquals("vr", read(tableIni));
    assertFalse(tempDir.resolve("Table.vr-wife.ini").toFile().exists());
    assertTrue(vrService.restoreTableIni(game));
    assertEquals("desktop", read(tableIni));
    when(vpxSettingsService.isVpxRunning()).thenReturn(false);

    vrService.toggleVRMode();
    assertTrue(read(vpxIni).contains("AskToTurnOn = 2"));
    assertFalse(read(vpxIni).contains("ProfileName"));
  }

  // ---- preferences ----

  @Test
  void preferenceChanged_ignoresVRModeOfSavedSettings() throws Exception {
    enableFeature();
    activateVR();
    //a client saves settings it loaded before the toggle
    VRSettings stale = new VRSettings();
    stale.setEnabled(true);
    stale.setVrEnabled(false);
    stored = stale;

    vrService.preferenceChanged(PreferenceNames.VR_SETTINGS, null, null);

    assertTrue(vrService.isVRModeActive());
    assertTrue(stored.isVrEnabled());
  }

  @Test
  void preferenceChanged_disablingTheFeature_leavesVRMode() throws Exception {
    enableFeature();
    activateVR();
    when(emulator.getLaunchScript()).thenReturn(vrScript);
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(vrScript);
    when(emulatorDetailsService.getGameEmulatorLaunchScript(1)).thenReturn(desktopScript);

    VRSettings disabled = new VRSettings();
    disabled.setEnabled(false);
    disabled.setVrEnabled(true);
    stored = disabled;
    vrService.preferenceChanged(PreferenceNames.VR_SETTINGS, null, null);

    verify(emulator, timeout(5000)).setLaunchScript(desktopScript);
    verify(emulatorService, timeout(5000).atLeastOnce()).clearCache();
    assertFalse(stored.isVrEnabled());
  }

  @Test
  void reconcile_restoresFileSwaps_whenVRModeIsOff() throws Exception {
    VRFileSwapper fileSwapper = (VRFileSwapper) ReflectionTestUtils.getField(vrService, "fileSwapper");
    File source = new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini");
    write(dmdDeviceIni, "desktop");
    write(source, "vr");
    assertTrue(fileSwapper.swapIn(dmdDeviceIni, source));

    vrService.reconcile();

    assertEquals("desktop", read(dmdDeviceIni));
  }

  // ---- getVRFiles / uploads ----

  @Test
  void getVRFiles_returnsNull_whenEmulatorNotFound() {
    when(emulatorService.getGameEmulator(99)).thenReturn(null);

    assertNull(vrService.getVRFiles(99));
  }

  @Test
  void getVRFiles_returnsNull_whenEmulatorIsNotVpx() {
    GameEmulator other = mock(GameEmulator.class);
    when(other.isVpxEmulator()).thenReturn(false);
    when(emulatorService.getGameEmulator(2)).thenReturn(other);

    assertNull(vrService.getVRFiles(2));
  }

  @Test
  void getVRFiles_usesTheIniOfTheEmulator() throws IOException {
    write(new File(vrService.getVRResourcesFolder(1), "VPinballX.ini"), "vr");

    VRFilesInfo info = vrService.getVRFiles(1);

    assertEquals(vpxIni.getAbsolutePath(), info.getvPinballXIni());
    assertTrue(info.isvPinballXIniVrAvailable());
    assertFalse(info.isvPinballXIniVrActive());
    assertFalse(info.isDmdDeviceIniVrAvailable());
    verify(vpxService, never()).getVPXFile();
  }

  @Test
  void getVRUploadTarget_acceptsOnlyTheConfigFiles() {
    File target = vrService.getVRUploadTarget(1, "dmddevice.ini");
    assertEquals(new File(vrService.getVRResourcesFolder(1), "DmdDevice.ini"), target);

    assertNull(vrService.getVRUploadTarget(1, "../../evil.ini"));
    assertNull(vrService.getVRUploadTarget(1, "other.txt"));
    assertNull(vrService.getVRUploadTarget(99, "DmdDevice.ini"));
  }

  @Test
  void vrFileUploaded_appliesTheFileWhileVRIsActive() throws Exception {
    enableFeature();
    activateVR();
    write(dmdDeviceIni, "desktop");
    File source = vrService.getVRUploadTarget(1, "DmdDevice.ini");
    write(source, "uploaded");

    vrService.vrFileUploaded(1, source);

    assertEquals("uploaded", read(dmdDeviceIni));
    assertTrue(vrService.getVRFiles(1).isDmdDeviceIniVrActive());
  }

  // ---- launch scripts ----

  @Test
  void getEmulatorVRLaunchScript_returnsNull_whenEmulatorNotFound() {
    when(emulatorService.getGameEmulator(5)).thenReturn(null);

    assertNull(vrService.getEmulatorVRLaunchScript(5));
  }

  @Test
  void getEmulatorVRLaunchScript_returnsVrScript_whenVrScriptExists() {
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(vrScript);

    assertSame(vrScript, vrService.getEmulatorVRLaunchScript(1));
    verify(emulatorDetailsService, never()).cloneScript(any());
  }

  @Test
  void getEmulatorVRLaunchScript_clonesLaunchScript_whenVrScriptNull() {
    when(emulator.getLaunchScript()).thenReturn(desktopScript);
    when(emulatorDetailsService.getGameEmulatorVRLaunchScript(1)).thenReturn(null);

    GameEmulatorScript result = vrService.getEmulatorVRLaunchScript(1);

    assertEquals("desktop.bat", result.getScript());
  }

  @Test
  void saveVRLaunchScript_delegatesToEmulatorDetailsService() {
    when(emulatorDetailsService.saveEmulatorVRLaunchScript(7, vrScript)).thenReturn(vrScript);

    assertSame(vrScript, vrService.saveVRLaunchScript(7, vrScript));
  }

  @Test
  void isSameScript_comparesContent() {
    assertTrue(VRService.isSameScript(script("a"), script("a")));
    assertFalse(VRService.isSameScript(script("a"), script("b")));
    assertFalse(VRService.isSameScript(script("a"), null));
    assertTrue(VRService.isSameScript(null, null));
  }

  //-------------------------------------------------------------------------------------------------------------------

  private void enableFeature() {
    stored.setEnabled(true);
    ReflectionTestUtils.setField(vrService, "vrSettings", copy(stored));
  }

  private void activateVR() {
    stored.setVrEnabled(true);
    ReflectionTestUtils.setField(vrService, "vrSettings", copy(stored));
  }

  private static VRSettings copy(VRSettings settings) {
    try {
      return JsonSettings.objectMapper.readValue(JsonSettings.objectMapper.writeValueAsString(settings), VRSettings.class);
    }
    catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static GameEmulatorScript script(String content) {
    GameEmulatorScript script = new GameEmulatorScript();
    script.setScript(content);
    return script;
  }

  private static void write(File file, String content) throws IOException {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
  }

  private static String read(File file) throws IOException {
    return Files.readString(file.toPath(), StandardCharsets.UTF_8);
  }
}
