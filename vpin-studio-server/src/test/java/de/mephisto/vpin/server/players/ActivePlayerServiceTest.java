package de.mephisto.vpin.server.players;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.players.PlayerSettings;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ActivePlayerServiceTest {

  @Mock
  private PlayerService playerService;

  @Mock
  private PreferencesService preferencesService;

  @InjectMocks
  private ActivePlayerService activePlayerService;

  private final List<Player> players = new ArrayList<>();
  private final PlayerSettings settings = new PlayerSettings();
  private long storedId = -1;

  private Player admin;
  private Player bert;
  private Player carl;

  @BeforeEach
  void setUp() throws Exception {
    // sorted by name like PlayerService#getBuildInPlayers
    admin = player(1, "Anna", true);
    bert = player(2, "Bert", false);
    carl = player(3, "Carl", false);
    players.addAll(List.of(admin, bert, carl));

    when(playerService.getBuildInPlayers()).thenAnswer(inv -> new ArrayList<>(players));
    when(playerService.getBuildInPlayer(anyLong())).thenAnswer(inv -> players.stream()
        .filter(p -> p.getId() == (long) inv.getArgument(0)).findFirst().orElse(null));
    when(preferencesService.getPreferenceValueLong(eq(PreferenceNames.ACTIVE_PLAYER_ID), anyLong())).thenAnswer(inv -> storedId);
    when(preferencesService.savePreference(eq(PreferenceNames.ACTIVE_PLAYER_ID), any(), anyBoolean())).thenAnswer(inv -> {
      storedId = ((Number) inv.getArgument(1)).longValue();
      return true;
    });
    when(preferencesService.getJsonPreference(PreferenceNames.PLAYER_SETTINGS, PlayerSettings.class)).thenReturn(settings);
  }

  private static Player player(long id, String name, boolean admin) {
    Player p = new Player();
    p.setId(id);
    p.setName(name);
    p.setInitials(name.substring(0, 3).toUpperCase());
    p.setAdministrative(admin);
    return p;
  }

  @Test
  void getActivePlayer_isTheDefaultPlayerWithoutSelection() {
    assertSame(admin, activePlayerService.getActivePlayer());
  }

  @Test
  void getActivePlayer_isNullWithoutPlayers() {
    players.clear();
    assertNull(activePlayerService.getActivePlayer());
  }

  @Test
  void setActivePlayer_storesThePlayerAndNotifies() {
    ActivePlayerChangeListener listener = mock(ActivePlayerChangeListener.class);
    activePlayerService.addActivePlayerChangeListener(listener);

    assertSame(bert, activePlayerService.setActivePlayer(2));

    assertEquals(2, storedId);
    assertSame(bert, activePlayerService.getActivePlayer());
    verify(listener).activePlayerChanged(admin, bert, true);
  }

  @Test
  void setActivePlayer_fromTheStudioWithoutNotification() {
    ActivePlayerChangeListener listener = mock(ActivePlayerChangeListener.class);
    activePlayerService.addActivePlayerChangeListener(listener);

    activePlayerService.setActivePlayer(3, false);

    verify(listener).activePlayerChanged(admin, carl, false);
  }

  @Test
  void setActivePlayer_unknownPlayerIsIgnored() {
    assertNull(activePlayerService.setActivePlayer(42));
    assertEquals(-1, storedId);
  }

  @Test
  void switchToNextPlayer_wrapsAround() {
    assertSame(bert, activePlayerService.switchToNextPlayer());
    assertSame(carl, activePlayerService.switchToNextPlayer());
    assertSame(admin, activePlayerService.switchToNextPlayer());
  }

  @Test
  void switchToNextPlayer_needsTwoPlayers() {
    players.removeAll(List.of(bert, carl));
    assertNull(activePlayerService.switchToNextPlayer());
    assertEquals(-1, storedId);
  }

  @Test
  void resetIfNotRemembered_resetsToTheDefaultPlayer() {
    activePlayerService.setActivePlayer(3);
    ActivePlayerChangeListener listener = mock(ActivePlayerChangeListener.class);
    activePlayerService.addActivePlayerChangeListener(listener);

    activePlayerService.resetIfNotRemembered("test");

    assertEquals(-1, storedId);
    assertSame(admin, activePlayerService.getActivePlayer());
    verify(listener).activePlayerChanged(carl, admin, true);
  }

  @Test
  void resetIfNotRemembered_keepsARememberedPlayer() {
    settings.setRememberActivePlayer(true);
    activePlayerService.setActivePlayer(3);

    activePlayerService.resetIfNotRemembered("test");

    assertSame(carl, activePlayerService.getActivePlayer());
  }

  @Test
  void playerDeleted_fallsBackToTheDefaultPlayer() {
    activePlayerService.setActivePlayer(2);
    players.remove(bert);

    activePlayerService.playerDeleted(bert);

    assertEquals(-1, storedId);
    assertSame(admin, activePlayerService.getActivePlayer());
  }

  @Test
  void playerDeleted_otherPlayerKeepsTheSelection() {
    activePlayerService.setActivePlayer(2);
    players.remove(carl);

    activePlayerService.playerDeleted(carl);

    assertSame(bert, activePlayerService.getActivePlayer());
  }

  @Test
  void finishedGameKeepsItsPlayer() {
    activePlayerService.setActivePlayer(2);
    activePlayerService.gameStarted(10);
    // a switch during the game applies to the game
    activePlayerService.setActivePlayer(3);
    assertSame(carl, activePlayerService.getPlayerOfGame(10));

    activePlayerService.gameEnded(10);
    assertFalse(activePlayerService.isGameRunning(10));
    activePlayerService.resetIfNotRemembered("test");
    assertSame(admin, activePlayerService.getActivePlayer());
    assertSame(carl, activePlayerService.getPlayerOfGame(10));
    assertSame(carl, activePlayerService.getPlayerOfLastGame());
    assertSame(admin, activePlayerService.getPlayerOfGame(11));

    // the late exit event of the last game does not end the new one
    activePlayerService.gameStarted(11);
    activePlayerService.gameEnded(10);
    assertTrue(activePlayerService.isGameRunning(11));
    assertSame(admin, activePlayerService.getPlayerOfLastGame());
  }
}
