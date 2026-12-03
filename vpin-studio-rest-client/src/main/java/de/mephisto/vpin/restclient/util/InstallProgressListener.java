package de.mephisto.vpin.restclient.util;

/**
 * Upload listener that is also interested in the progress of the server unpacking the uploaded file.
 */
public interface InstallProgressListener extends FileUploadProgressListener {

  /**
   * @param percent 0 to 1 or -1 if the server is working on the upload, but has not unpacked anything (yet)
   */
  void installing(double percent);
}
