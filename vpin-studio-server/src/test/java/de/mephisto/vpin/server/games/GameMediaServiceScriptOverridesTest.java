package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A replaced or patched table must not run the script override of the old table file.
 */
public class GameMediaServiceScriptOverridesTest {

  @TempDir
  File tempDir;

  private final GameEmulator emulator = mock(GameEmulator.class);
  private File backups;
  private File table;

  @BeforeEach
  void setUp() throws IOException {
    backups = new File(tempDir, "backups");
    when(emulator.getTableBackupsFolder()).thenReturn(backups);
    table = create("Foo/Table.vpx");
  }

  @Test
  void deletesAllOverridesAndKeepsBackups() throws IOException {
    File[] scripts = {create("Foo/Table.vbs"), create("Foo/user/Table.vbs"), create("Foo/scripts/Table.vbs"), create("Foo/Foo.vbs")};
    File helper = create("Foo/core.vbs");

    GameMediaService.deleteScriptOverrides(emulator, table, true, true);

    for (File script : scripts) {
      assertFalse(script.exists(), script.getPath());
    }
    assertTrue(helper.exists());
    assertEquals(4, backups.list().length);
  }

  @Test
  void keepsFolderScriptOfOtherTables() throws IOException {
    File folderScript = create("Foo/Foo.vbs");
    create("Foo/Other.vpx");

    GameMediaService.deleteScriptOverrides(emulator, table, true, false);

    assertTrue(folderScript.exists());
  }

  @Test
  void olderVpxOnlyReadsTheTableScript() throws IOException {
    File script = create("Foo/Table.vbs");
    File userScript = create("Foo/user/Table.vbs");

    GameMediaService.deleteScriptOverrides(emulator, table, false, false);

    assertFalse(script.exists());
    assertTrue(userScript.exists());
    assertFalse(backups.exists());
  }

  private File create(String path) throws IOException {
    File file = new File(tempDir, path);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), path);
    return file;
  }
}
