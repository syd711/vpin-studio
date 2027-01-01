package de.mephisto.vpin.server.frontend;

import de.mephisto.vpin.commons.MonitorInfoUtil;
import de.mephisto.vpin.commons.utils.VpxPlayerWindow;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import de.mephisto.vpin.restclient.frontend.DisplayArea;
import de.mephisto.vpin.restclient.frontend.DisplayEditing;
import de.mephisto.vpin.restclient.frontend.DisplayUpdate;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.FrontendScreenSummary;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import org.apache.commons.configuration2.Configuration;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Objects;

import static de.mephisto.vpin.server.directb2s.BackglassService.parseIntSafe;


/**
 * Add a uniform way to access to screen dimensions, abstracting the source of the information
 * <p>
 * playfield : %appdata%/vpinballX/VpinballX.ini, can be fullscreen or windowed with specific dimensions
 * backglass: screenres.txt or %appdata%/vpinballX/VpinballX.ini whenstudio will support standalone mode
 * dmd : from freezy or registry
 * full dmd: screenres.txt if B2SDMD activated else existing frontend service
 * all others (Topper, help, ...) from FrontendService
 */
@Service
public class VPinScreenService implements InitializingBean {

  private final static Logger LOG = LoggerFactory.getLogger(VPinScreenService.class);

  @Autowired
  private VPXService vpxService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Lazy
  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private MessageSource messageSource;

  /**
   * Wether to read the VPX playfield data or not
   */
  private final static boolean USE_VPX_PLAYFIELD = false;

  //---------------------------------------------------

  public FrontendPlayerDisplay getScreenDisplay(VPinScreen screen) {
      return switch (screen) {
          case PlayField -> firstDefined(screen, getVpxDisplays(false), getFrontendDisplays(false));
          case BackGlass ->
                  firstDefined(screen, getVpxDisplays(false), getScreenResDisplays(), getFrontendDisplays(false));
          case Menu -> firstDefined(screen, getVpxDisplays(false), getScreenResDisplays(), getFrontendDisplays(false));
          default -> firstDefined(screen, getFrontendDisplays(false));
      };
  }

  /**
   * @return the display of the screen for any table, see {@link #getRecordingScreenDisplay(VPinScreen, Game)}
   */
  @Nullable
  public FrontendPlayerDisplay getRecordingScreenDisplay(VPinScreen screen) {
    return getRecordingScreenDisplay(screen, null);
  }

  /**
   * @param game the table to record, null if it is not known yet (preview, selection of the screens): in Standalone mode,
   *             the windows of all enabled VPX emulators are used then, the ones of VPX 10.9 first
   * @return null if the screen can not be recorded
   */
  @Nullable
  public FrontendPlayerDisplay getRecordingScreenDisplay(VPinScreen screen, @Nullable Game game) {
    if (!FrontendType.Standalone.equals(systemService.getFrontendType())) {
      return firstDefined(screen, Collections.emptyList(), getFrontendDisplays(false));
    }
    if (game != null) {
      return getStandaloneDisplay(screen, game.getEmulator(), game);
    }
    List<GameEmulator> emulators = getEnabledVpxEmulators().stream()
        .sorted(Comparator.comparing((GameEmulator e) -> !EmulatorVersion.isVpx109CommandLine(e.getEmulatorVersion())).thenComparing(GameEmulator::getId))
        .toList();
    if (emulators.isEmpty()) {
      return getStandaloneRecordingDisplay(screen, getScreenResDisplays());
    }
    return emulators.stream().map(e -> getStandaloneDisplay(screen, e, null)).filter(Objects::nonNull).findFirst().orElse(null);
  }

  /**
   * @return the score view window VPX 10.9 opens for the table according to its settings, null if it has none
   */
  @Nullable
  public FrontendPlayerDisplay getScoreViewWindow(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    return emulator == null ? null
        : toVpxDisplay(VPinScreen.DMD, emulator.getEmulatorVersion(), getWindowValues(VPinScreen.DMD, emulator, game), systemService.getMonitorInfos());
  }

  /**
   * @return the screen as configured in the frontend, null if there is none, e.g. in Standalone mode
   */
  @Nullable
  public FrontendPlayerDisplay getFrontendDisplay(@NonNull VPinScreen screen) {
    return FrontendPlayerDisplay.valueOfScreen(getFrontendDisplays(false), screen);
  }

  /**
   * There are no frontend displays in Standalone mode: the windows of VPX 10.9, otherwise (VPX 10.8, other emulators,
   * the B2S server) playfield, backglass and full DMD from the screenres.txt of B2S.
   *
   * @return null if there is no display for the screen, e.g. because the window is disabled or embedded in the playfield
   */
  @Nullable
  private FrontendPlayerDisplay getStandaloneDisplay(@NonNull VPinScreen screen, @Nullable GameEmulator emulator, @Nullable Game game) {
    if (emulator != null && emulator.isVpxEmulator()) {
      FrontendPlayerDisplay display = toVpxDisplay(screen, emulator.getEmulatorVersion(), getWindowValues(screen, emulator, game), systemService.getMonitorInfos());
      if (display != null) {
        LOG.debug("Using the window of VPinballX.ini for the recording of {}: {}", screen, display);
        return display;
      }
    }
    return getScreenResFallback(screen, emulator, game);
  }

  /**
   * VPX 10.9 creates the playfield window from the VPinballX.ini only, the other windows from the table settings
   * (vpinball {@code Player::SetupAncillaryOutputs}).
   */
  @NonNull
  private Map<String, Map<String, String>> getWindowValues(@NonNull VPinScreen screen, @NonNull GameEmulator emulator, @Nullable Game game) {
    Map<String, Map<String, String>> values = vpxSettingsService.getCachedIniValues(emulator);
    return VPinScreen.PlayField.equals(screen) ? values : VpxSettingsService.mergeTableIniValues(values, game);
  }

  /**
   * The B2S plugin of VPX 10.9 does not read the screenres.txt, the area in it shows something else then.
   */
  @Nullable
  private FrontendPlayerDisplay getScreenResFallback(@NonNull VPinScreen screen, @Nullable GameEmulator emulator, @Nullable Game game) {
    if (emulator != null && backglassService.isB2SPluginUsed(emulator.getId(), game)) {
      return null;
    }
    return getStandaloneRecordingDisplay(screen, getScreenResDisplays());
  }

  /**
   * The area to capture while the table is running. In Standalone mode, the windows VPX 10.9 has really opened are used:
   * a window is only visible if the table draws something on it, and the OpenGL and DirectX 9 builds embed all of them
   * in the playfield.
   *
   * @param display the display from the settings, see {@link #getRecordingScreenDisplay(VPinScreen, Game)}
   * @return null if there is nothing to capture for the screen (yet)
   */
  @Nullable
  public FrontendPlayerDisplay getCaptureDisplay(@NonNull Game game, @NonNull FrontendPlayerDisplay display) {
    GameEmulator emulator = game.getEmulator();
    if (!OSUtil.isWindows() || !FrontendType.Standalone.equals(systemService.getFrontendType())
        || emulator == null || !emulator.isVpxEmulator() || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      return display;
    }
    Rectangle window = getVpxWindowBounds(display.getScreen());
    if (window != null) {
      return toCaptureDisplay(display, window);
    }
    return VPinScreen.PlayField.equals(display.getScreen()) ? display : getScreenResFallback(display.getScreen(), emulator, game);
  }

  /**
   * The area to show something on the screen while the table is running, e.g. a tutorial of the pause menu. There are no
   * frontend displays in Standalone mode, so the open windows of VPX 10.9 are used, or their settings if they are not open.
   *
   * @return null if the table does not use the screen
   */
  @Nullable
  public FrontendPlayerDisplay getRunningGameDisplay(@NonNull VPinScreen screen, @Nullable Game game) {
    if (game == null || !FrontendType.Standalone.equals(systemService.getFrontendType())) {
      return getScreenDisplay(screen);
    }
    FrontendPlayerDisplay display = getRecordingScreenDisplay(screen, game);
    FrontendPlayerDisplay window = display != null ? getCaptureDisplay(game, display) : null;
    return window != null ? window : display;
  }

  @Nullable
  Rectangle getVpxWindowBounds(@NonNull VPinScreen screen) {
    return switch (screen) {
      case PlayField -> VpxPlayerWindow.getBounds();
      case BackGlass -> VpxPlayerWindow.getBounds(VpxPlayerWindow.BACKGLASS_TITLE);
      case DMD -> VpxPlayerWindow.getBounds(VpxPlayerWindow.SCORE_VIEW_TITLE);
      case Topper -> VpxPlayerWindow.getBounds(VpxPlayerWindow.TOPPER_TITLE);
      default -> null;
    };
  }

