package de.mephisto.vpin.restclient.vpxz;

import de.mephisto.vpin.restclient.vpxz.models.Tables;
import de.mephisto.vpin.restclient.vpxz.models.Version;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Client for the web server of the VPX standalone app on a mobile device.
 * <p>
 * All query values are URL encoded the same way (space as %20, path separators kept),
 * so that folder, upload, extract and delete always address the same folder.
 */
public class VPXMobileClient {

  private static final Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final int CHUNK_SIZE = 512 * 1024; // 512 KB per chunk

  /**
   * Used for the status calls (info, tables), they are polled.
   */
  private static final int SHORT_TIMEOUT_MS = 2_000;
  private static final int COMMAND_TIMEOUT_MS = 30_000;
  private static final int UPLOAD_READ_TIMEOUT_MS = 60_000;
  /**
   * Extracting a several hundred MB archive on a phone takes a while, the request returns when it is done.
   */
  private static final int EXTRACT_TIMEOUT_MS = 30 * 60 * 1000;

  private static final JsonMapper objectMapper = JsonMapper.builder()
      .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
      .build();

  private final String baseUrl;

  private volatile boolean uploadCancelled = false;

  public VPXMobileClient(@NonNull String host, int port) {
    this.baseUrl = "http://" + host.trim() + ":" + port + "/";
  }

  @Nullable
  public Version getInfo() {
    try {
      return objectMapper.readValue(request("GET", "info", SHORT_TIMEOUT_MS), Version.class);
    }
    catch (Exception e) {
      LOG.info("VPX mobile device not reachable: {}", e.getMessage());
      return null;
    }
  }

  @Nullable
  public Tables getTables() {
    try {
      return objectMapper.readValue(request("GET", "download?q=10.8/tables.json", SHORT_TIMEOUT_MS), Tables.class);
    }
    catch (Exception e) {
      LOG.info("Failed to read the tables of the VPX mobile device: {}", e.getMessage());
      return null;
    }
  }

  public void createFolder(@NonNull String name) throws IOException {
    request("POST", "folder?q=" + encodePath(name), COMMAND_TIMEOUT_MS);
  }

  /**
   * Extracts the uploaded archive {@code folder/name} on the device, returns when the extraction is finished.
   */
  public void extract(@NonNull String folder, @NonNull String name) throws IOException {
    request("POST", "extract?q=" + encodePath(folder + "/" + name), EXTRACT_TIMEOUT_MS);
  }

  /**
   * @param path the table folder (or file) relative to the tables folder of the device
   */
  public void delete(@NonNull String path) throws IOException {
    request("DELETE", "delete?q=" + encodePath(path), COMMAND_TIMEOUT_MS);
  }

  public void refreshTables() throws IOException {
    request("POST", "command?cmd=refresh_tables", COMMAND_TIMEOUT_MS);
  }

  /**
   * Uploads a file to the mobile device in fixed-size chunks using the endpoint:
   * <pre>POST upload?offset={offset}&amp;q={folderName}&amp;file={fileName}&amp;length={totalFileSize}</pre>
   * The raw chunk bytes are sent as the request body.
   *
   * @param file             local file to upload
   * @param folderName       destination folder on the device (e.g. {@code "Attack From Mars"})
   * @param progressListener called after each successful chunk; may be {@code null}
   * @return false if the upload was cancelled
   * @throws IOException if any chunk fails or the file cannot be read
   */
  public boolean uploadFile(@NonNull File file, @NonNull String folderName, @Nullable UploadProgressListener progressListener) throws IOException {
    uploadCancelled = false;
    long fileSize = file.length();
    String encodedFolder = encodePath(folderName);
    String encodedFile = encode(file.getName());

    LOG.info("Uploading '{}' ({} bytes) to folder '{}'", file.getName(), fileSize, folderName);

    try (FileInputStream fis = new FileInputStream(file)) {
      byte[] buffer = new byte[CHUNK_SIZE];
      long offset = 0;
      int bytesRead;

      while ((bytesRead = fis.read(buffer)) != -1) {
        if (uploadCancelled) {
          LOG.info("Upload of '{}' cancelled at {} / {} bytes", file.getName(), offset, fileSize);
          return false;
        }

        String path = "upload?offset=" + offset
            + "&q=" + encodedFolder
            + "&file=" + encodedFile
            + "&length=" + fileSize;

        HttpURLConnection conn = open("POST", path, UPLOAD_READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/octet-stream");
        conn.setFixedLengthStreamingMode(bytesRead);
        try {
          try (OutputStream os = conn.getOutputStream()) {
            os.write(buffer, 0, bytesRead);
          }
          int responseCode = conn.getResponseCode();
          if (responseCode < 200 || responseCode >= 300) {
            throw new IOException("Upload failed at offset " + offset + " with HTTP " + responseCode);
          }
        }
        finally {
          conn.disconnect();
        }

        offset += bytesRead;
        LOG.debug("Uploaded {} / {} bytes", offset, fileSize);

        if (progressListener != null) {
          progressListener.onProgress(offset, fileSize);
        }
      }
    }

    LOG.info("Upload complete: '{}'", file.getName());
    return true;
  }

  public void cancelUpload() {
    this.uploadCancelled = true;
  }

  public boolean isUploadCancelled() {
    return uploadCancelled;
  }

  //------------------------------------- helpers ----------------------------------------------------------------------

  private String request(String method, String path, int timeoutMs) throws IOException {
    long start = System.currentTimeMillis();
    HttpURLConnection conn = open(method, path, timeoutMs);
    try {
      if ("POST".equals(method)) {
        conn.setDoOutput(true);
        conn.setFixedLengthStreamingMode(0);
        conn.getOutputStream().close();
      }

      int responseCode = conn.getResponseCode();
      if (responseCode < 200 || responseCode >= 300) {
        throw new IOException("HTTP " + method + " " + path + " failed with HTTP " + responseCode);
      }
      try (InputStream in = conn.getInputStream()) {
        String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        LOG.info("HTTP {} {}{} ({}ms)", method, baseUrl, path, System.currentTimeMillis() - start);
        return body;
      }
    }
    finally {
      conn.disconnect();
    }
  }

  private HttpURLConnection open(String method, String path, int readTimeoutMs) throws IOException {
    HttpURLConnection conn = (HttpURLConnection) URI.create(baseUrl + path).toURL().openConnection();
    conn.setRequestMethod(method);
    conn.setConnectTimeout(Math.min(readTimeoutMs, 10_000));
    conn.setReadTimeout(readTimeoutMs);
    return conn;
  }

  /**
   * Encodes a query value: space as %20 (not "+"), so that every web server decodes it the same way.
   */
  public static String encode(@NonNull String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
  }

  /**
   * Encodes a relative path segment by segment, the "/" separators are kept.
   */
  public static String encodePath(@NonNull String path) {
    return Arrays.stream(path.replace('\\', '/').split("/", -1)).map(VPXMobileClient::encode).collect(Collectors.joining("/"));
  }

  @FunctionalInterface
  public interface UploadProgressListener {
    /**
     * @param bytesUploaded cumulative bytes uploaded so far
     * @param totalBytes    total file size in bytes
     */
    void onProgress(long bytesUploaded, long totalBytes);
  }
}
