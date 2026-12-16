package de.mephisto.vpin.connectors.vps.matcher;

import de.mephisto.vpin.connectors.vps.model.VpsAuthoredUrls;
import de.mephisto.vpin.connectors.vps.model.VpsFeatures;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ScriptHintsTest {
  private static final String ROM_SCRIPT = """
      ' Some Table - VPX 10.8 version by JP Salas & Flupper, version 1.2.3
      ' v1.3 Sixtoe - Added the VR room
      Option Explicit
      Const cGameName = "some_100"
      Const VRRoom = 1
      LoadVPM "01120100", "GamePlan.VBS", 3.1
      Sub Table1_Init
      End Sub
      """;

  private static final String EM_SCRIPT = """
      ' by Loserman76
      'LoadVPM is not used
      Const myVersion = "2.0.1"
      Sub Table1_Init
      End Sub
      """;

  @Test
  public void testParseRomTable() {
    ScriptHints hints = ScriptHintsParser.parse(ROM_SCRIPT);
    assertEquals(ScriptHints.TYPE_SS, hints.type());
    assertEquals(List.of("1.2.3", "1.3"), hints.versions());
    assertEquals(List.of(VpsFeatures.VR), hints.features());
    assertTrue(hints.authors().containsAll(List.of("jpsalas", "flupper", "sixtoe")));
  }

  @Test
  public void testParseTableWithoutRom() {
    ScriptHints hints = ScriptHintsParser.parse(EM_SCRIPT);
    assertNull(hints.type());
    assertEquals(List.of("2.0.1"), hints.versions());
    assertTrue(hints.features().contains(VpsFeatures.NO_ROM));
    assertFalse(hints.features().contains(VpsFeatures.VR));
    assertTrue(hints.authors().contains("loserman76"));
  }

  @Test
  public void testUnreadableScript() {
    assertNull(ScriptHintsParser.parse(null));
    assertNull(ScriptHintsParser.parse("Reading script failed for table.vpx"));
  }

  @Test
  public void testSerialize() {
    ScriptHints hints = ScriptHintsParser.parse(ROM_SCRIPT);
    assertEquals(hints, ScriptHints.parse(hints.serialize()));
    ScriptHints empty = new ScriptHints(null, List.of(), List.of(), List.of());
    assertEquals(empty, ScriptHints.parse(empty.serialize()));

    // not scanned yet or written by another parser version
    assertNull(ScriptHints.parse(null));
    assertNull(ScriptHints.parse("0" + hints.serialize().substring(1)));
  }

  @Test
  public void testVersionSelectedByHints() {
    VpsTable table = new VpsTable();
    table.setTableFiles(new ArrayList<>(List.of(
        version("other", "1.0", 1600000000000L, List.of("Bord"), List.of(VpsFeatures.MOD, VpsFeatures.NFOZZY)),
        version("match", "1.3", 1700000000000L, List.of("JPSalas", "Flupper"), List.of(VpsFeatures.VR)))));
    TableVersionMatcher matcher = new TableVersionMatcher(null);
    ScriptHints hints = ScriptHintsParser.parse(ROM_SCRIPT);

    assertEquals("match", matcher.findVersion(table, null, "", "", false, null, -1L, hints).getId());
    // the version of the filename wins
    assertEquals("other", matcher.findVersion(table, null, "", "", false, "1.0", -1L, hints).getId());
  }

  @Test
  public void testTableSelectedByRom() {
    VpsTable em = table("em", "EM", null);
    VpsTable otherRom = table("otherRom", "SS", "other_l1");
    VpsTable match = table("match", "SS", "some_101");
    List<VpsTable> tables = List.of(match, otherRom, em);
    TableMatcher matcher = new TableMatcher(null);

    assertEquals("em", matcher.findClosest(null, "Some Table", "some_100", "Some Table", null, -1, tables).getId());
    assertEquals("match", matcher.findClosest(null, "Some Table", "some_100", "Some Table", null, -1, tables, ScriptHintsParser.parse(ROM_SCRIPT)).getId());
    // an unknown ROM only excludes the EM table
    assertEquals("otherRom", matcher.findClosest(null, "Some Table", "unknown", "Some Table", null, -1, tables, ScriptHintsParser.parse(ROM_SCRIPT)).getId());
  }

  private static VpsTableVersion version(String id, String version, long createdAt, List<String> authors, List<String> features) {
    VpsTableVersion result = new VpsTableVersion();
    result.setId(id);
    result.setVersion(version);
    result.setCreatedAt(createdAt);
    result.setAuthors(authors);
    result.setFeatures(features);
    return result;
  }

  private static VpsTable table(String id, String type, String rom) {
    VpsTable result = new VpsTable();
    result.setId(id);
    result.setName("Some Table");
    result.setManufacturer("Bally");
    result.setYear(1980);
    result.setType(type);
    if (rom != null) {
      VpsAuthoredUrls romFile = new VpsAuthoredUrls();
      romFile.setVersion(rom);
      result.setRomFiles(List.of(romFile));
    }
    return result;
  }
}
