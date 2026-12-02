package de.mephisto.vpin.connectors.discord;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiscordMessageSplitterTest {

  @Test
  void shortMessage_isNotSplit() {
    assertEquals(List.of("hello"), DiscordMessageSplitter.split("hello"));
  }

  @Test
  void nullOrEmpty_returnsNoChunks() {
    assertTrue(DiscordMessageSplitter.split(null).isEmpty());
    assertTrue(DiscordMessageSplitter.split("").isEmpty());
  }

  @Test
  void longMessage_isSplitAtLineBreaks() {
    StringBuilder builder = new StringBuilder();
    for (int i = 0; i < 100; i++) {
      builder.append("line ").append(i).append(" ").append("x".repeat(40)).append("\n");
    }
    List<String> parts = DiscordMessageSplitter.split(builder.toString(), 500);
    assertTrue(parts.size() > 1);
    for (String part : parts) {
      assertTrue(part.length() <= 500, "chunk too long: " + part.length());
    }
    assertEquals(builder.toString(), String.join("", parts));
  }

  @Test
  void openCodeBlock_isClosedAndReopened() {
    StringBuilder builder = new StringBuilder("```\n");
    for (int i = 0; i < 100; i++) {
      builder.append("#").append(i).append("  ABC  ").append("1".repeat(30)).append("\n");
    }
    builder.append("```");
    List<String> parts = DiscordMessageSplitter.split(builder.toString(), 400);
    assertTrue(parts.size() > 1);
    for (String part : parts) {
      assertTrue(part.length() <= 400);
      assertTrue(part.startsWith("```"), part);
      assertTrue(part.endsWith("```"), part);
    }
  }

  @Test
  void overlongLine_isHardWrapped() {
    String text = "y".repeat(5000);
    List<String> parts = DiscordMessageSplitter.split(text);
    assertEquals(3, parts.size());
    parts.forEach(p -> assertTrue(p.length() <= DiscordMessageSplitter.MAX_MESSAGE_LENGTH));
    assertEquals(text, String.join("", parts));
  }

  @Test
  void truncate_returnsFirstChunk() {
    String text = "a\n".repeat(3000);
    String truncated = DiscordMessageSplitter.truncate(text, 100);
    assertTrue(truncated.length() <= 100);
    assertEquals("short", DiscordMessageSplitter.truncate("short", 100));
  }
}
