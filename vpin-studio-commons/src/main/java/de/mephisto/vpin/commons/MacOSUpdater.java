package de.mephisto.vpin.commons;

import de.mephisto.vpin.commons.utils.Updater;
import de.mephisto.vpin.restclient.util.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;


public class MacOSUpdater {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final String UPDATE_CLIENT_SCRIPT_NAME = "update-client.sh";

  private static final Pattern SAFE_VERSION = Pattern.compile("[0-9A-Za-z.+-]+");

  public static void createUpdateScript(String appVersion, String newVersion) {
    try {

      if (!SAFE_VERSION.matcher(appVersion).matches() || !SAFE_VERSION.matcher(newVersion).matches()) {
        throw new IllegalArgumentException("Unexpected version format: " + appVersion + " -> " + newVersion);
      }

      LOG.info("Creating update script: " + UPDATE_CLIENT_SCRIPT_NAME);
      String macWritePath = System.getProperty("MAC_WRITE_PATH");
      String script = Updater.loadTemplate("update-client-macos.sh")
          .replace("{{MAC_WRITE_PATH}}", macWritePath)
          .replace("{{MAC_JAR_PATH}}", System.getProperty("MAC_JAR_PATH"))
          .replace("{{MAC_APP_PATH}}", System.getProperty("MAC_APP_PATH"))
          .replace("{{OLD_VERSION_RE}}", escapeSedPattern(appVersion))
          .replace("{{NEW_VERSION}}", escapeSedReplacement(newVersion));
      createScript(UPDATE_CLIENT_SCRIPT_NAME, script);
    }
    catch (Exception e) {
      LOG.error("Failed to create update script: {}", e.getMessage(), e);
    }
  }

  /**
   * Starts the update script detached from the app: in its own process group (job control via "set -m"),
   * with nohup and without pipes to this JVM. A direct child shares the app's process group and is killed
   * together with the app when the script quits it with "killall VPin-Studio", so the update stopped after
   * "Closing App...".
   */
  public static void launchUpdateScript() throws Exception {
    String basePath = System.getProperty("MAC_WRITE_PATH");
    String script = basePath + UPDATE_CLIENT_SCRIPT_NAME;
    LOG.info("Launching update script {} (base path {})", script, basePath);

    // with "sh -c cmd arg0" the script path is $0
    ProcessBuilder processBuilder = new ProcessBuilder("/bin/sh", "-c",
        "set -m; nohup \"$0\" </dev/null >/dev/null 2>&1 &", script);
    processBuilder.directory(new File(basePath));
    processBuilder.redirectErrorStream(true);
    processBuilder.redirectOutput(ProcessBuilder.Redirect.DISCARD);

    Process process = processBuilder.start();
    // the launching shell returns at once, the update script keeps running in the background
    if (process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0) {
      LOG.info("Upgrade process started.");
    }
    else {
      LOG.warn("Upgrade process did not start successfully within the time limit.");
    }
  }

  private static void createScript(String name, String body) throws IOException {
    try {
      LOG.info("Writing script " + name);
      File file = FileUtils.writeBatch(name, body);

      LOG.info("Bash file created: " + body);

      Set<PosixFilePermission> perms = new HashSet<>();
      perms.add(PosixFilePermission.OWNER_READ);
      perms.add(PosixFilePermission.OWNER_WRITE);
      perms.add(PosixFilePermission.OWNER_EXECUTE);
      Files.setPosixFilePermissions(file.toPath(), perms);
      LOG.info("Applied execute permissions to: " + file.getAbsolutePath());
    }
    catch (Exception e) {
      LOG.error("Failed to create script file: {}", e.getMessage(), e);
    }
  }

  public static void UpdateAppVersion(String appVersion, String newVersion) throws IOException {
    String cfgfilePath = System.getProperty("MAC_JAR_PATH") + "/VPin-Studio.cfg";
    String pListfilePath = System.getProperty("MAC_JAR_PATH") + "/../Info.plist";
    try {
     // Not necessary anymore as a full install was needed for Java update. This was implemented as a fix...way back when.
      // ReplaceTextinFile(cfgfilePath, "3.12.8", newVersion);
      //ReplaceTextinFile(pListfilePath, "3.12.8", newVersion);
      ReplaceTextinFile(cfgfilePath, appVersion, newVersion);
      LOG.info("Mac Updater: Incremented app version from " + appVersion + " to " + newVersion + " in " + cfgfilePath);
      ReplaceTextinFile(pListfilePath, appVersion, newVersion);
      LOG.info("Mac Updater: Incremented app version from " + appVersion + " to " + newVersion + " in " + pListfilePath);
    }
    catch (IOException e) {
      LOG.error("Failed to increment mac app version: {}", e.getMessage(), e);
    }
  }

  public static void ReplaceTextinFile(String PATH, String oldText, String newText) throws IOException {
    try {
      String fileContent = Files.readString(Paths.get(PATH));
      fileContent = fileContent.replaceAll(oldText, newText);
      Files.writeString(Paths.get(PATH), fileContent);
      LOG.info("Replaced Text in File: " + oldText + " to " + newText + " in " + PATH);
    }
    catch (IOException e) {
      LOG.error("Error replacing Text in File: {}", e.getMessage(), e);
    }
  }

  // sed basic regex: escape \ . [ ] * ^ $ and the / delimiter
  private static String escapeSedPattern(String s) {
    return s.replaceAll("[\\\\.\\[\\]*^$/]", "\\\\$0");
  }

  // sed replacement: escape \ & and the / delimiter
  private static String escapeSedReplacement(String s) {
    return s.replaceAll("[\\\\&/]", "\\\\$0");
  }

}

