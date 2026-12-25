package de.mephisto.vpin.server.music;

import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class MusicServiceTest {

  @Mock
  private FolderLookupService folderLookupService;

  @InjectMocks
  private MusicService musicService;

  private Game game;

  @BeforeEach
  void setUp() {
    game = new Game();
  }

  // ---- getMp3Files ----

  @Test
  void getMp3Files_returnsEmpty_whenMusicFolderIsNull() {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(null);

    List<File> result = musicService.getMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMp3Files_returnsEmpty_whenMusicFolderDoesNotExist(@TempDir Path tempDir) {
    File nonExistent = new File(tempDir.toFile(), "nonexistent");
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(nonExistent);
    game.setAssets("intro.mp3");

    List<File> result = musicService.getMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMp3Files_returnsEmpty_whenAssetsIsNull(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets(null);

    List<File> result = musicService.getMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMp3Files_returnsEmpty_whenAssetsIsBlank(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("   ");

    List<File> result = musicService.getMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMp3Files_returnsFile_whenExactAssetExists(@TempDir Path tempDir) throws IOException {
    File mp3 = Files.createFile(tempDir.resolve("intro.mp3")).toFile();
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("intro.mp3");

    List<File> result = musicService.getMp3Files(game);

    assertEquals(1, result.size());
    assertEquals(mp3, result.get(0));
  }

  @Test
  void getMp3Files_skipsNonExistentExactAsset(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("missing.mp3");

    List<File> result = musicService.getMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMp3Files_skipsBogusPureWildcard(@TempDir Path tempDir) throws IOException {
    Files.createFile(tempDir.resolve("track.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    // pattern "/.mp3" and "/*.mp3" must be skipped
    game.setAssets("/.mp3|/*.mp3");

    List<File> result = musicService.getMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMp3Files_matchesWildcardPattern(@TempDir Path tempDir) throws IOException {
    Path sub = Files.createDirectory(tempDir.resolve("MFDOOM"));
    Files.createFile(sub.resolve("Attract1.mp3"));
    Files.createFile(sub.resolve("Attract2.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("MFDOOM/Attract*.mp3");

    List<File> result = musicService.getMp3Files(game);

    assertEquals(2, result.size());
  }

  @Test
  void getMp3Files_skipsRootPureWildcard(@TempDir Path tempDir) throws IOException {
    Files.createFile(tempDir.resolve("other.mp3"));
    Path sub = Files.createDirectory(tempDir.resolve("OtherTable"));
    Files.createFile(sub.resolve("theme.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("*.mp3");

    assertTrue(musicService.getMp3Files(game).isEmpty());
  }

  @Test
  void getMp3Files_wildcardDoesNotMatchAcrossFolders(@TempDir Path tempDir) throws IOException {
    Files.createFile(tempDir.resolve("track1.mp3"));
    Path sub = Files.createDirectory(tempDir.resolve("OtherTable"));
    Files.createFile(sub.resolve("track2.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("track*.mp3");

    List<File> result = musicService.getMp3Files(game);

    assertEquals(1, result.size());
    assertEquals("track1.mp3", result.get(0).getName());
  }

  @Test
  void getMp3Files_skipsAssetsOutsideMusicFolder(@TempDir Path tempDir) throws IOException {
    Path music = Files.createDirectory(tempDir.resolve("music"));
    Files.createFile(tempDir.resolve("outside.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(music.toFile());
    game.setAssets("../outside.mp3");

    assertTrue(musicService.getMp3Files(game).isEmpty());
  }

  @Test
  void getMp3Files_deduplicatesFiles(@TempDir Path tempDir) throws IOException {
    Files.createFile(tempDir.resolve("intro.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    // same asset listed twice
    game.setAssets("intro.mp3|intro.mp3");

    List<File> result = musicService.getMp3Files(game);

    assertEquals(1, result.size());
  }

  /**
   * Batman 66 logs "Setting BG Music:" & TmpStr & ".mp3", which let the backup of the table fail on Windows.
   */
  @Test
  void getMp3Files_skipsAssetsWithColon(@TempDir Path tempDir) throws IOException {
    File mp3 = Files.createFile(tempDir.resolve("m_end.mp3")).toFile();
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("Setting BG Music:*.mp3|m_end.mp3");

    assertEquals(List.of(mp3), musicService.getMp3Files(game));
  }

  // ---- getMissingMp3Files ----

  @Test
  void getMissingMp3Files_skipsAssetsWithColon(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("Setting BG Music:*.mp3");

    assertTrue(musicService.getMissingMp3Files(game).isEmpty());
  }

  @Test
  void getMissingMp3Files_returnsEmpty_whenMusicFolderIsNull() {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(null);

    List<String> result = musicService.getMissingMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMissingMp3Files_returnsEmpty_whenAssetsIsEmpty(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("");

    List<String> result = musicService.getMissingMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMissingMp3Files_reportsMissingExactFile(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("missing.mp3");

    List<String> result = musicService.getMissingMp3Files(game);

    assertEquals(1, result.size());
    assertEquals("missing.mp3", result.get(0));
  }

  @Test
  void getMissingMp3Files_doesNotReportExistingFile(@TempDir Path tempDir) throws IOException {
    Files.createFile(tempDir.resolve("present.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("present.mp3");

    List<String> result = musicService.getMissingMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMissingMp3Files_skipsBogusWildcardPatterns(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("/.mp3|/*.mp3");

    List<String> result = musicService.getMissingMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMissingMp3Files_reportsMissingWildcard(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("MFDOOM/Attract*.mp3");

    List<String> result = musicService.getMissingMp3Files(game);

    assertEquals(1, result.size());
    assertEquals("MFDOOM/Attract*.mp3", result.get(0));
  }

  @Test
  void getMissingMp3Files_doesNotReportMatchedWildcard(@TempDir Path tempDir) throws IOException {
    Path sub = Files.createDirectory(tempDir.resolve("MFDOOM"));
    Files.createFile(sub.resolve("Attract1.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("MFDOOM/Attract*.mp3");

    List<String> result = musicService.getMissingMp3Files(game);

    assertTrue(result.isEmpty());
  }

  @Test
  void getMissingMp3Files_searchesAllMusicFolders(@TempDir Path tempDir) throws IOException {
    Path tableMusic = Files.createDirectories(tempDir.resolve("table/music"));
    Path sharedMusic = Files.createDirectories(tempDir.resolve("vpx/Music/AFM"));
    Files.createFile(sharedMusic.resolve("theme1.mp3"));
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tableMusic.toFile());
    when(folderLookupService.getMusicFolders(game)).thenReturn(List.of(tableMusic.toFile(), sharedMusic.getParent().toFile()));
    game.setAssets("AFM/theme*.mp3|AFM/missing.mp3|theme1.mp3");

    assertEquals(List.of("AFM/missing.mp3", "theme1.mp3"), musicService.getMissingMp3Files(game));
  }

  // ---- getGameMusicFolder ----

  @Test
  void getGameMusicFolder_delegatesToFolderLookupService(@TempDir Path tempDir) {
    File expected = tempDir.toFile();
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(expected);

    File result = musicService.getGameMusicFolder(game);

    assertEquals(expected, result);
  }

  @Test
  void getGameMusicFolder_returnsNull_whenFolderLookupReturnsNull() {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(null);

    File result = musicService.getGameMusicFolder(game);

    assertNull(result);
  }

  // ---- delete ----

  @Test
  void delete_returnsTrue_whenNoMp3FilesExist(@TempDir Path tempDir) {
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("");

    boolean result = musicService.delete(game);

    assertTrue(result);
  }

  @Test
  void delete_deletesFilesAndReturnsTrue(@TempDir Path tempDir) throws IOException {
    File mp3 = Files.createFile(tempDir.resolve("track.mp3")).toFile();
    when(folderLookupService.getGameMusicFolder(game)).thenReturn(tempDir.toFile());
    game.setAssets("track.mp3");

    boolean result = musicService.delete(game);

    assertTrue(result);
    assertFalse(mp3.exists());
  }

  // ---- installMusic ----

  @Test
  void installMusic_perTableLayout_installsNextToTheTableAndCreatesTheFolder(@TempDir Path tempDir) throws IOException {
    File bundle = musicBundle(tempDir);
    File tableMusicFolder = tempDir.resolve("Twister/music").toFile();
    GameEmulator emulator = mock(GameEmulator.class);
    Game tableGame = mock(Game.class);
    when(folderLookupService.isPerTableFileStructure(tableGame)).thenReturn(true);
    when(folderLookupService.getMusicFolder(tableGame)).thenReturn(tableMusicFolder);

    musicService.installMusic(bundle, tableGame, emulator, mock(UploaderAnalysis.class));

    assertTrue(new File(tableMusicFolder, "theme.mp3").exists());
    verify(folderLookupService, never()).getMusicFolder(any(GameEmulator.class));
  }

  @Test
  void installMusic_legacyLayout_createsMissingMusicFolder(@TempDir Path tempDir) throws IOException {
    File musicFolder = tempDir.resolve("Music").toFile();

    assertNull(installLegacyMusic(tempDir, musicFolder));

    assertTrue(new File(musicFolder, "theme.mp3").exists());
  }

  @Test
  void installMusic_legacyLayout_reportsMissingInstallation(@TempDir Path tempDir) throws IOException {
    File musicFolder = tempDir.resolve("missing/Music").toFile();

    assertNotNull(installLegacyMusic(tempDir, musicFolder));

    assertFalse(musicFolder.getParentFile().exists());
  }

  private String installLegacyMusic(Path tempDir, File musicFolder) throws IOException {
    Game tableGame = mock(Game.class);
    when(folderLookupService.isPerTableFileStructure(tableGame)).thenReturn(false);
    when(folderLookupService.getMusicFolder(tableGame)).thenReturn(musicFolder);
    return musicService.installMusic(musicBundle(tempDir), tableGame, mock(GameEmulator.class), mock(UploaderAnalysis.class));
  }

  private static File musicBundle(Path tempDir) throws IOException {
    File bundle = tempDir.resolve("bundle.zip").toFile();
    try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(bundle.toPath()))) {
      out.putNextEntry(new ZipEntry("theme.mp3"));
      out.write(new byte[]{1, 2, 3});
      out.closeEntry();
    }
    return bundle;
  }
}
