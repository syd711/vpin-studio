package de.mephisto.vpin.server.vpx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxTableInfoFileTest {

  @TempDir
  Path tempDir;

  @Test
  void read_infoFileNamedAfterTheFolder() throws Exception {
    File table = createTable("Twister (Sega 1996)", "Twister v1.1.vpx");
    write(new File(table.getParentFile(), "Twister (Sega 1996).info"),
        "{\"Info\": {\"Title\": \"Twister\", \"Authors\": [\"Author A\", \"Author B\"], \"Manufacturer\": \"Sega\","
            + " \"Year\": 1996, \"VPSId\": \"abc123\", \"IPDBId\": \"2984\"}, \"User\": {\"Rating\": 8}}");

    VpxTableInfoFile info = VpxTableInfoFile.read(table);

    assertThat(info).isNotNull();
    assertThat(info.getTitle()).isEqualTo("Twister");
    assertThat(info.getAuthors()).containsExactly("Author A", "Author B");
    assertThat(info.getManufacturer()).isEqualTo("Sega");
    assertThat(info.getYear()).isEqualTo(1996);
    assertThat(info.getVpsId()).isEqualTo("abc123");
    assertThat(info.getIpdbId()).isEqualTo("2984");
  }

  @Test
  void read_infoFileNamedAfterTheTableWins() throws Exception {
    File table = createTable("Twister (Sega 1996)", "Twister v1.1.vpx");
    write(new File(table.getParentFile(), "Twister (Sega 1996).info"), "{\"Info\": {\"Title\": \"Folder\"}}");
    write(new File(table.getParentFile(), "Twister v1.1.info"), "{\"Info\": {\"Title\": \"Table\", \"Year\": \"1996\"}}");

    VpxTableInfoFile info = VpxTableInfoFile.read(table);

    assertThat(info).isNotNull();
    assertThat(info.getTitle()).isEqualTo("Table");
    assertThat(info.getYear()).isEqualTo(1996);
  }

  @Test
  void read_missingOrInvalidInfoFile() throws Exception {
    File table = createTable("Twister", "Twister.vpx");
    assertThat(VpxTableInfoFile.read(table)).isNull();

    write(new File(table.getParentFile(), "Twister.info"), "not json");
    assertThat(VpxTableInfoFile.read(table)).isNull();

    write(new File(table.getParentFile(), "Twister.info"), "{\"User\": {}}");
    assertThat(VpxTableInfoFile.read(table)).isNull();
  }

  private File createTable(String folder, String name) throws Exception {
    File table = tempDir.resolve(folder).resolve(name).toFile();
    table.getParentFile().mkdirs();
    table.createNewFile();
    return table;
  }

  private static void write(File file, String content) throws Exception {
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
  }
}
