package de.mephisto.vpin.server.competitions.iscored;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.iscored.IScoredGameRoom;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class IScoredTagServiceTest {

  @Mock
  private FrontendService frontendService;
  @Mock
  private CompetitionService competitionService;
  @Mock
  private PreferencesService preferencesService;

  @InjectMocks
  private IScoredTagService service;

  private static IScoredGameRoom room(String url, String tags) {
    IScoredGameRoom room = new IScoredGameRoom();
    room.setUrl(url);
    room.setTags(tags);
    return room;
  }

  private static Competition subscription(long id, String url) {
    Competition c = new Competition();
    c.setId(id);
    c.setType("ISCORED");
    c.setUrl(url);
    c.setVpsTableId("T1");
    return c;
  }

  @Test
  void removeTags_keepsTagsOfOtherRoomAndUser() {
    IScoredSettings settings = new IScoredSettings();
    settings.setGameRooms(List.of(room("a", "iscored,roomA"), room("b", "iscored,roomB")));
    when(preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class)).thenReturn(settings);
    when(competitionService.getIScoredSubscriptions()).thenReturn(List.of(subscription(2, "b")));
    Game game = new Game();
    game.setId(5);
    game.setExtTableId("T1");
    TableDetails details = new TableDetails();
    details.setTags("mine,iscored,roomA,roomB");
    when(frontendService.getTableDetails(5)).thenReturn(details);

    service.removeTags(subscription(1, "a"), game);

    assertEquals("mine,iscored,roomB", details.getTags());
  }
}
