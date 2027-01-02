package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderKind;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.SetBy;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Severity;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.dof.DOFService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class VpxSettingsCheckServiceTest {

  @TempDir
  Path tempDir;

  private boolean vpxRunning;
  private VpxSettingsCheckService service;
  private SystemService systemService;
  private VPinMameService vPinMameService;
  private EmulatorService emulatorService;
  private DOFService dofService;
  private File vpx;
  private File mame;
  private File tables;
  private File pinup;

  @BeforeEach
  void setUp() {
    vpx = tempDir.resolve("vPinball/VisualPinball").toFile();
    mame = new File(vpx, "VPinMAME");
    tables = new File(vpx, "Tables");
    pinup = tempDir.resolve("vPinball/PinUPSystem").toFile();
    mkdirs(vpx, mame, tables);

    VpxSettingsService settingsService = new VpxSettingsService() {
      @Override
      File appData() {
        return tempDir.resolve("appdata").toFile();
      }

      @Override
      public boolean isVpxRunning() {
        return vpxRunning;
      }
    };
    systemService = mock(SystemService.class);
    vPinMameService = mock(VPinMameService.class);
    lenient().when(vPinMameService.getMameFolder()).thenReturn(mame);

    service = new VpxSettingsCheckService();
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);
    ReflectionTestUtils.setField(service, "vPinMameService", vPinMameService);
    ReflectionTestUtils.setField(service, "systemService", systemService);
    emulatorService = mock(EmulatorService.class);
    ReflectionTestUtils.setField(service, "emulatorService", emulatorService);
    dofService = mock(DOFService.class);
    ReflectionTestUtils.setField(service, "dofService", dofService);
  }

  private GameEmulator emulator(String version, String script) {
    GameEmulator emulator = mock(GameEmulator.class);
    GameEmulatorScript launchScript = new GameEmulatorScript();
    launchScript.setScript(script);
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getId()).thenReturn(1);
    lenient().when(emulator.getName()).thenReturn("Visual Pinball X");
    lenient().when(emulator.getEmulatorVersion()).thenReturn(version);
    lenient().when(emulator.getInstallationFolder()).thenReturn(vpx);
    lenient().when(emulator.getLaunchScript()).thenReturn(launchScript);
    lenient().when(emulator.getGamesDirectory()).thenReturn(tables.getAbsolutePath());
    lenient().when(emulator.getGamesFolder()).thenReturn(tables);
    return emulator;
  }

  private File writeIni(String relative, String content) throws Exception {
    File ini = tempDir.resolve(relative).toFile();
    ini.getParentFile().mkdirs();
    Files.writeString(ini.toPath(), content);
    return ini;
  }

  private static MonitorInfo monitor(int id, int x, int width, int height, String vpxDisplayId) {
    MonitorInfo monitor = new MonitorInfo();
    monitor.setId(id);
    monitor.setX(x);
    monitor.setWidth(width);
    monitor.setHeight(height);
    monitor.setVpxDisplayId(vpxDisplayId);
    return monitor;
  }

  private static void mkdirs(File... folders) {
    for (File f : folders) {
      f.mkdirs();
    }
  }

  private static void touch(File file) throws Exception {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), "x");
  }

  private static FolderCheck folder(VpxSettingsCheck check, FolderKind kind) {
    return check.getFolders().stream().filter(f -> f.getKind() == kind).findFirst().orElseThrow();
  }

  private static List<Code> codes(VpxSettingsCheck check) {
    return check.getFindings().stream().map(VpxSettingsCheck.Finding::getCode).toList();
  }

  private Game game(int id, String name, String folder, String rom) {
    Game game = mock(Game.class);
    lenient().when(game.getId()).thenReturn(id);
    lenient().when(game.getGameDisplayName()).thenReturn(name);
    lenient().when(game.getGameFolder()).thenReturn(new File(tables, folder));
    lenient().when(game.getRom()).thenReturn(rom);
    return game;
  }

  @Test
  void iniNotCreatedYet_prefPathOfLaunchLine() {
    File pref = new File(vpx, "Settings");
    VpxSettingsCheck check = service.check(emulator("10.9.0.7267", "START /min \"\" VPinballX64.exe -PrefPath \"" + pref.getAbsolutePath() + "\" -play \"[GAMEFULLNAME]\""));

    assertThat(check.isPluginsSupported()).isTrue();
    assertThat(check.isDefaultsEnabled()).isTrue();
    assertThat(check.getIni().getPath()).isEqualTo(new File(pref, "VPinballX.ini").getAbsolutePath());
    assertThat(check.getIni().isExists()).isFalse();
    assertThat(check.getIni().getSource()).isEqualTo(VpxSettingsCheck.IniSource.PREF_PATH);
    assertThat(check.getIni().getLaunchOption()).isEqualTo("-PrefPath " + (pref.getAbsolutePath().contains(" ") ? "\"" + pref.getAbsolutePath() + "\"" : pref.getAbsolutePath()));
    assertThat(codes(check)).contains(Code.INI_NOT_CREATED);
    assertThat(check.getTables()).isNull();
  }

  /** VPX has been started without the options of the launch script to set up the plunger */
  @Test
  void inputSettingsOfTheAppDataIni_areCopied() throws Exception {
    File used = writeIni("vPinball/VisualPinball/Settings/VPinballX.ini", "[Version]\nVPinball = 10.9.0\n\n[Input]\nMapping.LeftFlipper = Key;225\n\n[Player]\nDayNight = 40\n");
    File appData = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Input]\nMapping.LeftFlipper = Key;100\n\n[Player]\nDayNight = 10\n");
    assertThat(used.setLastModified(1_000_000_000L)).isTrue();
    GameEmulator emulator = emulator("10.9.0", "VPinballX64.exe -PrefPath \"" + used.getParent() + "\" -play");

    VpxSettingsCheck check = service.check(emulator);
    assertThat(check.getFindings()).filteredOn(f -> f.getCode() == Code.INPUT_SETTINGS_IGNORED).singleElement()
        .satisfies(f -> assertThat(f.getArgs()).containsExactly("1", appData.getAbsolutePath()));

    assertThat(service.fix(emulator, Code.INPUT_SETTINGS_IGNORED)).isTrue();
    assertThat(used).content().contains("Mapping.LeftFlipper = Key;100").contains("DayNight = 40");
    assertThat(codes(service.check(emulator))).doesNotContain(Code.INPUT_SETTINGS_IGNORED);
    assertThat(codes(service.check(emulator("10.9.0", "VPinballX64.exe -play")))).doesNotContain(Code.INPUT_SETTINGS_IGNORED);
  }

  /** VPX 10.9 copies the ini of VPX 10.8 with its first start */
  @Test
  void keysOfVpx108_areConverted() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini",
        "[Player]\nLockbarKey = 35\nTiltSensCB = 0\nSimulatedPlumb = \nPlungerAxis = 3\n\n[Input]\nMapping.Lockbar = \nMapping.Start = Key;99\n");
    GameEmulator emulator = emulator("10.9.0", "");

    VpxSettingsCheck check = service.check(emulator);
    assertThat(codes(check)).contains(Code.INPUT_SENSORS_UNSET);
    assertThat(check.getFindings()).filteredOn(f -> f.getCode() == Code.INPUT_SETTINGS_LEGACY).singleElement()
        .satisfies(f -> assertThat(f.getArgs()).containsExactly("2", ini.getAbsolutePath(), "Lockbar: H\n[Player] SimulatedPlumb = 0"));

    vpxRunning = true;
    assertThatThrownBy(() -> service.fix(emulator, Code.INPUT_SETTINGS_LEGACY)).isInstanceOf(IllegalStateException.class);
    vpxRunning = false;
    assertThat(service.fix(emulator, Code.INPUT_SETTINGS_LEGACY)).isTrue();
    assertThat(ini).content().contains("Mapping.Lockbar = Key;11", "Mapping.Start = Key;99", "SimulatedPlumb = 0", "LockbarKey = 35");
    assertThat(new File(ini.getParentFile(), "VPinballX.ini.studio.bak")).exists();
    assertThat(codes(service.check(emulator))).doesNotContain(Code.INPUT_SETTINGS_LEGACY);
    assertThat(service.fix(emulator, Code.INPUT_SETTINGS_LEGACY)).isFalse();
  }

  @Test
  void keysOfVpx108_areReadFromTheOldIni() throws Exception {
    File old = writeIni("appdata/VPinballX/VPinballX.ini", "[Player]\nStartGameKey = 3\n");
    File used = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Player]\nDayNight = 10\n");
    GameEmulator emulator = emulator("10.9.0", "");
    assertThat(service.fix(emulator, Code.INPUT_SETTINGS_LEGACY)).isTrue();
    assertThat(used).content().contains("Mapping.Start = Key;31");
    assertThat(old).content().isEqualTo("[Player]\nStartGameKey = 3\n");

    writeIni("appdata/VPinballX/10.8/VPinballX.ini", "[Player]\nStartGameKey = 3\nSoundDevice = 1\n");
    assertThat(codes(service.check(emulator("10.8.1.3788", "")))).doesNotContain(Code.INPUT_SETTINGS_LEGACY, Code.SOUND_DEVICE_INVALID);
  }

  @Test
  void numericSoundDevices_areReset() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Player]\nSoundDevice = 1\nSoundDeviceBG = Speakers 2\n");
    GameEmulator emulator = emulator("10.9.0", "");
    assertThat(service.check(emulator).getFindings()).filteredOn(f -> f.getCode() == Code.SOUND_DEVICE_INVALID).singleElement()
        .satisfies(f -> assertThat(f.getArgs()).containsExactly("SoundDevice = 1"));
    assertThat(service.fix(emulator, Code.SOUND_DEVICE_INVALID)).isTrue();
    assertThat(ini).content().doesNotContain("SoundDevice = 1").contains("SoundDeviceBG = Speakers 2");
    assertThat(codes(service.check(emulator))).doesNotContain(Code.SOUND_DEVICE_INVALID);
  }

  @Test
  void dofPluginOff_isEnabledWithTheExistingConfig() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "");
    File config = tempDir.resolve("DirectOutput/Config").toFile();
    File target = new File(ini.getParentFile(), "directoutputconfig");
    GameEmulator emulator = emulator("10.9.0", "");
    assertThat(codes(service.check(emulator))).doesNotContain(Code.DOF_PLUGIN_OFF);

    when(dofService.isVpxPluginNeeded(org.mockito.ArgumentMatchers.eq(emulator), org.mockito.ArgumentMatchers.any())).thenReturn(true);
    when(dofService.getCopyableConfigFolder()).thenReturn(config);
    FolderCheck row = folder(service.check(emulator), FolderKind.DOF);
    assertThat(row.getCode()).isEqualTo(Code.DOF_PLUGIN_OFF);
    assertThat(row.getArgs()).containsExactly(config.getAbsolutePath(), target.getAbsolutePath());

    assertThat(service.fix(emulator, Code.DOF_PLUGIN_OFF)).isTrue();
    org.mockito.Mockito.verify(dofService).copyConfig(target);
    assertThat(ini).content().contains("[Plugin.DOF]", "Enable = 1");
    // the mock has not copied anything
    assertThat(folder(service.check(emulator), FolderKind.DOF).getArgs())
        .containsExactly(ini.getParent(), config.getAbsolutePath(), target.getAbsolutePath());
  }

  @Test
  void unresolvedLaunchOption_andIgnoredInis() throws Exception {
    writeIni("appdata/VPinballX/10.8/VPinballX.ini", "");
    File used = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "");
    VpxSettingsCheck check = service.check(emulator("10.9.0", "VPinballX64.exe -PrefPath \"%NOPE%\\Settings\" -play"));

    assertThat(check.getIni().getPath()).isEqualTo(used.getAbsolutePath());
    assertThat(check.getIni().getSource()).isEqualTo(VpxSettingsCheck.IniSource.APPDATA_VERSION);
    assertThat(check.getIni().getIgnoredInis()).extracting(VpxSettingsCheck.IgnoredIni::getPath)
        .containsExactly(tempDir.resolve("appdata/VPinballX/10.8/VPinballX.ini").toFile().getAbsolutePath());
    assertThat(codes(check)).contains(Code.LAUNCH_OPTION_UNRESOLVED, Code.INI_IGNORED).doesNotContain(Code.INI_NOT_CREATED);
    assertThat(service.getEmulatorFindings(emulator("10.9.0", "VPinballX64.exe -PrefPath \"%NOPE%\\Settings\" -play")))
        .extracting(VpxSettingsCheck.Finding::getCode).containsExactly(Code.LAUNCH_OPTION_UNRESOLVED);
  }

  @Test
  void olderThan1081_onlySettingsFile() throws Exception {
    writeIni("appdata/VPinballX/VPinballX.ini", "");
    VpxSettingsCheck check = service.check(emulator("10.8.0.1234", ""), List.of());

    assertThat(check.isPluginsSupported()).isFalse();
    assertThat(check.getFolders()).isEmpty();
    assertThat(check.getTables()).isNull();
    assertThat(check.getIni().getSource()).isEqualTo(VpxSettingsCheck.IniSource.APPDATA_LEGACY);
  }

  @Test
  void pluginDefaultsPerVersion() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "");
    VpxSettingsCheck v109 = service.check(emulator("10.9.0", ""));
    assertThat(folder(v109, FolderKind.ALTSOUND).isPluginEnabled()).isTrue();
    assertThat(folder(v109, FolderKind.PINMAME).isPluginEnabled()).isTrue();
    assertThat(folder(v109, FolderKind.PINMAME).getSetBy()).isEqualTo(SetBy.VPINMAME);
    assertThat(folder(v109, FolderKind.DOF).isPluginEnabled()).isFalse();

    writeIni("appdata/VPinballX/10.8/VPinballX.ini", "[Plugin.Serum]\nEnable = 1\n");
    VpxSettingsCheck v1081 = service.check(emulator("10.8.1.3788", ""));
    assertThat(folder(v1081, FolderKind.ALTSOUND).isPluginEnabled()).isFalse();
    assertThat(folder(v1081, FolderKind.PINMAME).isPluginEnabled()).isFalse();
    assertThat(folder(v1081, FolderKind.SERUM).isPluginEnabled()).isTrue();
    // 10.8.1 runs VPinMAME without the plugin, that is no finding
    assertThat(codes(v1081)).doesNotContain(Code.PINMAME_PLUGIN_OFF);
  }

  @Test
  void pinMameFindings() throws Exception {
    File pinMamePath = tempDir.resolve("PinMAME").toFile();
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.PinMAME]\nPinMAMEPath = " + pinMamePath + "\n");
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.PINMAME).getCode()).isEqualTo(Code.PINMAME_PATH_MISSING);
    assertThat(folder(check, FolderKind.PINMAME).getSetBy()).isEqualTo(SetBy.INI);

    new File(pinMamePath, "roms").mkdirs();
    check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.PINMAME).getStatus()).isEqualTo(Severity.OK);
    assertThat(folder(check, FolderKind.PINMAME).isExists()).isTrue();

    Files.writeString(ini.toPath(), "[Plugin.PinMAME]\nEnable = 0\n");
    check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.PINMAME).getCode()).isEqualTo(Code.PINMAME_PLUGIN_OFF);
    assertThat(folder(check, FolderKind.PINMAME).getFolder()).isEqualTo(mame.getAbsolutePath());
  }

  @Test
  void pluginFolderMissing_andDof() throws Exception {
    File altSound = tempDir.resolve("altsound").toFile();
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.AltSound]\nFolder = " + altSound + "\n[Plugin.DOF]\nEnable = 1\n");
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.ALTSOUND).getCode()).isEqualTo(Code.PLUGIN_FOLDER_MISSING);
    assertThat(folder(check, FolderKind.SERUM).getStatus()).isEqualTo(Severity.INFO);
    assertThat(folder(check, FolderKind.SERUM).getFolder()).isNull();
    // DOF falls back to the preference folder, which has no directoutputconfig
    assertThat(folder(check, FolderKind.DOF).getSetBy()).isEqualTo(SetBy.PREF_PATH);
    assertThat(folder(check, FolderKind.DOF).getCode()).isEqualTo(Code.DOF_PATH_MISSING);

    altSound.mkdirs();
    tempDir.resolve("appdata/VPinballX/10.9/directoutputconfig").toFile().mkdirs();
    check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.ALTSOUND).getStatus()).isEqualTo(Severity.OK);
    assertThat(folder(check, FolderKind.DOF).getStatus()).isEqualTo(Severity.OK);
  }

  @Test
  void dofOfPortableInstallation_usesPreferenceFolder() throws Exception {
    Files.writeString(new File(vpx, "VPinballX.ini").toPath(), "[Plugin.DOF]\nEnable = 1\n");
    File prefFolder = tempDir.resolve("appdata/VPinballX/10.9").toFile();
    mkdirs(prefFolder, new File(vpx, "directoutputconfig"));

    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.DOF).getFolder()).isEqualTo(prefFolder.getAbsolutePath());
    assertThat(folder(check, FolderKind.DOF).getCode()).isEqualTo(Code.DOF_PATH_MISSING);

    mkdirs(new File(prefFolder, "directoutputconfig"));
    assertThat(folder(service.check(emulator("10.9.0", "")), FolderKind.DOF).getStatus()).isEqualTo(Severity.OK);
  }

  @Test
  void pupFolder() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "");
    new File(pinup, "PUPVideos/afm").mkdirs();
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(pinup);

    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.PUP).getCode()).isEqualTo(Code.PUP_FOLDER_UNSET);

    File other = tempDir.resolve("Other").toFile();
    other.mkdirs();
    Files.writeString(ini.toPath(), "[Plugin.PUP]\nPUPFolder = " + other + "\n");
    check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.PUP).getCode()).isEqualTo(Code.PUP_FOLDER_MISMATCH);

    Files.writeString(ini.toPath(), "[Plugin.PUP]\nPUPFolder = " + pinup + "\n");
    check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.PUP).getStatus()).isEqualTo(Severity.OK);
    assertThat(service.getEmulatorFindings(emulator("10.9.0", ""))).isEmpty();
  }

  @Test
  void tableFolders() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Frontend]\nTableFolders = " + tempDir.resolve("Elsewhere") + "\n");
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.TABLES).getCode()).isEqualTo(Code.TABLE_FOLDERS_MISMATCH);

    Files.writeString(ini.toPath(), "[Frontend]\nTableFolders = " + tempDir.resolve("Elsewhere") + ";" + vpx + "\n");
    check = service.check(emulator("10.9.0", ""));
    assertThat(folder(check, FolderKind.TABLES).getCode()).isNull();
  }

  @Test
  void tables_sharedFilesVpxDoesNotRead() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "");
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(pinup);
    touch(new File(mame, "altsound/afm_113b/altsound.csv"));
    touch(new File(mame, "altsound/mm_109c/altsound.csv"));
    touch(new File(mame, "altcolor/tz_94h/pin2dmd.pal"));
    touch(new File(mame, "altcolor/mm_109c/mm_109c.cRZ"));
    new File(pinup, "PUPVideos/afm_113b").mkdirs();

    // legacy layout: the shared files are not read by 10.9
    Game afm = game(1, "Attack from Mars", "Attack from Mars", "afm_113b");
    // per table layout with its own altsound, pupvideos and serum
    Game mm = game(2, "Medieval Madness", "Medieval Madness", "mm_109c");
    new File(tables, "Medieval Madness/pinmame").mkdirs();
    touch(new File(tables, "Medieval Madness/altsound/mm_109c/altsound.csv"));
    touch(new File(tables, "Medieval Madness/serum/mm_109c/mm_109c.cRZ"));
    Game tz = game(3, "Twilight Zone", "Twilight Zone", "tz_94h");

    VpxSettingsCheck check = service.check(emulator("10.9.0", ""), List.of(afm, mm, tz));

    assertThat(check.getTables().getPerTable()).isEqualTo(1);
    assertThat(check.getTables().getShared()).isEqualTo(2);
    assertThat(check.getTables().getFindings()).extracting(VpxSettingsCheck.TableFinding::getCode)
        .containsExactly(Code.SHARED_ALTSOUND_UNUSED, Code.SHARED_ALTCOLOR_UNUSED, Code.SHARED_PUP_UNUSED);
    assertThat(check.getTables().getFindings().get(0).getGameNames()).containsExactly("Attack from Mars");
    assertThat(check.getTables().getFindings().get(1).getGameIds()).containsExactly(3);
    assertThat(check.getTables().getFindings().get(2).getGameIds()).containsExactly(1);
    assertThat(check.getFindings()).filteredOn(f -> f.getCode() == Code.SHARED_ALTSOUND_UNUSED)
        .singleElement().extracting(VpxSettingsCheck.Finding::getArgs).isEqualTo(List.of("1"));
  }

  @Test
  void tables_altSoundFolderSet_noFinding() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.AltSound]\nFolder = " + new File(mame, "altsound") + "\n[Plugin.PUP]\nEnable = 0\n");
    touch(new File(mame, "altsound/afm_113b/altsound.csv"));
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""), List.of(game(1, "Attack from Mars", "Attack from Mars", "afm_113b")));
    assertThat(check.getTables().getFindings()).isEmpty();
    assertThat(folder(check, FolderKind.PUP).isPluginEnabled()).isFalse();
  }

  // ---- display windows (VPX 10.9) ----

  private static VpxSettingsCheck.DisplayCheck display(VpxSettingsCheck check, VpxSettingsCheck.DisplayWindow window) {
    return check.getDisplays().stream().filter(d -> d.getWindow() == window).findFirst().orElseThrow();
  }

  @Test
  void displays_onlyForVpx109() throws Exception {
    writeIni("appdata/VPinballX/10.8/VPinballX.ini", "[Backglass]\nBackglassOutput = 1\n");
    assertThat(service.check(emulator("10.8.1.3788", "")).getDisplays()).isEmpty();
  }

  @Test
  void displays_closedWindowsAreNotChecked() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "");
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));

    assertThat(check.getDisplays()).hasSize(3);
    assertThat(check.getDisplays()).allMatch(d -> !d.isEnabled() && d.getStatus() == Severity.INFO && d.getFindings().isEmpty());
    assertThat(codes(check)).doesNotContain(Code.RENDERER_PRIORITY_TIE);
  }

  @Test
  void displays_defaultPrioritiesTie() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Backglass]\nBackglassOutput = 1\n\n[Topper]\nTopperOutput = 1\n");
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));

    VpxSettingsCheck.DisplayCheck backglass = display(check, VpxSettingsCheck.DisplayWindow.Backglass);
    assertThat(backglass.getStatus()).isEqualTo(Severity.WARN);
    assertThat(backglass.hasPriorityTie()).isTrue();
    assertThat(backglass.getFindings().get(0).getArgs()).containsExactly("Backglass", "PUP, B2S, Nixie");
    assertThat(backglass.getRenderers()).extracting(VpxSettingsCheck.RendererPriority::getId).containsExactly("PUP", "B2S", "Nixie", "VPX.Frontend");
    assertThat(backglass.getRenderers()).allMatch(r -> r.getPriority() == null);

    // B2S does not render on the topper
    assertThat(display(check, VpxSettingsCheck.DisplayWindow.Topper).getFindings().get(0).getArgs()).containsExactly("Topper", "PUP, Nixie");
    assertThat(display(check, VpxSettingsCheck.DisplayWindow.ScoreView).isEnabled()).isFalse();
  }

  @Test
  void displays_distinctPrioritiesAreFine_disabledAndRemovedRenderersDoNotTie() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Backglass]\nBackglassOutput = 1\nPriority.PUP = 5\nPriority.B2S = 10\n\n"
        + "[Topper]\nTopperOutput = 1\nPriority.Nixie = -1\n\n"
        + "[ScoreView]\nScoreViewOutput = 1\n\n[Plugin.PUP]\nEnable = 0\n");
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));

    // B2S 10 before Nixie 0 (PUP is off): an order other than the recommended one is left alone
    assertThat(display(check, VpxSettingsCheck.DisplayWindow.Backglass).getFindings()).isEmpty();
    assertThat(display(check, VpxSettingsCheck.DisplayWindow.Backglass).getStatus()).isEqualTo(Severity.OK);
    // PUP is off, Nixie removed by its negative priority
    assertThat(display(check, VpxSettingsCheck.DisplayWindow.Topper).getFindings()).isEmpty();
    // Nixie and B2S tie, PUP is off
    assertThat(display(check, VpxSettingsCheck.DisplayWindow.ScoreView).getFindings().get(0).getArgs()).containsExactly("ScoreView", "B2S, Nixie");
  }

  @Test
  void displays_fullscreenScoreView() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[ScoreView]\nScoreViewOutput = 1\nScoreViewFullScreen = 1\n"
        + "Priority.Nixie = 30\nPriority.B2S = 20\nPriority.PUP = 10\n");
    VpxSettingsCheck check = service.check(emulator("10.9.0", ""));

    VpxSettingsCheck.DisplayCheck scoreView = display(check, VpxSettingsCheck.DisplayWindow.ScoreView);
    assertThat(scoreView.getFindings()).extracting(VpxSettingsCheck.Finding::getCode).containsExactly(Code.SCOREVIEW_FULLSCREEN);
    assertThat(scoreView.getStatus()).isEqualTo(Severity.INFO);
    assertThat(codes(check)).contains(Code.SCOREVIEW_FULLSCREEN);
  }

  @Test
  void applyRecommendedPriorities_onlyTiedWindows() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Backglass]\r\nBackglassOutput = 1\r\n\r\n"
        + "[ScoreView]\r\nScoreViewOutput = 1\r\nPriority.B2S = 40\r\nPriority.Nixie = 30\r\nPriority.PUP = 10\r\n");
    GameEmulator emulator = emulator("10.9.0", "");

    assertThat(service.applyRecommendedPriorities(emulator)).containsExactly(VpxSettingsCheck.DisplayWindow.Backglass);

    String text = Files.readString(ini.toPath());
    assertThat(text).contains("[Backglass]\r\nBackglassOutput = 1\r\nPriority.PUP = 30\r\nPriority.B2S = 20\r\nPriority.Nixie = 10\r\nPriority.VPX.Frontend = 0\r\n");
    // the own order of the ScoreView is kept
    assertThat(text).contains("Priority.B2S = 40");
    assertThat(new File(ini.getParentFile(), "VPinballX.ini.studio.bak")).exists();
    assertThat(display(service.check(emulator), VpxSettingsCheck.DisplayWindow.Backglass).getFindings()).isEmpty();
    // nothing left to do
    assertThat(service.applyRecommendedPriorities(emulator)).isEmpty();
  }

  @Test
  void vpinMameFallback_onlyFoldersThePluginsCanUse() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.VNI]\nEnable = 1\n");
    GameEmulator emulator = emulator("10.9.0", "");
    File mame108 = tempDir.resolve("vpx108/VPinMAME").toFile();
    GameEmulator emulator108 = mock(GameEmulator.class);
    lenient().when(emulator108.getId()).thenReturn(2);
    lenient().when(emulator108.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator108.getEmulatorVersion()).thenReturn("10.8.0.2051");
    lenient().when(emulator108.getMameDirectory()).thenReturn(mame108.getAbsolutePath());
    lenient().when(emulator108.getMameFolder()).thenReturn(mame108);
    lenient().when(emulatorService.getGameEmulators()).thenReturn(List.of(emulator, emulator108));
    touch(new File(mame108, "roms/afm_113b.zip"));
    touch(new File(mame108, "altsound/afm_113b/altsound.csv"));
    // the Serum plugin does not load .cRZ files
    touch(new File(mame108, "altcolor/afm_113b/afm_113b.cRZ"));
    touch(new File(mame108, "altcolor/mm_109c/pin2dmd.pal"));

    VpxSettingsCheck check = service.check(emulator, List.of());
    assertThat(folder(check, FolderKind.PINMAME).getVpinMameFolder()).isEqualTo(mame108.getAbsolutePath());
    assertThat(folder(check, FolderKind.PINMAME).getVpinMameVersion()).isEqualTo("10.8");
    assertThat(folder(check, FolderKind.ALTSOUND).getVpinMameFolder()).isEqualTo(new File(mame108, "altsound").getAbsolutePath());
    assertThat(folder(check, FolderKind.SERUM).getVpinMameFolder()).isNull();
    assertThat(folder(check, FolderKind.VNI).getVpinMameFolder()).isEqualTo(new File(mame108, "altcolor").getAbsolutePath());
    assertThat(folder(check, FolderKind.PUP).getVpinMameFolder()).isNull();
    assertThat(folder(check, FolderKind.DOF).getVpinMameFolder()).isNull();

    // not offered anymore once it is set
    service.setPluginFolder(emulator, FolderKind.ALTSOUND, folder(check, FolderKind.ALTSOUND).getVpinMameFolder());
    assertThat(folder(service.check(emulator, List.of()), FolderKind.ALTSOUND).getVpinMameFolder()).isNull();
  }

  @Test
  void vpinMameFallback_sharedVPinMameWithoutOlderInstallation() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.Serum]\nEnable = 0\n");
    touch(new File(mame, "roms/afm_113b.zip"));
    touch(new File(mame, "altsound/afm_113b/altsound.csv"));
    touch(new File(mame, "altcolor/afm_113b/afm_113b.cROMc"));

    VpxSettingsCheck check = service.check(emulator("10.9.0", ""), List.of());
    // used already
    assertThat(folder(check, FolderKind.PINMAME).getVpinMameFolder()).isNull();
    assertThat(folder(check, FolderKind.ALTSOUND).getVpinMameFolder()).isEqualTo(new File(mame, "altsound").getAbsolutePath());
    assertThat(folder(check, FolderKind.ALTSOUND).getVpinMameVersion()).isNull();
    // the plugin is off
    assertThat(folder(check, FolderKind.SERUM).getVpinMameFolder()).isNull();
  }

  @Test
  void setPluginFolder_selectsTheExpectedLevel() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.PUP]\nEnable = 1\n");
    GameEmulator emulator = emulator("10.9.0", "");
    File base = new File(ini.getParentFile(), "fallback");
    for (String name : List.of("pupvideos", "altsound", "roms", "directoutputconfig", "serum")) {
      assertThat(new File(base, name).mkdirs()).isTrue();
    }

    assertThat(service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.PUP, new File(base, "pupvideos").getPath())).isEqualTo(base);
    assertThat(service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.PINMAME, new File(base, "roms").getPath())).isEqualTo(base);
    assertThat(service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.DOF, base.getPath())).isEqualTo(base);
    assertThat(service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.ALTSOUND, base.getPath())).isEqualTo(new File(base, "altsound"));
    assertThat(service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.SERUM, new File(base, "serum").getPath())).isEqualTo(new File(base, "serum"));

    assertThat(Files.readString(ini.toPath())).contains("[Plugin.PUP]\nEnable = 1\nPUPFolder = " + base.getAbsolutePath())
        .contains("PinMAMEPath = " + base.getAbsolutePath()).contains("DOFPath = " + base.getAbsolutePath())
        .contains("Folder = " + new File(base, "altsound").getAbsolutePath()).contains("SerumPath = " + new File(base, "serum").getAbsolutePath());
  }

  @Test
  void setPluginFolder_keepsRelativeFolders() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.PinMAME]\nPinMAMEPath = ./VPinMAME\n");
    GameEmulator emulator = emulator("10.9.0.7565", "");
    File other = new File(vpx, "sub/mame");
    mkdirs(other, pinup);

    // the same folder keeps its text
    service.setPluginFolder(emulator, FolderKind.PINMAME, mame.getAbsolutePath());
    assertThat(Files.readString(ini.toPath())).isEqualTo("[Plugin.PinMAME]\nPinMAMEPath = ./VPinMAME\n");
    service.setPluginFolder(emulator, FolderKind.PINMAME, other.getAbsolutePath());
    assertThat(Files.readString(ini.toPath())).contains("PinMAMEPath = " + Path.of("sub", "mame"));
    service.setPluginFolder(emulator, FolderKind.PINMAME, pinup.getAbsolutePath());
    assertThat(Files.readString(ini.toPath())).contains("PinMAMEPath = " + Path.of("..", "PinUPSystem"));
    assertThat(folder(service.check(emulator), FolderKind.PINMAME).getFolder()).isEqualTo(pinup.getAbsolutePath());

    // no portable installation, no relative value
    service.setPluginFolder(emulator, FolderKind.SERUM, other.getAbsolutePath());
    assertThat(Files.readString(ini.toPath())).contains("SerumPath = " + other.getAbsolutePath());

    // older builds resolve relative folders against the current folder
    service.setPluginFolder(emulator("10.9.0.7546", ""), FolderKind.PINMAME, mame.getAbsolutePath());
    assertThat(Files.readString(ini.toPath())).contains("PinMAMEPath = " + mame.getAbsolutePath());
  }

  @Test
  void setPluginFolder_relativeForPortableInstallations() throws Exception {
    File ini = new File(vpx, "VPinballX.ini");
    Files.writeString(ini.toPath(), "");
    GameEmulator emulator = emulator("10.9.0.7565", "");
    mkdirs(pinup, new File(vpx, "pupvideos"));

    service.setPluginFolder(emulator, FolderKind.PINMAME, mame.getAbsolutePath());
    service.setPluginFolder(emulator, FolderKind.PUP, new File(vpx, "pupvideos").getAbsolutePath());
    service.setPluginFolder(emulator, FolderKind.SERUM, pinup.getAbsolutePath());
    assertThat(Files.readString(ini.toPath())).contains("PinMAMEPath = VPinMAME").contains("PUPFolder = .\n")
        .contains("SerumPath = " + pinup.getAbsolutePath());
    assertThat(folder(service.check(emulator), FolderKind.PUP).getFolder()).isEqualTo(vpx.getAbsolutePath());
  }

  @Test
  void setPluginFolder_invalidFoldersWriteNothing() throws Exception {
    String text = "[Plugin.PUP]\nEnable = 1\n";
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", text);
    GameEmulator emulator = emulator("10.9.0", "");
    String folder = ini.getParentFile().getPath();

    assertThatThrownBy(() -> service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.PUP, folder + "/missing")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.PUP, null)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.ALTSOUND, folder)).hasMessageContaining("altsound");
    assertThatThrownBy(() -> service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.TABLES, folder)).isInstanceOf(IllegalArgumentException.class);
    vpxRunning = true;
    assertThatThrownBy(() -> service.setPluginFolder(emulator, VpxSettingsCheck.FolderKind.PUP, folder)).hasMessageContaining("VPX is running");
    assertThat(Files.readString(ini.toPath())).isEqualTo(text);
  }

  @Test
  void setWindowOutput_writesTheOutputOfTheWindow() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Topper]\nTopperOutput = 0\nTopperWndX = 5\n");
    GameEmulator emulator = emulator("10.9.0", "");
    assertThat(service.check(emulator).getIni().isCreated()).isTrue();

    service.setWindowOutput(emulator, VpxSettingsCheck.DisplayWindow.Topper, 1);
    assertThat(Files.readString(ini.toPath())).isEqualTo("[Topper]\nTopperOutput = 1\nTopperWndX = 5\n");

    assertThatThrownBy(() -> service.setWindowOutput(emulator, VpxSettingsCheck.DisplayWindow.Topper, 3)).isInstanceOf(IllegalArgumentException.class);
    vpxRunning = true;
    assertThatThrownBy(() -> service.setWindowOutput(emulator, VpxSettingsCheck.DisplayWindow.Topper, 0)).isInstanceOf(IllegalStateException.class);
    assertThat(Files.readString(ini.toPath())).contains("TopperOutput = 1");
  }

  @Test
  void setWindowPlacement_changesTheScreenAndResolvesTheFinding() throws Exception {
    MonitorInfo primary = monitor(1, 0, 3840, 2160, "Primary [0, 0]");
    primary.setPrimary(true);
    when(systemService.getMonitorInfos()).thenReturn(List.of(primary, monitor(2, 3840, 1920, 1080, "DELL [3840, 0]")));
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini",
        "[ScoreView]\nScoreViewOutput = 1\nScoreViewFullScreen = 1\nScoreViewWidth = 800\nScoreViewHeight = 200\n");
    GameEmulator emulator = emulator("10.9.0", "");
    assertThat(codes(service.check(emulator))).contains(Code.SCOREVIEW_FULLSCREEN);

    service.setWindowPlacement(emulator, VpxSettingsCheck.DisplayWindow.ScoreView, 2, 0);
    assertThat(Files.readString(ini.toPath())).contains("ScoreViewOutput = 1\nScoreViewFullScreen = 0\nScoreViewWidth = 800\n");
    assertThat(Files.readString(ini.toPath())).contains("ScoreViewDisplay = DELL [3840, 0]");
    VpxSettingsCheck check = service.check(emulator);
    assertThat(codes(check)).doesNotContain(Code.SCOREVIEW_FULLSCREEN);
    assertThat(check.getMonitors()).hasSize(2);
    assertThat(check.getPlayfieldMonitorId()).isEqualTo(1);
    assertThat(check.getDisplays().getFirst().getMonitorId()).isEqualTo(2);

    assertThatThrownBy(() -> service.setWindowPlacement(emulator, VpxSettingsCheck.DisplayWindow.ScoreView, 2, 2)).isInstanceOf(IllegalArgumentException.class);
    vpxRunning = true;
    assertThatThrownBy(() -> service.setWindowPlacement(emulator, VpxSettingsCheck.DisplayWindow.ScoreView, 2, 1)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void setWindowOutput_doesNotChangeTheIniOfAnOlderVersion() throws Exception {
    File legacy = writeIni("appdata/VPinballX/VPinballX.ini", "[Topper]\nTopperOutput = 0\n");
    GameEmulator emulator = emulator("10.9.0", "");

    VpxSettingsCheck check = service.check(emulator);
    assertThat(check.getIni().isExists()).isTrue();
    assertThat(check.getIni().isCreated()).isFalse();
    assertThat(check.getIni().getExpectedPath()).isEqualTo(tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini").toFile().getAbsolutePath());
    assertThatThrownBy(() -> service.setWindowOutput(emulator, VpxSettingsCheck.DisplayWindow.Topper, 1))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("Start VPX once");
    assertThat(Files.readString(legacy.toPath())).isEqualTo("[Topper]\nTopperOutput = 0\n");
  }

  @Test
  void setPluginFolder_lockedForVpx109Only() throws Exception {
    File legacy = writeIni("appdata/VPinballX/VPinballX.ini", "[Plugin.PUP]\nPUPFolder =\n");
    mkdirs(pinup);
    assertThatThrownBy(() -> service.setPluginFolder(emulator("10.9.0", ""), FolderKind.PUP, pinup.getAbsolutePath()))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("Start VPX once");
    assertThat(Files.readString(legacy.toPath())).isEqualTo("[Plugin.PUP]\nPUPFolder =\n");

    GameEmulator vpx108 = emulator("10.8.1.3788", "");
    assertThat(service.check(vpx108).getIni().isCreated()).isTrue();
    service.setPluginFolder(vpx108, FolderKind.PUP, pinup.getAbsolutePath());
    assertThat(Files.readString(legacy.toPath())).contains(pinup.getAbsolutePath());
  }

  @Test
  void savePriorities_onlyGivenValues() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Backglass]\nBackglassOutput = 1\nPriority.PUP = 5\nPriority.B2S = 5\n\n"
        + "[ScoreView]\nScoreViewOutput = 1\nPriority.Nixie = 40\n");
    GameEmulator emulator = emulator("10.9.0", "");

    service.savePriorities(emulator, java.util.Map.of(VpxSettingsCheck.DisplayWindow.Backglass, java.util.Map.of("B2S", 100),
        VpxSettingsCheck.DisplayWindow.Topper, java.util.Map.of("PUP", 7)));

    String text = Files.readString(ini.toPath());
    assertThat(text).contains("Priority.PUP = 5\nPriority.B2S = 100\n").contains("Priority.Nixie = 40\n").contains("[Topper]\nPriority.PUP = 7");
    assertThat(display(service.check(emulator), VpxSettingsCheck.DisplayWindow.Backglass).getFindings()).isEmpty();
  }

  @Test
  void savePriorities_invalidValuesWriteNothing() throws Exception {
    String text = "[Backglass]\nBackglassOutput = 1\n";
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", text);
    GameEmulator emulator = emulator("10.9.0", "");

    // B2S does not render on the topper
    assertThatThrownBy(() -> service.savePriorities(emulator, java.util.Map.of(VpxSettingsCheck.DisplayWindow.Backglass, java.util.Map.of("B2S", 10),
        VpxSettingsCheck.DisplayWindow.Topper, java.util.Map.of("B2S", 10)))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.savePriorities(emulator, java.util.Map.of(VpxSettingsCheck.DisplayWindow.Backglass, java.util.Map.of("B2S", 101))))
        .isInstanceOf(IllegalArgumentException.class);
    vpxRunning = true;
    assertThatThrownBy(() -> service.savePriorities(emulator, java.util.Map.of(VpxSettingsCheck.DisplayWindow.Backglass, java.util.Map.of("B2S", 10))))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("VPX is running");
    assertThat(Files.readString(ini.toPath())).isEqualTo(text);
  }

  @Test
  void scoreView_b2sBeforeNixie() {
    assertThat(scoreView("10", "9").hasB2SBeforeNixie()).isTrue();
    // Nixie registers first, so it wins ties
    assertThat(scoreView("0", "0").hasB2SBeforeNixie()).isFalse();
    assertThat(scoreView("20", "30").hasB2SBeforeNixie()).isFalse();
    // removed renderers
    assertThat(scoreView("0", "-1").hasB2SBeforeNixie()).isTrue();
    assertThat(scoreView("-1", "-1").hasB2SBeforeNixie()).isFalse();
    // Nixie is off
    assertThat(VpxSettingsCheckService.checkDisplay(java.util.Map.of("scoreview", java.util.Map.of("scoreviewoutput", "1"),
        "plugin.nixie", java.util.Map.of("enable", "0")), "10.9.0", VpxSettingsCheck.DisplayWindow.ScoreView).hasB2SBeforeNixie()).isTrue();
  }

  @Test
  void theLegacyPluginHasItsOwnRenderers() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[ScoreView]\nScoreViewOutput = 2\nPriority.PUP = 1\nPriority.Nixie = 5\nPriority.B2S = 9\n"
        + "[Plugin.B2S]\nEnable = 0\n[Plugin.B2SLegacy]\nEnable = 1\n");
    GameEmulator emulator = emulator("10.9.0", "");

    assertThat(service.prioritizeB2SOnScoreView(emulator)).isTrue();
    assertThat(Files.readString(ini.toPath())).contains("Priority.Nixie = 5\nPriority.B2S = 9\n", "Priority.B2SLegacyDMD = 6");
    assertThat(service.prioritizeB2SOnScoreView(emulator)).isFalse();

    service.savePriorities(emulator, java.util.Map.of(VpxSettingsCheck.DisplayWindow.Backglass, java.util.Map.of("B2S", 12)));
    assertThat(Files.readString(ini.toPath())).contains("Priority.B2SLegacy = 12");
    assertThat(VpxSettingsCheckService.checkDisplay(de.mephisto.vpin.server.achievements.scoreserver.VpxIni.readValues(ini), "10.9.0", VpxSettingsCheck.DisplayWindow.Backglass)
        .getRenderers()).filteredOn(r -> "B2S".equals(r.getId())).extracting(VpxSettingsCheck.RendererPriority::getPriority).containsExactly(12);
  }

  private static VpxSettingsCheck.DisplayCheck scoreView(String b2s, String nixie) {
    return VpxSettingsCheckService.checkDisplay(java.util.Map.of("scoreview",
        java.util.Map.of("scoreviewoutput", "1", "priority.b2s", b2s, "priority.nixie", nixie)), "10.9.0", VpxSettingsCheck.DisplayWindow.ScoreView);
  }

  @Test
  void prioritizeB2SOnScoreView_tieGetsRecommendedOrder() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[ScoreView]\nScoreViewOutput = 2\nPriority.Nixie = 0\nPriority.PUP = 0\nPriority.B2S = 0\n");
    GameEmulator emulator = emulator("10.9.0", "");

    assertThat(service.prioritizeB2SOnScoreView(emulator)).isTrue();
    assertThat(Files.readString(ini.toPath())).contains("Priority.Nixie = 10\nPriority.PUP = 30\nPriority.B2S = 20\n");
    assertThat(display(service.check(emulator), VpxSettingsCheck.DisplayWindow.ScoreView).getFindings()).isEmpty();
    assertThat(service.prioritizeB2SOnScoreView(emulator)).isFalse();
  }

  @Test
  void prioritiesAreNotChangedWhileVpxIsRunning() throws Exception {
    String text = "[Backglass]\nBackglassOutput = 1\n\n[ScoreView]\nScoreViewOutput = 1\nPriority.Nixie = 40\nPriority.B2S = 20\n";
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", text);
    GameEmulator emulator = emulator("10.9.0", "");
    vpxRunning = true;

    assertThatThrownBy(() -> service.prioritizeB2SOnScoreView(emulator)).isInstanceOf(IllegalStateException.class).hasMessageContaining("VPX is running");
    assertThatThrownBy(() -> service.applyRecommendedPriorities(emulator)).isInstanceOf(IllegalStateException.class).hasMessageContaining("VPX is running");
    assertThat(Files.readString(ini.toPath())).isEqualTo(text);
  }

  @Test
  void prioritizeB2SOnScoreView_keepsOwnOrder() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[ScoreView]\nScoreViewOutput = 1\nPriority.Nixie = 40\nPriority.PUP = 50\nPriority.B2S = 20\n");

    assertThat(service.prioritizeB2SOnScoreView(emulator("10.9.0", ""))).isTrue();
    assertThat(Files.readString(ini.toPath())).contains("Priority.Nixie = 40\nPriority.PUP = 50\nPriority.B2S = 41\n");
  }

  @Test
  void rankScoreView_staysInTheRangeOfVpx() {
    VpxSettingsCheck.DisplayCheck display = scoreView("99", "100");
    assertThat(VpxSettingsCheckService.rankScoreView(display, "B2S", false)).isEqualTo(java.util.Map.of("B2S", 30, "Nixie", 20, "PUP", 10));
    // without a priority PUP is not the first one
    assertThat(VpxSettingsCheckService.rankScoreView(display, "PUP", false)).isEqualTo(java.util.Map.of("PUP", 30, "Nixie", 20, "B2S", 10));
  }

  @Test
  void fix_pupFolder() throws Exception {
    File ini = writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.PUP]\r\nEnable = 1\r\n\r\n[Player]\r\nFoo = 1\r\n");
    new File(pinup, "PUPVideos/afm").mkdirs();
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(pinup);
    GameEmulator emulator = emulator("10.9.0", "");

    assertThat(service.fix(emulator, Code.PUP_FOLDER_MISMATCH)).isFalse();
    assertThat(service.fix(emulator, Code.PUP_FOLDER_UNSET)).isTrue();
    assertThat(Files.readString(ini.toPath()))
        .isEqualTo("[Plugin.PUP]\r\nEnable = 1\r\nPUPFolder = " + pinup.getAbsolutePath() + "\r\n\r\n[Player]\r\nFoo = 1\r\n");
    assertThat(service.getEmulatorFindings(emulator)).isEmpty();

    File other = tempDir.resolve("Other").toFile();
    other.mkdirs();
    Files.writeString(ini.toPath(), "[Plugin.PUP]\nPUPFolder = " + other + "\n");
    assertThat(service.fix(emulator, Code.PUP_FOLDER_MISMATCH)).isTrue();
    assertThat(service.getEmulatorFindings(emulator)).isEmpty();
  }

  @Test
  void fix_withoutIni() {
    new File(pinup, "PUPVideos/afm").mkdirs();
    lenient().when(systemService.getPinupInstallationFolder()).thenReturn(pinup);
    assertThatThrownBy(() -> service.fix(emulator("10.9.0", ""), Code.PUP_FOLDER_UNSET)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void fix_pinMamePath_onlyWithRoms() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.PinMAME]\nPinMAMEPath = " + tempDir.resolve("Missing") + "\n");
    GameEmulator emulator = emulator("10.9.0", "");
    List<String> args = folder(service.check(emulator), FolderKind.PINMAME).getArgs();
    assertThat(args).hasSize(1);
    assertThat(VpxSettingsCheck.getFixDescription(Code.PINMAME_PATH_MISSING, args)).isNull();
    assertThatThrownBy(() -> service.fix(emulator, Code.PINMAME_PATH_MISSING)).isInstanceOf(IllegalStateException.class);

    new File(mame, "roms").mkdirs();
    args = folder(service.check(emulator), FolderKind.PINMAME).getArgs();
    assertThat(VpxSettingsCheck.getFixDescription(Code.PINMAME_PATH_MISSING, args))
        .isEqualTo("[Plugin.PinMAME] PinMAMEPath = " + mame.getAbsolutePath());
    assertThat(service.fix(emulator, Code.PINMAME_PATH_MISSING)).isTrue();
    assertThat(folder(service.check(emulator), FolderKind.PINMAME).getStatus()).isEqualTo(Severity.OK);
  }

  @Test
  void altSoundFolderName() throws Exception {
    File sounds = tempDir.resolve("sounds").toFile();
    sounds.mkdirs();
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.AltSound]\nFolder = " + sounds + "\n");
    assertThat(folder(service.check(emulator("10.9.0", "")), FolderKind.ALTSOUND).getCode()).isEqualTo(Code.ALTSOUND_FOLDER_NAME);

    File altSound = tempDir.resolve("altsound").toFile();
    altSound.mkdirs();
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "[Plugin.AltSound]\nFolder = " + altSound + "\n");
    assertThat(folder(service.check(emulator("10.9.0", "")), FolderKind.ALTSOUND).getCode()).isNull();
  }

  @Test
  void tables_altColorOfTheAlias() throws Exception {
    writeIni("appdata/VPinballX/10.9/VPinballX.ini", "");
    touch(new File(mame, "altcolor/tz_alias/pin2dmd.pal"));
    Game tz = game(3, "Twilight Zone", "Twilight Zone", "tz_94h");
    lenient().when(tz.getRomAlias()).thenReturn("tz_alias");
    assertThat(service.check(emulator("10.9.0", ""), List.of(tz)).getTables().getFindings())
        .extracting(VpxSettingsCheck.TableFinding::getCode).containsExactly(Code.SHARED_ALTCOLOR_UNUSED);

    touch(new File(tables, "Twilight Zone/vni/pinmame/tz_alias/pin2dmd.pal"));
    assertThat(service.check(emulator("10.9.0", ""), List.of(tz)).getTables().getFindings()).isEmpty();
  }
}