  @NonNull
  private static FrontendPlayerDisplay toCaptureDisplay(@NonNull FrontendPlayerDisplay display, @NonNull Rectangle window) {
    FrontendPlayerDisplay result = new FrontendPlayerDisplay(display.getScreen());
    result.setName(display.getName());
    result.setMonitor(display.getMonitor());
    result.setInverted(display.isInverted());
    result.setContentRotation(display.getContentRotation());
    result.setX(window.x);
    result.setY(window.y);
    result.setWidth(window.width);
    result.setHeight(window.height);
    return result;
  }

  /**
   * @param values the lower case sections of the VPinballX.ini with their lower case keys
   */
  @Nullable
  private static FrontendPlayerDisplay toVpxDisplay(@NonNull VPinScreen screen, @Nullable String version,
                                                    @NonNull Map<String, Map<String, String>> values, @NonNull List<MonitorInfo> monitors) {
    if (VPinScreen.PlayField.equals(screen)) {
      return toVpxPlayfieldDisplay(version, values.getOrDefault("player", Map.of()), monitors);
    }
    DisplayWindow window = getDisplayWindow(screen);
    return window == null ? null
        : toVpxWindowDisplay(screen, window, version, values.getOrDefault(window.name().toLowerCase(Locale.ROOT), Map.of()), monitors);
  }

  /**
   * @param emulatorName the name to add to the ones of the windows, null if there is only one emulator
   * @return the windows of VPX 10.9, including the ones embedded in the playfield, empty for older versions
   */
  @NonNull
  static List<FrontendPlayerDisplay> toVpxDisplays(@Nullable String version, @NonNull Map<String, Map<String, String>> values,
                                                   @NonNull List<MonitorInfo> monitors, @Nullable String emulatorName) {
    List<FrontendPlayerDisplay> displays = new ArrayList<>();
    Map<Integer, String> displayIds = getVpxDisplayIds(version, values, monitors);
    FrontendPlayerDisplay playfield = toVpxDisplay(VPinScreen.PlayField, version, values, monitors);
    for (VPinScreen screen : VPX_WINDOWS) {
      FrontendPlayerDisplay display = VPinScreen.PlayField.equals(screen) ? playfield : toVpxDisplay(screen, version, values, monitors);
      DisplayWindow window = getDisplayWindow(screen);
      if (display == null && playfield != null && window != null) {
        display = toVpxEmbeddedDisplay(screen, window, values.getOrDefault(window.name().toLowerCase(Locale.ROOT), Map.of()), playfield);
      }
      if (display != null) {
        String name = VPinScreen.DMD.equals(screen) ? DisplayWindow.ScoreView.name() : display.getName();
        display.setName(emulatorName != null ? name + " (" + emulatorName + ")" : name);
        display.setEditing(createVpxEditing(display, playfield, values, displayIds, monitors));
        displays.add(display);
      }
    }
    return displays;
  }

  /**
   * Places a window that is embedded in the playfield window like VPX 10.9 does (vpinball {@code RenderOutput::SetMode}):
   * {@code <Window>WndX}, {@code <Window>WndY} are relative to the playfield window, the size is limited to it and the
   * window is moved if it would exceed the right or bottom border.
   *
   * @param playfield the playfield window, it is only available for the current settings format
   * @return null if the window is not embedded ({@code <Window>Output} is not 2)
   */
  @Nullable
  static FrontendPlayerDisplay toVpxEmbeddedDisplay(@NonNull VPinScreen screen, @NonNull DisplayWindow window,
                                                    @NonNull Map<String, String> section, @NonNull FrontendPlayerDisplay playfield) {
    String prefix = window.name().toLowerCase(Locale.ROOT);
    if (vpxIniInt(section, window.getOutputKey().toLowerCase(Locale.ROOT), 0) != 2) {
      return null;
    }
    int width = Math.min(vpxIniInt(section, prefix + "width", defaultWindowWidth(playfield.getWidth())), playfield.getWidth());
    int height = Math.min(vpxIniInt(section, prefix + "height", defaultWindowHeight(playfield.getWidth(), playfield.getHeight())), playfield.getHeight());
    if (width <= 0 || height <= 0) {
      return null;
    }
    FrontendPlayerDisplay display = new FrontendPlayerDisplay(screen);
    display.setMonitor(playfield.getMonitor());
    display.setEmbedded(true);
    display.setX(playfield.getX() + Math.min(vpxIniInt(section, prefix + "wndx", 0), playfield.getWidth() - width));
    display.setY(playfield.getY() + Math.min(vpxIniInt(section, prefix + "wndy", 0), playfield.getHeight() - height));
    display.setWidth(width);
    display.setHeight(height);
    return display;
  }

  /** the size VPX has registered for all windows until it knows their display */
  private static final int VPX_UNSET_SIZE = 16384;

  /**
   * The size of a window without one in the ini (vpinball {@code Settings::UpdateDefaults}).
   */
  private static int defaultWindowWidth(int areaWidth) {
    return areaWidth / 4;
  }

  private static int defaultWindowHeight(int areaWidth, int areaHeight) {
    return Math.min(areaWidth * 4 / 9, areaHeight);
  }

  /**
   * The setup wizard of VPX 10.9 writes 16384 x 16384 pixels for the windows that are off (vpinball
   * {@code StartupWizardModel::CopyOutputSettings}), so they would cover the whole playfield once they are enabled. The
   * size and position of such a window are cleared, VPX uses its default size then. All other values are kept, also if
   * the window is switched off, and windows on another display than the playfield may cover it.
   *
   * @param iniValues the values of the VPinballX.ini before the change
   * @return the keys and values to write into the section of the window to change its output mode
   */
  @NonNull
  public static Map<String, String> toVpxOutputValues(@Nullable String version, @NonNull Map<String, Map<String, String>> iniValues,
                                                      @NonNull DisplayWindow window, int outputMode, @NonNull List<MonitorInfo> monitors) {
    Map<String, String> result = new LinkedHashMap<>();
    result.put(window.getOutputKey(), String.valueOf(outputMode));

    Map<String, String> section = iniValues.getOrDefault(window.name().toLowerCase(Locale.ROOT), Map.of());
    FrontendPlayerDisplay playfield = toVpxPlayfieldDisplay(version, iniValues.getOrDefault("player", Map.of()), monitors);
    if (outputMode == 0 || playfield == null || outputMode == vpxIniInt(section, window.getOutputKey().toLowerCase(Locale.ROOT), 0)) {
      return result;
    }

    String prefix = window.name().toLowerCase(Locale.ROOT);
    int areaWidth = playfield.getWidth();
    int areaHeight = playfield.getHeight();
    boolean fullscreen = false;
    if (outputMode == 1) {
      MonitorInfo monitor = findVpxDisplay(section.get(prefix + "display"), monitors);
      if (monitor == null || monitor.getId() != playfield.getMonitor()) {
        return result;
      }
      areaWidth = monitor.getWidth();
      areaHeight = monitor.getHeight();
      fullscreen = vpxIniInt(section, window.getFullScreenKey().toLowerCase(Locale.ROOT), 0) != 0;
    }
    if (fullscreen) {
      result.put(window.getFullScreenKey(), "0");
    }
    if (vpxIniInt(section, prefix + "width", 0) >= areaWidth && vpxIniInt(section, prefix + "height", 0) >= areaHeight) {
      for (String key : List.of("WndX", "WndY", "Width", "Height")) {
        result.put(window.name() + key, "");
      }
    }
    return result;
  }

