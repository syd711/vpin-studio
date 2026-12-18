package de.mephisto.vpin.connectors.mania.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public class VpsTableId {
  @JsonProperty("Ids")
  private String ids;

  public String getIds() {
    return ids;
  }

  public void setIds(String ids) {
    this.ids = ids;
  }
}
