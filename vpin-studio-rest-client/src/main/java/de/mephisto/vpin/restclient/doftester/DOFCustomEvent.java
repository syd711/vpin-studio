package de.mephisto.vpin.restclient.doftester;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.UUID;

/**
 * A DOF trigger that is fired for a VPin Studio server event.
 */
public class DOFCustomEvent {
  private String id = UUID.randomUUID().toString();
  private String name;
  private boolean enabled = true;
  private ServerEventType eventType;
  /**
   * The table the event is limited to, -1 for all tables. Only used if the event type supports tables.
   */
  private int gameId = -1;
  /**
   * The ROM name of the DOF config the trigger is sent with, empty to use the ROM of the table.
   */
  private String romName;
  /**
   * The table elements to set, e.g. "E900", "S24" or "W49+W50".
   */
  private String trigger;
  private int durationMs = DOFTesterSettings.DEFAULT_DURATION;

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

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public ServerEventType getEventType() {
    return eventType;
  }

  public void setEventType(ServerEventType eventType) {
    this.eventType = eventType;
  }

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public String getRomName() {
    return romName;
  }

  public void setRomName(String romName) {
    this.romName = romName;
  }

  public String getTrigger() {
    return trigger;
  }

  public void setTrigger(String trigger) {
    this.trigger = trigger;
  }

  public int getDurationMs() {
    return durationMs;
  }

  public void setDurationMs(int durationMs) {
    this.durationMs = durationMs;
  }

  /**
   * @return the table the event is limited to, -1 if it applies to all tables
   */
  @JsonIgnore
  public int getEffectiveGameId() {
    return eventType != null && eventType.isTableSupported() ? gameId : -1;
  }

  @Override
  public String toString() {
    return "DOFCustomEvent '" + name + "' (" + eventType + ", " + trigger + ")";
  }
}
