package de.mephisto.vpin.server.highscores.parsing.vpreg;

import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.DocumentInputStream;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

public class VPRegSplitterTest {

  @TempDir
  Path tempDir;

  private File createStg(String name, Map<String, Map<String, String>> storages) throws Exception {
    File file = tempDir.resolve(name).toFile();
    file.getParentFile().mkdirs();
    try (POIFSFileSystem fs = new POIFSFileSystem(); OutputStream out = new FileOutputStream(file)) {
      for (Map.Entry<String, Map<String, String>> storage : storages.entrySet()) {
        DirectoryEntry dir = fs.getRoot().createDirectory(storage.getKey());
        for (Map.Entry<String, String> value : storage.getValue().entrySet()) {
          dir.createDocument(value.getKey(), new ByteArrayInputStream(value.getValue().getBytes(StandardCharsets.UTF_16LE)));
        }
      }
      fs.writeFilesystem(out);
    }
    return file;
  }

  private static String value(File stg, String storage, String name) throws Exception {
    try (POIFSFileSystem fs = new POIFSFileSystem(stg, true)) {
      DirectoryEntry dir = (DirectoryEntry) fs.getRoot().getEntry(storage);
      try (DocumentInputStream in = new DocumentInputStream((org.apache.poi.poifs.filesystem.DocumentEntry) dir.getEntry(name))) {
        return new String(in.readAllBytes(), StandardCharsets.UTF_16LE);
      }
    }
  }

  private static Set<String> storages(File stg) throws Exception {
    try (POIFSFileSystem fs = new POIFSFileSystem(stg, true)) {
      return fs.getRoot().getEntryNames();
    }
  }

  @Test
  void storageNames_literalsAndResolvedIdentifiers() {
    String script = """
        Const cGameName = "afm_113b"
        Dim TableName : TableName = "AFM_VPW"
        ' SaveValue "Commented", "x", 1
        Sub SaveScores
          SaveValue cGameName, "HS1", Score(1)
          SaveValue "Options", "Volume", 5 ' trailing comment
          x = LoadValue(TableName, "Credits")
        End Sub
        Rem SaveValue "Remmed", "x", 1
        """;

    assertThat(VPRegSplitter.usesVPReg(script)).isTrue();
    assertThat(VPRegSplitter.getStorageNames(script)).containsExactlyInAnyOrder("Options", "afm_113b", "AFM_VPW");
  }

  @Test
  void storageNames_noVPReg() {
    assertThat(VPRegSplitter.usesVPReg("Sub Table1_Init\nEnd Sub")).isFalse();
    assertThat(VPRegSplitter.getStorageNames(null)).isEmpty();
  }

  @Test
  void copyStorages_onlyTheTablesOwn() throws Exception {
    File source = createStg("User/VPReg.stg", Map.of(
        "afm_113b", Map.of("HS1", "1000"),
        "Options", Map.of("Volume", "5"),
        "mm_109c", Map.of("HS1", "2000")));
    File target = tempDir.resolve("Tables/AFM/user/VPReg.stg").toFile();

    List<String> copied = VPRegSplitter.copyStorages(source, target, List.of("AFM_113B", "options", "unknown"));

    assertThat(copied).containsExactlyInAnyOrder("afm_113b", "Options");
    assertThat(storages(target)).containsExactlyInAnyOrder("afm_113b", "Options");
    assertThat(value(target, "afm_113b", "HS1")).isEqualTo("1000");
    assertThat(storages(source)).hasSize(3);
  }

  @Test
  void copyStorages_existingStoragesOfTheTargetAreKept() throws Exception {
    File source = createStg("User/VPReg.stg", Map.of("afm_113b", Map.of("HS1", "1000"), "Options", Map.of("Volume", "5")));
    File target = createStg("Tables/AFM/user/VPReg.stg", Map.of("AFM_113B", Map.of("HS1", "9999"), "Other", Map.of("A", "1")));

    List<String> copied = VPRegSplitter.copyStorages(source, target, List.of("afm_113b", "Options"));

    assertThat(copied).containsExactlyInAnyOrder("afm_113b", "Options");
    assertThat(storages(target)).containsExactlyInAnyOrder("AFM_113B", "Other", "Options");
    assertThat(value(target, "AFM_113B", "HS1")).isEqualTo("9999");
  }

  @Test
  void copyStorages_nothingFound_noTargetCreated() throws Exception {
    File source = createStg("User/VPReg.stg", Map.of("mm_109c", Map.of("HS1", "2000")));
    File target = tempDir.resolve("Tables/AFM/user/VPReg.stg").toFile();

    assertThat(VPRegSplitter.copyStorages(source, target, List.of("afm_113b"))).isEmpty();
    assertThat(target).doesNotExist();
  }

  @Test
  void copySections_vpRegIni() throws Exception {
    File source = tempDir.resolve("User/VPReg.ini").toFile();
    source.getParentFile().mkdirs();
    Files.writeString(source.toPath(), "[afm_113b]\nHS1=1000\n\n[mm_109c]\nHS1=2000\n");
    File target = tempDir.resolve("Tables/AFM/user/VPReg.ini").toFile();

    assertThat(VPRegSplitter.copyStorages(source, target, List.of("AFM_113b"))).containsExactly("afm_113b");

    VPRegIni ini = VPRegIni.read(target);
    assertThat(ini.getSections()).containsOnlyKeys("afm_113b");
    assertThat(ini.getSection("afm_113b")).containsEntry("HS1", "1000");
  }
}
