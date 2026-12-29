package de.mephisto.vpin.server.pinvol;

import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;

/**
 * Tells PinVol (Ltek) the running table of the emulators that have no PinVolLink plugin: Future Pinball and VPX before 10.9.
 * PinVol uses the volume of the table then, whichever window is in front.
 */
@Component
public class PinVolTableNotifier implements InitializingBean, TableStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(PinVolTableNotifier.class);

  /** the launch event is sent before the emulator is started */
  private static final int EMULATOR_START_TIMEOUT_MS = 60000;

  @Autowired
  private PinVolService pinVolService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  /** the search for the emulator process of an older launch is given up */
  private Object currentLaunch;
  private long announcedPid;

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    Game game = event.getGame();
    Object launch = new Object();
    synchronized (this) {
      currentLaunch = launch;
      announcedPid = 0;
    }
    if (isPluginMissing(game) && pinVolService.isExtendedRunning()) {
      Thread thread = new Thread(() -> announce(game, launch), "pinvol-table-notifier");
      thread.setDaemon(true);
      thread.start();
    }
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    long pid;
    synchronized (this) {
      currentLaunch = null;
      pid = announcedPid;
      announcedPid = 0;
    }
    if (pid > 0) {
      pinVolService.sendMessage("table end " + pid);
    }
  }

  private void announce(@NonNull Game game, @NonNull Object launch) {
    try {
      long deadline = System.currentTimeMillis() + EMULATOR_START_TIMEOUT_MS;
      while (System.currentTimeMillis() < deadline) {
        Long pid = findEmulatorPid(game);
        synchronized (this) {
          if (currentLaunch != launch) {
            return;
          }
          if (pid != null) {
            // without the process id PinVol ends the table after 5 seconds, unless a VPX process is running
            if (pinVolService.sendMessage(createStartMessage(pid, game))) {
              announcedPid = pid;
              LOG.info("Announced \"{}\" to PinVol, process {}", game.getGameFileName(), pid);
            }
            return;
          }
        }
        Thread.sleep(500);
      }
      LOG.info("Found no emulator process for \"{}\", PinVol uses the window title.", game.getGameFileName());
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    catch (Exception e) {
      LOG.warn("Failed to announce \"{}\" to PinVol: {}", game.getGameFileName(), e.getMessage(), e);
    }
  }

  @NonNull
  static String createStartMessage(long pid, @NonNull Game game) {
    String title = String.valueOf(game.getGameDisplayName()).replaceAll("[\\r\\n]+", " ");
    return "table start " + pid + "|" + game.getGameFile().getAbsolutePath() + "|" + title;
  }

  static boolean isPluginMissing(@NonNull Game game) {
    return game.isFpGame() || (game.isVpxGame() && game.getEmulator() != null
        && !EmulatorVersion.isVpx109CommandLine(game.getEmulator().getEmulatorVersion()));
  }

  /** package visible for tests */
  @Nullable
  Long findEmulatorPid(@NonNull Game game) {
    boolean fp = game.isFpGame();
    // the newest one, the emulator of the previous table may still be closing
    return ProcessHandle.allProcesses()
        .filter(p -> p.info().command().map(c -> isEmulator(new File(c).getName(), fp)).orElse(false))
        .max(Comparator.comparing(p -> p.info().startInstant().orElse(Instant.MIN)))
        .map(ProcessHandle::pid)
        .orElse(null);
  }

  static boolean isEmulator(@NonNull String exeName, boolean fp) {
    String name = exeName.toLowerCase(Locale.ROOT);
    return fp ? name.equals("future pinball.exe") : name.startsWith("vpinball") && name.endsWith(".exe");
  }

  @Override
  public void afterPropertiesSet() {
    frontendStatusService.addTableStatusChangeListener(this);
  }
}
