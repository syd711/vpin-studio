package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class MediaExportServiceTest {

  @Mock
  private FrontendService frontendService;

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private GameService gameService;

  @InjectMocks
  private MediaExportService service;

  private void screens(VPinScreen... screens) {
    Frontend frontend = mock(Frontend.class);
    when(frontendService.getFrontend()).thenReturn(frontend);
    when(frontend.getSupportedScreens()).thenReturn(List.of(screens));
  }

  @Test
  void export_headersOnly_whenNoEmulators() throws Exception {
    screens();
    when(emulatorService.getValidGameEmulators()).thenReturn(Collections.emptyList());

    ExportTable table = service.exportTable(ExportOptions.parse(new HashMap<>()));

    assertThat(table.getHeaders()).containsExactly("gameId", "gameDisplayName");
    assertThat(table.getRows()).isEmpty();
  }

  @Test
  void export_countsMediaPerScreen() throws Exception {
    screens(VPinScreen.Wheel, VPinScreen.BackGlass);
    Game game = new Game();
    game.setId(4);
    game.setGameDisplayName("Medieval");
    when(gameService.getKnownGames(1)).thenReturn(List.of(game));
    when(frontendService.getGameMedia(game)).thenReturn(new FrontendMedia());

    ExportTable table = service.exportTable(ExportOptions.parse(Map.of("emulatorId", "1")));

    assertThat(table.getHeaders()).containsExactly("gameId", "gameDisplayName", "Wheel", "BackGlass");
    assertThat(table.getRows().get(0)).containsExactly("4", "Medieval", "0", "0");
    verify(emulatorService, never()).getValidGameEmulators();
  }
}
