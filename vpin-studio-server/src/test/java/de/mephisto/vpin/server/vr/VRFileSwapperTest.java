package de.mephisto.vpin.server.vr;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class VRFileSwapperTest {

  @TempDir
  Path tempDir;

  private VRFileSwapper swapper;
  private File active;
  private File vrSource;
  private File journal;

  @BeforeEach
  void setUp() throws IOException {
    journal = tempDir.resolve("journal.txt").toFile();
    swapper = new VRFileSwapper(journal);
    active = tempDir.resolve("DmdDevice.ini").toFile();
    File vrFolder = tempDir.resolve("vr/1").toFile();
    assertTrue(vrFolder.mkdirs());
    vrSource = new File(vrFolder, "DmdDevice.ini");
  }

  @Test
  void swapInAndOut_keepsChangesOfTheVRSession() throws IOException {
    write(active, "desktop");
    write(vrSource, "vr");

    assertTrue(swapper.swapIn(active, vrSource));
    assertEquals("vr", read(active));
    assertEquals("desktop", read(VRFileSwapper.getParkedDesktopFile(active)));
    assertTrue(swapper.isSwapped(active));

    write(active, "vr changed");
    assertTrue(swapper.swapOut(active));

    assertEquals("desktop", read(active));
    assertEquals("vr changed", read(vrSource));
    assertFalse(VRFileSwapper.getParkedDesktopFile(active).exists());
    assertFalse(swapper.isSwapped(active));
    assertFalse(journal.exists());
  }

  @Test
  void swapIn_withoutVRFile_keepsDesktopFile() throws IOException {
    write(active, "desktop");

    assertFalse(swapper.swapIn(active, vrSource));

    assertEquals("desktop", read(active));
    assertFalse(swapper.isSwapped(active));
  }

  @Test
  void swapIn_isIdempotent() throws IOException {
    write(active, "desktop");
    write(vrSource, "vr");

    assertTrue(swapper.swapIn(active, vrSource));
    assertTrue(swapper.swapIn(active, vrSource));

    assertEquals("desktop", read(VRFileSwapper.getParkedDesktopFile(active)));
  }

  @Test
  void swapIn_withoutDesktopFile_removesTheCopyOnSwapOut() throws IOException {
    write(vrSource, "vr");

    assertTrue(swapper.swapIn(active, vrSource));
    assertEquals("vr", read(active));

    assertTrue(swapper.swapOut(active));
    assertFalse(active.exists());
    assertEquals("vr", read(vrSource));
  }

  @Test
  void swapOut_restoresDesktopFile_whenActiveFileIsMissing() throws IOException {
    write(active, "desktop");
    write(vrSource, "vr");
    assertTrue(swapper.swapIn(active, vrSource));
    assertTrue(active.delete());

    assertTrue(swapper.swapOut(active));

    assertEquals("desktop", read(active));
    assertEquals("vr", read(vrSource));
  }

  @Test
  void swapOut_writesBackToTheSourceThatHasBeenApplied() throws IOException {
    //two emulators share the same file, only the second one has a VR version
    File otherSource = tempDir.resolve("vr/2/DmdDevice.ini").toFile();
    assertTrue(otherSource.getParentFile().mkdirs());
    write(active, "desktop");
    write(otherSource, "vr of emulator 2");

    assertFalse(swapper.swapIn(active, vrSource));
    assertTrue(swapper.swapIn(active, otherSource));
    assertEquals(otherSource.getAbsolutePath(), swapper.getActiveSource(active).getAbsolutePath());

    write(active, "changed");
    assertTrue(swapper.swapOut(active));

    assertFalse(vrSource.exists());
    assertEquals("changed", read(otherSource));
    assertEquals("desktop", read(active));
  }

  @Test
  void swapOut_restoresLegacyBackup() throws IOException {
    write(active, "vr copy");
    File legacy = new File(active.getAbsolutePath() + VRFileSwapper.LEGACY_BACKUP_SUFFIX);
    write(legacy, "desktop");

    assertTrue(swapper.swapOut(active));

    assertEquals("desktop", read(active));
    assertFalse(legacy.exists());
  }

  @Test
  void swapOut_withoutSwap_doesNothing() throws IOException {
    write(active, "desktop");

    assertFalse(swapper.swapOut(active));

    assertEquals("desktop", read(active));
  }

  @Test
  void refresh_updatesActiveFile_onlyForTheAppliedSource() throws IOException {
    write(active, "desktop");
    write(vrSource, "vr");
    File otherSource = tempDir.resolve("vr/2/DmdDevice.ini").toFile();
    assertTrue(otherSource.getParentFile().mkdirs());
    write(otherSource, "other");
    assertTrue(swapper.swapIn(active, vrSource));

    write(vrSource, "vr uploaded");
    assertTrue(swapper.refresh(active, vrSource));
    assertEquals("vr uploaded", read(active));

    assertFalse(swapper.refresh(active, otherSource));
    assertEquals("vr uploaded", read(active));
  }

  @Test
  void restoreAll_revertsAllSwaps() throws IOException {
    File active2 = tempDir.resolve("VPinballX.ini").toFile();
    File vrSource2 = tempDir.resolve("vr/1/VPinballX.ini").toFile();
    write(active, "desktop");
    write(vrSource, "vr");
    write(active2, "desktop2");
    write(vrSource2, "vr2");
    assertTrue(swapper.swapIn(active, vrSource));
    assertTrue(swapper.swapIn(active2, vrSource2));

    //a new instance reads the journal, e.g. after a server restart
    new VRFileSwapper(journal).restoreAll();

    assertEquals("desktop", read(active));
    assertEquals("desktop2", read(active2));
    assertTrue(swapper.getActiveSwaps().isEmpty());
  }

  private static void write(File file, String content) throws IOException {
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
  }

  private static String read(File file) throws IOException {
    return Files.readString(file.toPath(), StandardCharsets.UTF_8);
  }
}
