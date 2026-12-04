package de.mephisto.vpin.server.dmd;

import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDataScore;
import de.mephisto.vpin.restclient.dmd.DMDAspectRatio;
import de.mephisto.vpin.restclient.dmd.DMDBackupData;
import de.mephisto.vpin.restclient.dmd.DMDDeviceIniConfiguration;
import de.mephisto.vpin.restclient.dmd.DMDInfo;
import de.mephisto.vpin.restclient.dmd.DMDInfoZone;
import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.dmd.DMDType;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.DefaultPictureService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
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
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the DMD positions with the real {@link DMDDeviceIniService} and a DmdDevice.ini in a temporary folder.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class DMDPositionServiceTest {
  private static final String INI = "; comment\n[virtualdmd]\nenabled = true\nuseregistry = false\nleft = 10\ntop = 20\nwidth = 512\nheight = 128\n\n[alphanumeric]\nenabled = true\n";
  private static final String TABLE = "\n[afm]\nvirtualdmd left = 7\nvirtualdmd top = 8\nvirtualdmd width = 400\nvirtualdmd height = 100\npin2dmd enabled = true\n";

  @Mock
  private GameService gameService;
  @Mock
  private BackglassService backglassService;
  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private VPinScreenService screenService;
  @Mock
  private PreferencesService preferenceService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @Mock
  private DefaultPictureService defaultPictureService;
  @InjectMocks
  private DMDPositionService service;

  @TempDir
  Path tempDir;

  private final DMDDeviceIniService iniService = new DMDDeviceIniService();
  private final EmulatorService emulatorService = mock(EmulatorService.class);
  private GameEmulator emulator;

  @BeforeEach
  void setup() {
    ReflectionTestUtils.setField(iniService, "vPinMameService", vPinMameService);
    ReflectionTestUtils.setField(iniService, "systemService", mock(SystemService.class));
    ReflectionTestUtils.setField(iniService, "emulatorService", emulatorService);
    ReflectionTestUtils.setField(service, "dmdDeviceIniService", iniService);

    emulator = emulator(1);
    FrontendPlayerDisplay display = new FrontendPlayerDisplay();
    display.setScreen(VPinScreen.BackGlass);
    display.setWidth(1920);
    display.setHeight(1080);
    when(screenService.getScreenResDisplays(any())).thenReturn(new ArrayList<>(List.of(display)));
    when(preferenceService.getJsonPreference(anyString())).thenReturn(new ServerSettings());
    VPinMameOptions options = new VPinMameOptions();
    options.setUseExternalDmd(true);
    when(vPinMameService.getOptions(anyString())).thenReturn(options);
    when(vPinMameService.saveDmdPosition(anyString(), any())).thenReturn(true);
  }

  private GameEmulator emulator(int id) {
    GameEmulator result = mock(GameEmulator.class);
    when(result.getId()).thenReturn(id);
    when(result.getMameFolder()).thenReturn(tempDir.toFile());
    when(emulatorService.getGameEmulator(id)).thenReturn(result);
    return result;
  }

  private Game game(String rom, String flexName) {
    Game game = mock(Game.class);
    when(game.getRom()).thenReturn(rom);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getGameFileName()).thenReturn("Table.vpx");
    if (flexName != null) {
      when(game.getDMDType()).thenReturn(DMDPackageTypes.FlexDMD);
      when(game.getDMDGameName()).thenReturn(flexName);
    }
    when(gameService.getGame(anyInt())).thenReturn(game);
    return game;
  }

  private void ini(String content) throws Exception {
    Files.writeString(tempDir.resolve("DmdDevice.ini"), content);
  }

  private String ini() throws Exception {
    return Files.readString(tempDir.resolve("DmdDevice.ini"));
  }

  private DMDInfo info(DMDType type, boolean local) {
    DMDInfo info = new DMDInfo();
    info.setDMDType(type);
    info.setLocallySaved(local);
    info.setZones(new ArrayList<>(List.of(new DMDInfoZone(VPinScreen.BackGlass, 1, 2, 300, 75))));
    return info;
  }

  // ---- store name ----

  @Test
  void testGameNameCleansing() {
    doTest("The Leprechaun King (Original 2019) ScottyWic 0.35", "The Leprechaun King (Original 2019) ScottyWic");
    doTest("Stranger Things - Stranger Edition (Original 2018) LoadedWeapon 3.01 VR", "Stranger Things - Stranger Edition (Original 2018) LoadedWeapon 3.01 VR");
    doTest("Bird Fly (Original 2022) Loloallo 0.9.0", "Bird Fly (Original 2022) Loloallo");
    doTest("Bird Fly (Original 2022) Loloallo 0.9.0-DOF", "Bird Fly (Original 2022) Loloallo");
  }

  private void doTest(String gameFileName, String expectedStoreName) {
    Game game = new Game();
    game.setDMDType(DMDPackageTypes.UltraDMD);
    game.setGameFileName(gameFileName + ".vpx");
    assertThat(iniService.getStoreName(game)).isEqualTo(expectedStoreName);
  }

  // ---- load ----

  @Test
  void load_keepsCustomSizes() throws Exception {
    ini(INI.replace("width = 512", "width = 490").replace("height = 128", "height = 100"));
    game("afm", null);

    DMDInfo info = service.getDMDInfo(1);

    assertThat(info.getAspectRatio()).isEqualTo(DMDAspectRatio.ratioOff);
    assertThat(info.getZones().getFirst().getWidth()).isEqualTo(490);
  }

  @Test
  void load_usesVirtualDmdWithoutBackglassScores() throws Exception {
    ini(INI);
    game("afm", null);

    assertThat(service.getDMDInfo(1).getDMDType()).isEqualTo(DMDType.VirtualDMD);
  }

  @Test
  void load_tablePositionWinsOverRegistry() throws Exception {
    ini(INI.replace("useregistry = false", "useregistry = true") + TABLE);
    game("afm", null);

    DMDInfo info = service.getDMDInfo(1);

    assertThat(info.getZones().getFirst().getX()).isEqualTo(7);
    verify(vPinMameService, never()).fillDmdPosition(any(), any());
  }

  @Test
  void load_ignoresEmptySizeOfOldRestores() throws Exception {
    ini(INI + "\n[afm]\nvirtualdmd left = 0\nvirtualdmd top = 0\nvirtualdmd width = 0\nvirtualdmd height = 0\n");
    game("afm", null);

    DMDInfo info = service.getDMDInfo(1);

    assertThat(info.isLocallySaved()).isFalse();
    assertThat(info.getZones().getFirst().getWidth()).isEqualTo(512);
  }

  @Test
  void load_unknownGame() {
    assertThatThrownBy(() -> service.getDMDInfo(99)).isInstanceOf(ResponseStatusException.class);
  }

  // ---- save ----

  @Test
  void save_locally_keepsCommentsAndOtherKeys() throws Exception {
    ini(INI + TABLE);
    game("afm", null);

    assertThat(service.saveDMDInfo(info(DMDType.VirtualDMD, true))).isTrue();

    assertThat(ini()).startsWith(INI).contains("pin2dmd enabled = true", "virtualdmd left = 1\n", "virtualdmd width = 300\n", "alphanumeric enabled = false")
        .doesNotContain("virtualdmd left = 7");
  }

  @Test
  void save_globally_removesTablePosition() throws Exception {
    ini(INI + TABLE);
    game("afm", null);

    service.saveDMDInfo(info(DMDType.VirtualDMD, false));

    assertThat(ini()).contains("\nleft = 1\n", "\nwidth = 300\n").doesNotContain("virtualdmd left");
  }

  @Test
  void save_registry_withoutRom_keepsTheFile() throws Exception {
    String content = INI.replace("useregistry = false", "useregistry = true");
    ini(content + TABLE);
    game(null, "FlexTable");
    DMDInfo info = info(DMDType.VirtualDMD, true);
    info.setScalerMode("doubler");

    assertThat(service.saveDMDInfo(info)).isTrue();

    assertThat(ini()).startsWith(content + TABLE).contains("[FlexTable]", "scalermode = doubler");
    verify(vPinMameService).saveDmdPosition(eq("FlexTable"), any());
  }

  @Test
  void save_withoutRomAndName_failsAndKeepsTheFile() throws Exception {
    for (String registry : List.of("true", "false")) {
      for (String rom : new String[]{null, ""}) {
        String content = INI.replace("useregistry = false", "useregistry = " + registry);
        ini(content);
        game(rom, null);

        assertThatThrownBy(() -> service.saveDMDInfo(info(DMDType.VirtualDMD, true))).isInstanceOf(ResponseStatusException.class);
        assertThat(ini()).isEqualTo(content);
      }
    }
  }

  @Test
  void save_withoutIni_failsAndKeepsMameOptions() {
    game("afm", null);

    assertThatThrownBy(() -> service.saveDMDInfo(info(DMDType.VirtualDMD, true))).isInstanceOf(ResponseStatusException.class);
    verify(vPinMameService, never()).saveOptions(any());
  }

  @Test
  void save_noDmd_worksForFlexTables() throws Exception {
    ini(INI);
    game("flexrom", "FlexTable");
    DMDInfo info = info(DMDType.NoDMD, true);
    info.setDisableViaIni(true);

    service.saveDMDInfo(info);

    assertThat(service.getDMDInfo(1).getDMDType()).isEqualTo(DMDType.NoDMD);
  }

  @Test
  void save_virtualDmd_showsHiddenBackglassScores() throws Exception {
    ini(INI);
    Game game = game("afm", null);
    DirectB2SDataScore score = new DirectB2SDataScore();
    DirectB2SData data = mock(DirectB2SData.class);
    when(data.getNbScores()).thenReturn(1);
    when(data.getScores()).thenReturn(List.of(score));
    when(backglassService.getDirectB2SData(game)).thenReturn(data);

    service.saveDMDInfo(info(DMDType.VirtualDMD, true));
    verify(backglassService, never()).upddateScoresDisplayState(any(), eq(false));

    score.setDisplayState(1);
    service.saveDMDInfo(info(DMDType.VirtualDMD, true));
    verify(backglassService).upddateScoresDisplayState(game, false);
  }

  @Test
  void save_keepsChangesOfOtherEmulatorsAndPrograms() throws Exception {
    ini(INI);
    service.getDMDInfo(game("first", null).getId());
    emulator = emulator(2);
    iniService.disableDMDInIni(game("second", null));
    ini(ini() + "\n[edited]\nvirtualdmd left = 5\n");
    emulator = emulator(1);

    iniService.disableDMDInIni(game("first", null));

    assertThat(ini()).contains("[first]", "[second]", "[edited]");
  }

  // ---- preferences ----

  @Test
  void preferences_onlyWriteChanges() throws Exception {
    ini(INI);
    DMDDeviceIniConfiguration config = iniService.getDmdDeviceIni(emulator);
    iniService.save(config);
    assertThat(ini()).isEqualTo(INI);

    config.setUseRegistry(true);
    assertThat(iniService.save(config).isUseRegistry()).isTrue();
    assertThat(ini()).isEqualTo(INI.replace("useregistry = false", "useregistry = true"));
  }

  // ---- backup and delete ----

  @Test
  void backup_andRestore() throws Exception {
    ini(INI + TABLE);
    assertThat(iniService.getBackupData(game("other", null))).isNull();

    DMDBackupData data = iniService.getBackupData(game("afm", null));
    assertThat(data.getWidth()).isEqualTo(400);

    ini(INI);
    iniService.restore(game("afm", null), new DMDBackupData());
    assertThat(ini()).isEqualTo(INI);
    iniService.restore(game("afm", null), data);
    assertThat(ini()).contains("virtualdmd left = 7", "virtualdmd width = 400");
  }

  @Test
  void deleteEntry_removesTheSectionOfTheTable() throws Exception {
    ini(INI + "\n[FlexTable]\nvirtualdmd left = 7\n");

    assertThat(iniService.deleteEntry(game("flexrom", "FlexTable"))).isTrue();

    assertThat(ini()).contains("; comment", "[virtualdmd]").doesNotContain("FlexTable");
  }

  // ---- ini lookup ----

  @Test
  void iniFile_ofTheEmulatorOrTheSharedFolder() throws Exception {
    ini(INI);
    File own = tempDir.resolve("DmdDevice.ini").toFile();
    File shared = Files.writeString(tempDir.resolve("shared.ini"), INI).toFile();
    when(vPinMameService.getDmdDeviceIni()).thenReturn(shared);
    GameEmulator other = emulator(2);
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator, other));

    assertThat(iniService.getDmdDeviceIniFile(1)).isEqualTo(own);
    assertThat(iniService.getDmdDeviceIniFile(0)).isEqualTo(shared);
    assertThat(iniService.getDmdDeviceIniFile(99)).isEqualTo(shared);
    assertThat(iniService.getDmdDeviceIniFiles()).containsExactly(shared, own);
  }

  // ---- component summary ----

  @Test
  void summary_listsPlugins() throws Exception {
    ini("[global]\nplugin.0.path = C:\\a.dll\nplugin.0.passthrough = false\nplugin.1.path64 = C:\\b.dll\n");

    var entries = FreezySummarizer.summarizeFreezy(new File(tempDir.toFile(), "DmdDevice.ini")).getEntries();

    assertThat(entries).anyMatch(e -> "C:\\a.dll".equals(e.getValue())).anyMatch(e -> "C:\\b.dll".equals(e.getValue()));
  }
}