  /**
   * Changes the screen and the display mode of a floating window. The size and position of the ini are kept for the
   * windowed mode, they are relative to the screen and VPX fits them into it. If the size is not usable (missing, the
   * 16384 x 16384 pixels of the setup wizard, which VPX scales down to a square, or the window covered its old screen),
   * the window covers the screen, unless that is the one of the playfield: VPX uses its default size then.
   *
   * @param iniValues      the values of the VPinballX.ini before the change
   * @param monitorId      one of {@link #getVpxWindowMonitors}
   * @param fullScreenMode 0 = windowed, 1 = borderless fullscreen
   * @return the keys and values to write into the section of the window
   */
  @NonNull
  public static Map<String, String> toVpxPlacementValues(@Nullable String version, @NonNull Map<String, Map<String, String>> iniValues,
                                                         @NonNull DisplayWindow window, int monitorId, int fullScreenMode, @NonNull List<MonitorInfo> monitors) {
    MonitorInfo monitor = getMonitor(monitorId, monitors);
    String displayId = getVpxDisplayIds(version, iniValues, monitors).get(monitorId);
    if (displayId == null) {
      throw new IllegalArgumentException("The name VPX uses for " + monitor + " is unknown. Select it in the display settings of VPX (F12) once.");
    }

    String prefix = window.name().toLowerCase(Locale.ROOT);
    Map<String, String> section = iniValues.getOrDefault(prefix, Map.of());
    // with outer spaces: VPX does not find a display without the ones of its name
    String currentId = StringUtils.defaultString(section.get(prefix + "display"));
    MonitorInfo current = findVpxDisplay(currentId, monitors);
    boolean moved = !monitor.equals(current);

    Map<String, String> result = new LinkedHashMap<>();
    // also if the monitor has been replaced by another one at the same position, VPX does not find the old name
    if (moved || (!currentId.isEmpty() && !currentId.equals(displayId))) {
      result.put(window.name() + "Display", VpxIni.quoteOuterSpaces(displayId));
    }
    result.put(window.getFullScreenKey(), String.valueOf(fullScreenMode));
    if (fullScreenMode != 0) {
      return result;
    }
    int width = vpxIniInt(section, prefix + "width", 0);
    int height = vpxIniInt(section, prefix + "height", 0);
    boolean usable = width > 0 && height > 0 && (width < monitor.getWidth() || height < monitor.getHeight())
        && (!moved || current == null || width < current.getWidth() || height < current.getHeight());
    if (usable) {
      return result;
    }

    FrontendPlayerDisplay playfield = toVpxPlayfieldDisplay(version, iniValues.getOrDefault("player", Map.of()), monitors);
    boolean clear = playfield != null && playfield.getMonitor() == monitor.getId();
    result.put(window.name() + "WndX", clear ? "" : "0");
    result.put(window.name() + "WndY", clear ? "" : "0");
    result.put(window.name() + "Width", clear ? "" : String.valueOf(monitor.getWidth()));
    result.put(window.name() + "Height", clear ? "" : String.valueOf(monitor.getHeight()));
    return result;
  }

  /**
   * @return the monitors a window of VPX 10.9 can be placed on, see {@link #getVpxDisplayIds}
   */
  @NonNull
  public static List<MonitorInfo> getVpxWindowMonitors(@Nullable String version, @NonNull Map<String, Map<String, String>> iniValues,
                                                       @NonNull List<MonitorInfo> monitors) {
    Map<Integer, String> displayIds = getVpxDisplayIds(version, iniValues, monitors);
    return monitors.stream().filter(m -> displayIds.containsKey(m.getId())).toList();
  }

  /**
   * VPX only finds a display by its exact "name [x, y]", otherwise it uses the primary one. The SDL name may be unknown on
   * Linux ({@link MonitorInfo#getVpxDisplayId()}). Without it, only the displays that are already used by a window of the
   * VPinballX.ini can be selected and the primary one.
   *
   * @return the value of {@code <Window>Display} by the id of the monitor
   */
  @NonNull
  private static Map<Integer, String> getVpxDisplayIds(@Nullable String version, @NonNull Map<String, Map<String, String>> values,
                                                       @NonNull List<MonitorInfo> monitors) {
    Map<Integer, String> result = new HashMap<>();
    if (EmulatorVersion.isVpx109CommandLine(version)) {
      // the display is needed to detect the settings format of older versions, see isVpxWindowFormat
      monitors.stream().filter(MonitorInfo::isPrimary).findFirst().ifPresent(m -> result.put(m.getId(), ""));
    }
    for (VPinScreen screen : VPX_WINDOWS) {
      String displayId = values.getOrDefault(getVpxSection(screen).toLowerCase(Locale.ROOT), Map.of())
          .get(getVpxPrefix(screen).toLowerCase(Locale.ROOT) + "display");
      MonitorInfo monitor = matchVpxDisplay(displayId, monitors);
      if (monitor != null) {
        result.put(monitor.getId(), displayId);
      }
    }
    if (EmulatorVersion.isVpx109CommandLine(version)) {
      // the id in the ini may be the one of an old monitor at the same position
      monitors.stream().filter(m -> StringUtils.isNotEmpty(m.getVpxDisplayId())).forEach(m -> result.put(m.getId(), m.getVpxDisplayId()));
    }
    return result;
  }

  private static final List<VPinScreen> VPX_WINDOWS = List.of(VPinScreen.PlayField, VPinScreen.BackGlass, VPinScreen.DMD, VPinScreen.Topper);

  @NonNull
  private static String getVpxSection(@NonNull VPinScreen screen) {
    DisplayWindow window = getDisplayWindow(screen);
    return window != null ? window.name() : "Player";
  }

  @NonNull
  private static String getVpxPrefix(@NonNull VPinScreen screen) {
    DisplayWindow window = getDisplayWindow(screen);
    return window != null ? window.name() : "Playfield";
  }

  private static boolean isVpxFullscreen(@NonNull VPinScreen screen, @NonNull Map<String, Map<String, String>> values) {
    return vpxIniInt(values.getOrDefault(getVpxSection(screen).toLowerCase(Locale.ROOT), Map.of()),
        getVpxPrefix(screen).toLowerCase(Locale.ROOT) + "fullscreen", 0) != 0;
  }

  @NonNull
  private static DisplayEditing createVpxEditing(@NonNull FrontendPlayerDisplay display, @Nullable FrontendPlayerDisplay playfield,
                                                 @NonNull Map<String, Map<String, String>> values, @NonNull Map<Integer, String> displayIds,
                                                 @NonNull List<MonitorInfo> monitors) {
    DisplayEditing editing = new DisplayEditing();
    editing.setTarget(DisplayUpdate.Target.VpxIni);
    editing.setInsideArea(true);
    if (display.isEmbedded() && playfield != null) {
      editing.setAreaId(DisplayArea.PLAYFIELD);
      editing.getAreas().add(new DisplayArea(DisplayArea.PLAYFIELD, playfield.getX(), playfield.getY(), playfield.getWidth(), playfield.getHeight()));
      return editing;
    }
    editing.setAreaId(display.getMonitor());
    editing.setFullscreenSupported(true);
    editing.setFullscreen(isVpxFullscreen(display.getScreen(), values));
    monitors.stream().filter(m -> m.getId() == display.getMonitor() || displayIds.containsKey(m.getId()))
        .forEach(m -> editing.getAreas().add(toArea(m)));
    return editing;
  }

  @NonNull
  private static DisplayArea toArea(@NonNull MonitorInfo monitor) {
    return new DisplayArea(monitor.getId(), (int) monitor.getX(), (int) monitor.getY(), monitor.getWidth(), monitor.getHeight());
  }

  /**
   * Changes the size and position of a display of the global screenres.txt, a window of VPX 10.9 or a screen of the
   * frontend.
   *
   * @throws IllegalStateException    if the file can't be changed, e.g. because VPX or the frontend is running
   * @throws IllegalArgumentException if the display does not exist or the values are invalid
   */
  public synchronized void updateDisplay(@NonNull DisplayUpdate update) throws IOException {
    boolean frontend = DisplayUpdate.Target.Frontend.equals(update.getTarget());
    if (update.getTarget() == null || (frontend ? update.getTechnicalName() == null : update.getScreen() == null)) {
      throw new IllegalArgumentException("No display given.");
    }
    if (!update.isFullscreen() && (update.getWidth() <= 0 || update.getHeight() <= 0)) {
      throw new IllegalArgumentException("Invalid size " + update.getWidth() + "x" + update.getHeight() + ".");
    }
    List<MonitorInfo> monitors = systemService.getMonitorInfos();
    if (DisplayUpdate.Target.ScreenRes.equals(update.getTarget())) {
      DirectB2sScreenRes screenres = backglassService.getGlobalScreenRes();
      if (screenres == null) {
        throw new IllegalStateException("No screenres.txt found.");
      }
      applyScreenResUpdate(screenres, update, monitors);
      backglassService.saveGlobalScreenRes(screenres);
    }
    else if (frontend) {
      updateFrontendDisplay(update, monitors);
    }
    else {
      GameEmulator emulator = getEnabledVpxEmulators().stream().filter(e -> e.getId() == update.getEmulatorId()).findFirst()
          .orElseThrow(() -> new IllegalArgumentException("No VPX emulator with id " + update.getEmulatorId() + "."));
      vpxSettingsService.checkIniCreated(emulator);
      Map<String, String> values = toVpxIniValues(emulator.getEmulatorVersion(), vpxSettingsService.getIniValues(emulator), update, monitors);
      vpxSettingsService.setIniValues(emulator, getVpxSection(update.getScreen()), values);
    }
    LOG.info("Updated display: {}", update);
  }

