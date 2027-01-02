package de.mephisto.vpin.server.achievements.scoreserver;

import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.server.vpx.VpxLaunchOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxIniTest {

  @Test
  public void addsMissingSection() {
    String ini = "[Player]\r\nBallSize = 50\r\n";
    String result = VpxIni.setPluginEnabled(ini, "ScoreServer", true);
    assertThat(result).isEqualTo("[Player]\r\nBallSize = 50\r\n\r\n[Plugin.ScoreServer]\r\nEnable = 1\r\n");
    assertThat(VpxIni.isPluginEnabled(result, "ScoreServer")).isTrue();
    assertThat(VpxIni.isPluginEnabled(result, "PinMAME")).isFalse();
  }

  @Test
  public void parsesBooleansLikeVpx() {
    assertThat(VpxIni.parseBool("1")).isTrue();
    assertThat(VpxIni.parseBool(" 2 ")).isTrue();
    assertThat(VpxIni.parseBool("0")).isFalse();
    assertThat(VpxIni.parseBool("TRUE")).isTrue();
    assertThat(VpxIni.parseBool("on")).isTrue();
    assertThat(VpxIni.parseBool("Enable")).isTrue();
    assertThat(VpxIni.parseBool("false")).isFalse();
    assertThat(VpxIni.parseBool("off")).isFalse();
    assertThat(VpxIni.parseBool("disable")).isFalse();
    assertThat(VpxIni.parseBool("")).isNull();
    assertThat(VpxIni.parseBool("yes")).isNull();
    assertThat(VpxIni.parseBool(null)).isNull();
    assertThat(VpxIni.isPluginEnabled("[Plugin.PUP]\nEnable = true\n", "PUP")).isTrue();
  }

  @Test
  public void changesExistingValueOnly() {
    String ini = "; comment\n[Plugin.PinMAME]\nEnable = 0\nPath = x\n[Player]\nEnable = 0\n";
    String result = VpxIni.setPluginEnabled(ini, "PinMAME", true);
    assertThat(result).isEqualTo("; comment\n[Plugin.PinMAME]\nEnable = 1\nPath = x\n[Player]\nEnable = 0\n");
    assertThat(VpxIni.setPluginEnabled(result, "PinMAME", true)).isSameAs(result);
    assertThat(VpxIni.setPluginEnabled(result, "pinmame", false)).isEqualTo(ini);
  }

  /** VPX uses the last value of a repeated key, also if the spelling differs */
  @Test
  public void repeatedKeysAndSections_allAreChanged() {
    String ini = "[Player]\nSound = 1\nsound = 0\n[Other]\nSound = 5\n[player]\nSound = 0\n";
    assertThat(VpxIni.setValues(ini, "Player", java.util.Map.of("Sound", "2"))).isEqualTo("[Player]\nSound = 2\nsound = 2\n[Other]\nSound = 5\n[player]\nSound = 2\n");

    String plugin = "[Plugin.PUP]\nEnable = 1\n[Player]\nA = 1\n[plugin.pup]\nEnable = 0\n";
    assertThat(VpxIni.isPluginEnabled(plugin, "PUP")).isFalse();
    assertThat(VpxIni.isPluginEnabled(VpxIni.setPluginEnabled(plugin, "PUP", true), "PUP")).isTrue();
  }

  @Test
  public void addsKeyToSectionWithoutEnable() {
    String ini = "[plugin.scoreserver]\nMachineId = cab\n";
    assertThat(VpxIni.setPluginEnabled(ini, "ScoreServer", true)).isEqualTo("[plugin.scoreserver]\nEnable = 1\nMachineId = cab\n");
    // disabling something that is not there changes nothing
    assertThat(VpxIni.setPluginEnabled(ini, "ScoreServer", false)).isSameAs(ini);
    assertThat(VpxIni.setPluginEnabled("[Player]\n", "ScoreServer", false)).isEqualTo("[Player]\n");
  }

  @Test
  public void writesFileWithBackupAndKeepsBom(@TempDir Path tmp) throws Exception {
    File ini = tmp.resolve("VPinballX.ini").toFile();
    byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    byte[] body = "[Player]\r\nName = Jürgen\r\n".getBytes(StandardCharsets.UTF_8);
    byte[] content = new byte[bom.length + body.length];
    System.arraycopy(bom, 0, content, 0, 3);
    System.arraycopy(body, 0, content, 3, body.length);
    Files.write(ini.toPath(), content);

    assertThat(VpxIni.setPluginEnabled(ini, "ScoreServer", true)).isTrue();
    assertThat(VpxIni.setPluginEnabled(ini, "ScoreServer", true)).isFalse();
    assertThat(VpxIni.isPluginEnabled(ini, "ScoreServer")).isTrue();

    byte[] written = Files.readAllBytes(ini.toPath());
    assertThat(written[0]).isEqualTo(bom[0]);
    assertThat(new String(written, 3, written.length - 3, StandardCharsets.UTF_8))
        .isEqualTo("[Player]\r\nName = Jürgen\r\n\r\n[Plugin.ScoreServer]\r\nEnable = 1\r\n");
    assertThat(Files.readAllBytes(tmp.resolve("VPinballX.ini.studio.bak"))).isEqualTo(content);
  }

  @Test
  public void findsVersionFolderFirst(@TempDir Path tmp) throws Exception {
    File appData = tmp.resolve("appdata").toFile();
    File vpx = tmp.resolve("vpx").toFile();
    File base = new File(appData, "VPinballX");
    File v108 = new File(base, "10.8/VPinballX.ini");
    File legacy = new File(base, "VPinballX.ini");
    File alongExe = new File(vpx, "VPinballX.ini");
    for (File f : new File[]{v108, legacy, alongExe}) {
      f.getParentFile().mkdirs();
      Files.writeString(f.toPath(), "");
    }
    assertThat(VpxIni.find(appData, vpx, "10.8.1.5436")).isEqualTo(v108);
    assertThat(VpxIni.find(appData, vpx, null)).isEqualTo(v108);
    assertThat(VpxIni.find(appData, vpx, "10.9.0")).isEqualTo(alongExe);
    assertThat(VpxIni.find(appData, null, "10.9.0")).isEqualTo(legacy);
  }

  @Test
  public void findsIniOfLaunchOptions(@TempDir Path tmp) throws Exception {
    File appData = tmp.resolve("appdata").toFile();
    File vpx = tmp.resolve("vpx").toFile();
    File pref = tmp.resolve("Settings/10.9").toFile();
    File v109 = new File(appData, "VPinballX/10.9/VPinballX.ini");
    File alongExe = new File(vpx, "VPinballX.ini");
    File inPref = new File(pref, "VPinballX.ini");
    File custom = tmp.resolve("custom.ini").toFile();
    for (File f : new File[]{v109, alongExe}) {
      f.getParentFile().mkdirs();
      Files.writeString(f.toPath(), "");
    }

    // -PrefPath replaces the AppData folder, the ini next to the exe is VPX's fallback
    assertThat(VpxIni.find(appData, vpx, "10.9.0", new VpxLaunchOptions(pref, null))).isEqualTo(alongExe);
    inPref.getParentFile().mkdirs();
    Files.writeString(inPref.toPath(), "");
    assertThat(VpxIni.find(appData, vpx, "10.9.0", new VpxLaunchOptions(pref, null))).isEqualTo(inPref);

    // -Ini names the file, a missing one is not replaced by another ini
    assertThat(VpxIni.find(appData, vpx, "10.9.0", new VpxLaunchOptions(pref, custom))).isNull();
    Files.writeString(custom.toPath(), "");
    assertThat(VpxIni.find(appData, vpx, "10.9.0", new VpxLaunchOptions(pref, custom))).isEqualTo(custom);

    assertThat(VpxIni.find(appData, vpx, "10.9.0", VpxLaunchOptions.NONE)).isEqualTo(v109);

    // the source of the found ini
    assertThat(VpxIni.locate(appData, vpx, "10.9.0", new VpxLaunchOptions(pref, custom)).source()).isEqualTo(VpxSettingsCheck.IniSource.INI_OPTION);
    assertThat(VpxIni.locate(appData, vpx, "10.9.0", new VpxLaunchOptions(pref, null)).source()).isEqualTo(VpxSettingsCheck.IniSource.PREF_PATH);
    assertThat(VpxIni.locate(appData, vpx, "10.9.0", VpxLaunchOptions.NONE).source()).isEqualTo(VpxSettingsCheck.IniSource.APPDATA_VERSION);
    assertThat(VpxIni.locate(appData, vpx, "10.10.0", VpxLaunchOptions.NONE).source()).isEqualTo(VpxSettingsCheck.IniSource.EXE_FOLDER);
    assertThat(inPref.delete()).isTrue();
    assertThat(VpxIni.locate(appData, vpx, "10.9.0", new VpxLaunchOptions(pref, null)).source()).isEqualTo(VpxSettingsCheck.IniSource.EXE_FOLDER);

    // where VPX creates a missing ini
    assertThat(VpxIni.expected(appData, "10.9.0", new VpxLaunchOptions(pref, null)))
        .isEqualTo(new VpxIni.Location(inPref, VpxSettingsCheck.IniSource.PREF_PATH));
    assertThat(VpxIni.expected(appData, "10.10.1", VpxLaunchOptions.NONE))
        .isEqualTo(new VpxIni.Location(new File(appData, "VPinballX/10.10/VPinballX.ini"), VpxSettingsCheck.IniSource.APPDATA_VERSION));
    assertThat(VpxIni.expected(appData, "10.8.0", VpxLaunchOptions.NONE).source()).isEqualTo(VpxSettingsCheck.IniSource.APPDATA_LEGACY);
    assertThat(VpxIni.expected(appData, null, VpxLaunchOptions.NONE)).isNull();

    // all existing inis, whether VPX reads them or not
    assertThat(VpxIni.existingInis(appData, vpx, new VpxLaunchOptions(pref, custom)))
        .containsExactly(custom.getAbsoluteFile(), v109.getAbsoluteFile(), alongExe.getAbsoluteFile());
  }

  @Test
  public void readsValuesCaseInsensitive() {
    String ini = "; comment\r\n[Plugin.PinMAME]\r\nEnable = 1\r\nPinMAMEPath = \"C:\\vPinball\\VPinMAME\"\r\nCheat =\r\n[Frontend]\r\nTableFolders=C:\\Tables;D:\\Tables\r\n";
    var values = VpxIni.readValues(ini);
    assertThat(values.get("plugin.pinmame")).containsEntry("enable", "1").containsEntry("pinmamepath", "C:\\vPinball\\VPinMAME").doesNotContainKey("cheat");
    assertThat(values.get("frontend")).containsEntry("tablefolders", "C:\\Tables;D:\\Tables");
  }

  @Test
  public void comparesVersions() {
    assertThat(VpxIni.compareVersion("10.8.1.3788", "10.8.1")).isPositive();
    assertThat(VpxIni.compareVersion("10.8.0.2000", "10.8.1")).isNegative();
    assertThat(VpxIni.compareVersion("10.10.0", "10.8.1")).isPositive();
    assertThat(VpxIni.sameRevision("10.8.1.5436", "10.8.1")).isTrue();
    assertThat(VpxIni.sameRevision("10.8.2.1", "10.8.1")).isFalse();
    assertThat(VpxIni.sameRevision(null, "10.8.1")).isFalse();
  }

  @Test
  public void checksPluginBuildCompatibility() {
    // 10.8.1 beta build 3788 crashes with plugins built against build 5436
    assertThat(VpxIni.isPluginCompatible("10.8.1.3788", "10.8.1.5436")).isFalse();
    assertThat(VpxIni.isPluginCompatible("10.8.1.5436", "10.8.1.5436")).isTrue();
    assertThat(VpxIni.isPluginCompatible("10.8.1.5500", "10.8.1.5436")).isTrue();
    assertThat(VpxIni.isPluginCompatible("10.8.2.5500", "10.8.1.5436")).isFalse();
    // unknown plugin build: only an installation without build number is accepted
    assertThat(VpxIni.isPluginCompatible("10.8.1.3788", "10.8.1")).isFalse();
    assertThat(VpxIni.isPluginCompatible("10.8.1", "10.8.1")).isTrue();
    assertThat(VpxIni.isPluginCompatible("10.8.1", "10.8.1.5436")).isFalse();
    assertThat(VpxIni.isPluginCompatible(null, "10.8.1.5436")).isFalse();
  }

  @Test
  void setValues_replacesKeepingSpellingAndAddsMissingKeysAtTheEndOfTheSection() {
    String ini = "[Player]\r\nX = 1\r\n\r\n[backglass]\r\nBackglassOutput = 1\r\npriority.b2s=5\r\n\r\n[Topper]\r\nTopperOutput = 0\r\n";
    java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
    values.put("Priority.PUP", "30");
    values.put("Priority.B2S", "20");

    String result = VpxIni.setValues(ini, "Backglass", values);

    assertThat(result).isEqualTo("[Player]\r\nX = 1\r\n\r\n[backglass]\r\nBackglassOutput = 1\r\npriority.b2s=20\r\nPriority.PUP = 30\r\n\r\n[Topper]\r\nTopperOutput = 0\r\n");
    assertThat(VpxIni.setValues(result, "Backglass", values)).isSameAs(result);
  }

  @Test
  void removeValues_onlyRemovesTheKeysOfTheSection() {
    String text = "[Player]\r\nRails = 1\r\n\r\n[TableOption]\r\n; Rails = 3\r\nrails=2\r\nGlass = 1\r\n";
    assertThat(VpxIni.removeValues(text, "tableoption", java.util.List.of("Rails"))).isEqualTo(text.replace("rails=2\r\n", ""));
    assertThat(VpxIni.removeValues(text, "TableOption", java.util.List.of("Other"))).isEqualTo(text);
  }

  @Test
  void setValues_addsMissingSection() {
    String result = VpxIni.setValues("[Player]\nX = 1\n", "Topper", java.util.Map.of("Priority.PUP", "20"));

    assertThat(result).isEqualTo("[Player]\nX = 1\n\n[Topper]\nPriority.PUP = 20\n");
  }

  /** VPX 10.9 stores picked folders as UTF-8 and keeps the ANSI values of older builds */
  @Test
  void mixedEncodings_areDecodedByLineAndUnchangedLinesKeepTheirBytes(@TempDir Path tempDir) throws Exception {
    java.nio.charset.Charset ansi = java.nio.charset.Charset.forName("windows-1252");
    byte[] ansiLine = "PinMAMEPath = C:\\Flipper\\T\u00f6ne\r\n".getBytes(ansi);
    byte[] utf8Line = "PUPFolder = C:\\Flipper\\T\u00f6ne\r\n".getBytes(StandardCharsets.UTF_8);
    File ini = tempDir.resolve("VPinballX.ini").toFile();
    Files.write(ini.toPath(), concat("[Plugin.PinMAME]\r\n".getBytes(), ansiLine, "[Plugin.PUP]\r\n".getBytes(), utf8Line));

    assertThat(VpxIni.readValues(ini).get("plugin.pinmame")).containsEntry("pinmamepath", "C:\\Flipper\\T\u00f6ne");
    assertThat(VpxIni.readValues(ini).get("plugin.pup")).containsEntry("pupfolder", "C:\\Flipper\\T\u00f6ne");

    assertThat(VpxIni.setValues(ini, "Plugin.PUP", java.util.Map.of("Other", "\u00fc"))).isTrue();
    assertThat(Files.readAllBytes(ini.toPath())).isEqualTo(concat("[Plugin.PinMAME]\r\n".getBytes(), ansiLine,
        "[Plugin.PUP]\r\n".getBytes(), utf8Line, "Other = \u00fc\r\n".getBytes(StandardCharsets.UTF_8)));
  }

  @Test
  void ansiFile_staysAnsi(@TempDir Path tempDir) throws Exception {
    java.nio.charset.Charset ansi = java.nio.charset.Charset.forName("windows-1252");
    File ini = tempDir.resolve("PinballX.ini").toFile();
    Files.write(ini.toPath(), "[A]\nPath=T\u00f6ne\nX=1".getBytes(ansi));

    VpxIni.setValues(ini, "A", java.util.Map.of("X", "\u00fc"));
    assertThat(Files.readAllBytes(ini.toPath())).isEqualTo("[A]\nPath=T\u00f6ne\nX=\u00fc".getBytes(ansi));
  }

  private static byte[] concat(byte[]... parts) {
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    for (byte[] part : parts) {
      out.writeBytes(part);
    }
    return out.toByteArray();
  }
}
