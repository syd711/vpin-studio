package de.mephisto.vpin.commons.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class WidgetFactoryIconTest {

  @Test
  void onlyAsciiCharactersHaveAnIcon() {
    assertEquals("mdi2a-alpha-w-circle", WidgetFactory.determineIconLiteral("woz"));
    assertEquals("mdi2n-numeric-3-circle", WidgetFactory.determineIconLiteral("3 balls"));
    assertEquals("mdi2v-view-list", WidgetFactory.determineIconLiteral("\u00e4rger"));
    assertEquals("mdi2v-view-list", WidgetFactory.determineIconLiteral("\u0438\u0433\u0440\u044b"));
    assertEquals("mdi2v-view-list", WidgetFactory.determineIconLiteral("\u0663"));
  }
}
