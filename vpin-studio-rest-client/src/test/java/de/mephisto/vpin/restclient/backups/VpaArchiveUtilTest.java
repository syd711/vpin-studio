package de.mephisto.vpin.restclient.backups;

import de.mephisto.vpin.restclient.util.ZipUtil;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.EncryptionMethod;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Backups of older versions are protected with the login name of an account and must stay readable, new ones are not.
 */
public class VpaArchiveUtilTest {

  @TempDir
  File folder;

  @AfterEach
  void tearDown() {
    VpaArchiveUtil.setLegacyPasswords(List.of());
  }

  @Test
  void legacyBackup_isReadWithTheMatchingLogin() throws Exception {
    File backup = legacyBackup("vpfUser");

    VpaArchiveUtil.setLegacyPasswords(List.of("vpuUser", "vpfUser"));
    assertEquals("table", read(backup));

    VpaArchiveUtil.setLegacyPasswords(List.of("vpfUser", "vpuUser"));
    assertEquals("table", read(backup));

    VpaArchiveUtil.setLegacyPasswords(List.of("vpfUser"));
    assertEquals("table", read(backup));
  }

  @Test
  void legacyBackup_isExtractedWithTheMatchingLogin() throws Exception {
    File backup = legacyBackup("vpfUser");
    VpaArchiveUtil.setLegacyPasswords(List.of("vpuUser", "vpfUser"));

    File target = new File(folder, "extracted.vpx");
    assertTrue(VpaArchiveUtil.extractFile(backup, target, "table.vpx"));
    assertEquals("table", Files.readString(target.toPath()));
  }

  @Test
  void legacyBackup_isNotReadableWithoutTheLogin() throws Exception {
    File backup = legacyBackup("vpfUser");
    assertNull(read(backup));

    VpaArchiveUtil.setLegacyPasswords(List.of("other", "another"));
    assertNull(read(backup));
  }

  @Test
  void newBackup_isNotEncrypted_alsoInNestedFolders() throws Exception {
    VpaArchiveUtil.setLegacyPasswords(List.of("vpfUser"));
    File nested = new File(folder, "pack/sub/deep");
    assertTrue(nested.mkdirs());
    Files.writeString(new File(nested, "file.txt").toPath(), "content");
    File backup = new File(folder, "new.vpa");
    try (ZipFile zip = VpaArchiveUtil.createZipFile(backup)) {
      ZipUtil.zipFileUnencrypted(new File(folder, "pack"), "pack", zip);
    }

    try (ZipFile zip = new ZipFile(backup)) {
      assertFalse(zip.isEncrypted());
      assertEquals("content", VpaArchiveUtil.readStringFromZip(zip, "pack/sub/deep/file.txt"));
    }
    try (ZipFile zip = VpaArchiveUtil.createZipFile(backup)) {
      assertEquals("content", VpaArchiveUtil.readStringFromZip(zip, "pack/sub/deep/file.txt"));
    }
  }

  private static String read(File backup) throws Exception {
    try (ZipFile zip = VpaArchiveUtil.createZipFile(backup)) {
      return VpaArchiveUtil.readStringFromZip(zip, "table.vpx");
    }
  }

  private File legacyBackup(String login) throws Exception {
    File table = new File(folder, "table.vpx");
    Files.writeString(table.toPath(), "table");
    File backup = new File(folder, "legacy.vpa");
    ZipParameters parameters = new ZipParameters();
    parameters.setEncryptFiles(true);
    parameters.setEncryptionMethod(EncryptionMethod.AES);
    try (ZipFile zip = new ZipFile(backup, login.toCharArray())) {
      zip.addFile(table, parameters);
    }
    return backup;
  }
}
