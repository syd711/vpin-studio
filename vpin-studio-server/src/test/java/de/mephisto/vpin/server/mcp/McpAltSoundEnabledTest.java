package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameValidationService;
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
import static org.mockito.Mockito.when;

/**
 * set_component_enabled for ALT sound: the AltSound plugin of VPX 10.9 has no switch per table.
 */
@ExtendWith(MockitoExtension.class)
class McpAltSoundEnabledTest {

  @Mock private GameService gameService;
  @Mock private AltSoundService altSoundService;
  @Mock private de.mephisto.vpin.server.altcolor.AltColorService altColorService;
  @Mock private GameValidationService gameValidationService;
  @Mock private GameLifecycleService gameLifecycleService;
  @Mock private Game game;

  @InjectMocks
  private McpManagementTools tools;

  @BeforeEach
  void setUp() {
    lenient().when(gameService.getGame(1)).thenReturn(game);
    lenient().when(game.getGameDisplayName()).thenReturn("Twister");
    lenient().when(game.getRom()).thenReturn("twst_405");
    lenient().when(game.isAltSoundAvailable()).thenReturn(true);
  }

  @Test
  void failsWithThePluginOfVpx109() {
    when(gameValidationService.isVpx109PinMamePluginUsed(game)).thenReturn(true);
    assertThatThrownBy(() -> setEnabled(false)).isInstanceOf(McpToolException.class).hasMessageContaining("cannot be switched");
    verify(altSoundService, never()).setAltSoundEnabled(any(), anyBoolean());
  }

  @Test
  void switchesTheSoundModeOfVPinMame() {
    setEnabled(false);
    verify(altSoundService).setAltSoundEnabled("twst_405", false);
  }

  private void setEnabled(boolean enabled) {
    setEnabled("ALT_SOUND", enabled);
  }

  private void setEnabled(String component, boolean enabled) {
    McpTool tool = tools.getTools().stream().filter(t -> t.name().equals("set_component_enabled")).findFirst().orElseThrow();
    tool.handler().apply(new McpArguments(Map.of("id", 1, "component", component, "enabled", enabled)));
  }

  @Test
  void altColorFailsWithThePluginsOfVpx109() {
    when(game.getAltColorType()).thenReturn(de.mephisto.vpin.restclient.altcolor.AltColorTypes.cROMc);
    when(game.isVpxGame()).thenReturn(true);
    setEnabled("ALT_COLOR", false);
    verify(altColorService).setAltColorEnabled(game, false);

    when(gameValidationService.isVpx109PinMamePluginUsed(game)).thenReturn(true);
    assertThatThrownBy(() -> setEnabled("ALT_COLOR", true)).isInstanceOf(McpToolException.class).hasMessageContaining("cannot be switched");
    verify(altColorService, never()).setAltColorEnabled(game, true);
  }
}
