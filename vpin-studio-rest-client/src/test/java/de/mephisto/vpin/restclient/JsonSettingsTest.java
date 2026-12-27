package de.mephisto.vpin.restclient;

import de.mephisto.vpin.restclient.frontend.pinbally.PinballYSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class JsonSettingsTest {

  @Test
  public void testDefaultsWithoutValidJson() throws Exception {
    String defaults = new PinballYSettings().toJson();
    for (String json : new String[]{null, "", " ", "null", "{broken"}) {
      assertEquals(defaults, JsonSettings.fromJson(PinballYSettings.class, json).toJson(), "json: " + json);
    }
  }

  @Test
  public void testRoundTrip() throws Exception {
    String json = new PinballYSettings().toJson();
    assertEquals(json, JsonSettings.fromJson(PinballYSettings.class, json).toJson());
  }
}
