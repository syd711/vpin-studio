package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.monitor.MonitoringSettings;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.imageio.ImageIO;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class ScreenshotServiceTest {

  @Mock
  private PreferencesService preferencesService;

  @Mock
  private RecorderService recorderService;

  @Mock
  private ScreenDmdRecorder screenDmdRecorder;

  @Mock
  private GameService gameService;

  @Mock
  private GameStatusService gameStatusService;

  @Mock
  private SystemService systemService;

  @Mock
  private PlayerService playerService;

  @Mock
  private HighscoreService highscoreService;

  @Mock
  private ScreenPreviewService screenPreviewService;

  @InjectMocks
  private ScreenshotService screenshotService;

  private String originalResources;

  @BeforeEach
  void saveResources() {
    originalResources = SystemService.RESOURCES;
  }

  @AfterEach
  void restoreResources() {
    SystemService.RESOURCES = originalResources;
  }

  @Test
  void takeScreenshots_skipsScreensDisabledInTheCabinetMonitor(@TempDir Path tempDir) throws Exception {
    SystemService.RESOURCES = tempDir.toAbsolutePath() + "/";
    MonitoringSettings settings = new MonitoringSettings();
    settings.setDisabledScreens(new ArrayList<>(List.of(VPinScreen.Topper)));
    when(preferencesService.getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class)).thenReturn(settings);
    FrontendPlayerDisplay topper = new FrontendPlayerDisplay();
    topper.setScreen(VPinScreen.Topper);
    when(recorderService.getRecordingScreens()).thenReturn(List.of(topper));

    screenshotService.takeScreenshots(-1);

    verify(recorderService, never()).captureScreen(any());
  }

  @Test
  void takeScreenshots_skipsFailedScreens(@TempDir Path tempDir) throws Exception {
    when(preferencesService.getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class)).thenReturn(new MonitoringSettings());
    FrontendPlayerDisplay playfield = new FrontendPlayerDisplay(VPinScreen.PlayField);
    FrontendPlayerDisplay backglass = new FrontendPlayerDisplay(VPinScreen.BackGlass);
    FrontendPlayerDisplay topper = new FrontendPlayerDisplay(VPinScreen.Topper);
    when(recorderService.getRecordingScreens()).thenReturn(List.of(playfield, backglass, topper));
    when(recorderService.captureScreen(playfield)).thenReturn(image(90, 160));
    when(recorderService.captureScreen(backglass)).thenReturn(image(100, 50));
    when(recorderService.captureScreen(topper)).thenReturn(null);

    File archive = tempDir.resolve("screenshots.zip").toFile();
    screenshotService.takeScreenshots(archive, false);

    try (ZipFile zip = new ZipFile(archive)) {
      assertEquals(List.of("screenshot-PlayField.jpg", "screenshot-BackGlass.jpg", "screenshot-summary.jpg"),
          zip.stream().map(ZipEntry::getName).toList());
    }
  }

  @Test
  void takeScreenshots_rotatesLandscapePlayfield(@TempDir Path tempDir) throws Exception {
    // the Spring tests of the same run switch to headless mode, the rotation needs a display
    assumeFalse(GraphicsEnvironment.isHeadless());
    when(preferencesService.getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class)).thenReturn(new MonitoringSettings());
    FrontendPlayerDisplay playfield = new FrontendPlayerDisplay(VPinScreen.PlayField);
    when(recorderService.getRecordingScreens()).thenReturn(List.of(playfield));
    when(recorderService.captureScreen(playfield)).thenReturn(image(160, 90));

    File archive = tempDir.resolve("screenshots.zip").toFile();
    screenshotService.takeScreenshots(archive, false);

    try (ZipFile zip = new ZipFile(archive)) {
      BufferedImage image = ImageIO.read(zip.getInputStream(zip.getEntry("screenshot-PlayField.jpg")));
      assertEquals(90, image.getWidth());
      assertEquals(160, image.getHeight());
    }
  }

  @Test
  void takeScreenshots_keepsPortraitPlayfield(@TempDir Path tempDir) throws Exception {
    when(preferencesService.getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class)).thenReturn(new MonitoringSettings());
    FrontendPlayerDisplay playfield = new FrontendPlayerDisplay(VPinScreen.PlayField);
    when(recorderService.getRecordingScreens()).thenReturn(List.of(playfield));
    when(recorderService.captureScreen(playfield)).thenReturn(image(90, 160));

    File archive = tempDir.resolve("screenshots.zip").toFile();
    screenshotService.takeScreenshots(archive, false);

    try (ZipFile zip = new ZipFile(archive)) {
      assertEquals(90, ImageIO.read(zip.getInputStream(zip.getEntry("screenshot-PlayField.jpg"))).getWidth());
    }
  }

  @Test
  void takeScreenshots_ofMonitors(@TempDir Path tempDir) throws Exception {
    MonitorInfo monitor = new MonitorInfo();
    monitor.setId(2);
    when(systemService.getMonitorInfos()).thenReturn(List.of(monitor));
    when(screenPreviewService.capture(monitor)).thenReturn(image(100, 50));

    File archive = tempDir.resolve("screenshots.zip").toFile();
    screenshotService.takeScreenshots(archive, true);

    try (ZipFile zip = new ZipFile(archive)) {
      assertNotNull(zip.getEntry("screenshot-monitor-2.jpg"));
    }
  }

  @Test
  void takeScreenshots_failsWithoutImages(@TempDir Path tempDir) {
    when(systemService.getMonitorInfos()).thenReturn(List.of());

    File archive = tempDir.resolve("screenshots.zip").toFile();
    assertThrows(IOException.class, () -> screenshotService.takeScreenshots(archive, true));
    assertFalse(archive.exists());
  }

  private static BufferedImage image(int width, int height) {
    return new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
  }

  @Test
  void getScreenshotFile_returnsFileWithUuidName(@TempDir Path tempDir) {
    SystemService.RESOURCES = tempDir.toAbsolutePath() + "/";
    String uuid = UUID.randomUUID().toString();

    File result = screenshotService.getScreenshotFile(uuid);

    assertNotNull(result);
    assertEquals(uuid + ".png", result.getName());
    assertTrue(result.getParentFile().exists());
    assertTrue(result.getParentFile().getName().equals("screenshots"));
  }

  @Test
  void getScreenshotFile_createsScreenshotsFolder_whenMissing(@TempDir Path tempDir) {
    SystemService.RESOURCES = tempDir.toAbsolutePath() + "/";
    String uuid = "test-uuid-123";

    File screenshotFolder = new File(tempDir.toFile(), "screenshots");
    assertFalse(screenshotFolder.exists());

    screenshotService.getScreenshotFile(uuid);

    assertTrue(screenshotFolder.exists());
  }

  @Test
  void getScreenshotFile_usesNullLiteral_whenUuidAndLastIdAreNull(@TempDir Path tempDir) {
    SystemService.RESOURCES = tempDir.toAbsolutePath() + "/";

    File result = screenshotService.getScreenshotFile(null);

    assertNotNull(result);
    assertEquals("null.png", result.getName());
  }
}
