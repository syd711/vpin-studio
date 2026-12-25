package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.commons.fx.ImageUtil;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.monitor.MonitoringSettings;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static de.mephisto.vpin.commons.SystemInfo.RESOURCES;
import static de.mephisto.vpin.commons.fx.ImageUtil.*;

@Service
public class ScreenshotService {
  private final static Logger LOG = LoggerFactory.getLogger(RecorderService.class);
  public static final boolean WRITE_SCORE = false;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private RecorderService recorderService;

  @Autowired
  private ScreenDmdRecorder screenDmdRecorder;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameStatusService gameStatusService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private PlayerService playerService;

  @Autowired
  private ActivePlayerService activePlayerService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private ScreenPreviewService screenPreviewService;


  private String lastScreenShotId = null;

  public InputStream takeScreenshot(boolean rotateMain) {
    try {
      BufferedImage bufferedImage = takeMonitorsScreenshots(rotateMain);
      byte[] bytes = toBytes(bufferedImage);
      return new ByteArrayInputStream(bytes);
    }
    catch (Exception e) {
      LOG.error("Failed to read screenshot image: {}", e.getMessage(), e);
    }
    return new ByteArrayInputStream(new byte[]{});
  }

  public String screenshot(boolean rotateMain) {
    lastScreenShotId = UUID.randomUUID().toString();

    BufferedImage bufferedImage = takeMonitorsScreenshots(rotateMain);
    //return as fast as possible to speed up pause menu show
    new Thread(() -> {
      try {
        Thread.currentThread().setName("Screenshot Writer " + lastScreenShotId);
        writeScore(bufferedImage);
        byte[] bytes = toBytes(bufferedImage);
        File screenshot = getScreenshotFile(lastScreenShotId);
        FileOutputStream out = new FileOutputStream(screenshot);
        IOUtils.write(bytes, out);
        out.close();
      }
      catch (IOException e) {
        LOG.error("Failed to write screenshot: {}", e.getMessage(), e);
      }
    }).start();
    return lastScreenShotId;
  }

  private void writeScore(BufferedImage bufferedImage) {
    if (!WRITE_SCORE) {
      return;
    }

    Player adminPlayer = activePlayerService.getActivePlayer();
    if (adminPlayer != null) {
      if (gameStatusService.getStatus() != null) {
        GameStatus status = gameStatusService.getStatus();
        Game game = gameService.getGame(status.getGameId());
        if (game != null) {
          highscoreService.scanScore(game, EventOrigin.COMPETITION_UPDATE);
          ScoreSummary scoreSummary = highscoreService.getScoreSummary(-1, game);
          Optional<Score> score = scoreSummary.getScores().stream().filter(s -> s.getPlayer() != null && s.getPlayer().equals(adminPlayer)).findFirst();
          if (score.isPresent()) {
            Graphics g = bufferedImage.getGraphics();
            Graphics2D g2d = (Graphics2D) g.create();
            g2d.setColor(Color.WHITE);
            g2d.setFont(new Font("Digital Counter 7", Font.BOLD, 48));
            g2d.drawString(score.get().getFormattedScore(), 12, 60);
          }
        }
      }
    }
  }

  public File getScreenshotFile(@Nullable String uuid) {
    File screenshotFolder = new File(RESOURCES, "screenshots");
    if (!screenshotFolder.exists()) {
      screenshotFolder.mkdirs();
    }
    String id = uuid != null ? uuid : lastScreenShotId;
    File screenshot = new File(screenshotFolder, id + ".png");
    screenshot.deleteOnExit();
    return screenshot;
  }


