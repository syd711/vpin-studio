package de.mephisto.vpin.connectors.iscored;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class IScoredGameTest {
  private static final String URL = "https://virtualpinballspreadsheet.github.io/?game=T1";

  private static IScoredGame game(String... tags) {
    IScoredGame game = new IScoredGame();
    game.setTags(List.of(tags));
    return game;
  }

  @Test
  void versionTag_requiresTheVersion() {
    IScoredGame game = game(URL + "#V1");
    assertTrue(game.matches("T1", "V1"));
    assertFalse(game.matches("T1", "V2"));
    assertFalse(game.matches("T1", null));
    assertFalse(game.matches("T1", ""));
    assertTrue(game.matchesTable("T1"));
    assertFalse(game.matchesTable("T2"));
  }

  @Test
  void allVersions_matchTablesWithoutVersion() {
    for (IScoredGame game : List.of(game(URL), game(URL + "#"), game(URL + "#V1", "vps:allversions"))) {
      assertTrue(game.matches("T1", null));
      assertTrue(game.matches("T1", "V2"));
      assertFalse(game.matches("T2", null));
      assertFalse(game.matches(null, null));
    }
  }
}
