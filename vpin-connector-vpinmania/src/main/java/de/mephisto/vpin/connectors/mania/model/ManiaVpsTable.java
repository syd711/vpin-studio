package de.mephisto.vpin.connectors.mania.model;

import java.util.Objects;

public class ManiaVpsTable {
  private long id;
  private String vpsTableId;
  private String vpsVersionId;
  private long scored;
  private double rating;
  private int ratingCount;
  private double oldRating;
  private long playedCount;

  public long getPlayedCount() {
    return playedCount;
  }

  public void setPlayedCount(long playedCount) {
    this.playedCount = playedCount;
  }

  public double getRating() {
    return rating;
  }

  public void setRating(double rating) {
    this.rating = rating;
  }

  public double getOldRating() {
    return oldRating;
  }

  public void setOldRating(double oldRating) {
    this.oldRating = oldRating;
  }

  public int getRatingCount() {
    return ratingCount;
  }

  public void setRatingCount(int ratingCount) {
    this.ratingCount = ratingCount;
  }

  public long getId() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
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

  public long getScored() {
    return scored;
  }

  public void setScored(long scored) {
    this.scored = scored;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    ManiaVpsTable that = (ManiaVpsTable) o;
    return id == that.id && Objects.equals(vpsTableId, that.vpsTableId) && Objects.equals(vpsVersionId, that.vpsVersionId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, vpsTableId, vpsVersionId);
  }
}
