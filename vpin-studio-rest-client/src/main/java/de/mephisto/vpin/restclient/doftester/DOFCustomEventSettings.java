package de.mephisto.vpin.restclient.doftester;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

import java.util.ArrayList;
import java.util.List;

/**
 * The custom DOF events of the DOF tester, stored apart from {@link DOFTesterSettings}, because the toy rows save
 * those settings on every duration change.
 */
public class DOFCustomEventSettings extends JsonSettings {
  private List<DOFCustomEvent> events = new ArrayList<>();

  public List<DOFCustomEvent> getEvents() {
    return events;
  }

  public void setEvents(List<DOFCustomEvent> events) {
    this.events = events;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.DOF_CUSTOM_EVENT_SETTINGS;
  }
}
