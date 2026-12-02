package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BackglassNamingHelperGameFilesTest {

  private static void touch(File file) throws Exception {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), "");
  }

  @Test
  public void testTableNamedLikeBackglass(@TempDir File tables) throws Exception {
    touch(new File(tables, "Twister.vpx"));
    assertEquals(List.of("Twister.vpx"), BackglassNamingHelper.findGameFileNames(tables.getAbsolutePath(), "Twister", List.of("vpx")));
    assertTrue(BackglassNamingHelper.findGameFileNames(tables.getAbsolutePath(), "Other", List.of("vpx")).isEmpty());
  }

  @Test
  public void testBackglassNamedAfterFolder(@TempDir File tables) throws Exception {
    File folder = new File(tables, "Twister (1996)");
    touch(new File(folder, "twister_v1.vpx"));
    touch(new File(folder, "Twister (1996).directb2s"));
    String relativeBaseName = "Twister (1996)" + File.separator + "Twister (1996)";
    assertEquals(List.of("Twister (1996)" + File.separator + "twister_v1.vpx"),
        BackglassNamingHelper.findGameFileNames(tables.getAbsolutePath(), relativeBaseName, List.of("vpx")));

    // a table with its own backglass does not use the folder one
    touch(new File(folder, "twister_v1.directb2s"));
    assertTrue(BackglassNamingHelper.findGameFileNames(tables.getAbsolutePath(), relativeBaseName, List.of("vpx")).isEmpty());
  }

  @Test
  public void testSeveralGameExtensions(@TempDir File tables) throws Exception {
    // Popper "Games File Extension" = "vpx,bat", see issue #1132
    touch(new File(tables, "Twister.vpx"));
    touch(new File(tables, "Launcher.bat"));
    assertEquals(List.of("Twister.vpx"), BackglassNamingHelper.findGameFileNames(tables.getAbsolutePath(), "Twister", List.of("vpx", "bat")));
    assertEquals(List.of("Launcher.bat"), BackglassNamingHelper.findGameFileNames(tables.getAbsolutePath(), "Launcher", List.of("vpx", "bat")));
  }

  @Test
  public void testBackglassAtRootIsNotAFolderBackglass(@TempDir File tables) throws Exception {
    touch(new File(tables, "table.vpx"));
    assertTrue(BackglassNamingHelper.findGameFileNames(tables.getAbsolutePath(), tables.getName(), List.of("vpx")).isEmpty());
  }
}
