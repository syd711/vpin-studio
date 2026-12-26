package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

public class VpxSettingsServiceTest {

  @TempDir
  Path tempDir;

  private boolean vpxRunning = false;

  private final VpxSettingsService service = new VpxSettingsService() {
    @Override
    File appData() {
      return tempDir.resolve("appdata").toFile();
    }

    @Override
    public boolean isVpxRunning() {
      return vpxRunning;
    }
  };

  private GameEmulator emulator(String script) {
    GameEmulator emulator = mock(GameEmulator.class);
    GameEmulatorScript launchScript = new GameEmulatorScript();
    launchScript.setScript(script);
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getId()).thenReturn(1);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7267");
    lenient().when(emulator.getInstallationFolder()).thenReturn(tempDir.resolve("vPinball").toFile());
    lenient().when(emulator.getLaunchScript()).thenReturn(launchScript);
    return emulator;
  }

  @Test
  void appOnlyFileLayout_onlyWithAnIniNextToTheExeAndNoneInThePreferenceFolder() throws Exception {
    GameEmulator emulator = emulator("START VPinballX64.exe -play \"[GAMEFULLNAME]\"");
    File installFolder = tempDir.resolve("vPinball").toFile();
    installFolder.mkdirs();
    assertThat(service.isAppOnlyFileLayout(emulator)).isFalse();

    Files.writeString(new File(installFolder, "VPinballX.ini").toPath(), "[Player]\n");
    assertThat(service.isAppOnlyFileLayout(emulator)).isTrue();

    File prefIni = tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini").toFile();
    prefIni.getParentFile().mkdirs();
    Files.writeString(prefIni.toPath(), "[Player]\n");
    assertThat(service.isAppOnlyFileLayout(emulator)).isFalse();

    // -PrefPath without an ini there
    File pref = tempDir.resolve("vPinball/Settings").toFile();
    GameEmulator prefPathEmulator = emulator("START VPinballX64.exe -PrefPath \"" + pref.getAbsolutePath() + "\" -play \"[GAMEFULLNAME]\"");
    assertThat(service.isAppOnlyFileLayout(prefPathEmulator)).isTrue();
  }

  @Test
  void iniCreated_notTheOneOfAnOlderVersion() throws Exception {
    GameEmulator emulator = emulator("START VPinballX64.exe -play \"[GAMEFULLNAME]\"");
    assertThat(service.isIniCreated(emulator)).isFalse();

    // copied into the 10.9 folder on the first start
    File appData = tempDir.resolve("appdata/VPinballX").toFile();
    appData.mkdirs();
    Files.writeString(new File(appData, "VPinballX.ini").toPath(), "[Player]\n");
    assertThat(service.isIniCreated(emulator)).isFalse();
    File installFolder = tempDir.resolve("vPinball").toFile();
    installFolder.mkdirs();
    Files.writeString(new File(installFolder, "VPinballX.ini").toPath(), "[Player]\n");
    assertThat(service.isIniCreated(emulator)).isFalse();

    // the preference folder without an ini: VPX uses the one next to the executable
    File prefFolder = new File(appData, "10.9");
    prefFolder.mkdirs();
    assertThat(service.isIniCreated(emulator)).isTrue();

    Files.writeString(new File(prefFolder, "VPinballX.ini").toPath(), "[Player]\n");
    assertThat(service.isIniCreated(emulator)).isTrue();
  }

  @Test
  void enablePlugins_onlyTheDisabledTablePlugins() throws Exception {
    GameEmulator emulator = emulator("START VPinballX64.exe -play \"[GAMEFULLNAME]\"");
    File ini = tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini").toFile();
    // enabled by default in VPX 10.9, so the ini is not needed
    service.enablePlugins(emulator, java.util.List.of("PUP"));
    assertThat(ini).doesNotExist();

    ini.getParentFile().mkdirs();
    Files.writeString(ini.toPath(), "[Plugin.PUP]\nEnable = 0\n\n[Plugin.Serum]\nEnable = 0\n\n[Plugin.DOF]\nEnable = 0\n");

    // VPX would overwrite the ini when it exits
    vpxRunning = true;
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.enablePlugins(emulator, java.util.List.of("PUP")))
        .isInstanceOf(IllegalStateException.class);
    service.enablePlugins(emulator, java.util.List.of("B2S"));

    vpxRunning = false;
    service.enablePlugins(emulator, java.util.List.of("PUP", "B2S", "DOF"));
    assertThat(Files.readString(ini.toPath())).isEqualTo("[Plugin.PUP]\nEnable = 1\n\n[Plugin.Serum]\nEnable = 0\n\n[Plugin.DOF]\nEnable = 0\n");
  }

  @Test
  void profileName_ofTheGlobalSection() throws Exception {
    GameEmulator emulator = emulator("START VPinballX64.exe -play \"[GAMEFULLNAME]\"");
    org.mockito.Mockito.lenient().when(emulator.getName()).thenReturn("VPX");
    assertThat(service.getProfileName(emulator)).isNull();

    File ini = tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini").toFile();
    ini.getParentFile().mkdirs();
    Files.writeString(ini.toPath(), "[Global]\nProfileName = VR\n");
    assertThat(service.getProfileName(emulator)).isEqualTo("VR");

    // read again once the ini changes
    Files.writeString(ini.toPath(), "[Global]\nProfileName =\n");
    ini.setLastModified(ini.lastModified() + 2000);
    assertThat(service.getProfileName(emulator)).isNull();
  }

  @Test
  void prefPathOfLaunchScript_pointsToIniAndItsPluginFolders() throws Exception {
    File pref = tempDir.resolve("vPinball/Settings/10.9").toFile();
    GameEmulator emulator = emulator("START /min \"\" VPinballX64.exe -PrefPath \"" + pref.getAbsolutePath() + "\" -play \"[GAMEFULLNAME]\"");

    // VPX creates the ini on its first start
    assertThat(service.findIniFile(emulator)).isNull();
    assertThat(service.getLaunchLineIniFile(emulator)).isEqualTo(new File(pref, "VPinballX.ini"));
    assertThat(service.getPluginFolders(emulator)).isEqualTo(VpxPluginFolders.NONE);

    File ini = new File(pref, "VPinballX.ini");
    pref.mkdirs();
    Files.writeString(ini.toPath(), "[Plugin.PinMAME]\nPinMAMEPath = " + tempDir.resolve("vPinball/VPinMAME") + "\n");
    assertThat(service.findIniFile(emulator)).isEqualTo(ini);
    assertThat(service.getPluginFolders(emulator).pinMamePath()).isEqualTo(tempDir.resolve("vPinball/VPinMAME").toFile());

    // a changed ini is read again
    Files.writeString(ini.toPath(), "[Plugin.PinMAME]\nEnable = 0\n");
    ini.setLastModified(ini.lastModified() + 2000);
    assertThat(service.getPluginFolders(emulator).pinMamePath()).isNull();
  }

  @Test
  void withoutLaunchOptions_usesAppDataIni() throws Exception {
    GameEmulator emulator = emulator("START /min \"\" VPinballX64.exe -play \"[GAMEFULLNAME]\"");
    File ini = tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini").toFile();
    ini.getParentFile().mkdirs();
    Files.writeString(ini.toPath(), "[Frontend]\nTableFolders = " + tempDir.resolve("Tables") + "\n");

    assertThat(service.getLaunchLineIniFile(emulator)).isNull();
    assertThat(service.findIniFile(emulator)).isEqualTo(ini);
    assertThat(service.getPluginFolders(emulator).tableFolders()).containsExactly(tempDir.resolve("Tables").toFile());
  }
}
