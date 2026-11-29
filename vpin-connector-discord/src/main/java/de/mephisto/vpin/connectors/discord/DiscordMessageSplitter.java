package de.mephisto.vpin.connectors.discord;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits text into chunks that fit into a Discord message.
 * Discord rejects message content longer than 2000 characters (embed descriptions: 4096).
 * The text is split at line breaks; a code block that is open at a split point is closed at the end of the chunk
 * and reopened at the start of the next one, so every chunk renders on its own.
 */
public final class DiscordMessageSplitter {
  public static final int MAX_MESSAGE_LENGTH = 2000;
  public static final int MAX_EMBED_DESCRIPTION_LENGTH = 4096;

  private static final String FENCE = "```";
  private static final String OPEN = FENCE + "\n";
  private static final String CLOSE = "\n" + FENCE;

  private DiscordMessageSplitter() {
  }

  public static List<String> split(String message) {
    return split(message, MAX_MESSAGE_LENGTH);
  }

  public static List<String> split(String message, int maxLength) {
    List<String> result = new ArrayList<>();
    if (message == null || message.isEmpty()) {
      return result;
    }
    if (message.length() <= maxLength) {
      result.add(message);
      return result;
    }

    int limit = maxLength - CLOSE.length();
    StringBuilder chunk = new StringBuilder();
    boolean inCode = false;
    for (String line : splitLines(message)) {
      for (String part : hardWrap(line, limit - OPEN.length())) {
        if (chunk.length() > 0 && chunk.length() + part.length() > limit) {
          result.add(close(chunk, inCode));
          chunk.setLength(0);
          if (inCode) {
            chunk.append(OPEN);
          }
        }
        chunk.append(part);
        if (countFences(part) % 2 == 1) {
          inCode = !inCode;
        }
      }
    }

    if (!chunk.isEmpty() && !(inCode && chunk.toString().equals(OPEN))) {
      result.add(chunk.toString());
    }
    return result;
  }

  /**
   * Returns the first chunk of the given text that fits into maxLength characters.
   */
  public static String truncate(String text, int maxLength) {
    if (text == null || text.length() <= maxLength) {
      return text;
    }
    return split(text, maxLength).getFirst();
  }

  private static String close(StringBuilder chunk, boolean inCode) {
    String value = chunk.toString();
    if (!inCode) {
      return value;
    }
    if (value.endsWith("\n")) {
      value = value.substring(0, value.length() - 1);
    }
    return value + CLOSE;
  }

  private static List<String> splitLines(String text) {
    List<String> lines = new ArrayList<>();
    int start = 0;
    int index;
    while ((index = text.indexOf('\n', start)) >= 0) {
      lines.add(text.substring(start, index + 1));
      start = index + 1;
    }
    if (start < text.length()) {
      lines.add(text.substring(start));
    }
    return lines;
  }

  private static List<String> hardWrap(String line, int maxLength) {
    List<String> parts = new ArrayList<>();
    int start = 0;
    while (line.length() - start > maxLength) {
      parts.add(line.substring(start, start + maxLength));
      start += maxLength;
    }
    parts.add(line.substring(start));
    return parts;
  }

  private static int countFences(String text) {
    int count = 0;
    int index = 0;
    while ((index = text.indexOf(FENCE, index)) >= 0) {
      count++;
      index += FENCE.length();
    }
    return count;
  }
}
