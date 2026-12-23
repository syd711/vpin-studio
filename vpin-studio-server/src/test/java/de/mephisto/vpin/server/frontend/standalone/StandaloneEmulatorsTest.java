package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.server.frontend.GameEntry;
import de.mephisto.vpin.server.frontend.GameEntryRepository;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static de.mephisto.vpin.restclient.util.OSUtil.isWindows;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * The emulators of the Standalone mode are stored in the system properties.
 */
public class StandaloneEmulatorsTest {
  private static final String GL = isWindows() ? "VPinballX_GL64.exe" : "VPinballX_GL";
  private static final String DEFAULT_EXE = isWindows() ? "VPinballX64.exe" : "VPinballX_BGFX";

  @TempDir
  File folder;

  private File propertiesFile;
  private File vpx108;
  private File vpx109;
  private SystemService systemService;
  private StandaloneConnector connector;

  @BeforeEach
  void setUp() throws IOException {
    propertiesFile = new File(folder, "system.properties");
    vpx108 = installation("VisualPinball", "Table A");
    vpx109 = installation("VisualPinball109", "Table B");
    PropertiesStore store = PropertiesStore.create(propertiesFile);
    store.set("visualPinball.installationDir", vpx108.getAbsolutePath());
    store.set("startup.delay", "5");
    connector = createConnector();
  }

  private StandaloneConnector createConnector() {
    systemService = mock(SystemService.class);
    when(systemService.getSystemProperties()).thenAnswer(i -> PropertiesStore.create(propertiesFile));
    GameEntryRepository repository = mock(GameEntryRepository.class);
    java.util.Map<Integer, GameEntry> entries = new java.util.HashMap<>();
    when(repository.findAll()).thenAnswer(i -> new java.util.ArrayList<>(entries.values()));
    when(repository.save(any())).thenAnswer(i -> {
      GameEntry e = i.getArgument(0);
      entries.put(e.getId(), e);
      return e;
    });
    StandaloneConnector c = new StandaloneConnector();
    ReflectionTestUtils.setField(c, StandaloneConnector.class, "systemService", systemService, SystemService.class);
    ReflectionTestUtils.setField(c, "gameEntryRepository", repository);
    c.reloadCache();
    return c;
  }

  private File installation(String name, String table) throws IOException {
    File install = new File(folder, name);
    File tableFile = new File(install, "Tables/" + table + "/" + table + ".vpx");
    tableFile.getParentFile().mkdirs();
    tableFile.createNewFile();
    for (String exe : List.of(DEFAULT_EXE, GL)) {
      File file = new File(install, exe);
      file.createNewFile();
      file.setExecutable(true);
    }
    return install;
  }

  private GameEmulator newEmulator(String name, File install) {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(-1);
    emulator.setType(EmulatorType.VisualPinball);
    emulator.setName(name);
    emulator.setEnabled(true);
    emulator.setInstallationDirectory(install != null ? install.getAbsolutePath() : null);
    return emulator;
  }

  private String property(String key) {
    return PropertiesStore.create(propertiesFile).get(key);
  }

  @Test
  void installerProperties_areTheDefaultEmulator() {
    assertThat(connector.getEmulators()).hasSize(1);
    GameEmulator emulator = connector.getEmulator(1);
    assertThat(emulator.getName()).isEqualTo("VisualPinball");
    assertThat(emulator.isEnabled()).isTrue();
    assertThat(emulator.getExeName()).isEqualTo(DEFAULT_EXE);
    assertThat(emulator.getGamesFolder()).isEqualTo(new File(vpx108, "Tables"));
    assertThat(connector.getGames()).extracting(Game::getGameDisplayName).containsExactly("Table A");
  }

  @Test
  void saveEmulator_addsAnInstallation_thatSurvivesARestart() {
    int gameId = connector.getGames().getFirst().getId();

    GameEmulator saved = connector.saveEmulator(newEmulator("VPX 10.9", vpx109));

    assertThat(saved.getId()).isEqualTo(2);
    assertThat(property("visualPinball.2.installationDir")).isEqualTo(vpx109.getAbsolutePath());
    assertThat(property("visualPinball.installationDir")).isEqualTo(vpx108.getAbsolutePath());
    assertThat(property("startup.delay")).isEqualTo("5");
    // the cache is updated without a reload
    assertThat(connector.getGames()).extracting(Game::getGameDisplayName).containsExactlyInAnyOrder("Table A", "Table B");

    connector = createConnector();
    assertThat(connector.getEmulators()).extracting(GameEmulator::getName).containsExactly("VisualPinball", "VPX 10.9");
    assertThat(connector.getGamesByEmulator(2)).extracting(Game::getGameDisplayName).containsExactly("Table B");
    assertThat(connector.getGamesByEmulator(1).getFirst().getId()).isEqualTo(gameId);
  }

