package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.*;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class HighscoreTest extends AbstractManiaClientTest {

  private static final String VPS_TABLE_ID = "NuaJjZ2y";
  private static final String VPS_VERSION_ID = "pWAo_yo9E5";

  @Test
  public void testRecentHighscores() throws Exception {
    Cabinet cabinet = createTestCabinet();

    Account testAccount = getTestAccount();
    assertNotNull(testAccount);

    VPinManiaClient client = getClient();
    TableScore score = new TableScore();
    score.setScore(9999999999L);
    score.setCreationDate(new Date());
    score.setAccountId(testAccount.getId());
    score.setTableName("test-table");
    score.setScoreText("123.123.123");
    score.setVpsTableId(VPS_TABLE_ID);
    score.setVpsVersionId(VPS_VERSION_ID);

    TableScore written = client.getHighscoreClient().submitOrUpdate(score);
    assertNotNull(written);

    List<TableScoreDetails> recentHighscores = getClient().getHighscoreClient().getRecentHighscores();
    assertFalse(recentHighscores.isEmpty());

    List<TableScore> highscoresByAccount = getClient().getHighscoreClient().getHighscoresByAccount(testAccount.getUuid());
    assertFalse(highscoresByAccount.isEmpty());

    List<TableScore> highscoresByAccountAndTable = getClient().getHighscoreClient().getHighscoresByAccountAndTable(
        testAccount.getUuid(), VPS_TABLE_ID, VPS_VERSION_ID);
    assertFalse(highscoresByAccountAndTable.isEmpty());
  }

  @Test
  public void testDenyHighscores() throws Exception {
    Cabinet cabinet = createTestCabinet();

    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();

    TableScore score = new TableScore();
    score.setScore(100);
    score.setCreationDate(new Date());
    score.setAccountId(testAccount.getId());
    score.setTableName("test-table");
    score.setScoreText("100");
    score.setVpsTableId(VPS_TABLE_ID);
    score.setVpsVersionId(VPS_VERSION_ID);

    TableScore written = client.getHighscoreClient().submitOrUpdate(score);
    assertNotNull(written);
    assertNotNull(written.getScoreText());

    PaginatedTableScoreDetails highscoresByTable = client.getHighscoreClient().getHighscoresByTable(score.getVpsTableId());
    assertFalse(highscoresByTable.isEmpty());

    TableScoreDetails tableScore = highscoresByTable.get(0);
    DeniedScore deniedScore = tableScore.toDeniedScore(testAccount.getUuid(), "test table");
    client.getHighscoreClient().addToDenyList(deniedScore);

    List<DeniedScore> deniedScoresByTableId = client.getHighscoreClient().getDeniedScoresByTableId(score.getVpsTableId());
    assertFalse(deniedScoresByTableId.isEmpty());

    client.getHighscoreClient().removeFromDenyList(deniedScore);

    deniedScoresByTableId = client.getHighscoreClient().getDeniedScoresByTableId(score.getVpsTableId());
    assertTrue(deniedScoresByTableId.isEmpty());
  }

  @Test
  public void testHighscores() throws Exception {
    Cabinet cabinet = createTestCabinet();
    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();
    TableScore score = new TableScore();
    score.setScore(100);
    score.setCreationDate(new Date());
    score.setAccountId(testAccount.getId());
    score.setTableName("test-table");
    score.setScoreText("100");
    score.setVpsTableId(VPS_TABLE_ID);
    score.setVpsVersionId(VPS_VERSION_ID);

    TableScore written = client.getHighscoreClient().submitOrUpdate(score);
    assertNotNull(written);
    assertNotNull(written.getScoreText());
  }

  @Test
  public void testHighscoresByTablePaginated() throws Exception {
    Cabinet cabinet = createTestCabinet();
    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();

    // Submit a score first
    TableScore score = new TableScore();
    score.setScore(5000);
    score.setCreationDate(new Date());
    score.setAccountId(testAccount.getId());
    score.setTableName("test-table");
    score.setScoreText("5000");
    score.setVpsTableId(VPS_TABLE_ID);
    score.setVpsVersionId(VPS_VERSION_ID);
    client.getHighscoreClient().submitOrUpdate(score);

    // Get paginated results
    PaginatedTableScoreDetails paged = client.getHighscoreClient().getHighscoresByTable(VPS_TABLE_ID, 0, 10, null);
    assertNotNull(paged);

    // Get paginated results with version filter
    PaginatedTableScoreDetails pagedWithVersion = client.getHighscoreClient().getHighscoresByTable(
        VPS_TABLE_ID, 0, 10, VPS_VERSION_ID);
    assertNotNull(pagedWithVersion);
  }

  @Test
  public void testDeleteHighscore() throws Exception {
    Cabinet cabinet = createTestCabinet();
    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();

    // Submit a score
    TableScore score = new TableScore();
    score.setScore(999);
    score.setCreationDate(new Date());
    score.setAccountId(testAccount.getId());
    score.setTableName("test-table-delete");
    score.setScoreText("999");
    score.setVpsTableId(VPS_TABLE_ID);
    score.setVpsVersionId(VPS_VERSION_ID);

    TableScore written = client.getHighscoreClient().submitOrUpdate(score);
    assertNotNull(written);

    // Delete by VPS IDs
    boolean deleted = client.getHighscoreClient().deleteHighscore(
        testAccount.getId(), VPS_TABLE_ID, VPS_VERSION_ID);
    assertTrue(deleted);

    // Verify deletion
    List<TableScore> afterDelete = client.getHighscoreClient().getHighscoresByAccountAndTable(
        testAccount.getUuid(), VPS_TABLE_ID, VPS_VERSION_ID);
    assertTrue(afterDelete.isEmpty());
  }

  @Test
  public void testDeleteAllHighscoresForAccount() throws Exception {
    Cabinet cabinet = createTestCabinet();
    Account testAccount = getTestAccount();

    VPinManiaClient client = getClient();

    // Submit multiple scores
    for (int i = 0; i < 3; i++) {
      TableScore score = new TableScore();
      score.setScore(100 + i);
      score.setCreationDate(new Date());
      score.setAccountId(testAccount.getId());
      score.setTableName("test-table-" + i);
      score.setScoreText(String.valueOf(100 + i));
      score.setVpsTableId(VPS_TABLE_ID);
      score.setVpsVersionId(VPS_VERSION_ID);
      client.getHighscoreClient().submitOrUpdate(score);
    }

    // Delete all highscores for account
    boolean deleted = client.getHighscoreClient().deleteHighscores(testAccount.getId());
    assertTrue(deleted);

    // Verify deletion
    List<TableScore> afterDelete = client.getHighscoreClient().getHighscoresByAccount(testAccount.getUuid());
    assertTrue(afterDelete.isEmpty());
  }

  @Test
  public void testClearCache() throws Exception {
    Cabinet cabinet = createTestCabinet();
    VPinManiaClient client = getClient();

    // Get highscores (populates cache)
    client.getHighscoreClient().getHighscoresByTable(VPS_TABLE_ID);

    // Clear cache should not throw
    client.getHighscoreClient().clearTableHighscoresCache();
  }
}
