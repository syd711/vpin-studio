package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.restclient.vpmu.VpmuRomOptions;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Runs the command line of VPMU into a staging folder and moves the created ROM into the ROM folder of the table.
 */
public class VpmuRomJob implements Job {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuRomJob.class);

  private static final String STAGING_PREFIX = "vpmu-rom-";
  private static final String NOT_BUILT = "Not built:";
  private static final int ERROR_LINES = 3;
  /** the reasons of VPMU if a key or passphrase is missing, has the wrong format or does not fit */
  private static final Pattern KEY_ERROR = Pattern.compile("no (passphrase|key) was given|(passphrase|key)\\b.* does not open|looks like (the|a) game's key"
      + "|is (encrypted|locked) with a (passphrase|key)|the key is \\d+ ", Pattern.CASE_INSENSITIVE);
  private static final Pattern WRONG_KEY = Pattern.compile("(passphrase|key)\\b.* does not open", Pattern.CASE_INSENSITIVE);
  private static final String FUN_SUFFIX = ".fun";

  private final VpmuService service;
  private final int gameId;
  private final String rom;
  private final File romFolder;
  private final List<File> files;
  private final VpmuRomOptions options;
  @Nullable
  private final File pluginFolder;
  // resolved on the request thread, the job runs on a worker thread without request context
  private final Locale locale;

  /** set by the execution or by the cancellation of a waiting job, which is never executed */
  private final AtomicBoolean started = new AtomicBoolean();
  @Nullable
  private volatile Process process;

  /**
   * @param pluginFolder the VPMU plugin of the emulator of the table, null if it is not installed
   */
  public VpmuRomJob(@NonNull VpmuService service, int gameId, @NonNull String rom, @NonNull File romFolder, @NonNull List<File> files,
                    @NonNull VpmuRomOptions options, @Nullable File pluginFolder, @NonNull Locale locale) {
    this.service = service;
    this.gameId = gameId;
    this.rom = rom;
    this.romFolder = romFolder;
    this.files = files;
    this.options = options;
    this.pluginFolder = pluginFolder;
    this.locale = locale;
  }

  @Override
  public void execute(JobDescriptor result) {
    if (!started.compareAndSet(false, true)) {
      return;
    }
    File staging = null;
    boolean keepUploads = false;
    long start = System.currentTimeMillis();
    service.jobStarted();
    try {
      result.setStatus(ServerMessages.get("vpmu.status.creating", locale, rom));
      // ROMs can have several GB, so the folder is on the drive of the ROM folder and the ROM is only moved
      staging = Files.createTempDirectory(findExistingFolder(romFolder).toPath(), STAGING_PREFIX).toFile();

      List<File> software = extractSoftware(result, staging);
      String error = result.isCancelled() ? null : build(result, staging, software);
      if (result.isCancelled()) {
        LOG.info("VPMU job for \"{}\" cancelled.", rom);
        return;
      }
      if (error != null) {
        if (isKeyError(error)) {
          keepUploads = options.isKeepUploadsOnKeyError();
          // before the error: clients read the job as soon as it is finished
          result.setUserData(VpmuRomOptions.KEY_ERROR);
        }
        result.setError(ServerMessages.get("vpmu.error.failed", locale, error));
        return;
      }

      result.setStatus(ServerMessages.get("vpmu.status.installing", locale, romFolder.getAbsolutePath()));
      boolean newFolder = !romFolder.exists();
      List<String> roms = install(staging);
      if (roms.isEmpty()) {
        result.setError(ServerMessages.get("vpmu.error.no_rom", locale));
        return;
      }
      LOG.info("VPMU created {} in {}, took {}s", roms, romFolder.getAbsolutePath(), (System.currentTimeMillis() - start) / 1000);
      service.installed(gameId, roms, newFolder);
      if (roms.stream().noneMatch(r -> VpmuRomSets.getRomFileNames(rom).stream().anyMatch(r::equalsIgnoreCase))) {
        // the software of another version, the ROM is kept: the script of the table can be changed
        result.setError(ServerMessages.get("vpmu.error.other_rom", locale, String.join(", ", roms), rom));
        return;
      }
      result.setProgress(1);
    }
    catch (Exception e) {
      LOG.error("VPMU job for \"{}\" failed: {}", rom, e.getMessage(), e);
      result.setError(ServerMessages.get("vpmu.error.failed", locale, e.getMessage()));
    }
    finally {
      service.jobFinished();
      if (!keepUploads) {
        service.deleteUploads(options);
      }
      if (staging != null && !FileUtils.deleteQuietly(staging) && staging.exists()) {
        LOG.warn("Failed to delete the VPMU staging folder {}", staging.getAbsolutePath());
      }
    }
  }

  /**
   * Barrels of Fun offers its updates as zip file with a single .fun file, VPMU only reads the latter.
   *
   * @return the files for VPMU, the extracted ones are in a subfolder of the staging folder
   */
  @NonNull
  private List<File> extractSoftware(@NonNull JobDescriptor result, @NonNull File staging) throws IOException {
    List<File> software = new ArrayList<>();
    for (File file : files) {
      File extracted = null;
      if (file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
        try (ZipFile zip = new ZipFile(file)) {
          List<? extends ZipEntry> entries = zip.stream().filter(e -> !e.isDirectory() && e.getName().toLowerCase(Locale.ROOT).endsWith(FUN_SUFFIX)).toList();
          if (entries.size() == 1) {
            extracted = extract(result, zip, entries.getFirst(), new File(staging, "software" + software.size()));
          }
        }
        catch (ZipException e) {
          LOG.info("{} is no zip file the Studio can read, VPMU gets it as it is: {}", file.getAbsolutePath(), e.getMessage());
        }
      }
      software.add(extracted != null ? extracted : file);
    }
    return software;
  }

  @NonNull
  private File extract(@NonNull JobDescriptor result, @NonNull ZipFile zip, @NonNull ZipEntry entry, @NonNull File folder) throws IOException {
    // without the path of the archive
    File target = new File(folder, FilenameUtils.getName(entry.getName()));
    result.setStatus(ServerMessages.get("vpmu.status.extracting", locale, target.getName()));
    Files.createDirectories(folder.toPath());
    if (entry.getSize() > folder.getUsableSpace()) {
      throw new IOException(ServerMessages.get("vpmu.error.upload_space", locale, target.getName()));
    }
    byte[] buffer = new byte[1024 * 1024];
    try (InputStream in = zip.getInputStream(entry); OutputStream out = Files.newOutputStream(target.toPath())) {
      int count;
      while (!result.isCancelled() && (count = in.read(buffer)) >= 0) {
        out.write(buffer, 0, count);
      }
    }
    LOG.info("Extracted {} of {}", entry.getName(), zip.getName());
    return target;
  }

  /**
   * @return the reason why no ROM was created, null if there is one
   */
  @Nullable
  private String build(@NonNull JobDescriptor result, @NonNull File staging, @NonNull List<File> software) throws Exception {
    List<String> command = createCommand(staging, software);
    LOG.info("Executing {}", String.join(" ", command));
    // errors are written to stderr, everything else to stdout
    Process p = new ProcessBuilder(command).directory(staging).redirectErrorStream(true).start();
    this.process = p;
    // the job may have been cancelled while the process was starting
    if (result.isCancelled()) {
      destroy(p);
    }

    // always closed, so that VPMU never waits for an input
    try (OutputStream out = p.getOutputStream()) {
      if (hasKey()) {
        out.write((options.getKey().strip() + "\n").getBytes(StandardCharsets.UTF_8));
      }
    }
    catch (IOException e) {
      LOG.debug("VPMU did not read the key: {}", e.getMessage());
    }

    List<String> lines = new ArrayList<>();
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (line.isBlank()) {
          continue;
        }
        LOG.info("[VPMU] {}", line);
        lines.add(line.strip());
        if (!result.isCancelled()) {
          result.setStatus(line.strip());
        }
      }
    }
    int exitCode = p.waitFor();
    this.process = null;
    return exitCode == 0 ? null : getError(lines, exitCode);
  }

  /**
   * The "Not built" line, and the lines before it if it does not explain the reason.
   */
  @NonNull
  static String getError(@NonNull List<String> lines, int exitCode) {
    // VPMU tries the next line as passphrase if the first one is wrong, and only reports that one as reason
    for (String line : lines) {
      if (!line.startsWith(NOT_BUILT) && WRONG_KEY.matcher(line).find()) {
        return line;
      }
    }
    for (int i = 0; i < lines.size(); i++) {
      if (lines.get(i).startsWith(NOT_BUILT)) {
        String reason = String.join(" ", lines.subList(i, lines.size())).substring(NOT_BUILT.length()).strip();
        if (!reason.isEmpty()) {
          return reason;
        }
      }
    }
    return lines.isEmpty() ? "exit code " + exitCode : String.join(" ", lines.subList(Math.max(0, lines.size() - ERROR_LINES), lines.size()));
  }

  static boolean isKeyError(@NonNull String error) {
    return KEY_ERROR.matcher(error).find();
  }

  private boolean hasKey() {
    return !StringUtils.isBlank(options.getKey());
  }

  @NonNull
  List<String> createCommand(@NonNull File staging, @NonNull List<File> software) {
    List<String> command = new ArrayList<>();
    command.add(service.getExecutable().getAbsolutePath());
    for (File file : software) {
      command.add("--build");
      command.add(file.getAbsolutePath());
    }
    command.add("--out");
    command.add(staging.getAbsolutePath());
    command.addAll(VpmuService.createPartsArguments(pluginFolder));
    if (options.isDownload()) {
      command.add("--download");
    }
    if (hasKey()) {
      // the key itself is written to the standard input, the command line is visible for other programs
      command.add("--key-file");
      command.add("-");
    }
    return command;
  }

  /**
   * Moves the ROMs and the text files that belong to them, e.g. the key of videos.
   *
   * @return the names of the ROMs
   */
  @NonNull
  private List<String> install(@NonNull File staging) throws IOException {
    File[] created = staging.listFiles(f -> f.isFile() && FilenameUtils.isExtension(f.getName().toLowerCase(Locale.ROOT), "zip", "txt"));
    List<String> roms = new ArrayList<>();
    if (created == null) {
      return roms;
    }
    Files.createDirectories(romFolder.toPath());
    for (File file : created) {
      Files.move(file.toPath(), new File(romFolder, file.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
      if (file.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
        roms.add(FilenameUtils.getBaseName(file.getName()));
      }
    }
    return roms;
  }

  /**
   * @return the folder, or the first of its parents that exists
   */
  @NonNull
  static File findExistingFolder(@NonNull File folder) throws IOException {
    // not the ROM folder itself, it may be scanned while the ROM is created
    File existing = folder.getAbsoluteFile().getParentFile();
    while (existing != null && !existing.isDirectory()) {
      existing = existing.getParentFile();
    }
    if (existing == null) {
      throw new IOException("The folder " + folder.getAbsolutePath() + " can not be created.");
    }
    return existing;
  }

  @Override
  public void cancel(JobDescriptor jobDescriptor) {
    if (started.compareAndSet(false, true)) {
      service.deleteUploads(options);
    }
    Process p = this.process;
    if (p != null) {
      destroy(p);
    }
    LOG.info("Cancelled VPMU job for \"{}\"", rom);
  }

  private static void destroy(@NonNull Process p) {
    p.descendants().forEach(ProcessHandle::destroyForcibly);
    p.destroyForcibly();
  }
}
