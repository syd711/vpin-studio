package de.mephisto.vpin.restclient.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FileUtilsFolderNameTest {

  @Test
  public void testToFolderName() {
    assertEquals("Star Wars - Episode I (Williams 1999)", FileUtils.toFolderName("Star Wars: Episode I (Williams 1999)"));
    assertEquals("ACDC", FileUtils.toFolderName("AC/DC"));
    assertEquals("Who dunnit", FileUtils.toFolderName(" Who  dunnit? "));
    assertEquals("Dr", FileUtils.toFolderName("Dr. ."));
    assertEquals("", FileUtils.toFolderName(null));
    assertTrue(FileUtils.isValidFolderName(FileUtils.toFolderName("a\\b*c\"d<e>f|g")));
  }
}
