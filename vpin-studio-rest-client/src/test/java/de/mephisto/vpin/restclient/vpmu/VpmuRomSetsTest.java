package de.mephisto.vpin.restclient.vpmu;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

public class VpmuRomSetsTest {

  @Test
  void exactSets() {
    assertTrue(VpmuRomSets.getAll().size() >= 138);
    VpmuRomSet ghostbusters = VpmuRomSets.get("GBUST_117h");
    assertNotNull(ghostbusters);
    assertFalse(ghostbusters.playedByVpmu());
    assertFalse(ghostbusters.needsKey());

    VpmuRomSet dune = VpmuRomSets.get("dune_261117");
    assertNotNull(dune);
    assertTrue(dune.playedByVpmu());
    assertEquals(2, dune.keys());
    assertTrue(dune.downloadNeeded());
    assertEquals(34, dune.downloadSize());
    assertEquals(List.of("BOF_DUNE_20261117.zip"), dune.files());
    assertNotNull(VpmuRomSets.get("tbl_115"));
    assertTrue(VpmuRomSets.get("tbl_115").gameFolder());
  }

  @Test
  void romsPlayedFromAnotherFile() {
    assertEquals(List.of("bm66_114s", "bm66_114h"), VpmuRomSets.getRomFileNames("bm66_114s"));
    assertEquals(List.of("bm66_114h"), VpmuRomSets.getRomFileNames("bm66_114h"));
    assertEquals(List.of("mm_109c"), VpmuRomSets.getRomFileNames("mm_109c"));
    // each of them has to exist
    VpmuRomSets.getAll().stream().filter(s -> s.playsFrom() != null).forEach(s -> assertNotNull(VpmuRomSets.get(s.playsFrom())));
  }

  private static final String README = """
      ## Supported machines
      ### Stern SPIKE 2
      | Machine | Set |
      |---|---|
      | Godzilla (Pro 9.99.0) | `godzilla_999` |
      | New Machine (Pro 1.00.0) | `newgame_100` |

      ### Barrels of Fun
      | Machine | Set |
      |---|---|
      | Dune (2027.01.01) | `dune_270101` |

      ### Pinball Brothers
      | Alien (4.0) | `alien_40` |

      Heighway Pinball's:

      | Machine | Set |
      |---|---|
      | Alien (Heighway 1.8) | `alienh_18` |

      ## Making a ROM set
      | Game | The update you give | Key | Fetched once, after you agree |
      |---|---|---|---|
      | Dune | `dune.fun` (unzip `BOF_DUNE_20270101.zip` first) | a passphrase, then a key | Godot (34 MB, from its makers) |
      | Alien | the `.iso`; for 4.14 also `pbap414.upd` | no | nothing |
      | Alien (Heighway Pinball) | `hpa14.img.gz`; for 1.8 also `hpa18.upd` | no | nothing |
      | Other | `no.set` | yes | nothing |
      """;

  @Test
  void readme() {
    Map<String, VpmuRomSet> sets = VpmuRomSets.parseReadme(README).stream().collect(Collectors.toMap(VpmuRomSet::name, s -> s));
    assertEquals(Set.of("godzilla_999", "newgame_100", "dune_270101", "alien_40", "alienh_18"), sets.keySet());
    assertEquals(new VpmuRomSet("newgame_100", "Stern SPIKE 2", "New Machine (Pro 1.00.0)", true, 0, false, false, List.of(), 0, null), sets.get("newgame_100"));
    assertEquals(new VpmuRomSet("dune_270101", "Barrels of Fun", "Dune (2027.01.01)", true, 2, true, false, List.of("BOF_DUNE_20270101.zip"), 34, null), sets.get("dune_270101"));
    assertEquals(List.of(".iso"), sets.get("alien_40").files());
    assertEquals(List.of("hpa14.img.gz", "hpa18.upd"), sets.get("alienh_18").files());
    assertTrue(VpmuRomSets.parseReadme("# Something else\n| a | `b_1` |").isEmpty());
  }

  @Test
  void setsOfTheInstalledVersion() {
    int bundled = VpmuRomSets.getAll().size();
    VpmuRomSet dune = VpmuRomSets.get("dune_261117");
    try {
      VpmuRomSets.setInstalledSets(List.of(new VpmuRomSet("newgame_100", "Stern SPIKE 2", "New", true, 0, false, false, List.of(), 0, null),
          new VpmuRomSet("dune_261117", "Other", "Other", true, 0, false, false, List.of(), 0, null)));
      assertTrue(VpmuRomSets.isSupported("newgame_101"));
      assertEquals(dune, VpmuRomSets.get("dune_261117"));
      assertEquals(bundled + 1, VpmuRomSets.getAll().size());
    }
    finally {
      VpmuRomSets.setInstalledSets(List.of());
    }
    assertFalse(VpmuRomSets.isSupported("newgame_100"));
  }

  @Test
  void otherVersionsOfTheGame() {
    assertNull(VpmuRomSets.get("gbust_999h"));
    assertTrue(VpmuRomSets.isSupported("gbust_999h"));
    assertTrue(VpmuRomSets.isSupported("godzilla_118h"));
  }

  @Test
  void otherGames() {
    assertFalse(VpmuRomSets.isSupported(null));
    assertFalse(VpmuRomSets.isSupported(""));
    assertFalse(VpmuRomSets.isSupported("jp_ghostbusters"));
    assertFalse(VpmuRomSets.isSupported("mm_109c"));
    // Sega and Data East, not Stern
    assertFalse(VpmuRomSets.isSupported("godzilla"));
    assertFalse(VpmuRomSets.isSupported("tmnt_104"));
    assertFalse(VpmuRomSets.isSupported("rush_10"));
    assertTrue(VpmuRomSets.isSupported("tmnt_159h"));
  }
}
