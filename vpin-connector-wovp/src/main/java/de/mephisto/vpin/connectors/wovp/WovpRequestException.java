package de.mephisto.vpin.connectors.wovp;

/**
 * A WOVP request that has been answered with an HTTP status other than 200.
 * Extends {@link UnsupportedOperationException} for callers that still catch the old type.
 */
public class WovpRequestException extends UnsupportedOperationException {
  private final int statusCode;

  public WovpRequestException(int statusCode, String message) {
    super(message);
    this.statusCode = statusCode;
  }

  public int getStatusCode() {
    return statusCode;
  }

  /**
   * 401 / 403: the API key is unknown or has been revoked.
   */
  public boolean isAuthorizationError() {
    return statusCode == 401 || statusCode == 403;
  }
}
