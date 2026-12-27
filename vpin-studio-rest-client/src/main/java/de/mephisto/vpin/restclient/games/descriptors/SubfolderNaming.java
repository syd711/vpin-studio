package de.mephisto.vpin.restclient.games.descriptors;

public enum SubfolderNaming {
  TABLE_NAME("Table Name"),
  TABLE_DISPLAY_NAME("Table Display Name"),
  TABLE_FILENAME("Table Filename"),
  /**
   * The name of the VPS entry the table is linked with, e.g. "Twister (Sega 1996)". Tables without one use their filename.
   */
  VPS_NAME("VPS Name");

  private final String label;

  SubfolderNaming(String label) {
    this.label = label;
  }

  public String getLabel() {
    return label;
  }

  @Override
  public String toString() {
    return label;
  }
}
