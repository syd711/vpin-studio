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

  private static void write(File file, String text) throws IOException {
    Files.writeString(file.toPath(), text);
  }

  private static String read(File file) throws IOException {
    return Files.readString(file.toPath());
  }
}
