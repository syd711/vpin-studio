package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.Comparator;
import java.util.List;

/**
 * The emulators of the Standalone mode, which has no frontend that stores them, in the "Emulators" table.
 * <p>
 * The system properties only have the installation the installer has been run with. They select the Standalone mode and
 * are used once per run of the installer: to create the default emulator in the empty table, or to change it when the
 * installer has been run again. They are never written here.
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
    applyInstaller(emulators);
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
    applyProperties(emulator, installationDir, properties);
    LOG.info("Created the default emulator from the system properties: {}", installationDir);
    return repository.save(emulator);
  }

  /**
   * The installer has been run again since the default emulator was created: the installation selected there replaces the
   * one of the default emulator. Without a new run, the emulator may have been changed in the Studio and is kept.
   */
  private void applyInstaller(@NonNull List<StandaloneEmulator> emulators) {
    PropertiesStore properties = systemService.getSystemProperties();
    String installedAt = getInstalledAt(properties);
    String installationDir = StringUtils.trimToNull(properties.get(SystemInfo.STANDALONE_INSTALLATION_DIR));
    StandaloneEmulator emulator = emulators.stream().filter(e -> e.getId() == DEFAULT_EMULATOR_ID).findFirst().orElse(null);
    if (installedAt == null || installationDir == null || emulator == null || installedAt.equals(emulator.getInstalledAt())) {
      return;
    }

    File folder = new File(installationDir);
    boolean otherEmulator = emulators.stream()
        .anyMatch(e -> e != emulator && !e.isDeleted() && e.getInstallationDir() != null && new File(e.getInstallationDir()).equals(folder));
    if (otherEmulator) {
      // its tables would be listed twice
      LOG.info("The installation selected in the installer already has its own emulator, the default one is kept: {}", installationDir);
      emulator.setInstalledAt(installedAt);
    }
    else {
      String oldDir = emulator.getInstallationDir();
      if (emulator.getName() == null || (oldDir != null && emulator.getName().equals(new File(oldDir).getName()))) {
        emulator.setName(folder.getName());
      }
      applyProperties(emulator, installationDir, properties);
      emulator.setEnabled(true);
      LOG.info("The installer has been run again, changed the default emulator from {} to {}", oldDir, installationDir);
    }
    repository.save(emulator);
  }

  private static void applyProperties(@NonNull StandaloneEmulator emulator, @NonNull String installationDir, @NonNull PropertiesStore properties) {
    emulator.setInstallationDir(installationDir);
    emulator.setTablesDir(StringUtils.trimToNull(properties.get(SystemInfo.STANDALONE_TABLES_DIR)));
    emulator.setExecutable(StringUtils.trimToNull(properties.get(SystemInfo.STANDALONE_EXECUTABLE)));
    emulator.setInstalledAt(getInstalledAt(properties));
  }

  @Nullable
  private static String getInstalledAt(@NonNull PropertiesStore properties) {
    return StringUtils.trimToNull(properties.get(SystemInfo.STANDALONE_INSTALLED_AT));
  }

  @NonNull
  public synchronized StandaloneEmulator save(@NonNull StandaloneEmulator emulator) {
    if (emulator.getId() == DEFAULT_EMULATOR_ID && emulator.getInstalledAt() == null) {
      // otherwise the values of the installer would replace the saved ones on the next start
      emulator.setInstalledAt(getInstalledAt(systemService.getSystemProperties()));
    }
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
