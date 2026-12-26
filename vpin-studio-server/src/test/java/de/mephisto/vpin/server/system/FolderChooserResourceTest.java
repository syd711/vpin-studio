package de.mephisto.vpin.server.system;

import de.mephisto.vpin.restclient.system.FolderRepresentation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.nio.file.Files;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FolderChooserResourceTest {

  private final FolderChooserResource resource = new FolderChooserResource();

  @Test
  void createFolder(@TempDir File root) {
    File folder = new File(root, "new folder");
    FolderRepresentation created = create(root.getAbsolutePath(), "new folder");
    assertTrue(folder.isDirectory());
    assertEquals(folder.getAbsolutePath(), created.getPath());
    assertEquals("new folder", created.getName());

    // an existing folder is returned with its content
    assertTrue(new File(folder, "sub").mkdir());
    assertEquals(1, create(root.getAbsolutePath(), "new folder").getChildren().size());
  }

  @Test
  void createFolder_rejectsInvalidFolders(@TempDir File root) throws Exception {
    File parent = new File(root, "parent");
    assertTrue(parent.mkdir());
    Files.writeString(new File(parent, "file").toPath(), "");

    for (String name : new String[]{"", "..", "../outside", "..\\outside", "a/b", "file"}) {
      assertThrows(ResponseStatusException.class, () -> create(parent.getAbsolutePath(), name), name);
    }
    assertThrows(ResponseStatusException.class, () -> create(new File(root, "missing").getAbsolutePath(), "a"));
    assertThrows(ResponseStatusException.class, () -> create("relative", "a"));
    assertThrows(ResponseStatusException.class, () -> resource.createFolder(Map.of()));
    assertArrayEquals(new String[]{"parent"}, root.list());
  }

  private FolderRepresentation create(String parent, String name) {
    return resource.createFolder(Map.of("parent", parent, "name", name));
  }
}
