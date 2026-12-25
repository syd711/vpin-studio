package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxBuild;
import de.mephisto.vpin.restclient.vpx.VpxPauseKey;
import de.mephisto.vpin.restclient.vpx.VpxPauseMenuCheck;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VpxInputServiceTest {
  private static final String START = "2026-12-25 16:17:50.152 INFO  [Main] [VPApp::InitInstance@354] Starting VPX - v10.9.0 Beta\r\n";
  private static final String PAUSE = "2026-12-25 16:17:57.981 INFO  [Main] [Player::SetPlayState@1380] Pausing Game\r\n";
  private static final String RESUME = "2026-12-25 16:18:02.865 INFO  [Main] [Player::SetPlayState@1368] Unpausing Game\r\n";
  private static final String CLOSED = "2026-12-25 16:19:30.113 INFO  [Main] [Player::~Player@1311] Player closed.\r\n";

  @TempDir
  Path folder;

  private final VpxSettingsService settingsService = mock(VpxSettingsService.class);
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final Game game = mock(Game.class);
  private VpxBuild build = VpxBuild.GL_X64;
  private VpxInputService service;

  @BeforeEach
  void setUp() {
    service = new VpxInputService() {
      @Override
      VpxBuild getBuild(GameEmulator emulator) {
        return build;
      }
    };
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);
    when(game.getEmulator()).thenReturn(emulator);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getName()).thenReturn("VPX");
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7468");
    when(settingsService.getLogFiles(emulator)).thenReturn(List.of(folder.resolve("vpinball.log").toFile()));
    values(Map.of());
  }

  private void values(Map<String, Map<String, String>> values) {
    when(settingsService.getCachedIniValues(emulator)).thenReturn(values);
  }

  private List<Integer> pauseKey() {
    return service.getPauseKey(game, null).getScanCodes();
  }

  @Test
  void parsesMappings() {
    assertThat(VpxInputService.parseMapping("Key;19")).containsExactly(List.of(0x19));
    assertThat(VpxInputService.parseMapping("SDLJoy_PSC;3 | Key;224 & Key;72")).containsExactly(List.of(0x1D, 0xC5));
    assertThat(VpxInputService.parseMapping("Key;19 & SDLJoy_PSC;3")).isEmpty();
    assertThat(VpxInputService.parseMapping("Key;400|Key;x|Key")).isEmpty();
    // the borders of the blocks of the code table
    assertThat(VpxInputService.parseMapping("Key;4|Key;29|Key;39|Key;40|Key;57|Key;58|Key;69|Key;70|Key;82|Key;83|Key;99|Key;100|Key;231"))
        .extracting(List::getFirst)
        .containsExactly(0x1E, 0x2C, 0x0B, 0x1C, 0x3A, 0x3B, 0x58, 0xB7, 0xC8, 0x45, 0x53, 0x56, 0xDC);
  }

  @Test
  void pauseKeyOfTheMapping() {
    assertThat(pauseKey()).containsExactly(0x19);
    values(Map.of("input", Map.of("mapping.pause", "Key;224 & Key;4 | Key;6"), "player", Map.of("pausekey", "30")));
    assertThat(pauseKey()).containsExactly(0x2E);
    values(Map.of("input", Map.of("mapping.pause", "SDLJoy_PSC;3")));
    assertThat(pauseKey()).isEmpty();
  }

  @Test
  void pauseKeyOfOlderVersions() {
    when(emulator.getEmulatorVersion()).thenReturn("10.8.1.3788");
    assertThat(pauseKey()).containsExactly(0x19);
    values(Map.of("player", Map.of("pausekey", "197")));
    assertThat(pauseKey()).containsExactly(0xC5);
    values(Map.of("player", Map.of("pausekey", "0")));
    assertThat(pauseKey()).isEmpty();
    // newer builds of 10.8.1
    values(Map.of("player", Map.of("pausekey", "197"), "input", Map.of("mapping.exitgame", "Key;41")));
    assertThat(pauseKey()).containsExactly(0x19);
  }

  @Test
  void otherEmulatorsUseTheDefault() {
    when(emulator.isVpxEmulator()).thenReturn(false);
    VpxPauseKey key = service.getPauseKey(game, null);
    assertThat(key.getScanCodes()).containsExactly(0x19);
    assertThat(key.getPaused()).isNull();
    assertThat(service.getPauseKey(null, null).getScanCodes()).containsExactly(0x19);
    assertThat(service.isExitedWithQ(game)).isTrue();
  }

  @Test
  void pauseStateOfTheLog() throws Exception {
    Path log = folder.resolve("vpinball.log");
    assertThat(service.getPauseKey(game, null).getPaused()).isNull();
    Files.writeString(log, START + PAUSE);
    assertThat(service.getPauseKey(game, OffsetDateTime.now()).getPaused()).isTrue();
    Files.writeString(log, START + PAUSE + RESUME);
    assertThat(service.getPauseKey(game, OffsetDateTime.now()).getPaused()).isFalse();
    Files.writeString(log, START + PAUSE + CLOSED);
    assertThat(service.getPauseKey(game, OffsetDateTime.now()).getPaused()).isNull();
    Files.writeString(log, START + PAUSE + START);
    assertThat(service.getPauseKey(game, OffsetDateTime.now()).getPaused()).isNull();
    // the log is not written anymore
    Files.writeString(log, START + PAUSE);
    assertThat(service.getPauseKey(game, OffsetDateTime.now().plusHours(1)).getPaused()).isNull();
  }

  @Test
  void frontendOfVpx() throws Exception {
    Path log = folder.resolve("vpinball.log");
    String window = "2026-12-25 16:17:51.000 INFO  [Main] [Player::Player@200] Creating main window\r\n";
    String load = "2026-12-25 16:17:52.000 INFO  [Main] [PinTable::LoadGameFromFilename@1498] LoadGameFromFilename C:/Tables/X.vpx\r\n";
    assertThat(service.isFrontendShown(List.of(emulator))).isFalse();
    Files.writeString(log, START + window);
    assertThat(service.isFrontendShown(List.of(emulator))).isTrue();
    // started from the frontend
    Files.writeString(log, START + window + load + window);
    assertThat(service.isFrontendShown(List.of(emulator))).isFalse();
    // started without the frontend, e.g. a table that is unknown to the Studio
    Files.writeString(log, START + load + window);
    assertThat(service.isFrontendShown(List.of(emulator))).isFalse();
    Files.writeString(log, START + window + CLOSED);
    assertThat(service.isFrontendShown(List.of(emulator))).isFalse();
  }

  @Test
  void exitKey() {
    assertThat(service.isExitedWithQ(game)).isFalse();
    values(Map.of("input", Map.of("mapping.exitgame", "Key;41 | Key;20")));
    assertThat(service.isExitedWithQ(game)).isTrue();
    values(Map.of());
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0.2052");
    assertThat(service.isExitedWithQ(game)).isTrue();
    values(Map.of("player", Map.of("exitgamekey", "1")));
    assertThat(service.isExitedWithQ(game)).isFalse();
  }

  @Test
  void checksTheSettings() {
    values(Map.of("input", Map.of("mapping.pause", "SDLJoy_PSC;3"), "player", Map.of("playfieldfullscreen", "2")));
    VpxPauseMenuCheck check = service.checkPauseMenu(List.of(emulator));
    assertThat(check.getWithoutPauseKey()).containsExactly("VPX");
    assertThat(check.getWithoutFocusPause()).containsExactly("VPX");
    assertThat(check.getExclusiveFullscreen()).containsExactly("VPX");

    build = VpxBuild.BGFX_X64;
    assertThat(service.checkPauseMenu(List.of(emulator)).getExclusiveFullscreen()).isEmpty();
    assertThat(VpxInputService.isRunningWithoutFocus("10.9.0.7328")).isFalse();
    assertThat(VpxInputService.isRunningWithoutFocus("10.8.1.7500")).isFalse();
    assertThat(VpxInputService.isRunningWithoutFocus(null)).isFalse();
  }
}
