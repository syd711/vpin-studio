package de.mephisto.vpin.restclient.vpmu;

/**
 * A software file that has been uploaded for the creation of a ROM. The server deletes it afterwards.
 */
public class VpmuUpload {
  private String id;
  private String name;

  public VpmuUpload() {
  }

  public VpmuUpload(String id, String name) {
    this.id = id;
    this.name = name;
  }

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }
}
