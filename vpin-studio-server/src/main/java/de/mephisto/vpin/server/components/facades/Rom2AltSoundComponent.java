package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.connectors.github.GithubRelease;
import de.mephisto.vpin.connectors.github.GithubReleaseFactory;
import de.mephisto.vpin.restclient.altsound.Rom2AltSoundInfo;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * rom2altsound (https://github.com/Le-Syl21/rom2altsound): the command line program that creates ALT sounds from ROMs,
 * see {@link de.mephisto.vpin.server.altsound.Rom2AltSoundService}. It is extracted into the resources folder.
 */
@Service
public class Rom2AltSoundComponent implements ComponentFacade {
  private final static Logger LOG = LoggerFactory.getLogger(Rom2AltSoundComponent.class);

  private static final String FOLDER_NAME = "rom2altsound";
  private static final String EXE_NAME = "rom2altsound.exe";
  private static final long VERSION_TIMEOUT_SECONDS = 60;
  private static final Pattern VERSION_PATTERN = Pattern.compile("(?:rom2altsound\\s+)?v?(\\d+(?:\\.\\d+)+\\S*)");

  @Autowired
  private ComponentRepository componentRepository;

  private final AtomicInteger runningJobs = new AtomicInteger();

  /**
   * The version is read by running the program, so it is kept until the file changes.
   */
  private record InstalledVersion(@NonNull File exe, long length, long lastModified, @NonNull String version) {
  }

  @Nullable
  private volatile InstalledVersion installedVersion;

  @NonNull
  @Override
  public String[] getDiffList() {
    return new String[]{".exe"};
  }

  @NonNull
  @Override
  public String getReleasesUrl() {
    return Rom2AltSoundInfo.PROJECT_URL + "/releases";
  }

  @Override
  public List<GithubRelease> loadReleases() throws IOException {
    // the "gui" archives contain the original UI instead of the command line program
    return GithubReleaseFactory.loadReleases(getReleasesUrl(), List.of("windows-x86_64"), List.of("gui"));
  }

  @NonNull
  @Override
  public File getTargetFolder() {
    return new File(SystemService.RESOURCES, FOLDER_NAME);
  }

  /**
   * @return the program in the installation folder, which can be changed by the user. It does not exist if rom2altsound is not installed.
   */
  @NonNull
  public File getExecutable() {
    String folder = componentRepository.findByType(ComponentType.rom2altsound).map(Component::getTargetFolder).orElse(null);
    return new File(StringUtils.isEmpty(folder) ? getTargetFolder() : new File(folder), EXE_NAME);
  }

  @Override
  public boolean isInstalled() {
    return getExecutable().isFile();
  }

  /**
   * @return the installed version, e.g. "0.10.2", null if rom2altsound is not installed or the version can't be read
   */
  @Nullable
  public String getInstalledVersion() {
    File exe = getExecutable();
    if (!exe.isFile()) {
      return null;
    }
    InstalledVersion cached = installedVersion;
    if (cached != null && cached.exe().equals(exe) && cached.length() == exe.length() && cached.lastModified() == exe.lastModified()) {
      return cached.version();
    }
    long length = exe.length();
    long lastModified = exe.lastModified();
    String version = readVersion(exe);
    if (version != null) {
      installedVersion = new InstalledVersion(exe, length, lastModified, version);
    }
    return version;
  }

  @Nullable
  private static String readVersion(@NonNull File exe) {
    try {
      Process process = new ProcessBuilder(exe.getAbsolutePath(), "--version").redirectErrorStream(true).start();
      String output;
      try (InputStream in = process.getInputStream()) {
        output = IOUtils.toString(in, StandardCharsets.UTF_8);
      }
      if (!process.waitFor(VERSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        process.destroyForcibly();
        return null;
      }
      return parseVersion(output);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
    catch (IOException e) {
      LOG.error("Failed to read the rom2altsound version: {}", e.getMessage(), e);
      return null;
    }
  }

  /**
   * @return "0.10.2" for "rom2altsound 0.10.2", null for anything else, e.g. an error message
   */
  @Nullable
  static String parseVersion(@NonNull String output) {
    Matcher matcher = VERSION_PATTERN.matcher(output.trim());
    return matcher.matches() ? matcher.group(1) : null;
  }

  @Nullable
  @Override
  public String getInstalledReleaseTag() {
    String version = getInstalledVersion();
    return version != null ? "v" + version : null;
  }

  @Nullable
  @Override
  public OffsetDateTime getModificationDate() {
    File exe = getExecutable();
    return exe.isFile() ? OffsetDateTime.ofInstant(Instant.ofEpochMilli(exe.lastModified()), ZoneId.systemDefault()) : null;
  }

  @NonNull
  @Override
  public List<String> getExcludedFilenames() {
    return Collections.emptyList();
  }

  @Override
  public List<String> getRootFolderInArchiveIndicators() {
    return List.of(EXE_NAME);
  }

  @Nullable
  @Override
  public String getInstallBlocker(@NonNull File targetFolder) {
    return runningJobs.get() > 0 ? ServerMessages.msg("rom2altsound.error.running") : null;
  }

  public void jobStarted() {
    runningJobs.incrementAndGet();
  }

  public void jobFinished() {
    runningJobs.decrementAndGet();
  }
}
