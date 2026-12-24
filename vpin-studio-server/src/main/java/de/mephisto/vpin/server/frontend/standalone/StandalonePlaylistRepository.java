package de.mephisto.vpin.server.frontend.standalone;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StandalonePlaylistRepository extends JpaRepository<StandalonePlaylist, Integer> {
}
