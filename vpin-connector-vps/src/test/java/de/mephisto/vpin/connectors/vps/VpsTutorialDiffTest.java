package de.mephisto.vpin.connectors.vps;

import de.mephisto.vpin.connectors.vps.model.VpsDiffTypes;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTutorialUrls;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class VpsTutorialDiffTest {

  private static VpsTable table(String youtubeId) {
    VpsTutorialUrls tutorial = new VpsTutorialUrls();
    tutorial.setId("tut1");
    tutorial.setTitle("Tutorial");
    tutorial.setYoutubeId(youtubeId);
    tutorial.setCreatedAt(1000L);
    tutorial.setAuthors(new ArrayList<>(List.of("Kongedam")));

    VpsTable table = new VpsTable();
    table.setId("t1");
    table.setTutorialFiles(new ArrayList<>(List.of(tutorial)));
    return table;
  }

  @Test
  public void getUrlsDoesNotGrow() {
    VpsTutorialUrls tutorial = table("abc").getTutorialFiles().getFirst();
    assertEquals(1, tutorial.getUrls().size());
    assertEquals(1, tutorial.getUrls().size());
  }

  /**
   * The in-memory table was serialized (getUrls() called) before the next VPS update, that must not count as change.
   */
  @Test
  public void unchangedTutorialIsNoUpdate() {
    VpsTable oldTable = table("abc");
    oldTable.getTutorialFiles().getFirst().getUrls();
    oldTable.getTutorialFiles().getFirst().getUrls();

    VpsDiffer differ = new VpsDiffer(table("abc"), oldTable, Collections.emptyList());
    assertTrue(differ.getChanges().isEmpty());
  }

  @Test
  public void addedTutorialIsUpdate() {
    VpsTable oldTable = table("abc");
    VpsTable newTable = table("abc");
    VpsTutorialUrls added = new VpsTutorialUrls();
    added.setId("tut2");
    added.setTitle("Another one");
    added.setYoutubeId("xyz");
    added.setCreatedAt(2000L);
    newTable.getTutorialFiles().add(added);

    VpsDiffer differ = new VpsDiffer(newTable, oldTable, Collections.emptyList());
    assertEquals(1, differ.getChanges().getChanges().size());
    assertEquals(VpsDiffTypes.tutorial, differ.getChanges().getChanges().getFirst().getDiffType());
  }
}
