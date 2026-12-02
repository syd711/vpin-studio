package de.mephisto.vpin.restclient.vpxz.models;

import java.util.ArrayList;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * http://192.168.178.177:2112/download?q=10.8%2Ftables.json
 */
public class Tables {
  private int tableCount = 0;
  private List<Table> tables = new ArrayList<>();

  public int getTableCount() {
    return tableCount;
  }

  public void setTableCount(int tableCount) {
    this.tableCount = tableCount;
  }

  public List<Table> getTables() {
    return tables;
  }

  public void setTables(List<Table> tables) {
    this.tables = tables;
  }

  /**
   * A .vpxz file is installed into a folder named like the .vpxz file (without extension),
   * so the installation is found by that folder, not by the table name which comes from the .vpx file.
   */
  @JsonIgnore
  public Optional<Table> findByVpxzFilename(@Nullable String vpxzFilename) {
    if (vpxzFilename == null || tables == null) {
      return Optional.empty();
    }
    String folder = FilenameUtils.getBaseName(vpxzFilename);
    Optional<Table> byFolder = tables.stream().filter(t -> folder.equalsIgnoreCase(t.getFolder())).findFirst();
    if (byFolder.isPresent()) {
      return byFolder;
    }
    // tables located directly in the tables folder
    return tables.stream().filter(t -> t.getFolder() == null && folder.equalsIgnoreCase(t.getName())).findFirst();
  }

  @JsonIgnore
  public Optional<Table> findByUuid(@Nullable String uuid) {
    if (uuid == null || tables == null) {
      return Optional.empty();
    }
    return tables.stream().filter(t -> uuid.equalsIgnoreCase(t.getUuid())).findFirst();
  }
}
