package de.mephisto.vpin.server.support;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.util.LogRedactor;
import de.mephisto.vpin.restclient.util.SupportArchive;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameValidationService;
import de.mephisto.vpin.server.mcp.McpSettingsTools;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Collects the files of the cabinet for a bug report: the log files of the server and of VPX and a description of the
 * system. The databases are never part of it, and all files are redacted, see {@link LogRedactor}.
 */
@Service
public class SupportService {
  private final static Logger LOG = LoggerFactory.getLogger(SupportService.class);

  static final String CONTEXT_FILE = "context.json";
  private static final long MAX_LOG_SIZE = 10 * 1024 * 1024;
  private static final long MAX_LOG_AGE = TimeUnit.DAYS.toMillis(4);

  @Autowired
  private SystemService systemService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameValidationService gameValidationService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private McpSettingsTools settingsTools;

  /**
   * @param gameId the table the report is about, -1 for none
   */
  public void writeReportFiles(@NonNull OutputStream out, int gameId) throws IOException {
    Game game = gameId > 0 ? gameService.getGame(gameId) : null;
    try (SupportArchive archive = new SupportArchive(out, new LogRedactor(getSecrets()))) {
      archive.addText(CONTEXT_FILE, JsonSettings.objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(getContext(game)));
      addLogs(archive, new File(SystemInfo.LOGS));
      for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
        addVpxLog(archive, emulator);
      }
    }
  }

  static void addLogs(@NonNull SupportArchive archive, @NonNull File folder) {
    File[] files = folder.listFiles((dir, name) -> name.endsWith(".log"));
    if (files != null) {
      Arrays.sort(files);
      for (File file : files) {
        addLog(archive, file.getName(), file);
      }
    }
  }

  private void addVpxLog(@NonNull SupportArchive archive, @NonNull GameEmulator emulator) {
    try {
      vpxSettingsService.getLogFiles(emulator).stream()
          .filter(File::isFile)
          .max(Comparator.comparingLong(File::lastModified))
          .ifPresent(file -> addLog(archive, "vpx/vpinball-" + emulator.getId() + ".log", file));
    }
    catch (Exception e) {
      LOG.warn("Failed to find the VPX log of emulator {}: {}", emulator.getName(), e.getMessage());
    }
  }

  /**
   * An unreadable log file must not prevent the report.
   */
  private static void addLog(@NonNull SupportArchive archive, @NonNull String name, @NonNull File file) {
    if (file.lastModified() < System.currentTimeMillis() - MAX_LOG_AGE) {
      return;
    }
    try {
      archive.addLog(name, file, MAX_LOG_SIZE);
    }
    catch (IOException e) {
      LOG.warn("Log file {} is missing in the bug report: {}", file.getAbsolutePath(), e.getMessage());
    }
  }

  @NonNull
  private Set<String> getSecrets() {
    Set<String> secrets = new HashSet<>(settingsTools.getSecretTexts());
    Object botToken = preferencesService.getPreferenceValue(PreferenceNames.DISCORD_BOT_TOKEN);
    if (botToken != null) {
      secrets.add(String.valueOf(botToken));
    }
    return secrets;
  }

  @NonNull
  private Map<String, Object> getContext(@Nullable Game game) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("created", new Date().toString());
    result.put("serverVersion", systemService.getVersion());
    result.put("operatingSystem", System.getProperty("os.name") + " " + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")");
    result.put("java", System.getProperty("java.runtime.version"));
    result.put("locale", Locale.getDefault().toString());
    result.put("timeZone", TimeZone.getDefault().getID());
    result.put("uptime", Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime()).withNanos(0).toString());
    result.put("frontend", safe(() -> String.valueOf(frontendService.getFrontendType())));
    result.put("monitors", safe(() -> systemService.getMonitorInfos()));
    result.put("emulators", safe(this::getEmulators));
    if (game != null) {
      result.put("table", safe(() -> getTable(game)));
    }
    return result;
  }

  @NonNull
  private List<Map<String, Object>> getEmulators() {
    List<Map<String, Object>> result = new ArrayList<>();
    for (GameEmulator emulator : emulatorService.getGameEmulators()) {
      Map<String, Object> entry = new LinkedHashMap<>();
      entry.put("id", emulator.getId());
      entry.put("name", emulator.getName());
      entry.put("type", String.valueOf(emulator.getType()));
      entry.put("enabled", emulator.isEnabled());
      entry.put("valid", emulator.isValid());
      entry.put("version", safe(emulator::getEmulatorVersion));
      entry.put("exe", emulator.getExeName());
      entry.put("installationFolder", emulator.getInstallationDirectory());
      entry.put("gamesFolder", emulator.getGamesDirectory());
      entry.put("romFolder", emulator.getRomDirectory());
      result.add(entry);
    }
    return result;
  }

  @NonNull
  private Map<String, Object> getTable(@NonNull Game game) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("id", game.getId());
    result.put("name", game.getGameDisplayName());
    result.put("file", game.getGameFile() != null ? game.getGameFile().getAbsolutePath() : null);
    result.put("fileSize", game.getGameFile() != null ? game.getGameFile().length() : null);
    result.put("emulatorId", game.getEmulatorId());
    result.put("disabled", game.isDisabled());
    result.put("rom", game.getRom());
    result.put("scannedRom", game.getScannedRom());
    result.put("romAlias", game.getRomAlias());
    result.put("tableName", game.getTableName());
    result.put("version", game.getVersion());
    result.put("vpsTableId", game.getExtTableId());
    result.put("vpsVersionId", game.getExtTableVersionId());
    result.put("highscoreType", String.valueOf(game.getHighscoreType()));
    result.put("highscoreFile", game.getHsFileName());
    result.put("assets", game.getAssets());
    result.put("ignoredValidations", game.getIgnoredValidations());
    // codes, see GameValidationCode
    result.put("validations", safe(() -> gameValidationService.validate(game, false).stream().map(ValidationState::getCode).toList()));
    return result;
  }

  /**
   * The system may be broken in any way when a bug is reported: the reason is reported instead of the value.
   */
  @Nullable
  private static Object safe(@NonNull Supplier<Object> supplier) {
    try {
      return supplier.get();
    }
    catch (Exception e) {
      LOG.warn("Value is missing in the bug report: {}", e.getMessage(), e);
      return "error: " + e;
    }
  }
}
