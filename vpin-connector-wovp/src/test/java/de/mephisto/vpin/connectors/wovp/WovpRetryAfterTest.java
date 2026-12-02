package de.mephisto.vpin.connectors.wovp;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class WovpRetryAfterTest {

  @Test
  public void testSeconds() {
    assertEquals(Duration.ofSeconds(120), Wovp.parseRetryAfter("120"));
    assertEquals(Duration.ofSeconds(30), Wovp.parseRetryAfter(" 30 "));
  }

  @Test
  public void testDefaultWithoutHeader() {
    assertEquals(Duration.ofMinutes(10), Wovp.parseRetryAfter(null));
    assertEquals(Duration.ofMinutes(10), Wovp.parseRetryAfter(""));
    assertEquals(Duration.ofMinutes(10), Wovp.parseRetryAfter("0"));
    assertEquals(Duration.ofMinutes(10), Wovp.parseRetryAfter("soon"));
  }

  @Test
  public void testMaximum() {
    assertEquals(Duration.ofHours(1), Wovp.parseRetryAfter("86400"));
  }

  @Test
  public void testHttpDate() {
    String date = ZonedDateTime.now(ZoneOffset.UTC).plusMinutes(5).format(DateTimeFormatter.RFC_1123_DATE_TIME);
    Duration duration = Wovp.parseRetryAfter(date);
    assertTrue(duration.compareTo(Duration.ofMinutes(4)) > 0 && duration.compareTo(Duration.ofMinutes(5)) <= 0, duration.toString());
  }
}
