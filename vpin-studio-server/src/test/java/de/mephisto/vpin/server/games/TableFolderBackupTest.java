package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.server.backups.adapters.vpa.VpaService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The other files of a table folder in the VPX 10.8.1/10.9 layout in a backup ({@code table-folder.tfz}), the effective
 * table ini and the alias.txt of the PinMAME plugin folder.
 */
public class TableFolderBackupTest {

  @TempDir
  File root;

  @Test
  void tableFolderFiles_followTheBackupSettings() {
    BackupSettings settings = new BackupSettings();
    assertThat(VpaService.isTableFolderFileEnabled("Rules.pdf", settings)).isTrue();
    assertThat(VpaService.isTableFolderFileEnabled("Twister (Sega 1996).ini", settings)).isTrue();
    assertThat(VpaService.isTableFolderFileEnabled("Twister v1.0.vpx", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Twister (1).directb2s", settings)).isTrue();
    assertThat(VpaService.isTableFolderFileEnabled("Twister.directb2s.backup", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("cache/Twister/used_textures.xml", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("medias/(Wheel) Twister.png", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("scripts/helper.vbs", settings)).isTrue();
    assertThat(VpaService.isTableFolderFileEnabled("pinmame/alias.txt", settings)).isTrue();
    assertThat(VpaService.isTableFolderFileEnabled("../outside.txt", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("crash.txt", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Crash.dmp", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("scripts/crash.dmp", settings)).isFalse();

    settings.setRom(false);
    settings.setHighscore(false);
    settings.setNvRam(false);
    settings.setRegistryData(false);
    settings.setPupPack(false);
    assertThat(VpaService.isTableFolderFileEnabled("pinmame/roms/twst_404.zip", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("pinmame/samples/twst_405.zip", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("pinmame/nvram/twst_405.nv", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("pinmame/cfg/twst_405.cfg", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("user/VPReg.ini", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("pupvideos/twister/screens.pup", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("serum/twst_405/twst_405.cROMc", settings)).isTrue();
  }

  @Test
  void collectTableFolderFiles_leavesOutWhatIsAlreadyInTheBackup() throws IOException {
    File folder = new File(root, "Twister");
    write(new File(folder, "Twister.vpx"), "vpx");
    File rom = write(new File(folder, "pinmame/roms/twst_405.zip"), "rom");
    write(new File(folder, "pinmame/roms/twst_404.zip"), "parent");
    File altSound = new File(folder, "altsound/twst_405");
    write(new File(altSound, "altsound.csv"), "csv");
    write(new File(folder, "Rules.pdf"), "pdf");
    write(new File(folder, "cache/Twister/x.bin"), "cache");

    List<Path> files = VpaService.collectTableFolderFiles(folder.toPath(), new BackupSettings(),
        Set.of(rom.toPath().toAbsolutePath().normalize(), altSound.toPath().toAbsolutePath().normalize()));

    assertThat(files.stream().map(f -> VpaService.toEntryName(folder.toPath(), f)))
        .containsExactlyInAnyOrder("pinmame/roms/twst_404.zip", "Rules.pdf");
  }

  @Test
  void extractTableFolderFiles_keepsRestoredFilesRenamesFolderFilesAndMergesAliases() throws IOException {
    File archive = new File(root, "table-folder.tfz");
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      entry(out, "Twister (Sega 1996).ini", "[Player]\n");
      entry(out, "pinmame/roms/twst_404.zip", "parent");
      entry(out, "pinmame/roms/twst_405.zip", "old rom");
      entry(out, "pinmame/alias.txt", "twst_alt,twst_404\r\ntwister,twst_405\r\n");
      entry(out, "../evil.txt", "evil");
    }
    File table = new File(root, "Tables/Twister");
    write(new File(table, "pinmame/roms/twst_405.zip"), "restored rom");
    write(new File(table, "pinmame/alias.txt"), "twister,twst_405\r\n");

    int count = UniversalUploadService.extractTableFolderFiles(archive, table, "Twister (Sega 1996)", new BackupSettings());

    assertThat(count).isEqualTo(2);
    assertThat(new File(table, "Twister.ini")).hasContent("[Player]");
    assertThat(new File(table, "pinmame/roms/twst_404.zip")).hasContent("parent");
    assertThat(new File(table, "pinmame/roms/twst_405.zip")).hasContent("restored rom");
    assertThat(VPinMameRomAliasService.getTableAliasMapping(table)).containsExactlyInAnyOrderEntriesOf(
        Map.of("twister", "twst_405", "twst_alt", "twst_404"));
    assertThat(new File(root, "Tables/evil.txt")).doesNotExist();
  }

  @Test
  void pluginAliasFile_lineIsAppendedAndCommentsAreKept() throws IOException {
    File aliasFile = write(new File(root, "VPinMAME/alias.txt"), "# my aliases\r\nafm,afm_113b");

    assertThat(VPinMameRomAliasService.appendAliasLine(aliasFile, "twst_405", "twister")).isTrue();
    assertThat(VPinMameRomAliasService.appendAliasLine(aliasFile, "twst_404", "twister")).isFalse();

    assertThat(Files.readString(aliasFile.toPath())).isEqualTo("# my aliases\r\nafm,afm_113b\r\ntwister,twst_405\r\n");
  }

  @Test
  void effectiveIni_tableIniThenFolderIni() throws IOException {
    File folder = new File(root, "Twister (Sega 1996)");
    File table = write(new File(folder, "Twister v1.1.vpx"), "vpx");
    assertThat(Game.findEffectiveIniFile(table)).isEqualTo(new File(folder, "Twister v1.1.ini").getAbsoluteFile());

    File folderIni = write(new File(folder, "twister (sega 1996).ini"), "[Player]");
    assertThat(Game.findEffectiveIniFile(table)).isEqualTo(folderIni.getAbsoluteFile());

    File tableIni = write(new File(folder, "Twister v1.1.ini"), "[Player]");
    assertThat(Game.findEffectiveIniFile(table)).isEqualTo(tableIni.getAbsoluteFile());
  }

  @Test
  void effectiveIni_profileInTheOrderOfVpx() throws IOException {
    File folder = new File(root, "Twister (Sega 1996)");
    File table = write(new File(folder, "Twister.vpx"), "vpx");
    // nothing yet: VPX creates the profile ini
    assertThat(Game.findEffectiveIniFile(table, "VR")).isEqualTo(new File(folder, "TwisterVR.ini").getAbsoluteFile());

    File folderIni = write(new File(folder, "Twister (Sega 1996).ini"), "folder");
    assertThat(Game.findEffectiveIniFile(table, "VR")).isEqualTo(folderIni.getAbsoluteFile());
    File folderProfileIni = write(new File(folder, "Twister (Sega 1996)VR.ini"), "folder vr");
    assertThat(Game.findEffectiveIniFile(table, "VR")).isEqualTo(folderProfileIni.getAbsoluteFile());
    File tableIni = write(new File(folder, "Twister.ini"), "table");
    assertThat(Game.findEffectiveIniFile(table, "VR")).isEqualTo(tableIni.getAbsoluteFile());
    File tableProfileIni = write(new File(folder, "TwisterVR.ini"), "table vr");
    assertThat(Game.findEffectiveIniFile(table, "VR")).isEqualTo(tableProfileIni.getAbsoluteFile());
    // without a profile
    assertThat(Game.findEffectiveIniFile(table, null)).isEqualTo(tableIni.getAbsoluteFile());
    assertThat(Game.findEffectiveIniFile(table, "")).isEqualTo(tableIni.getAbsoluteFile());
  }

  @Test
  void profileIni_copiedOnMoveAndRenamedOnRestore() throws IOException {
    File source = write(new File(root, "Tables/Twister.vpx"), "vpx");
    write(new File(root, "Tables/TwisterVR.ini"), "vr profile");
    File target = new File(root, "VPX 10.9/Tables/Twister (Sega 1996)");

    assertThat(GameMoveCopyService.copyProfileIni(source, "VR", target, "Twister v2.vpx")).isTrue();
    assertThat(new File(target, "Twister v2VR.ini")).hasContent("vr profile");
    assertThat(GameMoveCopyService.copyProfileIni(source, "VR", target, "Twister v2.vpx")).isFalse();
    assertThat(GameMoveCopyService.copyProfileIni(source, null, target, "Twister v2.vpx")).isFalse();

    assertThat(UniversalUploadService.renameProfileIni("TwisterVR.ini", "Twister", "Twister v2", null, "Twister (Sega 1996)"))
        .isEqualTo("Twister v2VR.ini");
    assertThat(UniversalUploadService.renameProfileIni("Old FolderVR.ini", "Twister", "Twister v2", "Old Folder", "Twister (Sega 1996)"))
        .isEqualTo("Twister (Sega 1996)VR.ini");
    // the folder name starts with the table name: the folder profile ini stays a folder profile ini
    assertThat(UniversalUploadService.renameProfileIni("Twister (Sega 1996)VR.ini", "Twister", "Twister", "Twister (Sega 1996)", "Twister"))
        .isEqualTo("TwisterVR.ini");
  }

  @Test
  void copyFolderCompanionFiles_theFilesOfTheSharedFolderTheTableUses() throws IOException {
    File source = new File(root, "Williams");
    write(new File(source, "Williams.ini"), "folder ini");
    write(new File(source, "WilliamsVR.ini"), "folder vr ini");
    write(new File(source, "user/MyTable.vbs"), "override");
    File table = write(new File(source, "MyTable.vpx"), "vpx");
    File target = new File(root, "MyTable");
    target.mkdirs();

    assertThat(GameMoveCopyService.copyFolderCompanionFiles(table, "VR", target, "MyTable.vpx")).isEqualTo(3);
    assertThat(new File(target, "MyTable.ini")).hasContent("folder ini");
    assertThat(new File(target, "MyTableVR.ini")).hasContent("folder vr ini");
    assertThat(new File(target, "MyTable.vbs")).hasContent("override");
    // the shared files stay
    assertThat(new File(source, "Williams.ini")).exists();

    // a table with own files: nothing to do
    File other = write(new File(source, "Other.vpx"), "vpx");
    write(new File(source, "Other.ini"), "own");
    write(new File(source, "Other.vbs"), "own");
    File otherTarget = new File(root, "Other");
    otherTarget.mkdirs();
    assertThat(GameMoveCopyService.copyFolderCompanionFiles(other, null, otherTarget, "Other.vpx")).isZero();
  }

  private static void entry(ZipOutputStream out, String name, String content) throws IOException {
    out.putNextEntry(new ZipEntry(name));
    out.write(content.getBytes(StandardCharsets.UTF_8));
    out.closeEntry();
  }

  private static File write(File file, String content) throws IOException {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  @Test
  void rootFilesFollowTheirAssetSetting() {
    BackupSettings settings = new BackupSettings();
    settings.setIni(false);
    settings.setVbs(false);
    settings.setDirectb2s(false);
    settings.setPov(false);
    settings.setRes(false);
    assertThat(VpaService.isTableFolderFileEnabled("Twister.ini", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Twister.vr.ini", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Twister.vbs", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Twister (1).directb2s", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Twister.pov", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Twister.res", settings)).isFalse();
    assertThat(VpaService.isTableFolderFileEnabled("Rules.pdf", settings)).isTrue();
    // only the root files, a helper script of the scripts folder belongs to the table
    assertThat(VpaService.isTableFolderFileEnabled("scripts/helper.vbs", settings)).isTrue();
  }

  @Test
  void updateTableIni_neverWritesTheFolderIni() throws IOException {
    File folder = new File(root, "Tables");
    File folderIni = write(new File(folder, "Tables.ini"), "[Player]\nBallTrail = 1\n");
    File table = write(new File(folder, "Twister.vpx"), "vpx");

    // nothing changed: no table ini is left behind
    assertThat(Game.updateTableIni(table, null, ini -> false)).isFalse();
    assertThat(new File(folder, "Twister.ini")).doesNotExist();

    // changed: the table gets a copy of the folder ini, the folder ini stays as it is
    assertThat(Game.updateTableIni(table, null, ini -> {
      Files.writeString(ini.toPath(), Files.readString(ini.toPath()) + "[Plugin.PinMAME]\nCheat = 1\n");
      return true;
    })).isTrue();
    assertThat(Files.readString(new File(folder, "Twister.ini").toPath())).contains("BallTrail = 1").contains("Cheat = 1");
    assertThat(Files.readString(folderIni.toPath())).doesNotContain("Cheat");
  }

  @Test
  void isFolderIni() {
    File table = new File(root, "Foo/Foo v1.vpx");
    assertThat(Game.isFolderIni(new File(root, "Foo/Foo.ini"), table, null)).isTrue();
    assertThat(Game.isFolderIni(new File(root, "Foo/Foo v1.ini"), table, null)).isFalse();
    assertThat(Game.isFolderIni(new File(root, "Foo/Foo v1VR.ini"), table, "VR")).isFalse();
    assertThat(Game.isFolderIni(new File(root, "Foo/FooVR.ini"), table, "VR")).isTrue();
  }

  @Test
  void extractTableFolderFiles_replacedTableGetsTheFilesOfTheBackup() throws IOException {
    File archive = tableFolderArchive();
    File table = new File(root, "Tables/Twister");
    write(new File(table, "scripts/helper.vbs"), "current");
    write(new File(table, "Twister.ini"), "restored table ini");
    File info = write(new File(table, "Twister.info"), "current info");

    UniversalUploadService.extractTableFolderFiles(archive, table, "Old", new BackupSettings(), "Twister", "Twister", true, info);

    assertThat(new File(table, "scripts/helper.vbs")).hasContent("backup");
    // restored before, the folder ini of the backup must not replace it
    assertThat(new File(table, "Twister.ini")).hasContent("restored table ini");
    assertThat(info).hasContent("current info");
  }

  @Test
  void extractTableFolderFiles_newTableGetsTheInfoFileOfTheBackup() throws IOException {
    File archive = tableFolderArchive();
    File table = new File(root, "Tables/New");
    File info = write(new File(table, "New.info"), "generated");

    UniversalUploadService.extractTableFolderFiles(archive, table, "Old", new BackupSettings(), "Twister", "Twister", false, info);

    assertThat(info).hasContent("backup info");
    assertThat(new File(table, "Twister.info")).doesNotExist();
    assertThat(new File(table, "New.ini")).hasContent("folder ini");
  }

  private File tableFolderArchive() throws IOException {
    File archive = new File(root, "table-folder.tfz");
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      entry(out, "scripts/helper.vbs", "backup");
      entry(out, "Old.ini", "folder ini");
      entry(out, "Twister.info", "backup info");
    }
    return archive;
  }

  @Test
  void hasPinMameCheat() throws IOException {
    assertThat(GameMoveCopyService.hasPinMameCheat(new File(root, "missing.ini"))).isFalse();
    assertThat(GameMoveCopyService.hasPinMameCheat(write(new File(root, "a.ini"), "[Player]\nCheat = 1\n[Plugin.PinMAME]\nCheat =\n"))).isFalse();
    assertThat(GameMoveCopyService.hasPinMameCheat(write(new File(root, "b.ini"), "[plugin.pinmame]\ncheat = 0\n"))).isTrue();
  }

  @Test
  void restoredMediaKeepsIndexAndScreenSuffix() {
    assertThat(GameMediaService.getRestoredMediaName("Screens/Wheel/Twister.png", "Twister", "Twister (1)")).isEqualTo("Twister (1)");
    assertThat(GameMediaService.getRestoredMediaName("Screens/Menu/Twister02.mp4", "Twister", "New")).isEqualTo("New02");
    assertThat(GameMediaService.getRestoredMediaName("Screens/Menu/Twister01(SCREEN3).png", "Twister", "New")).isEqualTo("New01(SCREEN3)");
    assertThat(GameMediaService.getRestoredMediaName("Screens/Menu/Other.png", "Twister", "New")).isNull();
    assertThat(GameMediaService.getRestoredMediaName("Screens/Menu/Twister.png", null, "New")).isNull();
  }

  @Test
  void zippedHighscoreIsWrittenIntoAMissingFolder() throws IOException {
    File backup = new File(root, "scores.hsbckp");
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(backup))) {
      entry(out, "EMTable.txt", "1000");
    }
    File target = new File(root, "Table/user/EMTable.txt");

    assertThat(de.mephisto.vpin.restclient.util.ZipUtil.writeZippedFile(backup, "missing.txt", target)).isFalse();
    assertThat(de.mephisto.vpin.restclient.util.ZipUtil.writeZippedFile(backup, "EMTable.txt", target)).isTrue();
    assertThat(target).hasContent("1000");
  }
}
