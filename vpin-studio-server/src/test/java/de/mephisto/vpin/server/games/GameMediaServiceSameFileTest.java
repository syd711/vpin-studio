package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cloning media must detect a target that is the original reached through another path, otherwise the original is
 * overwritten or deleted (media of both tables lost when copying a table to an emulator sharing the media folder).
 */
public class GameMediaServiceSameFileTest {

  @TempDir
  File tempDir;

  @Test
  public void testSamePath() throws Exception {
    File media = new File(tempDir, "Visual Pinball X/Wheel/Addams Family.png");
    media.getParentFile().mkdirs();
    Files.writeString(media.toPath(), "png");
    assertTrue(GameMediaService.isSameFile(media, new File(media.getAbsolutePath())));
  }

  @Test
  public void testSameFileThroughOtherPath() throws Exception {
    File media = new File(tempDir, "Visual Pinball X/Wheel/Addams Family.png");
    media.getParentFile().mkdirs();
    Files.writeString(media.toPath(), "png");

    // e.g. a media directory configured as ".../POPMedia/Other/../Visual Pinball X"
    new File(tempDir, "Other").mkdirs();
    File otherPath = new File(tempDir, "Other/../Visual Pinball X/Wheel/Addams Family.png");
    assertFalse(media.getAbsoluteFile().equals(otherPath.getAbsoluteFile()));
    assertTrue(GameMediaService.isSameFile(media, otherPath));
  }

  @Test
  public void testDifferentFiles() throws Exception {
    File media = new File(tempDir, "Visual Pinball X/Wheel/Addams Family.png");
    media.getParentFile().mkdirs();
    Files.writeString(media.toPath(), "png");
    File copy = new File(tempDir, "Visual Pinball X 10.9/Wheel/Addams Family.png");
    assertFalse(GameMediaService.isSameFile(media, copy));

    copy.getParentFile().mkdirs();
    Files.writeString(copy.toPath(), "png");
    assertFalse(GameMediaService.isSameFile(media, copy));
  }
}
