package de.mephisto.vpin.commons.utils;

import de.mephisto.vpin.commons.MacOSUpdater;
import de.mephisto.vpin.commons.utils.runtime.RuntimeUpdater;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class Updater {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  // guards against two overlapping downloads writing to the same temp/target file concurrently
  private final static Set<String> ACTIVE_DOWNLOADS = ConcurrentHashMap.newKeySet();

  // targets whose last download failed, so that whoever polls the progress does not wait forever
  private final static Set<String> FAILED_DOWNLOADS = ConcurrentHashMap.newKeySet();

  /**
   * Returned by {@link #getDownloadProgress(String, long)} if the download failed.
   */
  public final static int DOWNLOAD_FAILED = -1;

  private final static int CONNECT_TIMEOUT_MS = 10000;

  public final static String BASE_URL = "https://github.com/syd711/vpin-studio/releases/download/%s/";
  private final static String LATEST_RELEASE_URL = "https://github.com/syd711/vpin-studio/releases/latest";
  public static String LATEST_VERSION = null;

  public final static String SERVER_ZIP = "VPin-Studio-Server.zip";
  public final static long SERVER_ZIP_SIZE = 505 * 1000 * 1000;

  public final static String UI_ZIP = "VPin-Studio.zip";
  public final static String UI_JAR_ZIP = "vpin-studio-ui-jar.zip";
  public final static long UI_ZIP_SIZE = 166 * 1000 * 1000;

  // The bundled Java runtime is defined in runtime.json, see RuntimeUpdater

  private final static String DOWNLOAD_SUFFIX = ".bak";

  public static boolean downloadUpdate(String versionSegment, String targetZip) {
    clearDownload(targetZip);
    File out = new File(getWriteableBaseFolder(), targetZip);
    String url = String.format(BASE_URL, versionSegment) + targetZip;
    return download(url, out);
  }

  /**
   * Deletes a leftover archive of an earlier download. Call it before the download thread is started:
   * {@link #getDownloadProgress(String, long)} reports 100% for an existing archive, so a stale one from a
   * failed or aborted update was installed (or deleted under the installer's feet) before the new download began.
   */
  public static void clearDownload(String targetZip) {
    File zip = new File(getWriteableBaseFolder(), targetZip);
    if (ACTIVE_DOWNLOADS.contains(zip.getAbsolutePath())) {
      return;
    }
    FAILED_DOWNLOADS.remove(zip.getAbsolutePath());
    if (zip.exists() && !zip.delete()) {
      LOG.warn("Failed to delete stale download {}", zip.getAbsolutePath());
    }
    File tmp = new File(getWriteableBaseFolder(), targetZip + DOWNLOAD_SUFFIX);
    if (tmp.exists() && !tmp.delete()) {
      LOG.warn("Failed to delete stale download {}", tmp.getAbsolutePath());
    }
  }

  /**
   * @return the progress in percent, 100 if the archive is complete or {@link #DOWNLOAD_FAILED}
   */
  public static int getDownloadProgress(String targetZip, long estimatedSize) {
    File tmp = new File(getWriteableBaseFolder(), targetZip + DOWNLOAD_SUFFIX);
    File zip = new File(getWriteableBaseFolder(), targetZip);
    if (zip.exists() && !ACTIVE_DOWNLOADS.contains(zip.getAbsolutePath())) {
      return 100;
    }
    if (FAILED_DOWNLOADS.contains(zip.getAbsolutePath())) {
      return DOWNLOAD_FAILED;
    }

    int percentage = (int) (tmp.length() * 100 / estimatedSize);
    if (percentage > 99) {
      percentage = 99;
    }

    LOG.info("{} download at {}%", tmp.getAbsolutePath(), percentage);
    return percentage;
  }

  public static boolean download(String downloadUrl, File target) {
    return downloadAndOverwrite(downloadUrl, target, false);
  }

  public static boolean downloadAndOverwrite(String downloadUrl, File target, boolean overwrite) {
    String downloadKey = target.getAbsolutePath();
    if (!ACTIVE_DOWNLOADS.add(downloadKey)) {
      LOG.warn("Download of \"{}\" is already in progress, skipping duplicate request for {}", downloadKey, downloadUrl);
      return false;
    }

    // next to the target, so that moving it is only a rename
    File tmp = new File(target.getAbsoluteFile().getParentFile(), target.getName() + DOWNLOAD_SUFFIX);
    boolean success = false;
    FAILED_DOWNLOADS.remove(downloadKey);
    try {
      LOG.info("Downloading {}", downloadUrl);
      URL url = URI.create(downloadUrl).toURL();
      HttpURLConnection connection = (HttpURLConnection) url.openConnection();
      connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
      connection.setReadTimeout(5000);
      connection.setUseCaches(false);
      connection.setRequestProperty("Cache-Control", "no-cache, no-store");
      connection.setRequestProperty("Pragma", "no-cache");

      long expectedLength;
      long bytesWritten = 0;
      try (BufferedInputStream in = new BufferedInputStream(connection.getInputStream());
           FileOutputStream fileOutputStream = new FileOutputStream(tmp)) {
        expectedLength = connection.getContentLengthLong();
        byte[] dataBuffer = new byte[1024];
        int bytesRead;
        while ((bytesRead = in.read(dataBuffer, 0, 1024)) != -1) {
          fileOutputStream.write(dataBuffer, 0, bytesRead);
          bytesWritten += bytesRead;
        }
      }

      if (expectedLength > 0 && bytesWritten != expectedLength) {
        LOG.error("Download of \"{}\" is incomplete or corrupt: expected {} bytes, but received {} bytes. Discarding download.",
            downloadUrl, expectedLength, bytesWritten);
        return false;
      }

      if (overwrite && target.exists() && !target.delete()) {
        LOG.error("Failed to overwrite target file \"{}\"", target.getAbsolutePath());
        return false;
      }

      // Move, never copy: getDownloadProgress() reports 100% as soon as the target exists and the update is
      // installed right away. A copy of the 500 MB server zip was still running then and was cut off by the
      // server shutdown, leaving a corrupt archive (Windows preallocates the full length, the rest is zeros).
      if (!moveIntoPlace(tmp, target)) {
        return false;
      }
      LOG.info("Download of {}/({}) finished", target.getAbsolutePath(), target.length());
      success = true;
      return true;
    }
    catch (Exception e) {
      LOG.error("Updater Failed to execute download: {}", e.getMessage(), e);
      return false;
    }
    finally {
      if (!success) {
        FAILED_DOWNLOADS.add(downloadKey);
        if (tmp.exists() && !tmp.delete()) {
          LOG.warn("Failed to delete download temp file {}", tmp.getAbsolutePath());
        }
      }
      ACTIVE_DOWNLOADS.remove(downloadKey);
    }
  }

  /**
   * Makes the downloaded file appear under its final name in one step, so nobody sees a half written target.
   */
  private static boolean moveIntoPlace(File tmp, File target) {
    try {
      try {
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      }
      catch (AtomicMoveNotSupportedException e) {
        // the temp file is created next to the target, a plain move is still a rename
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      return true;
    }
    catch (IOException e) {
      LOG.error("Failed to move download temp file {} to {}: {}", tmp.getAbsolutePath(), target.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  public static void download(String downloadUrl, File target, boolean synchronous) {
    if (synchronous) {
      download(downloadUrl, target);
    }
    else {
      new Thread(() -> {
        download(downloadUrl, target);
      }).start();
    }
  }

  public static boolean installServerUpdate() throws IOException {
    if (OSUtil.isLinux()) {
      String cmds = loadTemplate("update-server-linux.sh");
      File file = FileUtils.writeBatch("update-server.sh", cmds);
      LOG.info("Written temporary bash: {}", cmds);

      Set<PosixFilePermission> perms = new HashSet<>();
      perms.add(PosixFilePermission.OWNER_READ);
      perms.add(PosixFilePermission.OWNER_WRITE);
      perms.add(PosixFilePermission.OWNER_EXECUTE);
      Files.setPosixFilePermissions(file.toPath(), perms);
      LOG.info("Applied execute permissions to: {}", file.getAbsolutePath());

      List<String> commands = List.of("./update-server.sh");
      SystemCommandExecutor executor = new SystemCommandExecutor(commands, false);
      executor.setDir(getWriteableBaseFolder());
      executor.enableLogging(true);
      executor.executeCommandAsync();
    }
    else {
      FileUtils.writeBatch("update-server.bat", loadTemplate("update-server.bat"));
      List<String> commands = Arrays.asList("cmd", "/c", "start", "update-server.bat");
      SystemCommandExecutor executor = new SystemCommandExecutor(commands);
      executor.setDir(getWriteableBaseFolder());
      executor.executeCommandAsync();
    }
    return true;
  }

  public static boolean installClientUpdate(@Nullable String oldVersion, @Nullable String newVersion) throws IOException {
    if (OSUtil.isWindows()) {
      String cmds = loadTemplate("update-client-windows.bat");
      FileUtils.writeBatch("update-client.bat", cmds);
      LOG.info("Written temporary batch: {}", cmds);
      List<String> commands = Arrays.asList("cmd", "/c", "start", "update-client.bat");
      SystemCommandExecutor executor = new SystemCommandExecutor(commands);
      executor.setDir(getWriteableBaseFolder());
      executor.executeCommandAsync();
      new Thread(() -> {
        try {
          Thread.sleep(2000);
          System.exit(0);
        }
        catch (InterruptedException e) {
          //ignore
        }
      }).start();
    }
    else if (OSUtil.isLinux()) {
      try {
        String cmds = loadTemplate("update-client-linux.sh");
        File file = FileUtils.writeBatch("update-client.sh", cmds);
        LOG.info("Written temporary bash: {}", cmds);

        Set<PosixFilePermission> perms = new HashSet<>();
        perms.add(PosixFilePermission.OWNER_READ);
        perms.add(PosixFilePermission.OWNER_WRITE);
        perms.add(PosixFilePermission.OWNER_EXECUTE);
        Files.setPosixFilePermissions(file.toPath(), perms);
        LOG.info("Applied execute permissions to : {}", file.getAbsolutePath());

        List<String> commands = List.of("./update-client.sh");
        SystemCommandExecutor executor = new SystemCommandExecutor(commands, false);
        executor.setDir(getWriteableBaseFolder());
        executor.enableLogging(true);
        executor.executeCommandAsync();
        new Thread(() -> {
          try {
            LOG.info("Exiting Studio");
            Thread.sleep(2000);
            System.exit(0);
          }
          catch (InterruptedException e) {
            //ignore
          }
        }).start();
      }
      catch (Exception e) {
        LOG.error("Failed to execute update: {}", e.getMessage(), e);
      }
    }
    else if (OSUtil.isMac()) {
      // For the macOS we'll use our startup bash to perform our upgrade.
      try {
        // Create update-client script.
        MacOSUpdater.createUpdateScript(oldVersion, newVersion);

        //Moved to script above to prevent app not updating due to changes breaking signing seal
        // null versions: runtime-only update, the app stays as it is
       // if (oldVersion != null && newVersion != null) {
          //MacOSUpdater.UpdateAppVersion(oldVersion, newVersion);
        //}

        // Log the exit message
        LOG.info("Exiting VPin-Studio to perform update...");
        MacOSUpdater.launchUpdateScript();
      }
      catch (Exception e) {
        LOG.error("Failed to execute update and restart: {}", e.getMessage(), e);
      }
    }
    return true;
  }

  public static void restartServer() {
    List<String> commands = List.of("VPin-Studio-Server.exe");
    SystemCommandExecutor executor = new SystemCommandExecutor(commands);
    executor.setDir(getWriteableBaseFolder());
    executor.executeCommandAsync();
  }

  /**
   * Relaunches the Studio client and exits the current process.
   *
   * @param releaseInstanceLock called before the new process is spawned, so the new
   *                            instance does not detect this (still running) process
   *                            as an already-running instance and refuse to start.
   */
  public static void restartClient(Runnable releaseInstanceLock) {
    if (releaseInstanceLock != null) {
      releaseInstanceLock.run();
    }

    if (OSUtil.isWindows()) {
      List<String> commands = List.of("VPin-Studio.exe");
      SystemCommandExecutor executor = new SystemCommandExecutor(commands);
      executor.setDir(getWriteableBaseFolder());
      executor.executeCommandAsync();
    }
    else if (OSUtil.isMac()) {
      try {
        new ProcessBuilder("open", System.getProperty("MAC_APP_PATH")).start();
      }
      catch (Exception e) {
        LOG.error("Failed to restart client on macOS: {}", e.getMessage(), e);
        return;
      }
    }
    else {
      LOG.warn("Automatic client restart is not supported on this OS, please restart manually.");
      return;
    }

    new Thread(() -> {
      try {
        Thread.sleep(2000);
        System.exit(0);
      }
      catch (InterruptedException e) {
        //ignore
      }
    }).start();
  }

  /**
   * @return the version of the latest release, null if it could not be resolved
   */
  @Nullable
  public static String checkForUpdate() {
    try {
      URL obj = URI.create(LATEST_RELEASE_URL).toURL();
      HttpURLConnection conn = (HttpURLConnection) obj.openConnection();
      conn.setInstanceFollowRedirects(true);
      HttpURLConnection.setFollowRedirects(true);
      conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
      conn.setReadTimeout(5000);
      conn.addRequestProperty("Accept-Language", "en-US,en;q=0.8");
      conn.addRequestProperty("User-Agent", "Mozilla");
      conn.addRequestProperty("Referer", "google.com");

      int responseCode = conn.getResponseCode(); //DO NOT DELETE!!!!

      String s = conn.getURL().toString();
      String version = parseReleaseVersion(responseCode, s);
      if (version == null) {
        LOG.error("Update check failed: HTTP {} for {}", responseCode, s);
        return null;
      }
      LATEST_VERSION = version;
      return LATEST_VERSION;
    }
    catch (Exception e) {
      LOG.error("Update check failed: {}", e.getMessage());
    }
    return null;
  }

  /**
   * GitHub redirects ".../releases/latest" to ".../releases/tag/[version]". Without the redirect, there is no version.
   */
  @Nullable
  static String parseReleaseVersion(int responseCode, String url) {
    String version = url.substring(url.lastIndexOf("/") + 1);
    return responseCode == HttpURLConnection.HTTP_OK && version.matches("\\d+(\\.\\d+)*.*") ? version : null;
  }

  /**
   * Compares dotted versions of any length, missing segments count as 0.
   */
  public static boolean isLargerVersionThan(String versionA, String versionB) {
    if (versionA == null || versionB == null) {
      return false;
    }
    return RuntimeUpdater.compareVersions(versionA, versionB) > 0;
  }

  public static String loadTemplate(String templateName) throws IOException {
    String resourcePath = "/de/mephisto/vpin/commons/utils/" + templateName;
    try (InputStream is = Updater.class.getResourceAsStream(resourcePath)) {
      if (is == null) {
        throw new IOException("Update template not found on classpath: " + resourcePath);
      }
      return new String(is.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  public static File getWriteableBaseFolder() {
    if (!OSUtil.isMac()) {
//      LOG.info("Setting Base Path for Download to ./");
      return new File("./");
    }
    else {
      LOG.info("Setting Base Path for Mac Download to -{}", System.getProperty("MAC_WRITE_PATH"));
      return new File(System.getProperty("MAC_WRITE_PATH"));
    }
  }
}