  @Test
  void saveEmulator_storesOnlyCustomTablesFolderAndExecutable() throws IOException {
    GameEmulator saved = connector.saveEmulator(newEmulator("VPX 10.9", vpx109));
    connector.saveEmulator(saved);
    assertThat(property("visualPinball.2.tablesFolder")).isNull();
    assertThat(property("visualPinball.2.executable")).isNull();

    File tables = Files.createDirectory(new File(folder, "Other Tables").toPath()).toFile();
    saved.setGamesDirectory(tables.getAbsolutePath());
    saved.setExeName(GL);
    saved.setEnabled(false);
    saved = connector.saveEmulator(saved);
    assertThat(property("visualPinball.2.tablesFolder")).isEqualTo(tables.getAbsolutePath());
    assertThat(saved.getExe()).isEqualTo(new File(vpx109, GL));
    assertThat(saved.isEnabled()).isFalse();
    assertThat(connector.getGamesByEmulator(2)).isEmpty();
  }

  @Test
  void saveEmulator_defaultEmulator_updatesTheInstallerProperties() {
    GameEmulator emulator = connector.getEmulator(1);
    emulator = copy(emulator);
    emulator.setInstallationDirectory(vpx109.getAbsolutePath());
    emulator.setGamesDirectory(null);

    connector.saveEmulator(emulator);

    assertThat(property("visualPinball.installationDir")).isEqualTo(vpx109.getAbsolutePath());
    verify(systemService).setStandaloneInstallationFolder(vpx109);
    assertThat(connector.getGames()).extracting(Game::getGameDisplayName).containsExactly("Table B");
  }

  @Test
  void saveEmulator_rejectsMissingFolders() {
    GameEmulator emulator = copy(connector.getEmulator(1));
    emulator.setInstallationDirectory("");
    assertThatThrownBy(() -> connector.saveEmulator(emulator)).isInstanceOf(ResponseStatusException.class);
    emulator.setInstallationDirectory(new File(folder, "missing").getAbsolutePath());
    assertThatThrownBy(() -> connector.saveEmulator(emulator)).isInstanceOf(ResponseStatusException.class);
    assertThat(property("visualPinball.installationDir")).isEqualTo(vpx108.getAbsolutePath());
  }

  @Test
  void saveEmulator_withoutFolders_canBeConfiguredLater() {
    GameEmulator saved = connector.saveEmulator(newEmulator("New", null));

    assertThat(saved.isValid()).isFalse();
    assertThat(createConnector().getEmulator(2).getName()).isEqualTo("New");
  }

  @Test
  void deleteEmulator_removesItsProperties_andDoesNotReuseTheId() {
    connector.saveEmulator(newEmulator("VPX 10.9", vpx109));

    assertThat(connector.deleteEmulator(2)).isTrue();
    assertThat(connector.getEmulators()).hasSize(1);
    assertThat(PropertiesStore.create(propertiesFile).getProperties().stringPropertyNames()).noneMatch(k -> k.startsWith("visualPinball.2."));
    assertThat(connector.saveEmulator(newEmulator("VPX 10.9", vpx109)).getId()).isEqualTo(3);
  }

  @Test
  void deleteEmulator_defaultEmulator_isKept() {
    assertThat(connector.deleteEmulator(1)).isFalse();
    assertThat(property("visualPinball.installationDir")).isEqualTo(vpx108.getAbsolutePath());
  }

  private GameEmulator copy(GameEmulator source) {
    GameEmulator emulator = newEmulator(source.getName(), source.getInstallationFolder());
    emulator.setId(source.getId());
    emulator.setGamesDirectory(source.getGamesDirectory());
    emulator.setExeName(source.getExeName());
    return emulator;
  }
}
