package de.mephisto.vpin.server.frontend.standalone;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StandaloneEmulatorRepository extends JpaRepository<StandaloneEmulator, Integer> {
}
