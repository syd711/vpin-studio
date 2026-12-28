package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.File;
import java.util.List;
import java.time.Instant;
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

  @Test
  void write_createsInfoFileNamedAfterTheFolder() throws Exception {
    File table = createTable("Twister (Sega 1996)", "Twister v1.1.vpx");

    File written = VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), "abc123", "v1");

    assertThat(written).isEqualTo(new File(table.getParentFile(), "Twister (Sega 1996).info"));
    VpxTableInfoFile info = VpxTableInfoFile.read(table);
    assertThat(info).isNotNull();
    assertThat(info.getTitle()).isEqualTo("Twister");
    assertThat(info.getAuthors()).containsExactly("Author A", "Author B");
    assertThat(info.getManufacturer()).isEqualTo("Sega");
    assertThat(info.getYear()).isEqualTo(1996);
    assertThat(info.getVpsId()).isEqualTo("abc123");
    assertThat(info.getIpdbId()).isEqualTo("2984");

    //unchanged: not written again
    assertThat(VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), "abc123", "v1")).isNull();
  }

  @Test
  void write_tableInGamesFolderIsNamedAfterTheTable() throws Exception {
    File table = createTable("Tables", "Twister.vpx");

    File written = VpxTableInfoFile.write(table, table.getParentFile(), tableDetails(), null, null);

    assertThat(written).isEqualTo(new File(table.getParentFile(), "Twister.info"));
  }

  @Test
  void write_updatesExistingFileAndKeepsOtherFields() throws Exception {
    File table = createTable("Twister (Sega 1996)", "Twister v1.1.vpx");
    File existing = new File(table.getParentFile(), "Twister v1.1.info");
    write(existing, "{\"Info\": {\"Title\": \"Old\", \"Description\": \"Desc\", \"VPSId\": \"keep\"}, \"User\": {\"Rating\": 8}}");

    File written = VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), null, null);

    assertThat(written).isEqualTo(existing);
    JsonNode json = new ObjectMapper().readTree(existing);
    assertThat(json.path("User").path("Rating").asInt()).isEqualTo(8);
    assertThat(json.path("Info").path("Description").asString()).isEqualTo("Desc");
    assertThat(json.path("Info").path("VPSId").asString()).isEqualTo("keep");
    assertThat(VpxTableInfoFile.read(table).getTitle()).isEqualTo("Twister");
  }

  @Test
  void write_keepsTagsForOtherFrontends() throws Exception {
    File table = createTable("Twister (Sega 1996)", "Twister v1.1.vpx");
    write(new File(table.getParentFile(), "Twister v1.1.info"), "{\"Info\": {\"Title\": \"Old\"}, \"User\": {\"Tags\": [\"a\"]}}");

    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), null, null);

    assertThat(VpxTableInfoFile.read(table).getTags()).containsExactly("a");
  }

  @Test
  void read_userAndVpxPart() throws Exception {
    File table = createTable("Twister (Sega 1996)", "Twister v1.1.vpx");
    File info = new File(table.getParentFile(), "Twister v1.1.info");
    write(info, "{\"Info\": {}, \"User\": {\"Rating\": 8, \"Favorite\": 1}, \"VPX\": {\"RunCount\": 3, \"RunTime\": 99, \"LastRun\": \"x\"}}");

    VpxTableInfoFile file = VpxTableInfoFile.read(table);
    assertThat(file.getRating()).isEqualTo(8);
    assertThat(file.isFavorite()).isTrue();
    assertThat(file.getRunCount()).isEqualTo(3);
    assertThat(file.getRunTime()).isEqualTo(99);
    assertThat(file.getLastRun()).isNull();

    write(info, "{\"Info\": {}, \"User\": {\"Favorite\": true}}");
    assertThat(VpxTableInfoFile.read(table).isFavorite()).isTrue();
    write(info, "{\"Info\": {}, \"User\": {\"Favorite\": false}}");
    assertThat(VpxTableInfoFile.read(table).isFavorite()).isFalse();
  }

  private static TableDetails tableDetails() {
    TableDetails details = new TableDetails();
    details.setGameDisplayName("Twister");
    details.setAuthor("Author A, Author B");
    details.setManufacturer("Sega");
    details.setGameYear(1996);
    details.setIPDBNum("2984");
    return details;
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

  @Test
  void removeVpsId_keepsOtherFields() throws Exception {
    File table = createTable("Twister (Sega 1996)", "Twister v1.1.vpx");
    File existing = new File(table.getParentFile(), "Twister (Sega 1996).info");
    write(existing, "{\"Info\": {\"Title\": \"Twister\", \"VPSId\": \"abc123\", \"VPSVersionId\": \"v1\", \"Version\": \"1.1\"}, \"User\": {\"Rating\": 8}, \"VPX\": {\"RunCount\": 3}}");

    assertThat(VpxTableInfoFile.removeVpsId(table)).isTrue();

    assertThat(new ObjectMapper().readTree(existing)).isEqualTo(new ObjectMapper().readTree(
        "{\"Info\": {\"Title\": \"Twister\", \"Version\": \"1.1\"}, \"User\": {\"Rating\": 8}, \"VPX\": {\"RunCount\": 3}}"));
  }

  @Test
  void removeVpsId_withoutVpsId_doesNotWrite() throws Exception {
    File table = createTable("Twister", "Twister.vpx");
    File infoFile = new File(table.getParentFile(), "Twister.info");
    assertThat(VpxTableInfoFile.removeVpsId(table)).isFalse();
    assertThat(infoFile).doesNotExist();

    for (String content : new String[]{"{\"Info\": {\"Title\": \"Twister\"}}", "{\"User\": {}}", "[]"}) {
      write(infoFile, content);
      assertThat(VpxTableInfoFile.removeVpsId(table)).isFalse();
      assertThat(infoFile).hasContent(content);
    }
  }

  @Test
  void write_vpsVersionId() throws Exception {
    File table = createTable("Twister", "Twister.vpx");
    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), "abc123", "v1");

    // unknown version or VPS table: kept
    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), "abc123", null);
    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), null, null);
    assertThat(VpxTableInfoFile.read(table).getVpsVersionId()).isEqualTo("v1");

    // another VPS table: the version does not belong to it
    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), "def456", null);
    assertThat(VpxTableInfoFile.read(table).getVpsId()).isEqualTo("def456");
    assertThat(VpxTableInfoFile.read(table).getVpsVersionId()).isNull();

    // linked without a version
    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), "def456", "v2");
    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), "def456", "");
    assertThat(VpxTableInfoFile.read(table).getVpsVersionId()).isNull();
  }

  @Test
  void isShared_onlyForAFileNamedAfterAFolderWithSeveralTables() throws Exception {
    File table = createTable("Twister", "Twister v1.vpx");
    assertThat(VpxTableInfoFile.isShared(table)).isFalse();
    write(new File(table.getParentFile(), "Twister.info"), "{\"Info\": {}}");
    assertThat(VpxTableInfoFile.isShared(table)).isFalse();

    File other = createTable("Twister", "Twister v2.vpx");
    assertThat(VpxTableInfoFile.isShared(table)).isTrue();

    write(new File(table.getParentFile(), "Twister v2.info"), "{\"Info\": {}}");
    assertThat(VpxTableInfoFile.isShared(other)).isFalse();
  }

  @Test
  void write_sharedFileOfAnotherTableIsKept() throws Exception {
    File first = createTable("Twister", "Twister v1.vpx");
    File folderInfo = new File(first.getParentFile(), "Twister.info");
    String content = "{\"Info\": {\"Title\": \"First\", \"VPSId\": \"abc123\", \"VPSVersionId\": \"v1\"}, \"User\": {\"Rating\": 8}, \"VPX\": {\"RunCount\": 3}}";
    write(folderInfo, content);
    File second = createTable("Twister", "Twister v2.vpx");

    File written = VpxTableInfoFile.write(second, tempDir.toFile(), tableDetails(), null, null);

    assertThat(written).isEqualTo(new File(first.getParentFile(), "Twister v2.info"));
    assertThat(folderInfo).hasContent(content);
    assertThat(VpxTableInfoFile.read(second).getTitle()).isEqualTo("Twister");
    // the values the table had so far, but not the version of an unknown table
    assertThat(VpxTableInfoFile.read(second).getRunCount()).isEqualTo(3);
    assertThat(VpxTableInfoFile.read(second).getVpsVersionId()).isNull();

    // the file of the folder belongs to the first table alone now
    assertThat(VpxTableInfoFile.isShared(first)).isFalse();
    assertThat(VpxTableInfoFile.write(first, tempDir.toFile(), tableDetails(), null, null)).isEqualTo(folderInfo);
  }

  @Test
  void createOwnFile_onlyForASharedFile() throws Exception {
    File first = createTable("Twister", "Twister v1.vpx");
    assertThat(VpxTableInfoFile.createOwnFile(first, null)).isFalse();
    write(new File(first.getParentFile(), "Twister.info"), "{\"Info\": {\"Title\": \"First\"}}");
    assertThat(VpxTableInfoFile.createOwnFile(first, null)).isFalse();

    File second = createTable("Twister", "Twister v2.vpx");
    File source = new File(createTable("Source", "Twister v2.vpx").getParentFile(), "Source.info");
    write(source, "{\"Info\": {\"Title\": \"Second\"}}");
    assertThat(VpxTableInfoFile.createOwnFile(second, source)).isTrue();
    assertThat(VpxTableInfoFile.read(second).getTitle()).isEqualTo("Second");
    assertThat(VpxTableInfoFile.read(first).getTitle()).isEqualTo("First");
    assertThat(VpxTableInfoFile.createOwnFile(second, source)).isFalse();

    File third = createTable("Twister", "Twister v3.vpx");
    assertThat(VpxTableInfoFile.createOwnFile(third, null)).isTrue();
    assertThat(VpxTableInfoFile.read(third)).isNull();
  }

  private static VpxTableInfoFile.FrontendData frontendData(List<String> tags, List<String> removedTags, Integer rating, Boolean favorite) {
    return new VpxTableInfoFile.FrontendData(tags, removedTags, rating, favorite, "Notes", 58, 11530, Instant.parse("2023-11-18T23:00:00.123Z"));
  }

  @Test
  void write_frontendDataFillsTheUserPart() throws Exception {
    File table = createTable("Twister", "Twister.vpx");
    File infoFile = VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), null, null, frontendData(List.of("a", "b"), List.of(), 8, true));

    JsonNode json = new ObjectMapper().readTree(infoFile);
    assertThat(json.path("Info").path("Description").asString()).isEqualTo("Notes");
    assertThat(json.path("User")).isEqualTo(new ObjectMapper().readTree("{\"Rating\": 8, \"Favorite\": true, \"Tags\": [\"a\", \"b\"],"
        + " \"StartCount\": 58, \"RunTime\": 11530, \"LastRun\": \"2023-11-18T23:00:00Z\"}"));
    assertThat(VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), null, null, frontendData(List.of("a", "b"), List.of(), 8, true))).isNull();
  }

  @Test
  void write_frontendDataKeepsTheValuesOfOtherFrontends() throws Exception {
    File table = createTable("Twister", "Twister.vpx");
    File infoFile = new File(table.getParentFile(), "Twister.info");
    write(infoFile, "{\"Info\": {\"Description\": \"Mine\"}, \"User\": {\"Rating\": 9, \"Favorite\": 1, \"Tags\": [\"VPX\", \"old\"],"
        + " \"StartCount\": 100, \"RunTime\": 1, \"LastRun\": \"2025-01-01T00:00:00Z\"}}");

    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), null, null, frontendData(List.of("a", "vpx"), List.of("Old"), null, null));

    JsonNode json = new ObjectMapper().readTree(infoFile);
    assertThat(json.path("Info").path("Description").asString()).isEqualTo("Mine");
    assertThat(json.path("User")).isEqualTo(new ObjectMapper().readTree("{\"Rating\": 9, \"Favorite\": 1, \"Tags\": [\"VPX\", \"a\"],"
        + " \"StartCount\": 100, \"RunTime\": 11530, \"LastRun\": \"2025-01-01T00:00:00Z\"}"));

    // removed in the frontend
    VpxTableInfoFile.write(table, tempDir.toFile(), tableDetails(), null, null, frontendData(List.of(), List.of("a", "VPX"), 0, false));
    VpxTableInfoFile info = VpxTableInfoFile.read(table);
    assertThat(info.getTags()).isEmpty();
    assertThat(info.getRating()).isZero();
    assertThat(info.isFavorite()).isFalse();
  }
}
