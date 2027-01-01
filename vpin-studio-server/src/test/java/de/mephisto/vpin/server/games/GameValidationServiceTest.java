package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.altcolor.AltColor;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameScoreValidation;
import de.mephisto.vpin.restclient.highscores.HighscoreFiles;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.validation.GameValidationCode;
import de.mephisto.vpin.restclient.validation.IgnoredValidationSettings;
import de.mephisto.vpin.restclient.validation.ValidationSettings;
import de.mephisto.vpin.restclient.games.LegacyAssetType;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.HighscoreResolver;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.RomSetService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import static de.mephisto.vpin.restclient.validation.GameValidationCode.*;
import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class GameValidationServiceTest {

  @Mock
  private PreferencesService preferencesService;
  @Mock
  private AltSoundService altSoundService;
  @Mock
  private AltColorService altColorService;
  @Mock
  private PupPacksService pupPacksService;
  @Mock
  private de.mephisto.vpin.server.puppack.PupDmdService pupDmdService;
  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private SystemService systemService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private HighscoreResolver highscoreResolver;
  @Mock
  private VPinMameRomAliasService VPinMameRomAliasService;
  @Mock
  private GameDetailsRepositoryService gameDetailsRepositoryService;
  @Mock
  private VpsService vpsService;
  @Mock
  private VPRegService vpRegService;
  @Mock
  private VPXService vpxService;
  @Mock
  private MusicService musicService;
  @Mock
  private FolderLookupService folderLookupService;
  @Mock
  private DOFLinxService dofLinxService;
  @Mock
  private VpxSettingsService vpxSettingsService;
  @Mock
  private LegacyAssetsService legacyAssetsService;
  @Mock
  private de.mephisto.vpin.server.vpmu.VpmuScriptService vpmuScriptService;
  @Mock
  private de.mephisto.vpin.server.vpx.NixieLayoutService nixieLayoutService;

  @InjectMocks
  private GameValidationService service;

  @BeforeEach
  void setUp() throws Exception {
    setField("frontend", new Frontend());
    setField("validationSettings", new ValidationSettings());
    setField("ignoredValidationSettings", new IgnoredValidationSettings());
  }

  @AfterEach
  void tearDown() {
    Features.VPINMAME_OPTIONS = true;
  }

  private void setField(String name, Object value) throws Exception {
    Field f = GameValidationService.class.getDeclaredField(name);
    f.setAccessible(true);
    f.set(service, value);
  }

  // ---- hasMissingAssets ----

  @Test
  void hasMissingAssets_returnsFalse_whenStatesEmpty() {
    assertFalse(service.hasMissingAssets(Collections.emptyList()));
  }

  @Test
  void hasMissingAssets_returnsTrue_whenContainsNoAudioCode() {
    ValidationState state = new ValidationState();
    state.setCode(CODE_NO_AUDIO);
    assertTrue(service.hasMissingAssets(List.of(state)));
  }

  @Test
  void hasMissingAssets_returnsTrue_whenContainsNoWheelImageCode() {
    ValidationState state = new ValidationState();
    state.setCode(CODE_NO_WHEEL_IMAGE);
    assertTrue(service.hasMissingAssets(List.of(state)));
  }

  @Test
  void hasMissingAssets_returnsFalse_whenContainsUnrelatedCode() {
    ValidationState state = new ValidationState();
    state.setCode(CODE_NO_ROM);
    assertFalse(service.hasMissingAssets(List.of(state)));
  }

  // ---- media in Standalone mode ----

  private boolean isMediaMissing(String version, File... media) {
    boolean standalone = Features.IS_STANDALONE;
    Features.IS_STANDALONE = true;
    try {
      GameEmulator emulator = mock(GameEmulator.class);
      when(emulator.getEmulatorVersion()).thenReturn(version);
      Game game = mock(Game.class);
      when(game.isVpxGame()).thenReturn(true);
      when(game.getEmulator()).thenReturn(emulator);
      lenient().when(game.getIgnoredValidations()).thenReturn(new ArrayList<>());
      lenient().when(frontendService.getMediaFiles(any(), any())).thenReturn(List.of(media));
      Frontend frontend = new Frontend();
      frontend.setIgnoredValidations(List.of(CODE_NO_AUDIO, CODE_NO_AUDIO_LAUNCH, CODE_NO_APRON, CODE_NO_INFO, CODE_NO_HELP,
          CODE_NO_TOPPER, CODE_NO_DMD, CODE_NO_PLAYFIELD, CODE_NO_LOADING, CODE_NO_OTHER2, CODE_NO_LOGO));
      setField("frontend", frontend);
      return service.hasMissingScreenAssets(game);
    }
    catch (Exception e) {
      throw new IllegalStateException(e);
    }
    finally {
      Features.IS_STANDALONE = standalone;
    }
  }

  @Test
  void standaloneMedia_isOnlyCheckedForVpx109() {
    assertTrue(isMediaMissing("10.9.0"));
    assertFalse(isMediaMissing("10.8.0"));
  }

  @Test
  void standaloneMedia_acceptsWebpCapturesOfVpx() {
    assertFalse(isMediaMissing("10.9.0", new File("(Backglass) Twister.webp")));
  }

  // ---- validateAltSound ----

  @Test
  void validateAltSound_returnsEmpty_whenAltSoundNotAvailable() {
    Game game = mock(Game.class);
    when(game.isAltSoundAvailable()).thenReturn(false);

    List<ValidationState> result = service.validateAltSound(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void validateAltSound_addsNotEnabledCode_whenAltSoundAvailableButModeIsZero() {
    Game game = mock(Game.class);
    when(game.isAltSoundAvailable()).thenReturn(true);
    when(game.getIgnoredValidations()).thenReturn(new ArrayList<>());
    when(altSoundService.getAltSoundMode(game)).thenReturn(0);

    List<ValidationState> result = service.validateAltSound(game);

    assertEquals(1, result.size());
    assertEquals(CODE_ALT_SOUND_NOT_ENABLED, result.get(0).getCode());
  }

  @Test
  void validateAltSound_returnsEmpty_whenAltSoundAvailableAndModePositive() {
    Game game = mock(Game.class);
    when(game.isAltSoundAvailable()).thenReturn(true);
    when(game.getIgnoredValidations()).thenReturn(new ArrayList<>());
    when(altSoundService.getAltSoundMode(game)).thenReturn(1);

    // CODE_ALT_SOUND_FILE_MISSING is ignored by default in IgnoredValidationSettings
    List<ValidationState> result = service.validateAltSound(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void validateAltSound_reportsInvalidCsvLines() {
    Game game = mock(Game.class);
    when(game.isAltSoundAvailable()).thenReturn(true);
    when(game.getIgnoredValidations()).thenReturn(new ArrayList<>());
    when(altSoundService.getAltSoundMode(game)).thenReturn(1);
    List<String> options = List.of("UNKNOWN_TYPE", "g-sound.csv", "371", "drain,OGG_Convertis,50.0,1,a.ogg", "8");
    when(altSoundService.getInvalidRowOptions(game)).thenReturn(options);

    List<ValidationState> result = service.validateAltSound(game);

    assertEquals(1, result.size());
    assertEquals(CODE_ALT_SOUND_INVALID_ROWS, result.getFirst().getCode());
    assertEquals(options, result.getFirst().getOptions());
  }

  // ---- VPinMAME options, which only exist in the Windows registry ----

  private Game vpinMameGame() {
    Game game = mock(Game.class);
    lenient().when(game.getRom()).thenReturn("rom");
    lenient().when(game.isVpxGame()).thenReturn(true);
    lenient().when(game.getIgnoredValidations()).thenReturn(new ArrayList<>());
    lenient().when(game.getAltColorType()).thenReturn(AltColorTypes.serum);

    AltColor altColor = new AltColor();
    altColor.setAltColorType(AltColorTypes.serum);
    altColor.setFiles(List.of("rom.cRZ"));
    lenient().when(altColorService.getAltColor(game)).thenReturn(altColor);

    // what the registry yields without one: every option off
    lenient().when(vPinMameService.getOptions(anyString())).thenReturn(new VPinMameOptions());
    lenient().when(altSoundService.getAltSoundMode(game)).thenReturn(0);
    return game;
  }

  private static boolean hasCode(List<ValidationState> states, int code) {
    return states.stream().anyMatch(s -> s.getCode() == code);
  }

  @Test
  void vpinMameOptionChecks_fire_whenOptionsAreOff() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    Game game = vpinMameGame();
    when(game.isAltSoundAvailable()).thenReturn(true);

    assertTrue(hasCode(service.validateAltSound(game), CODE_ALT_SOUND_NOT_ENABLED));
    List<ValidationState> altColor = service.validateAltColor(game);
    assertTrue(hasCode(altColor, CODE_ALT_COLOR_COLORIZE_DMD_ENABLED));
    assertTrue(hasCode(altColor, CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED));

    when(game.isAltSoundAvailable()).thenReturn(false);
    assertTrue(hasCode(service.validateForceStereo(game), CODE_FORCE_STEREO));
  }

  @Test
  void vpinMameOptionChecks_skipped_withoutRegistry() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    Features.VPINMAME_OPTIONS = false;
    Game game = vpinMameGame();
    when(game.isAltSoundAvailable()).thenReturn(true);

    assertFalse(hasCode(service.validateAltSound(game), CODE_ALT_SOUND_NOT_ENABLED));
    List<ValidationState> altColor = service.validateAltColor(game);
    assertFalse(hasCode(altColor, CODE_ALT_COLOR_COLORIZE_DMD_ENABLED));
    assertFalse(hasCode(altColor, CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED));

    lenient().when(game.isAltSoundAvailable()).thenReturn(false);
    assertFalse(hasCode(service.validateForceStereo(game), CODE_FORCE_STEREO));
  }

  @Test
  void fileChecks_stillFire_withoutRegistry() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    Features.VPINMAME_OPTIONS = false;
    Game game = vpinMameGame();
    when(game.isAltSoundAvailable()).thenReturn(true);
    AltSound altSound = mock(AltSound.class);
    when(altSound.isMissingAudioFiles()).thenReturn(true);
    when(altSoundService.getAltSound(game)).thenReturn(altSound);
    altColorService.getAltColor(game).setFiles(new ArrayList<>());

    assertTrue(hasCode(service.validateAltSound(game), CODE_ALT_SOUND_FILE_MISSING));
    assertTrue(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_FILES_MISSING));
  }

  // ---- disabled B2S server ----

  @Test
  void disabledB2SServer_isNotReportedForTheB2SPlugin() throws Exception {
    Frontend frontend = new Frontend();
    frontend.setIgnoredValidations(java.util.stream.IntStream.range(0, 2000).boxed().filter(code -> code != CODE_BACKGLASS_AND_BACKGLASSES_DISABLED).toList());
    setField("frontend", frontend);
    lenient().when(vpxService.isForceDisableB2S(any())).thenReturn(true);

    Game legacy = serumGameOn("10.8.0");
    lenient().when(legacy.getDirectB2SPath()).thenReturn("table.directb2s");
    assertEquals(List.of(CODE_BACKGLASS_AND_BACKGLASSES_DISABLED), service.validate(legacy, true).stream().map(ValidationState::getCode).toList());

    Game plugin = serumGameOn("10.9.0");
    lenient().when(plugin.getDirectB2SPath()).thenReturn("table.directb2s");
    assertTrue(service.validate(plugin, true).isEmpty());

    // controller.vbs starts the B2S server then
    lenient().when(vpxSettingsService.isPluginEnabled(plugin.getEmulator(), "B2S")).thenReturn(false);
    assertFalse(service.validate(plugin, true).isEmpty());
  }

  // ---- Serum .cROMc for VPX 10.9 ----

  private Game serumGameOn(String vpxVersion) {
    Game game = vpinMameGame();
    GameEmulator emulator = mock(GameEmulator.class);
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getEmulatorVersion()).thenReturn(vpxVersion);
    lenient().when(game.getEmulator()).thenReturn(emulator);
    lenient().when(vpxSettingsService.isPluginEnabled(eq(emulator), anyString())).thenReturn(true);
    // not part of VPX
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(false);
    lenient().when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(false);
    return game;
  }

  @Test
  void serumCRZ_onVpx109_needsCROMc() {
    Game game = serumGameOn("10.9.0.1234");

    List<ValidationState> result = service.validateAltColor(game);

    assertTrue(hasCode(result, CODE_ALT_COLOR_SERUM_CROMC_REQUIRED));
    assertEquals("rom.cROMc", result.stream().filter(s -> s.getCode() == CODE_ALT_COLOR_SERUM_CROMC_REQUIRED).findFirst().orElseThrow().getOption());
  }

  @Test
  void serumCRZ_thatCanBeConverted_hasTheOption() {
    Game game = serumGameOn("10.9.0.1234");
    when(altColorService.isSerumFileConvertible(game)).thenReturn(true);

    ValidationState state = service.validateAltColor(game).stream().filter(s -> s.getCode() == CODE_ALT_COLOR_SERUM_CROMC_REQUIRED).findFirst().orElseThrow();
    assertEquals(List.of("rom.cROMc", OPTION_SERUM_CONVERTIBLE), state.getOptions());
  }

  @Test
  void serumCRZ_onVpx108_isFine() {
    Game game = serumGameOn("10.8.1.3000");

    assertFalse(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_SERUM_CROMC_REQUIRED));
  }

  @Test
  void serumCRZ_withSerumPluginOff_isFine() {
    Game game = serumGameOn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "Serum")).thenReturn(false);

    assertFalse(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_SERUM_CROMC_REQUIRED));
  }

  @Test
  void cROMc_onVpx109_isFine() {
    Game game = serumGameOn("10.9.0");
    when(game.getAltColorType()).thenReturn(AltColorTypes.cROMc);
    AltColor altColor = new AltColor();
    altColor.setAltColorType(AltColorTypes.cROMc);
    altColor.setFiles(List.of("rom.cROMc"));
    when(altColorService.getAltColor(game)).thenReturn(altColor);

    assertFalse(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_SERUM_CROMC_REQUIRED));
  }

  private Game serumV1GameOn(String vpxVersion) {
    Game game = serumGameOn(vpxVersion);
    lenient().when(game.getAltColorType()).thenReturn(AltColorTypes.cROMc);
    AltColor altColor = new AltColor();
    altColor.setAltColorType(AltColorTypes.cROMc);
    altColor.setFiles(List.of("rom.cROMc"));
    lenient().when(altColorService.getAltColor(game)).thenReturn(altColor);
    lenient().when(altColorService.isSerumV1(game)).thenReturn(true);
    return game;
  }

  @Test
  void serumV1_onVpx109_isReported() {
    Game game = serumV1GameOn("10.9.0");
    lenient().when(game.isVpxGame()).thenReturn(true);

    List<ValidationState> result = service.validateAltColor(game);
    assertEquals("rom.cROMc", result.stream().filter(s -> s.getCode() == CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED).findFirst().orElseThrow().getOption());
    assertTrue(service.getUnusedAssets(game).contains(AssetType.ALT_COLOR));

    when(altColorService.isSerumV1(game)).thenReturn(false);
    assertFalse(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED));
    assertFalse(service.getUnusedAssets(game).contains(AssetType.ALT_COLOR));
  }

  @Test
  void serumV1_withoutTheSerumPlugin_isFine() {
    assertFalse(hasCode(service.validateAltColor(serumV1GameOn("10.8.1.3000")), CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED));

    Game game = serumV1GameOn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "Serum")).thenReturn(false);
    assertFalse(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED));
  }

  // ---- VPinMAME checks, not used by the plugins of VPX 10.9 ----

  private void assertVPinMameColorChecks(Game game, boolean expected) {
    List<ValidationState> result = service.validateAltColor(game);
    assertEquals(expected, hasCode(result, CODE_ALT_COLOR_COLORIZE_DMD_ENABLED));
    assertEquals(expected, hasCode(result, CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED));
    assertEquals(expected, hasCode(result, CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING));
  }

  @Test
  void vpinMameColorChecks_fire_onVpx108() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    assertVPinMameColorChecks(serumGameOn("10.8.1.3000"), true);
  }

  @Test
  void vpinMameColorChecks_skipped_onVpx109() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    assertVPinMameColorChecks(serumGameOn("10.9.0"), false);
  }

  @Test
  void vpinMameColorChecks_fire_onVpx109_withPinMamePluginOff() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    Game game = serumGameOn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "PinMAME")).thenReturn(false);
    assertVPinMameColorChecks(game, true);
  }

  private void assertVPinMameSoundChecks(Game game, boolean expected) {
    when(game.isAltSoundAvailable()).thenReturn(true);
    assertEquals(expected, hasCode(service.validateAltSound(game), CODE_ALT_SOUND_NOT_ENABLED));
    when(game.isAltSoundAvailable()).thenReturn(false);
    assertEquals(expected, hasCode(service.validateForceStereo(game), CODE_FORCE_STEREO));
  }

  @Test
  void vpinMameSoundChecks_fire_onVpx108() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    assertVPinMameSoundChecks(serumGameOn("10.8.1.3000"), true);
  }

  @Test
  void vpinMameSoundChecks_skipped_onVpx109() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    assertVPinMameSoundChecks(serumGameOn("10.9.0"), false);
  }

  @Test
  void vpinMameSoundChecks_fire_onVpx109_withPinMamePluginOff() throws Exception {
    setField("ignoredValidationSettings", noIgnoredValidations());
    Game game = serumGameOn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "PinMAME")).thenReturn(false);
    assertVPinMameSoundChecks(game, true);
  }

  // ---- not supported by VPX 10.9 ----

  @Test
  void vpx109Issues_nvOffset() throws Exception {
    Game game = serumGameOn("10.9.0.1234");
    when(game.getNvOffset()).thenReturn(2);
    assertEquals(List.of("NVOFFSET:2"), service.getVpx109Issues(game));

    // the legacy VPinMAME supports it
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "PinMAME")).thenReturn(false);
    assertTrue(service.getVpx109Issues(game).isEmpty());
  }

  @Test
  void vpx109Issues(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
    Game game = serumGameOn("10.9.0.1234");
    java.io.File backglass = java.nio.file.Files.writeString(dir.resolve("Table.B2SPro"), "").toFile();
    java.io.File res = java.nio.file.Files.writeString(dir.resolve("Table.res"), "").toFile();
    when(game.getAltColorType()).thenReturn(AltColorTypes.pac);
    when(game.getDirectB2SFile()).thenReturn(backglass);
    when(game.getResFile()).thenReturn(res);
    when(game.isVpinSpa()).thenReturn(true);
    lenient().when(vPinMameService.getSoundMode(any(String[].class))).thenReturn(2);

    assertEquals(List.of("PAC", "B2SPRO", "PINSOUND", "VPINSPA", "RES_FILE"), service.getVpx109Issues(game));

    when(game.isVpxGame()).thenReturn(true);
    when(game.getDirectB2SPath()).thenReturn(backglass.getAbsolutePath());
    when(game.getResPath()).thenReturn(res.getAbsolutePath());
    assertEquals(List.of(AssetType.ALT_COLOR, AssetType.DIRECTB2S, AssetType.RES), service.getUnusedAssets(game));

    // the B2S Pro plugin replaces the B2S plugin
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "B2SPro")).thenReturn(true);
    assertEquals(List.of("PAC", "BACKGLASS_PLUGIN_CONFLICT", "PINSOUND", "VPINSPA", "RES_FILE"), service.getVpx109Issues(game));
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "B2S")).thenReturn(false);
    assertEquals(List.of("PAC", "PINSOUND", "VPINSPA", "RES_FILE"), service.getVpx109Issues(game));
    assertEquals(List.of(AssetType.ALT_COLOR, AssetType.RES), service.getUnusedAssets(game));
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "B2SPro")).thenReturn(false);
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "B2SLegacy")).thenReturn(false);

    // the table ini disables the plugins: the legacy components are used
    java.io.File ini = java.nio.file.Files.writeString(dir.resolve("Table.ini"), "[Plugin.PinMAME]\nEnable = 0\n[Plugin.B2S]\nEnable = 0\n").toFile();
    when(game.getEffectiveIniFile()).thenReturn(ini);
    assertEquals(List.of("VPINSPA"), service.getVpx109Issues(game));
    assertTrue(service.getUnusedAssets(game).isEmpty());
  }

  @Test
  void vpx109Issues_vpmu() {
    Game game = serumGameOn("10.9.0.1234");
    when(game.getRom()).thenReturn("godzilla_117h");
    when(game.getPupPackName()).thenReturn(null);
    assertTrue(service.getVpx109Issues(game).isEmpty());

    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "VPMU")).thenReturn(false);
    when(vpmuScriptService.getOldScript(game)).thenReturn("spike2.vbs");
    when(nixieLayoutService.getDisplayWithoutLayout(game.getEmulator(), game)).thenReturn(new de.mephisto.vpin.server.vpx.VideoDisplays.VideoDisplay(1360, 768, false));
    assertEquals(List.of("VPMU_PLUGIN_MISSING", "VPMU_OLD_SCRIPT:spike2.vbs", "VPMU_NO_LAYOUT:1360x768"), service.getVpx109Issues(game));
    when(vpxSettingsService.isPluginFolderInstalled(game.getEmulator(), "VPMU")).thenReturn(true);
    assertEquals("VPMU_PLUGIN_DISABLED", service.getVpx109Issues(game).getFirst());

    // played by PinMAME
    when(game.getRom()).thenReturn("gbust_117h");
    assertTrue(service.getVpx109Issues(game).isEmpty());
    // an original that is named like another version
    when(game.getRom()).thenReturn("godzilla_999");
    lenient().when(game.isRomRequired()).thenReturn(false);
    assertTrue(service.getVpx109Issues(game).isEmpty());
  }

  @Test
  void vpx109Issues_noneOnVpx108() {
    Game game = serumGameOn("10.8.1.3000");
    lenient().when(game.getAltColorType()).thenReturn(AltColorTypes.pac);
    lenient().when(game.isVpinSpa()).thenReturn(true);

    assertTrue(service.getVpx109Issues(game).isEmpty());
  }

  private static IgnoredValidationSettings noIgnoredValidations() {
    IgnoredValidationSettings settings = new IgnoredValidationSettings();
    settings.setIgnoredValidators(new HashMap<>());
    return settings;
  }

  // ---- validateHighscoreStatus ----

  @Test
  void highscoreStatus_searchesTheRomForTheTable() {
    Game game = mock(Game.class);
    when(game.isRomRequired()).thenReturn(true);
    GameDetails details = new GameDetails();
    details.setRomName("rom");
    TableDetails tableDetails = new TableDetails();
    when(highscoreService.getHighscoreFiles(game)).thenReturn(new HighscoreFiles());
    ServerSettings settings = new ServerSettings();

    assertEquals(GameScoreValidation.STATUS_ROM_NOT_FOUND,
        service.validateHighscoreStatus(game, details, tableDetails, FrontendType.Popper, settings).getRomStatus());

    when(vPinMameService.isRomExists(game, "rom")).thenReturn(true);
    assertNotEquals(GameScoreValidation.STATUS_ROM_NOT_FOUND,
        service.validateHighscoreStatus(game, details, tableDetails, FrontendType.Popper, settings).getRomStatus());

    // the name edited in the dialog is an alias
    tableDetails.setRomName("alias");
    when(VPinMameRomAliasService.getRomForAlias(any(), any(), eq("alias"))).thenReturn("rom");
    assertNotEquals(GameScoreValidation.STATUS_ROM_NOT_FOUND,
        service.validateHighscoreStatus(game, details, tableDetails, FrontendType.Popper, settings).getRomStatus());
  }

  // ---- validatePupPack ----

  @Test
  void validatePupPack_returnsEmpty_whenScanActive() {
    Game game = mock(Game.class);
    when(pupPacksService.isScanActive()).thenReturn(true);

    List<ValidationState> result = service.validatePupPack(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void validatePupPack_addsDisabledCode_whenNob2sAndPupPackDisabled() {
    Game game = mock(Game.class);
    when(game.getDirectB2SPath()).thenReturn(null);
    when(pupPacksService.isScanActive()).thenReturn(false);
    when(pupPacksService.hasPupPack(game)).thenReturn(true);
    when(pupPacksService.isPupPackDisabled(game)).thenReturn(true);

    List<ValidationState> result = service.validatePupPack(game);

    assertTrue(result.stream().anyMatch(s -> s.getCode() == CODE_NO_DIRECTB2S_AND_PUPPACK_DISABLED));
  }

  @Test
  void validatePupPack_returnsEmpty_whenPupPackPresent_b2sPresent() {
    Game game = mock(Game.class);
    when(game.getDirectB2SPath()).thenReturn("somePath");
    when(pupPacksService.isScanActive()).thenReturn(false);

    List<ValidationState> result = service.validatePupPack(game);

    assertTrue(result.isEmpty());
  }

  // ---- ALT sound packs the AltSound plugin of VPX 10.9 does not play ----

  private List<String> altSoundIssue(String version, File pack, File tableFolder, File pluginFolder, String disabledPlugin) {
    Game game = serumGameOn(version);
    GameEmulator emulator = game.getEmulator();
    when(game.isAltSoundAvailable()).thenReturn(true);
    lenient().when(game.getGameFolder()).thenReturn(tableFolder);
    lenient().when(altSoundService.getAltSoundFolder(game)).thenReturn(pack);
    lenient().when(altSoundService.getAltSoundMode(game)).thenReturn(1);
    lenient().when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(
        new de.mephisto.vpin.server.vpx.VpxPluginFolders(null, pluginFolder, null, null, null, null, List.of()));
    if (disabledPlugin != null) {
      lenient().when(vpxSettingsService.isPluginEnabled(emulator, disabledPlugin)).thenReturn(false);
    }
    return service.validateAltSound(game).stream().filter(s -> s.getCode() == CODE_ALT_SOUND_VPX109_UNUSED)
        .map(ValidationState::getOption).toList();
  }

  @Test
  void altSound_onVpx109(@org.junit.jupiter.api.io.TempDir File dir) {
    File table = new File(dir, "Tables/Twister");
    File mame = new File(dir, "VPinMAME/altsound");
    File shared = new File(mame, "rom");

    assertEquals(List.of("SHARED_FOLDER"), altSoundIssue("10.9.0", shared, table, null, null));
    assertEquals(List.of(), altSoundIssue("10.8.1", shared, table, null, null));
    // tables that use the legacy VPinMAME
    assertEquals(List.of(), altSoundIssue("10.9.0", shared, table, null, "PinMAME"));
    // the folder is set in the VPinballX.ini
    assertEquals(List.of(), altSoundIssue("10.9.0", shared, table, mame, null));
    File sounds = new File(dir, "sounds");
    assertEquals(List.of("FOLDER_NAME"), altSoundIssue("10.9.0", new File(sounds, "rom"), table, sounds, null));
    // next to the table
    assertEquals(List.of(), altSoundIssue("10.9.0", new File(table, "altsound/rom"), table, null, null));
    assertEquals(List.of(), altSoundIssue("10.9.0", new File(table, "pinmame/altsound/rom"), table, null, null));
    assertEquals(List.of("PLUGIN_DISABLED"), altSoundIssue("10.9.0", new File(table, "altsound/rom"), table, null, "AltSound"));
  }

  // ---- colorizations the plugins of VPX 10.9 do not load ----

  private List<String> altColorIssue(Game game, AltColorTypes type, File folder, String file) throws Exception {
    folder.mkdirs();
    new File(folder, file).createNewFile();
    AltColor altColor = new AltColor();
    altColor.setAltColorType(type);
    altColor.setFiles(List.of(file));
    when(altColorService.getAltColor(game)).thenReturn(altColor);
    lenient().when(altColorService.getAltColorFolders(game)).thenReturn(List.of(folder));
    return service.validateAltColor(game).stream().filter(s -> s.getCode() == CODE_ALT_COLOR_VPX109_UNUSED)
        .map(ValidationState::getOption).toList();
  }

  @Test
  void altColor_onVpx109(@org.junit.jupiter.api.io.TempDir File dir) throws Exception {
    Game game = serumGameOn("10.9.0");
    GameEmulator emulator = game.getEmulator();
    File table = new File(dir, "Tables/Twister");
    File shared = new File(dir, "VPinMAME/altcolor/rom");
    when(game.getGameFolder()).thenReturn(table);

    assertEquals(List.of("SHARED_FOLDER"), altColorIssue(game, AltColorTypes.cROMc, shared, "rom.cROMc"));
    assertEquals(List.of("SHARED_FOLDER"), altColorIssue(game, AltColorTypes.pal, shared, "pin2dmd.pal"));
    assertEquals(List.of(), altColorIssue(game, AltColorTypes.cROMc, new File(table, "serum/rom"), "rom.cROMc"));
    assertEquals(List.of(), altColorIssue(game, AltColorTypes.pal, new File(table, "pinmame/altcolor/rom"), "pin2dmd.pal"));

    when(vpxSettingsService.getPluginFolders(emulator)).thenReturn(
        new de.mephisto.vpin.server.vpx.VpxPluginFolders(null, null, shared.getParentFile(), null, null, null, List.of()));
    assertEquals(List.of(), altColorIssue(game, AltColorTypes.cROMc, shared, "rom.cROMc"));

    when(game.getRomAlias()).thenReturn("alias");
    assertEquals(List.of("FOLDER_NAME"), altColorIssue(game, AltColorTypes.cROMc, new File(table, "serum/rom"), "rom.cROMc"));
    when(game.getRomAlias()).thenReturn(null);

    when(vpxSettingsService.isPluginEnabled(emulator, "VNI")).thenReturn(false);
    assertEquals(List.of("PLUGIN_DISABLED"), altColorIssue(game, AltColorTypes.pal, new File(table, "vni/rom"), "pin2dmd.pal"));

    when(emulator.getEmulatorVersion()).thenReturn("10.8.1");
    assertEquals(List.of(), altColorIssue(game, AltColorTypes.cROMc, new File(dir, "other/rom"), "rom.cROMc"));
  }

  @Test
  void altColor_onVpx109_filesOfTheTableAreFoundNextToSharedOnes(@org.junit.jupiter.api.io.TempDir File dir) throws Exception {
    Game game = serumGameOn("10.9.0");
    File table = new File(dir, "Tables/Twister");
    when(game.getGameFolder()).thenReturn(table);
    // only SerumPath is set, to a folder that also has a .pal file
    File shared = new File(dir, "VPinMAME/altcolor/rom");
    shared.mkdirs();
    new File(shared, "pin2dmd.pal").createNewFile();
    File vni = new File(table, "vni/rom");
    vni.mkdirs();
    new File(vni, "pin2dmd.pal").createNewFile();
    when(vpxSettingsService.getPluginFolders(game.getEmulator())).thenReturn(
        new de.mephisto.vpin.server.vpx.VpxPluginFolders(null, null, shared.getParentFile(), null, null, null, List.of()));
    AltColor altColor = new AltColor();
    altColor.setAltColorType(AltColorTypes.pal);
    altColor.setFiles(List.of("pin2dmd.pal"));
    when(altColorService.getAltColor(game)).thenReturn(altColor);
    lenient().when(game.getAltColorType()).thenReturn(AltColorTypes.pal);

    when(altColorService.getAltColorFolders(game)).thenReturn(List.of(shared, vni));
    assertFalse(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_VPX109_UNUSED));

    when(altColorService.getAltColorFolders(game)).thenReturn(List.of(shared));
    assertTrue(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_VPX109_UNUSED));
  }

  @Test
  void serumCRZ_withLegacyB2SServer_isFine(@org.junit.jupiter.api.io.TempDir File dir) throws Exception {
    Game game = serumGameOn("10.9.0");
    File backglass = new File(dir, "table.directb2s");
    backglass.createNewFile();
    when(game.getDirectB2SFile()).thenReturn(backglass);
    when(vpxSettingsService.isPluginEnabled(game.getEmulator(), "B2S")).thenReturn(false);
    assertFalse(hasCode(service.validateAltColor(game), CODE_ALT_COLOR_SERUM_CROMC_REQUIRED));
  }

  @Test
  void vniWithoutPal_isReported() {
    Game game = serumGameOn("10.9.0");
    AltColor altColor = new AltColor();
    altColor.setAltColorType(AltColorTypes.mame);
    altColor.setFiles(List.of("pin2dmd.vni"));
    when(altColorService.getAltColor(game)).thenReturn(altColor);
    assertEquals("pin2dmd.pal", service.validateAltColor(game).stream()
        .filter(s -> s.getCode() == CODE_ALT_COLOR_FILES_MISSING).findFirst().orElseThrow().getOption());
  }

  @Test
  void remainingVpx108Assets_areReportedWithTheirTypes() throws Exception {
    Frontend frontend = new Frontend();
    frontend.setIgnoredValidations(java.util.stream.IntStream.range(0, 2000).boxed().filter(code -> code != CODE_VPX109_ASSETS_REMAINING).toList());
    setField("frontend", frontend);
    Game game = serumGameOn("10.9.0");
    assertTrue(service.validate(game, true).isEmpty());

    when(legacyAssetsService.getMissingAssetTypes(game)).thenReturn(List.of(LegacyAssetType.ROM, LegacyAssetType.PUP_PACK));
    List<ValidationState> states = service.validate(game, true);
    assertEquals(List.of(CODE_VPX109_ASSETS_REMAINING), states.stream().map(ValidationState::getCode).toList());
    assertEquals(List.of("ROM", "PUP_PACK"), states.getFirst().getOptions());
  }

  @Test
  void missingScripts_areReportedExceptOptionalOnes() throws Exception {
    Frontend frontend = new Frontend();
    frontend.setIgnoredValidations(java.util.stream.IntStream.range(0, 2000).boxed().filter(code -> code != CODE_SCRIPT_FILES_MISSING).toList());
    setField("frontend", frontend);
    setField("ignoredValidationSettings", noIgnoredValidations());
    Game game = serumGameOn("10.9.0");

    // none of the scripts exists
    when(game.getScripts()).thenReturn(new String[]{"osb.vbs", "OSB.vbs"});
    assertTrue(service.validate(game, false).isEmpty());

    when(game.getScripts()).thenReturn(new String[]{"osb.vbs", "myhelpers.vbs"});
    List<ValidationState> states = service.validate(game, false);
    assertEquals(List.of(CODE_SCRIPT_FILES_MISSING), states.stream().map(ValidationState::getCode).toList());
    assertEquals("myhelpers.vbs", states.getFirst().getOption());
  }

  @Test
  void incompleteRom_isReportedWithTheMissingFiles() throws Exception {
    Frontend frontend = new Frontend();
    frontend.setIgnoredValidations(java.util.stream.IntStream.range(0, 2000).boxed().filter(code -> code != CODE_ROM_INVALID).toList());
    setField("frontend", frontend);
    Game game = serumGameOn("10.9.0");
    when(vPinMameService.isValidRom(game)).thenReturn(true);
    assertTrue(service.validate(game, true).isEmpty());

    when(vPinMameService.checkRomFiles(game)).thenReturn(new RomSetService.RomCheck("afm_113b", false, List.of("afm_113"), List.of("afm_s2.l1")));
    assertEquals(List.of("afm_113b", "parent", "afm_113"), service.validate(game, true).getFirst().getOptions());
    when(vPinMameService.checkRomFiles(game)).thenReturn(new RomSetService.RomCheck("afm_113b", false, List.of(), List.of("afm_s2.l1")));
    assertEquals(List.of("afm_113b", "files", "afm_s2.l1"), service.validate(game, true).getFirst().getOptions());
    when(vPinMameService.checkRomFiles(game)).thenReturn(new RomSetService.RomCheck("afm_113b", true, List.of(), List.of()));
    assertEquals(List.of("afm_113b", "damaged"), service.validate(game, true).getFirst().getOptions());
  }
}
