package de.mephisto.vpin.commons.fx.widgets;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class WidgetExternalPageControllerTest {

  @Test
  void normalizeUrl() {
    assertNull(WidgetExternalPageController.normalizeUrl(null));
    assertNull(WidgetExternalPageController.normalizeUrl("  "));
    assertEquals("https://iscored.info/x", WidgetExternalPageController.normalizeUrl("https://iscored.info/x"));
    assertEquals("HTTP://host/", WidgetExternalPageController.normalizeUrl(" HTTP://host/ "));
    assertEquals("https://iscored.info/x", WidgetExternalPageController.normalizeUrl("iscored.info/x"));
    assertEquals("https://localhost:8089/page", WidgetExternalPageController.normalizeUrl("localhost:8089/page"));
    assertEquals("about:blank", WidgetExternalPageController.normalizeUrl("about:blank"));
  }
}
