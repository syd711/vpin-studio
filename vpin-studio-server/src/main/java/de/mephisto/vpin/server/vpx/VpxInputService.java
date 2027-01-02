package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.VpxBuild;
import de.mephisto.vpin.restclient.vpx.VpxPauseKey;
import de.mephisto.vpin.restclient.vpx.VpxPauseMenuCheck;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The key bindings of VPX. It only reads them from the VPinballX.ini, never from the ini of a table
 * (vpinball {@code Player::Player}: {@code m_pininput(this, GetAppSettings())}).
 */
@Service
public class VpxInputService {
  private static final int DIK_ESCAPE = 0x01;
  private static final int DIK_Q = 0x10;

  /** the first build that does not pause anymore when it loses the focus */
  private static final int NO_FOCUS_PAUSE_BUILD = 7447;
  private static final String EXCLUSIVE_FULLSCREEN = "2";

  /** the table launch may be reported after VPX has been started */
  private static final Duration LAUNCH_TOLERANCE = Duration.ofMinutes(2);

  /**
   * DirectInput codes by SDL scan code, see {@code sdlScanCodeToDIK} in vpinball {@code ScanCodes.h}. 0 = no code.
   */
  private static final int[] SDL_TO_DIK = {
      0, 0, 0, 0,
      // 4: A - Z
      0x1E, 0x30, 0x2E, 0x20, 0x12, 0x21, 0x22, 0x23, 0x17, 0x24, 0x25, 0x26, 0x32,
      0x31, 0x18, 0x19, 0x10, 0x13, 0x1F, 0x14, 0x16, 0x2F, 0x11, 0x2D, 0x15, 0x2C,
      // 30: 1 - 0
      0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B,
      // 40: return, escape, backspace, tab, space
      0x1C, 0x01, 0x0E, 0x0F, 0x39,
      // 45: - = [ ] \ # ; ' ` , . / caps lock
      0x0C, 0x0D, 0x1A, 0x1B, 0x2B, 0x2B, 0x27, 0x28, 0x29, 0x33, 0x34, 0x35, 0x3A,
      // 58: F1 - F12
      0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x40, 0x41, 0x42, 0x43, 0x44, 0x57, 0x58,
      // 70: print, scroll lock, pause, insert, home, page up, delete, end, page down, right, left, down, up
      0xB7, 0x46, 0xC5, 0xD2, 0xC7, 0xC9, 0xD3, 0xCF, 0xD1, 0xCD, 0xCB, 0xD0, 0xC8,
      // 83: num lock, numpad / * - + enter 1 - 9 0 .
      0x45, 0xB5, 0x37, 0x4A, 0x4E, 0x9C, 0x4F, 0x50, 0x51, 0x4B, 0x4C, 0x4D, 0x47, 0x48, 0x49, 0x52, 0x53,
      // 100: < > |, menu, power, numpad =, F13 - F15
      0x56, 0xDD, 0xDE, 0x8D, 0x64, 0x65, 0x66
  };
  private static final int SDL_LCTRL = 224;
  /** left ctrl, shift, alt, win, right ctrl, shift, alt, win */
  private static final int[] SDL_MODIFIERS_TO_DIK = {0x1D, 0x2A, 0x38, 0xDB, 0x9D, 0x36, 0xB8, 0xDC};

  @Autowired
  private VpxSettingsService vpxSettingsService;

  /**
   * @param game    the running table, null if unknown
   * @param started the time the table has been launched, null if unknown
   */
  @NonNull
  public VpxPauseKey getPauseKey(@Nullable Game game, @Nullable OffsetDateTime started) {
    VpxPauseKey result = new VpxPauseKey();
    GameEmulator emulator = getVpxEmulator(game);
    if (emulator != null) {
      result.setScanCodes(getPauseScanCodes(emulator));
      result.setPaused(isPaused(emulator, started));
    }
    return result;
  }

