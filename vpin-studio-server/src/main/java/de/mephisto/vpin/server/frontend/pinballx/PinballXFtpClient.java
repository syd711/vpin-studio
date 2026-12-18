package de.mephisto.vpin.server.frontend.pinballx;

import de.mephisto.vpin.connectors.assets.AssetDownloadListener;
import de.mephisto.vpin.connectors.assets.ProgressOutputStream;
import de.mephisto.vpin.connectors.assets.TableAsset;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPReply;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Service
public class PinballXFtpClient {

  private final static Logger LOG = LoggerFactory.getLogger(PinballXFtpClient.class);

  @Value("${pinballX.mediaserver.host}")
  protected String host;
  @Value("${pinballX.mediaserver.port}")
  protected int port;
  @Value("${pinballX.mediaserver.rootfolder}")
  protected String rootfolder;
  @Value("${pinballX.mediaserver.usePassiveMode:true}")
  protected boolean usePassiveMode;

  protected String user;
  protected String pwd;


  public void configureCredentials(String user, String pwd) {
    this.user = user;
    this.pwd = pwd;
  }

  public void configure(String host, int port, String rootfolder) {
    this.host = host;
    this.port = port;
    this.rootfolder = rootfolder;
  }

  public boolean testConnection() {
    FTPClient ftp = null;
    try {
      ftp = open();
      return true;
    }
    catch (Exception e) {
      LOG.error("Cannot log in", e);
      return false;
    }
    finally {
      close(ftp);
    }
  }

  protected FTPClient open() throws IOException {
    return open(usePassiveMode);
  }

  private FTPClient open(boolean passiveMode) throws IOException {
    FTPClient ftp = new FTPClient();
    ftp.connect(host, port);
    ftp.setControlKeepAliveTimeout(Duration.ofMinutes(5));
    ftp.setBufferSize(1024 * 1024);
    if (passiveMode) {
      ftp.enterLocalPassiveMode();
    }
    else {
      ftp.enterLocalActiveMode();
    }
    int reply = ftp.getReplyCode();
    if (!FTPReply.isPositiveCompletion(reply)) {
      ftp.disconnect();
      throw new IOException("Exception in connecting to FTP Server");
    }

    if (ftp.login(user, pwd)) {
      return ftp;
    }

    // we tried in passive mode, try again in active mode
    if (passiveMode) {
      return open(false);
    }
    throw new IOException("Error, user cannot log in.");
  }

  /**
   * Downloads an asset whose url is the encoded path below the root folder, see the asset adapters.
   *
   * @param listener receives the progress, may be null; the total is the asset length or else the size the server reports
   */
  protected void writeFtpAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length,
                               @Nullable AssetDownloadListener listener) throws Exception {
    FTPClient ftp = null;
    try {
      ftp = open();

      String url = tableAsset.getUrl();
      String decodeUrl = URLDecoder.decode(url, StandardCharsets.UTF_8);
      decodeUrl = decodeUrl.substring(1);
      LOG.info("downloading {}", decodeUrl);

      String folder = StringUtils.substringBeforeLast(decodeUrl, "/");
      String name = StringUtils.substringAfterLast(decodeUrl, "/");

      ftp.changeWorkingDirectory(rootfolder + folder);
      ftp.setFileType(FTP.BINARY_FILE_TYPE);

      long expected = start >= 0 ? -1 : tableAsset.getLength();
      if (start < 0 && expected <= 0 && listener != null) {
        expected = getFileSize(ftp, name);
      }
      OutputStream out = outputStream;
      if (listener != null) {
        out = new ProgressOutputStream(outputStream, start >= 0 ? length : expected, listener);
      }

      long copied;
      InputStream in = ftp.retrieveFileStream(name);
      if (in == null) {
        throw new IOException("Failed to read FTP file \"" + decodeUrl + "\": " + StringUtils.trim(ftp.getReplyString()));
      }
      try (in) {
        LOG.info("Read FTP file \"{}\", {}", decodeUrl, ftp.getReplyString());
        if (start < 0) {
          copied = IOUtils.copyLarge(in, out);
        }
        else {
          // a range is read for the media preview and stops before the end of the file, so the transfer is not checked
          IOUtils.copyLarge(in, out, start, length);
          return;
        }
      }

      // a connection the server drops ends the stream without an error, the incomplete file must fail the download
      if (!ftp.completePendingCommand()) {
        throw new IOException("FTP download of \"" + decodeUrl + "\" failed: " + StringUtils.trim(ftp.getReplyString()));
      }
      if (expected > 0 && copied != expected) {
        throw new IOException("FTP download of \"" + decodeUrl + "\" is incomplete, " + copied + " of " + expected + " bytes received");
      }
    }
    finally {
      close(ftp);
    }
  }

  /**
   * @return the size of the file in the working directory from the SIZE command, or -1 if the server does not tell
   */
  private static long getFileSize(FTPClient ftp, String name) {
    try {
      String size = ftp.getSize(name);
      if (size != null) {
        return Long.parseLong(size.trim());
      }
    }
    catch (Exception e) {
      LOG.info("Failed to read the size of FTP file \"{}\": {}", name, e.getMessage());
    }
    return -1;
  }

  protected void close(FTPClient ftp) {
    if (ftp != null) {
      try {
        ftp.disconnect();
      }
      catch (IOException ioe) {
        LOG.error("Error while closing FTP connection", ioe);
      }
    }
  }

}
