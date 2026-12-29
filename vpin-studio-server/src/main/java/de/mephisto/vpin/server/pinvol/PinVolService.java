package de.mephisto.vpin.server.pinvol;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.AtomicFileWriter;
import de.mephisto.vpin.commons.utils.NirCmd;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.pinvol.PinVolExtendedSettings;
import de.mephisto.vpin.restclient.pinvol.PinVolPreferences;
import de.mephisto.vpin.restclient.pinvol.PinVolTableEntry;
import de.mephisto.vpin.restclient.pinvol.PinVolUpdate;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.configuration2.INIConfiguration;
import org.apache.commons.configuration2.ex.ConversionException;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

@Service
public class PinVolService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(PinVolService.class);

  static final String PIN_VOL_EXE = "PinVol.exe";
  private static final String PIN_VOL_TABLES_INI = "PinVolTables.ini";
  private static final String PIN_VOL_SETTINGS_INI = "PinVolSettings.ini";
  private static final String PIN_VOL_VOL_INI = "PinVolVol.ini";
  /** only used by PinVol (Ltek) */
  private static final String PIN_VOL_EXTRAS_INI = "PinVolExtras.ini";
  private static final String EXTRAS_SECTION = "Settings";
  /** PinVol (Ltek) installs and enables its VPX plugin again on every start, unless this is off */
  private static final String EXTRAS_PLUGIN_REPAIR = "PluginAutoRepair";

  /**
   * PinVol only knows the title "Visual Pinball - [&lt;table&gt;]" of the VPX editor, which is not opened anymore when a
   * table is played. VPX 10.9 (since build 7468) uses "&lt;table file&gt; - Visual Pinball" for the player window.
   * The table name ends like in {@link PinVolPreferences#getKey}, so that both titles use the same entry.
   */
  static final String VPX_WINDOW_PATTERN = "^(.*?)[\\]*]*\\.vp[xt](?: \\[READ ONLY\\])?\\*? - Visual Pinball$";
  private static final String VPX_PROGRAM = "Program = displayName:\"VP.$1\",appType:\"VP\",windowPattern:\"" + VPX_WINDOW_PATTERN + "\"";

  private static final int CLOSE_TIMEOUT_MS = 3000;
  /** several changes in a row, e.g. the deletion of multiple tables, should only restart PinVol once */
  private static final int RESTART_DELAY_MS = 1500;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  private final Debouncer debouncer = new Debouncer();
  /** guards the PinVol files and the fields below */
  private final Object lock = new Object();

  private boolean enabled = false;
  /** never modified after it has been assigned */
  private PinVolPreferences preferences = null;
  private String preferencesState = null;
  private boolean restartPending = false;
  private volatile File cachedPinVolExe = null;
  private volatile ExtendedCheck cachedExtendedCheck = null;

  private record ExtendedCheck(File exe, long lastModified, long length, boolean extended) {
  }

  public boolean isRunning() {
    return systemService.isProcessRunning("PinVol");
  }

  public boolean isValid() {
    return getPinVolExe().exists();
  }

  public boolean killPinVol() {
    synchronized (lock) {
      restartPending = false;
      return stopPinVol();
    }
  }

  /**
   * PinVol saves its changes with a delay of 5 seconds, so it is closed regularly first. PinVol (Ltek) has a message for
   * this, because its window can not be closed while it is in the tray.
   */
  private boolean stopPinVol() {
    if (isExtendedRunning() && sendMessage("quit") && waitForExit()) {
      return true;
    }
    if (isRunning() && systemService.closeProcess("PinVol.exe", CLOSE_TIMEOUT_MS)) {
      return true;
    }
    return systemService.killProcesses("PinVol");
  }

  private boolean waitForExit() {
    try {
      long deadline = System.currentTimeMillis() + CLOSE_TIMEOUT_MS;
      while (isRunning()) {
        if (System.currentTimeMillis() >= deadline) {
          return false;
        }
        Thread.sleep(100);
      }
      return true;
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  /**
   * Runs an action that only writes the table volumes. PinVol (Ltek) reads them again without a restart and keeps the
   * changes of others when it saves its own ones.
   */
  private void writeTableFile(@NonNull Callable<?> action) throws Exception {
    if (!isExtendedRunning()) {
      writeFiles(action);
      return;
    }
    action.call();
    if (!sendMessage("reload") && stopPinVol()) {
      restartPending = true;
      debouncer.debounce("pinVolRestart", this::restartAfterWrite, RESTART_DELAY_MS);
    }
  }

  /**
   * Runs an action that writes the PinVol files. PinVol keeps all values in memory and would overwrite the
   * changes with its next save, so it is stopped first and restarted afterwards.
   */
  private <T> T writeFiles(@NonNull Callable<T> action) throws Exception {
    if (isRunning() && isValid()) {
      if (stopPinVol()) {
        restartPending = true;
      }
      else {
        LOG.warn("PinVol could not be stopped, it may overwrite the changes.");
      }
    }
    try {
      return action.call();
    }
    finally {
      if (restartPending) {
        debouncer.debounce("pinVolRestart", this::restartAfterWrite, RESTART_DELAY_MS);
      }
    }
  }

  private void restartAfterWrite() {
    synchronized (lock) {
      if (restartPending) {
        restartPending = false;
        startPinVol();
      }
    }
  }

  private void startPinVol() {
    try {
      File pinVolExe = getPinVolExe();
      if (pinVolExe.exists()) {
        addVpxProgram();
        if (!isRunning()) {
          disablePluginRepair(false);
        }
        String pinVolDir = pinVolExe.getParentFile().getAbsolutePath();
        // launch PinVol directly minimized: going through an intermediate batch file opened an extra
        // (non-minimized) console window and PinVol did not reliably receive the minimized show state
        List<String> commands = Arrays.asList("cmd", "/c", "start", "\"\"", "/min", "/d", pinVolDir, pinVolExe.getAbsolutePath());
        SystemCommandExecutor executor = new SystemCommandExecutor(commands);
        executor.setDir(pinVolExe.getParentFile());
        executor.executeCommand();
        LOG.info("Executed PinVol command: {}", String.join(" ", commands));
      }
      else {
        LOG.warn("{} does not exist; couldn't start it", pinVolExe.getAbsolutePath());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to launch PinVol.exe: {}", e.getMessage(), e);
    }
  }

  /**
   * Adds the window title of VPX 10.9 to the programs of PinVol, otherwise it uses the system volume for these tables.
   * Skipped while PinVol is running, because it would overwrite the file with its next save.
   */
  void addVpxProgram() {
    synchronized (lock) {
      File settingsIni = getPinVolSettingsIniFile();
      try {
        if (isRunning()) {
          return;
        }
        String content = settingsIni.exists() ? Files.readString(settingsIni.toPath(), StandardCharsets.UTF_8) : "";
        //also keeps an entry the user has added
        boolean exists = content.lines()
            .map(String::stripLeading)
            .anyMatch(line -> Strings.CI.startsWith(line, "Program") && line.contains("- Visual Pinball"));
        if (!exists) {
          String separator = content.isEmpty() || content.endsWith("\n") ? "" : "\r\n";
          writeFile(settingsIni, content + separator + VPX_PROGRAM + "\r\n");
          LOG.info("Added the VPX 10.9 window title to {}", settingsIni.getAbsolutePath());
        }
      }
      catch (Exception e) {
        LOG.error("Failed to add the VPX 10.9 window title to {}: {}", settingsIni.getAbsolutePath(), e.getMessage(), e);
      }
    }
  }

  //------------------------------------------- PinVol (Ltek) ---------------------------------------------------------

  /**
   * @return true if the used PinVol.exe is PinVol (Ltek), https://github.com/Ltek/PinVol
   */
  public boolean isExtended() {
    File exe = getPinVolExe();
    ExtendedCheck check = cachedExtendedCheck;
    if (check == null || !check.exe().equals(exe) || check.lastModified() != exe.lastModified() || check.length() != exe.length()) {
      check = new ExtendedCheck(exe, exe.lastModified(), exe.length(), isExtended(exe));
      cachedExtendedCheck = check;
    }
    return check.extended();
  }

  /**
   * The name is part of the version information of the executable.
   */
  static boolean isExtended(@NonNull File exe) {
    if (!exe.isFile()) {
      return false;
    }
    try {
      String content = new String(Files.readAllBytes(exe.toPath()), StandardCharsets.ISO_8859_1);
      return content.contains(new String("PinVol (Ltek)".getBytes(StandardCharsets.UTF_16LE), StandardCharsets.ISO_8859_1));
    }
    catch (IOException e) {
      LOG.warn("Failed to read {}: {}", exe.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  /**
   * @return true if PinVol (Ltek) is used by the Studio and is running, and not another PinVol.exe
   */
  public boolean isExtendedRunning() {
    return isExtended() && isExeRunning(getPinVolExe());
  }

  /** package visible for tests */
  boolean isExeRunning(@NonNull File exe) {
    String path = exe.toPath().toAbsolutePath().normalize().toString();
    return ProcessHandle.allProcesses().anyMatch(p -> p.info().command().map(path::equalsIgnoreCase).orElse(false));
  }

  /**
   * Only PinVol (Ltek) processes the messages, see {@link #isExtendedRunning()}.
   *
   * @return false if PinVol does not listen
   */
  boolean sendMessage(@NonNull String message) {
    return OSUtil.isWindows() && PinVolMailslot.send(PinVolMailslot.PINVOL, message);
  }

  @NonNull
  public PinVolExtendedSettings getExtendedSettings() {
    PinVolExtendedSettings settings = new PinVolExtendedSettings();
    Map<String, String> values = readExtras();
    try {
      settings.setFadeMs(limitFade(Integer.parseInt(values.getOrDefault("fadems", String.valueOf(settings.getFadeMs())))));
    }
    catch (NumberFormatException e) {
      LOG.warn("Invalid fade time in {}: {}", PIN_VOL_EXTRAS_INI, e.getMessage());
    }
    settings.setNightSchedule(Boolean.parseBoolean(values.get("nightschedule")));
    settings.setNightFrom(values.getOrDefault("nightfrom", settings.getNightFrom()));
    settings.setNightTo(values.getOrDefault("nightto", settings.getNightTo()));
    settings.setMeasureNewTables(Boolean.parseBoolean(values.get("measurenewtables")));
    return settings;
  }

  /**
   * @throws IllegalArgumentException if a time is invalid
   */
  public void saveExtendedSettings(@NonNull PinVolExtendedSettings settings) throws Exception {
    if (!isExtended()) {
      throw new IllegalStateException("PinVol (Ltek) is not installed.");
    }
    Map<String, String> values = new LinkedHashMap<>();
    values.put("FadeMs", String.valueOf(limitFade(settings.getFadeMs())));
    values.put("NightSchedule", settings.isNightSchedule() ? "True" : "False");
    values.put("NightFrom", checkTime(settings.getNightFrom()));
    values.put("NightTo", checkTime(settings.getNightTo()));
    values.put("MeasureNewTables", settings.isMeasureNewTables() ? "True" : "False");
    synchronized (lock) {
      writeFiles(() -> writeExtras(values));
    }
  }

  private static int limitFade(int fadeMs) {
    return Math.clamp(fadeMs, 0, PinVolExtendedSettings.MAX_FADE_MS);
  }

  @NonNull
  private static String checkTime(@Nullable String time) {
    try {
      return LocalTime.parse(String.valueOf(time)).format(DateTimeFormatter.ofPattern("HH:mm"));
    }
    catch (DateTimeException e) {
      throw new IllegalArgumentException("Invalid time \"" + time + "\", expected HH:mm.");
    }
  }

  /**
   * PinVol (Ltek) installs its VPX plugin again if it is missing and enables it if it is disabled. The Studio manages the
   * plugin, so this is switched off.
   *
   * @param force false to keep the setting if it has been set in PinVol, true if the plugin has been disabled in the Studio
   */
  public void disablePluginRepair(boolean force) {
    synchronized (lock) {
      try {
        String value = isExtended() ? readExtras().get(EXTRAS_PLUGIN_REPAIR.toLowerCase()) : "false";
        if ("false".equalsIgnoreCase(value) || (value != null && !force)) {
          return;
        }
        writeFiles(() -> writeExtras(Map.of(EXTRAS_PLUGIN_REPAIR, "False")));
        LOG.info("Switched off the automatic installation of the PinVolLink plugin by PinVol.");
      }
      catch (Exception e) {
        LOG.error("Failed to switch off the plugin repair of PinVol: {}", e.getMessage(), e);
      }
    }
  }

  @NonNull
  private Map<String, String> readExtras() {
    File file = getPinVolExtrasIniFile();
    try {
      return file.isFile() ? VpxIni.readValues(file).getOrDefault(EXTRAS_SECTION.toLowerCase(), Map.of()) : Map.of();
    }
    catch (IOException e) {
      LOG.error("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage(), e);
      return Map.of();
    }
  }

  private boolean writeExtras(@NonNull Map<String, String> values) throws IOException {
    File file = getPinVolExtrasIniFile();
    if (!file.exists()) {
      Files.writeString(file.toPath(), "[" + EXTRAS_SECTION + "]\r\n", StandardCharsets.UTF_8);
    }
    return VpxIni.setValues(file, EXTRAS_SECTION, values);
  }

  /**
   * Copies PinVol (Ltek) into the target folder and uses it from now on. The volumes and settings of the current PinVol are
   * taken over if it is another folder.
   *
   * @param source the files to copy
   */
  void installExtended(@NonNull File source, @NonNull File target) throws IOException {
    synchronized (lock) {
      boolean start = isRunning() || restartPending || preferencesService.getPreferences().getPinVolAutoStartEnabled();
      restartPending = false;
      if (isRunning() && !stopPinVol()) {
        throw new IllegalStateException("PinVol is running and could not be stopped. Close it first.");
      }
      try {
        Files.createDirectories(target.toPath());
        File current = getPinVolFolder();
        if (!target.getCanonicalFile().equals(current.getCanonicalFile())) {
          for (String name : List.of(PIN_VOL_TABLES_INI, PIN_VOL_VOL_INI, PIN_VOL_SETTINGS_INI)) {
            File ini = new File(current, name);
            File copy = new File(target, name);
            if (ini.isFile()) {
              if (copy.isFile()) {
                FileUtils.copyFile(copy, new File(target, name + ".bak"));
              }
              FileUtils.copyFile(ini, copy);
            }
          }
        }
        // the executable is the last one and is replaced in one step
        FileUtils.copyDirectory(source, target, f -> !PIN_VOL_EXE.equalsIgnoreCase(f.getName()));
        AtomicFileWriter.write(new File(target, PIN_VOL_EXE), Files.readAllBytes(new File(source, PIN_VOL_EXE).toPath()));
        savePinVolFolder(target);
        disablePluginRepair(false);
      }
      finally {
        // also the previous version if this failed
        if (start) {
          startPinVol();
        }
      }
    }
  }

  private void savePinVolFolder(@NonNull File folder) throws IOException {
    try {
      preferencesService.savePreference(PreferenceNames.PINVOL_FOLDER, folder.getAbsolutePath(), false);
    }
    catch (Exception e) {
      throw new IOException("Failed to save the PinVol folder: " + e.getMessage(), e);
    }
    cachedPinVolExe = null;
    preferences = null;
  }

  private void setInitialMute() {
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    if (serverSettings.isInitialMute()) {
      NirCmd.muteSystem(true);
      LOG.info("Applied initial system volume mute.");
    }
  }

  public boolean setSystemVolume() {
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    if (serverSettings.getVolume() > 0) {
      NirCmd.setVolume(serverSettings.getVolume());
      LOG.info("Applied initial system volume.");
      return true;
    }
    return false;
  }

  public boolean restart() {
    synchronized (lock) {
      if (killPinVol()) {
        startPinVol();
      }
    }
    return isRunning();
  }

  /**
   * Returns the current PinVol settings. The files are only read again if they have been changed.
   */
  public PinVolPreferences getPinVolTablePreferences() {
    synchronized (lock) {
      String state = getFilesState();
      if (preferences == null || !state.equals(preferencesState)) {
        try {
          preferences = readPreferences();
          preferencesState = state;
        }
        catch (IOException e) {
          //e.g. locked by PinVol, retried with the next call
          LOG.error("Failed to load PinVol settings: {}", e.getMessage(), e);
        }
      }
      return preferences != null ? preferences : new PinVolPreferences();
    }
  }

  private String getFilesState() {
    StringBuilder builder = new StringBuilder();
    for (File file : List.of(getPinVolTablesIniFile(), getPinVolSettingsIniFile(), getPinVolVolIniFile())) {
      builder.append(file.getAbsolutePath()).append('|').append(file.lastModified()).append('|').append(file.length()).append('\n');
    }
    return builder.toString();
  }

  /**
   * @throws IOException if the table entries could not be read. They must not be saved then, all entries would get lost.
   */
  @NonNull
  private PinVolPreferences readPreferences() throws IOException {
    PinVolPreferences result = new PinVolPreferences();
    result.setSsfDbLimit(getInt(readIni(getPinVolSettingsIniFile()), "SSFdBLimit", result.getSsfDbLimit()));

    INIConfiguration volumes = readIni(getPinVolVolIniFile());
    result.setDefaultVol(getInt(volumes, "Default", result.getDefaultVol()));
    result.setNight(getInt(volumes, "Night", 0));
    result.setGlobal(getInt(volumes, "Global", 0));

    File tablesIni = getPinVolTablesIniFile();
    if (!tablesIni.exists()) {
      LOG.info("No PinVol table settings loaded, because {} was not found.", tablesIni.getAbsolutePath());
      return result;
    }

    //like in PinVol, the last entry wins if there are multiple with the same name
    Map<String, PinVolTableEntry> entries = new LinkedHashMap<>();
    for (String line : FileUtils.readLines(tablesIni, StandardCharsets.UTF_8)) {
      PinVolTableEntry entry = parseEntry(line);
      if (entry != null && entries.put(entry.getName(), entry) != null) {
        LOG.warn("Filtered duplicate PinVolTables.ini entry: {}", entry.getName());
      }
    }
    result.getTableEntries().addAll(entries.values());
    LOG.info("Loaded {} PinVol table entries.", entries.size());
    return result;
  }

  /**
   * Parses "name, primary, secondary[, back glass gain, rear gain, front gain]", old PinVol versions have no gains.
   */
  @Nullable
  private static PinVolTableEntry parseEntry(@NonNull String line) {
    if (line.isBlank() || line.stripLeading().startsWith("#")) {
      return null;
    }
    String[] split = line.split("\t", -1);
    try {
      if (split.length >= 3) {
        PinVolTableEntry entry = new PinVolTableEntry();
        entry.setName(split[0]);
        entry.setPrimaryVolume(Integer.parseInt(split[1].trim()));
        entry.setSecondaryVolume(Integer.parseInt(split[2].trim()));
        if (split.length >= 6) {
          entry.setSsfBassVolume(parseGain(split[3]));
          entry.setSsfRearVolume(parseGain(split[4]));
          entry.setSsfFrontVolume(parseGain(split[5]));
        }
        return entry;
      }
    }
    catch (NumberFormatException e) {
      //logged below
    }
    LOG.warn("Skipped malformed PinVolTables.ini entry: {}", line);
    return null;
  }

  private static int parseGain(@NonNull String value) {
    try {
      return Integer.parseInt(value.trim());
    }
    catch (NumberFormatException e) {
      return 0;
    }
  }

  @NonNull
  public File getPinVolFolder() {
    return getPinVolExe().getParentFile();
  }

  public File getPinVolTablesIniFile() {
    return new File(getPinVolFolder(), PIN_VOL_TABLES_INI);
  }

  /**
   * The additional settings of PinVol (Ltek), may not exist.
   */
  public File getPinVolExtrasIniFile() {
    return new File(getPinVolFolder(), PIN_VOL_EXTRAS_INI);
  }

  public File getPinVolSettingsIniFile() {
    return new File(getPinVolExe().getParentFile(), PIN_VOL_SETTINGS_INI);
  }

  public File getPinVolVolIniFile() {
    return new File(getPinVolExe().getParentFile(), PIN_VOL_VOL_INI);
  }

  private File getPinVolExe() {
    if (cachedPinVolExe == null) {
      cachedPinVolExe = resolvePinVolExe();
    }
    return cachedPinVolExe;
  }

  private File resolvePinVolExe() {
    String installFolderPreferences = (String) preferencesService.getPreferenceValue(PreferenceNames.PINVOL_FOLDER);
    return StringUtils.isEmpty(installFolderPreferences) ?
        new File(SystemService.RESOURCES, PIN_VOL_EXE) :
        new File(installFolderPreferences, PIN_VOL_EXE);
  }

  public PinVolPreferences save(@NonNull PinVolUpdate update) throws Exception {
    List<Game> games = new ArrayList<>();
    if (update.getTableVolume() != null) {
      for (Integer gameId : update.getGameIds()) {
        Game game = gameService.getGame(gameId);
        if (game == null) {
          continue;
        }
        if (game.isVpxGame() || game.isFpGame()) {
          games.add(game);
        }
        else {
          LOG.info("Skipped PinVol settings of \"{}\", PinVol only detects VPX and Future Pinball tables.", game.getGameDisplayName());
        }
      }
    }

    synchronized (lock) {
      writeTableFile(() -> {
        PinVolPreferences current = readPreferences();
        if (update.getSystemVolume() != null) {
          applyValues(current, PinVolPreferences.SYSTEM, update.getSystemVolume());
        }
        for (Game game : games) {
          applyValues(current, getKey(game, game.getGameFileName()), update.getTableVolume());
        }
        writeTables(current);
        return null;
      });
    }

    for (Game game : games) {
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.PINVOL, null);
    }
    return getPinVolTablePreferences();
  }

  public void delete(@NonNull Game game) {
    String key = getKey(game, game.getGameFileName());
    synchronized (lock) {
      if (!getPinVolTablePreferences().contains(key)) {
        return;
      }
      try {
        writeTableFile(() -> {
          PinVolPreferences current = readPreferences();
          current.getTableEntries().removeIf(e -> key.equals(e.getName()));
          writeTables(current);
          return null;
        });
        LOG.info("Deleted PinVol entry \"{}\"", key);
      }
      catch (Exception e) {
        throw new IllegalStateException("Failed to delete PinVol entry \"" + key + "\": " + e.getMessage(), e);
      }
    }
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.PINVOL, null);
  }

  /**
   * Keeps the volume of a table whose file has been renamed.
   *
   * @param keepExisting true if the old name is also used by another table
   */
  public void rename(@NonNull Game game, @NonNull String oldFileName, @NonNull String newFileName, boolean keepExisting) {
    String oldKey = getKey(game, oldFileName);
    String newKey = getKey(game, newFileName);
    synchronized (lock) {
      if (oldKey.equals(newKey) || !getPinVolTablePreferences().contains(oldKey)) {
        return;
      }
      try {
        writeTableFile(() -> {
          PinVolPreferences current = readPreferences();
          PinVolTableEntry entry = current.getTableEntry(oldKey);
          if (entry != null) {
            applyValues(current, newKey, entry);
            if (!keepExisting) {
              current.getTableEntries().remove(entry);
            }
            writeTables(current);
          }
          return null;
        });
        LOG.info("Renamed PinVol entry \"{}\" to \"{}\"", oldKey, newKey);
      }
      catch (Exception e) {
        LOG.error("Failed to rename PinVol entry \"{}\": {}", oldKey, e.getMessage(), e);
      }
    }
  }

  /**
   * Restores the content of the PinVol files from a backup, empty values are skipped.
   */
  public void restoreFiles(@Nullable String volIni, @Nullable String settingsIni, @Nullable String tablesIni, @Nullable String extrasIni) throws Exception {
    synchronized (lock) {
      writeFiles(() -> {
        writeFile(getPinVolVolIniFile(), volIni);
        writeFile(getPinVolSettingsIniFile(), settingsIni);
        writeFile(getPinVolTablesIniFile(), tablesIni);
        writeFile(getPinVolExtrasIniFile(), extrasIni);
        return null;
      });
    }
  }

  /**
   * Returns the name of the PinVol entry of the game, tables with the same file name share it.
   */
  @NonNull
  public static String getKey(@NonNull Game game, @Nullable String fileName) {
    boolean vpxGame = game.isVpxGame();
    return PinVolPreferences.getKey(fileName, vpxGame, !vpxGame && game.isFpGame());
  }

  private static void applyValues(@NonNull PinVolPreferences preferences, @NonNull String key, @NonNull PinVolTableEntry values) {
    PinVolTableEntry entry = preferences.getTableEntry(key);
    if (entry == null) {
      entry = new PinVolTableEntry();
      entry.setName(key);
      preferences.getTableEntries().add(entry);
    }
    entry.applyValues(values);
    entry.limitGains(preferences.getSsfDbLimit());
  }

  private void writeTables(@NonNull PinVolPreferences preferences) throws IOException {
    DateTimeFormatter df = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss").withZone(ZoneId.systemDefault());
    StringBuilder builder = new StringBuilder();
    builder.append("# PinVol volume levels list\r\n");
    builder.append("# Saved ").append(df.format(Instant.now())).append("\r\n\r\n");
    for (PinVolTableEntry tableEntry : preferences.getTableEntries()) {
      builder.append(tableEntry.toSettingsString());
    }
    writeFile(getPinVolTablesIniFile(), builder.toString());
  }

  /**
   * Replaces the file in one step, so that it is never missing or incomplete.
   */
  private void writeFile(@NonNull File file, @Nullable String content) throws IOException {
    if (StringUtils.isEmpty(content)) {
      return;
    }
    Path tempFile = Files.createTempFile(file.getAbsoluteFile().getParentFile().toPath(), file.getName(), ".tmp");
    try {
      Files.writeString(tempFile, content, StandardCharsets.UTF_8);
      Files.move(tempFile, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      //the file time may not differ from the previous one
      preferences = null;
      LOG.info("Written {}", file.getAbsolutePath());
    }
    finally {
      Files.deleteIfExists(tempFile);
    }
  }

  @Nullable
  private static INIConfiguration readIni(@NonNull File file) {
    if (!file.exists()) {
      LOG.info("Skipped loading of {}, file not found.", file.getAbsolutePath());
      return null;
    }
    INIConfiguration iniConfiguration = new INIConfiguration();
    iniConfiguration.setCommentLeadingCharsUsedInInput("#;");
    iniConfiguration.setSeparatorUsedInOutput("=");
    iniConfiguration.setSeparatorUsedInInput("=");
    try (FileReader fileReader = new FileReader(file, StandardCharsets.UTF_8)) {
      iniConfiguration.read(fileReader);
      return iniConfiguration;
    }
    catch (Exception e) {
      LOG.error("Failed to load {}: {}", file.getAbsolutePath(), e.getMessage(), e);
    }
    return null;
  }

  private static int getInt(@Nullable INIConfiguration iniConfiguration, @NonNull String key, int defaultValue) {
    try {
      return iniConfiguration != null ? iniConfiguration.getInt(key, defaultValue) : defaultValue;
    }
    catch (ConversionException e) {
      LOG.warn("Invalid PinVol value for \"{}\": {}", key, e.getMessage());
      return defaultValue;
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    this.enabled = preferencesService.getPreferences().getPinVolAutoStartEnabled();

    if (!OSUtil.isWindows()) {
      LOG.info("PinVol is only available on Windows, skipped volume initialization.");
    }
    else {
      setSystemVolume();
      new Thread(() -> {
        if (enabled) {
          startPinVol();
          LOG.info("Auto-started PinVol");
          boolean pinVolFound = systemService.isProcessRunning("PinVol");
          LOG.info("Found PinVol.exe process: {}", pinVolFound);
        }
        setInitialMute();
      }, "pinvol-autostart").start();
    }

    getPinVolTablePreferences();

    preferencesService.addChangeListener((propertyName, oldValue, newValue) -> {
      if (PreferenceNames.PINVOL_FOLDER.equals(propertyName)) {
        cachedPinVolExe = null;
      }
    });

    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
