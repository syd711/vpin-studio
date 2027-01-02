package de.mephisto.vpin.server.dof;

import de.mephisto.vpin.restclient.dof.DOFSettings;
import de.mephisto.vpin.restclient.dof.DOFVpxConfigFolder.Status;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class DOFServiceTest {

  @TempDir
  private Path folder;

  @Test
  void syncIsDueOnlyAfterTheInterval() throws Exception {
    File mappings = Files.createFile(folder.resolve("tablemappings.xml")).toFile();
    Instant written = Instant.parse("2026-12-04T20:00:00Z");
    assertTrue(mappings.setLastModified(written.toEpochMilli()));

    assertFalse(DOFService.isSyncDue(mappings, 7, written.plus(Duration.ofHours(2))));
    assertFalse(DOFService.isSyncDue(mappings, 7, written.plus(Duration.ofDays(6))));
    // 30 days later, but at an earlier time of the day
    assertTrue(DOFService.isSyncDue(mappings, 7, written.plus(Duration.ofDays(30)).minus(Duration.ofHours(5))));
  }

  @Test
  void syncIsDueWithoutConfig() {
    assertTrue(DOFService.isSyncDue(folder.resolve("missing.xml").toFile(), 7, Instant.now()));
  }

  @Test
  void detectsInstallationLayout() throws Exception {
    assertFalse(DOFService.isMultiPlatformInstallation(folder.toFile()));

    Files.createDirectories(folder.resolve("x64"));
    Files.createFile(folder.resolve("x64/DirectOutputComObject.dll"));
    assertTrue(DOFService.isMultiPlatformInstallation(folder.toFile()));

    Files.createFile(folder.resolve("DirectOutputComObject.dll"));
    assertFalse(DOFService.isMultiPlatformInstallation(folder.toFile()));
  }

  @Test
  void checksDllsAndConfigFolderSeparately() throws Exception {
    DOFSettings settings = new DOFSettings();
    DOFService.updateStatus(settings);
    assertStatus(settings, true, false, false);

    settings.setInstallationPath(folder.toString());
    DOFService.updateStatus(settings);
    assertStatus(settings, false, true, false);

    Files.createDirectories(folder.resolve("x64"));
    Files.createFile(folder.resolve("x64/DirectOutput.dll"));
    // the folder of the VPX plugin is not read by the DOF installation
    Files.createDirectories(folder.resolve("directoutputconfig"));
    DOFService.updateStatus(settings);
    assertStatus(settings, true, false, true);

    Files.createDirectories(folder.resolve("Config"));
    DOFService.updateStatus(settings);
    assertStatus(settings, true, false, false);

    Files.delete(folder.resolve("x64/DirectOutput.dll"));
    DOFService.updateStatus(settings);
    assertStatus(settings, true, true, false);
  }

  private static void assertStatus(DOFSettings settings, boolean valid, boolean binariesMissing, boolean configFolderMissing) {
    assertEquals(valid, settings.isValidDOFFolder());
    assertEquals(binariesMissing, settings.isBinariesMissing());
    assertEquals(configFolderMissing, settings.isConfigFolderMissing());
  }

  @Test
  void usesParentOfPlatformFolder() throws Exception {
    Path x64 = Files.createDirectories(folder.resolve("x64"));
    assertEquals(x64.toString(), DOFService.normalizeInstallationPath(x64.toString()));

    Files.createFile(x64.resolve("DirectOutputComObject.dll"));
    assertEquals(folder.toString(), DOFService.normalizeInstallationPath(x64.toString()));
    assertEquals(folder.toString(), DOFService.normalizeInstallationPath(folder.toString()));

    // a ZIP release extracted into a folder with this name
    Files.createDirectories(x64.resolve("Config"));
    assertEquals(x64.toString(), DOFService.normalizeInstallationPath(x64.toString()));
    assertNull(DOFService.normalizeInstallationPath(null));
  }

  @Test
  void resolvesConfigFolder() throws Exception {
    File config = folder.resolve("Config").toFile();
    assertEquals(config, DOFService.resolveConfigFolder(folder.toFile()));

    // config files in the installation folder must stay in use
    Files.createFile(folder.resolve("GlobalConfig_B2SServer.xml"));
    assertEquals(folder.toFile(), DOFService.resolveConfigFolder(folder.toFile()));

    assertTrue(config.mkdir());
    assertEquals(config, DOFService.resolveConfigFolder(folder.toFile()));
  }

  @Test
  void vpxConfigStatus() throws Exception {
    Path legacy = Files.createDirectories(folder.resolve("DirectOutput/Config"));
    Files.writeString(legacy.resolve("directoutputconfig51.ini"), "pinscape");
    Files.writeString(legacy.resolve("GlobalConfig_B2SServer.xml"), "not compared");
    Path vpx = folder.resolve("VPinballX/10.9/directoutputconfig");

    assertEquals(Status.BASE_FOLDER_MISSING, DOFService.getVpxConfigStatus(vpx.toFile(), legacy.toFile()));

    Files.createDirectories(vpx.getParent());
    assertEquals(Status.MISSING, DOFService.getVpxConfigStatus(vpx.toFile(), legacy.toFile()));

    Files.createDirectories(vpx);
    Files.writeString(vpx.resolve("readme.txt"), "no config");
    assertEquals(Status.MISSING, DOFService.getVpxConfigStatus(vpx.toFile(), legacy.toFile()));

    Files.writeString(vpx.resolve("DirectOutputConfig51.ini"), "old");
    assertEquals(Status.OUTDATED, DOFService.getVpxConfigStatus(vpx.toFile(), legacy.toFile()));
    // nothing to compare with on a cabinet without DOF installation
    assertEquals(Status.OK, DOFService.getVpxConfigStatus(vpx.toFile(), null));

    Files.writeString(vpx.resolve("DirectOutputConfig51.ini"), "pinscape");
    assertEquals(Status.OK, DOFService.getVpxConfigStatus(vpx.toFile(), legacy.toFile()));

    Files.writeString(legacy.resolve("directoutputconfig30.ini"), "teensy");
    assertEquals(Status.OUTDATED, DOFService.getVpxConfigStatus(vpx.toFile(), legacy.toFile()));
  }

  @Test
  void copiesTheConfigForVpx() throws Exception {
    Path config = Files.createDirectories(folder.resolve("DirectOutput/Config"));
    File target = folder.resolve("VPinballX/10.9/directoutputconfig").toFile();
    Files.writeString(config.resolve("directoutputconfig51.ini"), "pinscape");
    Files.writeString(config.resolve("tablemappings.xml"), "new");
    Files.writeString(config.resolve("Cabinet.xml"), "cabinet");
    Files.writeString(config.resolve("DirectOutput.log"), "log");
    Files.writeString(config.resolve("GlobalConfig_B2SServer.xml"), "<IniFilesPath>" + config + "</IniFilesPath>"
        + "<CabinetConfigFilePattern>{InstallDir}\\config\\Cabinet.xml</CabinetConfigFilePattern>"
        + "<LogFilePattern>" + folder.resolve("DirectOutput") + "\\ConfigOld\\DirectOutput.log</LogFilePattern>");
    Files.createDirectories(target.toPath());
    Files.writeString(new File(target, "tablemappings.xml").toPath(), "existing");

    assertEquals(java.util.List.of("Cabinet.xml", "GlobalConfig_B2SServer.xml", "directoutputconfig51.ini"),
        DOFService.copyConfig(config.toFile(), target).stream().sorted().toList());
    assertEquals("existing", Files.readString(new File(target, "tablemappings.xml").toPath()));
    assertEquals("<IniFilesPath>" + target + "</IniFilesPath>"
            + "<CabinetConfigFilePattern>" + target + "\\Cabinet.xml</CabinetConfigFilePattern>"
            + "<LogFilePattern>" + folder.resolve("DirectOutput") + "\\ConfigOld\\DirectOutput.log</LogFilePattern>",
        Files.readString(new File(target, "GlobalConfig_B2SServer.xml").toPath()));
  }

  @Test
  void vpxTargetUsesDofPathOrPreferenceFolder() {
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(emulator.getInstallationFolder()).thenReturn(folder.resolve("vpx").toFile());
    VpxSettingsService settingsService = mock(VpxSettingsService.class);
    DOFService service = new DOFService();
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);

    // portable installation: the ini is next to the executable, the DOF plugin still uses the preference folder
    File prefFolder = folder.resolve("appdata/VPinballX/10.9").toFile();
    when(settingsService.findIniFile(emulator)).thenReturn(folder.resolve("vpx/VPinballX.ini").toFile());
    when(settingsService.getPrefFolder(emulator)).thenReturn(prefFolder);
    when(settingsService.getIniValues(emulator)).thenReturn(Map.of("plugin.dof", Map.of("enable", "1")));
    VpxDofTarget target = service.getVpxDofTarget(emulator);
    assertEquals(new File(prefFolder, "directoutputconfig"), target.configFolder());
    assertFalse(target.dofPathSet());

    when(settingsService.getIniValues(emulator)).thenReturn(Map.of("plugin.dof", Map.of("enable", "1", "dofpath", "dof")));
    target = service.getVpxDofTarget(emulator);
    assertEquals(folder.resolve("vpx/dof/directoutputconfig").toFile(), target.configFolder());
    assertTrue(target.dofPathSet());
  }

  @Test
  void findsConfigFilesLikeLibdof() throws Exception {
    for (String name : new String[]{"directoutputconfig.ini", "DirectOutputConfig51.ini", "ledcontrol2.ini", "tablemappings.xml", "directoutputconfig51.ini.bak"}) {
      Files.writeString(folder.resolve(name), "x");
    }
    assertEquals(3, DOFService.findConfigFiles(folder.toFile()).size());
  }

  @Test
  void findsDofPluginOfB2SServer() throws Exception {
    Files.createDirectories(folder.resolve("Plugins64/PinUpPlayer"));
    assertNull(DOFService.findB2SDofPlugin(folder.toFile()));

    // the shortcut created by the DOF installer
    Files.createFile(folder.resolve("Plugins64/DirectOutput - Shortcut.lnk"));
    assertEquals("DirectOutput - Shortcut.lnk", DOFService.findB2SDofPlugin(folder.toFile()).getName());
  }

  @Test
  void findsDofPluginCopiedUnderOtherName() throws Exception {
    Files.createDirectories(folder.resolve("Plugins/DOF"));
    Files.createFile(folder.resolve("Plugins/DOF/DirectOutput.dll"));
    assertEquals("DOF", DOFService.findB2SDofPlugin(folder.toFile()).getName());
  }
}
