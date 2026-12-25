package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.highscores.cards.TemplateMappingRepository;
import jakarta.persistence.EntityManager;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.invoke.MethodHandles;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class GameDetailsRepositoryService {
  private static final Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private GameDetailsRepository gameDetailsRepository;

  @Autowired
  private EntityManager entityManager;

  @Autowired
  private TemplateMappingRepository templateMappingRepository;

  public GameDetails findByPupId(int pupId) {
    try {
      return gameDetailsRepository.findByPupId(pupId);
    }
    catch (IncorrectResultSizeDataAccessException e) {
      //this is a workaround for the missing non-uniqueness in the GameDetails entity.
      LOG.error("Failed to fetch game by PUP id: {}", e.getMessage());
      List<GameDetails> allByPupId = gameDetailsRepository.findAllByPupId(pupId);
      if (!allByPupId.isEmpty()) {
        GameDetails keep = selectDuplicateToKeep(allByPupId);
        for (GameDetails duplicate : allByPupId) {
          if (duplicate != keep) {
            // the kept entry may use the same card design
            gameDetailsRepository.delete(duplicate);
            LOG.warn("Deleted duplicate GameDetails entry {} of PUP id {}, kept entry {}", duplicate.getId(), pupId, keep.getId());
          }
        }
        return keep;
      }
    }
    return null;
  }

  /**
   * Duplicates were created by concurrent scans of a new game. User edits only went to one of them, so the entry with
   * the most user data is kept, on a tie the oldest one.
   */
  static GameDetails selectDuplicateToKeep(@NonNull List<GameDetails> duplicates) {
    return duplicates.stream()
        .max(Comparator.comparingInt(GameDetailsRepositoryService::userDataCount)
            .thenComparing((GameDetails d) -> d.getId() != null ? -d.getId() : Long.MIN_VALUE))
        .orElseThrow();
  }

  private static int userDataCount(@NonNull GameDetails details) {
    int count = 0;
    for (Object value : new Object[]{details.getNotes(), details.getTemplateId(), details.getInstructionCardTemplateId(),
        details.getWheelTemplateId(), details.getExtTableId(), details.getExtTableVersionId(), details.getIgnoredValidations(),
        details.getEventLog(), details.getUpdates(), details.isCardsDisabled(), details.getIgnoreUpdates()}) {
      if (value != null && !"".equals(value)) {
        count++;
      }
    }
    return count;
  }

  public List<GameDetails> findByRomName(String rom) {
    return gameDetailsRepository.findByRomName(rom);
  }

  public void saveAndFlush(@NonNull GameDetails gameDetails) {
    gameDetailsRepository.saveAndFlush(gameDetails);
  }

  /**
   * Links a game that has no VPS link yet, an existing link is kept. This is one conditional update, because an entity
   * read before may be outdated: all reads of a web request return the same instance. The other columns are not written, also
   * not the update date, which is shown as the one of the table.
   *
   * @param tableVersion only used if the game has no table version
   * @return the reloaded game details with the current link, null if there are none
   */
  @Nullable
  @Transactional
  public GameDetails linkVpsTableIfUnlinked(int pupId, @NonNull String extTableId, @Nullable String extTableVersionId, @Nullable String tableVersion) {
    gameDetailsRepository.linkVpsTableIfUnlinked(pupId, extTableId, extTableVersionId, tableVersion);
    return reload(pupId);
  }

  /**
   * Stores the result of the automatic VPS match, also that there is none (all values are null), like
   * {@link #linkVpsTableIfUnlinked}. Nothing is changed if the user has linked or reset the game in the meantime.
   *
   * @return the reloaded game details with the current link, null if there are none
   */
  @Nullable
  @Transactional
  public GameDetails saveVpsAutoMatch(int pupId, @Nullable String extTableId, @Nullable String extTableVersionId, @Nullable String tableVersion) {
    gameDetailsRepository.saveVpsAutoMatch(pupId, extTableId, extTableVersionId, tableVersion);
    return reload(pupId);
  }

  @Nullable
  private GameDetails reload(int pupId) {
    GameDetails gameDetails = gameDetailsRepository.findByPupId(pupId);
    if (gameDetails != null) {
      entityManager.refresh(gameDetails);
    }
    return gameDetails;
  }

  public void delete(@NonNull GameDetails byPupId) {
    deleteCardDesigns(byPupId);
    gameDetailsRepository.delete(byPupId);
  }

  /**
   * Deletes the own card and wheel designs of a table, shared templates are kept.
   */
  private void deleteCardDesigns(@NonNull GameDetails details) {
    for (Long templateId : new Long[]{details.getTemplateId(), details.getInstructionCardTemplateId(), details.getWheelTemplateId()}) {
      if (templateId == null) {
        continue;
      }
      try {
        templateMappingRepository.findById(templateId)
            .filter(mapping -> !mapping.getTemplate().isTemplate())
            .ifPresent(templateMappingRepository::delete);
      }
      catch (Exception e) {
        LOG.error("Failed to delete card design {}: {}", templateId, e.getMessage(), e);
      }
    }
  }

  public List<GameDetails> findAll() {
    return gameDetailsRepository.findAll();
  }

  public void deleteAll() {
    gameDetailsRepository.deleteAll();
  }

  public List<Integer> findAllPupIds() {
    return gameDetailsRepository.findAllPupIds();
  }

  @Transactional
  public void deleteByPupId(List<Long> ids) {
    if (ids.isEmpty()) {
      return;
    }
    try {
      Set<Long> pupIds = new HashSet<>(ids);
      gameDetailsRepository.findAll().stream().filter(d -> pupIds.contains((long) d.getPupId())).forEach(this::deleteCardDesigns);

      int batchSize = 999;
      for (int i = 0; i < ids.size(); i += batchSize) {
        gameDetailsRepository.deleteByPupId(ids.subList(i, Math.min(i + batchSize, ids.size())));
      }
    }
    catch (Exception e) {
      LOG.error("Failed to delete GameDetails: {}", e.getMessage());
    }
  }
}
