package de.mephisto.vpin.restclient.doftester;

import java.util.ArrayList;
import java.util.List;

public class DOFToy {
  private String name;
  private String event;
  private List<String> alsoTriggered = new ArrayList<>();

  public DOFToy() {
  }

  public DOFToy(String name, String event, List<String> alsoTriggered) {
    this.name = name;
    this.event = event;
    this.alsoTriggered = alsoTriggered;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  /**
   * The table event the toy is tested with, null if it can't be tested.
   */
  public String getEvent() {
    return event;
  }

  public void setEvent(String event) {
    this.event = event;
  }

  /**
   * The names of the other toys that react to the same event.
   */
  public List<String> getAlsoTriggered() {
    return alsoTriggered;
  }

  public void setAlsoTriggered(List<String> alsoTriggered) {
    this.alsoTriggered = alsoTriggered;
  }
}
