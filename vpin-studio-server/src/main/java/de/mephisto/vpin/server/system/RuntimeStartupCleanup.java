package de.mephisto.vpin.server.system;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.commons.utils.runtime.RuntimeUpdater;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.File;

/**
 * The server came up healthy: the previous runtime of a runtime swap is no longer needed.
 */
@Component
public class RuntimeStartupCleanup {
  private final static Logger LOG = LoggerFactory.getLogger(RuntimeStartupCleanup.class);

  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    Thread thread = new Thread(() -> {
      RuntimeUpdater.cleanup();

      // replaced by the runtime update in the Update Manager preferences
      File legacyScript = new File(SystemInfo.RESOURCES, "update-runtime.bat");
      if (legacyScript.exists() && legacyScript.delete()) {
        LOG.info("Deleted obsolete {}", legacyScript.getAbsolutePath());
      }
    }, "Runtime Cleanup");
    thread.setDaemon(true);
    thread.start();
  }
}
