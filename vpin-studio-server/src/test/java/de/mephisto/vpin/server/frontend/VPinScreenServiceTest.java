package de.mephisto.vpin.server.frontend;

import java.nio.file.Files;
import java.io.File;
import org.junit.jupiter.api.io.TempDir;
import de.mephisto.vpin.restclient.frontend.FrontendScreenSummary;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import de.mephisto.vpin.restclient.frontend.DisplayArea;
import de.mephisto.vpin.restclient.frontend.DisplayEditing;
import de.mephisto.vpin.restclient.frontend.DisplayUpdate;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VPXService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class VPinScreenServiceTest {

  @Mock
  private VPXService vpxService;

  @Mock
  private VpxSettingsService vpxSettingsService;

  @Mock
  private de.mephisto.vpin.server.emulators.EmulatorService emulatorService;

  @Mock
  private BackglassService backglassService;

  @Mock
  private FrontendService frontendService;

  @Mock
  private SystemService systemService;

  @Spy
  private MessageSource messageSource = createMessageSource();

  @InjectMocks
  private VPinScreenService service;

  private static MessageSource createMessageSource() {
    ResourceBundleMessageSource source = new ResourceBundleMessageSource();
    source.setBasename("messages/messages");
    source.setDefaultEncoding("UTF-8");
    source.setFallbackToSystemLocale(false);
    return source;
  }

  // ---- checkMonitors ----

  @Test
  void checkMonitors_singleMonitor_noErrors() {
    List<String> errors = new ArrayList<>();
    MonitorInfo monitor = monitor(0, 1920, 1080, true);

    service.checkMonitors(errors, Collections.singletonList(monitor));

    assertThat(errors).isEmpty();
  }

  @Test
  void checkMonitors_twoMonitorsAlignedY_noErrors() {
    List<String> errors = new ArrayList<>();
    MonitorInfo primary = monitor(0, 1920, 1080, true);
    MonitorInfo secondary = monitor(1920, 1920, 1080, false);

    when(systemService.getFrontendType()).thenReturn(FrontendType.PinballX);

    service.checkMonitors(errors, Arrays.asList(primary, secondary));

    assertThat(errors).isEmpty();
  }

  @Test
  void checkMonitors_twoMonitorsMisalignedY_addsError() {
    List<String> errors = new ArrayList<>();
    MonitorInfo primary = monitor(0, 1920, 1080, true);
    MonitorInfo secondary = monitorWithY(1920, 100, 1920, 1080, false);

    when(systemService.getFrontendType()).thenReturn(FrontendType.PinballX);

    service.checkMonitors(errors, Arrays.asList(primary, secondary));

    assertThat(errors).hasSize(1);
    assertThat(errors.get(0)).contains("not aligned on top");
  }

  @Test
  void checkMonitors_popperFrontend_monitorLeftOfPrimary_addsError() {
    List<String> errors = new ArrayList<>();
    MonitorInfo leftMonitor = monitor(-1920, 1920, 1080, false);
    MonitorInfo primary = monitor(0, 1920, 1080, true);

    when(systemService.getFrontendType()).thenReturn(FrontendType.Popper);

    service.checkMonitors(errors, Arrays.asList(leftMonitor, primary));

    assertThat(errors).hasSize(1);
    assertThat(errors.get(0)).contains("left to the primary one");
  }

  @Test
  void checkMonitors_popperFrontend_primaryFirst_noPositionError() {
    List<String> errors = new ArrayList<>();
    MonitorInfo primary = monitor(0, 1920, 1080, true);
    MonitorInfo secondary = monitor(1920, 1920, 1080, false);

    when(systemService.getFrontendType()).thenReturn(FrontendType.Popper);

    service.checkMonitors(errors, Arrays.asList(primary, secondary));

    // no "left to the primary" errors, though y-alignment is checked
    long positionErrors = errors.stream().filter(e -> e.contains("left to the primary")).count();
    assertThat(positionErrors).isEqualTo(0);
  }

  // ---- checkDisplays ----

  @Test
  void checkDisplays_matchingDisplays_noErrors() {
    List<String> errors = new ArrayList<>();

    FrontendPlayerDisplay vpxPlayfield = display(VPinScreen.PlayField, 0, 0, 1920, 1080);
    FrontendPlayerDisplay vpxBackglass = display(VPinScreen.BackGlass, 1920, 0, 1024, 768);

    FrontendPlayerDisplay screenResPlayfield = display(VPinScreen.PlayField, 0, 0, 1920, 1080);
    FrontendPlayerDisplay screenResBackglass = display(VPinScreen.BackGlass, 1920, 0, 1024, 768);

    FrontendPlayerDisplay frontendPlayfield = display(VPinScreen.PlayField, 0, 0, 1920, 1080);
    FrontendPlayerDisplay frontendBackglass = display(VPinScreen.BackGlass, 1920, 0, 1024, 768);
    FrontendPlayerDisplay frontendFullDmd = display(VPinScreen.Menu, 1920, 600, 1024, 168);

    when(frontendService.getFrontendName()).thenReturn("TestFrontend");

    service.checkDisplays(errors,
        Arrays.asList(vpxPlayfield, vpxBackglass),
        Arrays.asList(screenResPlayfield, screenResBackglass, frontendFullDmd),
        Arrays.asList(frontendPlayfield, frontendBackglass, frontendFullDmd));

    assertThat(errors).isEmpty();
  }

  @Test
  void checkDisplays_playfieldXMismatch_addsError() {
    List<String> errors = new ArrayList<>();

    FrontendPlayerDisplay vpxPlayfield = display(VPinScreen.PlayField, 0, 0, 1920, 1080);
    FrontendPlayerDisplay frontendPlayfield = display(VPinScreen.PlayField, 10, 0, 1920, 1080);

    when(frontendService.getFrontendName()).thenReturn("TestFrontend");

    service.checkDisplays(errors,
        Collections.singletonList(vpxPlayfield),
        Collections.emptyList(),
        Collections.singletonList(frontendPlayfield));

    assertThat(errors).anyMatch(e -> e.contains("x position") && e.contains("mismatch"));
  }

  @Test
  void checkDisplays_backglassHeightMismatch_addsError() {
    List<String> errors = new ArrayList<>();

    FrontendPlayerDisplay screenResBackglass = display(VPinScreen.BackGlass, 1920, 0, 1024, 768);
    FrontendPlayerDisplay frontendBackglass = display(VPinScreen.BackGlass, 1920, 0, 1024, 800);

    when(frontendService.getFrontendName()).thenReturn("TestFrontend");

    service.checkDisplays(errors,
        Collections.emptyList(),
        Collections.singletonList(screenResBackglass),
        Collections.singletonList(frontendBackglass));

    assertThat(errors).anyMatch(e -> e.contains("height") && e.contains("mismatch"));
  }

  @Test
  void checkDisplays_noDisplayData_noErrors() {
    List<String> errors = new ArrayList<>();

    when(frontendService.getFrontendName()).thenReturn("TestFrontend");

    service.checkDisplays(errors,
        Collections.emptyList(),
        Collections.emptyList(),
        Collections.emptyList());

    assertThat(errors).isEmpty();
  }

  // ---- getBackglassMonitor / getScreenResDisplays ----

  /**
   * Enumeration order (= id) differs from the Windows display number:
   * \\.\DISPLAY2 (playfield, primary) at 0, \\.\DISPLAY3 at 3840, \\.\DISPLAY1 at 5760
   */
  private static List<MonitorInfo> enumeratedMonitors() {
    return Arrays.asList(
        osMonitor(3, "\\\\.\\DISPLAY2", 0, 3840, 2160, true),
        osMonitor(2, "\\\\.\\DISPLAY3", 3840, 1920, 1080, false),
        osMonitor(1, "\\\\.\\DISPLAY1", 5760, 1920, 1080, false));
  }

  @Test
  void getBackglassMonitor_displayNumber_matchesWindowsDeviceName() {
    MonitorInfo monitor = VPinScreenService.getBackglassMonitor(screenRes("3", 0, 0), enumeratedMonitors());

    assertThat(monitor).isNotNull();
    assertThat(monitor.getDeviceName()).isEqualTo("\\\\.\\DISPLAY3");
    assertThat(monitor.getX()).isEqualTo(3840);
  }

  @Test
  void getBackglassMonitor_displayNumberWithoutDeviceNames_fallsBackToId() {
    List<MonitorInfo> monitors = enumeratedMonitors();
    monitors.forEach(m -> m.setDeviceName(null));

    MonitorInfo monitor = VPinScreenService.getBackglassMonitor(screenRes("2", 0, 0), monitors);

    assertThat(monitor).isNotNull();
    assertThat(monitor.getId()).isEqualTo(2);
  }

  @Test
  void getBackglassMonitor_unknownDisplayNumber_fallsBackToId() {
    List<MonitorInfo> monitors = Arrays.asList(
        osMonitor(1, "\\\\.\\DISPLAY5", 0, 1920, 1080, true),
        osMonitor(2, "\\\\.\\DISPLAY6", 1920, 1920, 1080, false));

    MonitorInfo monitor = VPinScreenService.getBackglassMonitor(screenRes("2", 0, 0), monitors);

    assertThat(monitor).isNotNull();
    assertThat(monitor.getX()).isEqualTo(1920);
  }

  @Test
  void getBackglassMonitor_screenIndex_usesPositionOrder() {
    MonitorInfo monitor = VPinScreenService.getBackglassMonitor(screenRes("=3", 0, 0), enumeratedMonitors());

    assertThat(monitor).isNotNull();
    assertThat(monitor.getX()).isEqualTo(5760);
  }

  @Test
  void getBackglassMonitor_screenCoordinates_matchesX() {
    MonitorInfo monitor = VPinScreenService.getBackglassMonitor(screenRes("@3840", 0, 0), enumeratedMonitors());

    assertThat(monitor).isNotNull();
    assertThat(monitor.getDeviceName()).isEqualTo("\\\\.\\DISPLAY3");
  }

  @Test
  void getScreenResDisplays_backglassAndDmdRelativeToBackglassMonitor() {
    DirectB2sScreenRes screenres = screenRes("3", 1920, 0);
    when(backglassService.getGlobalScreenRes()).thenReturn(screenres);
    when(systemService.getMonitorInfos()).thenReturn(enumeratedMonitors());

    List<FrontendPlayerDisplay> displays = service.getScreenResDisplays();

    FrontendPlayerDisplay backglass = FrontendPlayerDisplay.valueOfScreen(displays, VPinScreen.BackGlass);
    assertThat(backglass.getX()).isEqualTo(3840);
    assertThat(backglass.getY()).isEqualTo(0);

    FrontendPlayerDisplay fullDmd = FrontendPlayerDisplay.valueOfScreen(displays, VPinScreen.Menu);
    assertThat(fullDmd.getX()).isEqualTo(5760);
    assertThat(fullDmd.getY()).isEqualTo(0);
  }

  // ---- helpers ----

  private static MonitorInfo osMonitor(int id, String deviceName, double x, int width, int height, boolean primary) {
    MonitorInfo m = monitor(x, width, height, primary);
    m.setId(id);
    m.setDeviceName(deviceName);
    return m;
  }

  private static DirectB2sScreenRes screenRes(String backglassDisplay, int dmdX, int dmdY) {
    DirectB2sScreenRes res = new DirectB2sScreenRes();
    res.setVersion("");
    res.setPlayfieldWidth(3840);
    res.setPlayfieldHeight(2160);
    res.setBackglassDisplay(backglassDisplay);
    res.setBackglassWidth(1920);
    res.setBackglassHeight(1080);
    res.setBackglassX(0);
    res.setBackglassY(0);
    res.setDmdWidth(1920);
    res.setDmdHeight(1080);
    res.setDmdX(dmdX);
    res.setDmdY(dmdY);
    return res;
  }

  private static MonitorInfo monitor(double x, int width, int height, boolean primary) {
    return monitorWithY(x, 0, width, height, primary);
  }

  private static MonitorInfo monitorWithY(double x, double y, int width, int height, boolean primary) {
    MonitorInfo m = new MonitorInfo();
    m.setX(x);
    m.setY(y);
    m.setWidth(width);
    m.setHeight(height);
    m.setPrimary(primary);
    m.setName("\\\\.\\DISPLAY1");
    return m;
  }

  private static FrontendPlayerDisplay display(VPinScreen screen, int x, int y, int width, int height) {
    FrontendPlayerDisplay d = new FrontendPlayerDisplay(screen);
    d.setX(x);
    d.setY(y);
    d.setWidth(width);
    d.setHeight(height);
    return d;
  }

  @Test
  void standaloneRecordingDisplay_fullDmdIsRecordedAsScoreView() {
    FrontendPlayerDisplay fullDmd = new FrontendPlayerDisplay(VPinScreen.Menu);
    fullDmd.setWidth(1920);
    List<FrontendPlayerDisplay> displays = List.of(new FrontendPlayerDisplay(VPinScreen.BackGlass), fullDmd);

    // VPX 10.9 has a single score window, its media is the "(ScoreView)" media of the DMD screen
    assertThat(VPinScreenService.getStandaloneRecordingDisplay(VPinScreen.Menu, displays)).isNull();
    FrontendPlayerDisplay dmd = VPinScreenService.getStandaloneRecordingDisplay(VPinScreen.DMD, displays);
    assertThat(dmd).isNotNull();
    assertThat(dmd.getScreen()).isEqualTo(VPinScreen.DMD);
    assertThat(dmd.getWidth()).isEqualTo(1920);
    assertThat(VPinScreenService.getStandaloneRecordingDisplay(VPinScreen.BackGlass, displays)).isNotNull();
    assertThat(VPinScreenService.getStandaloneRecordingDisplay(VPinScreen.DMD, List.of())).isNull();
  }

  private Game recordedGame(int emulatorId, String backglassX, File tableIni) {
    GameEmulator emulator = mock(GameEmulator.class);
    lenient().when(emulator.getId()).thenReturn(emulatorId);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(vpxSettingsService.getCachedIniValues(emulator)).thenReturn(backglassX == null ? Map.of() : Map.of("backglass", Map.of(
        "backglassoutput", "1", "backglasswndx", backglassX, "backglasswndy", "0", "backglasswidth", "800", "backglassheight", "600",
        "backglassrotation", "1")));
    Game game = mock(Game.class);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.getEffectiveIniFile()).thenReturn(tableIni);
    return game;
  }

  @Test
  void recordingScreenDisplay_usesTheWindowsOfTheTable(@TempDir File folder) throws Exception {
    when(systemService.getFrontendType()).thenReturn(FrontendType.Standalone);
    when(systemService.getMonitorInfos()).thenReturn(List.of(vpxMonitor(1, 0, 0, 3840, 2160, true)));
    File noIni = new File(folder, "none.ini");
    File tableIni = new File(folder, "table.ini");
    Files.writeString(tableIni.toPath(), "[Backglass]\nBackglassWndX = 300\n");

    // the emulator of the table, not the first one
    FrontendPlayerDisplay first = service.getRecordingScreenDisplay(VPinScreen.BackGlass, recordedGame(1, "100", noIni));
    FrontendPlayerDisplay second = service.getRecordingScreenDisplay(VPinScreen.BackGlass, recordedGame(2, "200", noIni));
    FrontendPlayerDisplay overridden = service.getRecordingScreenDisplay(VPinScreen.BackGlass, recordedGame(2, "200", tableIni));
    assertThat(List.of(first, second, overridden)).extracting(FrontendPlayerDisplay::getX).containsExactly(100, 200, 300);
    assertThat(first.getContentRotation()).isEqualTo(90);
  }

  @Test
  void recordingScreenDisplay_noScreenResWithTheB2SPlugin(@TempDir File folder) {
    when(systemService.getFrontendType()).thenReturn(FrontendType.Standalone);
    when(systemService.getMonitorInfos()).thenReturn(List.of(vpxMonitor(1, 0, 0, 3840, 2160, true)));
    Game game = recordedGame(1, null, new File(folder, "none.ini"));
    when(backglassService.isB2SPluginUsed(1, game)).thenReturn(true);

    assertThat(service.getRecordingScreenDisplay(VPinScreen.BackGlass, game)).isNull();
  }

  @Test
  void runningGameDisplay_usesTheWindowsOfTheTableInStandaloneMode(@TempDir File folder) {
    when(systemService.getFrontendType()).thenReturn(FrontendType.Standalone);
    when(systemService.getMonitorInfos()).thenReturn(List.of(vpxMonitor(1, 0, 0, 3840, 2160, true)));
    File noIni = new File(folder, "none.ini");
    Game game = recordedGame(1, "100", noIni);
    VPinScreenService closedWindow = org.mockito.Mockito.spy(service);
    lenient().doReturn(null).when(closedWindow).getVpxWindowBounds(any());

    // the settings are used as long as the window is not open
    assertThat(closedWindow.getRunningGameDisplay(VPinScreen.BackGlass, game).getX()).isEqualTo(100);
    // not used by the table
    Game withoutWindow = recordedGame(2, null, noIni);
    when(backglassService.isB2SPluginUsed(2, withoutWindow)).thenReturn(true);
    assertThat(closedWindow.getRunningGameDisplay(VPinScreen.BackGlass, withoutWindow)).isNull();
  }

  private static MonitorInfo vpxMonitor(int id, int x, int y, int width, int height, boolean primary) {
    MonitorInfo monitor = new MonitorInfo();
    monitor.setId(id);
    monitor.setX(x);
    monitor.setY(y);
    monitor.setWidth(width);
    monitor.setHeight(height);
    monitor.setPrimary(primary);
    return monitor;
  }

  private static final List<MonitorInfo> VPX_MONITORS = List.of(
      vpxMonitor(0, 0, 0, 3840, 2160, true), vpxMonitor(1, 3840, 0, 1920, 1080, false), vpxMonitor(2, -1920, 0, 1920, 1080, false));

  @Test
  void vpxWindow_fullscreenCoversTheConfiguredDisplay() {
    Map<String, String> section = Map.of("scoreviewoutput", "1", "scoreviewdisplay", "\"DELL P2419H [-1920, 0]\"", "scoreviewfullscreen", "1");

    FrontendPlayerDisplay display = VPinScreenService.toVpxWindowDisplay(VPinScreen.DMD, DisplayWindow.ScoreView, null, section, VPX_MONITORS);
    assertThat(display).isNotNull();
    assertThat(display.getScreen()).isEqualTo(VPinScreen.DMD);
    assertThat(display.getMonitor()).isEqualTo(2);
    assertThat(List.of(display.getX(), display.getY(), display.getWidth(), display.getHeight())).containsExactly(-1920, 0, 1920, 1080);
  }

  @Test
  void vpxWindow_windowedAtItsPositionInsideTheDisplay() {
    Map<String, String> section = Map.of("backglassoutput", "1", "backglassdisplay", "Generic PnP Monitor [3840, 0]",
        "backglasswndx", "100", "backglasswndy", "50", "backglasswidth", "1280", "backglassheight", "720");

    FrontendPlayerDisplay display = VPinScreenService.toVpxWindowDisplay(VPinScreen.BackGlass, DisplayWindow.Backglass, null, section, VPX_MONITORS);
    assertThat(List.of(display.getX(), display.getY(), display.getWidth(), display.getHeight())).containsExactly(3940, 50, 1280, 720);
  }

  @Test
  void vpxWindow_tooLargeIsScaledAndCentered() {
    // the position does not fit, unknown display: the primary display
    Map<String, String> section = Map.of("topperoutput", "1", "topperdisplay", "Gone [9999, 0]",
        "topperwndx", "3000", "topperwidth", "7680", "topperheight", "1080");

    FrontendPlayerDisplay display = VPinScreenService.toVpxWindowDisplay(VPinScreen.Topper, DisplayWindow.Topper, null, section, VPX_MONITORS);
    assertThat(display.getMonitor()).isZero();
    assertThat(List.of(display.getX(), display.getY(), display.getWidth(), display.getHeight())).containsExactly(0, 810, 3840, 540);
  }

  @Test
  void vpxWindow_disabledOrEmbeddedIsNotRecorded() {
    assertThat(VPinScreenService.toVpxWindowDisplay(VPinScreen.DMD, DisplayWindow.ScoreView, "10.9.0", Map.of(), VPX_MONITORS)).isNull();
    assertThat(VPinScreenService.toVpxWindowDisplay(VPinScreen.DMD, DisplayWindow.ScoreView, "10.9.0", Map.of("scoreviewoutput", "2"), VPX_MONITORS)).isNull();
    assertThat(VPinScreenService.getDisplayWindow(VPinScreen.Menu)).isNull();
    assertThat(VPinScreenService.getDisplayWindow(VPinScreen.DMD)).isEqualTo(DisplayWindow.ScoreView);
  }

  @Test
  void vpxWindow_olderSettingsFormatsUseTheScreenres() {
    // VPX 10.8.1 until 11/2025: display index and "Output" 1 = embedded, 2 = window
    Map<String, String> old = Map.of("scoreviewoutput", "1", "scoreviewdisplay", "1", "scoreviewwndx", "4000");
    assertThat(VPinScreenService.toVpxWindowDisplay(VPinScreen.DMD, DisplayWindow.ScoreView, "10.8.1", old, VPX_MONITORS)).isNull();
    assertThat(VPinScreenService.toVpxWindowDisplay(VPinScreen.DMD, DisplayWindow.ScoreView, null, Map.of("scoreviewoutput", "1"), VPX_MONITORS)).isNull();
    // a VPX 10.9 version identifies the format without a display (the primary one)
    assertThat(VPinScreenService.toVpxWindowDisplay(VPinScreen.DMD, DisplayWindow.ScoreView, "10.9.0", Map.of("scoreviewoutput", "1"), VPX_MONITORS)).isNotNull();
  }

  @Test
  void vpxPlayfield_vpx109() {
    Map<String, String> player = Map.of("playfielddisplay", "Primary [0, 0]", "playfieldfullscreen", "1");

    FrontendPlayerDisplay display = VPinScreenService.toVpxPlayfieldDisplay(null, player, VPX_MONITORS);
    assertThat(display.getScreen()).isEqualTo(VPinScreen.PlayField);
    assertThat(List.of(display.getX(), display.getY(), display.getWidth(), display.getHeight())).containsExactly(0, 0, 3840, 2160);

    // the defaults of VPX 10.9: windowed with 16384 x 16384 pixels, scaled down to the primary display
    display = VPinScreenService.toVpxPlayfieldDisplay("10.9.0", Map.of(), VPX_MONITORS);
    assertThat(List.of(display.getX(), display.getY(), display.getWidth(), display.getHeight())).containsExactly(840, 0, 2160, 2160);
  }

  @Test
  void vpxPlayfield_olderVersionsUseTheScreenres() {
    // VPX 10.8.0
    assertThat(VPinScreenService.toVpxPlayfieldDisplay("10.8.0", Map.of("display", "1", "fullscreen", "1", "width", "1920"), VPX_MONITORS)).isNull();
    // VPX 10.8.1 until 11/2025, display index and desktop coordinates
    assertThat(VPinScreenService.toVpxPlayfieldDisplay("10.8.1", Map.of("playfielddisplay", "1", "playfieldwndx", "3840"), VPX_MONITORS)).isNull();
    assertThat(VPinScreenService.toVpxPlayfieldDisplay(null, Map.of(), VPX_MONITORS)).isNull();
  }

  @Test
  void vpxDisplays_listTheFloatingWindowsOfVpx109() {
    Map<String, Map<String, String>> values = Map.of(
        "player", Map.of("playfielddisplay", "Primary [0, 0]", "playfieldfullscreen", "1"),
        "backglass", Map.of("backglassoutput", "1", "backglassdisplay", "PnP [3840, 0]", "backglassfullscreen", "1"),
        "scoreview", Map.of("scoreviewoutput", "1", "scoreviewdisplay", "PnP [-1920, 0]"),
        "topper", Map.of("topperoutput", "0"));

    assertThat(VPinScreenService.toVpxDisplays("10.9.0", values, VPX_MONITORS, null)).extracting(FrontendPlayerDisplay::getName)
        .containsExactly(VPinScreen.PlayField.name(), VPinScreen.BackGlass.name(), "ScoreView");
    assertThat(VPinScreenService.toVpxDisplays("10.9.0", values, VPX_MONITORS, "VPX 10.9").getLast().getName()).isEqualTo("ScoreView (VPX 10.9)");
    // older versions have no readable windows
    assertThat(VPinScreenService.toVpxDisplays("10.8.0", Map.of("player", Map.of("fullscreen", "1")), VPX_MONITORS, null)).isEmpty();
  }

  @Test
  void vpxDisplays_embeddedWindowsArePlacedInsideThePlayfield() {
    Map<String, Map<String, String>> values = Map.of(
        "player", Map.of("playfielddisplay", "Primary [3840, 0]", "playfieldwidth", "1000", "playfieldheight", "800", "playfieldwndx", "100", "playfieldwndy", "50"),
        "backglass", Map.of("backglassoutput", "2", "backglasswndx", "11", "backglasswndy", "323", "backglasswidth", "564", "backglassheight", "269"),
        // exceeds the right border
        "scoreview", Map.of("scoreviewoutput", "2", "scoreviewwndx", "900", "scoreviewwndy", "47", "scoreviewwidth", "552", "scoreviewheight", "353"),
        "topper", Map.of("topperoutput", "0"));

    List<FrontendPlayerDisplay> displays = VPinScreenService.toVpxDisplays("10.9.0", values, VPX_MONITORS, null);
    assertThat(displays).extracting(FrontendPlayerDisplay::getName).containsExactly("PlayField", "BackGlass", "ScoreView");
    assertThat(displays).extracting(FrontendPlayerDisplay::isEmbedded).containsExactly(false, true, true);
    assertThat(displays.get(1).toString()).isEqualTo("BackGlass [3951/373 - 564x269]");
    assertThat(displays.get(2).toString()).isEqualTo("ScoreView [4388/97 - 552x353]");
  }

  @Test
  void vpxDisplays_windowsWithoutASizeUseTheDefaultOfVpx() {
    Map<String, Map<String, String>> values = Map.of(
        "player", Map.of("playfielddisplay", "Primary [0, 0]", "playfieldfullscreen", "1"),
        "backglass", Map.of("backglassoutput", "2"),
        "scoreview", Map.of("scoreviewoutput", "1"));

    List<FrontendPlayerDisplay> displays = VPinScreenService.toVpxDisplays("10.9.0", values, VPX_MONITORS, null);
    assertThat(displays.get(1).toString()).isEqualTo("BackGlass [0/0 - 960x1706]");
    assertThat(displays.get(2).toString()).isEqualTo("ScoreView [1440/227 - 960x1706]");
  }

  private static Map<String, String> outputValues(int outputMode, Map<String, String> scoreView) {
    Map<String, Map<String, String>> values = Map.of(
        "player", Map.of("playfielddisplay", "Primary [0, 0]", "playfieldfullscreen", "1"), "scoreview", scoreView);
    return VPinScreenService.toVpxOutputValues("10.9.0", values, DisplayWindow.ScoreView, outputMode, VPX_MONITORS);
  }

  @Test
  void vpxOutput_keepsTheSizeAndPosition() {
    Map<String, String> placed = Map.of("scoreviewoutput", "2", "scoreviewwndx", "164", "scoreviewwndy", "483", "scoreviewwidth", "649", "scoreviewheight", "344");
    assertThat(outputValues(0, placed)).isEqualTo(Map.of("ScoreViewOutput", "0"));
    assertThat(outputValues(1, placed)).isEqualTo(Map.of("ScoreViewOutput", "1"));
  }

  @Test
  void vpxOutput_clearsTheSizeOfWindowsThatWouldCoverThePlayfield() {
    Map<String, String> unset = Map.of("scoreviewoutput", "0", "scoreviewwndx", "0", "scoreviewwndy", "0", "scoreviewwidth", "16384", "scoreviewheight", "16384");
    Map<String, String> cleared = Map.of("ScoreViewWndX", "", "ScoreViewWndY", "", "ScoreViewWidth", "", "ScoreViewHeight", "");
    assertThat(outputValues(0, unset)).containsOnlyKeys("ScoreViewOutput");
    assertThat(outputValues(1, unset)).containsEntry("ScoreViewOutput", "1").containsAllEntriesOf(cleared);
    assertThat(outputValues(2, unset)).containsEntry("ScoreViewOutput", "2").containsAllEntriesOf(cleared);

    // fullscreen on the display of the playfield, the size is kept
    assertThat(outputValues(1, Map.of("scoreviewfullscreen", "1", "scoreviewwidth", "649", "scoreviewheight", "344")))
        .isEqualTo(Map.of("ScoreViewOutput", "1", "ScoreViewFullScreen", "0"));
    // its own display may be covered
    assertThat(outputValues(1, Map.of("scoreviewdisplay", "DELL [-1920, 0]", "scoreviewfullscreen", "1", "scoreviewwidth", "16384", "scoreviewheight", "16384")))
        .isEqualTo(Map.of("ScoreViewOutput", "1"));
  }

  private static Map<String, String> placementValues(int monitorId, int fullScreenMode, Map<String, String> scoreView) {
    Map<String, Map<String, String>> values = Map.of(
        "player", Map.of("playfielddisplay", "Primary [0, 0]", "playfieldfullscreen", "1"), "scoreview", scoreView);
    return VPinScreenService.toVpxPlacementValues("10.9.0", values, DisplayWindow.ScoreView, monitorId, fullScreenMode, namedMonitors());
  }

  /** like on Windows, where the names of the displays are known */
  private static List<MonitorInfo> namedMonitors() {
    MonitorInfo primary = vpxMonitor(0, 0, 0, 3840, 2160, true);
    primary.setVpxDisplayId("Primary [0, 0]");
    MonitorInfo right = vpxMonitor(1, 3840, 0, 1920, 1080, false);
    right.setVpxDisplayId("PnP [3840, 0]");
    MonitorInfo left = vpxMonitor(2, -1920, 0, 1920, 1080, false);
    left.setVpxDisplayId("DELL [-1920, 0]");
    return List.of(primary, right, left);
  }

  @Test
  void findVpxDisplay_waylandPositionDiffersFromTheMonitor() {
    MonitorInfo primary = vpxMonitor(0, 0, 0, 3840, 2160, true);
    primary.setVpxDisplayId("Primary [0, 0]");
    MonitorInfo right = vpxMonitor(1, 3840, 0, 1920, 1080, false);
    right.setVpxDisplayId("PnP [2560, 0]");
    assertThat(VPinScreenService.findVpxDisplay("PnP [2560, 0]", List.of(primary, right))).isSameAs(right);
  }

  @Test
  void vpxPlacement_windowedKeepsAUsableSize() {
    Map<String, String> placed = Map.of("scoreviewdisplay", "DELL [-1920, 0]", "scoreviewfullscreen", "1", "scoreviewwidth", "649", "scoreviewheight", "344");
    assertThat(placementValues(2, 0, placed)).isEqualTo(Map.of("ScoreViewFullScreen", "0"));
    assertThat(placementValues(2, 1, placed)).isEqualTo(Map.of("ScoreViewFullScreen", "1"));
    assertThat(placementValues(1, 0, placed)).isEqualTo(Map.of("ScoreViewDisplay", "PnP [3840, 0]", "ScoreViewFullScreen", "0"));
    assertThat(placementValues(1, 1, placed)).isEqualTo(Map.of("ScoreViewDisplay", "PnP [3840, 0]", "ScoreViewFullScreen", "1"));
  }

  @Test
  void vpxPlacement_windowedWithoutASizeCoversItsDisplay() {
    Map<String, String> covering = Map.of("ScoreViewFullScreen", "0", "ScoreViewWndX", "0", "ScoreViewWndY", "0", "ScoreViewWidth", "1920", "ScoreViewHeight", "1080");
    assertThat(placementValues(2, 0, Map.of("scoreviewdisplay", "DELL [-1920, 0]"))).isEqualTo(covering);
    assertThat(placementValues(2, 0, Map.of("scoreviewdisplay", "DELL [-1920, 0]", "scoreviewwidth", "16384", "scoreviewheight", "16384"))).isEqualTo(covering);

    // never on the playfield, also if the window covered its old, smaller display
    Map<String, String> cleared = Map.of("ScoreViewWndX", "", "ScoreViewWndY", "", "ScoreViewWidth", "", "ScoreViewHeight", "");
    assertThat(placementValues(0, 0, Map.of("scoreviewwidth", "16384", "scoreviewheight", "16384")))
        .hasSize(5).containsEntry("ScoreViewFullScreen", "0").containsAllEntriesOf(cleared);
    assertThat(placementValues(0, 0, Map.of("scoreviewdisplay", "DELL [-1920, 0]", "scoreviewwidth", "1920", "scoreviewheight", "1080")))
        .hasSize(6).containsEntry("ScoreViewDisplay", "Primary [0, 0]").containsAllEntriesOf(cleared);
  }

  @Test
  void vpxPlacement_replacesTheNameOfAnOldMonitor() {
    assertThat(placementValues(2, 1, Map.of("scoreviewdisplay", "Old [-1920, 0]")))
        .isEqualTo(Map.of("ScoreViewDisplay", "DELL [-1920, 0]", "ScoreViewFullScreen", "1"));
  }

  /** X11 names may start with a space, VPX 10.9 build 7546 saves them in quotes */
  @Test
  void vpxPlacement_displayNameWithOuterSpaces() {
    MonitorInfo primary = vpxMonitor(0, 0, 0, 3840, 2160, true);
    primary.setVpxDisplayId("Primary [0, 0]");
    MonitorInfo right = vpxMonitor(1, 3840, 0, 1920, 1080, false);
    right.setVpxDisplayId(" HP X27 [3840, 0]");
    List<MonitorInfo> monitors = List.of(primary, right);
    Map<String, Map<String, String>> unplaced = Map.of("scoreview", Map.of());
    Map<String, Map<String, String>> placed = Map.of("scoreview", Map.of("scoreviewdisplay", " HP X27 [3840, 0]"));
    Map<String, Map<String, String>> trimmed = Map.of("scoreview", Map.of("scoreviewdisplay", "HP X27 [3840, 0]"));

    Map<String, String> quoted = Map.of("ScoreViewDisplay", "\" HP X27 [3840, 0]\"", "ScoreViewFullScreen", "1");
    assertThat(VPinScreenService.toVpxPlacementValues("10.9.0", unplaced, DisplayWindow.ScoreView, 1, 1, monitors)).isEqualTo(quoted);
    assertThat(VPinScreenService.toVpxPlacementValues("10.9.0", trimmed, DisplayWindow.ScoreView, 1, 1, monitors)).isEqualTo(quoted);
    assertThat(VPinScreenService.toVpxPlacementValues("10.9.0", placed, DisplayWindow.ScoreView, 1, 1, monitors))
        .isEqualTo(Map.of("ScoreViewFullScreen", "1"));
    assertThat(VPinScreenService.findVpxDisplay(" HP X27 [3840, 0]", monitors)).isSameAs(right);
  }

  @Test
  void vpxPlacement_unknownDisplayNames() {
    Map<String, Map<String, String>> values = Map.of("backglass", Map.of("backglassdisplay", "PnP [3840, 0]"));
    assertThat(VPinScreenService.getVpxWindowMonitors("10.9.0", values, VPX_MONITORS)).extracting(MonitorInfo::getId).containsExactly(0, 1);
    assertThat(VPinScreenService.getVpxWindowMonitors("10.9.0", values, namedMonitors())).hasSize(3);
    assertThatThrownBy(() -> VPinScreenService.toVpxPlacementValues("10.9.0", values, DisplayWindow.ScoreView, 2, 0, VPX_MONITORS))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void screenSummary_withFrontend_listsTheVpxWindowsOncePerIni(@TempDir File folder) throws Exception {
    File ini = new File(folder, "VPinballX.ini");
    Files.writeString(ini.toPath(), "");
    GameEmulator vpx = vpxEmulator(1, "VPX");
    GameEmulator sameIni = vpxEmulator(2, "VPX Copy");
    FrontendConnector connector = mock(FrontendConnector.class);
    when(emulatorService.getGameEmulators()).thenReturn(List.of(vpx, sameIni));
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    when(frontendService.getFrontendPlayerDisplays(true)).thenReturn(List.of(new FrontendPlayerDisplay(VPinScreen.PlayField)));
    when(systemService.getFrontendType()).thenReturn(FrontendType.PinballX);
    when(systemService.getMonitorInfos()).thenReturn(VPX_MONITORS);
    when(vpxService.getVPXFile(any())).thenReturn(ini);
    when(vpxSettingsService.isIniCreated(any())).thenReturn(true);
    when(vpxSettingsService.getIniValues(any())).thenReturn(Map.of("scoreview", Map.of("scoreviewoutput", "2")));

    FrontendScreenSummary summary = service.getScreenSummary();
    assertThat(summary.getErrors()).isEmpty();
    assertThat(summary.getFrontendDisplays()).hasSize(1);
    assertThat(summary.getVpxDisplaysDisplays()).extracting(FrontendPlayerDisplay::getName).containsExactly("PlayField (VPX)", "ScoreView (VPX)");
    assertThat(summary.getVpxDisplaysDisplays()).allSatisfy(d -> assertThat(d.getConfigFile().getEmulatorId()).isEqualTo(1));
  }

  @Test
  void screenSummary_listsEnabledWindowsWithoutADisplay() {
    // the values VPX 10.9 writes for a window that has never been placed
    Map<String, Map<String, String>> values = new java.util.HashMap<>();
    values.put("player", Map.of("playfielddisplay", "Primary [0, 0]", "playfieldfullscreen", "1"));
    for (String window : List.of("backglass", "scoreview", "topper")) {
      values.put(window, Map.of(window + "output", "1", window + "wndx", "0", window + "wndy", "0", window + "width", "16384", window + "height", "16384"));
    }
    GameEmulator vpx = vpxEmulator(1, "VPX");
    when(emulatorService.getGameEmulators()).thenReturn(List.of(vpx));
    FrontendConnector connector = mock(FrontendConnector.class);
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    when(systemService.getFrontendType()).thenReturn(FrontendType.Popper);
    when(systemService.getMonitorInfos()).thenReturn(VPX_MONITORS);
    when(vpxSettingsService.isIniCreated(any())).thenReturn(true);
    when(vpxSettingsService.getIniValues(any())).thenReturn(values);

    assertThat(service.getScreenSummary().getVpxDisplaysDisplays()).extracting(FrontendPlayerDisplay::getName)
        .containsExactly("PlayField", "BackGlass", "ScoreView", "Topper");
  }

  @Test
  void screenSummary_vpxWindowsAreNotEditableUntilVpxCreatedItsIni() {
    GameEmulator vpx = vpxEmulator(1, "VPX");
    FrontendConnector connector = mock(FrontendConnector.class);
    when(emulatorService.getGameEmulators()).thenReturn(List.of(vpx));
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    when(systemService.getFrontendType()).thenReturn(FrontendType.PinballX);
    when(systemService.getMonitorInfos()).thenReturn(VPX_MONITORS);

    assertThat(service.getScreenSummary().getVpxDisplaysDisplays()).isNotEmpty().allSatisfy(d -> {
      assertThat(d.getEditing()).isNull();
      assertThat(d.getConfigFile()).isNull();
      assertThat(d.getMissingIniPath()).isEqualTo("VPinballX.ini");
    });
  }

  // ---- updateDisplay ----

  private static DisplayUpdate update(VPinScreen screen, int areaId, int x, int y, int width, int height, boolean fullscreen) {
    DisplayUpdate update = new DisplayUpdate();
    update.setTarget(DisplayUpdate.Target.ScreenRes);
    update.setScreen(screen);
    update.setAreaId(areaId);
    update.setX(x);
    update.setY(y);
    update.setWidth(width);
    update.setHeight(height);
    update.setFullscreen(fullscreen);
    return update;
  }

  @Test
  void screenResUpdate_backglassMovedToOtherMonitor_fullDmdStays() {
    // backglass on DISPLAY3 at 3840, the full DMD on DISPLAY1 at 5760
    DirectB2sScreenRes res = screenRes("3", 1920, 0);
    VPinScreenService.applyScreenResUpdate(res, update(VPinScreen.BackGlass, 1, 10, 20, 800, 600, false), enumeratedMonitors());

    assertThat(res.getBackglassDisplay()).isEqualTo("1");
    assertThat(List.of(res.getBackglassX(), res.getBackglassY(), res.getBackglassWidth(), res.getBackglassHeight())).containsExactly(10, 20, 800, 600);
    // still at 5760/0
    assertThat(List.of(res.getDmdX(), res.getDmdY(), res.getDmdWidth())).containsExactly(-10, -20, 1920);
  }

  @Test
  void screenResUpdate_keepsTheNotationOfTheMonitor() {
    for (String[] display : new String[][]{{"@3840", "@5760"}, {"=2", "=3"}}) {
      DirectB2sScreenRes res = screenRes(display[0], 0, 0);
      VPinScreenService.applyScreenResUpdate(res, update(VPinScreen.BackGlass, 1, 0, 0, 800, 600, false), enumeratedMonitors());
      assertThat(res.getBackglassDisplay()).isEqualTo(display[1]);
    }
  }

  @Test
  void screenResUpdate_fullDmdIsRelativeToTheBackglass() {
    DirectB2sScreenRes res = screenRes("3", 0, 0);
    res.setBackglassX(100);
    VPinScreenService.applyScreenResUpdate(res, update(VPinScreen.Menu, 1, 50, 60, 512, 128, false), enumeratedMonitors());

    assertThat(res.getBackglassDisplay()).isEqualTo("3");
    assertThat(res.getBackglassX()).isEqualTo(100);
    assertThat(List.of(res.getDmdX(), res.getDmdY(), res.getDmdWidth(), res.getDmdHeight())).containsExactly(1870, 60, 512, 128);
  }

  @Test
  void screenResUpdate_backgroundScalesTheBackglassInside() {
    DirectB2sScreenRes res = screenRes("3", 0, 0);
    res.setVersion("# V2.0.0");
    res.setBackgroundWidth(1920);
    res.setBackgroundHeight(1080);
    res.setBackglassX(240);
    res.setBackglassWidth(1440);
    VPinScreenService.applyScreenResUpdate(res, update(VPinScreen.BackGlass, 2, 100, 0, 960, 540, false), enumeratedMonitors());

    assertThat(List.of(res.getBackgroundX(), res.getBackgroundY(), res.getBackgroundWidth(), res.getBackgroundHeight())).containsExactly(100, 0, 960, 540);
    assertThat(List.of(res.getBackglassX(), res.getBackglassWidth(), res.getBackglassHeight())).containsExactly(220, 720, 540);
    // the DMD was at 240
    assertThat(res.getBackglassX() + res.getDmdX()).isEqualTo(240);
  }

  private static FrontendPlayerDisplay popperDisplay(String section, VPinScreen screen, int x, int y) {
    FrontendPlayerDisplay display = new FrontendPlayerDisplay();
    display.setTechnicalName(section);
    display.setName(section);
    display.setScreen(screen);
    display.setX(x);
    display.setY(y);
    display.setWidth(800);
    display.setHeight(600);
    return display;
  }

  @Test
  void frontendUpdate_isWrittenInDesktopCoordinates() throws Exception {
    // the wheel bar has no VPinScreen, only the section identifies it
    FrontendPlayerDisplay wheelBar = popperDisplay("INFO6", null, 0, 0);
    FrontendConnector connector = mock(FrontendConnector.class);
    when(connector.isDisplayEditingSupported()).thenReturn(true);
    when(connector.getFrontendPlayerDisplays()).thenReturn(List.of(popperDisplay("INFO2", VPinScreen.BackGlass, 0, 0), wheelBar));
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    when(systemService.getMonitorInfos()).thenReturn(enumeratedMonitors());

    DisplayUpdate update = update(null, 2, -10, 20, 640, 480, false);
    update.setTarget(DisplayUpdate.Target.Frontend);
    update.setTechnicalName("INFO6");
    service.updateDisplay(update);

    verify(connector).updateFrontendPlayerDisplay(wheelBar, enumeratedMonitors().get(1), false);
    assertThat(List.of(wheelBar.getX(), wheelBar.getY(), wheelBar.getWidth(), wheelBar.getHeight())).containsExactly(3830, 20, 640, 480);
    verify(frontendService).getFrontendPlayerDisplays(true);
  }

  @Test
  void frontendUpdate_fullscreenCoversTheMonitor_onlyIfSupported() throws Exception {
    FrontendPlayerDisplay backglass = popperDisplay("BackglassWindow", VPinScreen.BackGlass, 0, 0);
    FrontendConnector connector = mock(FrontendConnector.class);
    when(connector.isDisplayEditingSupported()).thenReturn(true);
    when(connector.getFrontendPlayerDisplays()).thenReturn(List.of(backglass));
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    List<MonitorInfo> monitors = enumeratedMonitors();
    when(systemService.getMonitorInfos()).thenReturn(monitors);

    DisplayUpdate update = update(VPinScreen.BackGlass, 2, 10, 20, 640, 480, true);
    update.setTarget(DisplayUpdate.Target.Frontend);
    update.setTechnicalName("BackglassWindow");
    assertThatThrownBy(() -> service.updateDisplay(update)).isInstanceOf(IllegalArgumentException.class);

    backglass.setEditing(DisplayEditing.withFullscreen(false));
    service.updateDisplay(update);
    verify(connector).updateFrontendPlayerDisplay(backglass, monitors.get(1), true);
    assertThat(List.of(backglass.getX(), backglass.getY(), backglass.getWidth(), backglass.getHeight())).containsExactly(3840, 0, 1920, 1080);
  }

  @Test
  void frontendUpdate_isRejectedWhileTheFrontendIsRunning() throws Exception {
    FrontendConnector connector = mock(FrontendConnector.class);
    when(connector.isDisplayEditingSupported()).thenReturn(true);
    when(connector.isFrontendRunning()).thenReturn(true);
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    DisplayUpdate update = update(VPinScreen.BackGlass, 2, 0, 0, 640, 480, false);
    update.setTarget(DisplayUpdate.Target.Frontend);
    update.setTechnicalName("INFO2");
    assertThatThrownBy(() -> service.updateDisplay(update)).isInstanceOf(IllegalStateException.class);
    verify(connector, never()).updateFrontendPlayerDisplay(any(), any(), anyBoolean());
  }

  @Test
  void frontendUpdate_unsupportedFrontend_isRejected() {
    when(frontendService.getFrontendConnector()).thenReturn(mock(FrontendConnector.class));
    when(systemService.getMonitorInfos()).thenReturn(enumeratedMonitors());
    DisplayUpdate update = update(VPinScreen.BackGlass, 2, 0, 0, 640, 480, false);
    update.setTarget(DisplayUpdate.Target.Frontend);
    update.setTechnicalName("BackGlass");
    assertThatThrownBy(() -> service.updateDisplay(update)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void screenSummary_frontendDisplaysAreEditableOnTheirMonitor() {
    FrontendConnector connector = mock(FrontendConnector.class);
    when(connector.isDisplayEditingSupported()).thenReturn(true);
    when(frontendService.getFrontendConnector()).thenReturn(connector);
    when(frontendService.getFrontendPlayerDisplays(true)).thenReturn(List.of(
        popperDisplay("INFO2", VPinScreen.BackGlass, 3900, 10),
        // on none of the monitors
        popperDisplay("INFO1", VPinScreen.DMD, 0, 5000)));
    when(systemService.getFrontendType()).thenReturn(FrontendType.PinballX);
    when(systemService.getMonitorInfos()).thenReturn(enumeratedMonitors());

    List<FrontendPlayerDisplay> displays = service.getScreenSummary().getFrontendDisplays();
    assertThat(displays).extracting(d -> d.getEditing().getAreaId()).containsExactly(2, 3);
    assertThat(displays).allSatisfy(d -> {
      assertThat(d.getEditing().getTarget()).isEqualTo(DisplayUpdate.Target.Frontend);
      assertThat(d.getEditing().getAreas()).hasSize(3);
    });
  }

  private static final Map<String, Map<String, String>> VPX_VALUES = Map.of(
      "player", Map.of("playfielddisplay", "Primary [0, 0]", "playfieldwidth", "2000", "playfieldheight", "1000"),
      "backglass", Map.of("backglassoutput", "1", "backglassdisplay", "PnP [3840, 0]", "backglassfullscreen", "1"),
      "scoreview", Map.of("scoreviewoutput", "2", "scoreviewwidth", "500", "scoreviewheight", "200"));

  @Test
  void vpxUpdate_monitorAndFullscreen() {
    // to the display of the playfield, windowed
    assertThat(VPinScreenService.toVpxIniValues("10.9.0", VPX_VALUES, update(VPinScreen.BackGlass, 0, 10, 20, 800, 600, false), VPX_MONITORS))
        .containsExactlyInAnyOrderEntriesOf(Map.of("BackglassDisplay", "Primary [0, 0]", "BackglassFullScreen", "0",
            "BackglassWndX", "10", "BackglassWndY", "20", "BackglassWidth", "800", "BackglassHeight", "600"));
    // fullscreen on the other monitor
    assertThat(VPinScreenService.toVpxIniValues("10.9.0", VPX_VALUES, update(VPinScreen.PlayField, 1, 0, 0, 0, 0, true), VPX_MONITORS))
        .containsExactlyInAnyOrderEntriesOf(Map.of("PlayfieldDisplay", "PnP [3840, 0]", "PlayfieldFullScreen", "1"));
    // the name of the third display is unknown
    assertThatThrownBy(() -> VPinScreenService.toVpxIniValues("10.9.0", VPX_VALUES, update(VPinScreen.BackGlass, 2, 0, 0, 800, 600, false), VPX_MONITORS))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void vpxUpdate_embeddedWindowMustBeInsideThePlayfield() {
    assertThat(VPinScreenService.toVpxIniValues("10.9.0", VPX_VALUES, update(VPinScreen.DMD, DisplayArea.PLAYFIELD, 1500, 0, 500, 200, false), VPX_MONITORS))
        .containsExactlyInAnyOrderEntriesOf(Map.of("ScoreViewWndX", "1500", "ScoreViewWndY", "0", "ScoreViewWidth", "500", "ScoreViewHeight", "200"));
    assertThatThrownBy(() -> VPinScreenService.toVpxIniValues("10.9.0", VPX_VALUES, update(VPinScreen.DMD, DisplayArea.PLAYFIELD, 1501, 0, 500, 200, false), VPX_MONITORS))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static GameEmulator vpxEmulator(int id, String name) {
    GameEmulator emulator = new GameEmulator();
    emulator.setId(id);
    emulator.setName(name);
    emulator.setType(EmulatorType.VisualPinball);
    emulator.setEnabled(true);
    emulator.setEmulatorVersion("10.9.0");
    return emulator;
  }
}
