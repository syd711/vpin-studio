package de.mephisto.vpin.restclient.vpmu;

import java.util.ArrayList;
import java.util.List;

public class VpmuRomOptions {
  /** the user data of a failed job if a key or passphrase is missing or wrong */
  public static final String KEY_ERROR = "VPMU_KEY_ERROR";

  /** the files with the software of the machine, on the computer of the server */
  private List<String> files = new ArrayList<>();
  /** the ids of uploaded files, see {@link VpmuUpload}. The server deletes them once the ROM has been created. */
  private List<String> uploads = new ArrayList<>();
  /** the keys of an encrypted update, one per line. Only passed to VPMU, never logged or saved. */
  private String key;
  /** the user agreed to the download of the third-party parts the game needs */
  private boolean download;
  /** the uploads are not deleted if the key is missing or wrong: the client uses them again, or deletes them itself */
  private boolean keepUploadsOnKeyError;

  public boolean isKeepUploadsOnKeyError() {
    return keepUploadsOnKeyError;
  }

  public void setKeepUploadsOnKeyError(boolean keepUploadsOnKeyError) {
    this.keepUploadsOnKeyError = keepUploadsOnKeyError;
  }

  public List<String> getFiles() {
    return files;
  }

  public void setFiles(List<String> files) {
    this.files = files;
  }

  public List<String> getUploads() {
    return uploads;
  }

  public void setUploads(List<String> uploads) {
    this.uploads = uploads;
  }

  public String getKey() {
    return key;
  }

  public void setKey(String key) {
    this.key = key;
  }

  public boolean isDownload() {
    return download;
  }

  public void setDownload(boolean download) {
    this.download = download;
  }
}