  private void updateFrontendDisplay(@NonNull DisplayUpdate update, @NonNull List<MonitorInfo> monitors) throws IOException {
    FrontendConnector connector = frontendService.getFrontendConnector();
    if (!connector.isDisplayEditingSupported()) {
      throw new IllegalStateException("The screens of the frontend can not be changed.");
    }
    if (connector.isFrontendRunning()) {
      throw new IllegalStateException("The frontend is running, it only reads its screens on startup. Close it first.");
    }
    FrontendPlayerDisplay current = connector.getFrontendPlayerDisplays().stream()
        .filter(d -> update.getTechnicalName().equals(d.getTechnicalName())).findFirst()
        .orElseThrow(() -> new IllegalArgumentException("The frontend has no screen \"" + update.getTechnicalName() + "\"."));
    MonitorInfo monitor = getMonitor(update.getAreaId(), monitors);
    boolean fullscreen = update.isFullscreen();
    if (fullscreen && (current.getEditing() == null || !current.getEditing().isFullscreenSupported())) {
      throw new IllegalArgumentException("The screen \"" + update.getTechnicalName() + "\" can not be switched to fullscreen.");
    }
    current.setX((int) monitor.getX() + (fullscreen ? 0 : update.getX()));
    current.setY((int) monitor.getY() + (fullscreen ? 0 : update.getY()));
    current.setWidth(fullscreen ? monitor.getWidth() : update.getWidth());
    current.setHeight(fullscreen ? monitor.getHeight() : update.getHeight());
    connector.updateFrontendPlayerDisplay(current, monitor, fullscreen);
    // the recorder and the validators use the cached displays
    frontendService.getFrontendPlayerDisplays(true);
  }

  @NonNull
  private static MonitorInfo getMonitor(int id, @NonNull List<MonitorInfo> monitors) {
    return monitors.stream().filter(m -> m.getId() == id).findFirst()
        .orElseThrow(() -> new IllegalArgumentException("No monitor with id " + id + "."));
  }

  /**
   * @return the keys and values to write into the section of the window
   */
  @NonNull
  static Map<String, String> toVpxIniValues(@Nullable String version, @NonNull Map<String, Map<String, String>> iniValues,
                                            @NonNull DisplayUpdate update, @NonNull List<MonitorInfo> monitors) {
    VPinScreen screen = update.getScreen();
    FrontendPlayerDisplay current = FrontendPlayerDisplay.valueOfScreen(toVpxDisplays(version, iniValues, monitors, null), screen);
    DisplayArea area = current != null ? current.getEditing().getArea(update.getAreaId()) : null;
    if (area == null) {
      throw new IllegalArgumentException("The " + screen + " window or its monitor is not available in the VPinballX.ini anymore.");
    }

    String prefix = getVpxPrefix(screen);
    DisplayEditing editing = current.getEditing();
    Map<String, String> result = new LinkedHashMap<>();
    if (area.getId() != editing.getAreaId()) {
      String displayId = getVpxDisplayIds(version, iniValues, monitors).get(area.getId());
      result.put(prefix + "Display", displayId != null ? VpxIni.quoteOuterSpaces(displayId) : null);
    }
    if (editing.isFullscreenSupported() && editing.isFullscreen() != update.isFullscreen()) {
      result.put(prefix + "FullScreen", update.isFullscreen() ? "1" : "0");
    }
    if (editing.isFullscreenSupported() && update.isFullscreen()) {
      return result;
    }

    // VPX ignores the position of a window that does not fit
    if (update.getX() < 0 || update.getY() < 0 || update.getWidth() <= 0 || update.getHeight() <= 0
        || update.getX() + update.getWidth() > area.getWidth() || update.getY() + update.getHeight() > area.getHeight()) {
      throw new IllegalArgumentException("The window must be inside of the area of " + area.getWidth() + "x" + area.getHeight() + " pixels.");
    }
    result.put(prefix + "WndX", String.valueOf(update.getX()));
    result.put(prefix + "WndY", String.valueOf(update.getY()));
    result.put(prefix + "Width", String.valueOf(update.getWidth()));
    result.put(prefix + "Height", String.valueOf(update.getHeight()));
    return result;
  }

  /**
   * Only changes the given screen: the full DMD is relative to the backglass, but stays where it is if the backglass is
   * moved. The backglass of a file with a background (frame) is the background, the backglass inside is scaled with it.
   */
  static void applyScreenResUpdate(@NonNull DirectB2sScreenRes res, @NonNull DisplayUpdate update, @NonNull List<MonitorInfo> monitors) {
    int width = update.getWidth();
    int height = update.getHeight();
    if (VPinScreen.PlayField.equals(update.getScreen())) {
      res.setPlayfieldWidth(width);
      res.setPlayfieldHeight(height);
      return;
    }

    MonitorInfo target = getMonitor(update.getAreaId(), monitors);
    MonitorInfo current = getBackglassMonitor(res, monitors);
    int offsetX = current != null ? (int) current.getX() : 0;
    int offsetY = current != null ? (int) current.getY() : 0;
    int x = (int) target.getX() + update.getX();
    int y = (int) target.getY() + update.getY();

    if (VPinScreen.Menu.equals(update.getScreen()) && res.hasFullDmd()) {
      res.setDmdX(x - offsetX - res.getBackglassX());
      res.setDmdY(y - offsetY - res.getBackglassY());
      res.setDmdWidth(width);
      res.setDmdHeight(height);
    }
    else if (VPinScreen.BackGlass.equals(update.getScreen())) {
      int dmdX = offsetX + res.getBackglassX() + res.getDmdX();
      int dmdY = offsetY + res.getBackglassY() + res.getDmdY();

      boolean moved = x != offsetX + res.getFullBackglassX() || y != offsetY + res.getFullBackglassY();
      if (moved && !target.equals(current)) {
        res.setBackglassDisplay(toBackglassDisplay(res, target, monitors));
        offsetX = (int) target.getX();
        offsetY = (int) target.getY();
      }

      int newX = x - offsetX;
      int newY = y - offsetY;
      if (res.isBackglassCentered()) {
        double scaleX = (double) width / res.getBackgroundWidth();
        double scaleY = (double) height / res.getBackgroundHeight();
        res.setBackglassX(newX + (int) Math.round((res.getBackglassX() - res.getBackgroundX()) * scaleX));
        res.setBackglassY(newY + (int) Math.round((res.getBackglassY() - res.getBackgroundY()) * scaleY));
        res.setBackglassWidth((int) Math.round(res.getBackglassWidth() * scaleX));
        res.setBackglassHeight((int) Math.round(res.getBackglassHeight() * scaleY));
        res.setBackgroundX(newX);
        res.setBackgroundY(newY);
        res.setBackgroundWidth(width);
        res.setBackgroundHeight(height);
      }
      else {
        res.setBackglassX(newX);
        res.setBackglassY(newY);
        res.setBackglassWidth(width);
        res.setBackglassHeight(height);
      }
      if (res.hasFullDmd()) {
        res.setDmdX(dmdX - offsetX - res.getBackglassX());
        res.setDmdY(dmdY - offsetY - res.getBackglassY());
      }
    }
    else {
      throw new IllegalArgumentException("The screenres.txt has no " + update.getScreen() + " screen.");
    }
  }

  /**
   * @return the monitor in the notation the file already uses (number, "@x" or "=index"), or in another one if it does
   * not identify the monitor
   */
  @NonNull
  private static String toBackglassDisplay(@NonNull DirectB2sScreenRes res, @NonNull MonitorInfo monitor, @NonNull List<MonitorInfo> monitors) {
    String number = StringUtils.substringAfter(StringUtils.defaultString(monitor.getDeviceName()).toUpperCase(Locale.ROOT), "DISPLAY");
    String deviceNumber = number.isEmpty() ? String.valueOf(monitor.getId()) : number;
    String position = "@" + (int) monitor.getX();
    String index = "=" + (monitors.indexOf(monitor) + 1);

    String used = StringUtils.trimToEmpty(res.getBackglassDisplay());
    List<String> candidates = used.startsWith("@") ? List.of(position, deviceNumber, index)
        : used.startsWith("=") ? List.of(index, deviceNumber, position) : List.of(deviceNumber, index, position);
    for (String candidate : candidates) {
      DirectB2sScreenRes test = new DirectB2sScreenRes();
      test.setBackglassDisplay(candidate);
      if (monitor.equals(getBackglassMonitor(test, monitors))) {
        return candidate;
      }
    }
    throw new IllegalStateException("The monitor " + monitor.getFormattedName() + " can not be used for the screenres.txt.");
  }

  private static void addScreenResEditing(@NonNull List<FrontendPlayerDisplay> displays, @NonNull DirectB2sScreenRes screenres,
                                          @NonNull List<MonitorInfo> monitors) {
    MonitorInfo backglassMonitor = getBackglassMonitor(screenres, monitors);
    for (FrontendPlayerDisplay display : displays) {
      DisplayEditing editing = new DisplayEditing();
      editing.setTarget(DisplayUpdate.Target.ScreenRes);
      if (VPinScreen.PlayField.equals(display.getScreen())) {
        // the file has no position for the playfield, it is always on the first monitor
        editing.setSizeOnly(true);
        editing.setAreaId(monitors.getFirst().getId());
        editing.getAreas().add(toArea(monitors.getFirst()));
      }
      else {
        addMonitorAreas(editing, display, monitors, backglassMonitor != null ? backglassMonitor : monitors.getFirst());
      }
      display.setEditing(editing);
    }
  }

