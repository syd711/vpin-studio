package de.mephisto.vpin.server.vr;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class VRIniOverridesTest {
  private static final String DESKTOP = "[Player]\nBGSet = 1\nLockbarWidth = \n\n[PlayerVR]\nAskToTurnOn = 2\n";

  @TempDir
  Path tempDir;

  private File ini;
  private File source;
  private File journal;
  private VRIniOverrides overrides;

  @BeforeEach
  void setUp() throws IOException {
    ini = tempDir.resolve("VPinballX.ini").toFile();
    source = tempDir.resolve("vr.ini").toFile();
    journal = tempDir.resolve("journal.json").toFile();
    overrides = new VRIniOverrides(journal);
    write(ini, DESKTOP);
  }

  @Test
  void enablesVRWithoutAVRIni() throws IOException {
    assertTrue(overrides.apply(ini, null));
    assertEquals(DESKTOP.replace("AskToTurnOn = 2", "AskToTurnOn = 0"), read(ini));
    assertTrue(overrides.isApplied(ini));
    assertNull(overrides.getActiveSource(ini));

    assertTrue(overrides.revert(ini));
    assertEquals(DESKTOP, read(ini));
    assertFalse(overrides.isApplied(ini));
    assertFalse(journal.exists());
  }

  @Test
  void keepsAutodetectButNeverDisabled() throws IOException {
    write(source, "[PlayerVR]\nAskToTurnOn = 1\n");
    overrides.apply(ini, source);
    assertTrue(read(ini).contains("AskToTurnOn = 1"));
    overrides.revert(ini);

    write(source, "[PlayerVR]\nAskToTurnOn = 2\n");
    overrides.apply(ini, source);
    assertTrue(read(ini).contains("AskToTurnOn = 0"));
  }

  @Test
  void keepsOtherChangesAndSavesOverriddenValues() throws IOException {
    write(source, "[Version]\nVPinball = 1\n\n[Player]\nBGSet = 0\nLockbarWidth = 60\nExposure =\n\n[Plugin.PUP]\nEnable = 0\n");
    assertTrue(overrides.apply(ini, source));
    String vr = read(ini);
    assertTrue(vr.contains("BGSet = 0"));
    assertTrue(vr.contains("LockbarWidth = 60"));
    assertTrue(vr.contains("[Plugin.PUP]"));
    assertFalse(vr.contains("Exposure"));
    assertFalse(vr.contains("[Version]"));

    //VPX saves the lockbar width measured in VR and the room position, the Studio enables a plugin
    write(ini, vr.replace("LockbarWidth = 60", "LockbarWidth = 65") + "\n[Plugin.B2S]\nEnable = 1\n");
    //after a restart of the server
    overrides = new VRIniOverrides(journal);
    assertTrue(overrides.revert(ini));

    String desktop = read(ini);
    assertTrue(desktop.contains("BGSet = 1"));
    assertTrue(desktop.contains("LockbarWidth = \n"));
    assertTrue(desktop.contains("AskToTurnOn = 2"));
    assertTrue(desktop.contains("[Plugin.B2S]\nEnable = 1"));
    assertFalse(desktop.contains("Enable = 0"));
    assertTrue(read(source).contains("LockbarWidth = 65"));
    assertTrue(read(source).contains("BGSet = 0"));
  }

  @Test
  void revertDoesNotChangeTheVRIniIfTheValuesWereNeverSet() throws IOException {
    write(source, "[Player]\nBGSet = 0\n");
    overrides.apply(ini, source);
    write(ini, DESKTOP);

    overrides.revert(ini);

    assertEquals("[Player]\nBGSet = 0\n", read(source));
    assertEquals(DESKTOP, read(ini));
  }

  @Test
  void appliesAnEditedVRIniAgain() throws IOException {
    write(source, "[Player]\nBGSet = 0\n");
    overrides.apply(ini, source);
    write(source, "[Player]\nBGSet = 2\n");
    assertTrue(source.setLastModified(source.lastModified() + 5000));

    assertTrue(overrides.apply(ini, source));

    assertTrue(read(ini).contains("BGSet = 2"));
    overrides.revertAll();
    assertEquals(DESKTOP, read(ini));
  }

  @Test
  void doesNotCreateTheIni() {
    File missing = tempDir.resolve("missing.ini").toFile();
    assertFalse(overrides.apply(missing, null));
    assertFalse(missing.exists());
    assertFalse(journal.exists());
  }

  @Test
  void movesGraphicsSettingsChangedInVRToTheVRIni() throws IOException {
    write(ini, "[Player]\nMaxFramerate = 60\nMusicVolume = 50\n\n[PlayerVR]\nAskToTurnOn = 2\n");
    write(source, "[Player]\nMSAASamples = 2\n");
    overrides.apply(ini, source);

    //VPX writes numbers in its own format
    write(ini, "[Player]\nMaxFramerate = 60.000000\nMusicVolume = 70\nMSAASamples = 2\nSharpen = 2\n\n[PlayerVR]\nAskToTurnOn = 0\nRoomOffsetZ = 12.5\n");
    overrides.revert(ini);

    assertEquals("[Player]\nMaxFramerate = 60.000000\nMusicVolume = 70\n\n[PlayerVR]\nAskToTurnOn = 2\n", read(ini));
    String vr = read(source);
    assertTrue(vr.contains("MSAASamples = 2"));
    assertTrue(vr.contains("Sharpen = 2"));
    assertTrue(vr.contains("RoomOffsetZ = 12.5"));
    assertFalse(vr.contains("MaxFramerate"));
    assertFalse(vr.contains("MusicVolume"));
    assertFalse(vr.contains("AskToTurnOn"));
  }

  @Test
  void restoresTheDesktopValueOfAChangedSetting() throws IOException {
    write(ini, "[Player]\nMaxFramerate = 60\n");
    //there is no VR ini yet
    overrides.apply(ini, source);
    assertNull(overrides.getActiveSource(ini));
    assertFalse(source.exists());
    write(ini, read(ini).replace("MaxFramerate = 60", "MaxFramerate = 0"));

    overrides.revert(ini);

    assertTrue(read(ini).contains("MaxFramerate = 60"));
    assertEquals("[Player]\r\nMaxFramerate = 0\r\n", read(source));
  }

  @Test
  void keepsChangesOfTheDesktopWithoutAVRIni() throws IOException {
    overrides.apply(ini, null);
    write(ini, read(ini) + "RoomYaw = 5\n");

    overrides.revert(ini);

    assertTrue(read(ini).contains("RoomYaw = 5"));
  }

  @Test
  void setTableProfile_keepsTheProfileOfTheDesktop() throws IOException {
    String text = "[Global]\nProfileName = _cab\n\n[PlayerVR]\nAskToTurnOn = 2\n";
    write(ini, text);
    assertFalse(overrides.setTableProfile(ini, ".vr"));
    overrides.apply(ini, source);

    assertTrue(overrides.setTableProfile(ini, ".vr"));
    assertTrue(overrides.setTableProfile(ini, ".vr-wife"));
    assertTrue(read(ini).contains("ProfileName = .vr-wife"));
    assertEquals("_cab", overrides.getDesktopProfile(ini, ".vr-wife"));
    assertEquals("_other", overrides.getDesktopProfile(ini, "_other"));

    //a table without a VR ini
    assertTrue(overrides.setTableProfile(ini, null));
    assertTrue(read(ini).contains("ProfileName = _cab"));

    overrides.setTableProfile(ini, ".vr");
    overrides.revert(ini);
    assertEquals(text, read(ini));
    assertFalse(source.exists());
  }

  @Test
  void setTableProfile_removesTheKeyAgain() throws IOException {
    overrides.apply(ini, null);
    overrides.setTableProfile(ini, ".vr");
    assertNull(overrides.getDesktopProfile(ini, ".vr"));
    overrides.revert(ini);
    assertFalse(read(ini).contains("ProfileName"));
  }

  @Test
  void getCurrentSettings_onlyHasVRAndGraphicsSettingsWithAValue() throws IOException {
    write(ini, "[Player]\nFXAA =\nMSAASamples = 2\nMusicVolume = 50\nPlayfieldWidth = 3840\n\n[PlayerVR]\nAskToTurnOn = 0\nSeatedTilt = 3\n\n[Plugin.PUP]\nEnable = 1\n");

    assertEquals(java.util.Map.of("Player", java.util.Map.of("MSAASamples", "2"), "PlayerVR", java.util.Map.of("SeatedTilt", "3")),
        overrides.getCurrentSettings(ini));
  }

  @Test
  void writeSettings_replacesVRSettingsOnly() throws IOException {
    write(source, "[Player]\nMSAASamples = 2\nFXAA = 1\n\n[Plugin.PUP]\nEnable = 0\n");

    VRIniOverrides.writeSettings(source, java.util.Map.of("Player", java.util.Map.of("MSAASamples", "4")));

    assertEquals("[Player]\nMSAASamples = 4\n\n[Plugin.PUP]\nEnable = 0\n", read(source));
  }

  private static void write(File file, String text) throws IOException {
    Files.writeString(file.toPath(), text);
  }

  private static String read(File file) throws IOException {
    return Files.readString(file.toPath());
  }
}
