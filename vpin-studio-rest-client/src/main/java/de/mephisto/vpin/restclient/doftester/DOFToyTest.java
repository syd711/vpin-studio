package de.mephisto.vpin.restclient.doftester;

public class DOFToyTest {
  private String toyName;
  private int durationMs;

  public DOFToyTest() {
  }

  public DOFToyTest(String toyName, int durationMs) {
    this.toyName = toyName;
    this.durationMs = durationMs;
  }

  public String getToyName() {
    return toyName;
  }

  public void setToyName(String toyName) {
    this.toyName = toyName;
  }

  public int getDurationMs() {
    return durationMs;
  }

  public void setDurationMs(int durationMs) {
    this.durationMs = durationMs;
  }
}
