package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.frontend.GameEntry;
import de.mephisto.vpin.server.frontend.GameEntryRepository;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

public class StandaloneConnectorTest {

  @TempDir
  File installFolder;

  private File executable(File folder, String name) throws IOException {
    File file = new File(folder, name);
    file.getParentFile().mkdirs();
    file.createNewFile();
    file.setExecutable(true);
    return file;
  }

  @Test
  void resolveExe_windows_findsVPinballExe() throws IOException {
    executable(installFolder, "VPinballX.exe");
    File x64 = executable(installFolder, "VPinballX64.exe");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, true)).isEqualTo(x64);
  }

  @Test
  void resolveExe_windows_findsBgfxOnlyInstallation() throws IOException {
    // "Visual Pinball X 10.8.1" only ships VPinballX_BGFX64.exe
    File bgfx = executable(installFolder, "VPinballX_BGFX64.exe");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, true)).isEqualTo(bgfx);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void resolveExe_standalone_prefersBgfxBuild() throws IOException {
    executable(installFolder, "VPinballX_GL");
    File bgfx = executable(installFolder, "VPinballX_BGFX");
    // the Windows binaries are not considered
    executable(installFolder, "VPinballX64.exe");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, false)).isEqualTo(bgfx);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void resolveExe_standalone_ignoresFilesThatAreNotExecutable() throws IOException {
    File bgfx = executable(installFolder, "VPinballX_BGFX");
    bgfx.setExecutable(false);
    File gl = executable(installFolder, "VPinballX_GL");

    assertThat(StandaloneConnector.resolveExe(installFolder, null, false)).isEqualTo(gl);
  }

  @Test
  void resolveExe_configuredAbsoluteLauncher_isUsed(@TempDir File binFolder) throws IOException {
    executable(installFolder, "VPinballX_BGFX");
    File wrapper = executable(binFolder, "vpx-launch.sh");

    assertThat(StandaloneConnector.resolveExe(installFolder, wrapper.getAbsolutePath(), false)).isEqualTo(wrapper);
  }

  @Test
  void resolveExe_configuredRelativeLauncher_isResolvedAgainstInstallFolder() throws IOException {
    File build = executable(installFolder, "builds/5436/VPinballX_BGFX");

    assertThat(StandaloneConnector.resolveExe(installFolder, "builds/5436/VPinballX_BGFX", false)).isEqualTo(build);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void resolveExe_missingConfiguredLauncher_fallsBackToInstallFolder() throws IOException {
    File bgfx = executable(installFolder, "VPinballX_BGFX");

    assertThat(StandaloneConnector.resolveExe(installFolder, "/does/not/exist", false)).isEqualTo(bgfx);
  }

  @Test
  void resolveExe_nothingFound_returnsPlaceholderInInstallFolder() {
    File windows = StandaloneConnector.resolveExe(installFolder, null, true);
    File standalone = StandaloneConnector.resolveExe(installFolder, null, false);

    assertThat(windows).doesNotExist().hasName("vpx_not_found.exe").hasParent(installFolder);
    assertThat(standalone).doesNotExist().hasName("vpx_not_found").hasParent(installFolder);
  }

  //------------------------------------------------ table information file

  private static final String TABLE = "Star Trek (Williams 1993)/Star Trek (Williams 1993) VPW 1.1.vpx";

  private StandaloneConnector connector(File tablesFolder) {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(1);
    emulator.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    emulator.setGamesDirectory(tablesFolder.getAbsolutePath());
    StandaloneConnector connector = spy(new StandaloneConnector());
    doReturn(emulator).when(connector).getEmulator(1);
    return connector;
  }

  private File table(File tablesFolder) throws IOException {
    File table = new File(tablesFolder, TABLE);
    table.getParentFile().mkdirs();
    table.createNewFile();
    return table;
  }

  @Test
  void getGameFromDb_readsTableInformationFile() throws IOException {
    File table = table(installFolder);
    Files.writeString(new File(table.getParentFile(), "Star Trek (Williams 1993).info").toPath(),
        "{\"Info\": {\"Title\": \"Star Trek: TNG\", \"Manufacturer\": \"Williams\", \"Year\": 1993, \"VPSId\": \"abc123\"}}");

    TableDetails details = connector(installFolder).getGameFromDb(1, TABLE);

    assertThat(details.getGameDisplayName()).isEqualTo("Star Trek: TNG");
    assertThat(details.getManufacturer()).isEqualTo("Williams");
    assertThat(details.getGameYear()).isEqualTo(1993);
    assertThat(details.getWebGameId()).isEqualTo("abc123");
    // the name stays the file name, it is not editable in Standalone mode
    assertThat(details.getGameName()).isEqualTo("Star Trek (Williams 1993) VPW 1.1");
  }

  @Test
  void getGameFromDb_withoutInformationFile_usesFileName() throws IOException {
    table(installFolder);

    TableDetails details = connector(installFolder).getGameFromDb(1, TABLE);

    assertThat(details.getGameDisplayName()).isEqualTo("Star Trek (Williams 1993) VPW 1.1");
    assertThat(details.getWebGameId()).isNull();
  }

  @Test
  void updateGameInDb_writesTableInformationFile_andKeepsOtherFields() throws IOException {
    File table = table(installFolder);
    File info = new File(table.getParentFile(), "Star Trek (Williams 1993).info");
    Files.writeString(info.toPath(), "{\"Info\": {\"Title\": \"Star Trek: TNG\"}, \"User\": {\"Rating\": 8}}");
    StandaloneConnector connector = connector(installFolder);

    // e.g. a VPS link: the current details plus the VPS id, the title must survive
    TableDetails details = connector.getGameFromDb(1, TABLE);
    details.setWebGameId("abc123");
    details.setManufacturer("Williams");
    connector.updateGameInDb(1, TABLE, details);

    TableDetails reloaded = connector.getGameFromDb(1, TABLE);
    assertThat(reloaded.getGameDisplayName()).isEqualTo("Star Trek: TNG");
    assertThat(reloaded.getManufacturer()).isEqualTo("Williams");
    assertThat(reloaded.getWebGameId()).isEqualTo("abc123");
    assertThat(Files.readString(info.toPath())).contains("\"Rating\" : 8");
  }

  @Test
  void updateGameInDb_defaultDetails_createNoInformationFile() throws IOException {
    File table = table(installFolder);
    StandaloneConnector connector = connector(installFolder);

    connector.updateGameInDb(1, TABLE, connector.getGameFromDb(1, TABLE));

    assertThat(table.getParentFile().listFiles((dir, name) -> name.endsWith(".info"))).isEmpty();
  }

  @Test
  void updateGameInDb_ownTableData_createsInformationFileNamedAfterFolder() throws IOException {
    File table = table(installFolder);
    StandaloneConnector connector = connector(installFolder);

    TableDetails details = connector.getGameFromDb(1, TABLE);
    details.setGameDisplayName("Star Trek: The Next Generation");
    connector.updateGameInDb(1, TABLE, details);

    assertThat(new File(table.getParentFile(), "Star Trek (Williams 1993).info")).isFile();
    assertThat(connector.getGameFromDb(1, TABLE).getGameDisplayName()).isEqualTo("Star Trek: The Next Generation");
  }

  //------------------------------------------------ competitions

  @Test
  void saveTableDetails_keepsCompetitionIds(@TempDir File tablesFolder) throws IOException {
    table(tablesFolder);
    StandaloneConnector connector = connector(tablesFolder);
    GameEntryRepository repository = mock(GameEntryRepository.class);
    GameEntry entry = new GameEntry(1, TABLE, 42);
    ReflectionTestUtils.setField(connector, "gameEntryRepository", repository);
    ReflectionTestUtils.setField(connector, "mapFilenames", new HashMap<>(Map.of(42, entry)));

    TableDetails details = connector.getTableDetails(42);
    details.setTourneyId("vps://competition/iscored/local/1");
    connector.saveTableDetails(42, details);

    assertThat(connector.getTableDetails(42).getTourneyId()).isEqualTo("vps://competition/iscored/local/1");
    verify(repository).save(entry);

    details.setTourneyId("");
    connector.saveTableDetails(42, details);

    assertThat(connector.getTableDetails(42).getTourneyId()).isEmpty();
  }
}
