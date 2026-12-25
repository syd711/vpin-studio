package de.mephisto.vpin.server.competitions.iscored;

import static org.mockito.ArgumentMatchers.*;
import org.mockito.ArgumentCaptor;
import de.mephisto.vpin.server.competitions.CompetitionIdUpdater;
import de.mephisto.vpin.restclient.iscored.IScoredGameRoom;
import de.mephisto.vpin.restclient.competitions.IScoredSyncModel;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.connectors.iscored.IScoredGame;
import de.mephisto.vpin.connectors.iscored.GameRoom;
import de.mephisto.vpin.connectors.iscored.IScored;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class IScoredCompetitionSynchronizerTest {

  @Mock
  private GameService gameService;
  @Mock
  private CompetitionService competitionService;
  @Mock
  private FrontendStatusService frontendStatusService;
  @Mock
  private PreferencesService preferencesService;

  @Mock
  private IScoredTagService iScoredTagService;
  @Mock
  private CompetitionIdUpdater competitionIdUpdater;

  @InjectMocks
  private IScoredCompetitionSynchronizer synchronizer;

  // ---- afterPropertiesSet ----

  @Test
  void afterPropertiesSet_registersListeners() throws Exception {
    synchronizer.afterPropertiesSet();

    verify(frontendStatusService).addTableStatusChangeListener(synchronizer);
    verify(preferencesService).addChangeListener(synchronizer);
  }

  // ---- getPriority ----

  @Test
  void getPriority_returnsHighValue() {
    assertTrue(synchronizer.getPriority() > 0,
        "Priority must be positive so this listener runs before the highscore listener");
  }

  // ---- tableLaunched ----

  @Test
  void tableLaunched_doesNotInteractWithServices() {
    // tableLaunched is a no-op; verify no side effects
    synchronizer.tableLaunched(null);

    verifyNoInteractions(gameService, competitionService);
  }

  // ---- synchronizeGameRooms — disabled iScored ----

  @Test
  void synchronizeGameRooms_returnsTrue_andDeletesExistingSubscriptions_whenIScoredDisabled() {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(false);

    Competition sub = mock(Competition.class);

    List<Competition> subscriptions = new ArrayList<>(List.of(sub));
    when(competitionService.getIScoredSubscriptions()).thenReturn(subscriptions);
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);
    when(gameService.getKnownGames(-1)).thenReturn(Collections.emptyList());

    try (MockedStatic<IScored> iscoredStatic = mockStatic(IScored.class)) {
      // disabled → subscription deletion before any game room lookup
      boolean result = synchronizer.synchronizeGameRooms();

      assertTrue(result);
      verify(competitionService).delete(sub.getId());
    }
  }

  @Test
  void synchronizeGameRooms_returnsTrue_andSkipsSync_whenNoGameRoomsConfigured() {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(true);
    settings.setGameRooms(Collections.emptyList());

    when(competitionService.getIScoredSubscriptions()).thenReturn(Collections.emptyList());
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);
    when(gameService.getKnownGames(-1)).thenReturn(Collections.emptyList());

    try (MockedStatic<IScored> iscoredStatic = mockStatic(IScored.class)) {
      boolean result = synchronizer.synchronizeGameRooms();

      assertTrue(result);
      // No game rooms configured → IScored.getGameRoom never called
      iscoredStatic.verifyNoInteractions();
    }
  }

  // ---- tableExited — disabled iScored ----

  @Test
  void tableExited_doesNothing_whenIScoredDisabled() {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(false);
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);

    de.mephisto.vpin.server.games.TableStatusChangedEvent event = mock(de.mephisto.vpin.server.games.TableStatusChangedEvent.class);

    try (MockedStatic<IScored> iscoredStatic = mockStatic(IScored.class)) {
      synchronizer.tableExited(event);

      verifyNoInteractions(gameService, competitionService);
      iscoredStatic.verifyNoInteractions();
    }
  }

  // ---- preferenceChanged ----

  @Test
  void preferenceChanged_ignoresUnrelatedProperty() throws Exception {
    try (MockedStatic<IScored> ignored = mockStatic(IScored.class)) {
      // unrelated property → does NOT trigger synchronizeGameRooms
      synchronizer.preferenceChanged("some.other.property", null, null);

      verifyNoInteractions(gameService, competitionService);
    }
  }

  @Test
  void preferenceChanged_triggersSync_whenIScoredSettingsChanged() throws Exception {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(false); // disabled so sync is a no-op
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class))
        .thenReturn(settings);
    when(competitionService.getIScoredSubscriptions()).thenReturn(Collections.emptyList());
    when(gameService.getKnownGames(-1)).thenReturn(Collections.emptyList());

    try (MockedStatic<IScored> ignored = mockStatic(IScored.class)) {
      synchronizer.preferenceChanged(PreferenceNames.ISCORED_SETTINGS, null, null);

      verify(gameService).getKnownGames(-1);
    }
  }

  // ---- several game rooms and copies ----

  private static IScoredGameRoom room(String url) {
    IScoredGameRoom room = new IScoredGameRoom();
    room.setUuid(url);
    room.setUrl(url);
    return room;
  }

  private static GameRoom loadedRoom(String url, String... tags) {
    IScoredGame game = new IScoredGame();
    game.setName("Table");
    game.setGameRoomUrl(url);
    game.setTags(List.of(tags));
    GameRoom gameRoom = new GameRoom();
    gameRoom.setUrl(url);
    gameRoom.setGames(List.of(game));
    return gameRoom;
  }

  private static Competition subscription(long id, String url) {
    Competition c = new Competition();
    c.setId(id);
    c.setType("ISCORED");
    c.setUrl(url);
    c.setVpsTableId("T1");
    c.setVpsTableVersionId("V1");
    return c;
  }

  private void enable(IScoredGameRoom... rooms) {
    IScoredSettings settings = new IScoredSettings();
    settings.setEnabled(true);
    settings.setGameRooms(List.of(rooms));
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class)).thenReturn(settings);
  }

  @Test
  void synchronizeGameRooms_createsSubscriptionForSecondRoom_andAddsIdToAllCopies() {
    enable(room("a"), room("b"));
    Competition existing = subscription(1, "a");
    when(competitionService.getIScoredSubscriptions()).thenReturn(List.of(existing));
    Game vpx108 = new Game();
    Game vpx109 = new Game();
    when(gameService.getGamesByVpsTableId(anyList(), eq("T1"), eq("V1"))).thenReturn(List.of(vpx108, vpx109));

    String tag = "https://virtualpinballspreadsheet.github.io/?game=T1#V1";
    try (MockedStatic<IScored> iScored = mockStatic(IScored.class)) {
      iScored.when(() -> IScored.getGameRoom(eq("a"), anyBoolean())).thenReturn(loadedRoom("a", tag));
      iScored.when(() -> IScored.getGameRoom(eq("b"), anyBoolean())).thenReturn(loadedRoom("b", tag));
      synchronizer.synchronizeGameRooms();
    }

    ArgumentCaptor<Competition> created = ArgumentCaptor.forClass(Competition.class);
    verify(competitionService, times(1)).save(created.capture());
    assertEquals("b", created.getValue().getUrl());
    verify(competitionService, never()).delete(anyLong());
    verify(competitionIdUpdater, atLeastOnce()).addIScoredId(existing, vpx108);
    verify(competitionIdUpdater, atLeastOnce()).addIScoredId(existing, vpx109);
  }

  @Test
  void scheduledSync_deletesSubscriptionOfRemovedGame_onlyForThisRoom() {
    enable(room("a"), room("b"));
    when(competitionService.getIScoredSubscriptions()).thenReturn(List.of(subscription(1, "a"), subscription(2, "b")));
    IScoredSyncModel model = new IScoredSyncModel();
    model.setGameRoom(room("a"));
    model.setInvalidate(true);

    try (MockedStatic<IScored> iScored = mockStatic(IScored.class)) {
      iScored.when(() -> IScored.getGameRoom(eq("a"), anyBoolean())).thenReturn(loadedRoom("a"));
      synchronizer.synchronize(model);
    }

    verify(competitionService).delete(1L);
    verify(competitionService, never()).delete(2L);
  }

  @Test
  void synchronizeGameRooms_releasesTableWithChangedVersion() {
    enable();
    Competition outdated = subscription(1, "a");
    outdated.setBadge("badge");
    when(competitionService.getIScoredSubscriptions()).thenReturn(List.of(outdated));
    Game game = new Game();
    game.setCompetitionTypes(List.of(CompetitionType.ISCORED));
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game));
    when(competitionIdUpdater.removeOutdatedIScoredIds(eq(game), anyList())).thenReturn(List.of(outdated));
    when(frontendStatusService.isWheelAugmented(game)).thenReturn(true);

    synchronizer.synchronizeGameRooms();

    verify(iScoredTagService).removeTags(outdated, game);
    verify(frontendStatusService).deAugmentWheel(game);
  }
}
