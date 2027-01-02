package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.commons.fx.notifications.Notification;
import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.notifications.NotificationSettings;
import de.mephisto.vpin.restclient.recorder.*;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.fp.FuturePinballService;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.steam.SteamService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vr.VRService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import de.mephisto.vpin.server.util.ServerMessages;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.util.Locale;

@Service
public class RecorderService {
  private final static Logger LOG = LoggerFactory.getLogger(RecorderService.class);

  private final static List<VPinScreen> supportedRecodingScreens = Arrays.asList(VPinScreen.PlayField, VPinScreen.BackGlass,
      VPinScreen.DMD, VPinScreen.Menu, VPinScreen.Topper);

  private final static int LOG_TIMEOUT_SECONDS = 10;
  /**
   * The first start of a table can take minutes, as VPX compresses its textures.
   */
  private final static int LOADING_TIMEOUT_SECONDS = 300;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private VPinScreenService screenService;

  @Autowired
  private ScreenPreviewService screenPreviewService;

  @Autowired
  private JobService jobService;

  @Autowired
  private GameService gameService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private FuturePinballService futurePinballService;

  @Autowired
  private SteamService steamService;

  @Autowired
  private MameService mameService;

  @Autowired
  private NotificationService notificationService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VRService vrService;

  private volatile JobDescriptor jobDescriptor;

