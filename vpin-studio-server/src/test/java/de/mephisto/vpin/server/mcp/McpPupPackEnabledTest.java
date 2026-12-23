package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * set_component_enabled for PUP packs: only PinUP Player can disable them.
 */
@ExtendWith(MockitoExtension.class)
class McpPupPackEnabledTest {

  @Mock private GameService gameService;
  @Mock private PupPacksService pupPacksService;
  @Mock private Game game;

  @InjectMocks
  private McpManagementTools tools;

  @BeforeEach
  void setUp() {
    lenient().when(gameService.getGame(1)).thenReturn(game);
    lenient().when(game.getGameDisplayName()).thenReturn("Apollo 13");
    lenient().when(game.getPupPackName()).thenReturn("apollo13");
  }

  @Test
  void disable_failsIfNotSupported() {
    assertThatThrownBy(() -> setEnabled(false)).isInstanceOf(McpToolException.class).hasMessageContaining("cannot be disabled");
    verify(pupPacksService, never()).setPupPackEnabled(any(), anyBoolean());
  }

  @Test
  void enable_isAlwaysPossible() {
    setEnabled(true);
    verify(pupPacksService).setPupPackEnabled(game, true);
  }

  @Test
  void disable_withPinupPlayer() {
    lenient().when(pupPacksService.isDisableSupported(game)).thenReturn(true);
    setEnabled(false);
    verify(pupPacksService).setPupPackEnabled(game, false);
  }

  private void setEnabled(boolean enabled) {
    McpTool tool = tools.getTools().stream().filter(t -> t.name().equals("set_component_enabled")).findFirst().orElseThrow();
    tool.handler().apply(new McpArguments(Map.of("id", 1, "component", "PUP_PACK", "enabled", enabled)));
  }
}
