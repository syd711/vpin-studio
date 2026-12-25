package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.utils.PropertiesStore;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.server.frontend.GameEntry;
import de.mephisto.vpin.server.frontend.GameEntryRepository;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static de.mephisto.vpin.restclient.util.OSUtil.isWindows;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * The emulators of the Standalone mode are stored in the database, the system properties only create the first one.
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
  private String initialProperties;
  /** The "Emulators" table */
  private final Map<Integer, StandaloneEmulator> rows = new HashMap<>();

  @BeforeEach
  void setUp() throws IOException {
    propertiesFile = new File(folder, "system.properties");
    vpx108 = installation("VisualPinball", "Table A");
    vpx109 = installation("VisualPinball109", "Table B");
    PropertiesStore store = PropertiesStore.create(propertiesFile);
    store.set("visualPinball.installationDir", vpx108.getAbsolutePath());
    store.set("startup.delay", "5");
    initialProperties = Files.readString(propertiesFile.toPath());
    connector = createConnector();
  }

  /**
   * The properties only have the values of the installation, whatever is changed later.
   */
  @AfterEach
  void systemPropertiesAreNeverWritten() throws IOException {
    assertThat(Files.readString(propertiesFile.toPath())).isEqualTo(initialProperties);
  }

  private StandaloneConnector createConnector() {
    systemService = mock(SystemService.class);
    when(systemService.getSystemProperties()).thenAnswer(i -> PropertiesStore.create(propertiesFile));
    GameEntryRepository repository = mock(GameEntryRepository.class);
    Map<Integer, GameEntry> entries = new HashMap<>();
    when(repository.findAll()).thenAnswer(i -> new ArrayList<>(entries.values()));
    when(repository.save(any())).thenAnswer(i -> {
      GameEntry e = i.getArgument(0);
      entries.put(e.getId(), e);
      return e;
    });
    StandaloneEmulatorRepository emulatorRepository = mock(StandaloneEmulatorRepository.class);
    when(emulatorRepository.findAll()).thenAnswer(i -> new ArrayList<>(rows.values()));
    when(emulatorRepository.save(any())).thenAnswer(i -> {
      StandaloneEmulator e = i.getArgument(0);
      rows.put(e.getId(), e);
      return e;
    });
    StandaloneConnector c = new StandaloneConnector();
    ReflectionTestUtils.setField(c, StandaloneConnector.class, "systemService", systemService, SystemService.class);
    ReflectionTestUtils.setField(c, "gameEntryRepository", repository);
    MameService mameService = mock(MameService.class);
    when(mameService.resolveMAMENameFor("pacman")).thenReturn("Pac-Man");
    ReflectionTestUtils.setField(c, "mameService", mameService);
    ReflectionTestUtils.setField(c, "emulatorStore", new StandaloneEmulatorStore(emulatorRepository, systemService));
    ReflectionTestUtils.setField(c, "playlistRepository", mock(StandalonePlaylistRepository.class));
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

  @Test
  void installerProperties_createTheDefaultEmulator() {
    assertThat(connector.getEmulators()).hasSize(1);
    GameEmulator emulator = connector.getEmulator(1);
    assertThat(emulator.getName()).isEqualTo("VisualPinball");
    assertThat(emulator.isEnabled()).isTrue();
    assertThat(emulator.getExeName()).isEqualTo(DEFAULT_EXE);
    assertThat(emulator.getGamesFolder()).isEqualTo(new File(vpx108, "Tables"));
    assertThat(connector.getGames()).extracting(Game::getGameDisplayName).containsExactly("Table A");

    StandaloneEmulator row = rows.get(1);
    assertThat(row.getName()).isEqualTo("VisualPinball");
    assertThat(row.getInstallationDir()).isEqualTo(vpx108.getAbsolutePath());
    assertThat(row.getTablesDir()).isNull();
    assertThat(row.getExecutable()).isNull();
  }

  @Test
  void installerProperties_withTablesFolderAndExecutable() throws IOException {
    rows.clear();
    File tables = Files.createDirectory(new File(folder, "Other Tables").toPath()).toFile();
    PropertiesStore store = PropertiesStore.create(propertiesFile);
    store.set("visualPinball.tablesFolder", tables.getAbsolutePath());
    store.set("visualPinball.executable", GL);
    initialProperties = Files.readString(propertiesFile.toPath());

    GameEmulator emulator = createConnector().getEmulator(1);

    assertThat(emulator.getGamesFolder()).isEqualTo(tables);
    assertThat(emulator.getExeName()).isEqualTo(GL);
  }

  @Test
  void installerProperties_withoutFolder_areNotStored() throws IOException {
    rows.clear();
    PropertiesStore.create(propertiesFile).remove("visualPinball.installationDir");
    initialProperties = Files.readString(propertiesFile.toPath());

    assertThat(createConnector().getEmulator(1).isValid()).isFalse();
    assertThat(rows).isEmpty();
  }

  @Test
  void saveEmulator_addsAnInstallation_thatSurvivesARestart() {
    int gameId = connector.getGames().getFirst().getId();

    GameEmulator saved = connector.saveEmulator(newEmulator("VPX 10.9", vpx109));

    assertThat(saved.getId()).isEqualTo(2);
    assertThat(rows.get(2).getInstallationDir()).isEqualTo(vpx109.getAbsolutePath());
    assertThat(rows.get(1).getInstallationDir()).isEqualTo(vpx108.getAbsolutePath());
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
    assertThat(rows.get(2).getTablesDir()).isNull();
    assertThat(rows.get(2).getExecutable()).isNull();

    File tables = Files.createDirectory(new File(folder, "Other Tables").toPath()).toFile();
    saved.setGamesDirectory(tables.getAbsolutePath());
    saved.setExeName(GL);
    saved.setEnabled(false);
    saved = connector.saveEmulator(saved);
    assertThat(rows.get(2).getTablesDir()).isEqualTo(tables.getAbsolutePath());
    assertThat(saved.getExe()).isEqualTo(new File(vpx109, GL));
    assertThat(saved.isEnabled()).isFalse();
    assertThat(connector.getGamesByEmulator(2)).isEmpty();
  }

  @Test
  void saveEmulator_defaultEmulator_winsOverTheInstallerProperties() {
    GameEmulator emulator = connector.getEmulator(1);
    emulator = copy(emulator);
    emulator.setInstallationDirectory(vpx109.getAbsolutePath());
    emulator.setGamesDirectory(null);

    connector.saveEmulator(emulator);

    assertThat(rows.get(1).getInstallationDir()).isEqualTo(vpx109.getAbsolutePath());
    verify(systemService).setStandaloneInstallationFolder(vpx109);
    assertThat(connector.getGames()).extracting(Game::getGameDisplayName).containsExactly("Table B");

    connector = createConnector();
    verify(systemService).setStandaloneInstallationFolder(vpx109);
    assertThat(connector.getEmulator(1).getInstallationFolder()).isEqualTo(vpx109);
  }

  private void runInstaller(File install, String executable, String installedAt) throws IOException {
    PropertiesStore store = PropertiesStore.create(propertiesFile);
    store.set("visualPinball.installationDir", install.getAbsolutePath());
    if (executable != null) {
      store.set("visualPinball.executable", executable);
    }
    store.set("visualPinball.installedAt", installedAt);
    initialProperties = Files.readString(propertiesFile.toPath());
    connector = createConnector();
  }

  @Test
  void installerRunAgain_changesTheDefaultEmulatorOnce() throws IOException {
    runInstaller(vpx109, GL, "1");
    GameEmulator emulator = connector.getEmulator(1);
    assertThat(emulator.getInstallationFolder()).isEqualTo(vpx109);
    assertThat(emulator.getName()).isEqualTo("VisualPinball109");
    assertThat(emulator.getExeName()).isEqualTo(GL);

    // changed in the Studio afterwards
    emulator = copy(emulator);
    emulator.setInstallationDirectory(vpx108.getAbsolutePath());
    emulator.setGamesDirectory(new File(vpx108, "Tables").getAbsolutePath());
    connector.saveEmulator(emulator);
    assertThat(createConnector().getEmulator(1).getInstallationFolder()).isEqualTo(vpx108);

    runInstaller(vpx109, GL, "2");
    assertThat(connector.getEmulator(1).getInstallationFolder()).isEqualTo(vpx109);
  }

  @Test
  void installerRunAgain_folderOfAnotherEmulator_isNotAddedTwice() throws IOException {
    connector.saveEmulator(newEmulator("VPX 10.9", vpx109));
    runInstaller(vpx109, null, "1");
    assertThat(connector.getEmulator(1).getInstallationFolder()).isEqualTo(vpx108);
    assertThat(connector.getEmulator(2).getInstallationFolder()).isEqualTo(vpx109);
  }

  @Test
  void saveEmulator_rejectsMissingFolders() {
    GameEmulator emulator = copy(connector.getEmulator(1));
    emulator.setInstallationDirectory("");
    assertThatThrownBy(() -> connector.saveEmulator(emulator)).isInstanceOf(ResponseStatusException.class);
    emulator.setInstallationDirectory(new File(folder, "missing").getAbsolutePath());
    assertThatThrownBy(() -> connector.saveEmulator(emulator)).isInstanceOf(ResponseStatusException.class);
    assertThat(rows.get(1).getInstallationDir()).isEqualTo(vpx108.getAbsolutePath());
  }

  @Test
  void saveEmulator_withoutFolders_canBeConfiguredLater() {
    GameEmulator saved = connector.saveEmulator(newEmulator("New", null));

    assertThat(saved.isValid()).isFalse();
    assertThat(createConnector().getEmulator(2).getName()).isEqualTo("New");
  }

  @Test
  void deleteEmulator_survivesARestart_andDoesNotReuseTheId() {
    connector.saveEmulator(newEmulator("VPX 10.9", vpx109));

    assertThat(connector.deleteEmulator(2)).isTrue();
    assertThat(connector.getEmulators()).hasSize(1);
    connector = createConnector();
    assertThat(connector.getEmulators()).hasSize(1);
    assertThat(connector.deleteEmulator(2)).isFalse();
    assertThat(connector.saveEmulator(newEmulator("VPX 10.9", vpx109)).getId()).isEqualTo(3);
  }

  @Test
  void deleteEmulator_defaultEmulator_isKept() {
    assertThat(connector.deleteEmulator(1)).isFalse();
    assertThat(rows.get(1).getInstallationDir()).isEqualTo(vpx108.getAbsolutePath());
  }

  private GameEmulator newEmulator(EmulatorType type, String... files) throws IOException {
    File install = new File(folder, type.name());
    install.mkdirs();
    for (String name : files) {
      File file = new File(install, name);
      file.getParentFile().mkdirs();
      file.createNewFile();
    }
    GameEmulator emulator = newEmulator(type.name(), install);
    emulator.setType(type);
    return emulator;
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void futurePinball() throws IOException {
    GameEmulator saved = connector.saveEmulator(newEmulator(EmulatorType.FuturePinball,
        "Future Pinball.exe", "BAM/FPLoader.exe", "Tables/Jaws.fpt", "Tables/Other.vpx"));

    assertThat(rows.get(2).getExecutable()).isNull();
    assertThat(rows.get(2).getTablesDir()).isNull();
    connector = createConnector();
    GameEmulator emulator = connector.getEmulator(saved.getId());
    assertThat(emulator.getType()).isEqualTo(EmulatorType.FuturePinball);
    assertThat(emulator.getExe()).isEqualTo(new File(folder, "FuturePinball/BAM/FPLoader.exe"));
    assertThat(connector.getGamesByEmulator(2)).extracting(Game::getGameFileName).containsExactly("Jaws.fpt");

    // the executable of the form is the detected one, so it is still not stored
    connector.saveEmulator(emulator);
    assertThat(rows.get(2).getExecutable()).isNull();
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void futurePinball_withoutBam() throws IOException {
    connector.saveEmulator(newEmulator(EmulatorType.FuturePinball, "Future Pinball.exe"));
    assertThat(connector.getEmulator(2).getExeName()).isEqualTo("Future Pinball.exe");
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void visualPinball9() throws IOException {
    connector.saveEmulator(newEmulator(EmulatorType.VisualPinball9, "VPinball994.exe", "VPinballX64.exe", "Tables/Old.vpt", "Tables/New.vpx"));
    assertThat(connector.getEmulator(2).getExeName()).isEqualTo("VPinball994.exe");
    assertThat(connector.getGamesByEmulator(2)).extracting(Game::getGameFileName).containsExactly("Old.vpt");
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void mame_hasTheRomsWithTheirNames_andNoInfoFiles() throws IOException {
    connector.saveEmulator(newEmulator(EmulatorType.MAME, "mame.exe", "roms/pacman.zip"));

    Game game = connector.getGamesByEmulator(2).getFirst();
    assertThat(game.getGameDisplayName()).isEqualTo("Pac-Man");
    assertThat(connector.getTableDetails(game.getId()).getRomName()).isEqualTo("pacman");
    assertThat(connector.getEmulator(2).getExeName()).isNullOrEmpty();
    connector.vpsLink(game.getId(), "abc", "def");
    assertThat(new File(folder, "MAME/roms").list()).containsExactly("pacman.zip");
  }

  /**
   * The table lists are shared by all emulators of the type.
   */
  @Test
  @EnabledOnOs(OS.WINDOWS)
  void steamGames_haveTheBundledTables() throws IOException {
    String resources = SystemInfo.RESOURCES;
    SystemInfo.RESOURCES = "../resources/";
    try {
      assertBundledTables();
    }
    finally {
      SystemInfo.RESOURCES = resources;
    }
  }

  private void assertBundledTables() throws IOException {
    for (EmulatorType type : List.of(EmulatorType.ZenFX, EmulatorType.ZenFX3, EmulatorType.PinballM, EmulatorType.Zaccaria)) {
      int first = connector.saveEmulator(newEmulator(type, "game.exe")).getId();
      int second = connector.saveEmulator(newEmulator(type, "game.exe")).getId();

      List<Game> games = connector.getGamesByEmulator(first);
      assertThat(games).as(type.name()).isNotEmpty();
      assertThat(connector.getGamesByEmulator(second)).hasSameSizeAs(games);
      for (Game game : games) {
        assertThat(game.getGameDisplayName()).isNotBlank();
        assertThat(connector.getTableDetails(game.getId()).getEmulatorId()).isEqualTo(first);
      }
      assertThat(new File(folder, type.name()).list()).containsExactly("game.exe");
    }
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void theTypeOfAnEmulatorIsNotChanged() throws IOException {
    GameEmulator fp = newEmulator(EmulatorType.FuturePinball, "Future Pinball.exe");
    fp.setId(connector.saveEmulator(fp).getId());
    fp.setType(EmulatorType.VisualPinball);
    assertThat(connector.saveEmulator(fp).getType()).isEqualTo(EmulatorType.FuturePinball);
  }

  private GameEmulator copy(GameEmulator source) {
    GameEmulator emulator = newEmulator(source.getName(), source.getInstallationFolder());
    emulator.setId(source.getId());
    emulator.setGamesDirectory(source.getGamesDirectory());
    emulator.setExeName(source.getExeName());
    return emulator;
  }
}
