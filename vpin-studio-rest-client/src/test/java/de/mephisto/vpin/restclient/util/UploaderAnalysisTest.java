package de.mephisto.vpin.restclient.util;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UploaderAnalysisTest {

  private UploaderAnalysis newAnalysisForArchive(String archiveName, String... fileNames) {
    UploaderAnalysis analysis = new UploaderAnalysis(true, new File(archiveName));
    for (String fileName : fileNames) {
      analysis.analyze(fileName, false, 0);
    }
    return analysis;
  }

  private UploaderAnalysis newAnalysis(String... fileNames) {
    return newAnalysisForArchive("dummy.zip", fileNames);
  }

  // ---------------------------------------------------------------------
  // getRomFromPupPack() / getPUPPackFolder()
  // ---------------------------------------------------------------------

  @Test
  public void testRomFromPupPackViaScriptOnly() {
    UploaderAnalysis analysis = newAnalysis(
        "MyGame/scriptonly.txt",
        "MyGame/table.vpx");

    assertEquals("MyGame", analysis.getRomFromPupPack());
    assertEquals("MyGame", analysis.getPUPPackFolder());
  }

  @Test
  public void testRomFromPupPackPrefersShorterBatOverPupPath() {
    UploaderAnalysis analysis = newAnalysis(
        "MyGame/options.bat",
        "MyGame/sub/options/screen.pup");

    // fewer path segments wins
    assertEquals("MyGame", analysis.getRomFromPupPack());
  }

  @Test
  public void testRomFromPupPackReturnsNullWhenUnsupported() {
    UploaderAnalysis analysis = new UploaderAnalysis(false, new File("dummy.zip"));
    analysis.analyze("MyGame/scriptonly.txt", false, 0);

    assertNull(analysis.getRomFromPupPack());
  }

  @Test
  public void testRomFromPupPackReturnsNullWithoutRelevantFiles() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNull(analysis.getRomFromPupPack());
  }

  // ---------------------------------------------------------------------
  // getPupPackRootDirectory()
  // ---------------------------------------------------------------------

  @Test
  public void testPupPackRootDirectoryResolved() {
    UploaderAnalysis analysis = newAnalysis(
        "MyPack/screens.pup",
        "MyPack/Options/options.bat");

    // shortest matching path wins, so the "Options" subfolder is excluded
    assertEquals("MyPack/", analysis.getPupPackRootDirectory());
  }

  @Test
  public void testPupPackRootDirectoryNullWhenParentFolderHasWhitespace() {
    UploaderAnalysis analysis = newAnalysis("My Pack/screens.pup");
    assertNull(analysis.getPupPackRootDirectory());
  }

  @Test
  public void testPupPackRootDirectoryNullWithoutMarkerFiles() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNull(analysis.getPupPackRootDirectory());
  }

  @Test
  public void testPupPackRootDirectoryResolvedByVideoFolderStructureFallback() {
    // no screens.pup/options.bat/scriptonly.txt marker anywhere, but the folder shape
    // (>= 10 subfolders holding >= 10 videos in total) mirrors a real-world pup pack,
    // e.g. "BJBJ" in "Beetlejuice Beetlejuice 1.2.0 VPX 2026.zip"
    List<String> files = new ArrayList<>();
    files.add("MyGame/table.vpx");
    for (int i = 0; i < 10; i++) {
      files.add("MyGame/BJBJ/videoscreen" + i + "/video.mkv");
    }
    UploaderAnalysis analysis = newAnalysis(files.toArray(new String[0]));

    assertEquals("MyGame/BJBJ/", analysis.getPupPackRootDirectory());
  }

  @Test
  public void testPupPackRootDirectoryFallbackRequiresEnoughSubfolders() {
    List<String> files = new ArrayList<>();
    files.add("MyGame/table.vpx");
    for (int i = 0; i < 9; i++) {
      files.add("MyGame/BJBJ/videoscreen" + i + "/video.mkv");
    }
    UploaderAnalysis analysis = newAnalysis(files.toArray(new String[0]));

    assertNull(analysis.getPupPackRootDirectory());
  }

  @Test
  public void testPupPackRootDirectoryFallbackRequiresEnoughVideos() {
    List<String> files = new ArrayList<>();
    files.add("MyGame/table.vpx");
    for (int i = 0; i < 10; i++) {
      // 10 subfolders, but only readme files inside - no videos
      files.add("MyGame/BJBJ/screen" + i + "/notes.txt");
    }
    UploaderAnalysis analysis = newAnalysis(files.toArray(new String[0]));

    assertNull(analysis.getPupPackRootDirectory());
  }

  @Test
  public void testPupPackRootDirectoryFromRealWorldBeetlejuiceArchive() throws Exception {
    File archive = new File("C:/vPinball/vpin-dropins/Beetlejuice Beetlejuice 1.2.0 VPX 2026.zip");
    Assumptions.assumeTrue(archive.exists(), "Real-world fixture archive not available on this machine, skipping.");

    UploaderAnalysis analysis = new UploaderAnalysis(true, archive);
    analysis.analyze();

    String pupPackRootDirectory = analysis.getPupPackRootDirectory();
    assertNotNull(pupPackRootDirectory, "BJBJ should be detected as pup pack root via the video folder structure fallback");
    assertTrue(pupPackRootDirectory.endsWith("BJBJ/"));
  }

  @Test
  public void testPUPPackFolderFromRealWorldBeetlejuiceArchive() throws Exception {
    File archive = new File("C:/vPinball/vpin-dropins/Beetlejuice Beetlejuice 1.2.0 VPX 2026.zip");
    Assumptions.assumeTrue(archive.exists(), "Real-world fixture archive not available on this machine, skipping.");

    UploaderAnalysis analysis = new UploaderAnalysis(true, archive);
    analysis.analyze();

    String pupPackFolder = analysis.getPUPPackFolder();
    assertNotNull(pupPackFolder, "BJBJ should be detected as pup pack root");
    assertTrue(pupPackFolder.endsWith("BJBJ"), "Expected BJBJ but got: " + pupPackFolder);
  }

  // ---------------------------------------------------------------------
  // getAltSoundFolder()
  // ---------------------------------------------------------------------

  @Test
  public void testAltSoundFolderResolved() {
    UploaderAnalysis analysis = newAnalysis("MyGame/altsound/altsound.csv");
    assertEquals("MyGame/altsound", analysis.getAltSoundFolder());
  }

  @Test
  public void testAltSoundFolderNullWithoutAltSoundFiles() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNull(analysis.getAltSoundFolder());
  }

  // ---------------------------------------------------------------------
  // getRomFromArchive()
  // ---------------------------------------------------------------------

  @Test
  public void testRomFromArchiveSelfExcludesNestedZipByDefault() {
    // analyze() auto-registers every ".zip" entry as an excluded file, so right
    // after analysis a nested zip is invisible to getRomFromArchive() ...
    UploaderAnalysis analysis = newAnalysis("roms/mygame.zip");
    assertNull(analysis.getRomFromArchive());
  }

  @Test
  public void testRomFromArchiveResolvesBaseNameOfZipOnceExclusionsAreReset() {
    // ... which is why callers (see PupPacksResource) reset/replace the exclusions
    // via setExclusions() before reading getRomFromArchive().
    UploaderAnalysis analysis = newAnalysis("roms/mygame.zip");
    analysis.resetExclusions();
    assertEquals("mygame", analysis.getRomFromArchive());
  }

  @Test
  public void testRomFromArchiveNullWithoutZip() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNull(analysis.getRomFromArchive());
  }

  @Test
  public void testZipOfAltSoundPackageIsNoRom() {
    // the upload dialog does not list the files of the package, so the zip is not part of the exclusions it sends
    for (String folder : List.of("afm_113b/", "")) {
      UploaderAnalysis analysis = newAnalysis(folder + "a.ogg", folder + "g-sound.csv", folder + "g-sound.zip");
      analysis.resetExclusions();
      assertNull(analysis.validateAssetTypeInArchive(AssetType.ALT_SOUND));
      assertNotNull(analysis.validateAssetTypeInArchive(AssetType.ROM));
      assertFalse(analysis.getAssetTypes().contains(AssetType.ROM));
      assertNull(analysis.getRomFromArchive());
      assertNull(analysis.getFileNameWithPathForAssetType(AssetType.ZIP, "afm_113b"));
    }
  }

  @Test
  public void testRomNextToAltSoundPackageIsStillFound() {
    UploaderAnalysis analysis = newAnalysis("Foo/altsound/afm_113b/g-sound.csv", "Foo/altsound/afm_113b/g-sound.zip", "Foo/afm_113b.zip");
    analysis.resetExclusions();
    assertNull(analysis.validateAssetTypeInArchive(AssetType.ROM));
    assertEquals("Foo/afm_113b.zip", analysis.getFileNameWithPathForAssetType(AssetType.ZIP, null));

    // all files in one folder
    UploaderAnalysis flat = newAnalysis("Foo/Foo.vpx", "Foo/altsound.csv", "Foo/afm_113b.zip");
    flat.resetExclusions();
    assertNull(flat.validateAssetTypeInArchive(AssetType.ROM));
    assertEquals("afm_113b", flat.getRomFromArchive());
  }

  // ---------------------------------------------------------------------
  // getPatchFile()
  // ---------------------------------------------------------------------

  @Test
  public void testGetPatchFile() {
    UploaderAnalysis analysis = newAnalysis("patches/update.dif", "MyGame/table.vpx");
    assertEquals("patches/update.dif", analysis.getPatchFile());
  }

  @Test
  public void testGetPatchFileNull() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNull(analysis.getPatchFile());
  }

  // ---------------------------------------------------------------------
  // getFileNameForAssetType() / getFileNamesForAssetType() / getFileNamesForExtension()
  // ---------------------------------------------------------------------

  @Test
  public void testGetFileNameForAssetType() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx", "MyGame/table.cfg");
    assertEquals("table.vpx", analysis.getFileNameForAssetType(AssetType.VPX));
    assertEquals("table.cfg", analysis.getFileNameForAssetType(AssetType.CFG));
    assertNull(analysis.getFileNameForAssetType(AssetType.VPT));
  }

  @Test
  public void testGetFileNameForAssetTypeIniSkipsAltsoundIni() {
    UploaderAnalysis analysis = newAnalysis("MyGame/altsound.ini", "MyGame/table.ini");
    assertEquals("table.ini", analysis.getFileNameForAssetType(AssetType.INI));
  }

  @Test
  public void testGetFileNamesForAssetType() {
    UploaderAnalysis analysis = newAnalysis("MyGame/a.pal", "MyGame/b.pal", "MyGame/c.vni");
    List<String> pals = analysis.getFileNamesForAssetType(AssetType.PAL);
    assertEquals(2, pals.size());
    assertTrue(pals.contains("a.pal"));
    assertTrue(pals.contains("b.pal"));
  }

  @Test
  public void testGetFileNamesForExtension() {
    UploaderAnalysis analysis = newAnalysis("MyGame/a.mp3", "MyGame/b.mp3", "MyGame/c.wav");
    List<String> mp3s = analysis.getFileNamesForExtension("mp3");
    assertEquals(2, mp3s.size());
  }

  @Test
  public void testGetFileNameWithPathForExtension() {
    UploaderAnalysis analysis = newAnalysis("MyGame/sub/table.directb2s");
    assertEquals("MyGame/sub/table.directb2s", analysis.getFileNameWithPathForExtension("directb2s"));
  }

  // ---------------------------------------------------------------------
  // exclusions
  // ---------------------------------------------------------------------

  @Test
  public void testExcludedFilesAreFilteredOut() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx", "MyGame/table.cfg");
    analysis.setExclusions(Arrays.asList("MyGame/table.cfg"), Arrays.asList());

    assertNull(analysis.getFileNameForAssetType(AssetType.CFG));
    assertNotNull(analysis.getFileNameForAssetType(AssetType.VPX));
    assertEquals(1, analysis.getExcludedFiles().size());
    assertEquals(1, analysis.getExclusions().size());
  }

  @Test
  public void testExcludedFoldersFilterNestedFiles() {
    UploaderAnalysis analysis = newAnalysis("MyGame/extra/notes.txt", "MyGame/table.vpx");
    analysis.setExclusions(Arrays.asList(), Arrays.asList("MyGame/extra"));

    List<String> vpx = analysis.getFileNamesForExtension("vpx");
    assertEquals(1, vpx.size());
    List<String> txt = analysis.getFileNamesForExtension("txt");
    assertTrue(txt.isEmpty());
  }

  @Test
  public void testResetExclusionsClearsFilters() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.cfg");
    analysis.setExclusions(new ArrayList<>(Arrays.asList("MyGame/table.cfg")), new ArrayList<>());
    assertEquals(1, analysis.getExcludedFiles().size());

    analysis.resetExclusions();
    assertTrue(analysis.getExcludedFiles().isEmpty());
    assertNotNull(analysis.getFileNameForAssetType(AssetType.CFG));
  }

  // ---------------------------------------------------------------------
  // reset() / getFileNamesWithPath() / getFoldersWithPath()
  // ---------------------------------------------------------------------

  @Test
  public void testResetClearsAnalyzedEntries() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertFalse(analysis.getFileNamesWithPath().isEmpty());
    assertFalse(analysis.getFoldersWithPath().isEmpty());

    analysis.reset();
    assertTrue(analysis.getFileNamesWithPath().isEmpty());
    assertTrue(analysis.getFoldersWithPath().isEmpty());
  }

  // ---------------------------------------------------------------------
  // isArchive()
  // ---------------------------------------------------------------------

  @Test
  public void testIsArchiveTrueForZip() {
    UploaderAnalysis analysis = newAnalysisForArchive("MyGame.zip");
    assertTrue(analysis.isArchive());
  }

  @Test
  public void testIsArchiveFalseForVpx() {
    UploaderAnalysis analysis = newAnalysisForArchive("MyGame.vpx");
    assertFalse(analysis.isArchive());
  }

  // ---------------------------------------------------------------------
  // isVpxOrFpTable() / isVpxTable() / isFpTable() / isPatch() / getEmulatorType()
  // ---------------------------------------------------------------------

  @Test
  public void testIsVpxTableByDirectExtension() {
    UploaderAnalysis analysis = newAnalysisForArchive("MyGame.vpx");
    assertTrue(analysis.isVpxTable());
    assertTrue(analysis.isVpxOrFpTable());
    assertFalse(analysis.isFpTable());
    assertEquals(EmulatorType.VisualPinball, analysis.getEmulatorType());
  }

  @Test
  public void testIsFpTableByArchiveContent() {
    UploaderAnalysis analysis = newAnalysisForArchive("MyGame.zip", "MyGame/table.fpt");
    assertTrue(analysis.isFpTable());
    assertTrue(analysis.isVpxOrFpTable());
    assertEquals(EmulatorType.FuturePinball, analysis.getEmulatorType());
  }

  @Test
  public void testIsPatchByExtension() {
    UploaderAnalysis analysis = newAnalysisForArchive("update.dif");
    assertTrue(analysis.isPatch());
  }

  @Test
  public void testGetEmulatorTypeNullWhenUnresolvable() {
    UploaderAnalysis analysis = newAnalysisForArchive("readme.txt");
    assertNull(analysis.getEmulatorType());
  }

  // ---------------------------------------------------------------------
  // validateAssetTypeInArchive()
  // ---------------------------------------------------------------------

  @Test
  public void testValidateAssetTypeInArchiveVpxPresent() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNull(analysis.validateAssetTypeInArchive(AssetType.VPX));
  }

  @Test
  public void testValidateAssetTypeInArchiveVpxMissing() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpt");
    assertNotNull(analysis.validateAssetTypeInArchive(AssetType.VPX));
  }

  @Test
  public void testValidateAssetTypeInArchiveDirectB2s() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.directb2s");
    assertNull(analysis.validateAssetTypeInArchive(AssetType.DIRECTB2S));
  }

  @Test
  public void testValidateAssetTypeInArchiveDif() {
    UploaderAnalysis analysis = newAnalysis("patch.dif");
    assertNull(analysis.validateAssetTypeInArchive(AssetType.DIF));
  }

  @Test
  public void testValidateAssetTypeInArchivePupPack() {
    UploaderAnalysis analysis = newAnalysis("MyPack/screens.pup");
    assertNull(analysis.validateAssetTypeInArchive(AssetType.PUP_PACK));
  }

  @Test
  public void testValidateAssetTypeInArchivePupPackMissing() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNotNull(analysis.validateAssetTypeInArchive(AssetType.PUP_PACK));
  }

  // ---------------------------------------------------------------------
  // isBackglass() / isRes()
  // ---------------------------------------------------------------------

  @Test
  public void testB2SProIsBackglass() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.B2SPro");
    assertTrue(analysis.isBackglass());
    assertNull(analysis.validateAssetTypeInArchive(AssetType.DIRECTB2S));
    assertEquals(List.of("table.B2SPro"), analysis.getFileNamesForAssetType(AssetType.DIRECTB2S));
    assertEquals(AssetType.DIRECTB2S, AssetType.fromExtension(null, "b2spro"));
    assertEquals(List.of("B2SPro"), analysis.getRequiredVpxPlugins());
  }

  @Test
  public void testIsBackglassAndIsRes() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.directb2s", "MyGame/table.res");
    assertTrue(analysis.isBackglass());
    assertTrue(analysis.isRes());
  }

  // ---------------------------------------------------------------------
  // isMusic() / isDMD()
  // ---------------------------------------------------------------------

  @Test
  public void testIsMusicTrueWithMusicFiles() {
    UploaderAnalysis analysis = newAnalysis("MyGame/music/theme.mp3");
    assertTrue(analysis.isMusic());
  }

  @Test
  public void testIsMusicFalseWhenAltSound() {
    // altsound.csv files make isAltSound() true, which suppresses isMusic()
    UploaderAnalysis analysis = newAnalysis("MyGame/altsound.csv", "MyGame/theme.mp3");
    assertFalse(analysis.isMusic());
  }

  @Test
  public void testIsDMDTrueForUltraDMDFolder() {
    UploaderAnalysis analysis = newAnalysis("MyGame/UltraDMD/video.mp4");
    assertTrue(analysis.isDMD());
    assertEquals("MyGame/UltraDMD", analysis.getDMDPath());
  }

  @Test
  public void testIsDMDFalseForPlainDMDFolder() {
    // segment literally named "DMD" is explicitly excluded
    UploaderAnalysis analysis = newAnalysis("MyGame/DMD/image.png");
    assertFalse(analysis.isDMD());
  }

  // ---------------------------------------------------------------------
  // getRelativeMusicPath() / getRelativeMusicPathWithoutMusicFolder()
  // ---------------------------------------------------------------------

  @Test
  public void testGetRelativeMusicPath() {
    UploaderAnalysis analysis = newAnalysis("MyGame/music/theme.mp3");
    assertEquals("MyGame/music/", analysis.getRelativeMusicPath());
    assertEquals("", analysis.getRelativeMusicPathWithoutMusicFolder());
  }

  @Test
  public void testMusicPathStartsBelowTheMusicFolder() {
    assertEquals("primus/", newAnalysis("Primus 1.1/Music/primus/a.mp3").getRelativeMusicPathWithoutMusicFolder());
    assertEquals("primus/", newAnalysis("Music/primus/a.mp3").getRelativeMusicPathWithoutMusicFolder());
    assertEquals("My Music/primus/", newAnalysis("My Music/primus/a.mp3").getRelativeMusicPathWithoutMusicFolder());
    assertEquals("Primus 1.1/Music/", UploaderAnalysis.getMusicRootFolder("Primus 1.1/Music/primus/"));
    assertNull(UploaderAnalysis.getMusicRootFolder("My Music/primus/"));
  }

  @Test
  public void testDmdInstallPathWithoutWrapperFolder() {
    assertEquals("UltraDMD", newAnalysis("MyGame/UltraDMD/video.mp4").getDMDInstallPath());
    assertEquals("TableDMD", newAnalysis("My Game 1.0/TableDMD/video.mp4").getDMDInstallPath());
    assertNull(newAnalysis("MyGame/a.png").getDMDInstallPath());
  }

  @Test
  public void testAssetTypesOfTableFiles() {
    assertEquals(List.of(AssetType.VBS, AssetType.NIX, AssetType.SCV), newAnalysis("a/Table.vbs", "a/Table.nix", "a/Table.scv").getAssetTypes());
    assertEquals(List.of(AssetType.CFG), newAnalysis("taf.cfg").getAssetTypes());
    assertEquals(1, newAnalysis("taf.cRZ").getAssetTypes().size());
  }

  @Test
  public void testScriptsOfPupPackAreNoTableScripts() {
    UploaderAnalysis analysis = newAnalysis("MyPack/screens.pup", "MyPack/helper.vbs", "MyPack/settings.ini", "MyPack/video.cfg");
    assertTrue(analysis.getFileNamesForAssetType(AssetType.VBS).isEmpty());
    assertTrue(analysis.getFileNamesForAssetType(AssetType.INI).isEmpty());
    assertEquals(List.of(AssetType.PUP_PACK), analysis.getAssetTypes());
  }

  @Test
  public void testGetRelativeMusicPathIgnoresPupPackAudio() {
    UploaderAnalysis analysis = newAnalysis(
        "MyPack/screens.pup",
        "MyPack/sound/theme.mp3");
    assertNull(analysis.getRelativeMusicPath());
  }

  // ---------------------------------------------------------------------
  // getPopperMediaFiles()
  // ---------------------------------------------------------------------

  @Test
  public void testGetPopperMediaFilesForMenuScreen() {
    // files belonging to a resolved pup pack are excluded from the generic media
    // pack lookup, so keep these outside of any pup pack root directory
    UploaderAnalysis analysis = newAnalysis(
        "Menu/fulldmd.png",
        "Menu/apron.png");

    List<String> menuFiles = analysis.getPopperMediaFiles(VPinScreen.Menu);
    assertEquals(2, menuFiles.size());
  }

  @Test
  public void testGetPopperMediaFilesEmptyWhenPupPacksUnsupported() {
    UploaderAnalysis analysis = new UploaderAnalysis(false, new File("dummy.zip"));
    analysis.analyze("MyPack/Menu/apron.png", false, 0);

    assertTrue(analysis.getPopperMediaFiles(VPinScreen.Menu).isEmpty());
  }

  @Test
  public void testNixieAndScoreViewLayoutsAreTableAssets() {
    UploaderAnalysis analysis = newAnalysis(
        "Card Whiz/Card Whiz.vpx",
        "Card Whiz/Card Whiz.nix",
        "Card Whiz/Card Whiz.scv",
        "Card Whiz/Card Whiz.vbs");

    assertEquals(List.of("Card Whiz.nix"), analysis.getFileNamesForAssetType(AssetType.NIX));
    assertEquals(List.of("Card Whiz.scv"), analysis.getFileNamesForAssetType(AssetType.SCV));
    assertEquals("nix", AssetType.NIX.getExtension());
    assertEquals("scv", AssetType.SCV.getExtension());
    // restored with the table file
    de.mephisto.vpin.restclient.preferences.BackupSettings settings = new de.mephisto.vpin.restclient.preferences.BackupSettings();
    assertTrue(settings.isAssetEnabled(AssetType.SCV));
    settings.setVpx(false);
    assertFalse(settings.isAssetEnabled(AssetType.NIX));
    assertFalse(settings.isAssetEnabled(AssetType.SCV));
  }

  @Test
  public void testMediasFolderUsesTheMediaType() {
    UploaderAnalysis analysis = newAnalysis(
        "Card Whiz/Card Whiz.vpx",
        "Card Whiz/medias/(Playfield) Card Whiz.f4v",
        "Card Whiz/medias/(ScoreView) Card Whiz.webp",
        "Card Whiz/medias/(RealDMD) Card Whiz.mp4",
        "Card Whiz/medias/(Audio) Card Whiz.mp3");

    assertEquals(List.of("Card Whiz/medias/(Playfield) Card Whiz.f4v"), analysis.getPopperMediaFiles(VPinScreen.PlayField));
    assertEquals(List.of("Card Whiz/medias/(ScoreView) Card Whiz.webp"), analysis.getPopperMediaFiles(VPinScreen.DMD));
    // "Card" in the table name is no hint for instruction cards
    assertTrue(analysis.getPopperMediaFiles(VPinScreen.GameHelp).isEmpty());
    assertEquals(3, analysis.getTableMediasFiles().size());
    assertFalse(analysis.isMusic());
    assertNull(analysis.getRelativeMusicPath());
  }

  @Test
  public void testTableMediasFilesOnlyNextToTheTable() {
    UploaderAnalysis analysis = newAnalysis(
        "Twister/Twister.vpx",
        "Other/medias/(Playfield) Other.mp4");

    assertTrue(analysis.getTableMediasFiles().isEmpty());
  }

  // ---------------------------------------------------------------------
  // getReadMeText()
  // ---------------------------------------------------------------------

  @Test
  public void testGetReadMeTextNullByDefault() {
    UploaderAnalysis analysis = newAnalysis("MyGame/table.vpx");
    assertNull(analysis.getReadMeText());
  }
}
