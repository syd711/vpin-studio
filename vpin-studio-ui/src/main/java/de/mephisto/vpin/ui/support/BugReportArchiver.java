package de.mephisto.vpin.ui.support;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.connectors.mania.model.BugReport;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.util.LogRedactor;
import de.mephisto.vpin.restclient.util.SupportArchive;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Creates the zip file of a bug report: the files of the server (see SupportService) and the logs of this client.
 */
class BugReportArchiver {
  private final static Logger LOG = LoggerFactory.getLogger(BugReportArchiver.class);

  static final String SERVER_FOLDER = "server/";
  static final String CLIENT_FOLDER = "client/";

  /** The logs are shortened step by step until the zip file is small enough */
  private static final long[] LOG_SIZES = {10 * 1024 * 1024, 3 * 1024 * 1024, 1024 * 1024, 256 * 1024, 64 * 1024};
  private static final long MAX_LOG_AGE = TimeUnit.DAYS.toMillis(4);

  /**
   * @param gameId  the table the report is about, -1 for none
   * @param maxSize the max size of the zip file in bytes
   */
  static void create(@NonNull File target, @NonNull BugReport report, int gameId, long maxSize) throws IOException {
    File serverFiles = File.createTempFile("vpin-studio-server-report", ".zip");
    try {
      String serverError = null;
      try {
        client.download("support/report/" + gameId, serverFiles);
      }
      catch (Exception e) {
        // the server may be the reason for the report
        LOG.warn("The server files are missing in the bug report: {}", e.getMessage());
        serverError = String.valueOf(e);
      }
      boolean sharedLogs = serverError == null && client.getSystemService().isLocal();
      create(target, report, serverError == null ? serverFiles : null, serverError, getLogFolder(), sharedLogs, maxSize);
    }
    finally {
      Files.deleteIfExists(serverFiles.toPath());
    }
  }

  /**
   * @param sharedLogs true if client and server run on the same machine: they usually have the same logs folder then,
   *                   so logs that are already part of the server files are not added again
   */
  static void create(@NonNull File target, @NonNull BugReport report, @Nullable File serverFiles, @Nullable String serverError,
                     @NonNull File logFolder, boolean sharedLogs, long maxSize) throws IOException {
    for (long logSize : LOG_SIZES) {
      try (SupportArchive archive = new SupportArchive(new FileOutputStream(target), new LogRedactor(List.of()))) {
        archive.addText("report.json", toJson(getReportData(report)));
        archive.addText(CLIENT_FOLDER + "context.json", toJson(getContext(report)));
        Set<String> serverNames = new HashSet<>();
        if (serverFiles != null) {
          addServerFiles(archive, serverFiles, serverNames, logSize);
        }
        else {
          archive.addText(SERVER_FOLDER + "error.txt", String.valueOf(serverError));
        }
        addClientLogs(archive, logFolder, sharedLogs ? serverNames : Set.of(), logSize);
      }
      if (target.length() <= maxSize) {
        return;
      }
      LOG.info("The bug report is too large ({} bytes), shortening the logs.", target.length());
    }
    throw new IOException("The bug report is larger than " + maxSize + " bytes.");
  }

  private static void addServerFiles(SupportArchive archive, File serverFiles, Set<String> names, long logSize) throws IOException {
    try (ZipFile zip = new ZipFile(serverFiles)) {
      for (ZipEntry entry : Collections.list(zip.entries())) {
        names.add(entry.getName());
        try (InputStream in = zip.getInputStream(entry)) {
          archive.addLog(SERVER_FOLDER + entry.getName(), in, entry.getSize(), entry.getName().endsWith(".log") ? logSize : Long.MAX_VALUE);
        }
      }
    }
  }

  private static void addClientLogs(SupportArchive archive, File folder, Set<String> skipped, long logSize) {
    File[] files = folder.listFiles((dir, name) -> name.endsWith(".log") && !skipped.contains(name));
    if (files == null) {
      return;
    }
    Arrays.sort(files);
    for (File file : files) {
      if (file.lastModified() < System.currentTimeMillis() - MAX_LOG_AGE) {
        continue;
      }
      try {
        archive.addLog(CLIENT_FOLDER + file.getName(), file, logSize);
      }
      catch (IOException e) {
        LOG.warn("Log file {} is missing in the bug report: {}", file.getAbsolutePath(), e.getMessage());
      }
    }
  }

  /**
   * The macOS client logs into its own folder, see logback.xml
   */
  private static File getLogFolder() {
    return new File(System.getProperty("OSLOG_PATH", SystemInfo.LOGS));
  }

  /**
   * The form data without the contact, which is only stored next to the report.
   */
  private static Map<String, Object> getReportData(BugReport report) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("title", report.getTitle());
    result.put("description", report.getDescription());
    result.put("steps", report.getSteps());
    result.put("tableName", report.getTableName());
    result.put("errorText", report.getErrorText());
    return result;
  }

  private static Map<String, Object> getContext(BugReport report) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("created", new Date().toString());
    result.put("studioVersion", report.getStudioVersion());
    result.put("serverVersion", report.getServerVersion());
    result.put("operatingSystem", report.getOperatingSystem());
    result.put("java", System.getProperty("java.runtime.version"));
    result.put("locale", Locale.getDefault().toString());
    result.put("timeZone", TimeZone.getDefault().getID());
    return result;
  }

  private static String toJson(Object value) {
    return JsonSettings.objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value);
  }
}
