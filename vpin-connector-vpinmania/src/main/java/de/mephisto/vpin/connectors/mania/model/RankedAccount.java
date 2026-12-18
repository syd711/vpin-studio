package de.mephisto.vpin.connectors.mania.model;

import java.util.Objects;

public class RankedAccount {
  private long accountId;
  private String uuid;
  private String displayName;
  private int place1;
  private int place2;
  private int place3;
  private int points;
  private int ranking;

  public int getRanking() {
    return ranking;
  }

  public void setRanking(int ranking) {
    this.ranking = ranking;
  }

  public int getPoints() {
    return points;
  }

  public void setPoints(int points) {
    this.points = points;
  }

  public long getAccountId() {
    return accountId;
  }

  public void setAccountId(long accountId) {
    this.accountId = accountId;
  }

  public String getUuid() {
    return uuid;
  }

  public void setUuid(String uuid) {
    this.uuid = uuid;
  }

  public String getDisplayName() {
    return displayName;
  }

  public void setDisplayName(String displayName) {
    this.displayName = displayName;
  }

  public int getPlace1() {
    return place1;
  }

  public void setPlace1(int place1) {
    this.place1 = place1;
  }

  public int getPlace2() {
    return place2;
  }

  public void setPlace2(int place2) {
    this.place2 = place2;
  }

  public int getPlace3() {
    return place3;
  }

  public void setPlace3(int place3) {
    this.place3 = place3;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    RankedAccount that = (RankedAccount) o;
    return accountId == that.accountId && place1 == that.place1 && place2 == that.place2 && place3 == that.place3 && Objects.equals(uuid, that.uuid) && Objects.equals(displayName, that.displayName);
  }

  @Override
  public int hashCode() {
    return Objects.hash(accountId, uuid, displayName, place1, place2, place3);
  }
}
