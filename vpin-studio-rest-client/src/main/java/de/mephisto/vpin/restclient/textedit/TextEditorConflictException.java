package de.mephisto.vpin.restclient.textedit;

/**
 * The file has been changed on the server since it was loaded into the editor (HTTP 409).
 * Saving again with {@link TextEditorFile#setForce(boolean)} overwrites it.
 */
public class TextEditorConflictException extends Exception {
  public TextEditorConflictException(String message) {
    super(message);
  }
}
