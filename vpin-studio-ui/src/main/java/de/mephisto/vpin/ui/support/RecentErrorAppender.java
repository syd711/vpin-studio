package de.mephisto.vpin.ui.support;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import org.jspecify.annotations.Nullable;

/**
 * Remembers the last logged error (see logback.xml), so that an error dialog shown right after it can offer to report it.
 * This separates real errors from alerts that only tell the user about a wrong input.
 */
public class RecentErrorAppender extends AppenderBase<ILoggingEvent> {
  private static final long MAX_AGE_MS = 10_000;

  private static volatile ILoggingEvent lastError;

  @Override
  protected void append(ILoggingEvent event) {
    if (event.getLevel().isGreaterOrEqual(Level.ERROR)) {
      event.prepareForDeferredProcessing();
      lastError = event;
    }
  }

  /**
   * @return the message and the stack trace of the error logged within the last seconds, null if there is none
   */
  @Nullable
  static String getRecentError() {
    ILoggingEvent event = lastError;
    if (event == null || System.currentTimeMillis() - event.getTimeStamp() > MAX_AGE_MS) {
      return null;
    }
    String text = event.getLoggerName() + ": " + event.getFormattedMessage();
    return event.getThrowableProxy() != null ? text + "\n" + ThrowableProxyUtil.asString(event.getThrowableProxy()) : text;
  }
}
