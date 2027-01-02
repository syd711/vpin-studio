package de.mephisto.vpin.server.vpx;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxLegacyInputTest {

  private static Map<String, Map<String, String>> player(String... keysAndValues) {
    Map<String, String> player = new HashMap<>();
    for (int i = 0; i < keysAndValues.length; i += 2) {
      player.put(keysAndValues[i].toLowerCase(), keysAndValues[i + 1]);
    }
    return Map.of("player", player);
  }

  /** the keys of a cabinet and the mappings that have been entered by hand for VPX 10.9 */
  @Test
  void convertsTheKeysOfACabinet() {
    Map<String, Map<String, String>> ini = player("LFlipKey", "42", "RFlipKey", "54", "StagedLFlipKey", "219", "StagedRFlipKey", "184",
        "LTiltKey", "44", "RTiltKey", "53", "CTiltKey", "57", "PlungerKey", "28", "AddCreditKey", "6", "AddCreditKey2", "5",
        "StartGameKey", "2", "MechTilt", "20", "RMagnaSave", "157", "LMagnaSave", "29", "ExitGameKey", "45", "DisableESC", "0",
        "LockbarKey", "35", "PauseKey", "25", "TweakKey", "88", "JoyCustom1Key", "200", "JoyCustom2Key", "208",
        "JoyCustom3Key", "203", "JoyCustom4Key", "205", "TiltSensCB", "0");

    VpxLegacyInput.Conversion conversion = VpxLegacyInput.convert(ini, ini);
    assertThat(conversion.values().get("Input")).containsOnly(
        Map.entry("Mapping.LeftStagedFlipper", "Key;227"), Map.entry("Mapping.RightStagedFlipper", "Key;230"),
        Map.entry("Mapping.Lockbar", "Key;11"), Map.entry("Mapping.ExitGame", "Key;27 | Key;41"),
        Map.entry("Mapping.Custom1", "Key;82"), Map.entry("Mapping.Custom2", "Key;81"),
        Map.entry("Mapping.Custom3", "Key;80"), Map.entry("Mapping.Custom4", "Key;79"));
    assertThat(conversion.values().get("Player")).containsOnly(Map.entry("SimulatedPlumb", "0"));
    assertThat(conversion.count()).isEqualTo(9);
    assertThat(conversion.preview().lines()).contains("LeftStagedFlipper: Left Win", "Lockbar: H", "ExitGame: X | Escape", "Custom1: Up");
  }

  @Test
  void keepsTheMappingsOfVpx109() {
    Map<String, Map<String, String>> current = Map.of(
        "input", Map.of("mapping.lockbar", "SDLJoy_PSC;3"), "player", Map.of("simulatedplumb", "1"));
    VpxLegacyInput.Conversion conversion = VpxLegacyInput.convert(player("LockbarKey", "35", "StartGameKey", "3", "TiltSensCB", "0"), current);
    assertThat(conversion.values()).containsOnly(Map.entry("Input", Map.of("Mapping.Start", "Key;31")));

    assertThat(VpxLegacyInput.convert(player("LockbarKey", "35"), current)).isNull();
  }

  @Test
  void ignoresDefaultsAndInvalidValues() {
    assertThat(VpxLegacyInput.convert(Map.of(), Map.of())).isNull();
    // the defaults of VPX 10.8, saved by its keys dialog
    Map<String, Map<String, String>> defaults = player("LFlipKey", "42", "StagedLFlipKey", "219", "JoyCustom1Key", "200", "TiltSensCB", "0");
    assertThat(VpxLegacyInput.convert(defaults, defaults)).isNull();
    Map<String, Map<String, String>> invalid = player("LockbarKey", "x", "StartGameKey", "0", "PauseKey", "-5", "PlungerKey", "4711");
    assertThat(VpxLegacyInput.convert(invalid, invalid)).isNull();
  }

  @Test
  void convertsTheExitKey() {
    assertThat(exit("ExitGameKey", "16")).isEqualTo("Key;20 | Key;41");
    assertThat(exit("DisableESC", "1")).isEqualTo("Key;20");
    assertThat(exit("ExitGameKey", "45", "DisableESC", "1")).isEqualTo("Key;27");
    Map<String, Map<String, String>> escape = player("ExitGameKey", "1");
    assertThat(VpxLegacyInput.convert(escape, escape)).isNull();
  }

  private static String exit(String... keysAndValues) {
    Map<String, Map<String, String>> ini = player(keysAndValues);
    return VpxLegacyInput.convert(ini, ini).values().get("Input").get("Mapping.ExitGame");
  }

  @Test
  void findsMissingSensors() {
    Map<String, Map<String, String>> legacy = player("PlungerAxis", "3", "LRAxis", "1");
    assertThat(VpxLegacyInput.isSensorMissing(legacy, legacy)).isTrue();
    assertThat(VpxLegacyInput.isSensorMissing(legacy, Map.of("input", Map.of("plungersensorcount", "1", "nudgesensorcount", "1")))).isFalse();
    assertThat(VpxLegacyInput.isSensorMissing(legacy, Map.of("input", Map.of("plungersensorcount", "1")))).isTrue();
    assertThat(VpxLegacyInput.isSensorMissing(player("PlungerAxis", "0", "LRAxis", "1", "PBWEnabled", "0"), Map.of())).isFalse();
  }
}
