package de.mephisto.vpin.restclient.vr;

import java.util.Objects;

/**
 * A named set of VR files. The default profile always exists and has no name.
 */
public class VRProfile {
  public static final String DEFAULT_ID = "default";

  private String id = DEFAULT_ID;
  private String name;

  public VRProfile() {
  }

  public VRProfile(String id, String name) {
    this.id = id;
    this.name = name;
  }

  /**
   * @return the id, part of folder and file names. It does not change when the profile is renamed.
   */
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

  @Override
  public boolean equals(Object o) {
    return o instanceof VRProfile profile && Objects.equals(id, profile.id);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(id);
  }
}
