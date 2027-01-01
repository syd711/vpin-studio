package de.mephisto.vpin.server.frontend.popper;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class PlaylistSqlTest {

  @Test
  void addEmulator_everyComparison() {
    assertThat(PlaylistSql.addEmulator("Select * from Games where EMUID=1 AND visible=1 Order BY GameDisplay", 1, 7))
        .isEqualTo("Select * from Games where (EMUID=1 OR EMUID=7) AND visible=1 Order BY GameDisplay");
    assertThat(PlaylistSql.addEmulator("SELECT * FROM Games g WHERE g.EmuId = 1 OR g.\"EmuId\"=2", 1, 7))
        .isEqualTo("SELECT * FROM Games g WHERE (g.EmuId=1 OR g.EmuId=7) OR g.\"EmuId\"=2");
    assertThat(PlaylistSql.addEmulator("SELECT * FROM Games WHERE EMUID IN (1, 2)", 1, 7)).isEqualTo("SELECT * FROM Games WHERE EMUID IN (1, 2,7)");
  }

  @Test
  void addEmulator_unchanged() {
    for (String sql : new String[]{"SELECT * FROM Games WHERE EMUID=11", "SELECT * FROM Games WHERE EMUID<>1", "SELECT * FROM Games WHERE EMUID NOT IN (1)",
        "SELECT * FROM Games WHERE EMUID=1 OR EMUID=7", "SELECT * FROM Games WHERE EMUID IN (1,7)", "SELECT * FROM Games WHERE visible=1", "", null}) {
      assertThat(PlaylistSql.addEmulator(sql, 1, 7)).isEqualTo(sql);
    }
  }
}
