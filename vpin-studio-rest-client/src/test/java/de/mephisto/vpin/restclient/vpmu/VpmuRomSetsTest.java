package de.mephisto.vpin.restclient.vpmu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class VpmuRomSetsTest {

  @Test
  void exactSets() {
    assertEquals(137, VpmuRomSets.getAll().size());
    VpmuRomSet ghostbusters = VpmuRomSets.get("GBUST_117h");
    assertNotNull(ghostbusters);
    assertFalse(ghostbusters.playedByVpmu());
    assertFalse(ghostbusters.keyNeeded());

    VpmuRomSet dune = VpmuRomSets.get("dune_261117");
    assertNotNull(dune);
    assertTrue(dune.playedByVpmu());
    assertTrue(dune.keyNeeded());
    assertTrue(dune.downloadNeeded());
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
