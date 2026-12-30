package de.mephisto.vpin.server.altcolor;

import de.mephisto.vpin.commons.utils.JavaToolProcess;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Converts the Serum v2 colorization of a .cRZ file to a .cROMc file, the only one the Serum plugin of VPX 10.9 loads.
 * <p>
 * libserum 3 does not read .cRZ files anymore. The last 2.x version writes the .cROMc file itself when it loads one, and
 * libserum 3 still plays these files. The library is downloaded from its release on the first use and runs in a separate
 * process, a crash must not end the server.
 */
@Service
public class SerumConverterService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /** Do not update to 3.x, it does not read .cRZ files. The checksums below belong to this version. */
  private static final String VERSION = "2.8.2";
  private static final String DOWNLOAD_URL = "https://github.com/PPUC/libserum/releases/download/v" + VERSION + "/";
  private static final String FOLDER_NAME = "libserum";
  private static final long TIMEOUT_SECONDS = 180;
  private static final int MAX_LIBRARY_SIZE = 50 * 1024 * 1024;
  /** the names libserum sees, it does not support Unicode paths on Windows */
  private static final String STAGING_NAME = "serum";

  record Platform(@NonNull String archive, @NonNull String sha256, @NonNull String library) {
  }

  private static final Platform WINDOWS_X64 = new Platform("libserum-" + VERSION + "-win-x64.zip",
      "1ca69d551b142f6ca8ed3c054edd18a12f4b12fadbe5c689e27d10aa08b33caa", "serum64.dll");
  private static final Platform LINUX_X64 = new Platform("libserum-" + VERSION + "-linux-x64.tar.gz",
      "bf4ce34f93fa7c5b71de26f264ff01248d919ea8b10c75ac93fdd7e1836cc9d8", "libserum.so." + VERSION);
  private static final Platform LINUX_ARM64 = new Platform("libserum-" + VERSION + "-linux-aarch64.tar.gz",
      "efac1b3fafb624527d4b320075cb11c8845896c8125c85f3532d6ede942a0238", "libserum.so." + VERSION);

  @Nullable
  private static Platform getPlatform() {
    String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
    boolean x64 = arch.equals("amd64") || arch.equals("x86_64");
    if (OSUtil.isWindows()) {
      return x64 ? WINDOWS_X64 : null;
    }
    if (OSUtil.isLinux()) {
      return x64 ? LINUX_X64 : arch.equals("aarch64") ? LINUX_ARM64 : null;
    }
    return null;
  }

  public boolean isSupported() {
    return getPlatform() != null;
  }

  /**
   * @param target the .cROMc file, an existing one is replaced. It is not touched if the conversion fails.
   * @throws IOException with a localized message
   */
  public synchronized void convert(@NonNull File crzFile, @NonNull File target) throws IOException {
    Platform platform = getPlatform();
    if (platform == null) {
      throw new IOException(ServerMessages.msg("altcolor.error.crz_unsupported_system"));
    }
    int serumVersion = CRZFile.readSerumVersion(crzFile);
    if (serumVersion != CROMcFile.SERUM_V2) {
      throw new IOException(ServerMessages.msg(serumVersion == CROMcFile.SERUM_V1 ? "altcolor.error.crz_v1" : "altcolor.error.crz_invalid", crzFile.getName()));
    }

    File library = getLibrary(platform);
    // a relative path if the resources folder is one, the installation folder may have characters libserum can not read
    File staging = new File(getFolder(), "staging");
    FileUtils.deleteDirectory(staging);
    try {
      File folder = new File(staging, STAGING_NAME);
      FileUtils.copyFile(crzFile, new File(folder, STAGING_NAME + ".cRZ"));
      copySettings(crzFile, folder);

      File result = new File(folder, STAGING_NAME + ".cROMc");
      if (!runTool(library, staging) || !result.isFile() || CROMcFile.readSerumVersion(result) != CROMcFile.SERUM_V2) {
        throw new IOException(ServerMessages.msg("altcolor.error.crz_failed", crzFile.getName()));
      }
      Files.createDirectories(target.getAbsoluteFile().getParentFile().toPath());
      File temp = new File(target.getAbsoluteFile().getParentFile(), target.getName() + ".tmp");
      try {
        FileUtils.copyFile(result, temp, StandardCopyOption.REPLACE_EXISTING);
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      finally {
        Files.deleteIfExists(temp.toPath());
      }
      LOG.info("Converted \"{}\" to \"{}\"", crzFile.getAbsolutePath(), target.getAbsolutePath());
    }
    finally {
      FileUtils.deleteQuietly(staging);
    }
  }

  /**
   * The scenes and the scaling of the colorization can be in separate files. libserum 3 does not read them anymore, they
   * become part of the .cROMc file.
   */
  private static void copySettings(@NonNull File crzFile, @NonNull File folder) throws IOException {
    File[] files = crzFile.getAbsoluteFile().getParentFile().listFiles(File::isFile);
    if (files == null) {
      return;
    }
    String scenes = FilenameUtils.getBaseName(crzFile.getName()) + ".pup.csv";
    for (File file : files) {
      if (file.getName().equalsIgnoreCase(scenes)) {
        FileUtils.copyFile(file, new File(folder, STAGING_NAME + ".pup.csv"));
      }
      else if (file.getName().equalsIgnoreCase("scaling.txt")) {
        FileUtils.copyFile(file, new File(folder, "scaling.txt"));
      }
    }
  }

  /**
   * @return false if the library failed, the reason is logged
   */
  private static boolean runTool(@NonNull File library, @NonNull File staging) throws IOException {
    File log = new File(staging, "output.log");
    Process process = new ProcessBuilder(JavaToolProcess.getCommand(SerumConverterTool.class,
        List.of(library.getAbsolutePath(), staging.getPath() + File.separator, STAGING_NAME)))
        .redirectErrorStream(true).redirectOutput(log).start();
    try {
      process.getOutputStream().close();
      boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
      if (!finished || process.exitValue() != 0) {
        LOG.error("libserum {}: {}", finished ? "failed with exit code " + process.exitValue() : "timed out",
            new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8).trim());
        return false;
      }
      return true;
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException(e);
    }
    finally {
      if (process.isAlive()) {
        // the staging folder can only be deleted after the process has ended
        process.destroyForcibly().onExit().completeOnTimeout(process, 5, TimeUnit.SECONDS).join();
      }
    }
  }

  @NonNull
  private File getLibrary(@NonNull Platform platform) throws IOException {
    File library = new File(getFolder(), VERSION + "/" + platform.library());
    if (library.isFile()) {
      return library;
    }

    String url = DOWNLOAD_URL + platform.archive();
    LOG.info("Downloading {}", url);
    byte[] archive;
    try {
      archive = download(url);
    }
    catch (IOException e) {
      LOG.error("Failed to download {}: {}", url, e.getMessage());
      throw new IOException(ServerMessages.msg("altcolor.error.crz_download_failed", VERSION, e.getMessage()), e);
    }
    if (!sha256(archive).equals(platform.sha256())) {
      LOG.error("The checksum of {} is wrong", url);
      throw new IOException(ServerMessages.msg("altcolor.error.crz_download_damaged", VERSION));
    }

    byte[] content = extract(platform, archive);
    Files.createDirectories(library.getParentFile().toPath());
    // an incomplete file would be used the next time
    File temp = new File(library.getParentFile(), library.getName() + ".tmp");
    Files.write(temp.toPath(), content);
    Files.move(temp.toPath(), library.toPath(), StandardCopyOption.REPLACE_EXISTING);
    return library;
  }

  private static byte @NonNull [] extract(@NonNull Platform platform, byte @NonNull [] archive) throws IOException {
    if (platform.archive().endsWith(".zip")) {
      try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(archive))) {
        for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
          if (entry.getName().equals(platform.library())) {
            return in.readNBytes(MAX_LIBRARY_SIZE);
          }
        }
      }
    }
    else {
      try (TarArchiveInputStream in = new TarArchiveInputStream(new GZIPInputStream(new ByteArrayInputStream(archive)))) {
        for (TarArchiveEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
          // the name without a version is a link
          if (entry.isFile() && entry.getName().equals(platform.library())) {
            return in.readNBytes(MAX_LIBRARY_SIZE);
          }
        }
      }
    }
    throw new IOException(platform.library() + " not found in " + platform.archive());
  }

  /** package visible for tests */
  File getFolder() {
    return new File(SystemService.RESOURCES, FOLDER_NAME);
  }

  /** package visible for tests */
  byte @NonNull [] download(@NonNull String url) throws IOException {
    HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(120)).header("User-Agent", "VPin-Studio").GET().build();
    try (HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build()) {
      HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
      try (InputStream in = response.body()) {
        if (response.statusCode() != 200) {
          throw new IOException("HTTP " + response.statusCode());
        }
        return in.readNBytes(MAX_LIBRARY_SIZE);
      }
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException(e);
    }
  }

  private static String sha256(byte @NonNull [] data) throws IOException {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
    catch (NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
  }
}
