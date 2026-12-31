package de.mephisto.vpin.server.games;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The subfolder of an uploaded table is optional for VPX 10.8.1+, unless the emulator has no shared VPinMAME folder or
 * the archive is packed in the VPX 10.8.1 file layout, see https://github.com/syd711/vpin-studio/issues/1138.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class GameMediaServiceSubfolderTest {

  @Mock
  private EmulatorService emulatorService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private GameService gameService;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private FolderLookupService folderLookupService;

  @Mock
  private VpsService vpsService;
  @Mock
  private GameMoveCopyService gameMoveCopyService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @InjectMocks
  private GameMediaService gameMediaService;

  @TempDir
  File tempDir;

  private File tables;
  private File upload;
  private GameEmulator emulator;

  @BeforeEach
  public void setup() throws Exception {
    tables = new File(tempDir, "Tables");
    tables.mkdirs();
    upload = new File(tempDir, "upload.vpx");
    Files.writeString(upload.toPath(), "vpx");

    emulator = mock(GameEmulator.class);
    when(emulator.getId()).thenReturn(1);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getType()).thenReturn(EmulatorType.VisualPinball);
    when(emulator.getGamesFolder()).thenReturn(tables);
    when(emulator.getGamesDirectory()).thenReturn(tables.getAbsolutePath());
    when(emulator.isPerTableFileStructureSupported()).thenReturn(true);
    when(emulatorService.getGameEmulator(anyInt())).thenReturn(emulator);
    when(preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class)).thenReturn(new ServerSettings());
    when(frontendService.importGame(any(File.class), anyBoolean(), anyInt(), anyInt())).thenReturn(-1);
  }

  @Test
  public void testImportWithoutSubfolder() throws Exception {
    gameMediaService.uploadAndImport(upload, descriptor(false), null);
    assertThat(importedFile()).isEqualTo(new File(tables, "Twister.vpx")).exists();
  }

  @Test
  public void testImportWithSubfolder() throws Exception {
    gameMediaService.uploadAndImport(upload, descriptor(true), null);
    assertThat(importedFile()).isEqualTo(new File(tables, "My Twister/Twister.vpx")).exists();
  }

  /**
   * Other versions of a table have the same VPS name, they must not share the NVRAM, user files, ... of the table folder.
   */
  @Test
  public void testImportWithUniqueSubfolder() throws Exception {
    new File(tables, "My Twister").mkdirs();
    UploadDescriptor descriptor = descriptor(true);
    descriptor.setUniqueSubfolder(true);
    gameMediaService.uploadAndImport(upload, descriptor, null);
    assertThat(importedFile()).isEqualTo(new File(tables, "My Twister (1)/Twister.vpx")).exists();
  }

  @Test
  public void testImportLinksSelectedVpsTable() throws Exception {
    Game game = importedGame();
    when(vpsService.getTableById("abc123")).thenReturn(new VpsTable());
    UploadDescriptor descriptor = descriptor(true);
    descriptor.setAutoFill(true);
    descriptor.setVpsTableId("abc123");

    gameMediaService.uploadAndImport(upload, descriptor, null);

    verify(gameService).vpsLink(5, "abc123", null);
    assertThat(game.getExtTableId()).isEqualTo("abc123");
    // only the table version is matched
    verify(vpsService).autoMatch(game, false);
  }

  @Test
  public void testImportLinksSelectedVpsVersion() throws Exception {
    Game game = importedGame();
    when(vpsService.getTableById("abc123")).thenReturn(vpsTable("v1"));
    UploadDescriptor descriptor = descriptor(true);
    descriptor.setAutoFill(true);
    descriptor.setVpsTableId("abc123");
    descriptor.setVpsVersionId("v1");

    gameMediaService.uploadAndImport(upload, descriptor, null);

    verify(gameService).vpsLink(5, "abc123", "v1");
    assertThat(game.getExtTableVersionId()).isEqualTo("v1");
  }

  @Test
  public void testImportIgnoresUnknownVpsVersion() throws Exception {
    Game game = importedGame();
    when(vpsService.getTableById("abc123")).thenReturn(vpsTable("v1"));
    UploadDescriptor descriptor = descriptor(true);
    descriptor.setAutoFill(true);
    descriptor.setVpsTableId("abc123");
    descriptor.setVpsVersionId("removed");

    gameMediaService.uploadAndImport(upload, descriptor, null);

    verify(gameService, never()).vpsLink(5, "abc123", "removed");
    assertThat(game.getExtTableId()).isEqualTo("abc123");
  }

  private static VpsTable vpsTable(String versionId) {
    VpsTableVersion version = new VpsTableVersion();
    version.setId(versionId);
    VpsTable vpsTable = new VpsTable();
    vpsTable.setTableFiles(new ArrayList<>(List.of(version)));
    return vpsTable;
  }

  @Test
  public void testImportMatchesUnknownVpsTable() throws Exception {
    Game game = importedGame();
    UploadDescriptor descriptor = descriptor(true);
    descriptor.setAutoFill(true);
    descriptor.setVpsTableId("removed");

    gameMediaService.uploadAndImport(upload, descriptor, null);

    verify(gameService, never()).vpsLink(5, "removed", null);
    verify(vpsService).autoMatch(game, true);
  }

  private Game importedGame() {
    Game game = new Game();
    game.setId(5);
    game.setEmulator(emulator);
    game.setGameDisplayName("Twister");
    when(frontendService.importGame(any(File.class), anyBoolean(), anyInt(), anyInt())).thenReturn(5);
    when(gameService.scanGame(5, true)).thenReturn(game);
    TableDetails details = new TableDetails();
    when(frontendService.getTableDetails(5)).thenReturn(details);
    when(frontendService.autoFill(any(Game.class), any(TableDetails.class), anyBoolean())).thenReturn(details);
    return game;
  }

  @Test
  public void testImportSubfolderRequiredByEmulator() throws Exception {
    when(emulator.isPerTableFileStructure()).thenReturn(true);
    gameMediaService.uploadAndImport(upload, descriptor(false), null);
    assertThat(importedFile()).isEqualTo(new File(tables, "Twister/Twister.vpx")).exists();
  }

  @Test
  public void testImportSubfolderRequiredByArchive() throws Exception {
    UploaderAnalysis analysis = mock(UploaderAnalysis.class);
    when(analysis.isPerTableLayout()).thenReturn(true);
    when(analysis.getTableFolderName()).thenReturn("Twister (Bally)");
    gameMediaService.uploadAndImport(upload, descriptor(false), analysis);
    assertThat(importedFile()).isEqualTo(new File(tables, "Twister (Bally)/Twister.vpx")).exists();
  }

  @Test
  public void testCloneWithoutSubfolder() throws Exception {
    mockExistingTable("Twister.vpx");
    gameMediaService.uploadAndClone(upload, descriptor(false), null);
    assertThat(importedFile().getParentFile()).isEqualTo(tables);
  }

  @Test
  public void testCloneNextToTableInSubfolderKeepsFolder() throws Exception {
    TableDetails details = mockExistingTable("Twister/Twister.vpx");
    when(frontendService.importGame(any(File.class), anyBoolean(), anyInt(), anyInt())).thenReturn(5);
    TableDetails clone = new TableDetails();
    when(frontendService.getTableDetails(5)).thenReturn(clone);

    // stops the clone right after the game file name has been set, the remaining steps are not part of this test
    Game original = mock(Game.class);
    when(original.getGameDisplayName()).thenThrow(new IllegalStateException("stop"));
    when(gameService.getGame(2)).thenReturn(original);
    assertThatThrownBy(() -> gameMediaService.uploadAndClone(upload, descriptor(false), null)).hasMessage("stop");

    File imported = importedFile();
    assertThat(imported.getParentFile()).isEqualTo(new File(tables, "Twister"));
    assertThat(clone.getGameFileName()).isEqualTo("Twister/" + imported.getName());
    assertThat(details.getGameFileName()).isEqualTo("Twister/Twister.vpx");
  }

  /**
   * An upload without auto-match must not link the VPS id of an information file either.
   */
  @Test
  public void testInformationFileIsOnlyLinkedIfRequested() throws Exception {
    File table = new File(tables, "Twister/Twister.vpx");
    table.getParentFile().mkdirs();
    Files.writeString(table.toPath(), "vpx");
    Files.writeString(new File(table.getParentFile(), "Twister.info").toPath(), "{\"Info\": {\"VPSId\": \"abc123\"}}");
    Game game = mock(Game.class);
    when(game.getId()).thenReturn(2);
    when(game.isVpxGame()).thenReturn(true);
    when(game.getGameFile()).thenReturn(table);
    when(folderLookupService.isPerTableFileStructure(game)).thenReturn(true);
    when(vpsService.getTableById("abc123")).thenReturn(new VpsTable());

    gameMediaService.completePerTableInstallation(game, false);
    verify(gameService, never()).vpsLink(2, "abc123", null);

    gameMediaService.completePerTableInstallation(game, true);
    verify(gameService).vpsLink(2, "abc123", null);

    VpsTableVersion version = new VpsTableVersion();
    version.setId("v5");
    VpsTable vpsTable = new VpsTable();
    vpsTable.setTableFiles(new ArrayList<>(List.of(version)));
    when(vpsService.getTableById("abc123")).thenReturn(vpsTable);
    when(frontendService.getTableInfoVpsId(2)).thenReturn("abc123");
    when(frontendService.getTableInfoVpsVersionId(2)).thenReturn("v5");
    gameMediaService.completePerTableInstallation(game, true);
    verify(gameService).vpsLink(2, "abc123", "v5");
  }

  @Test
  public void testSharedPinMameFilesAreOnlyCopiedIfEnabledOrNeeded() {
    Game game = mock(Game.class);
    when(game.isVpxGame()).thenReturn(true);
    when(game.getGameFile()).thenReturn(new File(tables, "Twister/Twister.vpx"));
    when(folderLookupService.isPerTableFileStructure(game)).thenReturn(true);
    when(folderLookupService.useSharedPinMameFolder(game)).thenReturn(true);

    // enabled by default
    gameMediaService.completePerTableInstallation(game, false);
    verify(folderLookupService, never()).useSharedPinMameFolder(game);
    verify(folderLookupService).copySharedRomToTableFolder(game);
    verify(gameMoveCopyService).copySharedPinMameFiles(game);

    ServerSettings settings = new ServerSettings();
    settings.setCopySharedRomFiles(false);
    when(preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class)).thenReturn(settings);
    gameMediaService.completePerTableInstallation(game, false);
    verify(gameMoveCopyService).writeSharedRomAlias(game);
    verify(folderLookupService, times(1)).copySharedRomToTableFolder(game);
    verify(gameMoveCopyService, times(1)).copySharedPinMameFiles(game);
    verify(folderLookupService, times(2)).copySharedAltSoundToTableFolder(game);

    // the choice of the upload dialog wins over the setting
    gameMediaService.completePerTableInstallation(game, false, true);
    verify(gameMoveCopyService, times(2)).copySharedPinMameFiles(game);
    settings.setCopySharedRomFiles(true);
    gameMediaService.completePerTableInstallation(game, false, false);
    verify(gameMoveCopyService, times(2)).writeSharedRomAlias(game);
    settings.setCopySharedRomFiles(false);

    // a table with its own ROM needs its NVRAM, ... next to it too
    when(folderLookupService.useSharedPinMameFolder(game)).thenReturn(false);
    gameMediaService.completePerTableInstallation(game, false);
    verify(gameMoveCopyService, times(3)).copySharedPinMameFiles(game);
  }

  private TableDetails mockExistingTable(String gameFileName) throws Exception {
    File existing = new File(tables, gameFileName);
    existing.getParentFile().mkdirs();
    Files.writeString(existing.toPath(), "original");
    TableDetails details = new TableDetails();
    details.setGameFileName(gameFileName);
    when(frontendService.getTableDetails(2)).thenReturn(details);
    return details;
  }

  private File importedFile() {
    ArgumentCaptor<File> file = ArgumentCaptor.forClass(File.class);
    verify(frontendService).importGame(file.capture(), anyBoolean(), anyInt(), anyInt());
    return file.getValue();
  }

  private UploadDescriptor descriptor(boolean subfolder) {
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setEmulatorId(1);
    descriptor.setGameId(2);
    descriptor.setOriginalUploadFileName("Twister.vpx");
    descriptor.setTempFilename(upload.getAbsolutePath());
    descriptor.setFolderBasedImport(subfolder);
    descriptor.setSubfolderName("My Twister");
    return descriptor;
  }

  @Test
  public void testCloneInSubfolderUsesPerTableLayout() throws Exception {
    mockExistingTable("Twister/Twister.vpx");
    Game original = mock(Game.class);
    when(gameService.getGame(2)).thenReturn(original);

    gameMediaService.uploadAndClone(upload, descriptor(true), null);

    File folder = new File(tables, "My Twister");
    assertThat(importedFile()).isEqualTo(new File(folder, "Twister.vpx"));
    // before the scan of the import, the ROM alias would not be resolved otherwise
    org.mockito.InOrder order = org.mockito.Mockito.inOrder(gameMoveCopyService, frontendService);
    order.verify(gameMoveCopyService).prepareClone(original, folder);
    order.verify(frontendService).importGame(any(File.class), anyBoolean(), anyInt(), anyInt());
  }
}
