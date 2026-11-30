package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.Updater;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.textedit.TextEditorConflictException;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import javafx.application.Platform;
import javafx.scene.control.ButtonType;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Editing of server files with an external program: the file is pulled into the "text-temp" folder, opened with the
 * OS editor and pushed back to the server each time it is saved there.
 * <p>
 * Every temp file is registered with the server file it belongs to (keyed by the temp file name, which keeps the real
 * extension). The hash of the bytes last written or pushed is remembered, so the events of our own writes and repeated
 * events without changes are ignored. Editors that save atomically (temp file + rename) produce CREATE events, so those
 * are watched too.
 */
public class FileMonitoringService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
  private static final int DEBOUNCE_MS = 300;

  private final AtomicBoolean running = new AtomicBoolean(false);

  private Thread monitorThread;
  private File monitoringFolder;

  private final Debouncer debouncer = new Debouncer();
  private final Map<String, MonitoredFile> monitoredFiles = new ConcurrentHashMap<>();
  /**
   * Temp files of an earlier session that were saved again, warned once
   */
  private final Set<String> warnedFiles = ConcurrentHashMap.newKeySet();

  private static FileMonitoringService INSTANCE = null;

  private static class MonitoredFile {
    private final TextEditorFile file;
    private final int gameId;
    private volatile String syncedHash;

    private MonitoredFile(TextEditorFile file, int gameId) {
      this.file = file;
      this.gameId = gameId;
    }
  }

  public static synchronized FileMonitoringService getInstance() {
    if (INSTANCE == null) {
      INSTANCE = new FileMonitoringService();
      INSTANCE.cleanup();
      INSTANCE.startMonitor();
    }
    return INSTANCE;
  }

  /**
   * Writes the loaded file into the temp folder, starts monitoring it and opens it with the external editor.
   *
   * @param loaded   the file as returned by the server (type, path, version, content, line separator)
   * @param gameId   the table the file belongs to (its table is refreshed after a save), -1 for none
   * @param fileName the name for the temp file, the extension selects the external program
   * @return the temp file, null if no external editor could be started (nothing is monitored then, the caller should
   * fall back to the Studio editor)
   */
  @Nullable
  public File openExternal(TextEditorFile loaded, int gameId, String fileName) throws IOException {
    String baseName = sanitize(FilenameUtils.getBaseName(fileName));
    String extension = sanitize(FilenameUtils.getExtension(fileName));
    String name = uniqueName(baseName + (gameId >= 0 ? " [" + gameId + "]" : ""), extension, loaded);

    TextEditorFile template = loaded.copyWithoutContent();
    MonitoredFile monitoredFile = new MonitoredFile(template, gameId);
    byte[] bytes = withLineSeparator(loaded.getContent(), loaded.getLineSeparator()).getBytes(StandardCharsets.UTF_8);
    monitoredFile.syncedHash = hash(bytes);
    // registered before the write, so that the events of the write are recognized as our own
    monitoredFiles.put(name, monitoredFile);
    warnedFiles.remove(name);

    File tempFile = new File(getMonitoringFolder(), name);
    Files.write(tempFile.toPath(), bytes);
    LOG.info("Written {} for external editing of {}", tempFile.getAbsolutePath(), loaded.getPath());

    if (!Studio.edit(tempFile, false)) {
      LOG.warn("No external editor could be started for {}", tempFile.getAbsolutePath());
      monitoredFiles.remove(name);
      FileUtils.deleteQuietly(tempFile);
      return null;
    }
    return tempFile;
  }

  /**
   * Temp file names are unique per server file: the same file opened again reuses its temp file, another file with
   * the same name gets a counter.
   */
  private String uniqueName(String baseName, String extension, TextEditorFile loaded) {
    String suffix = StringUtils.isEmpty(extension) ? "" : "." + extension;
    String name = baseName + suffix;
    int counter = 2;
    while (true) {
      MonitoredFile existing = monitoredFiles.get(name);
      if (existing == null || isSameFile(existing.file, loaded)) {
        return name;
      }
      name = baseName + " (" + counter++ + ")" + suffix;
    }
  }

  private static boolean isSameFile(TextEditorFile a, TextEditorFile b) {
    return a.getFile() == b.getFile() && StringUtils.equals(a.getPath(), b.getPath()) && StringUtils.equals(a.getFileId(), b.getFileId())
        && a.getEmulatorId() == b.getEmulatorId();
  }

  static String sanitize(String name) {
    String sanitized = name.replaceAll("[\\\\/:*?\"<>|\\[\\]\\p{Cntrl}]", "_").trim();
    return sanitized.isEmpty() ? "file" : sanitized;
  }

  public void stopMonitoring() {
    if (monitorThread != null) {
      this.running.set(false);
      monitorThread.interrupt();
    }
    debouncer.shutdown();
  }

  /**
   * The temp files of an earlier session can't be synced anymore (the server file they belong to is unknown).
   */
  private void cleanup() {
    File[] files = getMonitoringFolder().listFiles(File::isFile);
    if (files != null) {
      for (File file : files) {
        if (!file.delete()) {
          LOG.info("Failed to delete old temp file {}", file.getAbsolutePath());
        }
      }
    }
  }

  private void startMonitor() {
    this.running.set(true);
    monitorThread = new Thread(() -> {
      File folder = getMonitoringFolder();
      try {
        LOG.info("Launched \"{}\"", Thread.currentThread().getName());
        final Path path = folder.toPath();
        try (final WatchService watchService = FileSystems.getDefault().newWatchService()) {
          path.register(watchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
          while (running.get()) {
            final WatchKey wk = watchService.take();
            for (WatchEvent<?> event : wk.pollEvents()) {
              if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                // events were lost: check all files, unchanged ones are skipped by their hash
                monitoredFiles.keySet().forEach(this::scheduleSync);
                continue;
              }
              String name = ((Path) event.context()).getFileName().toString();
              if (monitoredFiles.containsKey(name)) {
                scheduleSync(name);
              }
              else if (looksLikeOldTempFile(name)) {
                warnNotMonitored(name);
              }
            }
            if (!wk.reset()) {
              LOG.info("Text file monitor key has been unregistered");
              break;
            }
          }
          LOG.info("Terminated Monitoring Thread");
        }
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      catch (Exception e) {
        LOG.error("File monitor failed: {}", e.getMessage(), e);
      }
      finally {
        LOG.info("{} terminated.", Thread.currentThread().getName());
      }
    }, "VPin File Change Monitor Thread (" + getMonitoringFolder().getAbsolutePath() + ")");
    monitorThread.setDaemon(true);
    monitorThread.start();
  }

  /**
   * The names we create contain the table id in brackets, editor temp files ("x.ini~", ".x.swp") don't.
   */
  private static boolean looksLikeOldTempFile(String name) {
    return name.matches(".* \\[\\d+]\\.[A-Za-z0-9]+");
  }

  private void warnNotMonitored(String name) {
    if (warnedFiles.add(name)) {
      LOG.warn("{} has been saved, but it is not monitored (opened before the Studio was restarted)", name);
      Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("text_editor.external_not_monitored", name),
          Messages.get("text_editor.external_not_monitored_help")));
    }
  }

  private void scheduleSync(String name) {
    // per file, so that files saved together ("save all") are all pushed
    debouncer.debounce("text-temp:" + name, () -> sync(name, false), DEBOUNCE_MS);
  }

  private void sync(String name, boolean force) {
    MonitoredFile monitoredFile = monitoredFiles.get(name);
    File changedFile = new File(getMonitoringFolder(), name);
    if (monitoredFile == null || !changedFile.exists()) {
      // deleted by an atomic save, its CREATE event follows
      return;
    }

    try {
      byte[] bytes = readWithRetry(changedFile);
      String hash = hash(bytes);
      if (!force && hash.equals(monitoredFile.syncedHash)) {
        LOG.debug("{} unchanged, nothing to save", name);
        return;
      }

      TextEditorFile request = monitoredFile.file.copyWithoutContent();
      request.setContent(decode(bytes).replace("\r\n", "\n"));
      request.setForce(force);
      LOG.info("Saving {} to {}", changedFile.getAbsolutePath(), request.getPath());
      TextEditorFile saved = client.getTextEditorService().save(request);
      monitoredFile.file.setVersion(saved.getVersion());
      monitoredFile.syncedHash = hash;
      LOG.info("Saved {}", request.getPath());

      if (monitoredFile.gameId >= 0) {
        EventManager.getInstance().notifyTableChange(monitoredFile.gameId, null);
      }
    }
    catch (TextEditorConflictException e) {
      Platform.runLater(() -> {
        Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("text_editor.conflict", name),
            Messages.get("text_editor.conflict_help"), null, Messages.get("text_editor.conflict_overwrite"));
        if (result.isPresent() && result.get().equals(ButtonType.OK)) {
          debouncer.debounce("text-temp:" + name, () -> sync(name, true), 0);
        }
      });
    }
    catch (Exception e) {
      LOG.error("Failed to save monitored file {}: {}", name, e.getMessage(), e);
      Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_saving_file", e.getMessage())));
    }
  }

  /**
   * The editor may still hold the file open right after saving.
   */
  private static byte[] readWithRetry(File file) throws IOException, InterruptedException {
    IOException last = null;
    for (int i = 0; i < 5; i++) {
      try {
        return Files.readAllBytes(file.toPath());
      }
      catch (IOException e) {
        last = e;
        Thread.sleep(100);
      }
    }
    throw last;
  }

  /**
   * The temp file is written as UTF-8; editors may save it in the ANSI codepage or with a BOM.
   */
  static String decode(byte[] bytes) {
    int offset = bytes.length >= 3 && bytes[0] == (byte) 0xEF && bytes[1] == (byte) 0xBB && bytes[2] == (byte) 0xBF ? 3 : 0;
    ByteBuffer buffer = ByteBuffer.wrap(bytes, offset, bytes.length - offset);
    try {
      return StandardCharsets.UTF_8.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(buffer).toString();
    }
    catch (CharacterCodingException e) {
      return new String(bytes, offset, bytes.length - offset, WINDOWS_1252);
    }
  }

  private static String withLineSeparator(@Nullable String text, @Nullable String lineSeparator) {
    String normalized = text == null ? "" : text.replace("\r\n", "\n");
    return "\r\n".equals(lineSeparator) ? normalized.replace("\n", "\r\n") : normalized;
  }

  private static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public synchronized File getMonitoringFolder() {
    if (monitoringFolder == null) {
      File basePath = Updater.getWriteableBaseFolder();
      File txtTemp = new File(basePath, "resources/text-temp/");
      if (!txtTemp.exists() && !txtTemp.mkdirs()) {
        LOG.error("Failed to create text editing folder {}", txtTemp.getAbsolutePath());
      }
      monitoringFolder = txtTemp;
    }
    return monitoringFolder;
  }
}
