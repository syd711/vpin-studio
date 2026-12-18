package de.mephisto.vpin.connectors.mania.model;

public class InstalledTable {
  private String vpsTableId;
  private String vpsVersionId;
  private int rating;

  public int getRating() {
    return rating;
  }

  public void setRating(int rating) {
    this.rating = rating;
  }

  public String getVpsTableId() {
    return vpsTableId;
  }

  public void setVpsTableId(String vpsTableId) {
    this.vpsTableId = vpsTableId;
  }

  public String getVpsVersionId() {
    return vpsVersionId;
  }

  public void setVpsVersionId(String vpsVersionId) {
    this.vpsVersionId = vpsVersionId;
  }
}
