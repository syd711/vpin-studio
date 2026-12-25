package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.directb2s.DirectB2SResource;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.time.Duration;
import java.util.Locale;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Downloads a backglass, or an archive containing one, and installs it for a table. Started by the MCP tool
 * install_backglass, runs as {@link de.mephisto.vpin.restclient.jobs.JobType#DIRECTB2S_INSTALL} job, so the Studio
 * refreshes the table when it is done.
 */
public class McpBackglassInstallJob implements Job {
  private final static Logger LOG = LoggerFactory.getLogger(McpBackglassInstallJob.class);

  /**
   * Backglasses are rarely larger than 100 MB, archives may contain more files than the backglass.
   */
  static final long MAX_DOWNLOAD_BYTES = 1024L * 1024 * 1024;
  private static final Duration CONNECT_TIMEOUT = Duration.ofMinutes(1);
  private static final long MB = 1024 * 1024;
  /**
   * The download is the main part of the job, the rest is left for the installation.
   */
  private static final double DOWNLOAD_SHARE = 0.9;

  private final DirectB2SResource directB2SResource;
  private final String url;
  private final int gameId;
  private final String tableName;
  private final UploadType uploadType;
  // resolved on the MCP request thread, the job runs on a worker thread
  private final Locale locale;

  public McpBackglassInstallJob(DirectB2SResource directB2SResource, String url, int gameId, String tableName, UploadType uploadType) {
    this.directB2SResource = directB2SResource;
    this.url = url;
    this.gameId = gameId;
    this.tableName = tableName;
    this.uploadType = uploadType;
    this.locale = ServerMessages.requestLocale();
  }

  @Override
  public void execute(JobDescriptor result) {
    result.setStatus(ServerMessages.get("backglass.download.status", locale, 0));
    McpDownloads.Download download = null;
    UploadDescriptor descriptor = new UploadDescriptor();
    try {
      long[] reportedMb = {0};
      download = McpDownloads.downloadFile(url, MAX_DOWNLOAD_BYTES, CONNECT_TIMEOUT, (bytes, total) -> {
        if (total > 0) {
          result.setProgress(DOWNLOAD_SHARE * bytes / total);
        }
        long mb = bytes / MB;
        if (mb != reportedMb[0]) {
          reportedMb[0] = mb;
          result.setStatus(ServerMessages.get("backglass.download.status", locale, mb));
        }
        return !result.isCancelled();
      });
      if (result.isCancelled()) {
        return;
      }

      String fileName = download.fileName();
      result.setProgress(DOWNLOAD_SHARE);
      result.setStatus(ServerMessages.get("backglass.download.installing", locale, fileName));
      checkFile(download);

      descriptor.setGameId(gameId);
      descriptor.setOriginalUploadFileName(fileName);
      descriptor.setTempFilename(download.file().getAbsolutePath());
      descriptor.setUploadType(uploadType);
      directB2SResource.importDirectB2s(descriptor);
      if (descriptor.getError() != null) {
        throw new McpToolException(descriptor.getError());
      }

      result.setStatus(ServerMessages.get("backglass.download.installed", locale, fileName));
      result.setProgress(1);
      LOG.info("MCP: installed backglass \"{}\" for \"{}\" ({})", fileName, tableName, uploadType);
    }
    catch (McpDownloads.DownloadCancelledException e) {
      LOG.info("MCP: backglass download for \"{}\" cancelled", tableName);
    }
    catch (McpToolException e) {
      result.setError(e.getMessage());
      LOG.warn("MCP: backglass installation for \"{}\" failed: {}", tableName, e.getMessage());
    }
    catch (Exception e) {
      result.setError("The backglass could not be installed: " + e.getMessage());
      LOG.error("MCP: backglass installation for \"{}\" failed: {}", tableName, e.getMessage(), e);
    }
    finally {
      // the extracted files of an archive
      descriptor.getTempFiles().forEach(File::delete);
      if (download != null) {
        download.file().delete();
      }
    }
  }

  /**
   * The download must be a backglass file or an archive that contains one.
   */
  private static void checkFile(McpDownloads.Download download) throws Exception {
    String extension = FilenameUtils.getExtension(download.fileName());
    if (PackageUtil.isSupportedArchive(extension)) {
      UploaderAnalysis analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, download.file());
      analysis.analyze();
      if (analysis.getFileNamesForAssetType(AssetType.DIRECTB2S).isEmpty()) {
        throw new McpToolException("The archive \"" + download.fileName() + "\" contains no backglass file.");
      }
    }
    else if (!BackglassFileType.isBackglassExtension(extension)) {
      throw new McpToolException("\"" + download.fileName() + "\" is neither a backglass file (.directb2s, .B2SPro) "
          + "nor a ZIP, RAR or 7z archive.");
    }
  }
}
