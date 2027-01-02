package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.ui.tables.dialogs.TableFolderMatcher.TableFolder;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TableFolderMatcherTest {
  private static final String KING_KONG_VPMU = "King Kong Myth of Terror Island (Stern 2025) (VPMU)";

  private static final List<TableFolder> FOLDERS = List.of(
      folder("Twister (Sega 1996)"),
      folder(KING_KONG_VPMU),
      folder("Medieval Madness (Williams 1997)"),
      folder("Backups"),
      folder("My Ape", "kong"));

  @Test
  public void testVpsEntry() {
    // the folder with a table of the same VPS entry wins over the similar name
    assertEquals(List.of("My Ape", KING_KONG_VPMU), TableFolderMatcher.findMatches(FOLDERS, kingKong(), "Kong v2"));
  }

  @Test
  public void testTableNameOnly() {
    assertEquals(List.of(KING_KONG_VPMU),
        TableFolderMatcher.findMatches(FOLDERS, null, "King Kong Myth of Terror Island (Stern 2025) v1.2"));
  }

  @Test
  public void testNoMatch() {
    assertTrue(TableFolderMatcher.findMatches(FOLDERS, null, "Attack from Mars (Bally 1995)").isEmpty());
    assertTrue(TableFolderMatcher.findMatches(FOLDERS, null, null).isEmpty());
  }

  @Test
  public void testMissingManufacturer() {
    List<TableFolder> folders = List.of(folder("Twister"), folder("Twister (Sega 1996)"));
    assertTrue(TableFolderMatcher.findMatches(folders, null, "Twister").contains("Twister"));
    assertEquals(2, TableFolderMatcher.findMatches(folders, null, "Twister (Sega 1996)").size());
  }

  @Test
  public void testLimit() {
    List<TableFolder> folders = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      folders.add(folder("Folder " + i, "kong"));
    }
    assertEquals(TableFolderMatcher.MAX_MATCHES, TableFolderMatcher.findMatches(folders, kingKong(), null).size());
  }

  @Test
  public void testTableFolderName() {
    assertEquals("Kong (VPMU)", TableFolderMatcher.getTableFolderName("C:\\vPinball\\Tables\\", "c:\\vpinball\\tables\\Kong (VPMU)"));
    assertEquals("Kong", TableFolderMatcher.getTableFolderName("/home/pin/tables", "/home/pin/tables/Kong/"));
    assertNull(TableFolderMatcher.getTableFolderName("C:\\Tables", "C:\\Tables"));
    assertNull(TableFolderMatcher.getTableFolderName("C:\\Tables", "C:\\Tables\\Stern\\Kong"));
    assertNull(TableFolderMatcher.getTableFolderName("C:\\Tables", "C:\\Tables (Backups)\\Kong"));
    assertNull(TableFolderMatcher.getTableFolderName("C:\\Tables", null));
  }

  private static VpsTable kingKong() {
    VpsTable table = new VpsTable();
    table.setId("kong");
    table.setName("King Kong Myth of Terror Island");
    table.setManufacturer("Stern");
    table.setYear(2025);
    return table;
  }

  private static TableFolder folder(String name, String... vpsTableIds) {
    return new TableFolder(name, Set.of(vpsTableIds));
  }
}
