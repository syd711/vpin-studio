package de.mephisto.vpin.connectors.github;

import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads .vbs script files from a GitHub repository by fetching the master.zip archive.
 * <p>
 * The folder structure of the repository is kept (the top level folder of the zip, e.g. "repo-master", is dropped):
 * the repository is organized in one folder per table version and different versions use the same file names.
 * The target directory is replaced as a whole, so scripts removed from the repository are removed locally, too.
 * <p>
 * Designed for https://github.com/jsm174/vpx-standalone-scripts
 */
public class GithubFileDownloader {

  private static final Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final String repoUrl;

  public GithubFileDownloader(String repoUrl) {
    this.repoUrl = repoUrl;
  }

  /**
   * Downloads the repository's master.zip and extracts every .vbs file into {@code targetDir}, keeping the folders.
   * The previous content of {@code targetDir} is only replaced when the download was successful.
   *
   * @param targetDir directory to extract files into (created if absent)
   * @return list of extracted files
   */
  public List<File> downloadVbsFiles(File targetDir) throws IOException {
    File parent = targetDir.getAbsoluteFile().getParentFile();
    if (!parent.isDirectory() && !parent.mkdirs()) {
      throw new IOException("Failed to create directory " + parent.getAbsolutePath());
    }

    String zipUrl = buildZipUrl();
    LOG.info("Downloading archive from {}", zipUrl);

    File downloadDir = Files.createTempDirectory(parent.toPath(), targetDir.getName() + "-download").toFile();
    List<String> relativePaths = new ArrayList<>();
    try {
      URL url = URI.create(zipUrl).toURL();
      HttpURLConnection conn = (HttpURLConnection) url.openConnection();
      conn.setRequestProperty("User-Agent", "VPinStudio");
      conn.setConnectTimeout(30_000);
      conn.setReadTimeout(120_000);

      String canonicalDownloadDir = downloadDir.getCanonicalPath() + File.separator;
      try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(conn.getInputStream()))) {
        ZipEntry entry;
        while ((entry = zis.getNextEntry()) != null) {
          String relativePath = toRelativePath(entry.getName());
          if (!entry.isDirectory() && relativePath != null && relativePath.toLowerCase().endsWith(".vbs")) {
            File target = new File(downloadDir, relativePath);
            // zip slip
            if (!target.getCanonicalPath().startsWith(canonicalDownloadDir)) {
              LOG.warn("Skipped invalid zip entry {}", entry.getName());
              continue;
            }
            File folder = target.getParentFile();
            if (!folder.isDirectory() && !folder.mkdirs()) {
              throw new IOException("Failed to create directory " + folder.getAbsolutePath());
            }
            try (FileOutputStream fos = new FileOutputStream(target)) {
              zis.transferTo(fos);
            }
            relativePaths.add(relativePath);
          }
          zis.closeEntry();
        }
      }

      if (relativePaths.isEmpty()) {
        throw new IOException("No .vbs files found in " + zipUrl);
      }

      // replace the previous scripts
      if (targetDir.exists()) {
        FileUtils.deleteDirectory(targetDir);
      }
      if (!downloadDir.renameTo(targetDir)) {
        FileUtils.copyDirectory(downloadDir, targetDir);
      }
    }
    finally {
      if (downloadDir.exists()) {
        FileUtils.deleteQuietly(downloadDir);
      }
    }

    List<File> extracted = new ArrayList<>();
    for (String relativePath : relativePaths) {
      extracted.add(new File(targetDir, relativePath));
    }
    LOG.info("Extracted {} .vbs file(s) to {}", extracted.size(), targetDir.getAbsolutePath());
    return extracted;
  }

  // -------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------

  /**
   * Drops the top level folder of the GitHub archive ("repo-master/").
   */
  static String toRelativePath(String entryName) {
    String name = entryName.replace('\\', '/');
    int index = name.indexOf('/');
    if (index < 0 || index == name.length() - 1) {
      return null;
    }
    return name.substring(index + 1);
  }

  private String buildZipUrl() {
    String base = repoUrl.endsWith("/") ? repoUrl.substring(0, repoUrl.length() - 1) : repoUrl;
    return base + "/archive/refs/heads/master.zip";
  }
}
