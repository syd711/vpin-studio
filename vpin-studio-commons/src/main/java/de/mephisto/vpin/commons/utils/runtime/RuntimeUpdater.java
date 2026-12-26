package de.mephisto.vpin.commons.utils.runtime;

import de.mephisto.vpin.commons.utils.Updater;
import de.mephisto.vpin.restclient.system.RuntimeInfo;
import de.mephisto.vpin.restclient.system.RuntimeUpdateStatus;
import de.mephisto.vpin.restclient.system.RuntimeUpdateStatus.State;
import de.mephisto.vpin.restclient.util.OSUtil;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Updates the bundled Java runtime, see runtime.json in the repository root.
 * <p>
 * Everything that can fail happens in-process while the old runtime is still in place: the runtime archive is
 * downloaded, verified against the manifest's sha256, extracted and validated into a "*.new" folder. The update
 * scripts (update-server.bat, update-client-*.sh, ...) swap the folders after the process has exited:
 * runtime -> runtime.old, runtime.new -> runtime. The first healthy start deletes runtime.old ({@link #cleanup()}).
 * <p>
 * Only runtimes bundled with Studio are touched (win32/java, jre/, the macOS app bundle); a system JDK is only reported.
 */
public class RuntimeUpdater {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public final static String MANIFEST_NAME = "runtime.json";
  private final static String MANIFEST_RESOURCE = "/de/mephisto/vpin/commons/utils/" + MANIFEST_NAME;

  private final static String SUFFIX_NEW = ".new";
  private final static String SUFFIX_OLD = ".old";
  private final static String SUFFIX_STAGING = ".staging";
  private final static String REQUIRED_MARKER = ".required";

  private final static Pattern DISTRO_VERSION_PATTERN = Pattern.compile("(\\d+)\\.(\\d+)[.+](\\d+)");

  private final static ObjectMapper MAPPER = JsonMapper.builder()
      .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .build();

  private static volatile RuntimeUpdateStatus status = new RuntimeUpdateStatus();
  private static volatile String stagingArchive;
  private static volatile long stagingArchiveSize;

  //------------------------------------------- manifest -------------------------------------------------------------

  /**
   * The manifest this build was made with.
   */
  @Nullable
  public static RuntimeManifest loadBundledManifest() {
    try (InputStream in = RuntimeUpdater.class.getResourceAsStream(MANIFEST_RESOURCE)) {
      if (in == null) {
        LOG.error("Bundled runtime manifest {} not found", MANIFEST_RESOURCE);
        return null;
      }
      return MAPPER.readValue(in, RuntimeManifest.class);
    }
    catch (Exception e) {
      LOG.error("Failed to read bundled runtime manifest: {}", e.getMessage(), e);
      return null;
    }
  }

  /**
   * The manifest attached to the given release, falls back to the bundled one.
   */
  @Nullable
  public static RuntimeManifest loadManifest(@Nullable String releaseVersion) {
    if (!StringUtils.isBlank(releaseVersion)) {
      String url = String.format(Updater.BASE_URL, releaseVersion) + MANIFEST_NAME;
      try {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        connection.setInstanceFollowRedirects(true);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        if (connection.getResponseCode() == 200) {
          try (InputStream in = connection.getInputStream()) {
            return MAPPER.readValue(in, RuntimeManifest.class);
          }
        }
        LOG.info("No runtime manifest found for release {} (HTTP {}), using the bundled one.", releaseVersion, connection.getResponseCode());
      }
      catch (Exception e) {
        LOG.warn("Failed to load runtime manifest {}: {}, using the bundled one.", url, e.getMessage());
      }
    }
    return loadBundledManifest();
  }

  private static volatile RuntimeManifest latestManifest;
  private static volatile long latestManifestLoaded;
  private final static long LATEST_MANIFEST_TTL = TimeUnit.HOURS.toMillis(1);

  /**
   * The manifest of the latest GitHub release (cached for an hour). A runtime-only update for the installed app is
   * configured by replacing the runtime.json asset of the latest release.
   */
  @Nullable
  public static synchronized RuntimeManifest loadLatestManifest(boolean forceReload) {
    if (!forceReload && latestManifest != null && System.currentTimeMillis() - latestManifestLoaded < LATEST_MANIFEST_TTL) {
      return latestManifest;
    }
    String latestVersion = Updater.checkForUpdate();
    RuntimeManifest manifest = loadManifest(latestVersion);
    if (manifest != null) {
      latestManifest = manifest;
      latestManifestLoaded = System.currentTimeMillis();
    }
    return manifest;
  }

  //------------------------------------------- detection ------------------------------------------------------------

  @Nullable
  public static String getPlatformKey() {
    String arch = System.getProperty("os.arch", "").toLowerCase();
    boolean arm = arch.contains("aarch64") || arch.contains("arm64");
    boolean x64 = arch.contains("amd64") || arch.contains("x86_64");
    if (OSUtil.isWindows() && x64) {
      return RuntimeManifest.WINDOWS_X64;
    }
    if (OSUtil.isMac()) {
      return arm ? RuntimeManifest.MACOS_AARCH64 : (x64 ? RuntimeManifest.MACOS_X64 : null);
    }
    if (OSUtil.isLinux() && x64) {
      return RuntimeManifest.LINUX_X64;
    }
    return null;
  }

  /**
   * The folder the update scripts swap: win32/java, jre (Linux) or VPin-Studio.app/Contents/runtime (macOS).
   */
  @Nullable
  public static File getRuntimeFolder() {
    if (OSUtil.isMac()) {
      // jpackage layout: <app>/Contents/runtime/Contents/Home
      File home = getJavaHome();
      if (home.getName().equals("Home") && home.getParentFile() != null && home.getParentFile().getParentFile() != null) {
        File runtime = home.getParentFile().getParentFile();
        if (runtime.getName().equals("runtime")) {
          return runtime;
        }
      }
      return null;
    }

    File base = getBaseFolder();
    if (OSUtil.isWindows()) {
      return new File(base, "win32/java");
    }
    return new File(base, "jre");
  }

  /**
   * The staged and validated runtime that is swapped in by the update scripts.
   */
  @Nullable
  public static File getStagedFolder() {
    return getSiblingFolder(SUFFIX_NEW);
  }

  @Nullable
  private static File getOldFolder() {
    return getSiblingFolder(SUFFIX_OLD);
  }

  @Nullable
  private static File getStagingFolder() {
    return getSiblingFolder(SUFFIX_STAGING);
  }

  @Nullable
  private static File getSiblingFolder(String suffix) {
    if (OSUtil.isMac()) {
      // never write into the (signed) app bundle, the update script moves the folders
      String writePath = System.getProperty("MAC_WRITE_PATH");
      return writePath != null ? new File(writePath, "runtime" + suffix) : null;
    }
    File runtime = getRuntimeFolder();
    return runtime != null ? new File(runtime.getParentFile(), runtime.getName() + suffix) : null;
  }

  public static RuntimeInfo getRuntimeInfo(@Nullable RuntimeManifest manifest) {
    RuntimeInfo info = new RuntimeInfo();
    File javaHome = getJavaHome();
    info.setJavaHome(javaHome.getAbsolutePath());
    info.setJavaVersion(System.getProperty("java.version"));
    info.setVendor(System.getProperty("java.vendor"));
    info.setPlatform(getPlatformKey());

    String distroVersion = readDistroVersion(javaHome);
    if (distroVersion == null) {
      distroVersion = parseDistroVersion(System.getProperty("java.vendor.version"));
    }
    info.setDistroVersion(distroVersion);

    String reason = getUnmanagedReason(javaHome);
    info.setManaged(reason == null);
    info.setUnmanagedReason(reason);

    File staged = getStagedFolder();
    String stagedVersion = staged != null && staged.isDirectory() ? readDistroVersion(getHome(staged)) : null;

    if (manifest != null) {
      info.setLatestDistroVersion(manifest.getDistroVersion());
      info.setLatestJavaVersion(manifest.getJavaVersion());
      info.setMinimumDistroVersion(manifest.getMinimumDistroVersion());

      boolean platformListed = manifest.getPlatform(info.getPlatform()) != null;
      boolean newer = distroVersion != null && compareVersions(manifest.getDistroVersion(), distroVersion) > 0;
      boolean belowMinimum = distroVersion != null && compareVersions(manifest.getMinimumDistroVersion(), distroVersion) > 0;
      // a new Java major only comes together with the app update whose jars need it (minimumDistroVersion)
      boolean sameMajor = distroVersion != null && getMajor(manifest.getDistroVersion()).equals(getMajor(distroVersion));
      info.setUpdateAvailable(info.isManaged() && platformListed && newer && sameMajor);
      info.setUpdateRequired(info.isManaged() && platformListed && belowMinimum);
      info.setPendingSwap(stagedVersion != null && compareVersions(stagedVersion, manifest.getDistroVersion()) >= 0);
    }
    else {
      info.setPendingSwap(stagedVersion != null);
    }
    return info;
  }

  /**
   * @return null if the runtime is managed by Studio, the reason otherwise.
   */
  @Nullable
  private static String getUnmanagedReason(File javaHome) {
    if (getPlatformKey() == null) {
      return RuntimeInfo.REASON_UNSUPPORTED_PLATFORM;
    }

    File runtime = getRuntimeFolder();
    if (runtime == null) {
      return RuntimeInfo.REASON_NOT_BUNDLED;
    }

    if (OSUtil.isMac()) {
      String path = runtime.getAbsolutePath();
      if (path.contains("/AppTranslocation/") || path.startsWith("/Volumes/") || System.getProperty("MAC_WRITE_PATH") == null) {
        return RuntimeInfo.REASON_READONLY;
      }
    }
    else if (!isSameFile(javaHome, runtime) && !isLegacyLinuxRuntime(javaHome)) {
      return RuntimeInfo.REASON_NOT_BUNDLED;
    }

    // win32\java of a full installation is shared by server, client and VPin-Studio-App.exe: only the server updates it
    if (OSUtil.isWindows() && isClientProcess() && new File(getBaseFolder(), "VPin-Studio-Server.exe").exists()) {
      return RuntimeInfo.REASON_SHARED;
    }

    File current = runtime.exists() ? runtime : javaHome;
    File parent = current.getParentFile();
    if (!Files.isWritable(current.toPath()) || parent == null || !Files.isWritable(parent.toPath())) {
      return RuntimeInfo.REASON_READONLY;
    }
    return null;
  }

  /**
   * Linux installations before the jre/ folder: the runtime is in zulu*-linux_x64/ next to the jar.
   * update-*-linux.sh moves it to jre/ on the first swap.
   */
  private static boolean isLegacyLinuxRuntime(File javaHome) {
    if (!OSUtil.isLinux()) {
      return false;
    }
    File parent = javaHome.getAbsoluteFile().getParentFile();
    return javaHome.getName().startsWith("zulu") && parent != null && isSameFile(parent, getBaseFolder());
  }

  private static boolean isClientProcess() {
    return "client".equals(System.getProperty("vpin.studio.process"));
  }

  /**
   * Marks the current JVM as the Studio client, see {@link RuntimeInfo#REASON_SHARED}.
   */
  public static void markAsClient() {
    System.setProperty("vpin.studio.process", "client");
  }

  //------------------------------------------- staging --------------------------------------------------------------

  public static RuntimeUpdateStatus getStatus() {
    RuntimeUpdateStatus current = status;
    if (current.getState() == State.DOWNLOADING && stagingArchive != null) {
      int download = Updater.getDownloadProgress(stagingArchive, Math.max(1, stagingArchiveSize));
      current.setProgress(Math.min(90, Math.max(0, download) * 90 / 100));
    }
    return current;
  }

  public static boolean isStaging() {
    State state = status.getState();
    return state != State.IDLE && state != State.STAGED && state != State.FAILED;
  }

  /**
   * Starts {@link #stage(RuntimeManifest)} in a background thread.
   */
  public static boolean stageAsync(@Nullable RuntimeManifest manifest) {
    if (isStaging()) {
      LOG.info("Runtime staging already running.");
      return false;
    }
    status = new RuntimeUpdateStatus(State.DOWNLOADING, 0, manifest != null ? manifest.getDistroVersion() : null, null);
    Thread thread = new Thread(() -> stage(manifest), "Runtime Updater");
    thread.setDaemon(true);
    thread.start();
    return true;
  }

  /**
   * Downloads, verifies, extracts and validates the manifest's runtime into the "*.new" folder.
   * Nothing outside the staging folders is touched, a failure deletes them.
   */
  public static synchronized boolean stage(@Nullable RuntimeManifest manifest) {
    if (manifest == null) {
      return fail(null, "No runtime manifest available.");
    }

    String version = manifest.getDistroVersion();
    RuntimeInfo info = getRuntimeInfo(manifest);
    if (!info.isManaged()) {
      return fail(version, "The runtime " + info.getJavaHome() + " is not managed by VPin Studio (" + info.getUnmanagedReason() + ").");
    }
    if (info.isPendingSwap()) {
      LOG.info("Runtime {} is already staged.", version);
      if (info.isUpdateRequired()) {
        // it may have been staged as optional update of an older release
        try {
          writeRequiredMarker(getStagedFolder(), version);
        }
        catch (IOException e) {
          return fail(version, "Failed to mark the staged runtime as required: " + e.getMessage());
        }
      }
      status = new RuntimeUpdateStatus(State.STAGED, 100, version, null);
      return true;
    }

    RuntimeManifest.Platform platform = manifest.getPlatform(info.getPlatform());
    if (platform == null || StringUtils.isBlank(platform.getUrl()) || StringUtils.isBlank(platform.getSha256())) {
      return fail(version, "The runtime manifest has no entry for platform " + info.getPlatform() + ".");
    }

    File staged = getStagedFolder();
    File staging = getStagingFolder();
    if (staged == null || staging == null) {
      return fail(version, "No runtime staging folder available.");
    }

    File archive = new File(Updater.getWriteableBaseFolder(), platform.getArchiveName());
    File extractTmp = new File(staging.getParentFile(), staging.getName() + ".tmp");
    try {
      LOG.info("Staging runtime {} from {}", version, platform.getUrl());

      // download
      stagingArchive = archive.getName();
      stagingArchiveSize = platform.getSize();
      status = new RuntimeUpdateStatus(State.DOWNLOADING, 0, version, null);
      if (!archive.exists() || !platform.getSha256().equalsIgnoreCase(sha256(archive))) {
        if (!Updater.downloadAndOverwrite(platform.getUrl(), archive, true)) {
          return fail(version, "Download of " + platform.getUrl() + " failed.");
        }
      }

      // verify
      status = new RuntimeUpdateStatus(State.VERIFYING, 91, version, null);
      if (platform.getSize() > 0 && archive.length() != platform.getSize()) {
        return fail(version, "Runtime archive has " + archive.length() + " bytes, expected " + platform.getSize() + ".");
      }
      String checksum = sha256(archive);
      if (!platform.getSha256().equalsIgnoreCase(checksum)) {
        return fail(version, "Runtime archive checksum mismatch: " + checksum + ", expected " + platform.getSha256() + ".");
      }

      // extract
      status = new RuntimeUpdateStatus(State.EXTRACTING, 94, version, null);
      deleteQuietly(staging);
      deleteQuietly(extractTmp);
      extract(archive, extractTmp, staging);

      // validate
      status = new RuntimeUpdateStatus(State.VALIDATING, 98, version, null);
      String error = validate(staging, version);
      if (error != null) {
        return fail(version, error);
      }

      if (info.isUpdateRequired()) {
        writeRequiredMarker(staging, version);
      }

      deleteQuietly(staged);
      if (!staging.renameTo(staged)) {
        return fail(version, "Failed to rename " + staging.getAbsolutePath() + " to " + staged.getName() + ".");
      }

      archive.delete();
      LOG.info("Runtime {} staged in {}, it is installed with the next restart by the update script.", version, staged.getAbsolutePath());
      status = new RuntimeUpdateStatus(State.STAGED, 100, version, null);
      return true;
    }
    catch (Exception e) {
      LOG.error("Runtime staging failed: {}", e.getMessage(), e);
      return fail(version, e.getMessage());
    }
    finally {
      stagingArchive = null;
      deleteQuietly(extractTmp);
      if (status.getState() != State.STAGED) {
        deleteQuietly(staging);
      }
    }
  }

  /**
   * Tells update-server.bat not to install the new jars if the swap fails.
   */
  static void writeRequiredMarker(File folder, String version) throws IOException {
    Files.writeString(new File(folder, REQUIRED_MARKER).toPath(), version);
  }

  private static boolean fail(@Nullable String version, String error) {
    LOG.error("Runtime update failed: {}", error);
    status = new RuntimeUpdateStatus(State.FAILED, 100, version, error);
    File staging = getStagingFolder();
    if (staging != null) {
      deleteQuietly(staging);
    }
    return false;
  }

  /**
   * Extracts the archive so that the target has the layout of {@link #getRuntimeFolder()}:
   * the java home for Windows/Linux, the "Contents" folder of zulu-*.jre for macOS.
   */
  private static void extract(File archive, File tmp, File target) throws IOException, InterruptedException {
    if (archive.getName().endsWith(".zip")) {
      unzipStripped(archive, target);
      return;
    }

    if (!tmp.mkdirs()) {
      throw new IOException("Failed to create " + tmp.getAbsolutePath());
    }
    Process process = new ProcessBuilder("tar", "-xzf", archive.getAbsolutePath(), "-C", tmp.getAbsolutePath())
        .redirectErrorStream(true)
        .start();
    String output = new String(process.getInputStream().readAllBytes());
    if (!process.waitFor(5, TimeUnit.MINUTES) || process.exitValue() != 0) {
      throw new IOException("Extraction of " + archive.getName() + " failed: " + output);
    }

    File[] tops = tmp.listFiles(File::isDirectory);
    if (tops == null || tops.length != 1) {
      throw new IOException("Unexpected archive layout in " + archive.getName());
    }
    File top = tops[0];

    File source = top;
    if (OSUtil.isMac()) {
      File[] bundles = top.listFiles(f -> f.isDirectory() && f.getName().endsWith(".jre"));
      if (bundles == null || bundles.length != 1 || !new File(bundles[0], "Contents/Home").isDirectory()) {
        throw new IOException("No *.jre/Contents/Home found in " + archive.getName());
      }
      if (!target.mkdirs()) {
        throw new IOException("Failed to create " + target.getAbsolutePath());
      }
      source = new File(bundles[0], "Contents");
      target = new File(target, "Contents");
    }

    if (!source.renameTo(target)) {
      throw new IOException("Failed to move " + source.getAbsolutePath() + " to " + target.getAbsolutePath());
    }
  }

  private static void unzipStripped(File archive, File target) throws IOException {
    String canonicalTarget = target.getCanonicalPath() + File.separator;
    try (ZipFile zip = new ZipFile(archive)) {
      Enumeration<? extends ZipEntry> entries = zip.entries();
      while (entries.hasMoreElements()) {
        ZipEntry entry = entries.nextElement();
        String name = entry.getName().replace('\\', '/');
        int slash = name.indexOf('/');
        if (slash < 0 || slash == name.length() - 1) {
          continue; // the top folder itself
        }
        File out = new File(target, name.substring(slash + 1));
        if (!out.getCanonicalPath().startsWith(canonicalTarget)) {
          throw new IOException("Illegal zip entry " + entry.getName());
        }
        if (entry.isDirectory()) {
          out.mkdirs();
          continue;
        }
        out.getParentFile().mkdirs();
        try (InputStream in = zip.getInputStream(entry); OutputStream os = new FileOutputStream(out)) {
          in.transferTo(os);
        }
      }
    }
  }

  /**
   * Runs "java -version" of the staged runtime and compares its distro version with the manifest.
   *
   * @return null if valid, the error otherwise
   */
  @Nullable
  private static String validate(File runtimeFolder, String expectedVersion) throws IOException, InterruptedException {
    File home = getHome(runtimeFolder);
    File java = new File(home, OSUtil.isWindows() ? "bin/java.exe" : "bin/java");
    if (!java.exists()) {
      return "No java executable found in the staged runtime " + home.getAbsolutePath() + ".";
    }
    if (!OSUtil.isWindows()) {
      java.setExecutable(true, false);
    }

    Process process = new ProcessBuilder(java.getAbsolutePath(), "-version").redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes()).trim();
    if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) {
      return "The staged runtime does not start: " + output;
    }
    LOG.info("Staged runtime: {}", output);

    String version = readDistroVersion(home);
    if (version == null || compareVersions(version, expectedVersion) != 0) {
      return "The staged runtime has version " + version + ", expected " + expectedVersion + ".";
    }
    return null;
  }

  //------------------------------------------- cleanup --------------------------------------------------------------

  /**
   * Called on every healthy start: deletes the previous runtime after a swap, leftovers of failed stagings and a
   * staged runtime that is not newer than the running one.
   */
  public static void cleanup() {
    try {
      RuntimeInfo info = getRuntimeInfo(null);
      LOG.info("{}", info);
      if (!info.isManaged()) {
        return;
      }

      File old = getOldFolder();
      if (old != null && old.exists()) {
        LOG.info("Deleting previous runtime {}", old.getAbsolutePath());
        deleteQuietly(old);
      }
      File staging = getStagingFolder();
      if (staging != null) {
        deleteQuietly(staging);
        deleteQuietly(new File(staging.getParentFile(), staging.getName() + ".tmp"));
      }

      File staged = getStagedFolder();
      if (staged != null && staged.isDirectory()) {
        String stagedVersion = readDistroVersion(getHome(staged));
        if (stagedVersion == null || info.getDistroVersion() == null || compareVersions(stagedVersion, info.getDistroVersion()) <= 0) {
          LOG.info("Deleting obsolete staged runtime {} ({})", staged.getAbsolutePath(), stagedVersion);
          deleteQuietly(staged);
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Runtime cleanup failed: {}", e.getMessage());
    }
  }

  //------------------------------------------- helpers --------------------------------------------------------------

  private static File getBaseFolder() {
    return new File("./").getAbsoluteFile();
  }

  private static File getJavaHome() {
    return new File(System.getProperty("java.home")).getAbsoluteFile();
  }

  /**
   * The java home inside a runtime folder layout.
   */
  private static File getHome(File runtimeFolder) {
    return OSUtil.isMac() ? new File(runtimeFolder, "Contents/Home") : runtimeFolder;
  }

  /**
   * Reads the distro version from IMPLEMENTOR_VERSION of the release file, e.g. "Zulu25.34+17-CA" -> 25.34.17.
   */
  @Nullable
  public static String readDistroVersion(File javaHome) {
    File release = new File(javaHome, "release");
    if (!release.exists()) {
      return null;
    }
    try (Reader reader = new InputStreamReader(new FileInputStream(release))) {
      Properties properties = new Properties();
      properties.load(reader);
      String value = properties.getProperty("IMPLEMENTOR_VERSION");
      return value != null ? parseDistroVersion(value.replace("\"", "")) : null;
    }
    catch (IOException e) {
      LOG.warn("Failed to read {}: {}", release.getAbsolutePath(), e.getMessage());
      return null;
    }
  }

  @Nullable
  public static String parseDistroVersion(@Nullable String implementorVersion) {
    if (implementorVersion == null) {
      return null;
    }
    Matcher matcher = DISTRO_VERSION_PATTERN.matcher(implementorVersion);
    if (matcher.find()) {
      return matcher.group(1) + "." + matcher.group(2) + "." + matcher.group(3);
    }
    return null;
  }

  /**
   * Compares dotted numeric versions of any length, missing segments count as 0.
   */
  public static int compareVersions(@Nullable String a, @Nullable String b) {
    if (a == null || b == null) {
      return a == null ? (b == null ? 0 : -1) : 1;
    }
    String[] as = a.split("\\.");
    String[] bs = b.split("\\.");
    for (int i = 0; i < Math.max(as.length, bs.length); i++) {
      int av = i < as.length ? parseSegment(as[i]) : 0;
      int bv = i < bs.length ? parseSegment(bs[i]) : 0;
      if (av != bv) {
        return Integer.compare(av, bv);
      }
    }
    return 0;
  }

  private static String getMajor(@Nullable String version) {
    if (version == null) {
      return "";
    }
    int dot = version.indexOf('.');
    return dot > 0 ? version.substring(0, dot) : version;
  }

  private static int parseSegment(String segment) {
    String digits = segment.replaceAll("\\D.*", "");
    return digits.isEmpty() ? 0 : Integer.parseInt(digits);
  }

  private static String sha256(File file) throws Exception {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
      byte[] buffer = new byte[65536];
      int read;
      while ((read = in.read(buffer)) != -1) {
        digest.update(buffer, 0, read);
      }
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  private static boolean isSameFile(File a, File b) {
    try {
      return a.exists() && b.exists() && a.getCanonicalFile().equals(b.getCanonicalFile());
    }
    catch (IOException e) {
      return false;
    }
  }

  private static void deleteQuietly(File folder) {
    if (folder.exists()) {
      FileUtils.deleteQuietly(folder);
    }
  }
}