  /**
   * The not streamed version
   */
  public void takeScreenshots(int gameId) {
    try {
      Game game = gameId > 0 ? gameService.getGame(gameId) : null;

      File targetFolder = new File(SystemService.RESOURCES, "screenshots/");
      if (!targetFolder.exists() && !targetFolder.mkdirs()) {
        LOG.error("Failed to create screenshot folder: {}", targetFolder.getAbsolutePath());
        return;
      }

      String dateSuffix = DateUtil.formatTimeString(new Date()) + ".zip";
      String name = game != null ? FileUtils.replaceWindowsChars(game.getGameDisplayName()) + dateSuffix : "menu-" + dateSuffix;
      File target = new File(targetFolder, name);
      writeScreenshots(target, takeVPinScreenScreenshots(getDisabledScreens()));
    }
    catch (IOException e) {
      LOG.error("Failed to write internal screenshots: {}", e.getMessage(), e);
    }
  }

  /**
   * @param monitors true for the monitors, false for the screens that are enabled in the cabinet monitor
   * @throws IOException if there is no screenshot
   */
  public void takeScreenshots(@NonNull File targetArchive, boolean monitors) throws IOException {
    writeScreenshots(targetArchive, monitors ? takeMonitorScreenshots() : takeVPinScreenScreenshots(getDisabledScreens()));
  }

  /**
   * The screens that are switched off in the cabinet monitor.
   */
  private List<VPinScreen> getDisabledScreens() {
    MonitoringSettings monitoringSettings = preferencesService.getJsonPreference(PreferenceNames.MONITORING_SETTINGS, MonitoringSettings.class);
    return monitoringSettings.getDisabledScreens();
  }

