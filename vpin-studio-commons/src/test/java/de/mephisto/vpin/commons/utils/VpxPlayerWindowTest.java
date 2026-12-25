package de.mephisto.vpin.commons.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class VpxPlayerWindowTest {

  @Test
  public void testPlayerTitle() {
    assertTrue(VpxPlayerWindow.isPlayerWindow("Visual Pinball Player", "VPPlayer"));
    assertTrue(VpxPlayerWindow.isPlayerWindow("Visual Pinball Player", "SDL_app"));
  }

  @Test
  public void testTableFileNameTitle() {
    assertTrue(VpxPlayerWindow.isPlayerWindow("The Mandalorian (Stern 2021).vpx - Visual Pinball", "VPPlayer"));
    assertTrue(VpxPlayerWindow.isPlayerWindow("Table.vpx [READ ONLY]* - Visual Pinball", "VPPlayer"));
  }

  @Test
  public void testVRWindow() {
    assertTrue(VpxPlayerWindow.isPlayerWindow("Visual Pinball Desktop Display", "VPPlayer"));
    assertTrue(VpxPlayerWindow.isPlayerWindow("Visual Pinball VR Preview", "VPPlayer"));
  }

  @Test
  public void testOtherWindows() {
    //the editor has the same title as the player
    assertFalse(VpxPlayerWindow.isPlayerWindow("The Mandalorian (Stern 2021).vpx - Visual Pinball", "VPinball"));
    assertFalse(VpxPlayerWindow.isPlayerWindow("Visual Pinball", "VPinball"));
    assertFalse(VpxPlayerWindow.isPlayerWindow("Visual Pinball Score View", "VPPlayer"));
    assertFalse(VpxPlayerWindow.isPlayerWindow("", "VPPlayer"));
  }
}
