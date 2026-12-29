package de.mephisto.vpin.server.fp;

import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.emulators.EmulatorService;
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
import java.util.Arrays;
import java.util.List;

/**
 * "Future Pinball.exe"  -open "C:\vPinball\FuturePinball\Tables\Retroflair - BAM Edition 1.4 (PinEvent 1.1).fpt" -play -exit
 */
@Service
public class FPCommandLineService implements ApplicationContextAware {
  private final static Logger LOG = LoggerFactory.getLogger(FPCommandLineService.class);

  @Autowired
  private SystemService systemService;

  @Autowired
  private FPLaunchService fpLaunchService;

  private ApplicationContext applicationContext;

  public boolean execute(@NonNull Game game, @Nullable String altExe) {
    File gameFile = game.getGameFile();
    GameEmulator emulator = game.getEmulator();
    File fpExe = emulator.getExe();

    FrontendService frontendService = applicationContext.getBean(FrontendService.class);
    TableDetails tableDetails = frontendService.getTableDetails(game.getId());
    String altLaunchExe = tableDetails != null ? tableDetails.getAltLaunchExe() : null;
    if (altExe != null) {
      fpExe = new File(emulator.getInstallationFolder(), altExe);
      if (!fpExe.exists()) {
        fpExe = new File(new File(emulator.getInstallationFolder(), "BAM"), "FPLoader.exe");
      }
    }
    else if (!StringUtils.isEmpty(altLaunchExe)) {
      fpExe = new File(emulator.getInstallationFolder(), altLaunchExe);
      if (!fpExe.exists()) {
        fpExe = new File(new File(emulator.getInstallationFolder(), "BAM"), altLaunchExe);
      }
    }

    try {
      fpLaunchService.prepareLaunch(game, tableDetails, FrontendType.Popper.equals(frontendService.getFrontendType()));
      SystemCommandExecutor executor = new SystemCommandExecutor(getLaunchCommand(fpExe, gameFile), false);
      executor.setDir(fpExe.getParentFile());
      executor.executeCommandAsync();
      fpLaunchService.monitorLaunch();

      StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
      if (standardErrorFromCommand != null && !StringUtils.isEmpty(standardErrorFromCommand.toString())) {
        LOG.error("FP command failed:\n{}", standardErrorFromCommand);
        return false;
      }
      return true;
    }
    catch (Exception e) {
      LOG.error("Error executing FP command: {}", e.getMessage(), e);
    }
    return false;
  }

  /**
   * The loader of BAM gets the same parameters as in the launch scripts of the frontends. With /STAYINRAM it does not exit
   * before Future Pinball.
   */
  static List<String> getLaunchCommand(@NonNull File exe, @NonNull File gameFile) {
    String exePath = "\"" + exe.getAbsolutePath() + "\"";
    String tablePath = "\"" + gameFile.getAbsolutePath() + "\"";
    if (exe.getName().equalsIgnoreCase("FPLoader.exe")) {
      return List.of(exePath, "/open", tablePath, "/play", "/exit", "/arcaderender", "/STAYINRAM");
    }
    return List.of(exePath, "-open", tablePath, "-play", "-exit");
  }

  public File export(@NonNull Game game, @NonNull String commandParam, @NonNull String fileSuffix) {
    File gameFile = game.getGameFile();

    GameEmulator emulator = game.getEmulator();
    File fpExe = emulator.getExe();
    File target = new File(gameFile.getParentFile(), FilenameUtils.getBaseName(gameFile.getName()) + "." + fileSuffix);

    try {
      List<String> strings = Arrays.asList(fpExe.getName(), commandParam, "\"" + gameFile.getAbsolutePath() + "\"");
      LOG.info("Executing FP {}command: {}", commandParam, String.join(" ", strings));
      SystemCommandExecutor executor = new SystemCommandExecutor(strings);
      executor.setDir(fpExe.getParentFile());
      executor.executeCommandAsync();

      StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
      if (standardErrorFromCommand != null && !StringUtils.isEmpty(standardErrorFromCommand.toString())) {
        LOG.error("FP command failed:\n{}", standardErrorFromCommand);
      }
    }
    catch (Exception e) {
      LOG.error("Error executing FP command: {}", e.getMessage(), e);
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
        systemService.killProcesses("Future Pinball");
        break;
      }
    }

    return target;
  }

  public boolean launch() {
    EmulatorService emulatorService = applicationContext.getBean(EmulatorService.class);
    List<GameEmulator> gameEmulators = emulatorService.getValidGameEmulators();
    for (GameEmulator gameEmulator : gameEmulators) {
      if (gameEmulator.isFpEmulator()) {
        File fpExe = gameEmulator.getExe();
        try {
          List<String> strings = Arrays.asList(fpExe.getName());
          SystemCommandExecutor executor = new SystemCommandExecutor(strings);
          executor.setDir(fpExe.getParentFile());
          executor.executeCommandAsync();

          StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
          if (standardErrorFromCommand != null && !StringUtils.isEmpty(standardErrorFromCommand.toString())) {
            LOG.error("FP command failed:\n{}", standardErrorFromCommand);
            return false;
          }
        }
        catch (Exception e) {
          LOG.error("Error executing VPX command: {}", e.getMessage(), e);
          return false;
        }
        return true;
      }
    }

    LOG.warn("No Future Pinball emulator found to launch.");
    return false;
  }

  @Override
  public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
    this.applicationContext = applicationContext;
  }
}
