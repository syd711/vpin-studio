package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.games.GameFilterRequest;
import de.mephisto.vpin.server.backups.BackupService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.playlists.PlaylistService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GameFilterServiceTest {

  @Mock
  private GameService gameService;
  @Mock
  private PlaylistService playlistService;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private BackupService backupService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private EmulatorService emulatorService;

  @InjectMocks
  private GameFilterService gameFilterService;

  @Test
  void allVpx_includesEmulatorsWithoutInstallationFolder() {
    GameEmulator vpx = emulator(1, EmulatorType.VisualPinball, ".");
    GameEmulator vpxWithoutFolder = emulator(2, EmulatorType.VisualPinball, null);
    GameEmulator fp = emulator(3, EmulatorType.FuturePinball, ".");
    lenient().when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(vpx));
    when(emulatorService.getGameEmulators()).thenReturn(List.of(vpx, vpxWithoutFolder, fp));
    for (int id = 1; id <= 3; id++) {
      lenient().when(gameService.getKnownGames(id)).thenReturn(List.of(game(id * 10, id)));
    }

    GameFilterRequest request = new GameFilterRequest();
    request.setEmulatorId(GameFilterRequest.ALL_VPX_ID);

    assertThat(gameFilterService.filterGameIds(request)).containsExactly(10, 20);
  }

  private static GameEmulator emulator(int id, EmulatorType type, String installationDirectory) {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(id);
    emulator.setType(type);
    emulator.setInstallationDirectory(installationDirectory);
    return emulator;
  }

  private static Game game(int id, int emulatorId) {
    Game game = new Game();
    game.setId(id);
    game.setEmulatorId(emulatorId);
    game.setGameDisplayName("Table " + id);
    return game;
  }
}
