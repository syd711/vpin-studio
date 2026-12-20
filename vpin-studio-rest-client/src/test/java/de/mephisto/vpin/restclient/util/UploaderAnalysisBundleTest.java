package de.mephisto.vpin.restclient.util;

import de.mephisto.vpin.restclient.assets.AssetType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Upload of an archive of a VPX 10.9 table folder: only the files next to the table file are its ini, script, ...
 */
public class UploaderAnalysisBundleTest {

  @TempDir
  File root;

  private UploaderAnalysis analyze(String... names) throws Exception {
    File zip = new File(root, "bundle.zip");
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
      for (String name : names) {
        out.putNextEntry(new ZipEntry(name));
        out.write("x".getBytes());
        out.closeEntry();
      }
    }
    UploaderAnalysis analysis = new UploaderAnalysis(true, zip);
    analysis.analyze();
    return analysis;
  }

  @Test
  void tableFilesAreTheOnesNextToTheTable() throws Exception {
    UploaderAnalysis analysis = analyze("Twister (Sega 1996)/Twister.vpx", "Twister (Sega 1996)/Twister (Sega 1996).ini",
        "Twister (Sega 1996)/Twister.vr.ini", "Twister (Sega 1996)/user/VPReg.ini", "Twister (Sega 1996)/altsound/twst_405/altsound.ini",
        "Twister (Sega 1996)/scripts/helper.vbs", "Twister (Sega 1996)/pinmame/roms/twst_404.zip", "Twister (Sega 1996)/pinmame/roms/twst_405.zip",
        "Twister (Sega 1996)/Rules.pdf");

    // the folder ini, as there is none named after the table file
    assertEquals(List.of("Twister (Sega 1996).ini", "Twister.vr.ini"), analysis.getFileNamesForAssetType(AssetType.INI));
    // a helper script is never the script override of the table
    assertTrue(analysis.getFileNamesForAssetType(AssetType.VBS).isEmpty());
    assertEquals("twst_405.zip", analysis.getFileNameForAssetType(AssetType.ZIP, "twst_405"));
    assertEquals("Twister (Sega 1996)/", analysis.getTableFolderPath());
    assertEquals(9, analysis.getTableFolderFiles().size());
  }

  @Test
  void tableIniWinsOverFolderIniAndProfileIni() throws Exception {
    UploaderAnalysis analysis = analyze("Twister/Twister v1.1.vpx", "Twister/Twister.ini", "Twister/Twister v1.1VR.ini",
        "Twister/Twister v1.1.ini", "Twister/Twister v1.1.vbs", "Twister/Twister.vbs");

    assertEquals(List.of("Twister v1.1.ini"), analysis.getFileNamesForAssetType(AssetType.INI));
    assertEquals(List.of("Twister v1.1.vbs"), analysis.getFileNamesForAssetType(AssetType.VBS));
  }

  @Test
  void otherIniNameIsStillTaken() throws Exception {
    UploaderAnalysis analysis = analyze("Twister v1.1.vpx", "Twister.ini");

    assertEquals(List.of("Twister.ini"), analysis.getFileNamesForAssetType(AssetType.INI));
    assertEquals("", analysis.getTableFolderPath());
  }

  @Test
  void companionFilesInOtherFoldersAreStillFound() throws Exception {
    UploaderAnalysis analysis = analyze("Tables/Foo.vpx", "Backglasses/Foo.directb2s", "POV/Foo.pov", "scripts/helper.ini");

    assertEquals(List.of("Foo.directb2s"), analysis.getFileNamesForAssetType(AssetType.DIRECTB2S));
    assertEquals(List.of("Foo.pov"), analysis.getFileNamesForAssetType(AssetType.POV));
    // ini and script only next to the table file
    assertTrue(analysis.getFileNamesForAssetType(AssetType.INI).isEmpty());
  }
}