  /**
   * @return true if "Q" exits the running table, which is the default up to VPX 10.8, newer versions use escape
   */
  public boolean isExitedWithQ(@Nullable Game game) {
    GameEmulator emulator = getVpxEmulator(game);
    if (emulator == null) {
      return true;
    }
    return getBindings(emulator, "exitgame", DIK_ESCAPE, "exitgamekey", DIK_Q).contains(List.of(DIK_Q));
  }

  /**
   * @param emulators the VPX emulators
   * @return true if the VPX that is running shows its own frontend instead of a table, false if the log does not tell it
   */
  public boolean isFrontendShown(@NonNull List<GameEmulator> emulators) {
    return emulators.stream().flatMap(e -> vpxSettingsService.getLogFiles(e).stream()).distinct().filter(File::isFile)
        .max(Comparator.comparingLong(File::lastModified)).filter(log -> VpxTableLog.isFrontendShown(log)).isPresent();
  }

  /**
   * @param emulators the VPX emulators to check
   */
  @NonNull
  public VpxPauseMenuCheck checkPauseMenu(@NonNull List<GameEmulator> emulators) {
    VpxPauseMenuCheck check = new VpxPauseMenuCheck();
    for (GameEmulator emulator : emulators) {
      if (getPauseScanCodes(emulator).isEmpty()) {
        check.getWithoutPauseKey().add(emulator.getName());
      }
      if (isRunningWithoutFocus(emulator.getEmulatorVersion())) {
        check.getWithoutFocusPause().add(emulator.getName());
      }
      if (isExclusiveFullscreen(emulator)) {
        check.getExclusiveFullscreen().add(emulator.getName());
      }
    }
    return check;
  }

  @Nullable
  private static GameEmulator getVpxEmulator(@Nullable Game game) {
    GameEmulator emulator = game != null ? game.getEmulator() : null;
    return emulator != null && emulator.isVpxEmulator() ? emulator : null;
  }

  /**
   * @return the binding with the fewest keys, empty if the pause action is only assigned to other devices
   */
  @NonNull
  private List<Integer> getPauseScanCodes(@NonNull GameEmulator emulator) {
    return getBindings(emulator, "pause", VpxPauseKey.DEFAULT_SCAN_CODE, "pausekey", VpxPauseKey.DEFAULT_SCAN_CODE).stream()
        .min(Comparator.comparingInt(List::size)).orElse(List.of());
  }