  /**
   * @param images the images by the names of their files in the archive
   */
  private void writeScreenshots(@NonNull File targetArchive, @NonNull Map<String, BufferedImage> images) throws IOException {
    if (images.isEmpty()) {
      throw new IOException("No screen could be captured.");
    }
    for (BufferedImage image : images.values()) {
      drawTimestamp(image);
    }
    Map<String, BufferedImage> entries = new LinkedHashMap<>(images);
    BufferedImage summaryImage = generateSummaryImage(new ArrayList<>(images.values()));
    if (summaryImage != null) {
      entries.put("screenshot-summary.jpg", summaryImage);
    }

    try (ZipOutputStream zipOut = new ZipOutputStream(new FileOutputStream(targetArchive))) {
      for (Map.Entry<String, BufferedImage> entry : entries.entrySet()) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeJPG(entry.getValue(), out);
        zipOut.putNextEntry(new ZipEntry(entry.getKey()));
        zipOut.write(out.toByteArray());
        zipOut.closeEntry();
      }
    }
    LOG.info("Written {} screenshots to {}", entries.size(), targetArchive.getAbsolutePath());
  }

  @NonNull
  private Map<String, BufferedImage> takeVPinScreenScreenshots(@NonNull List<VPinScreen> disabledScreens) {
    Map<String, BufferedImage> images = new LinkedHashMap<>();
    for (FrontendPlayerDisplay recordingScreen : recorderService.getRecordingScreens()) {
      VPinScreen screen = recordingScreen.getScreen();
      if (disabledScreens.contains(screen)) {
        continue;
      }
      BufferedImage image = recorderService.captureScreen(recordingScreen);
      if (image == null) {
        LOG.warn("Skipped screenshot of {}, it could not be captured.", recordingScreen);
        continue;
      }
      // the playfield is upright already if Windows uses the portrait mode
      if (screen == VPinScreen.PlayField && image.getWidth() > image.getHeight()) {
        image = rotateRight(image);
      }
      images.put("screenshot-" + screen.name() + ".jpg", image);
    }
    return images;
  }

  @NonNull
  private Map<String, BufferedImage> takeMonitorScreenshots() {
    Map<String, BufferedImage> images = new LinkedHashMap<>();
    for (MonitorInfo monitorInfo : systemService.getMonitorInfos()) {
      BufferedImage image = screenPreviewService.capture(monitorInfo);
      if (image == null) {
        LOG.warn("Skipped screenshot of {}, it could not be captured.", monitorInfo);
        continue;
      }
      images.put("screenshot-monitor-" + monitorInfo.getId() + ".jpg", image);
    }
    return images;
  }

  private BufferedImage takeMonitorsScreenshots(boolean rotateMain) {
    long start = System.currentTimeMillis();
    PauseMenuSettings pauseMenuSettings = preferencesService.getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);

    // add DMD capture image, the sooner the better, before new frame is received
    BufferedImage dmdImage = null;
    if (pauseMenuSettings.isIncludeDmdFrame()) {
      // mind when network stream is not enabled or DMDDevice is not used, the dmdImage is null
      if (LOG.isDebugEnabled()) {
        LOG.debug("Include DMD Frame image in screenshot :\n{}", screenDmdRecorder.getCurrentFrameDump());
      }
      dmdImage = screenDmdRecorder.getCurrentImage();
    }

    List<Integer> multiScreenIds = pauseMenuSettings.getMultiScreenIds();
    List<BufferedImage> images = new ArrayList<>();
    List<MonitorInfo> screenshotMonitors = new ArrayList<>();
    for (MonitorInfo monitorInfo : systemService.getMonitorInfos()) {
      if (multiScreenIds.isEmpty() || multiScreenIds.contains(monitorInfo.getId())) {
        screenshotMonitors.add(monitorInfo);
      }
    }

    Collections.sort(screenshotMonitors, new Comparator<MonitorInfo>() {
      @Override
      public int compare(MonitorInfo o1, MonitorInfo o2) {
        if (o1.isPrimary()) {
          return -1;
        }
        return 1;
      }
    });

    for (MonitorInfo monitorInfo : screenshotMonitors) {
      try {
        BufferedImage bufferedImage = screenPreviewService.capture(monitorInfo);
        if (bufferedImage == null) {
          continue;
        }
        if (rotateMain && monitorInfo.isPrimary()) {
          bufferedImage = ImageUtil.rotateRight(bufferedImage);
        }
        images.add(bufferedImage);
      }
      catch (Exception e) {
        LOG.error("Error writing monitor screenshot: {}", e.getMessage(), e);
      }
    }

    if (dmdImage != null) {
      images.add(dmdImage);
    }

    BufferedImage summaryImage = generateSummaryImage(images);
    if (summaryImage != null) {
      int width = summaryImage.getWidth() / 2;
      int height = summaryImage.getHeight() / 2;
      summaryImage = ImageUtil.resizeImage(summaryImage, width, height);
      LOG.info("Screenshot generation took {}ms.", (System.currentTimeMillis() - start));
    }

    return summaryImage;
  }

  private BufferedImage generateSummaryImage(List<BufferedImage> images) {
    try {
      int totalHeight = 0;
      int totalWidth = images.getFirst().getWidth();
      int additionalWidth = 0;

      int index = 0;
      for (BufferedImage image : images) {
        if (index > 0) {
          if (image.getWidth() > additionalWidth) {
            additionalWidth = image.getWidth();
          }
          totalHeight = totalHeight + image.getHeight();
        }
        index++;
      }

      totalWidth = totalWidth + additionalWidth;

      if (images.getFirst().getHeight() > totalHeight) {
        totalHeight = images.getFirst().getHeight();
      }


      BufferedImage summaryImage = new BufferedImage(totalWidth, totalHeight, BufferedImage.TYPE_INT_RGB);
      int x = 0;
      int y = 0;
      Graphics g = summaryImage.getGraphics();
      index = 0;
      for (BufferedImage image : images) {
        if (index == 0) {
          g.drawImage(image, x, 0, null);
        }
        else {
          g.drawImage(image, images.getFirst().getWidth(), y, null);
          y = y + image.getHeight();
        }
        index++;
      }
      g.dispose();

      return summaryImage;
    }
    catch (Exception e) {
      LOG.error("Failed generating summary image: {}", e.getMessage(), e);
    }
    return null;
  }
}
