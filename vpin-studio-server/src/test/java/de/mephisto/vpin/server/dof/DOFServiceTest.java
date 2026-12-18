package de.mephisto.vpin.server.dof;

import de.mephisto.vpin.restclient.dof.DOFVpxConfigFolder.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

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