  private static void addFrontendEditing(@NonNull List<FrontendPlayerDisplay> displays, @NonNull List<MonitorInfo> monitors) {
    if (monitors.isEmpty()) {
      displays.forEach(display -> display.setEditing(null));
      return;
    }
    MonitorInfo primary = monitors.stream().filter(MonitorInfo::isPrimary).findFirst().orElse(monitors.getFirst());
    for (FrontendPlayerDisplay display : displays) {
      if (display.getTechnicalName() != null) {
        // the connector has set if the display supports fullscreen
        DisplayEditing editing = display.getEditing() != null ? display.getEditing() : new DisplayEditing();
        editing.setTarget(DisplayUpdate.Target.Frontend);
        editing.getAreas().clear();
        addMonitorAreas(editing, display, monitors, primary);
        display.setEditing(editing);
      }
    }
  }

  /**
   * The display can be placed on all monitors, it is on the one with its top left corner.
   *
   * @param fallback used if the display is on none of the monitors
   */
  private static void addMonitorAreas(@NonNull DisplayEditing editing, @NonNull FrontendPlayerDisplay display,
                                      @NonNull List<MonitorInfo> monitors, @NonNull MonitorInfo fallback) {
    MonitorInfo monitor = monitors.stream()
        .filter(m -> display.getX() >= m.getX() && display.getX() < m.getX() + m.getWidth()
            && display.getY() >= m.getY() && display.getY() < m.getY() + m.getHeight())
        .findFirst().orElse(fallback);
    editing.setAreaId(monitor.getId());
    monitors.forEach(m -> editing.getAreas().add(toArea(m)));
  }

  /**
   * Sets the file the displays can be edited in with the text editor.
   */
  private static void setConfigFile(@NonNull List<FrontendPlayerDisplay> displays, @NonNull TextEditorFileTypes type, int emulatorId, @Nullable File file) {
    if (file == null || !file.exists()) {
      return;
    }
    TextEditorFile configFile = new TextEditorFile(type);
    configFile.setEmulatorId(emulatorId);
    configFile.setPath(file.getAbsolutePath());
    displays.forEach(display -> display.setConfigFile(configFile));
  }

  @NonNull
  private List<FrontendPlayerDisplay> getEditableScreenResDisplays() {
    DirectB2sScreenRes screenres = backglassService.getGlobalScreenRes();
    List<FrontendPlayerDisplay> displays = screenResToDisplays(screenres);
    if (screenres != null) {
      setConfigFile(displays, TextEditorFileTypes.ScreenResTxt, 0, new File(screenres.getScreenresFilePath()));
      if (!displays.isEmpty()) {
        addScreenResEditing(displays, screenres, systemService.getMonitorInfos());
      }
    }
    return displays;
  }

  @NonNull
  private List<GameEmulator> getEnabledVpxEmulators() {
    // not the ones of the connector: they may be read again from the database of the frontend, without the VPX version
    return emulatorService.getGameEmulators().stream()
        .filter(e -> e.isVpxEmulator() && e.isEnabled()).toList();
  }

  /**
   * @return the windows of all VPX 10.9 installations, only once for emulators that share a VPinballX.ini
   */
  @NonNull
  private List<FrontendPlayerDisplay> getVpxWindowDisplays(@NonNull List<GameEmulator> emulators, @NonNull List<MonitorInfo> monitors) {
    List<FrontendPlayerDisplay> result = new ArrayList<>();
    Set<File> iniFiles = new HashSet<>();
    for (GameEmulator emulator : emulators) {
      List<FrontendPlayerDisplay> displays = toVpxDisplays(emulator.getEmulatorVersion(), vpxSettingsService.getIniValues(emulator),
          monitors, emulators.size() > 1 ? emulator.getName() : null);
      if (displays.isEmpty()) {
        continue;
      }
      if (!vpxSettingsService.isIniCreated(emulator)) {
        // only shown: the values are the defaults or the ones of an older VPX version
        VpxIni.Location expected = vpxSettingsService.getExpectedIniFile(emulator);
        File missing = expected != null ? expected.file() : new File(VpxIni.INI);
        if (iniFiles.add(missing)) {
          displays.forEach(display -> {
            display.setEditing(null);
            display.setMissingIniPath(missing.getPath());
          });
          result.addAll(displays);
        }
        continue;
      }
      File ini = vpxService.getVPXFile(emulator);
      if (iniFiles.add(ini)) {
        setConfigFile(displays, TextEditorFileTypes.VPinballXIni, emulator.getId(), ini);
        displays.forEach(display -> display.getEditing().setEmulatorId(emulator.getId()));
        result.addAll(displays);
      }
    }
    return result;
  }

  /**
   * There are no frontend displays in Standalone mode, but the windows of all VPX 10.9 installations. The screenres.txt
   * is only used by the B2S server of older versions and the other emulators.
   */
  private FrontendScreenSummary getStandaloneScreenSummary(@NonNull List<MonitorInfo> monitors) {
    List<GameEmulator> emulators = getEnabledVpxEmulators();
    FrontendScreenSummary summary = new FrontendScreenSummary();
    summary.getVpxDisplaysDisplays().addAll(getVpxWindowDisplays(emulators, monitors));
    if (emulators.isEmpty() || emulators.stream().anyMatch(e -> !EmulatorVersion.isVpx109CommandLine(e.getEmulatorVersion()))) {
      summary.setScreenResDisplays(getEditableScreenResDisplays());
      List<String> errors = new ArrayList<>();
      checkMonitors(errors, monitors);
      summary.setErrors(errors);
    }
    return summary;
  }

  /**
   * The window settings of VPX changed several times with the same key names, only the current format is placed here:
   * <ul>
   *   <li>VPX 10.8.0: [Player] "Display" (an index), "FullScreen", "WindowPosX", "WindowPosY", "Width", "Height"</li>
   *   <li>VPX 10.8.1 until 11/2025: "PlayfieldDisplay" (an index), "PlayfieldWndX/Y" on the desktop, "&lt;Window&gt;Output"
   *   1 = embedded, 2 = window</li>
   *   <li>later VPX 10.8.1 builds and 10.9 (vpinball commit bd8c77206): "&lt;Window&gt;Display" = "name [x, y]",
   *   "&lt;Window&gt;WndX/Y" inside the display, "&lt;Window&gt;Output" 1 = window, 2 = embedded</li>
   * </ul>
   *
   * @return true for the current format: VPX 10.9 or a "name [x, y]" display, otherwise the screenres.txt is used
   */
  static boolean isVpxWindowFormat(@Nullable String version, @NonNull Map<String, String> section, @NonNull String prefix) {
    return EmulatorVersion.isVpx109CommandLine(version)
        || VPX_DISPLAY_ID.matcher(StringUtils.strip(StringUtils.defaultString(section.get(prefix + "display")), "\" \t")).matches();
  }

  /**
   * @param version the version of the VPX emulator, may be empty
   * @param section the lower case keys and values of the [Player] section
   * @return the playfield window, or null for older settings formats, see {@link #isVpxWindowFormat(String, Map, String)}
   */
  @Nullable
  public static FrontendPlayerDisplay toVpxPlayfieldDisplay(@Nullable String version, @NonNull Map<String, String> section,
                                                     @NonNull List<MonitorInfo> monitors) {
    return isVpxWindowFormat(version, section, "playfield") ? placeVpxWindow(VPinScreen.PlayField, "playfield", section, monitors) : null;
  }

  @Nullable
  static DisplayWindow getDisplayWindow(@NonNull VPinScreen screen) {
    return switch (screen) {
      case BackGlass -> DisplayWindow.Backglass;
      // VPX 10.9 has a single score window, its media is the "(ScoreView)" media of the DMD screen
      case DMD -> DisplayWindow.ScoreView;
      case Topper -> DisplayWindow.Topper;
      default -> null;
    };
  }

  private static final Pattern VPX_DISPLAY_ID = Pattern.compile(".*\\[\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*]\\s*");

  /**
   * @param version the version of the VPX emulator, may be empty
   * @param section the lower case keys and values of the section of the window
   * @return null if the window is disabled ({@code <Window>Output} 0) or embedded in the playfield (2), it is recorded
   * with the playfield then, or for older settings formats, see {@link #isVpxWindowFormat(String, Map, String)}
   */
  @Nullable
  static FrontendPlayerDisplay toVpxWindowDisplay(@NonNull VPinScreen screen, @NonNull DisplayWindow window, @Nullable String version,
                                                  @NonNull Map<String, String> section, @NonNull List<MonitorInfo> monitors) {
    String prefix = window.name().toLowerCase(Locale.ROOT);
    if (!isVpxWindowFormat(version, section, prefix) || vpxIniInt(section, window.getOutputKey().toLowerCase(Locale.ROOT), 0) != 1) {
      return null;
    }
    FrontendPlayerDisplay display = placeVpxWindow(screen, prefix, section, monitors);
    if (display != null) {
      // the setting is the index of 0, 90, 180 and 270 degrees
      display.setContentRotation(90 * Math.clamp(vpxIniInt(section, prefix + "rotation", 0), 0, 3));
    }
    return display;
  }

