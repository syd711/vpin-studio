package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.vpxz.VPXZPackageInfo;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class VPXZFileServiceTest {

  @Mock
  private FrontendService frontendService;

  @Mock
  private FolderLookupService folderLookupService;

  @Mock
  private AltColorService altColorService;

  @Mock
  private de.mephisto.vpin.server.altsound.AltSoundService altSoundService;

  @Mock
  private de.mephisto.vpin.server.music.MusicService musicService;

  @InjectMocks
  private VPXZFileService vpxzFileService;

  @TempDir
  File tempDir;

  private Game game;
  private File tableFile;

  private File file(String name) throws IOException {
    File file = new File(tempDir, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), name);
    return file;
  }

  @BeforeEach
  void setUp() throws IOException {
    tableFile = file("Table.vpx");
    game = mock(Game.class);
    when(game.getGameFileName()).thenReturn("Table.vpx");
    when(game.getGameFile()).thenReturn(tableFile);
    when(game.getPOVFile()).thenReturn(new File(tempDir, "Table.pov"));
    when(game.getResFile()).thenReturn(new File(tempDir, "Table.res"));
    when(game.getEffectiveVBSFile()).thenReturn(new File(tempDir, "Table.vbs"));
    when(game.getEffectiveIniFile()).thenReturn(new File(tempDir, "Table.ini"));
    when(game.getDirectB2SFile()).thenReturn(new File(tempDir, "Table.directb2s"));
  }

  private static List<String> names(List<VPXZFileService.VpxzEntry> entries) {
    return entries.stream().map(VPXZFileService.VpxzEntry::archiveName).collect(Collectors.toList());
  }

  @Test
  void collectEntries_noMameFolders_onlyTable() {
    // no emulator MAME folder: the lookups return null
    when(folderLookupService.getRomFile(game)).thenReturn(null);
    when(folderLookupService.getNvRamFile(game)).thenReturn(null);
    when(folderLookupService.getCfgFile(game)).thenReturn(null);

    VPXZPackageInfo packageInfo = new VPXZPackageInfo();
    List<VPXZFileService.VpxzEntry> entries = vpxzFileService.collectEntries(packageInfo, new VPXZSettings(), null, game);

    assertEquals(List.of("Table.vpx"), names(entries));
    assertNotNull(packageInfo.getVpx());
    assertNull(packageInfo.getNvRam());
  }

  @Test
  void collectEntries_allFiles() throws IOException {
    when(folderLookupService.getRomFile(game)).thenReturn(file("roms/afm.zip"));
    when(folderLookupService.getNvRamFile(game)).thenReturn(file("nvram/afm.nv"));
    when(folderLookupService.getCfgFile(game)).thenReturn(file("cfg/afm.cfg"));
    file("Table.pov");
    file("Table.res");
    file("Table.vbs");
    file("Table.ini");
    file("Other Name.directb2s");
    when(game.getDirectB2SFile()).thenReturn(new File(tempDir, "Other Name.directb2s"));
    file("altcolor/afm/pin2dmd.pal");
    file("altcolor/afm/sub/afm.cRZ");
    when(altColorService.getAltColorFolders(game)).thenReturn(List.of(new File(tempDir, "altcolor/afm")));

    VPXZPackageInfo packageInfo = new VPXZPackageInfo();
    List<VPXZFileService.VpxzEntry> entries = vpxzFileService.collectEntries(packageInfo, new VPXZSettings(), null, game);

    assertEquals(List.of("pinmame/roms/afm.zip", "pinmame/nvram/afm.nv", "Table.pov", "Table.res", "Table.vbs", "Table.ini", "Table.vpx",
        "pinmame/cfg/afm.cfg", "Table.directb2s", "pinmame/altcolor/afm/pin2dmd.pal", "pinmame/altcolor/afm/sub/afm.cRZ"), names(entries));
    assertNotNull(packageInfo.getDirectB2S());
    assertEquals(2, packageInfo.getAltColor().getFiles());
    assertEquals(VPXZFileService.getTotalSize(entries), entries.stream().mapToLong(e -> e.file().length()).sum());
  }

  @Test
  void collectEntries_effectiveFilesAltSoundAndMusic() throws IOException {
    when(game.getEffectiveVBSFile()).thenReturn(file("scripts/Table.vbs"));
    when(game.getEffectiveIniFile()).thenReturn(file("Folder.ini"));
    file("altsound/afm/altsound.csv");
    when(altSoundService.getAltSoundFolder(game)).thenReturn(new File(tempDir, "altsound/afm"));
    when(folderLookupService.getUsedMusicFolder(game)).thenReturn(new File(tempDir, "music"));
    when(musicService.getMp3Files(game)).thenReturn(List.of(file("music/AFM/theme.mp3")));

    VPXZSettings settings = new VPXZSettings();
    assertEquals(List.of("Table.vbs", "Table.ini", "Table.vpx", "pinmame/altsound/afm/altsound.csv", "music/AFM/theme.mp3"),
        names(vpxzFileService.collectEntries(new VPXZPackageInfo(), settings, null, game)));

    settings.setAltSound(false);
    settings.setMusic(false);
    assertEquals(List.of("Table.vbs", "Table.ini", "Table.vpx"),
        names(vpxzFileService.collectEntries(new VPXZPackageInfo(), settings, null, game)));
  }

  @Test
  void collectEntries_respectsSettings() throws IOException {
    when(folderLookupService.getRomFile(game)).thenReturn(file("roms/afm.zip"));
    when(folderLookupService.getNvRamFile(game)).thenReturn(file("nvram/afm.nv"));
    file("Table.vbs");
    file("Table.directb2s");
    file("altcolor/afm/pin2dmd.pal");
    when(altColorService.getAltColorFolders(game)).thenReturn(List.of(new File(tempDir, "altcolor/afm")));

    VPXZSettings settings = new VPXZSettings();
    settings.setRom(false);
    settings.setNvRam(false);
    settings.setVbs(false);
    settings.setDirectB2S(false);
    settings.setAltColor(false);

    List<VPXZFileService.VpxzEntry> entries = vpxzFileService.collectEntries(new VPXZPackageInfo(), settings, null, game);

    assertEquals(List.of("Table.vpx"), names(entries));
  }

  @Test
  void resolveVpxStandaloneFile_rejectsInvalidPaths() {
    assertNull(vpxzFileService.resolveVpxStandaloneFile(null));
    assertNull(vpxzFileService.resolveVpxStandaloneFile(" "));
    assertNull(vpxzFileService.resolveVpxStandaloneFile("../../vpin-studio.db"));
    assertNull(vpxzFileService.resolveVpxStandaloneFile("does not exist/table.vbs"));
  }
}
