package de.mephisto.vpin.server.vr;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.stream.Collectors;

/**
 * The settings of the VPinballX.ini that belong to the VR mode: the VR settings and the graphics settings, which are
 * usually reduced for VR. All others (plugins, windows, inputs, sound, ...) are shared with the desktop.
 */
public class VRIniSettings {
  static final String VR_SECTION = "PlayerVR";
  /**
   * 0: always use VR, VPX asks to retry if there is no headset, 1: use VR if a headset is found, 2: never (default)
   */
  static final String VR_KEY = "AskToTurnOn";

  static final String PLAYER_SECTION = "Player";

  /**
   * The settings of the "VR Settings" and "Graphic Settings" pages of VPX 10.9 in the section [Player], without the ones
   * that only have an effect on the desktop (HDR, cabinet autofit) or are no matter of performance (ball images).
   */
  private static final Set<String> PLAYER_KEYS = Stream.of(
      //position of the cabinet and the player
      "LockbarWidth", "LockbarHeight", "ScreenPlayerX", "ScreenPlayerY",
      //frame rate and renderer
      "SyncMode", "MaxFramerate", "MaxPrerenderedFrames", "GfxBackend", "RenderingModeOverride",
      //quality
      "AAFactor", "MSAASamples", "FXAA", "Sharpen", "SSRefl", "PFReflection", "DisableAO", "DynamicAO", "ForceBloomOff",
      "ForceMotionBlurOff", "ForceAnisotropicFiltering", "CompressTextures", "MaxTexDimension", "AlphaRampAccuracy",
      "UseNVidiaAPI", "SoftwareVertexProcessing", "BallAntiStretch", "DisableLightingForBalls", "BallTrail", "BallTrailStrength"
  ).collect(Collectors.toCollection(() -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER)));

  private VRIniSettings() {
  }

  /**
   * AskToTurnOn is not included, it is set by the VR mode itself.
   */
  static boolean isVRSetting(@NonNull String section, @NonNull String key) {
    return VR_SECTION.equalsIgnoreCase(section) ? !VR_KEY.equalsIgnoreCase(key)
        : PLAYER_SECTION.equalsIgnoreCase(section) && PLAYER_KEYS.contains(key);
  }

  /**
   * @return the VR and graphics settings that have a value. The ones without a value must stay so: VPX has other default
   * values for VR than for the desktop.
   */
  @NonNull
  static Map<String, Map<String, String>> collect(@NonNull Map<String, Map<String, String>> sections) {
    Map<String, Map<String, String>> result = new LinkedHashMap<>();
    sections.forEach((section, values) -> values.forEach((key, value) -> {
      if (!value.isEmpty() && isVRSetting(section, key)) {
        result.computeIfAbsent(section, s -> new LinkedHashMap<>()).put(key, value);
      }
    }));
    return result;
  }

  /**
   * VPX writes numbers in its own format, e.g. "60.000000" for "60".
   */
  static boolean isSameValue(@Nullable String a, @Nullable String b) {
    if (a == null || b == null) {
      return a == b;
    }
    if (a.equals(b)) {
      return true;
    }
    try {
      return Math.abs(Double.parseDouble(a) - Double.parseDouble(b)) < 0.00001;
    }
    catch (NumberFormatException e) {
      return false;
    }
  }
}
