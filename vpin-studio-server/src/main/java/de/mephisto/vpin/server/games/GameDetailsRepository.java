package de.mephisto.vpin.server.games;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GameDetailsRepository extends JpaRepository<GameDetails, Long> {

  GameDetails findByPupId(int pupId);

  @Query(value = "SELECT * FROM GameDetails g WHERE g.pupId = ?1 ORDER BY createdAt DESC", nativeQuery = true)
  List<GameDetails> findAllByPupId(int pupId);

  List<GameDetails> findByRomName(String rom);

  @Query(value = "SELECT g.pupId FROM GameDetails g WHERE g.pupId IS NOT NULL AND g.pupId > 0", nativeQuery = true)
  List<Integer> findAllPupIds();

  @Modifying
  @Query("UPDATE GameDetails g SET g.extTableId = :extTableId, g.extTableVersionId = :extTableVersionId, "
      + "g.tableVersion = CASE WHEN g.tableVersion IS NULL OR g.tableVersion = '' THEN :tableVersion ELSE g.tableVersion END "
      + "WHERE g.pupId = :pupId AND (g.extTableId IS NULL OR g.extTableId = '')")
  int linkVpsTableIfUnlinked(@Param("pupId") int pupId, @Param("extTableId") String extTableId,
                             @Param("extTableVersionId") String extTableVersionId, @Param("tableVersion") String tableVersion);

  @Modifying
  @Query("UPDATE GameDetails g SET g.extTableId = :extTableId, g.extTableVersionId = :extTableVersionId, g.vpsAutoMatched = true, "
      + "g.tableVersion = CASE WHEN g.tableVersion IS NULL OR g.tableVersion = '' THEN :tableVersion ELSE g.tableVersion END "
      + "WHERE g.pupId = :pupId AND (g.extTableId IS NULL OR g.extTableId = '') "
      + "AND (g.vpsAutoMatched IS NULL OR g.vpsAutoMatched = false)")
  int saveVpsAutoMatch(@Param("pupId") int pupId, @Param("extTableId") String extTableId,
                       @Param("extTableVersionId") String extTableVersionId, @Param("tableVersion") String tableVersion);

  @Modifying
  @Query(value = "DELETE FROM GameDetails WHERE pupId IN (:ids)", nativeQuery = true)
  void deleteByPupId(@Param("ids") List<Long> ids);
}
