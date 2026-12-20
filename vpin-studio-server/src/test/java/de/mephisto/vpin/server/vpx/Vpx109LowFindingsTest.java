package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.emulators.EmulatorVersionTestAccess;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lookups of VPX 10.9 checked against the vpinball sources: Serum/VNI folders, window keys of a 10.8 table ini, the
 * script override and renamed executables.
 */
public class Vpx109LowFindingsTest {

  @TempDir
  File root;

  @Test
  void colorizationFolder_inTheSearchOrderOfVpx() throws IOException {
    File table = new File(root, "Twister");
    File serum = new File(table, "serum/twst_405");
    File namespace = new File(table, "serum/pinmame/twst_405");
    File legacy = new File(table, "pinmame/altcolor/twst_405");

    assertThat(FolderLookupService.findColorizationFolder(serum, namespace, legacy)).isEqualTo(serum);

    write(new File(legacy, "twst_405.cROMc"));
    assertThat(FolderLookupService.findColorizationFolder(serum, namespace, legacy)).isEqualTo(legacy);

    write(new File(serum, "twst_405.cROMc"));
    assertThat(FolderLookupService.findColorizationFolder(serum, namespace, legacy)).isEqualTo(serum);

    write(new File(namespace, "twst_405.cROMc"));
    assertThat(FolderLookupService.findColorizationFolder(serum, namespace, legacy)).isEqualTo(namespace);
  }

  @Test
  void legacyWindowKeys_areRemovedNewOnesKept() throws IOException {
    File ini = new File(root, "Twister.ini");
    Files.writeString(ini.toPath(), """
        [Player]
        PlayfieldDisplay = 1
        PlayfieldWndX = 1920
        PlayfieldWndY = 0
        PlayfieldFullScreen = 1
        [Backglass]
        BackglassDisplay = \\\\.\\DISPLAY2 [1920, 0]
        BackglassWndX = 10
        [TableOverride]
        BallTrail = 0
        """);

    List<String> removed = VpxTableIniWindows.removeLegacyDisplayKeys(ini);

    assertThat(removed).containsExactly("[Player] PlayfieldDisplay", "[Player] PlayfieldWndX", "[Player] PlayfieldWndY");
    String content = Files.readString(ini.toPath());
    assertThat(content).doesNotContain("PlayfieldDisplay", "PlayfieldWndX", "PlayfieldWndY");
    assertThat(content).contains("PlayfieldFullScreen = 1", "BackglassDisplay = \\\\.\\DISPLAY2 [1920, 0]", "BackglassWndX = 10", "BallTrail = 0");

    assertThat(VpxTableIniWindows.removeLegacyDisplayKeys(ini)).isEmpty();
    assertThat(VpxTableIniWindows.removeLegacyDisplayKeys(new File(root, "missing.ini"))).isEmpty();
  }

  @Test
  void scriptOverride_tableFolderUserScriptsThenFolderName() throws IOException {
    File folder = new File(root, "Twister (Sega 1996)");
    File table = write(new File(folder, "Twister.vpx"));
    assertThat(Game.findEffectiveVBSFile(table)).isEqualTo(new File(folder, "Twister.vbs").getAbsoluteFile());

    File folderVbs = write(new File(folder, "Twister (Sega 1996).vbs"));
    assertThat(Game.findEffectiveVBSFile(table)).isEqualTo(folderVbs.getAbsoluteFile());

    File scriptsVbs = write(new File(folder, "scripts/twister.vbs"));
    assertThat(Game.findEffectiveVBSFile(table)).isEqualTo(scriptsVbs.getAbsoluteFile());

    File userVbs = write(new File(folder, "user/Twister.vbs"));
    assertThat(Game.findEffectiveVBSFile(table)).isEqualTo(userVbs.getAbsoluteFile());

    File tableVbs = write(new File(folder, "Twister.vbs"));
    assertThat(Game.findEffectiveVBSFile(table)).isEqualTo(tableVbs.getAbsoluteFile());
  }

  @Test
  void renamedExecutables_64BitFirstNoDefaultsNoVp9() throws IOException {
    File vpx = new File(root, "vpx");
    write(new File(vpx, "VPinballX64.exe"));
    write(new File(vpx, "VPinballX_10.9.exe"));
    write(new File(vpx, "VPinballX64_10.9.exe"));
    write(new File(vpx, "VPinball995.exe"));

    assertThat(EmulatorVersionTestAccess.getRenamedVpxExes(vpx).stream().map(File::getName))
        .containsExactly("VPinballX64_10.9.exe", "VPinballX_10.9.exe");
    assertThat(EmulatorVersionTestAccess.getRenamedVpxExes(new File(root, "missing"))).isEmpty();
  }

  private static File write(File file) throws IOException {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), "x");
    return file;
  }
}
