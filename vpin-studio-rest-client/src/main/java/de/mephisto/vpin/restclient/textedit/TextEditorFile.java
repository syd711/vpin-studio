package de.mephisto.vpin.restclient.textedit;

import java.io.File;
import java.time.OffsetDateTime;

/**
 * A text file opened in the text editor (embedded or external).
 * <p>
 * The {@link #file} type tells the server where the file lives, {@link #content} is always the text with "\n" line
 * separators; {@link #lineSeparator} and {@link #charset} describe how the file is stored and are kept on save.
 * {@link #version} is the state of the file when it was loaded: a save is rejected with 409 when the file has been
 * changed in the meantime, unless {@link #force} is set.
 */
public class TextEditorFile {
  private TextEditorFileTypes file;
  private String content;
  private OffsetDateTime lastModified;
  private String path;
  private String fileId;
  private int emulatorId;
  private long size;
  private boolean readOnly;
  private String charset;
  private String lineSeparator;
  private String version;
  private boolean force;

  public TextEditorFile(TextEditorFileTypes textEditorFileTypes) {
    this.file = textEditorFileTypes;
  }

  public TextEditorFile(File file) {
    this.path = file.getAbsolutePath();
    this.file = TextEditorFileTypes.LOCAL_GAME_FILE;
  }

  public TextEditorFile() {

  }

  /**
   * A text that is only shown (e.g. a README), it is not loaded from or saved to the server.
   */
  public static TextEditorFile readOnlyText(String text) {
    TextEditorFile file = new TextEditorFile();
    file.setContent(text);
    file.setReadOnly(true);
    return file;
  }

  /**
   * @return a copy without the content, used as request template for saving
   */
  public TextEditorFile copyWithoutContent() {
    TextEditorFile copy = new TextEditorFile(file);
    copy.setLastModified(lastModified);
    copy.setPath(path);
    copy.setFileId(fileId);
    copy.setEmulatorId(emulatorId);
    copy.setSize(size);
    copy.setReadOnly(readOnly);
    copy.setCharset(charset);
    copy.setLineSeparator(lineSeparator);
    copy.setVersion(version);
    return copy;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public String getPath() {
    return path;
  }

  public void setPath(String path) {
    this.path = path;
  }

  public TextEditorFileTypes getFile() {
    return file;
  }

  public void setFile(TextEditorFileTypes file) {
    this.file = file;
  }

  public long getSize() {
    return size;
  }

  public void setSize(long size) {
    this.size = size;
  }

  public String getContent() {
    return content;
  }

  public void setContent(String content) {
    this.content = content;
  }

  public OffsetDateTime getLastModified() {
    return lastModified;
  }

  public void setLastModified(OffsetDateTime lastModified) {
    this.lastModified = lastModified;
  }

  public String getFileId() {
    return fileId;
  }

  public void setFileId(String fileId) {
    this.fileId = fileId;
  }

  public boolean isReadOnly() {
    return readOnly;
  }

  public void setReadOnly(boolean readOnly) {
    this.readOnly = readOnly;
  }

  /**
   * @return the name of the charset the file is stored in, e.g. "UTF-8" or "windows-1252"
   */
  public String getCharset() {
    return charset;
  }

  public void setCharset(String charset) {
    this.charset = charset;
  }

  /**
   * @return "\r\n" or "\n", the line separator the file is stored with
   */
  public String getLineSeparator() {
    return lineSeparator;
  }

  public void setLineSeparator(String lineSeparator) {
    this.lineSeparator = lineSeparator;
  }

  public String getVersion() {
    return version;
  }

  public void setVersion(String version) {
    this.version = version;
  }

  public boolean isForce() {
    return force;
  }

  public void setForce(boolean force) {
    this.force = force;
  }
}
