package de.mephisto.vpin.server.directb2s;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ScreenResValueTest {

  @Test
  void parse() {
    assertEquals(1920, ScreenResValue.parse("1920", 3840));
    assertEquals(3840, ScreenResValue.parse("100%", 3840));
    assertEquals(480, ScreenResValue.parse(" 12.5 % ", 3840));
    assertEquals(-384, ScreenResValue.parse("-10%", 3840));
    assertEquals(0, ScreenResValue.parse("abc%", 3840));
    assertEquals(0, ScreenResValue.parse("", 3840));
    assertEquals(0, ScreenResValue.parse(null, 3840));
  }

  @Test
  void format_keepsPercentageOfUnchangedValue() {
    assertEquals("100%", ScreenResValue.format(3840, "100%", 3840));
    assertEquals("1920", ScreenResValue.format(1920, "100%", 3840));
    assertEquals("1920", ScreenResValue.format(1920, "3840", 3840));
    assertEquals("1920", ScreenResValue.format(1920, null, 3840));
    // unknown screens, the value was read as 0
    assertEquals("100%", ScreenResValue.format(0, "100%", 0));
  }
}
