package de.mephisto.vpin.server.preferences;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PreferenceResourceMaskTest {

  @Test
  void maskSecret_onlyShowsTheLastCharacters() {
    String masked = PreferenceResource.maskSecret("MTIzNDU2Nzg5MDEyMzQ1Njc4.abcdef");
    assertTrue(masked.endsWith("cdef"));
    assertFalse(masked.contains("MTIz"));
  }

  @Test
  void maskSecret_keepsEmptyValues() {
    assertEquals("", PreferenceResource.maskSecret(""));
    assertNull(PreferenceResource.maskSecret(null));
  }

  @Test
  void maskSecret_revealsNothingOfShortValues() {
    assertEquals("••••••", PreferenceResource.maskSecret("abc"));
  }
}
