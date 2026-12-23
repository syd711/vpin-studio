package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.Comparator;
import java.util.List;

/**
 * The VPX installations of the Standalone mode, which has no frontend that stores them, in the "Emulators" table.
 * <p>
 * The system properties only have the installation the installer has been run with. They select the Standalone mode and
 * are used once, to create the default emulator in the empty table. They are never written here.
 */
@Service
public class StandaloneEmulatorStore {
  private final static Logger LOG = LoggerFactory.getLogger(StandaloneEmulatorStore.class);

  /** The emulator of the installer, it always exists */
  public static final int DEFAULT_EMULATOR_ID = GameEmulatorRepresentation.STANDALONE_DEFAULT_ID;

  private final StandaloneEmulatorRepository repository;
  private final SystemService systemService;

  public StandaloneEmulatorStore(@NonNull StandaloneEmulatorRepository repository, @NonNull SystemService systemService) {
    this.repository = repository;
    this.systemService = systemService;
  }

  /**
   * @return all emulators ordered by id, the default one first
   */
  @NonNull
  public synchronized List<StandaloneEmulator> getEmulators() {
    List<StandaloneEmulator> emulators = repository.findAll();
    if (emulators.isEmpty()) {
      return List.of(createDefaultEmulator());
    }
    return emulators.stream()
        .filter(e -> !e.isDeleted())
        .sorted(Comparator.comparingInt(StandaloneEmulator::getId))
        .toList();
  }

  /**
   * Without a configured installation folder, the emulator is not stored: it would never be initialized later.
   */
  private StandaloneEmulator createDefaultEmulator() {
    StandaloneEmulator emulator = new StandaloneEmulator(DEFAULT_EMULATOR_ID);
    PropertiesStore properties = systemService.getSystemProperties();
    String installationDir = StringUtils.trimToNull(properties.get(SystemInfo.STANDALONE_INSTALLATION_DIR));
    if (installationDir == null) {
      return emulator;
    }
    emulator.setName(new File(installationDir).getName());
    emulator.setInstallationDir(installationDir);
    emulator.setTablesDir(StringUtils.trimToNull(properties.get(SystemInfo.STANDALONE_TABLES_DIR)));
    emulator.setExecutable(StringUtils.trimToNull(properties.get(SystemInfo.STANDALONE_EXECUTABLE)));
    LOG.info("Created the default emulator from the system properties: {}", installationDir);
    return repository.save(emulator);
  }

  @NonNull
  public synchronized StandaloneEmulator save(@NonNull StandaloneEmulator emulator) {
    return repository.save(emulator);
  }

  /**
   * @return false for the default emulator, which can't be deleted, and unknown ids
   */
  public synchronized boolean delete(int id) {
    if (id == DEFAULT_EMULATOR_ID) {
      return false;
    }
    StandaloneEmulator emulator = getEmulators().stream().filter(e -> e.getId() == id).findFirst().orElse(null);
    if (emulator == null) {
      return false;
    }
    emulator.setDeleted(true);
    repository.save(emulator);
    return true;
  }

  /**
   * Ids are not reused, see {@link StandaloneEmulator#isDeleted()}
   */
  public synchronized int nextId() {
    return repository.findAll().stream().mapToInt(StandaloneEmulator::getId).reduce(DEFAULT_EMULATOR_ID, Math::max) + 1;
  }
}