  /**
   * Places the window like VPX 10.9 does (vpinball {@code Window::Window}): on the configured display
   * ({@code <Window>Display}, "name [x, y]" with the position of the display, the primary display if it is not
   * available), covering it in fullscreen mode, otherwise {@code <Window>Width} x {@code <Window>Height} pixels, scaled
   * down to fit the display, at {@code <Window>WndX}, {@code <Window>WndY} inside the display or centered if the window
   * would not fit there.
   *
   * @param prefix the lower case prefix of the keys, e.g. "scoreview" for "ScoreViewDisplay"
   */
  @Nullable
  private static FrontendPlayerDisplay placeVpxWindow(@NonNull VPinScreen screen, @NonNull String prefix,
                                                      @NonNull Map<String, String> section, @NonNull List<MonitorInfo> monitors) {
    MonitorInfo monitor = findVpxDisplay(section.get(prefix + "display"), monitors);
    if (monitor == null) {
      return null;
    }
    int displayX = (int) monitor.getX();
    int displayY = (int) monitor.getY();
    int displayWidth = monitor.getWidth();
    int displayHeight = monitor.getHeight();

    FrontendPlayerDisplay display = new FrontendPlayerDisplay(screen);
    display.setMonitor(monitor.getId());
    if (vpxIniInt(section, prefix + "fullscreen", 0) != 0) {
      display.setX(displayX);
      display.setY(displayY);
      display.setWidth(displayWidth);
      display.setHeight(displayHeight);
      return display;
    }

    boolean playfield = VPinScreen.PlayField.equals(screen);
    int width = vpxIniInt(section, prefix + "width", playfield ? VPX_UNSET_SIZE : defaultWindowWidth(displayWidth));
    int height = vpxIniInt(section, prefix + "height", playfield ? VPX_UNSET_SIZE : defaultWindowHeight(displayWidth, displayHeight));
    if (width <= 0 || height <= 0) {
      return null;
    }
    if (width > displayWidth) {
      height = height * displayWidth / width;
      width = displayWidth;
    }
    if (height > displayHeight) {
      width = width * displayHeight / height;
      height = displayHeight;
    }
    int x = (displayWidth - width) / 2;
    int y = (displayHeight - height) / 2;
    int wndX = vpxIniInt(section, prefix + "wndx", x);
    int wndY = vpxIniInt(section, prefix + "wndy", y);
    if (width != displayWidth || height != displayHeight) {
      if (wndX >= 0 && wndX + width <= displayWidth) {
        x = wndX;
      }
      if (wndY >= 0 && wndY + height <= displayHeight) {
        y = wndY;
      }
    }
    display.setX(displayX + x);
    display.setY(displayY + y);
    display.setWidth(width);
    display.setHeight(height);
    return display;
  }

  /**
   * VPX identifies a display by "name [x, y]" (SDL name and position), the position is compared with the monitors, with
   * and without their scaling, if the id is not the one of a monitor. Like VPX, the primary display is used if it is not available or not configured.
   */
  @Nullable
  public static MonitorInfo findVpxDisplay(@Nullable String displayId, @NonNull List<MonitorInfo> monitors) {
    MonitorInfo match = matchVpxDisplay(displayId, monitors);
    if (match != null) {
      return match;
    }
    if (StringUtils.isNotBlank(displayId)) {
      LOG.warn("The display \"{}\" of VPinballX.ini is not available, using the primary display.", displayId);
    }
    return monitors.stream().filter(MonitorInfo::isPrimary).findFirst().orElse(monitors.isEmpty() ? null : monitors.getFirst());
  }

  @Nullable
  private static MonitorInfo matchVpxDisplay(@Nullable String displayId, @NonNull List<MonitorInfo> monitors) {
    String id = StringUtils.strip(StringUtils.defaultString(displayId), "\" \t");
    // on Wayland, the position of VPX may differ from the one of the monitor
    for (MonitorInfo monitor : monitors) {
      if (!id.isEmpty() && id.equals(StringUtils.strip(monitor.getVpxDisplayId()))) {
        return monitor;
      }
    }
    Matcher matcher = VPX_DISPLAY_ID.matcher(id);
    if (matcher.matches()) {
      int x = Integer.parseInt(matcher.group(1));
      int y = Integer.parseInt(matcher.group(2));
      for (MonitorInfo monitor : monitors) {
        double scaling = monitor.getScaling() > 0 ? monitor.getScaling() : 1;
        if (((int) monitor.getX() == x && (int) monitor.getY() == y)
            || ((int) Math.round(monitor.getX() * scaling) == x && (int) Math.round(monitor.getY() * scaling) == y)) {
          return monitor;
        }
      }
    }
    return null;
  }

  private static int vpxIniInt(Map<String, String> section, String key, int defaultValue) {
    String value = StringUtils.strip(section.get(key), "\" \t");
    if (StringUtils.isBlank(value)) {
      return defaultValue;
    }
    try {
      return (int) Math.round(Double.parseDouble(value));
    }
    catch (NumberFormatException e) {
      LOG.warn("Invalid number \"{}\" for {} in VPinballX.ini, using {}.", value, key, defaultValue);
      return defaultValue;
    }
  }

