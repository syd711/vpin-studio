package de.mephisto.vpin.restclient.util;

import de.mephisto.vpin.restclient.assets.AssetType;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Archives with a table in the VPX 10.8.1 / 10.9 file layout, see VPX-10.8.1-FileLayout.md
 */
public class UploaderAnalysisPerTableLayoutTest {

  private UploaderAnalysis newAnalysis(String... fileNames) {
    UploaderAnalysis analysis = new UploaderAnalysis(true, new File("dummy.zip"));
    for (String fileName : fileNames) {
      analysis.analyze(fileName, false, 0);
    }
    return analysis;
  }

  private UploaderAnalysis newPerTableAnalysis() {
    return newAnalysis(
        "Twister (Sega 1996)/Twister v1.1.vpx",
        "Twister (Sega 1996)/Twister (Sega 1996).directb2s",
        "Twister (Sega 1996)/Twister (Sega 1996).info",
        "Twister (Sega 1996)/altsound/twst_405/a.ogg",
        "Twister (Sega 1996)/altsound/twst_405/altsound.csv",
        "Twister (Sega 1996)/music/theme.mp3",
        "Twister (Sega 1996)/pinmame/roms/twst_405.zip",
        "Twister (Sega 1996)/pinmame/nvram/twst_405.nv",
        "Twister (Sega 1996)/serum/twst_405/twst_405.cRZ");
  }

  @Test
  public void testPerTableLayoutIsDetected() {
    UploaderAnalysis analysis = newPerTableAnalysis();
    assertTrue(analysis.isPerTableLayout());
    assertEquals("Twister (Sega 1996)", analysis.getTableFolderName());
    assertEquals("Twister (Sega 1996)/Twister (Sega 1996).info", analysis.getTableInfoFileWithPath());
  }

  @Test
  public void testRomOfThePinmameFolderIsNotExcluded() {
    UploaderAnalysis analysis = newPerTableAnalysis();
    assertFalse(analysis.getExcludedFiles().contains("Twister (Sega 1996)/pinmame/roms/twst_405.zip"));
    assertNull(analysis.validateAssetTypeInArchive(AssetType.ROM));
    assertEquals("twst_405", analysis.getRomFromArchive());
    assertEquals("twst_405.nv", analysis.getFileNameForAssetType(AssetType.NV));
  }

  @Test
  public void testMusicNextToAltSoundIsResolved() {
    UploaderAnalysis analysis = newPerTableAnalysis();
    assertEquals("Twister (Sega 1996)/altsound/twst_405", analysis.getAltSoundFolder());
    assertEquals("Twister (Sega 1996)/music", analysis.getMusicFolder());
    assertEquals("Twister (Sega 1996)/music/", analysis.getRelativeMusicPath());
    assertTrue(analysis.isMusic());
  }

  @Test
  public void testAltSoundOnlyArchiveIsNoMusic() {
    UploaderAnalysis analysis = newAnalysis("twst_405/a.ogg", "twst_405/altsound.csv");
    assertFalse(analysis.isMusic());

    UploaderAnalysis rootAnalysis = newAnalysis("a.ogg", "altsound.csv");
    assertFalse(rootAnalysis.isMusic());
  }

  @Test
  public void testLegacyArchiveIsNoPerTableLayout() {
    UploaderAnalysis analysis = newAnalysis(
        "Twister/Twister.vpx",
        "Twister/Twister.directb2s",
        "Twister/twst_405.zip");
    assertFalse(analysis.isPerTableLayout());
    assertEquals("Twister", analysis.getTableFolderName());
    assertNull(analysis.getTableInfoFileWithPath());
    assertTrue(analysis.getExcludedFiles().contains("Twister/twst_405.zip"));
  }

  @Test
  public void testRootTableHasNoFolderName() {
    UploaderAnalysis analysis = newAnalysis("Twister.vpx", "pinmame/roms/twst_405.zip");
    assertTrue(analysis.isPerTableLayout());
    assertNull(analysis.getTableFolderName());
  }

  @Test
  public void testSamplesAreKeptButNoRom() {
    UploaderAnalysis analysis = newAnalysis(
        "Twister/Twister.vpx",
        "Twister/pinmame/samples/twst_300.zip",
        "Twister/pinmame/roms/twst_405.zip");
    assertFalse(analysis.getExcludedFiles().contains("Twister/pinmame/samples/twst_300.zip"));
    assertEquals("twst_405", analysis.getRomFromArchive());
    assertEquals("Twister/pinmame/roms/twst_405.zip", analysis.getFileNameWithPathForAssetType(AssetType.ZIP, "twst_405"));

    UploaderAnalysis samplesOnly = newAnalysis("EM/EM.vpx", "EM/pinmame/samples/em.zip");
    assertNotNull(samplesOnly.validateAssetTypeInArchive(AssetType.ROM));
  }

  @Test
  public void testTableWithoutRomIsPerTableLayout() {
    assertTrue(newAnalysis("Fireball/Fireball.vpx", "Fireball/Fireball.info").isPerTableLayout());
    assertTrue(newAnalysis("Fireball/Fireball.vpx", "Fireball/user/Fireball.txt").isPerTableLayout());
    assertTrue(newAnalysis("Fireball/Fireball.vpx", "Fireball/scripts/helper.vbs").isPerTableLayout());
    assertFalse(newAnalysis("Fireball/Fireball.vpx", "Fireball/Fireball.info").hasPinmameFolder());
  }

  @Test
  public void testClassicBundlesAreNoPerTableLayout() {
    assertFalse(newAnalysis("Foo.vpx", "Foo.info", "VPinMAME/roms/foo.zip").isPerTableLayout());
    assertFalse(newAnalysis("Foo.vpx", "scripts/helper.vbs").isPerTableLayout());
    assertFalse(newAnalysis("Foo/Foo.vpx", "Foo/Foo.directb2s", "Foo/PUPVideos/foo/screens.pup").isPerTableLayout());
  }

  @Test
  public void testIniOfTheTable() {
    UploaderAnalysis userOnly = newAnalysis("Foo/Foo.vpx", "Foo/user/VPReg.ini");
    assertNotNull(userOnly.validateAssetTypeInArchive(AssetType.INI));
    assertNull(userOnly.getFileNameForAssetType(AssetType.INI));

    UploaderAnalysis both = newAnalysis("Foo/Foo.vpx", "Foo/user/VPReg.ini", "Foo/Foo.ini", "Foo/Foo.vbs", "Foo/Foo.nix");
    assertNull(both.validateAssetTypeInArchive(AssetType.INI));
    assertEquals("Foo.ini", both.getFileNameForAssetType(AssetType.INI));
    assertNull(both.validateAssetTypeInArchive(AssetType.VBS));
    assertNull(both.validateAssetTypeInArchive(AssetType.NIX));
    assertNotNull(both.validateAssetTypeInArchive(AssetType.SCV));
  }

  @Test
  public void testRequiredPlugins() {
    assertEquals(java.util.List.of("PinMAME", "B2S", "Serum", "AltSound"), newPerTableAnalysis().getRequiredVpxPlugins());
    assertTrue(newAnalysis("Foo/Foo.vpx").getRequiredVpxPlugins().isEmpty());
  }
}
