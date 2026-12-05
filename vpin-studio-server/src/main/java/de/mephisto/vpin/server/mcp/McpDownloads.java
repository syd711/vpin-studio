package de.mephisto.vpin.server.mcp;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads of files the AI passes by URL: only http(s), limited in size, HTML pages are rejected (they usually are
 * a login or download page instead of the file).
 */
public final class McpDownloads {

  private static final Pattern CONTENT_DISPOSITION_FILENAME = Pattern.compile("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", Pattern.CASE_INSENSITIVE);

  private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();

  /**
   * A downloaded file, delete it when done.
   *
   * @param file     the temporary file, it has the extension of the file name
   * @param fileName the name of the file, from the Content-Disposition header or the URL
   */
  public record Download(File file, String fileName) {
  }

  private McpDownloads() {
  }

  public static URI requireHttpUri(String url) {
    URI uri;
    try {
      uri = URI.create(url.trim());
    }
    catch (IllegalArgumentException e) {
      throw new McpToolException("\"" + url + "\" is not a valid URL.");
    }
    if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
      throw new McpToolException("Only http and https URLs are supported.");
    }
    return uri;
  }

  public static byte[] downloadBytes(String url, int maxBytes, Duration timeout) {
    HttpResponse<InputStream> response = send(requireHttpUri(url), timeout);
    try (InputStream in = response.body()) {
      byte[] bytes = in.readNBytes(maxBytes + 1);
      if (bytes.length > maxBytes) {
        throw new McpToolException("The file is larger than " + readable(maxBytes) + ".");
      }
      return bytes;
    }
    catch (IOException e) {
      throw new McpToolException("The download failed: " + e.getMessage());
    }
  }

  /**
   * Follows a file download.
   */
  @FunctionalInterface
  public interface ProgressListener {
    /**
     * @param bytes the bytes downloaded so far
     * @param total the size of the file, -1 if the server does not send it
     * @return false to cancel the download
     */
    boolean progress(long bytes, long total);
  }

  /**
   * Thrown when a {@link ProgressListener} cancelled the download.
   */
  public static class DownloadCancelledException extends McpToolException {
    public DownloadCancelledException() {
      super("The download was cancelled.");
    }
  }

  /**
   * Downloads the URL into a temporary file.
   */
  public static Download downloadFile(String url, long maxBytes, Duration timeout) {
    return downloadFile(url, maxBytes, timeout, (bytes, total) -> true);
  }

  /**
   * Downloads the URL into a temporary file.
   *
   * @param timeout  how long to wait for the server to answer, the transfer itself is not limited
   * @param listener informed after every chunk, can cancel the download
   */
  public static Download downloadFile(String url, long maxBytes, Duration timeout, ProgressListener listener) {
    URI uri = requireHttpUri(url);
    HttpResponse<InputStream> response = send(uri, timeout);
    String fileName = fileName(response.headers().firstValue("Content-Disposition").orElse(null), uri);
    long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);
    if (length > maxBytes) {
      closeQuietly(response);
      throw new McpToolException("The file is larger than " + readable(maxBytes) + ".");
    }
    File file = null;
    try (InputStream in = response.body()) {
      String extension = FilenameUtils.getExtension(fileName);
      file = File.createTempFile("vpin-studio-mcp-", extension.isEmpty() ? ".tmp" : "." + extension);
      long total = 0;
      byte[] buffer = new byte[64 * 1024];
      try (OutputStream out = Files.newOutputStream(file.toPath())) {
        int read;
        while ((read = in.read(buffer)) != -1) {
          total += read;
          if (total > maxBytes) {
            throw new McpToolException("The file is larger than " + readable(maxBytes) + ".");
          }
          out.write(buffer, 0, read);
          if (!listener.progress(total, length)) {
            throw new DownloadCancelledException();
          }
        }
      }
      return new Download(file, fileName);
    }
    catch (IOException | RuntimeException e) {
      if (file != null) {
        file.delete();
      }
      if (e instanceof McpToolException mcpToolException) {
        throw mcpToolException;
      }
      throw new McpToolException("The download failed: " + e.getMessage());
    }
  }

  private static void closeQuietly(HttpResponse<InputStream> response) {
    try {
      response.body().close();
    }
    catch (IOException e) {
      // ignored
    }
  }

  private static HttpResponse<InputStream> send(URI uri, Duration timeout) {
    try {
      HttpRequest request = HttpRequest.newBuilder(uri).timeout(timeout).GET().build();
      HttpResponse<InputStream> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
      if (response.statusCode() != 200) {
        response.body().close();
        throw new McpToolException("The download failed, the server answered with HTTP " + response.statusCode() + ".");
      }
      String contentType = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
      if (contentType.startsWith("text/html")) {
        response.body().close();
        throw new McpToolException("The URL returns a web page, not a file. The site may need a login or the "
            + "page only links to the download: use the direct download link.");
      }
      return response;
    }
    catch (IOException e) {
      throw new McpToolException("The download failed: " + e.getMessage());
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new McpToolException("The download was interrupted.");
    }
  }

  /**
   * @return the file name of the Content-Disposition header, otherwise the last segment of the URL path
   */
  static String fileName(@Nullable String contentDisposition, URI uri) {
    if (contentDisposition != null) {
      Matcher matcher = CONTENT_DISPOSITION_FILENAME.matcher(contentDisposition);
      if (matcher.find()) {
        String name = FilenameUtils.getName(URLDecoder.decode(matcher.group(1).trim(), StandardCharsets.UTF_8));
        if (StringUtils.isNotBlank(name)) {
          return name;
        }
      }
    }
    String path = uri.getPath() != null ? uri.getPath() : "";
    return FilenameUtils.getName(URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8));
  }

  private static String readable(long bytes) {
    return (bytes / (1024 * 1024)) + " MB";
  }
}
