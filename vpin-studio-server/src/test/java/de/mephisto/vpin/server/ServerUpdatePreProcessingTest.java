package de.mephisto.vpin.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerUpdatePreProcessingTest {

  @ParameterizedTest
  @CsvSource({
      "ffmpeg.exe, true",
      "7z.dll, true",
      "downloader.vbs, true",
      "jvm/jinput-dx8_64.dll, true",
      "DOFTest/Readme.txt, true",
      "pinemhi/romfind.ini, true",
      "puppacktweaker/PupPackScreenTweaker.exe, true",
      "rom2altsound/LICENSE, true",
      "scoringdb.json, false",
      "maps/main.zip, false",
      "superhac/roms.json, false",
      "pinread/pinread.zip, false",
      "mame-gamelist.txt, false",
      "competition-badges/medal.png, false",
      "maintenance.mp4, false",
  })
  public void testIsWindowsOnly(String name, boolean expected) {
    ServerUpdateFileEntry entry = new ServerUpdateFileEntry(name, null, null, null, null);
    assertEquals(expected, ServerUpdatePreProcessing.isWindowsOnly(entry));
  }

  @Test
  public void testIsOnlyFileInFolder(@TempDir Path folder) throws IOException {
    File zip = folder.resolve("pinread.zip").toFile();
    assertFalse(ServerUpdatePreProcessing.isOnlyFileInFolder(zip));

    Files.createFile(zip.toPath());
    assertTrue(ServerUpdatePreProcessing.isOnlyFileInFolder(zip));

    Files.createFile(folder.resolve("index.json"));
    assertFalse(ServerUpdatePreProcessing.isOnlyFileInFolder(zip));
  }
}
