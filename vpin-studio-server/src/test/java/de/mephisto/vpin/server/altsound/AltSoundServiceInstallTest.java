package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AltSoundServiceInstallTest {

  @Mock
  private AltSoundBackupService altSoundBackupService;
  @Mock
  private VPinMameService vPinMameService;
  @Mock
  private EmulatorService emulatorService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @Mock
  private FolderLookupService folderLookupService;

  @InjectMocks
  private AltSoundService altSoundService;

  @TempDir
  Path tempDir;

  @Test
  void installsIntoTheFolderThatIsReadBack() throws Exception {
    Game game = mock(Game.class);
    when(game.getRomAlias()).thenReturn("twst_alias");
    File aliasFolder = tempDir.resolve("altsound/twst_alias").toFile();
    when(folderLookupService.getAltSoundInstallFolder(game, "twst_alias")).thenReturn(aliasFolder);
    VPinMameOptions options = mock(VPinMameOptions.class);
    when(vPinMameService.getOptions("twst_405")).thenReturn(options);

    altSoundService.installAltSound(game, "twst_405", createArchive(), null);

    verify(folderLookupService, never()).getAltSoundInstallFolder(game, "twst_405");
    // the VPinMAME options belong to the ROM, not to the alias
    verify(options).setSoundMode(1);
    verify(vPinMameService).saveOptions(any());
  }

  @Test
  void removeInvalidRows_keepsTheOriginal() throws Exception {
    Game game = mock(Game.class);
    when(game.getRom()).thenReturn("taf_l7");
    when(folderLookupService.getAltSoundFolder(game, "taf_l7")).thenReturn(tempDir.toFile());
    Path csv = tempDir.resolve("g-sound.csv");
    // the line ends and a character that is not UTF-8 must not change
    byte[] original = "ID,TYPE,GAIN,,FNAME\r\n# \u00e9\n0x1,music,50,1,\u00e9.ogg\r\ndrain,OGG,50,1,b.ogg\nquick,sfx,50,1,c.ogg".getBytes(StandardCharsets.ISO_8859_1);
    Files.write(csv, original);
    Files.writeString(tempDir.resolve("g-sound.csv.bak"), "older version");
    assertEquals("2", altSoundService.getInvalidRowOptions(game).getLast());

    altSoundService.removeInvalidRows(game);

    assertEquals("ID,TYPE,GAIN,,FNAME\r\n# \u00e9\n0x1,music,50,1,\u00e9.ogg\r\n", Files.readString(csv, StandardCharsets.ISO_8859_1));
    assertEquals("older version", Files.readString(tempDir.resolve("g-sound.csv.bak")));
    assertArrayEquals(original, Files.readAllBytes(tempDir.resolve("g-sound.csv (1).bak")));
    assertTrue(altSoundService.getInvalidRowOptions(game).isEmpty());
    assertFalse(Files.exists(tempDir.resolve("g-sound.csv.tmp")));
  }

  @Test
  void removeInvalidRows_failsWithoutValidLine() throws Exception {
    Game game = mock(Game.class);
    when(game.getRom()).thenReturn("taf_l7");
    when(folderLookupService.getAltSoundFolder(game, "taf_l7")).thenReturn(tempDir.toFile());
    Path csv = tempDir.resolve("altsound.csv");
    Files.writeString(csv, "ID,CHANNEL,DUCK,GAIN,LOOP,STOP,NAME,FNAME\nx,y\n");

    assertThrows(IOException.class, () -> altSoundService.removeInvalidRows(game));

    assertEquals("ID,CHANNEL,DUCK,GAIN,LOOP,STOP,NAME,FNAME\nx,y\n", Files.readString(csv));
    assertFalse(Files.exists(tempDir.resolve("altsound.csv.bak")));
  }

  @Test
  void installsIntoTheRomFolderWithoutAlias() throws Exception {
    Game game = mock(Game.class);
    File romFolder = tempDir.resolve("altsound/twst_405").toFile();
    when(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).thenReturn(romFolder);
    when(vPinMameService.getOptions("twst_405")).thenReturn(mock(VPinMameOptions.class));

    altSoundService.installAltSound(game, "twst_405", createArchive(), null);

    verify(folderLookupService).getAltSoundInstallFolder(game, "twst_405");
  }

  private File createArchive() throws Exception {
    File archive = tempDir.resolve("altsound.zip").toFile();
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      out.putNextEntry(new ZipEntry("altsound.csv"));
      out.write("ID,CHANNEL".getBytes());
      out.closeEntry();
    }
    return archive;
  }

  @Test
  void installsFlacFiles() throws Exception {
    Game game = mock(Game.class);
    File romFolder = tempDir.resolve("altsound/twst_405").toFile();
    when(folderLookupService.getAltSoundInstallFolder(game, "twst_405")).thenReturn(romFolder);
    when(vPinMameService.getOptions("twst_405")).thenReturn(mock(VPinMameOptions.class));
    File archive = tempDir.resolve("flac.zip").toFile();
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      for (String name : new String[]{"altsound.csv", "music.flac"}) {
        out.putNextEntry(new ZipEntry(name));
        out.write("x".getBytes());
        out.closeEntry();
      }
    }

    altSoundService.installAltSound(game, "twst_405", archive, null);

    org.junit.jupiter.api.Assertions.assertTrue(new File(romFolder, "music.flac").isFile());
  }

  @Test
  void deletesOnlyBelowTheAltSoundFolder() throws Exception {
    Game game = mock(Game.class);
    File root = tempDir.resolve("Table/altsound").toFile();
    File pack = new File(root, "twst_405");
    java.nio.file.Files.createDirectories(pack.toPath());
    when(game.getRom()).thenReturn("twst_405");
    when(folderLookupService.getAltSoundRootFolder(game, "twst_405")).thenReturn(root);

    when(folderLookupService.getAltSoundFolder(game, "twst_405")).thenReturn(root);
    org.junit.jupiter.api.Assertions.assertFalse(altSoundService.delete(game));
    org.junit.jupiter.api.Assertions.assertTrue(pack.isDirectory());

    when(folderLookupService.getAltSoundFolder(game, "twst_405")).thenReturn(pack);
    org.junit.jupiter.api.Assertions.assertTrue(altSoundService.delete(game));
    org.junit.jupiter.api.Assertions.assertFalse(pack.exists());
  }
}