  /**
   * Newer builds have {@code [Input] Mapping.<action>}, older ones {@code [Player] <action>Key} with a DirectInput code.
   * The change came with a build of 10.8.1, so the version does not tell which one is used.
   *
   * @return the bindings that only consist of keyboard keys, as DirectInput codes
   */
  @NonNull
  private List<List<Integer>> getBindings(@NonNull GameEmulator emulator, @NonNull String action, int defaultCode,
                                          @NonNull String legacyKey, int legacyDefaultCode) {
    Map<String, Map<String, String>> values = vpxSettingsService.getCachedIniValues(emulator);
    Map<String, String> input = values.getOrDefault("input", Map.of());
    if (EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion()) || input.keySet().stream().anyMatch(k -> k.startsWith("mapping."))) {
      // VPX uses its default for a blank mapping too
      String mapping = input.get("mapping." + action);
      return mapping == null ? List.of(List.of(defaultCode)) : parseMapping(mapping);
    }
    int code = parseInt(values.getOrDefault("player", Map.of()).get(legacyKey), legacyDefaultCode);
    return code > 0 && code <= 0xFF ? List.of(List.of(code)) : List.of();
  }

  /**
   * Alternatives are separated by "|", the buttons of one by "&amp;", e.g. {@code Key;19 | SDLJoy_PSC;3 & SDLJoy_PSC;4}
   * (vpinball {@code InputAction::ParseMappingString}).
   */
  @NonNull
  static List<List<Integer>> parseMapping(@NonNull String mapping) {
    List<List<Integer>> bindings = new ArrayList<>();
    for (String binding : mapping.split("\\|")) {
      List<Integer> codes = new ArrayList<>();
      for (String button : binding.split("&")) {
        String[] parts = button.split(";");
        int code = parts.length >= 2 && "Key".equals(parts[0].strip()) ? toDirectInputCode(parseInt(parts[1], 0)) : 0;
        if (code == 0) {
          codes.clear();
          break;
        }
        codes.add(code);
      }
      if (!codes.isEmpty()) {
        bindings.add(List.copyOf(codes));
      }
    }
    return bindings;
  }

  private static int toDirectInputCode(int sdlCode) {
    if (sdlCode >= 0 && sdlCode < SDL_TO_DIK.length) {
      return SDL_TO_DIK[sdlCode];
    }
    int modifier = sdlCode - SDL_LCTRL;
    return modifier >= 0 && modifier < SDL_MODIFIERS_TO_DIK.length ? SDL_MODIFIERS_TO_DIK[modifier] : 0;
  }

  /**
   * @return the SDL scan code of a DirectInput code, 0 if there is none
   */
  static int toSdlCode(int directInputCode) {
    if (directInputCode <= 0) {
      return 0;
    }
    for (int i = 0; i < SDL_TO_DIK.length; i++) {
      if (SDL_TO_DIK[i] == directInputCode) {
        return i;
      }
    }
    for (int i = 0; i < SDL_MODIFIERS_TO_DIK.length; i++) {
      if (SDL_MODIFIERS_TO_DIK[i] == directInputCode) {
        return SDL_LCTRL + i;
      }
    }
    return 0;
  }

  private static int parseInt(@Nullable String value, int defaultValue) {
    try {
      return value == null ? defaultValue : Integer.parseInt(value.strip());
    }
    catch (NumberFormatException e) {
      return defaultValue;
    }
  }

  /**
   * @return null if the log does not tell it: it is disabled, or the VPX version does not log it
   */
  @Nullable
  private Boolean isPaused(@NonNull GameEmulator emulator, @Nullable OffsetDateTime started) {
    File log = vpxSettingsService.getLogFiles(emulator).stream().filter(File::isFile)
        .max(Comparator.comparingLong(File::lastModified)).orElse(null);
    // the log of an older session, e.g. because it has been disabled since then
    if (log == null || (started != null && log.lastModified() < started.minus(LAUNCH_TOLERANCE).toInstant().toEpochMilli())) {
      return null;
    }
    return VpxTableLog.readPaused(log);
  }

  static boolean isRunningWithoutFocus(@Nullable String version) {
    if (!EmulatorVersion.isVpx109CommandLine(version)) {
      return false;
    }
    String[] parts = version.split("\\.");
    // later minor versions may count their builds differently
    return !version.startsWith("10.9.") || (parts.length > 3 && parseInt(parts[3], 0) >= NO_FOCUS_PAUSE_BUILD);
  }

  /**
   * Only the OpenGL and DirectX 9 builds of VPX 10.9 have this mode, the BGFX ones open a borderless window instead.
   */
  private boolean isExclusiveFullscreen(@NonNull GameEmulator emulator) {
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())
        || !EXCLUSIVE_FULLSCREEN.equals(vpxSettingsService.getCachedIniValues(emulator).getOrDefault("player", Map.of()).get("playfieldfullscreen"))) {
      return false;
    }
    VpxBuild build = getBuild(emulator);
    return build != null && switch (build) {
      case GL_X64, GL_X86, DX9_X64, DX9_X86 -> true;
      case BGFX_X64, LEGACY_BGFX_X64, LEGACY_BGFX_X86 -> false;
    };
  }

  @Nullable
  VpxBuild getBuild(@NonNull GameEmulator emulator) {
    return EmulatorVersion.resolveBuild(emulator);
  }
}
