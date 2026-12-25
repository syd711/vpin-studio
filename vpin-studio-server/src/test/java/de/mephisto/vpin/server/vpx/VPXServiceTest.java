package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.commons.utils.VPXKeyManager;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.configuration2.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class VPXServiceTest {

  /**
   * Real-world VPinballX.ini captured from a live installation, used to exercise
   * ini parsing against actual VPX output rather than hand-crafted fixtures.
   */
  private static final File REFERENCE_INI = new File("../testsystem/vPinball/VisualPinball/VPinballX.ini");

  @Mock
  private SystemService systemService;
  @Mock
  private VPXCommandLineService vpxCommandLineService;
  @Mock
  private VpxSettingsService vpxSettingsService;

  @InjectMocks
  private VPXService service;

  @TempDir
  Path tempDir;

  private String originalUserHome;

  @AfterEach
  void restoreUserHome() {
    if (originalUserHome != null) {
      System.setProperty("user.home", originalUserHome);
      originalUserHome = null;
    }
  }

  /**
   * Points VPXService#getVPXFile() at a copy of the given ini file by redirecting
   * "user.home" into the temp dir, mirroring the real layout of the platform:
   * AppData/Roaming/VPinballX on Windows, the 10.8 preference folder elsewhere.
   */
  private File installIni(File source) throws IOException {
    originalUserHome = System.getProperty("user.home");
    System.setProperty("user.home", tempDir.toString());

    File target = tempDir.resolve("AppData/Roaming/VPinballX/VPinballX.ini").toFile();
    if (!OSUtil.isWindows()) {
      File prefFolder = VPXService.defaultIniFile(false, OSUtil.isMac(), tempDir.toFile()).getParentFile();
      target = new File(prefFolder, "10.8/VPinballX.ini");
    }
    target.getParentFile().mkdirs();
    Files.copy(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
    return target;
  }

  // ---- getVPXFile ----

  @Test
  void createPov_vpx108AndNewer_keepsTheExistingFile() throws IOException {
    Path povFile = Files.writeString(tempDir.resolve("Table.pov"), "pov");
    for (String version : new String[]{"10.8.0.2051", "10.8.1.3788", "10.9.0.7468"}) {
      de.mephisto.vpin.server.games.GameEmulator emulator = mock(de.mephisto.vpin.server.games.GameEmulator.class);
      when(emulator.getEmulatorVersion()).thenReturn(version);
      Game game = mock(Game.class);
      when(game.getEmulator()).thenReturn(emulator);
      org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> service.create(game));
    }
    assertThat(povFile).hasContent("pov");
  }

  @Test
  void getVPXFile_returnsAppDataPath() {
    File file = service.getVPXFile();
    assertThat(file.getName()).isEqualTo("VPinballX.ini");
    assertThat(file.getAbsolutePath()).contains("VPinballX");
  }

  @Test
  void defaultIniFile_windows_usesAppData() {
    File file = VPXService.defaultIniFile(true, false, tempDir.toFile());
    assertThat(file).isEqualTo(tempDir.resolve("AppData/Roaming/VPinballX/VPinballX.ini").toFile());
  }

  @Test
  void defaultIniFile_linux_usesNewestVersionFolderWithAnIni() throws IOException {
    Path prefFolder = tempDir.resolve(".local/share/VPinballX");
    for (String version : new String[]{"10.8", "10.10", "10.9"}) {
      Files.createDirectories(prefFolder.resolve(version));
      Files.createFile(prefFolder.resolve(version).resolve("VPinballX.ini"));
    }
    // a newer version folder without an ini is ignored
    Files.createDirectories(prefFolder.resolve("10.11"));

    File file = VPXService.defaultIniFile(false, false, tempDir.toFile());

    assertThat(file).isEqualTo(prefFolder.resolve("10.10/VPinballX.ini").toFile());
  }

  @Test
  void defaultIniFile_linuxWithoutVersionFolder_usesPreferenceFolder() {
    File file = VPXService.defaultIniFile(false, false, tempDir.toFile());
    assertThat(file).isEqualTo(tempDir.resolve(".local/share/VPinballX/VPinballX.ini").toFile());
  }

  @Test
  void defaultIniFile_mac_usesApplicationSupport() {
    File file = VPXService.defaultIniFile(false, true, tempDir.toFile());
    assertThat(file).isEqualTo(tempDir.resolve("Library/Application Support/VPinballX/VPinballX.ini").toFile());
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void getVPXFile_configuredStandaloneConfigFile_isUsed() {
    File configured = tempDir.resolve("custom.ini").toFile();
    when(systemService.getStandaloneConfigFile()).thenReturn(configured);

    assertThat(service.getVPXFile()).isEqualTo(configured);
  }

  // ---- isForceDisableB2S ----

  @Test
  void isForceDisableB2S_noIniLoaded_returnsFalse() {
    assertThat(service.isForceDisableB2S(null)).isFalse();
  }

  @Test
  void isForceDisableB2S_readsTheControllerSection() throws IOException {
    File ini = installIni(REFERENCE_INI);
    Files.writeString(ini.toPath(), "[Player]\nForceDisableB2S = 0\n\n[Controller]\nForceDisableB2S = 1\n");
    service.clearCache();

    assertThat(service.isForceDisableB2S(null)).isTrue();
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void isForceDisableB2S_readsTheIniOfTheEmulator() {
    GameEmulator disabled = emulator("10.8.0");
    GameEmulator enabled = emulator("10.9.0");
    when(vpxSettingsService.getCachedIniValues(disabled)).thenReturn(Map.of("controller", Map.of("forcedisableb2s", "1")));
    when(vpxSettingsService.getCachedIniValues(enabled)).thenReturn(Map.of("controller", Map.of("forcedisableb2s", "0")));

    assertThat(service.isForceDisableB2S(disabled)).isTrue();
    assertThat(service.isForceDisableB2S(enabled)).isFalse();
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void isForceDisableB2S_usesTheRegistryForOldVersionsOnly() {
    ReflectionTestUtils.setField(service, "vpxControllerValues", Map.of("ForceDisableB2S", 1));
    GameEmulator current = emulator("10.8.0");
    when(vpxSettingsService.getCachedIniValues(current)).thenReturn(Map.of("controller", Map.of("forcedisableb2s", "")));

    assertThat(service.isForceDisableB2S(emulator("10.7.3"))).isTrue();
    assertThat(service.isForceDisableB2S(current)).isFalse();
  }

  private static GameEmulator emulator(String version) {
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getEmulatorVersion()).thenReturn(version);
    return emulator;
  }

  // ---- getPlayerConfiguration / getControllerConfiguration ----

  @Test
  void getPlayerConfiguration_noIniLoaded_returnsNull() {
    assertThat(service.getPlayerConfiguration(false)).isNull();
  }

  @Test
  void getPlayerConfiguration_realIniFile_returnsParsedPlayerSection() throws IOException {
    installIni(REFERENCE_INI);
    service.clearCache();

    Configuration player = service.getPlayerConfiguration(false);

    assertThat(player).isNotNull();
    assertThat(player.getInt("Sound3D")).isEqualTo(0);
    assertThat(player.getInt("DisableESC")).isEqualTo(1);
    assertThat(player.getInt("LFlipKey")).isEqualTo(42);
    assertThat(player.getInt("RFlipKey")).isEqualTo(54);
  }

  @Test
  void getControllerConfiguration_realIniFile_returnsControllerSection() throws IOException {
    installIni(REFERENCE_INI);
    service.clearCache();

    Configuration controllerSection = service.getControllerConfiguration(false);

    assertThat(controllerSection).isNotNull();
    assertThat(controllerSection.containsKey("Sound3D")).isFalse();
    assertThat(controllerSection.containsKey("ForceDisableB2S")).isTrue();
  }

  @Test
  void getPlayerConfiguration_forceReloadTrue_reflectsUpdatedFileContent() throws IOException {
    File ini = installIni(REFERENCE_INI);
    service.clearCache();
    assertThat(service.getPlayerConfiguration(false).getInt("Sound3D")).isEqualTo(0);

    String updated = new String(Files.readAllBytes(ini.toPath()), StandardCharsets.UTF_8)
        .replace("Sound3D = 0", "Sound3D = 1");
    Files.write(ini.toPath(), updated.getBytes(StandardCharsets.UTF_8));

    Configuration reloaded = service.getPlayerConfiguration(true);

    assertThat(reloaded.getInt("Sound3D")).isEqualTo(1);
  }

  // ---- clearCache / missing ini ----

  @Test
  void clearCache_missingIniFile_leavesConfigurationNull() {
    originalUserHome = System.getProperty("user.home");
    System.setProperty("user.home", tempDir.toString());

    service.clearCache();

    assertThat(service.getPlayerConfiguration(false)).isNull();
    assertThat(service.getKeyManager()).isNull();
  }

  // ---- getKeyManager ----

  @Test
  void getKeyManager_realIniFile_mapsDirectXCodesToNativeCodes() throws IOException {
    installIni(REFERENCE_INI);
    service.clearCache();

    VPXKeyManager keyManager = service.getKeyManager();

    assertThat(keyManager).isNotNull();
    // 42/54 are DirectX scan codes for Shift Left/Right, remapped to native codes 160/161.
    assertThat(keyManager.getBinding(VPXKeyManager.LFlipKey)).isEqualTo(160);
    assertThat(keyManager.getBinding(VPXKeyManager.RFlipKey)).isEqualTo(161);
    assertThat(keyManager.getBinding(VPXKeyManager.StartGameKey)).isEqualTo(2);
  }

  // ---- isFullscreenEnabled ----

  @Test
  void isFullscreenEnabled_realIniFile_returnsFalse() throws IOException {
    installIni(REFERENCE_INI);
    service.clearCache();

    assertThat(service.isFullscreenEnabled()).isFalse();
  }

  // ---- play ----

  @Test
  void play_nullGame_returnsFalse() {
    assertThat(service.play(null, null, null)).isFalse();
  }

  @Test
  void launchParameters_windows() {
    assertThat(VPXService.launchParameters("cameraMode", true, true, true)).containsExactly("-Minimized", "-PovEdit");
    assertThat(VPXService.launchParameters("primary", true, true, true)).containsExactly("-Minimized", "-Primary", "-Play");
    assertThat(VPXService.launchParameters(null, true, true, true)).containsExactly("-Minimized", "-Play");
  }

  @Test
  void launchParameters_windows_vpx1081_notMinimized() {
    assertThat(VPXService.launchParameters("cameraMode", true, false, true)).containsExactly("-PovEdit");
    assertThat(VPXService.launchParameters("primary", true, false, true)).containsExactly("-Primary", "-Play");
    assertThat(VPXService.launchParameters(null, true, false, true)).containsExactly("-Play");
  }

  @Test
  void launchParameters_windows_vpx109_noPrimary() {
    assertThat(VPXService.launchParameters("cameraMode", true, false, false)).containsExactly("-PovEdit");
    assertThat(VPXService.launchParameters("primary", true, false, false)).containsExactly("-Play");
    assertThat(VPXService.launchParameters(null, true, false, false)).containsExactly("-Play");
  }

  @Test
  void launchParameters_standalone_hasNoEditorOptions() {
    assertThat(VPXService.launchParameters("cameraMode", false, true, true)).containsExactly("-PovEdit");
    assertThat(VPXService.launchParameters("primary", false, true, true)).containsExactly("-Play");
    assertThat(VPXService.launchParameters(null, false, true, true)).containsExactly("-Play");
  }

  @Test
  void play_delegatesWithPlatformParameters() {
    Game game = mock(Game.class);
    String[] expected = VPXService.launchParameters("cameraMode", OSUtil.isWindows(), OSUtil.isWindows(), OSUtil.isWindows());
    when(vpxCommandLineService.execute(game, null, expected)).thenReturn(true);

    boolean result = service.play(game, null, "cameraMode");

    assertThat(result).isTrue();
    verify(vpxCommandLineService).execute(game, null, expected);
  }

  // ---- delete ----

  @Test
  void delete_nullGame_returnsFalse() {
    assertThat(service.delete(null)).isFalse();
  }

  @Test
  void delete_gameWithMissingPovFile_returnsFalse() {
    Game game = mock(Game.class);
    File nonExistent = new File(tempDir.toFile(), "missing.pov");
    when(game.getPOVFile()).thenReturn(nonExistent);

    assertThat(service.delete(game)).isFalse();
  }

  @Test
  void delete_gameWithExistingPovFile_deletesAndReturnsTrue() throws Exception {
    Game game = mock(Game.class);
    File povFile = tempDir.resolve("game.pov").toFile();
    povFile.createNewFile();
    when(game.getPOVFile()).thenReturn(povFile);

    boolean result = service.delete(game);

    assertThat(result).isTrue();
    assertThat(povFile.exists()).isFalse();
  }

  // ---- getChecksum / getScript / getSources / importVBS ----

  @Test
  void getChecksum_nullGame_returnsNull() {
    assertThat(service.getChecksum(null)).isNull();
  }

  @Test
  void getScript_nullGame_returnsNull() {
    assertThat(service.getScript(null)).isNull();
  }

  @Test
  void getSources_nullGame_returnsNull() {
    assertThat(service.getSources(null)).isNull();
  }

  @Test
  void importVBS_nullGame_returnsFalse() {
    assertThat(service.importVBS(null, "script", false)).isFalse();
  }

  // ---- waitForPlayer ----

  @Test
  void waitForPlayer_delegatesToSystemService() {
    when(systemService.waitFor(any(), eq("VPX player"), eq(60), eq(2000))).thenReturn(true);

    assertThat(service.waitForPlayer()).isTrue();
  }

  @Test
  void applyNvOffset_addsReplacesAndRemoves() {
    String script = "With Controller\n  .GameName = cGameName\nEnd With\n";
    String added = VPXService.applyNvOffset(script, 2);
    assertThat(added).isEqualTo("With Controller\n  .GameName = cGameName\n\t\tNVOffset (2)\nEnd With\n");
    assertThat(VPXService.applyNvOffset(added, 3)).contains("NVOffset (3)").doesNotContain("NVOffset (2)");
    assertThat(VPXService.applyNvOffset(added, 0)).isEqualTo(script);
    assertThat(VPXService.applyNvOffset("Option Explicit\n", 2)).isNull();
  }
}
