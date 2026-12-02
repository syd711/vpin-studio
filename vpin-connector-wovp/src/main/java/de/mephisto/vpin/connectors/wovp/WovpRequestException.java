package de.mephisto.vpin.connectors.wovp;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

/**
 * A WOVP request that has been answered with an HTTP status other than 200.
 * Extends {@link UnsupportedOperationException} for callers that still catch the old type.
 */
public class WovpRequestException extends UnsupportedOperationException {
  private final int statusCode;
  @Nullable
  private final Instant blockedUntil;

  public WovpRequestException(int statusCode, String message) {
    this(statusCode, message, null);
  }

  public WovpRequestException(int statusCode, String message, @Nullable Instant blockedUntil) {
    super(message);
    this.statusCode = statusCode;
    this.blockedUntil = blockedUntil;
  }

  /**
   * Set for a 429: the time until no more requests are sent to WOVP, see {@link Wovp#getBlockedUntil()}.
   */
  @Nullable
  public Instant getBlockedUntil() {
    return blockedUntil;
  }

  public boolean isTooManyRequests() {
    return statusCode == Wovp.TOO_MANY_REQUESTS;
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
