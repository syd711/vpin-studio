package de.mephisto.vpin.connectors.mania.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;

public class CabinetSettings {
  @JsonProperty("searchable")
  private boolean searchable = true;
  private List<InstalledTable> installedTables = new ArrayList<>();

  public List<InstalledTable> getInstalledTables() {
    return installedTables;
  }

  public void setInstalledTables(List<InstalledTable> installedTables) {
    this.installedTables = installedTables;
  }

  public boolean isSearchable() {
    return searchable;
  }

  public void setSearchable(boolean searchable) {
    this.searchable = searchable;
  }
}
