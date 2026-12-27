package de.mephisto.vpin.restclient.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class LogRedactorTest {
  private final LogRedactor redactor = new LogRedactor(List.of("my-secret-value", "my-secret-value-2", "pinball"));

  @Test
  public void testRedacted() {
    assertRedacted("Using my-secret-value-2 now", "Using *** now");
    assertRedacted("Failed to post to https://discord.com/api/webhooks/123456/abcDEF_x-y: 404", "Failed to post to https://discord.com/api/webhooks/***: 404");
    assertRedacted("GET http://joe:pass@192.168.1.5/file", "GET http://***@192.168.1.5/file");
    assertRedacted("password=hunter2, user=x", "password=***, user=x");
    assertRedacted("{\"apiKey\": \"abc def\", \"name\": \"x\"}", "{\"apiKey\": ***, \"name\": \"x\"}");
    assertRedacted("url?access_token=abc&x=1", "url?access_token=***&x=1");
    assertRedacted("Cookie - A cookie header was received [state={\"a\":[1],\"b\":\"xyz\"};] that contained an invalid cookie.", "Cookie - A cookie header was received [***");
    assertRedacted("Set-Cookie: session=abc; Path=/", "Set-Cookie: ***");
    assertRedacted("{\"cookie\": \"a=b; c=d\", \"name\": \"x\"}", "{\"cookie\": ***, \"name\": \"x\"}");
    assertRedacted("Mail from joe.doe@example.com received", "Mail from *** received");
    assertRedacted("cabinet/1e9a1e9a1e9a1e9a1e9a1e9a1e9a1e9a/scores", "cabinet/***/scores");
    assertRedacted("C:\\Users\\Joe Doe\\AppData\\x.ini", "C:\\Users\\***\\AppData\\x.ini");
    assertRedacted("\"C:\\\\Users\\\\joe\\\\x.ini\"", "\"C:\\\\Users\\\\***\\\\x.ini\"");
    assertRedacted("/home/joe/.vpinball/x.ini", "/home/***/.vpinball/x.ini");
    assertRedacted("Folder C:\\Users\\joe not found", "Folder C:\\Users\\*** not found");
  }

  private void assertRedacted(String line, String expected) {
    assertEquals(expected, redactor.redact(line));
  }

  @Test
  public void testUnchanged() {
    assertUnchanged("27-12 10:00:00.123 INFO  [main] d.m.v.s.g.GameService - Loaded pinball table \"Twister (Sega 1996).vpx\"");
    assertUnchanged("at de.mephisto.vpin.server.games.GameService.getGame(GameService.java:292)");
    assertUnchanged("C:\\Visual Pinball\\Tables\\x.vpx, VPX 10.9.0.2051, 192.168.1.5");
    assertUnchanged("C:\\Users\\Public\\Documents\\x.ini");
    assertUnchanged("Token not found");
  }

  private void assertUnchanged(String line) {
    assertRedacted(line, line);
  }

  /** a single log line can contain a whole JSON response or a base64 image */
  @Test
  public void testLongLines() {
    for (String part : List.of("a", "a-", "a.", "a/", "ab:", "cookie ", "cookie:")) {
      String line = part.repeat(500_000);
      assertTimeoutPreemptively(Duration.ofSeconds(5), () -> redactor.redact(line), part);
    }
  }
}