  public synchronized JobDescriptor startRecording(RecordingDataSummary recordingData) {
    if (isRecording() != null) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, ServerMessages.get("recorder.error.already_running", resolveLocale()));
    }
    //the tables would be started in the headset
    if (vrService.isVRModeActive() && recordingData.getRecordingData().stream().map(this::getGame).anyMatch(g -> g != null && g.isVpxGame())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, ServerMessages.get("recorder.error.vr_mode", resolveLocale()));
    }
    systemService.setMaintenanceMode(false);
    systemService.refreshMonitorInfos();

    RecorderSettings settings = preferencesService.getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);

    Job job = null;
    // Standalone mode has no frontend to launch the tables with
    boolean standalone = FrontendType.Standalone.equals(systemService.getFrontendType());
    if (standalone || settings.getRecordingMode() == null || settings.getRecordingMode().equals(RecordingMode.emulator)) {
      job = new EmulatorRecorderJob(this, settings, recordingData, getRecordingScreens());
    }
    else {
      job = new FrontendRecorderJob(this, settings, recordingData, getRecordingScreens());
    }

    JobDescriptor descriptor = new JobDescriptor(JobType.RECORDER);
    descriptor.setTitle(ServerMessages.get("recorder.job.title", resolveLocale(), recordingData.size()));
    descriptor.setUserData(0);
    descriptor.setJob(job);
    jobDescriptor = descriptor;
    jobService.offer(descriptor);
    LOG.info("Offered screen recorder job.");
    return descriptor;
  }

  /**
   * Triggered by the recording button while a game is played.
   *
   * @return the recording job or null if nothing is recorded
   */
  @Nullable
  public synchronized JobDescriptor startInGameRecording() {
    NotificationSettings notificationSettings = preferencesService.getJsonPreference(PreferenceNames.NOTIFICATION_SETTINGS, NotificationSettings.class);
    if (isRecording() != null) {
      LOG.info("Ignored in-game recording request, another recording is still running.");
      showRecordingNotification(notificationSettings, "notification.recording.busy_message");
      return null;
    }

    GameStatus gameStatus = frontendStatusService.getGameStatus();
    RecorderSettings settings = preferencesService.getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);

    RecordingDataSummary recordingData = new RecordingDataSummary();
    RecordingData recordingDataEntry = new RecordingData();
    recordingDataEntry.setGameId(gameStatus.getGameId());
    recordingData.add(recordingDataEntry);

    systemService.refreshMonitorInfos();
    Game game = gameService.getGame(gameStatus.getGameId());
    List<FrontendPlayerDisplay> recordingScreens = getRecordingScreens(game, null);
    for (FrontendPlayerDisplay recordingScreen : recordingScreens) {
      RecordingScreenOptions option = settings.getRecordingScreenOption(recordingScreen.getScreen());
      if (option.isEnabled() && option.isInGameRecording()) {
        recordingDataEntry.addScreen(recordingScreen.getScreen());
      }
      else {
        LOG.info("Skipped recording for {}, because screen is not enabled for in-game recording.", recordingScreen.getScreen().name());
      }
    }

    if (recordingDataEntry.getScreens().isEmpty()) {
      LOG.info("Ignored in-game recording request, no screen is enabled for in-game recording.");
      showRecordingNotification(notificationSettings, "notification.recording.no_screens_message");
      return null;
    }

    FrontendRecorderJob job = new InGameRecorderJob(this, notificationSettings, settings, recordingData, recordingScreens);
    JobDescriptor descriptor = new JobDescriptor(JobType.RECORDER);
    descriptor.setTitle(ServerMessages.get("recorder.ingame.title", resolveLocale()));
    descriptor.setUserData(0);
    descriptor.setJob(job);
    jobDescriptor = descriptor;

    // not queued behind other jobs, the game is only played right now
    jobService.offerImmediately(descriptor);
    LOG.info("Started in-game screen recorder job.");
    return descriptor;
  }

  private void showRecordingNotification(NotificationSettings notificationSettings, String messageKey) {
    if (notificationSettings.isRecordingStartNotification() || notificationSettings.isRecordingEndNotification()) {
      Locale locale = ServerMessages.resolveLocalLocale();
      Notification notification = NotificationFactory.createNotification(null, ServerMessages.get("notification.recording.title", locale),
          ServerMessages.get("notification.recording.skipped", locale), ServerMessages.get(messageKey, locale));
      showNotificationNow(notification);
    }
  }

  public boolean stopRecording(String uuid) {
    jobService.cancel(uuid);
    return true;
  }

  public List<FrontendPlayerDisplay> getRecordingScreens() {
    return resolveRecordingScreens(null);
  }

  /**
   * @param screens the screens for any game, they are returned if they don't depend on the game. Null to resolve them.
   */
  List<FrontendPlayerDisplay> getRecordingScreens(@Nullable Game game, @Nullable List<FrontendPlayerDisplay> screens) {
    boolean standalone = FrontendType.Standalone.equals(systemService.getFrontendType());
    return standalone || screens == null ? resolveRecordingScreens(game) : screens;
  }

  private List<FrontendPlayerDisplay> resolveRecordingScreens(@Nullable Game game) {
    List<FrontendPlayerDisplay> result = new ArrayList<>();
    for (VPinScreen screen : supportedRecodingScreens) {
      FrontendPlayerDisplay display = screenService.getRecordingScreenDisplay(screen, game);
      // recording screen may not be among the effective displays
      if (display != null) {
        result.add(display);
      }
    }
    return result;
  }

  public void refreshPreview(OutputStream out, VPinScreen screen) {
    if (!supportedRecodingScreens.contains(screen)) {
      return;
    }
    // called periodically, only resolve the requested screen
    FrontendPlayerDisplay recordingScreen = screenService.getRecordingScreenDisplay(screen);
    if (recordingScreen != null) {
      screenPreviewService.capture(out, recordingScreen);
    }
  }

  public void refreshPreview(OutputStream out, int monitorId) {
    Optional<MonitorInfo> monitor = systemService.getMonitorInfos().stream().filter(s -> s.getId() == monitorId).findFirst();
    if (monitor.isPresent()) {
      screenPreviewService.capture(out, monitor.get());
    }
  }

  /**
   * @return null if the screen could not be captured
   */
  @Nullable
  public BufferedImage captureScreen(@NonNull FrontendPlayerDisplay display) {
    return screenPreviewService.capture(display);
  }

  public JobDescriptor isRecording() {
    if (jobDescriptor != null && !jobDescriptor.isFinished() && !jobDescriptor.isCancelled()) {
      return jobDescriptor;
    }
    return null;
  }

  /**
   * @return true while a recording job is capturing screens with ffmpeg
   */
  public boolean isCapturing() {
    JobDescriptor descriptor = isRecording();
    return descriptor != null && descriptor.getJob() instanceof FrontendRecorderJob job && job.isCapturing();
  }

  public boolean isEmulatorInFullscreenMode() {
    if (SystemService.isVPXRunning()) {
      return vpxService.isFullscreenEnabled();
    }
    if (SystemService.isFPRunning()) {
      return futurePinballService.isFullscreenEnabled();
    }
    return true;
  }

  //-----------------------------------------------
  // Package methods used by jobs, all jobs to get access to services

  Game getGame(RecordingData data) {
    return gameService.getGame(data.getGameId());
  }

  FrontendConnector getFrontendConnector() {
    return frontendService.getFrontendConnector();
  }

  void setFrontedEventsEnabled(boolean enabled) {
    frontendStatusService.setEventsEnabled(enabled);
  }

  public void recordingStartHook() {
    RecorderSettings settings = preferencesService.getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);
    String cmd = settings.getStartCommand();
    if (!StringUtils.isEmpty(cmd)) {
      runCommand(cmd);
    }
  }

  public void recodingEndHook() {
    RecorderSettings settings = preferencesService.getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);
    String cmd = settings.getStopCommand();
    if (!StringUtils.isEmpty(cmd)) {
      runCommand(cmd);
    }
  }

  private void runCommand(String cmd) {
    try {
      if (StringUtils.isEmpty(cmd)) {
        return;
      }

      File commandFile = new File(cmd.trim());
      if (!commandFile.exists()) {
        LOG.warn("Skipped recorder hook \"{}\", the file does not exist.", cmd);
        return;
      }

      // the empty title is required, otherwise "start" takes a quoted file name as the window title
      List<String> commands = Arrays.asList("cmd.exe", "/c", "start", "\"\"", "\"" + commandFile.getAbsolutePath() + "\"");
      SystemCommandExecutor executor = new SystemCommandExecutor(commands, false);
      executor.setDir(commandFile.getAbsoluteFile().getParentFile());
      executor.executeCommandAsync();
      LOG.info("Executed recorder hook \"{}\"", commandFile.getAbsolutePath());
    }
    catch (Exception e) {
      LOG.error("Failed to execute recorder hook \"{}\": {}", cmd, e.getMessage(), e);
    }
  }

  void notifyGameAssetsChanged(int gameId, @NonNull AssetType assetType, @Nullable Object asset) {
    gameLifecycleService.notifyGameAssetsChanged(gameId, assetType, asset);
  }

  boolean showNotificationNow(Notification notification) {
    return notificationService.showNotificationNow(notification);
  }

  void launchGame(Game game, RecorderSettings recorderSettings) {
    String altExe = null;
    // the custom launchers are VPX executables, they must not be used for other emulators
    if (recorderSettings.isCustomLauncherEnabled() && game.isVpxGame() && !StringUtils.isEmpty(recorderSettings.getCustomLauncher())) {
      if (emulatorService.getAltExeNames(game.getEmulator()).contains(recorderSettings.getCustomLauncher())) {
        altExe = recorderSettings.getCustomLauncher();
      }
      else {
        LOG.warn("Custom launcher \"{}\" does not exist for the emulator of \"{}\", using the default launcher.", recorderSettings.getCustomLauncher(), game.getGameDisplayName());
      }
    }

    if (game.isVpxGame()) {
      if (recorderSettings.isPrimaryParam()) {
        vpxService.play(game, altExe, "primary");
      }
      else {
        vpxService.play(game, altExe, null);
      }
    }
    else if (game.isFpGame()) {
      futurePinballService.play(game, null);
    }
    else if (game.isZaccariaGame() || game.isZenGame()) {
      steamService.play(game);
    }
    else if (game.isMameGame()) {
      mameService.play(game);
    }
    else {
      throw new UnsupportedOperationException("Unsupported emulator: " + game.getEmulator());
    }
  }

  boolean isMediaMissing(@NonNull Game game, @NonNull VPinScreen screen) {
    MediaAccessStrategy strategy = getFrontendConnector().getMediaAccessStrategy();
    return strategy == null || strategy.isMediaMissing(game, screen, game.getMediaSearch());
  }

  @Nullable
  FrontendPlayerDisplay getCaptureDisplay(@NonNull Game game, @NonNull FrontendPlayerDisplay display) {
    return screenService.getCaptureDisplay(game, display);
  }

  /**
   * The BGFX build of VPX (default since 10.9) can render with OpenGL too.
   */
  boolean isOpenGlBackend(@NonNull Game game) {
    if (!game.isVpxGame() || game.getEmulator() == null) {
      return false;
    }
    String backend = VpxSettingsService.mergeTableIniValues(vpxSettingsService.getCachedIniValues(game.getEmulator()), game)
        .getOrDefault("player", Map.of()).get("gfxbackend");
    return StringUtils.startsWithIgnoreCase(StringUtils.strip(backend, "\" \t"), "OpenGL");
  }

  /**
   * Has to be called right before the table is launched, the existing content of the log is ignored.
   *
   * @return null if the emulator does not need {@link #waitForTableLoaded}
   */
  @Nullable
  VpxStartupLog createStartupLog(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!game.isVpxGame() || emulator == null || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      return null;
    }
    return new VpxStartupLog(vpxSettingsService.getLogFiles(emulator));
  }

  /**
   * VPX 10.9 already shows the playfield window with a loading screen while it loads the table, which would be recorded.
   * The end of the loading is only visible in the vpinball.log. Without a log, only the initial delay applies.
   *
   * @param log see {@link #createStartupLog}
   * @return false if the job was stopped or VPX was closed while waiting
   */
  boolean waitForTableLoaded(@NonNull Game game, @Nullable VpxStartupLog log, @NonNull BooleanSupplier stopped) throws InterruptedException {
    if (log == null) {
      return true;
    }

    // not the system time, the clock may be changed while waiting
    long start = System.nanoTime();
    while (true) {
      if (stopped.getAsBoolean() || !SystemService.isPinballEmulatorRunning()) {
        return false;
      }
      VpxStartupLog.State state = log.read();
      long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);
      if (VpxStartupLog.State.loaded.equals(state)) {
        LOG.info("\"{}\" has been loaded.", game.getGameDisplayName());
        return true;
      }
      if (VpxStartupLog.State.noLog.equals(state) && seconds >= LOG_TIMEOUT_SECONDS) {
        LOG.warn("VPX writes no vpinball.log, can't check if \"{}\" has been loaded. Increase the initial delay if the loading screen is recorded.", game.getGameDisplayName());
        return true;
      }
      if (seconds >= LOADING_TIMEOUT_SECONDS) {
        LOG.warn("\"{}\" is still loading after {} seconds, starting the recording anyway.", game.getGameDisplayName(), LOADING_TIMEOUT_SECONDS);
        return true;
      }
      Thread.sleep(500);
    }
  }

  private Locale resolveLocale() {
    try {
      ServletRequestAttributes attrs =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attrs != null) {
        String lang = attrs.getRequest().getHeader("Accept-Language");
        return ServerMessages.parseLocale(lang);
      }
    }
    catch (Exception ignored) {}
    return Locale.ENGLISH;
  }

}
