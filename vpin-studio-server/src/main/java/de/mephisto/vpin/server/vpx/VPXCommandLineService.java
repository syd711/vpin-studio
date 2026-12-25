package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.EmulatorCrash;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class VPXCommandLineService implements ApplicationContextAware {
  private final static Logger LOG = LoggerFactory.getLogger(VPXCommandLineService.class);

  private ApplicationContext applicationContext;

  private final AtomicInteger activeLaunches = new AtomicInteger();
  private volatile long lastLaunchAt = 0;

  /**
   * @return true if a VPX process started by the Studio is running or has been started during the given time. This
   * includes starts that are no actual play, e.g. the camera mode, exports and recordings.
   */
  public boolean isLaunchedByStudio(long withinMs) {
    return activeLaunches.get() > 0 || System.currentTimeMillis() - lastLaunchAt < withinMs;
  }

  /**
   * Resolves the executable used to launch the given game: the explicit alt exe, the table's alt launch exe
   * or the emulator default, falling back to the emulator default if the selected one does not exist.
   *
   * @return the executable or null if neither the selected one nor the emulator default exists
   */
  @Nullable
  public File getLaunchExe(@NonNull Game game, @Nullable String altExe) {
    GameEmulator emulator = game.getEmulator();
    File vpxExe = emulator.getExe();

    FrontendService frontendService = applicationContext.getBean(FrontendService.class);
    TableDetails tableDetails = frontendService.getTableDetails(game.getId());
    String altLaunchExe = tableDetails != null ? tableDetails.getAltLaunchExe() : null;
    if (altExe != null) {
      vpxExe = new File(emulator.getInstallationFolder(), altExe);
    }
    else if (!StringUtils.isEmpty(altLaunchExe)) {
      vpxExe = new File(emulator.getInstallationFolder(), altLaunchExe);
    }

    if (vpxExe == null || !vpxExe.exists()) {
      File defaultExe = emulator.getExe();
      if (defaultExe == null || !defaultExe.exists()) {
        LOG.error("Cannot launch \"{}\": VPX executable {} not found.", game.getGameDisplayName(), vpxExe != null ? vpxExe.getAbsolutePath() : null);
        return null;
      }
      LOG.warn("VPX executable {} not found, falling back to emulator default {}", vpxExe != null ? vpxExe.getAbsolutePath() : null, defaultExe.getAbsolutePath());
      vpxExe = defaultExe;
    }
    return vpxExe;
  }

  public boolean execute(@NonNull Game game, @Nullable String altExe, @NonNull String... commandParams) {
    File gameFile = game.getGameFile();
    File vpxExe = getLaunchExe(game, altExe);
    if (vpxExe == null) {
      return false;
    }

    try {
      List<String> strings = new ArrayList<>();
      strings.add(vpxExe.getAbsolutePath());
      // the settings location of the frontend's launch line, so that the Studio starts VPX with the same settings
      strings.addAll(VpxLaunchOptions.of(game.getEmulator()).toArguments());
      for (String commandParam : commandParams) {
        strings.add(commandParam);
      }
      strings.add(gameFile.getAbsolutePath());
      LOG.info("Executing VPX command: {}", String.join(" ", strings));
      // prependCmd=false: bypasses cmd.exe so ProcessBuilder calls CreateProcess directly with a UTF-16
      // path. cmd.exe on en_US Windows uses OEM code page 437 which cannot represent characters like the
      // en dash (U+2013), causing table filenames containing such characters to be garbled and not found.
      // The exe must be an absolute path because ProcessBuilder does not search the working directory.
      SystemCommandExecutor executor = new SystemCommandExecutor(strings, false);
      executor.setDir(vpxExe.getParentFile());

      GameStatusService gameStatusService = applicationContext.getBean(GameStatusService.class);
      gameStatusService.setCrash(null);
      long launchedAt = System.currentTimeMillis();
      lastLaunchAt = launchedAt;
      Thread launchThread = new Thread(() -> {
        activeLaunches.incrementAndGet();
        try {
          int exitCode = executor.executeCommand();
          checkForCrash(game, vpxExe, launchedAt, exitCode, gameStatusService);
        }
        catch (Exception e) {
          LOG.error("Failed to execute VPX command {}: {}", String.join(" ", strings), e.getMessage(), e);
        }
        finally {
          activeLaunches.decrementAndGet();
        }
      });
      launchThread.setName("VPX Process [" + game.getGameDisplayName() + "]");
      launchThread.setDaemon(true);
      launchThread.start();

      StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
      if (standardErrorFromCommand != null && !StringUtils.isEmpty(standardErrorFromCommand.toString())) {
        LOG.error("VPX command failed:\n{}", standardErrorFromCommand);
        return false;
      }
      return true;
    }
    catch (Exception e) {
      LOG.error("Error executing VPX command: {}", e.getMessage(), e);
    }
    return false;
  }

  /**
   * Called when the launched VPX process is gone: a crash report written since the launch or an NTSTATUS exit
   * code is stored in the game status, where the Studio picks it up.
   */
  private void checkForCrash(@NonNull Game game, @NonNull File vpxExe, long launchedAt, int exitCode, @NonNull GameStatusService gameStatusService) {
    EmulatorCrash crash = VPXCrashReport.read(vpxExe, launchedAt);
    if (crash == null && !VPXCrashReport.isCrashExitCode(exitCode)) {
      LOG.info("VPX exited for \"{}\" (exit code {}).", game.getGameDisplayName(), exitCode);
      return;
    }
    if (crash == null) {
      crash = new EmulatorCrash();
    }
    crash.setGameId(game.getId());
    crash.setGameName(game.getGameDisplayName());
    crash.setExitCode(exitCode);
    LOG.error("VPX crashed for \"{}\": exit code 0x{}, {}", game.getGameDisplayName(), Integer.toHexString(exitCode).toUpperCase(), crash);
    gameStatusService.setCrash(crash);
  }

  public File export(@NonNull Game game, @NonNull String commandParam, @NonNull String fileSuffix) {
    File gameFile = game.getGameFile();
    GameEmulator emulator = game.getEmulator();
    File vpxExe = emulator.getExe();
    SystemCommandExecutor executor = null;
    File target = new File(gameFile.getParentFile(), FilenameUtils.getBaseName(gameFile.getName()) + "." + fileSuffix);

    try {
      List<String> strings = new ArrayList<>();
      strings.add(vpxExe.getAbsolutePath());
      strings.addAll(VpxLaunchOptions.of(emulator).toArguments());
      strings.add(commandParam);
      strings.add(gameFile.getAbsolutePath());
      LOG.info("Executing VPX {}command: {}", commandParam, String.join(" ", strings));
      // prependCmd=false: see execute() for the code page rationale
      executor = new SystemCommandExecutor(strings, false);
      executor.setDir(vpxExe.getParentFile());
      lastLaunchAt = System.currentTimeMillis();
      executor.executeCommandAsync();

      StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
      if (standardErrorFromCommand != null && !StringUtils.isEmpty(standardErrorFromCommand.toString())) {
        LOG.error("VPX command failed:\n{}", standardErrorFromCommand);
      }
    }
    catch (Exception e) {
      LOG.error("Error executing VPX command: {}", e.getMessage(), e);
    }

    int count = 0;
    while (!target.exists()) {
      count++;
      try {
        Thread.sleep(500);
      }
      catch (InterruptedException e) {
        //ignore
      }
      if (count > 20) {
        LOG.error("Timeout waiting for the generation of {}", target.getAbsolutePath());
        // only the VPX started here, another one may be running a table
        if (executor != null) {
          executor.killProcess();
        }
        break;
      }
    }

    return target;
  }

  @Override
  public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
    this.applicationContext = applicationContext;
  }
}
