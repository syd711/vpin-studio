package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.AbstractVPinServerTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The conditional update of the VPS link with the real database, also with the shared entities of one entity manager.
 */
@SpringBootTest
public class GameDetailsVpsLinkTest extends AbstractVPinServerTest {
  private static final int PUP_ID = 987654;

  @Autowired
  private GameDetailsRepositoryService service;

  @Autowired
  private EntityManagerFactory entityManagerFactory;

  @BeforeEach
  void createDetails() {
    GameDetails details = new GameDetails();
    details.setPupId(PUP_ID);
    details.setCreatedAt(Instant.now());
    details.setUpdatedAt(Instant.now());
    service.saveAndFlush(details);
  }

  @AfterEach
  void deleteDetails() {
    service.delete(service.findByPupId(PUP_ID));
  }

  @Test
  void linksAnUnlinkedGame() {
    assertLink(service.linkVpsTableIfUnlinked(PUP_ID, "abc123", "v1", "1.1"), "abc123", "v1", "1.1");
    assertLink(service.findByPupId(PUP_ID), "abc123", "v1", "1.1");
  }

  @Test
  void keepsAnExistingTableVersion() {
    GameDetails details = service.findByPupId(PUP_ID);
    details.setExtTableId("");
    details.setTableVersion("0.9");
    service.saveAndFlush(details);

    assertLink(service.linkVpsTableIfUnlinked(PUP_ID, "abc123", null, "1.1"), "abc123", null, "0.9");
  }

  @Test
  void withoutVersion_linksTheTableOnly() {
    Instant updatedAt = service.findByPupId(PUP_ID).getUpdatedAt();

    GameDetails result = service.linkVpsTableIfUnlinked(PUP_ID, "abc123", null, null);

    assertLink(result, "abc123", null, null);
    assertThat(result.getUpdatedAt()).isEqualTo(updatedAt);
  }

  @Test
  void unknownGame_returnsNull() {
    assertThat(service.linkVpsTableIfUnlinked(PUP_ID + 1, "abc123", "v1", "1.1")).isNull();
  }

  @Test
  void autoMatch_linksAnUnlinkedGame() {
    GameDetails result = service.saveVpsAutoMatch(PUP_ID, "abc123", "v1", "1.1");

    assertLink(result, "abc123", "v1", "1.1");
    assertThat(result.isVpsAutoMatched()).isTrue();
  }

  @Test
  void autoMatch_withoutResult_isStored() {
    GameDetails result = service.saveVpsAutoMatch(PUP_ID, null, null, null);

    assertLink(result, null, null, null);
    assertThat(result.isVpsAutoMatched()).isTrue();
  }

  @Test
  void autoMatch_keepsALinkAndAReset() {
    GameDetails details = service.findByPupId(PUP_ID);
    details.setExtTableId("def456");
    service.saveAndFlush(details);
    assertLink(service.saveVpsAutoMatch(PUP_ID, "abc123", "v1", "1.1"), "def456", null, null);

    details = service.findByPupId(PUP_ID);
    details.setExtTableId(null);
    details.setVpsAutoMatched(true);
    service.saveAndFlush(details);
    assertLink(service.saveVpsAutoMatch(PUP_ID, "abc123", "v1", "1.1"), null, null, null);
  }

  @Test
  void sharedEntityManager_linksAnUnlinkedGame() {
    withSharedEntityManager(() -> {
      GameDetails read = service.findByPupId(PUP_ID);
      assertLink(service.linkVpsTableIfUnlinked(PUP_ID, "abc123", "v1", "1.1"), "abc123", "v1", "1.1");
      assertLink(read, "abc123", "v1", "1.1");
    });
  }

  @Test
  void sharedEntityManager_keepsTheChangesOfAnotherThread() {
    withSharedEntityManager(() -> {
      assertThat(service.findByPupId(PUP_ID).getExtTableId()).isNull();
      CompletableFuture.runAsync(() -> {
        GameDetails details = service.findByPupId(PUP_ID);
        details.setExtTableId("abc123");
        details.setExtTableVersionId("v7");
        details.setTableVersion("7.0");
        details.setNotes("note");
        service.saveAndFlush(details);
      }).join();
      //the outdated entity of the entity manager
      assertThat(service.findByPupId(PUP_ID).getExtTableId()).isNull();

      GameDetails result = service.linkVpsTableIfUnlinked(PUP_ID, "abc123", "v1", "1.1");

      assertLink(result, "abc123", "v7", "7.0");
      assertThat(result.getNotes()).isEqualTo("note");
    });
    assertLink(service.findByPupId(PUP_ID), "abc123", "v7", "7.0");
  }

  /**
   * One entity manager for all calls, like in a request with spring.jpa.open-in-view, which is off.
   */
  private void withSharedEntityManager(Runnable request) {
    EntityManager entityManager = entityManagerFactory.createEntityManager();
    TransactionSynchronizationManager.bindResource(entityManagerFactory, new EntityManagerHolder(entityManager));
    try {
      request.run();
    }
    finally {
      TransactionSynchronizationManager.unbindResource(entityManagerFactory);
      entityManager.close();
    }
  }

  private static void assertLink(GameDetails details, String tableId, String versionId, String version) {
    assertThat(details.getExtTableId()).isEqualTo(tableId);
    assertThat(details.getExtTableVersionId()).isEqualTo(versionId);
    assertThat(details.getTableVersion()).isEqualTo(version);
  }
}
