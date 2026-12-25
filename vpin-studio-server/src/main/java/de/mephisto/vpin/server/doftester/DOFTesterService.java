package de.mephisto.vpin.server.doftester;

import de.mephisto.vpin.restclient.doftester.DOFCustomEvent;
import de.mephisto.vpin.restclient.doftester.DOFTesterSettings;
import de.mephisto.vpin.restclient.doftester.DOFToy;
import de.mephisto.vpin.restclient.doftester.ToySummaries;
import de.mephisto.vpin.restclient.doftester.ToySummary;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.ReturnMessage;
import de.mephisto.vpin.server.dof.DOFService;
import de.mephisto.vpin.server.dof.VpxDofTarget;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.server.vpx.VPXUtil;
import jakarta.annotation.PreDestroy;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class DOFTesterService implements InitializingBean, TableStatusChangeListener {
  private static final Logger LOG = LoggerFactory.getLogger(DOFTesterService.class);

  // an open session blocks the output controllers for other applications
  private static final long SESSION_IDLE_TIMEOUT_MS = 30_000;

  // DOF 101, DOFPulse
  private static final Pattern DOF_CALL_PATTERN = Pattern.compile("\\bDOF(?:ALT)?\\s+(\\d{1,5})\\s*,", Pattern.CASE_INSENSITIVE);
  // PlaySound SoundFXDOF("name", 101, DOFPulse, DOFContactors)
  private static final Pattern SOUND_FX_DOF_PATTERN = Pattern.compile("\\bSoundFXDOF(?:ALT)?\\s*\\([^,]*,\\s*(\\d{1,5})\\s*,", Pattern.CASE_INSENSITIVE);

  @Autowired
  private DOFService dofService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameStatusService gameStatusService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  private final ScheduledExecutorService idleExecutor = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("dof-test-idle").factory());

  /** per config folder, the DirectOutput Framework and the DOF plugins of VPX each have their own */
  private final Map<String, CachedParser> parsers = new HashMap<>();

  private record CachedParser(@NonNull String key, @NonNull DOFTesterIniParser parser) {
  }

  private final Object sessionLock = new Object();
  private volatile DOFTestSession activeSession;
  private String activeSessionKey;
  private ScheduledFuture<?> idleTimeout;

  @NonNull
  public ToySummary getToys(int gameId) {
    ToySummary result = new ToySummary();
    Game game = gameService.getGame(gameId);
    if (game == null) {
      return result;
    }

    DOFEngine engine = getEngine(game, null);
    if (engine.isLibDof()) {
      result.setLibDofEmulator(engine.vpx().emulator().getName());
    }
    result.setError(getSetupError(engine));
    if (result.getError() != null) {
      return result;
    }
    DOFTesterIniParser parser = getParser(engine);
    if (parser != null) {
      result.setToys(parser.getToys(getDofRomName(game, parser)).stream()
          .map(toy -> new DOFToy(toy.name(), toy.trigger().toString(), toy.alsoTriggered()))
          .toList());
    }
    result.setDofMapped(!result.getToys().isEmpty());
    if (!result.isDofMapped()) {
      result.setToys(scanEvents(game).stream()
          .map(event -> new DOFToy(event, null, Collections.emptyList()))
          .toList());
    }
    return result;
  }

  @NonNull
  public ToySummaries getGamesDofStatus() {
    Map<Integer, ToySummary> result = new LinkedHashMap<>();
    Map<Integer, VpxDofTarget> vpxTargets = getVpxTargets();
    for (Game game : gameService.getGames()) {
      DOFEngine engine = getEngine(game, vpxTargets);
      DOFTesterIniParser parser = getParser(engine);
      ToySummary summary = new ToySummary();
      summary.setDofMapped(parser != null && parser.isMapped(getDofRomName(game, parser)));
      result.put(game.getId(), summary);
    }
    ToySummaries toySummaries = new ToySummaries();
    toySummaries.setSummaries(result);
    toySummaries.setError(getSetupError());
    return toySummaries;
  }

  //------------------------------------------- engines ---------------------------------------------------------------

  @NonNull
  private Map<Integer, VpxDofTarget> getVpxTargets() {
    Map<Integer, VpxDofTarget> result = new HashMap<>();
    for (VpxDofTarget target : dofService.getVpxDofTargets()) {
      result.put(target.emulator().getId(), target);
    }
    return result;
  }

  /**
   * The DOF the table is played with: the DOF plugin of VPX if its emulator has it enabled, the default otherwise.
   *
   * @param vpxTargets the DOF plugins of the emulators by emulator id, null to look them up
   */
  @NonNull
  DOFEngine getEngine(@NonNull Game game, @Nullable Map<Integer, VpxDofTarget> vpxTargets) {
    VpxDofTarget target = null;
    if (vpxTargets != null) {
      target = vpxTargets.get(game.getEmulatorId());
    }
    else if (game.getEmulator() != null) {
      target = dofService.getVpxDofTarget(game.getEmulator());
    }
    return target != null ? libDofEngine(target) : getDefaultEngine();
  }

  /**
   * The DOF for everything that does not belong to a table (custom events, the ROM list): the DirectOutput Framework
   * if it is installed, otherwise the first DOF plugin of VPX that can be used.
   */
  @NonNull
  DOFEngine getDefaultEngine() {
    DOFEngine directOutput = directOutputEngine();
    if (getSetupError(directOutput) == null) {
      return directOutput;
    }
    for (VpxDofTarget target : dofService.getVpxDofTargets()) {
      DOFEngine libDof = libDofEngine(target);
      if (getSetupError(libDof) == null) {
        return libDof;
      }
    }
    return directOutput;
  }

  @NonNull
  private DOFEngine directOutputEngine() {
    File installationFolder = dofService.getInstallationFolder();
    File binariesFolder = dofService.getBinariesFolder();
    return new DOFEngine(installationFolder != null ? getConfigFolder(installationFolder) : null,
        binariesFolder != null ? new File(binariesFolder, DOFService.COM_OBJECT_DLL) : null, null);
  }

  @NonNull
  private static DOFEngine libDofEngine(@NonNull VpxDofTarget target) {
    return new DOFEngine(target.configFolder(), target.libDofDll(), target);
  }

  /**
   * Returns the reason why no toy of any table can be tested or null if DOF is set up.
   */
  @Nullable
  String getSetupError() {
    return getSetupError(getDefaultEngine());
  }

  /**
   * Returns the reason why the engine can't be used or null if it is set up.
   */
  @Nullable
  String getSetupError(@NonNull DOFEngine engine) {
    if (engine.isLibDof()) {
      if (!OSUtil.isWindows() || engine.dllFile() == null || !engine.dllFile().isFile()) {
        return ServerMessages.msg("dof.tester.error.libdof_missing", engine.vpx().emulator().getName(),
            engine.dllFile() != null ? engine.dllFile().getAbsolutePath() : "-");
      }
      if (findIniFiles(engine.configFolder()).isEmpty()) {
        return ServerMessages.msg("dof.tester.error.no_config", engine.configFolder().getAbsolutePath());
      }
      return null;
    }

    File installationFolder = dofService.getInstallationFolder();
    if (installationFolder == null) {
      return ServerMessages.msg("dof.tester.error.not_configured");
    }
    if (dofService.getBinariesFolder() == null || !OSUtil.isWindows()) {
      return ServerMessages.msg("dof.tester.error.not_installed");
    }
    if (engine.configFolder() == null || findIniFiles(engine.configFolder()).isEmpty()) {
      return ServerMessages.msg("dof.tester.error.no_config", getConfigFolder(installationFolder).getAbsolutePath());
    }
    return null;
  }

  /**
   * DOF gets the name that is used by the table script, which is the alias if there is one.
   */
  @NonNull
  private static String getDofRomName(@NonNull Game game, @NonNull DOFTesterIniParser parser) {
    String alias = game.getRomAlias();
    if (!StringUtils.isEmpty(alias) && parser.isMapped(alias)) {
      return alias;
    }
    return StringUtils.defaultString(game.getRom());
  }

  /**
   * The events of tables without DOF config are only informative: DOF has no effects for them.
   */
  @NonNull
  private static List<String> scanEvents(@NonNull Game game) {
    File gameFile = game.getGameFile();
    if (!game.isVpxGame() || gameFile == null || !gameFile.exists()) {
      return Collections.emptyList();
    }
    return scanEvents(VPXUtil.readEffectiveScript(game));
  }

  @NonNull
  static List<String> scanEvents(@NonNull String script) {
    SortedSet<Integer> events = new TreeSet<>();
    for (String rawLine : script.split("\n")) {
      String line = stripVbsComment(rawLine);
      for (Pattern pattern : List.of(DOF_CALL_PATTERN, SOUND_FX_DOF_PATTERN)) {
        Matcher matcher = pattern.matcher(line);
        while (matcher.find()) {
          events.add(Integer.parseInt(matcher.group(1)));
        }
      }
    }
    return events.stream().map(event -> "E" + event).toList();
  }

  private static String stripVbsComment(String line) {
    boolean inString = false;
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == '"') {
        inString = !inString;
      }
      else if (c == '\'' && !inString) {
        return line.substring(0, i);
      }
    }
    return line;
  }

  @NonNull
  public ReturnMessage testToy(int gameId, @Nullable String toyName, int durationMs) {
    if (gameStatusService.isActive()) {
      return error("dof.tester.error.game_running");
    }
    Game game = gameService.getGame(gameId);
    if (game == null) {
      return error("dof.tester.error.not_mapped");
    }
    DOFEngine engine = getEngine(game, null);
    String setupError = getSetupError(engine);
    if (setupError != null) {
      return ReturnMessage.error(setupError);
    }

    DOFTesterIniParser parser = getParser(engine);
    if (parser == null) {
      return error("dof.tester.error.not_mapped");
    }
    String romName = getDofRomName(game, parser);
    DOFTesterIniParser.Toy toy = parser.getToys(romName).stream().filter(t -> t.name().equals(toyName)).findFirst().orElse(null);
    if (toy == null) {
      return error("dof.tester.error.not_mapped");
    }

    return fire(engine, romName, toy.trigger(), durationMs, "toy '" + toy.name() + "'");
  }

  /**
   * Fires the trigger of a custom event. The caller makes sure that no table is played.
   *
   * @param game the table of the server event, used for the ROM name if the event has none
   */
  @NonNull
  public ReturnMessage fireCustomEvent(@NonNull DOFCustomEvent event, @Nullable Game game) {
    DOFEngine engine = game != null ? getEngine(game, null) : getDefaultEngine();
    String setupError = getSetupError(engine);
    if (setupError != null) {
      return ReturnMessage.error(setupError);
    }
    DOFTrigger trigger = DOFTrigger.parseElements(event.getTrigger());
    if (trigger == null) {
      return error("dof.tester.error.invalid_trigger", StringUtils.defaultString(event.getTrigger()));
    }
    String romName = StringUtils.trimToNull(event.getRomName());
    if (romName == null && game != null) {
      DOFTesterIniParser parser = getParser(engine);
      romName = parser != null ? StringUtils.trimToNull(getDofRomName(game, parser)) : null;
    }
    if (romName == null) {
      return error("dof.tester.error.no_rom");
    }
    return fire(engine, romName, trigger, event.getDurationMs(), "custom event '" + event.getName() + "'");
  }

  /**
   * Fires the trigger of a custom event from the UI, refused while a table is played.
   */
  @NonNull
  public ReturnMessage testCustomEvent(@NonNull DOFCustomEvent event) {
    if (gameStatusService.isActive()) {
      return error("dof.tester.error.game_running");
    }
    Game game = event.getEffectiveGameId() > 0 ? gameService.getGame(event.getEffectiveGameId()) : null;
    return fireCustomEvent(event, game);
  }

  @NonNull
  private ReturnMessage fire(@NonNull DOFEngine engine, @NonNull String romName, @NonNull DOFTrigger trigger, int durationMs, @NonNull String label) {
    int duration = Math.clamp(durationMs, DOFTesterSettings.MIN_DURATION, DOFTesterSettings.MAX_DURATION);
    // the DOF class of libdof only takes the type letter and number of an element
    if (engine.isLibDof() && trigger.elements().keySet().stream().anyMatch(element -> element.startsWith("$"))) {
      return error("dof.tester.error.named_element_unsupported", trigger.toString());
    }
    synchronized (sessionLock) {
      try {
        LOG.info("DOF test: firing {} for {} of ROM '{}' with {} ({}ms)", trigger, label, romName, engine, duration);
        getOrCreateSession(engine, romName).fire(trigger, duration);
        startIdleTimeout();
        return ReturnMessage.OK();
      }
      catch (IOException e) {
        LOG.error("DOF test of {} for ROM '{}' failed: {}", label, romName, e.getMessage());
        closeSession();
        return error("dof.tester.error.failed", e.getMessage());
      }
    }
  }

  /**
   * Returns the ROM names of the table configs in the DOF config files.
   */
  @NonNull
  public List<String> getRomNames() {
    DOFTesterIniParser parser = getParser(getDefaultEngine());
    return parser != null ? parser.getRomNames() : Collections.emptyList();
  }

  /**
   * Returns the toys of a ROM of the DOF config, the event of each toy is a trigger of a custom event.
   */
  @NonNull
  public List<DOFToy> getRomToys(@NonNull String romName) {
    DOFTesterIniParser parser = getParser(getDefaultEngine());
    if (parser == null) {
      return Collections.emptyList();
    }
    return parser.getToys(romName).stream()
        .map(toy -> new DOFToy(toy.name(), toTriggerText(toy.trigger()), toy.alsoTriggered()))
        .toList();
  }

  /**
   * The trigger in the format of {@link DOFTrigger#parseElements(String)}.
   */
  @NonNull
  static String toTriggerText(@NonNull DOFTrigger trigger) {
    return trigger.elements().entrySet().stream()
        .map(e -> e.getValue() == 255 ? e.getKey() : e.getKey() + "=" + e.getValue())
        .collect(java.util.stream.Collectors.joining(" + "));
  }

  private static ReturnMessage error(@NonNull String key, Object... args) {
    return ReturnMessage.error(ServerMessages.msg(key, args));
  }

  /**
   * The session is kept between the tests, so that the "turn off every output" of DOF's Finish() isn't triggered per click.
   */
  @NonNull
  private DOFTestSession getOrCreateSession(@NonNull DOFEngine engine, @NonNull String romName) throws IOException {
    File dllFile = Objects.requireNonNull(engine.dllFile());
    File configFolder = Objects.requireNonNull(engine.configFolder());
    String key = engine.key() + "|" + romName + "|" + getKey(findIniFiles(configFolder));
    if (activeSession != null && activeSession.isAlive() && key.equals(activeSessionKey)) {
      return activeSession;
    }
    closeSession();

    String windir = StringUtils.defaultIfEmpty(System.getenv("WINDIR"), "C:\\Windows");
    boolean is64Bit = isDll64Bit(dllFile);
    String powershell = windir + (is64Bit ? "\\System32" : "\\SysWOW64") + "\\WindowsPowerShell\\v1.0\\powershell.exe";
    if (engine.isLibDof()) {
      if (!is64Bit) {
        throw new IOException("only the 64-bit libdof is supported: " + dllFile.getAbsolutePath());
      }
      activeSession = DOFTestSession.startLibDof(powershell, dllFile, engine.vpx().basePath(), romName);
    }
    else {
      activeSession = DOFTestSession.start(powershell, dllFile, romName);
    }
    activeSessionKey = key;
    LOG.info("Started DOF test session for ROM '{}' with {} ({})", romName, engine, dllFile.getAbsolutePath());
    return activeSession;
  }

  private void startIdleTimeout() {
    if (idleTimeout != null) {
      idleTimeout.cancel(false);
    }
    idleTimeout = idleExecutor.schedule(this::closeSession, SESSION_IDLE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
  }

  /**
   * Switches off all toys and releases the output controllers and the DOF DLLs.
   */
  public void closeSession() {
    synchronized (sessionLock) {
      if (activeSession != null) {
        activeSession.close();
        activeSession = null;
      }
    }
  }

  @Override
  public void tableLaunching(@NonNull Game game) {
    closeSession();
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    closeSession();
  }

  @PreDestroy
  public void shutdown() {
    idleExecutor.shutdownNow();
    // no lock and no waiting: the process finishes a running test and exits on its own
    DOFTestSession session = activeSession;
    if (session != null) {
      session.closeInput();
    }
  }

  // Loading a DLL into a PowerShell host of the wrong bitness throws BadImageFormatException, so read the PE header to pick System32 (x64) vs SysWOW64 (x86)
  private static boolean isDll64Bit(@NonNull File dllFile) throws IOException {
    try (RandomAccessFile raf = new RandomAccessFile(dllFile, "r")) {
      raf.seek(0x3C);
      int peOffset = Integer.reverseBytes(raf.readInt());
      raf.seek(peOffset + 4);
      // IMAGE_FILE_MACHINE_AMD64 = 0x8664, IMAGE_FILE_MACHINE_I386 = 0x14c
      return Short.toUnsignedInt(Short.reverseBytes(raf.readShort())) == 0x8664;
    }
  }

  /**
   * The config is parsed again when the files have changed, e.g. after a DOF synchronization.
   */
  @Nullable
  private synchronized DOFTesterIniParser getParser(@NonNull DOFEngine engine) {
    File configFolder = engine.configFolder();
    List<File> iniFiles = configFolder != null ? findIniFiles(configFolder) : Collections.emptyList();
    if (iniFiles.isEmpty()) {
      LOG.debug("No DOF config files found for {}", engine);
      return null;
    }
    String key = getKey(iniFiles);
    CachedParser cached = parsers.get(configFolder.getAbsolutePath());
    if (cached == null || !key.equals(cached.key())) {
      try {
        cached = new CachedParser(key, new DOFTesterIniParser(iniFiles));
        parsers.put(configFolder.getAbsolutePath(), cached);
      }
      catch (IOException e) {
        LOG.error("Failed to parse the DOF config files of {}: {}", engine, e.getMessage(), e);
        return null;
      }
    }
    return cached.parser();
  }

  private static String getKey(@NonNull List<File> files) {
    return files.stream().map(f -> f.getAbsolutePath() + ":" + f.lastModified() + ":" + f.length()).toList().toString();
  }

  @NonNull
  private static File getConfigFolder(@NonNull File installationFolder) {
    return new File(installationFolder, "Config");
  }

  /**
   * Like DOF: one file per output controller, "ledcontrol*.ini" is only used if there is no "directoutputconfig*.ini".
   */
  @NonNull
  static List<File> findIniFiles(@NonNull File configFolder) {
    for (String pattern : List.of("(?i)directoutputconfig\\d*\\.ini", "(?i)ledcontrol\\d*\\.ini")) {
      File[] files = configFolder.listFiles((dir, name) -> name.matches(pattern));
      if (files != null && files.length > 0) {
        Arrays.sort(files);
        return List.of(files);
      }
    }
    return Collections.emptyList();
  }

  @Override
  public void afterPropertiesSet() {
    frontendStatusService.addTableStatusChangeListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
