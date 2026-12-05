package de.mephisto.vpin.server.wovp;

import de.mephisto.vpin.server.players.Player;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class WovpPlayerMatcherTest {

  private static Player player(String name) {
    Player player = new Player();
    player.setName(name);
    return player;
  }

  @Test
  void matchesTheFullName() {
    Player matthias = player("Matthias Faust");
    assertSame(matthias, WovpPlayerMatcher.match("Matthias", "Faust", List.of(player("Matthias Meier"), matthias)));
  }

  @Test
  void matchesTheInitialOfTheLastName() {
    Player matthias = player("Matthias Faust");
    assertSame(matthias, WovpPlayerMatcher.match("Matthias", "F.", List.of(player("Matthias Meier"), matthias)));
  }

  @Test
  void matchesTheFirstName_ignoringCaseAndAccents() {
    Player rene = player("rene");
    assertSame(rene, WovpPlayerMatcher.match("René", "M.", List.of(player("Anna"), rene)));
  }

  @Test
  void matchesTheCompetitionName() {
    Player player = player("Dad");
    player.setCompetitionName("Matthias F.");
    assertSame(player, WovpPlayerMatcher.match("Matthias", "F.", List.of(player("Anna"), player)));
  }

  @Test
  void doesNotGuess_whenSeveralPlayersMatch() {
    assertNull(WovpPlayerMatcher.match("Matthias", "F.", List.of(player("Matthias Faust"), player("Matthias Fischer"))));
    assertNull(WovpPlayerMatcher.match("Matthias", null, List.of(player("Matthias"), player("matthias"))));
  }

  @Test
  void returnsNull_withoutAName() {
    assertNull(WovpPlayerMatcher.match(null, " ", List.of(player("Anna"))));
    assertNull(WovpPlayerMatcher.match("Bert", "B.", List.of(player("Anna"))));
  }
}