  /**
   * The fallback without a VPX 10.9 window. VPX 10.9 has a single score window, its media is the "(ScoreView)" media of
   * the DMD screen in Standalone mode (see StandaloneMediaAccessStrategy). So the full DMD of the screenres.txt is
   * recorded as DMD and there is no FullDMD recording screen, it would write the same files.
   */
  static FrontendPlayerDisplay getStandaloneRecordingDisplay(VPinScreen screen, List<FrontendPlayerDisplay> screenResDisplays) {
    if (VPinScreen.Menu.equals(screen)) {
      return null;
    }
    if (VPinScreen.DMD.equals(screen)) {
      FrontendPlayerDisplay fullDmd = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, VPinScreen.Menu);
      if (fullDmd != null) {
        fullDmd.setScreen(VPinScreen.DMD);
        fullDmd.setName(VPinScreen.DMD.name());
      }
      return fullDmd;
    }
    return FrontendPlayerDisplay.valueOfScreen(screenResDisplays, screen);
  }

  private FrontendPlayerDisplay firstDefined(VPinScreen screen,
                                             List<FrontendPlayerDisplay> displays1) {
    return firstDefined(screen, displays1, null, null);
  }

  private FrontendPlayerDisplay firstDefined(VPinScreen screen,
                                             List<FrontendPlayerDisplay> displays1, List<FrontendPlayerDisplay> displays2) {
    return firstDefined(screen, displays1, displays2, null);
  }

  private FrontendPlayerDisplay firstDefined(VPinScreen screen,
                                             List<FrontendPlayerDisplay> displays1, List<FrontendPlayerDisplay> displays2, List<FrontendPlayerDisplay> displays3) {
    if (displays1 != null) {
      FrontendPlayerDisplay display1 = FrontendPlayerDisplay.valueOfScreen(displays1, screen);
      return display1 != null ? display1 : firstDefined(screen, displays2, displays3, null);
    }
    return null;
  }

  /**
   * Resolves the {@link Locale} from the current HTTP request's
   * {@code Accept-Language} header, falling back to English.
   */
  private Locale resolveRequestLocale() {
    try {
      ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attrs != null) {
        HttpServletRequest request = attrs.getRequest();
        String acceptLanguage = request.getHeader("Accept-Language");
        return ServerMessages.parseLocale(acceptLanguage);
      }
    }
    catch (Exception e) {
      LOG.debug("Could not resolve request locale: {}", e.getMessage());
    }
    return Locale.ENGLISH;
  }

  //---------------------------------------------------

  public List<String> checkDisplays() {
    List<String> errors = new ArrayList<>();

    List<MonitorInfo> monitors = systemService.getMonitorInfos();
    checkMonitors(errors, monitors);

    checkDisplays(errors, getVpxDisplays(true), getScreenResDisplays(), getFrontendDisplays(true));
    return errors;
  }

  protected void checkMonitors(List<String> errors, List<MonitorInfo> monitors) {
    if (monitors.size() > 1) {

      //for pinup popper, all monitors left to the primary are irrelevant
      if (systemService.getFrontendType().equals(FrontendType.Popper)) {
        boolean primaryFound = false;
        int i = 0;
        for (MonitorInfo monitor : monitors) {
          if (!monitor.isPrimary() && !primaryFound) {
            errors.add(ServerMessages.get(messageSource, "screen.monitor_left_of_primary", resolveRequestLocale(), i + 1, monitor.getFormattedName()));
          }
          primaryFound |= monitor.isPrimary();
        }
      }

      MonitorInfo monitor = monitors.getFirst();
      for (int i = 1; i < monitors.size(); i++) {
        MonitorInfo second = monitors.get(i);
        if (monitor.getY() != second.getY()) {
          errors.add(ServerMessages.get(messageSource, "screen.monitor_not_aligned", resolveRequestLocale(), i + 1, second.getFormattedName(), monitor.getY(), second.getY()));
        }
      }
    }
  }

  protected void checkDisplays(List<String> errors, List<FrontendPlayerDisplay> vpxDisplays,
                               List<FrontendPlayerDisplay> screenresDisplays, List<FrontendPlayerDisplay> frontendDisplays) {
    String frontend = frontendService.getFrontendName();

    // VPX is master when defining playfield dimensions, so is the main point of comparison
    // screenres does not contain display number nor x/X so just compare size
    compareDimensions(errors, VPinScreen.PlayField, null, vpxDisplays, "VPinballX.ini", screenresDisplays, "screenres.txt");
    compare(errors, VPinScreen.PlayField, null, vpxDisplays, "VPinballX.ini", frontendDisplays, frontend);

    // screenres / B2S is master for Backglass and fullDmd
    compare(errors, VPinScreen.BackGlass, null, screenresDisplays, "screenres.txt", frontendDisplays, frontend);
    compare(errors, VPinScreen.Menu, "FullDMD", screenresDisplays, "screenres.txt", frontendDisplays, frontend);
  }

  private void compare(List<String> errors, VPinScreen screen, String name,
                       List<FrontendPlayerDisplay> displays1, String name1,
                       List<FrontendPlayerDisplay> displays2, String name2) {
    comparePositions(errors, screen, name, displays1, name1, displays2, name2);
    compareDimensions(errors, screen, name, displays1, name1, displays2, name2);
  }

  private void comparePositions(List<String> errors, VPinScreen screen, String name,
                                List<FrontendPlayerDisplay> displays1, String name1,
                                List<FrontendPlayerDisplay> displays2, String name2) {

    FrontendPlayerDisplay display1 = FrontendPlayerDisplay.valueOfScreen(displays1, screen);
    FrontendPlayerDisplay display2 = FrontendPlayerDisplay.valueOfScreen(displays2, screen);
    if (display1 != null && display2 != null) {
      if (display1.getX() != display2.getX()) {
        errors.add(ServerMessages.get(messageSource, "screen.x_position_mismatch", resolveRequestLocale(),
            Objects.toString(name, screen.name()), name1, name2, display1.getX(), display2.getX()));
      }
      if (display1.getY() != display2.getY()) {
        errors.add(ServerMessages.get(messageSource, "screen.y_position_mismatch", resolveRequestLocale(),
            Objects.toString(name, screen.name()), name1, name2, display1.getY(), display2.getY()));
      }
    }
  }

  private void compareDimensions(List<String> errors, VPinScreen screen, String name,
                                 List<FrontendPlayerDisplay> displays1, String name1,
                                 List<FrontendPlayerDisplay> displays2, String name2) {

    FrontendPlayerDisplay display1 = FrontendPlayerDisplay.valueOfScreen(displays1, screen);
    FrontendPlayerDisplay display2 = FrontendPlayerDisplay.valueOfScreen(displays2, screen);
    if (display1 != null && display2 != null) {
      if (display1.getWidth() != display2.getWidth()) {
        errors.add(ServerMessages.get(messageSource, "screen.width_mismatch", resolveRequestLocale(),
            Objects.toString(name, screen.name()), name1, name2, display1.getWidth(), display2.getWidth()));
      }
      if (display1.getHeight() != display2.getHeight()) {
        errors.add(ServerMessages.get(messageSource, "screen.height_mismatch", resolveRequestLocale(),
            Objects.toString(name, screen.name()), name1, name2, display1.getHeight(), display2.getHeight()));
      }
    }
  }

  public FrontendScreenSummary getScreenSummary() {
    systemService.refreshMonitorInfos();
    List<MonitorInfo> monitors = systemService.getMonitorInfos();
    if (FrontendType.Standalone.equals(systemService.getFrontendType())) {
      return getStandaloneScreenSummary(monitors);
    }

    FrontendScreenSummary summary = new FrontendScreenSummary();
    summary.setScreenResDisplays(getEditableScreenResDisplays());
    //we do not want the cached version here
    //do not add monitorInfo as it is already done  by the connector
    summary.setFrontendDisplays(getFrontendDisplays(true));
    setConfigFile(summary.getFrontendDisplays(), TextEditorFileTypes.LOCAL_GAME_FILE, 0, frontendService.getFrontendConnector().getDisplayConfigFile());
    if (frontendService.getFrontendConnector().isDisplayEditingSupported()) {
      addFrontendEditing(summary.getFrontendDisplays(), monitors);
    }
    summary.setVpxDisplaysDisplays(getVpxDisplays(true));

    List<String> errors = new ArrayList<>();
    checkMonitors(errors, monitors);
    checkDisplays(errors, summary.getVpxDisplaysDisplays(), summary.getScreenResDisplays(), summary.getFrontendDisplays());
    summary.setErrors(errors);

    // only shown: the windows of VPX 10.9 do not have to match the screens of the frontend
    summary.getVpxDisplaysDisplays().addAll(getVpxWindowDisplays(getEnabledVpxEmulators(), monitors));
    return summary;
  }

  //------------------------------------------------------ VPINBALLX.INI ---

  /**
   * Reads the VPinballX.ini file and creates a list of displays
   * Supported screen is Playfield but should be extended for standalone and get Backglass, B2SDMD and DMD positions
   *
   * @return a List of FrontendPlayerDisplay
   */
  protected List<FrontendPlayerDisplay> getVpxDisplays(boolean forceReload) {
    List<FrontendPlayerDisplay> displayList = new ArrayList<>();

    if (USE_VPX_PLAYFIELD) {
      Configuration vpxConfiguration = vpxService.getPlayerConfiguration(forceReload);
      if (vpxConfiguration != null && !vpxConfiguration.isEmpty()) {
        createVpxPlayfieldDisplay(vpxConfiguration, displayList);

        //createDisplay(iniConfiguration, displayList, "BackGlass", VPinScreen.BackGlass, true);
        //createDisplay(iniConfiguration, displayList, "DMD", VPinScreen.DMD, false);
      }
      else {
        LOG.warn("Unable to create displays from VPinball.ini");
      }
      _addMonitorInfo(displayList);
    }
    return displayList;
  }

  /**
   * Display = 2
   * FullScreen = 0
   * WindowPosX = -1900
   * WindowPosY = 30
   * Width = 1500
   * Height = 900
   */
  private void createVpxPlayfieldDisplay(Configuration vpxConfiguration, List<FrontendPlayerDisplay> players) {
    try {
      FrontendPlayerDisplay player = new FrontendPlayerDisplay(VPinScreen.PlayField);

      // the windows index, but how to match it with MonitorInfoUtils.getMonitor(), this is still unknows
      int monitor = safeGetInteger(vpxConfiguration, "Display", 0);
      MonitorInfo monitorInfo = systemService.getMonitorFromOS(monitor);

      player.setMonitor(monitorInfo.getId());
      player.setRotation(safeGetInteger(vpxConfiguration, "Rotate", 0));
      player.setInverted(true);


      int fullscreened = safeGetInteger(vpxConfiguration, "FullScreen", 1);
      if (fullscreened == 0) {
        player.setX(safeGetInteger(vpxConfiguration, "WindowPosX", 0));
        player.setY(safeGetInteger(vpxConfiguration, "WindowPosY", 0));
        player.setWidth(safeGetIntegerLargerNull(vpxConfiguration, "Width", monitorInfo.getWidth()));
        player.setHeight(safeGetIntegerLargerNull(vpxConfiguration, "Height", monitorInfo.getHeight()));

        //center window
        if (player.getX() == 0 && player.getY() == 0) {
          player.setX(monitorInfo.getWidth() / 2 - player.getWidth() / 2);
          player.setY(monitorInfo.getHeight() / 2 - player.getHeight() / 2);
        }
      }
      else {
        player.setX(0);
        player.setY(0);
        player.setWidth(monitorInfo.getWidth());
        player.setHeight(monitorInfo.getHeight());
      }
      LOG.info("Created vPinballX player display {}", player);

      players.add(player);
    }
    catch (Exception e) {
      LOG.error("Failed to resolve VPX playfield display info: {}", e.getMessage(), e);
    }
  }

  private int safeGetInteger(Configuration configuration, String key, int defaultValue) {
    String value = configuration.getString(key, null);
    String formattedValue = value != null ? value.replaceAll("\"", "") : null;
    try {
      return StringUtils.isNotBlank(formattedValue) ? parseIntSafe(formattedValue) : defaultValue;
    }
    catch (NumberFormatException e) {
      LOG.warn("Invalid number read from VPinballX.ini file. Unable to parse {} to a valid integer number, assuming '{}' instead.", value, defaultValue);
    }
    return defaultValue;
  }


  private int safeGetIntegerLargerNull(Configuration configuration, String key, int defaultValue) {
    int i = safeGetInteger(configuration, key, defaultValue);
    if (i > 0) {
      return i;
    }
    return defaultValue;
  }

  public List<FrontendPlayerDisplay> _addMonitorInfo(List<FrontendPlayerDisplay> displays) {
    List<MonitorInfo> monitors = systemService.getMonitorInfos();
    for (FrontendPlayerDisplay display : displays) {
      MonitorInfo monitor = null;
      for (MonitorInfo m : monitors) {
        // tbd match by windows number, but don't know how to get it yet
        // see 
      }

      if (monitor != null) {
        display.setX((int) monitor.getX() + display.getX());
        display.setY((int) monitor.getY() + display.getY());

        // full screen indicator
        if (display.getWidth() < 0) {
          display.setWidth(monitor.getWidth());
        }
        // full screen indicator
        if (display.getHeight() < 0) {
          display.setHeight(monitor.getHeight());
        }
      }
    }
    return displays;
  }


  /*
   COPIED FROM FRONTENDCONNECTORS TO BE ADAPTED

  private void createDisplay(INIConfiguration iniConfiguration, List<FrontendPlayerDisplay> players, String sectionName, VPinScreen screen, boolean defaultEnabled) {
    SubnodeConfiguration display = iniConfiguration.getSection(sectionName);
    if (!display.isEmpty()) {
      boolean enabled = display.getBoolean("Enabled", defaultEnabled);

      int monitor = Integer.parseInt(display.getString("Monitor", display.getString("monitor", "0")));
      GraphicsDevice[] gds = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();

      if (enabled && monitor < gds.length) {
        Rectangle bounds = gds[monitor].getDefaultConfiguration().getBounds();
        int mX = (int) bounds.getX();
        int mY = (int) bounds.getY();

        FrontendPlayerDisplay player = new FrontendPlayerDisplay();
        player.setName(sectionName);
        player.setScreen(screen);
        player.setMonitor(monitor);
        player.setX(mX + Integer.parseInt(display.getString("x", "0")));
        player.setY(mY + Integer.parseInt(display.getString("y", "0")));
        player.setWidth(Integer.parseInt(display.getString("width", "0")));
        player.setHeight(Integer.parseInt(display.getString("height", "0")));

        LOG.info("Created player display {}", player);
        players.add(player);
      }
    }
  }
  */

  //----------------------------------------------------------------- SCREENRES.TXT ---

  public List<FrontendPlayerDisplay> getScreenResDisplays(@Nullable Game game) {
    DirectB2sScreenRes screenres = backglassService.getScreenRes(game, false);
    return screenResToDisplays(screenres);
  }

  public List<FrontendPlayerDisplay> getScreenResDisplays() {
    DirectB2sScreenRes screenres = backglassService.getGlobalScreenRes();
    return screenResToDisplays(screenres);
  }

  private List<FrontendPlayerDisplay> screenResToDisplays(@Nullable DirectB2sScreenRes screenres) {
    List<FrontendPlayerDisplay> displays = new ArrayList<>();
    List<MonitorInfo> monitors = systemService.getMonitorInfos();

    if (screenres != null && !monitors.isEmpty()) {
      MonitorInfo monitor = getBackglassMonitor(screenres, monitors);

      FrontendPlayerDisplay playfield = new FrontendPlayerDisplay(VPinScreen.PlayField);
      MonitorInfo firstMonitor = monitors.getFirst();
      playfield.setX((int) firstMonitor.getX());
      playfield.setY((int) firstMonitor.getY());
      playfield.setWidth(screenres.getPlayfieldWidth());
      playfield.setHeight(screenres.getPlayfieldHeight());
      displays.add(playfield);

      FrontendPlayerDisplay backglass = new FrontendPlayerDisplay(VPinScreen.BackGlass);
      backglass.setX(screenres.getFullBackglassX());
      backglass.setY(screenres.getFullBackglassY());
      backglass.setWidth(screenres.getFullBackglassWidth());
      backglass.setHeight(screenres.getFullBackglassHeight());
      displays.add(backglass);
      if (monitor != null) {
        backglass.setX((int) monitor.getX() + backglass.getX());
        backglass.setY((int) monitor.getY() + backglass.getY());
      }

      if (screenres.hasFullDmd()) {
        FrontendPlayerDisplay fulldmd = new FrontendPlayerDisplay(VPinScreen.Menu);
        // override the name
        fulldmd.setName("FullDMD");
        // DMD is relative to backglass, not background so cannot use prevously calculated coordinates
        fulldmd.setX(screenres.getBackglassX() + screenres.getDmdX());
        fulldmd.setY(screenres.getBackglassY() + screenres.getDmdY());
        if (monitor != null) {
          fulldmd.setX((int) monitor.getX() + fulldmd.getX());
          fulldmd.setY((int) monitor.getY() + fulldmd.getY());
        }
        fulldmd.setWidth(screenres.getDmdWidth());
        fulldmd.setHeight(screenres.getDmdHeight());
        displays.add(fulldmd);
      }
    }
    return displays;
  }

  @Nullable
  public static MonitorInfo getBackglassMonitor(@NonNull DirectB2sScreenRes screenres, List<MonitorInfo> monitors) {
    // screen number (\\.\DISPLAY)x or screen coordinates (@x) or screen index (=x)
    MonitorInfo monitor = null;
    String backglassDisplay = StringUtils.trimToEmpty(screenres.getBackglassDisplay());
    if (backglassDisplay.startsWith("@")) {
      int xPos = Integer.parseInt(backglassDisplay.substring(1));
      for (MonitorInfo m : monitors) {
        if (m.getX() == xPos) {
          monitor = m;
        }
      }
    }
    else if (backglassDisplay.startsWith("=")) {
      int idx = Integer.parseInt(backglassDisplay.substring(1)) - 1;
      monitor = idx < monitors.size() ? monitors.get(idx) : null;
    }
    else {
      // same as B2S: the number is the one of the Windows device name, which is not the enumeration index
      String deviceName = "\\\\.\\DISPLAY" + backglassDisplay;
      for (MonitorInfo m : monitors) {
        if (deviceName.equalsIgnoreCase(m.getDeviceName())) {
          monitor = m;
        }
      }
      // fallback when no device names are available, e.g. when JNA failed or on Linux
      if (monitor == null) {
        for (MonitorInfo m : monitors) {
          if (String.valueOf(m.getId()).equals(backglassDisplay)) {
            monitor = m;
          }
        }
      }
    }
    return monitor;
  }

  //TODO move dmdInfo and FrameRes to use vpinScreenService and remove that method
  public void addDeviceOffsets(DirectB2sScreenRes screenres) {
    MonitorInfo monitor = getBackglassMonitor(screenres, systemService.getMonitorInfos());
    if (monitor != null) {
      screenres.setBackglassDisplayX((int) monitor.getX());
      screenres.setBackglassDisplayY((int) monitor.getY());
    }
  }

  //----------------------------------------------------------------- FRONTEND ---

  private List<FrontendPlayerDisplay> getFrontendDisplays(boolean forceReload) {
    return frontendService.getFrontendPlayerDisplays(forceReload);
  }

  @Override
  public void afterPropertiesSet() {
    try {
      boolean isHeadless = GraphicsEnvironment.isHeadless();
      if (!isHeadless) {
        List<FrontendPlayerDisplay> displays = getScreenResDisplays();
        LOG.info("######################## Offset Frontend Screen Summary ##################################");
        DirectB2sScreenRes screenres = backglassService.getGlobalScreenRes();
        if (screenres != null) {
          MonitorInfo backglassMonitor = getBackglassMonitor(screenres, MonitorInfoUtil.getMonitors());
          LOG.info("Backglass Monitor: {} (screenres.txt BackglassMonitor: \"{}\", device: {}, x: {})", backglassMonitor,
              screenres.getBackglassDisplay(),
              backglassMonitor != null ? backglassMonitor.getDeviceName() : null,
              backglassMonitor != null ? backglassMonitor.getX() : null);
          LOG.info("------------------------------------------------------------------------------------------");
          for (FrontendPlayerDisplay frontendPlayerDisplay : displays) {
            LOG.info(frontendPlayerDisplay.toString());
          }
        }
        else {
          LOG.error("Reading frontend screen summary failed.");
        }
        LOG.info("####################### /Offset  Frontend Screen Summary #################################");
      }
    }
    catch (Exception e) {
      LOG.error("Failed to initialize screen displays: {}", e.getMessage(), e);
    }
  }
}