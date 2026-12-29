package de.mephisto.vpin.server.textedit;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.VPXService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TextEditServiceTest {

  @Mock
  private FrontendService frontendService;

  @Mock
  private EmulatorService emulatorService;

  @Mock
  private GameService gameService;

  @Mock
  private GameCachingService gameCachingService;

  @Mock
  private VPinMameService vPinMameService;

  @Mock
  private VPinMameRomAliasService VPinMameRomAliasService;

  @Mock
  private PreferencesService preferencesService;

  @Mock
  private DOFLinxService dofLinxService;

  @Mock
  private VPXService vpxService;

  @Mock
  private BackglassService backglassService;

  @InjectMocks
  private TextEditService textEditService;

  /**
   * The Studio resources folder, the only folder LOCAL_GAME_FILE requests may access in these tests
   */
  @TempDir
  Path allowedDir;

  private String resources;

  @BeforeEach
  void setUp() {
    resources = SystemInfo.RESOURCES;
    SystemInfo.RESOURCES = allowedDir.toFile().getAbsolutePath();
    lenient().when(vpxService.getVPXFile()).thenReturn(new File(allowedDir.toFile(), "vpx/VPinballX.ini"));
    lenient().when(vPinMameService.getMameFolder()).thenReturn(new File(allowedDir.toFile(), "VPinMAME"));
    lenient().when(dofLinxService.getDOFLinxINI()).thenReturn(new File(allowedDir.toFile(), "DOFLinx/DOFLinx.INI"));
  }

  @AfterEach
  void tearDown() {
    SystemInfo.RESOURCES = resources;
  }

  // ---- getText: VPMAliasTxt ----

  @Test
  void getText_delegatesToAliasService_forVPMAliasTxt() throws Exception {
    GameEmulator emulator = mock(GameEmulator.class);
    TextEditorFile expected = new TextEditorFile();
    TextEditorFile request = new TextEditorFile();
    request.setFile(TextEditorFileTypes.VPMAliasTxt);
    request.setEmulatorId(1);

    when(emulatorService.getGameEmulator(1)).thenReturn(emulator);
    when(VPinMameRomAliasService.loadAliasFile(emulator)).thenReturn(expected);

    TextEditorFile result = textEditService.getText(request);

    assertSame(expected, result);
    assertEquals(TextEditorFileTypes.VPMAliasTxt, result.getFile());
    verify(VPinMameRomAliasService).loadAliasFile(emulator);
  }

  // ---- PinMameAliasTxt ----

  @Test
  void pinMameAliasTxt_isEmptyIfMissing_andSaved() throws Exception {
    File table = Files.writeString(allowedDir.resolve("table.vpx"), "").toFile();
    File aliasFile = allowedDir.resolve("alias.txt").toFile();
    Game game = mock(Game.class);
    when(game.getGameFile()).thenReturn(table);
    when(frontendService.getOriginalGame(7)).thenReturn(game);
    when(VPinMameRomAliasService.getPluginAliasFile(game)).thenReturn(aliasFile);
    TextEditorFile request = new TextEditorFile(TextEditorFileTypes.PinMameAliasTxt);
    request.setFileId("7");

    TextEditorFile loaded = textEditService.getText(request);
    assertEquals("", loaded.getContent());
    assertEquals(aliasFile.getAbsolutePath(), loaded.getPath());

    doAnswer(i -> Files.writeString(aliasFile.toPath(), i.getArgument(1))).when(VPinMameRomAliasService).writePluginAliasFile(aliasFile, "a,rom");
    loaded.setContent("a,rom");
    TextEditorFile saved = textEditService.save(loaded);
    assertEquals("a,rom", saved.getContent());
    assertEquals(TextFileContent.version(aliasFile), saved.getVersion());
  }

  // ---- TableInfo ----

  private TextEditorFile tableInfoRequest(String tableName) throws IOException {
    Path table = Files.writeString(Files.createDirectories(allowedDir.resolve("Twister")).resolve(tableName), "");
    Game game = mock(Game.class);
    when(game.getGameFile()).thenReturn(table.toFile());
    when(game.isVpxGame()).thenReturn(true);
    lenient().when(game.getId()).thenReturn(7);
    when(frontendService.getOriginalGame(7)).thenReturn(game);
    TextEditorFile request = new TextEditorFile(TextEditorFileTypes.TableInfo);
    request.setFileId("7");
    return request;
  }

  @Test
  void tableInfo_isOnlyCreatedOnSave() throws Exception {
    TextEditorFile loaded = textEditService.getText(tableInfoRequest("table.vpx"));
    Path infoFile = allowedDir.resolve("Twister").resolve("Twister.info");
    assertEquals(TextEditService.EMPTY_TABLE_INFO, loaded.getContent());
    assertEquals(infoFile.toFile().getAbsolutePath(), loaded.getPath());
    assertFalse(Files.exists(infoFile));

    loaded.setContent("{\n\"Info\": {\"Title\": \"Pokémon\"}\n}");
    TextEditorFile saved = textEditService.save(loaded);
    assertEquals("{\n\"Info\": {\"Title\": \"Pokémon\"}\n}", saved.getContent());
    assertEquals(TextFileContent.version(infoFile.toFile()), saved.getVersion());
    assertTrue(Files.readString(infoFile, StandardCharsets.UTF_8).contains("Pokémon"));
    verify(gameCachingService).invalidate(7);
  }

  @Test
  void tableInfo_invalidJsonIsRejected() throws Exception {
    TextEditorFile request = tableInfoRequest("table.vpx");
    Path infoFile = Files.writeString(allowedDir.resolve("Twister").resolve("table.info"), "{\"Info\": {}}");
    TextEditorFile loaded = textEditService.getText(request);
    assertEquals("{\"Info\": {}}", loaded.getContent());

    for (String invalid : List.of("", "[]", "{\"Info\": 1}", "{\"Info\": {}} }", "{\n\"Info\": {,}\n}")) {
      loaded.setContent(invalid);
      ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> textEditService.save(loaded), invalid);
      assertEquals(400, e.getStatusCode().value());
    }
    assertEquals("{\"Info\": {}}", Files.readString(infoFile));
  }

  @Test
  void tableInfo_sharedFolderFileIsNotChanged() throws Exception {
    TextEditorFile request = tableInfoRequest("table.vpx");
    Path folder = allowedDir.resolve("Twister");
    Files.writeString(folder.resolve("other.vpx"), "");
    Path shared = Files.writeString(folder.resolve("Twister.info"), "{\"Info\": {\"Title\": \"Twister\"}}");

    TextEditorFile loaded = textEditService.getText(request);
    assertEquals(Files.readString(shared), loaded.getContent());
    loaded.setContent("{\"Info\": {\"Title\": \"Mod\"}}");
    textEditService.save(loaded);

    assertEquals("{\"Info\": {\"Title\": \"Mod\"}}", Files.readString(folder.resolve("table.info")));
    assertEquals("{\"Info\": {\"Title\": \"Twister\"}}", Files.readString(shared));
  }

  // ---- getText: LOCAL_GAME_FILE ----

  @Test
  void getText_throwsException_whenLocalGameFileDoesNotExist() {
    TextEditorFile request = new TextEditorFile();
    request.setFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    request.setPath(allowedDir.resolve("nonexistent/file.txt").toString());

    assertThrows(Exception.class, () -> textEditService.getText(request));
  }

  @Test
  void getText_returnsContent_whenLocalGameFileExists() throws Exception {
    File testFile = allowedDir.resolve("test.ini").toFile();
    Files.writeString(testFile.toPath(), "key=value");

    TextEditorFile request = new TextEditorFile();
    request.setFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    request.setPath(testFile.getAbsolutePath());

    TextEditorFile result = textEditService.getText(request);

    assertEquals("key=value", result.getContent());
    assertEquals(testFile.getAbsolutePath(), result.getPath());
    assertEquals(TextFileContent.version(testFile), result.getVersion());
  }

  // ---- save: VPMAliasTxt ----

  @Test
  void save_sortsLinesAndSavesAliasFile_forVPMAliasTxt() throws Exception {
    GameEmulator emulator = mock(GameEmulator.class);
    TextEditorFile expected = new TextEditorFile();
    expected.setPath(allowedDir.resolve("VPMAlias.txt").toString());
    TextEditorFile request = new TextEditorFile();
    request.setFile(TextEditorFileTypes.VPMAliasTxt);
    request.setEmulatorId(2);
    request.setContent("zebra=1\nalpha=2\nmiddle=3");

    when(emulatorService.getGameEmulator(2)).thenReturn(emulator);
    when(VPinMameRomAliasService.loadAliasFile(emulator)).thenReturn(expected);

    TextEditorFile result = textEditService.save(request);

    verify(VPinMameRomAliasService).writeAliasFile(emulator, "alpha=2\nmiddle=3\nzebra=1");
    assertSame(expected, result);
  }

  @Test
  void sortAliasLines_keepsCommentsAndBlankLines() {
    String content = "; VPMAlias header\n\nzz,zrom\n; comment for aa\naa,arom\n\nmm,mrom\n; trailing\n";
    assertEquals("; VPMAlias header\n\n; comment for aa\naa,arom\n\nmm,mrom\nzz,zrom\n; trailing\n",
        TextEditService.sortAliasLines(content));
  }

  // ---- save: LOCAL_GAME_FILE ----

  @Test
  void save_writesContent_forLocalGameFile() throws IOException {
    File testFile = allowedDir.resolve("output.txt").toFile();
    Files.writeString(testFile.toPath(), "original");

    TextEditorFile request = new TextEditorFile();
    request.setFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    request.setPath(testFile.getAbsolutePath());
    request.setContent("line1\nline2\n");

    TextEditorFile result = textEditService.save(request);

    assertNotNull(result);
    // a single line file gets the line separator of the new text, the trailing newline is kept
    assertEquals("line1\nline2\n", Files.readString(testFile.toPath()));
    assertEquals("original", Files.readString(new File(testFile.getPath() + ".bak").toPath()));
    assertEquals(TextFileContent.version(testFile), result.getVersion());
  }

  @Test
  void save_keepsCrlfAndAnsiCharset_forLocalGameFile() throws Exception {
    File testFile = allowedDir.resolve("pack.bat").toFile();
    Files.write(testFile.toPath(), "@echo off\r\n:start\r\nrem ä\r\n".getBytes(TextFileContent.WINDOWS_1252));

    TextEditorFile request = new TextEditorFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    request.setPath(testFile.getAbsolutePath());
    TextEditorFile loaded = textEditService.getText(request);
    assertEquals("@echo off\n:start\nrem ä\n", loaded.getContent());
    assertEquals("\r\n", loaded.getLineSeparator());
    assertEquals("windows-1252", loaded.getCharset());

    loaded.setContent(loaded.getContent() + "goto start\n");
    textEditService.save(loaded);

    assertArrayEquals("@echo off\r\n:start\r\nrem ä\r\ngoto start\r\n".getBytes(TextFileContent.WINDOWS_1252),
        Files.readAllBytes(testFile.toPath()));
  }

  @Test
  void save_keepsUtf16_forLocalGameFile() throws Exception {
    for (Charset charset : List.of(StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE)) {
      File ini = new File(allowedDir.toFile(), "PinballX.ini");
      Files.write(ini.toPath(), "\uFEFF[Display]\r\nMonitor=0\r\n".getBytes(charset));

      TextEditorFile file = textEditService.getText(new TextEditorFile(ini));
      assertEquals("[Display]\nMonitor=0\n", file.getContent());

      file.setContent("[Display]\nMonitor=1\n");
      textEditService.save(file);
      assertArrayEquals("\uFEFF[Display]\r\nMonitor=1\r\n".getBytes(charset), Files.readAllBytes(ini.toPath()));
    }
  }

  @Test
  void screenRes_isLoadedAndSaved_outsideOfTheKnownFolders(@TempDir Path b2sDir) throws Exception {
    File txt = new File(b2sDir.toFile(), "ScreenRes.txt");
    Files.writeString(txt.toPath(), "1920\n1080\n");
    DirectB2sScreenRes screenRes = new DirectB2sScreenRes();
    screenRes.setScreenresFilePath(txt.getAbsolutePath());
    when(backglassService.getGlobalScreenRes()).thenReturn(screenRes);

    TextEditorFile file = textEditService.getText(new TextEditorFile(TextEditorFileTypes.ScreenResTxt));
    assertEquals("1920\n1080\n", file.getContent());
    file.setContent("3840\n2160\n");
    textEditService.save(file);
    assertEquals("3840\n2160\n", Files.readString(txt.toPath()));
  }

  @Test
  void save_rejectsChangedFile_unlessForced() throws Exception {
    File testFile = allowedDir.resolve("table.ini").toFile();
    Files.writeString(testFile.toPath(), "a=1\n");

    TextEditorFile request = new TextEditorFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    request.setPath(testFile.getAbsolutePath());
    TextEditorFile loaded = textEditService.getText(request);

    Files.writeString(testFile.toPath(), "a=2\nb=3\n");
    loaded.setContent("a=4\n");
    ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> textEditService.save(loaded));
    assertEquals(409, e.getStatusCode().value());
    assertEquals("a=2\nb=3\n", Files.readString(testFile.toPath()));

    loaded.setForce(true);
    textEditService.save(loaded);
    assertEquals("a=4\n", Files.readString(testFile.toPath()));
  }

  @Test
  void localFile_outsideKnownFolders_isRejected(@TempDir Path otherDir) throws IOException {
    File testFile = otherDir.resolve("startup.bat").toFile();
    Files.writeString(testFile.toPath(), "echo");

    TextEditorFile request = new TextEditorFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    request.setPath(testFile.getAbsolutePath());
    request.setContent("del *");

    ResponseStatusException read = assertThrows(ResponseStatusException.class, () -> textEditService.getText(request));
    assertEquals(403, read.getStatusCode().value());
    ResponseStatusException write = assertThrows(ResponseStatusException.class, () -> textEditService.save(request));
    assertEquals(403, write.getStatusCode().value());
    assertEquals("echo", Files.readString(testFile.toPath()));

    // ".." does not escape an allowed folder
    File escaped = allowedDir.resolve("../" + otherDir.getFileName() + "/startup.bat").toFile();
    assertFalse(TextEditService.isAllowed(escaped, List.of(allowedDir.toFile())));
    assertTrue(TextEditService.isAllowed(allowedDir.resolve("sub/file.ini").toFile(), List.of(allowedDir.toFile())));
  }

  // ---- VBScript ----

  @Test
  void save_vbscript_withUnknownGame_doesNotWriteAnything() throws IOException {
    File vpx = allowedDir.resolve("table.vpx").toFile();
    Files.writeString(vpx.toPath(), "binary");
    lenient().when(preferencesService.getJsonPreference(any(), eq(ServerSettings.class))).thenReturn(new ServerSettings());
    when(frontendService.getOriginalGame(42)).thenReturn(null);

    TextEditorFile request = new TextEditorFile(TextEditorFileTypes.VBScript);
    request.setFileId("42");
    request.setPath(vpx.getAbsolutePath());
    request.setContent("Option Explicit");

    ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> textEditService.save(request));
    assertEquals(404, e.getStatusCode().value());
    assertEquals("binary", Files.readString(vpx.toPath()));
  }

  @Test
  void vbscript_editsTheOverrideVpxRuns() throws Exception {
    Path vpx = Files.writeString(allowedDir.resolve("table.vpx"), "binary");
    Path override = Files.createDirectories(allowedDir.resolve("user")).resolve("table.vbs");
    Files.writeString(override, "' override\r\n");
    lenient().when(preferencesService.getJsonPreference(any(), eq(ServerSettings.class))).thenReturn(new ServerSettings());
    Game game = mock(Game.class);
    when(game.getGameFile()).thenReturn(vpx.toFile());
    when(game.getVBSFile()).thenReturn(allowedDir.resolve("table.vbs").toFile());
    when(game.getEffectiveVBSFile()).thenReturn(override.toFile());
    when(frontendService.getOriginalGame(7)).thenReturn(game);
    TextEditorFile request = new TextEditorFile(TextEditorFileTypes.VBScript);
    request.setFileId("7");

    TextEditorFile loaded = textEditService.getText(request);
    assertEquals("' override\n", loaded.getContent());
    loaded.setContent("' changed\n");
    textEditService.save(loaded);
    assertEquals("' changed\r\n", Files.readString(override));
    assertEquals("binary", Files.readString(vpx));

    // no other file than the override is written
    loaded.setPath(allowedDir.resolve("other.vbs").toString());
    assertThrows(ResponseStatusException.class, () -> textEditService.save(loaded));
    assertFalse(Files.exists(allowedDir.resolve("other.vbs")));
  }

  @Test
  void request_withoutType_isRejected() {
    TextEditorFile request = new TextEditorFile();
    request.setContent("LOCAL_GAME_FILE");
    ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> textEditService.save(request));
    assertEquals(400, e.getStatusCode().value());
  }
}
