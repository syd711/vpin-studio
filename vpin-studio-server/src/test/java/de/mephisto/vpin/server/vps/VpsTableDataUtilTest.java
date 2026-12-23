package de.mephisto.vpin.server.vps;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class VpsTableDataUtilTest {
  private final VpsTable table = new VpsTable();
  private final VpsTableVersion version = new VpsTableVersion();
  private final TableDetails details = new TableDetails();

  @BeforeEach
  void setUp() {
    table.setYear(1996);
    table.setPlayers(4);
    table.setManufacturer("Sega");
    table.setType("SS");
    table.setIpdbUrl("https://www.ipdb.org/machine.cgi?id=3976");
    table.setTheme(List.of("Movie", "Weather"));
    table.setDesigners(List.of("A", "B"));
    version.setVersion("1.2");
    version.setAuthors(List.of("X", "Y"));
    version.setComment("line 1\nline 2");
    version.setFeatures(List.of("VR", "nFozzy"));

    details.setGameYear(1996);
    details.setNumberOfPlayers(4);
    details.setManufacturer("Sega");
    details.setGameType("SS");
    details.setUrl("https://www.ipdb.org/machine.cgi?id=3976");
    details.setIPDBNum("3976");
    details.setGameTheme("Movie,Weather");
    details.setDesignedBy("A,B");
    details.setGameVersion("1.2");
    details.setAuthor("X, Y");
    details.setExtraDetails("VPS Comment:\r\nline 1\r\nline 2\r\n\r\ndescription");
    details.setTags("Favorite,VR,nfozzy");
  }

  @Test
  void removesAllVpsValues() {
    VpsTableDataUtil.removeVpsData(details, table, version, "description");

    assertNull(details.getGameYear());
    assertEquals(0, details.getNumberOfPlayers());
    assertEquals("", details.getManufacturer());
    assertEquals("", details.getGameType());
    assertEquals("", details.getUrl());
    assertEquals("", details.getIPDBNum());
    assertEquals("", details.getGameTheme());
    assertEquals("", details.getDesignedBy());
    assertEquals("", details.getGameVersion());
    assertEquals("", details.getAuthor());
    assertEquals("description", details.getExtraDetails());
    assertEquals("Favorite", details.getTags());
  }

  @Test
  void keepsValuesChangedByTheUser() {
    details.setGameYear(1997);
    details.setAuthor("X, Y, Me");
    details.setExtraDetails("my notes");

    VpsTableDataUtil.removeVpsData(details, table, version, null);

    assertEquals(1997, details.getGameYear());
    assertEquals("X, Y, Me", details.getAuthor());
    assertEquals("my notes", details.getExtraDetails());
  }

  @Test
  void withoutVersion_keepsVersionValues() {
    VpsTableDataUtil.removeVpsData(details, table, null, null);

    assertEquals("", details.getManufacturer());
    assertEquals("X, Y", details.getAuthor());
    assertEquals("Favorite,VR,nfozzy", details.getTags());
  }

  @Test
  void emptyVpsEntry_changesNothing() {
    VpsTableDataUtil.removeVpsData(details, new VpsTable(), new VpsTableVersion(), null);

    assertEquals(1996, details.getGameYear());
    assertEquals("Sega", details.getManufacturer());
    assertEquals("Favorite,VR,nfozzy", details.getTags());
  }

  @Test
  void replacesFeatureTags() {
    List<String> known = List.of("VR", "nFozzy", "MOD");
    assertEquals("Favorite,VR,MOD", VpsTableDataUtil.replaceFeatureTags("Favorite,VR,nFozzy", known, List.of("vr", "MOD")));
    assertEquals("Favorite", VpsTableDataUtil.replaceFeatureTags("Favorite,VR", known, List.of()));
    assertEquals("VR,MOD", VpsTableDataUtil.replaceFeatureTags(null, null, List.of("VR", "MOD")));
  }
}
