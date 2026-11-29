package de.mephisto.vpin.restclient.webhooks;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

public class WebhookSettings extends JsonSettings {
  private List<WebhookSet> sets = new ArrayList<>();

  public List<WebhookSet> getSets() {
    return sets;
  }

  public void setSets(List<WebhookSet> sets) {
    this.sets = sets;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.WEBHOOK_SETTINGS;
  }

  /**
   * Removes the set with the uuid of the given set. Names are not unique, so they are not used for matching.
   */
  public boolean remove(WebhookSet selectedItem) {
    boolean removed = false;
    Iterator<WebhookSet> iterator = sets.iterator();
    while (iterator.hasNext()) {
      WebhookSet next = iterator.next();
      if (Objects.equals(next.getUuid(), selectedItem.getUuid())) {
        iterator.remove();
        removed = true;
      }
    }
    return removed;
  }
}
