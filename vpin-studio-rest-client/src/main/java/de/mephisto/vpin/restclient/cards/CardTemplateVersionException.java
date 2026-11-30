package de.mephisto.vpin.restclient.cards;

/**
 * Thrown on the import of a card template that has been created with a newer VPin Studio version.
 */
public class CardTemplateVersionException extends Exception {

  /**
   * HTTP status the server answers an import of a newer template version with.
   */
  public static final int HTTP_STATUS = 422;

  public CardTemplateVersionException(String message) {
    super(message);
  }
}
