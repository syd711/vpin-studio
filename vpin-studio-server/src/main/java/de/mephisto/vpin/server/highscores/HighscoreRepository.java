package de.mephisto.vpin.server.highscores;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface HighscoreRepository extends JpaRepository<Highscore, Long> {

    Optional<Highscore> findByGameId(int gameId);

    @Query(value = "SELECT * FROM Highscores h WHERE h.raw NOT NULL ORDER BY lastModified DESC", nativeQuery = true)
    List<Highscore> findRecent();

    List<Highscore> findAllByOrderByLastModifiedDesc();

    List<Highscore> findByRawIsNotNull();

    List<Highscore> findByFilename(String filename);

    List<Highscore> findByAnonymousPlayersIsNotNull();
}
