package de.mephisto.vpin.server.doftester;

import de.mephisto.vpin.restclient.doftester.DOFCustomEvent;
import de.mephisto.vpin.restclient.doftester.ServerEventType;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class DOFCustomEventServiceTest {

  @Test
  void parsesSingleElement() {
    DOFTrigger trigger = DOFTrigger.parseElements(" e900 ");
    assertThat(trigger).isNotNull();
    assertThat(trigger.elements()).containsExactly(Map.entry("E900", 255));
  }

  @Test
  void parsesCombinedElementsWithValues() {
    DOFTrigger trigger = DOFTrigger.parseElements("S24 + W5|L88=128, $Mode = 3");
    assertThat(trigger).isNotNull();
    assertThat(trigger.elements()).containsExactly(
        Map.entry("S24", 255), Map.entry("W5", 255), Map.entry("L88", 128), Map.entry("$MODE", 3));
  }

  @Test
  void clampsValues() {
    DOFTrigger trigger = DOFTrigger.parseElements("L1=999 + L2=0");
    assertThat(trigger).isNotNull();
    assertThat(trigger.elements()).containsExactly(Map.entry("L1", 255), Map.entry("L2", 1));
  }

  @Test
  void rejectsInvalidTriggers() {
    assertThat(DOFTrigger.parseElements(null)).isNull();
    assertThat(DOFTrigger.parseElements(" ")).isNull();
    assertThat(DOFTrigger.parseElements("Shaker")).isNull();
    assertThat(DOFTrigger.parseElements("S24 +")).isNull();
    assertThat(DOFTrigger.parseElements("X12")).isNull();
    assertThat(DOFTrigger.parseElements("S24 I60")).isNull();
  }

  @Test
  void triggerTextCanBeParsedAgain() {
    Map<String, Integer> elements = new LinkedHashMap<>();
    elements.put("W8", 255);
    elements.put("$MODE", 3);
    String text = DOFTesterService.toTriggerText(new DOFTrigger(elements, false));
    assertThat(text).isEqualTo("W8 + $MODE=3");
    assertThat(DOFTrigger.parseElements(text).elements()).isEqualTo(elements);
  }

  @Test
  void matchesEnabledEventsOfTheType() {
    DOFCustomEvent allTables = event("all", ServerEventType.HIGHSCORE_CHANGED, -1);
    DOFCustomEvent table1 = event("table1", ServerEventType.HIGHSCORE_CHANGED, 1);
    DOFCustomEvent disabled = event("disabled", ServerEventType.HIGHSCORE_CHANGED, -1);
    disabled.setEnabled(false);
    DOFCustomEvent other = event("other", ServerEventType.TABLE_EXITED, -1);
    List<DOFCustomEvent> events = List.of(allTables, table1, disabled, other);

    assertThat(DOFCustomEventService.getMatchingEvents(events, ServerEventType.HIGHSCORE_CHANGED, game(1)))
        .containsExactly(allTables, table1);
    assertThat(DOFCustomEventService.getMatchingEvents(events, ServerEventType.HIGHSCORE_CHANGED, game(2)))
        .containsExactly(allTables);
    assertThat(DOFCustomEventService.getMatchingEvents(events, ServerEventType.HIGHSCORE_CHANGED, null))
        .containsExactly(allTables);
  }

  @Test
  void ignoresTheTableOfEventsWithoutTables() {
    // e.g. a table was selected and the event type was changed afterwards
    DOFCustomEvent started = event("started", ServerEventType.SERVER_STARTED, 5);
    assertThat(DOFCustomEventService.getMatchingEvents(List.of(started), ServerEventType.SERVER_STARTED, null))
        .containsExactly(started);
  }

  private static DOFCustomEvent event(String name, ServerEventType type, int gameId) {
    DOFCustomEvent event = new DOFCustomEvent();
    event.setName(name);
    event.setEventType(type);
    event.setGameId(gameId);
    event.setTrigger("E900");
    return event;
  }

  private static Game game(int id) {
    Game game = new Game();
    game.setId(id);
    return game;
  }
}
