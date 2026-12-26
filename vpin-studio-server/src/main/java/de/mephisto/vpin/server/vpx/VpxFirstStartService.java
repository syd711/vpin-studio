package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.restclient.vpx.VpxFirstStart;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Starts a new VPX 10.9 installation for the first time, so that it creates its own VPinballX.ini.
 * <p>
 * VPX is started without a command: it opens its frontend then (vpinball {@code CommandLineProcessor}), where the setup
 * wizard is shown until it has been finished ({@code StartupWizardModel::ShouldAutoOpen}). The editor ({@code -Edit})
 * creates the ini too, but does not show the wizard.
 */
@Service
public class VpxFirstStartService {
  private final static Logger LOG = LoggerFactory.getLogger(VpxFirstStartService.class);

  /** a process that can't be started or ends with an error during this time is reported to the user */
  private static final long START_CHECK_MS = 2000;

  private final VpxSettingsService vpxSettingsService;

  /**
   * The running processes by emulator id. They are not reported by {@link VPXCommandLineService#isLaunchedByStudio}: the
   * user may play tables in the frontend of VPX, they are monitored like all tables started outside of the Studio.
   */
  private final Map<Integer, CompletableFuture<Integer>> processes = new ConcurrentHashMap<>();

  public VpxFirstStartService(@NonNull VpxSettingsService vpxSettingsService) {
    this.vpxSettingsService = vpxSettingsService;
  }

  @NonNull
  public VpxFirstStart getStatus(@NonNull GameEmulator emulator) {
    VpxFirstStart status = new VpxFirstStart();
    status.setVersion(emulator.getEmulatorVersion());
    status.setRequired(EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion()) && !vpxSettingsService.isIniCreated(emulator));
    status.setRunning(isRunning(emulator));
    return status;
  }

  private boolean isRunning(@NonNull GameEmulator emulator) {
    CompletableFuture<Integer> process = processes.get(emulator.getId());
    return process != null && !process.isDone();
  }

  /**
   * @throws IllegalStateException if VPX is running already or can't be started
   */
  @NonNull
  public synchronized VpxFirstStart start(@NonNull GameEmulator emulator) {
    if (isRunning(emulator) || vpxSettingsService.isVpxRunning()) {
      throw new IllegalStateException("VPX is already running. Close it first.");
    }
    File exe = emulator.getExe();
    if (exe == null || !exe.isFile()) {
      throw new IllegalStateException("The VPX executable of \"" + emulator.getName() + "\" was not found" + (exe != null ? ": " + exe.getAbsolutePath() : "."));
    }

    List<String> command = new ArrayList<>();
    command.add(exe.getAbsolutePath());
    // the ini has to be created where the launch line of the emulator expects it
    command.addAll(vpxSettingsService.getLaunchOptions(emulator).toArguments());
    LOG.info("First start of \"{}\": {}", emulator.getName(), String.join(" ", command));

    CompletableFuture<Integer> process = new CompletableFuture<>();
    processes.put(emulator.getId(), process);
    Thread thread = new Thread(() -> {
      try {
        int exitCode = execute(command, exe.getParentFile());
        LOG.info("First start of \"{}\" finished (exit code {}).", emulator.getName(), exitCode);
        process.complete(exitCode);
      }
      catch (Exception e) {
        process.completeExceptionally(e);
      }
    }, "VPX First Start [" + emulator.getName() + "]");
    thread.setDaemon(true);
    thread.start();

    try {
      int exitCode = process.get(START_CHECK_MS, TimeUnit.MILLISECONDS);
      if (exitCode != 0) {
        throw new IllegalStateException("VPX was closed with exit code " + exitCode + ".");
      }
    }
    catch (TimeoutException e) {
      // the expected case: VPX is running
    }
    catch (ExecutionException e) {
      throw new IllegalStateException("VPX could not be started: " + e.getCause().getMessage(), e.getCause());
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return getStatus(emulator);
  }

  /**
   * Runs the command until the process ends, overwritten by tests.
   *
   * @return the exit code
   */
  int execute(@NonNull List<String> command, @NonNull File folder) throws Exception {
    // without cmd.exe, see VPXCommandLineService#execute
    SystemCommandExecutor executor = new SystemCommandExecutor(command, false);
    executor.setDir(folder);
    return executor.executeCommand();
  }
}
