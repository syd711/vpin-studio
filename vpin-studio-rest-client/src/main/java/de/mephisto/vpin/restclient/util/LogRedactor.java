package de.mephisto.vpin.restclient.util;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Removes private values from the lines of log files before these are sent with a bug report: the known secrets of the
 * settings, everything that looks like a credential, email addresses and the user names of paths.
 */
public class LogRedactor {
  public static final String MASK = "***";

  /** Shorter secrets are regular words too often, e.g. "pinball". Masking them would make the logs unreadable. */
  private static final int MIN_SECRET_LENGTH = 8;

  private record Rule(Pattern pattern, String replacement) {
  }

  /** Lookbehinds and possessive quantifiers keep the rules linear, log lines can contain megabytes of JSON or base64 */
  private static final List<Rule> RULES = List.of(
      // the URL is the credential
      new Rule(Pattern.compile("(?i)(https?://[^\\s\"']*/api/(?:v\\d+/)?webhooks/)[^\\s\"'<>:]+"), "$1" + MASK),
      // http://user:password@host
      new Rule(Pattern.compile("(://)[^/\\s:@\"']+:[^/\\s@\"']+@"), "$1" + MASK + "@"),
      new Rule(Pattern.compile("(?i)\\b(Bearer|Basic|Bot)\\s+[A-Za-z0-9._~+/=-]{16,}"), "$1 " + MASK),
      // password=x, "apiKey": "x", VPin-Token: x, &access_token=x
      new Rule(Pattern.compile("(?i)((?:password|passwd|secret|token|api[_-]?key|credentials?|authorization)[\"']?\\s*[=:]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;&\"'}\\])]+)"), "$1" + MASK),
      // cookies: the warning of Tomcat about invalid ones and headers, unquoted values end with the line
      new Rule(Pattern.compile("(?i)(cookie header was received \\[).*+"), "$1" + MASK),
      new Rule(Pattern.compile("(?i)(\\bcookie[\"']?\\s*[=:]\\s*)(?:\"[^\"]*\"|'[^']*'|.++)"), "$1" + MASK),
      // Discord bot tokens and JSON web tokens
      new Rule(Pattern.compile("(?<![A-Za-z0-9_-])[A-Za-z0-9_-]{20,}+\\.[A-Za-z0-9_-]{6,}+\\.[A-Za-z0-9_-]{20,}\\b"), MASK),
      // cabinet ids of VPin Mania
      new Rule(Pattern.compile("\\b[0-9a-fA-F]{32}\\b"), MASK),
      new Rule(Pattern.compile("(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]++@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}\\b"), MASK),
      // C:\Users\name\…, /home/name/…, /Users/name/…, also with the escaped separators of JSON
      new Rule(Pattern.compile("([\\\\/]+(?:Users|home)[\\\\/]+)(?!Public\\b)(?:[^\\\\/\"'\\r\\n:*?<>|]{1,64}(?=[\\\\/])|[^\\\\/\\s\"',;:)\\]]+)"), "$1" + MASK)
  );

  private final List<String> secrets;

  public LogRedactor(@NonNull Collection<String> secrets) {
    // longest first: a secret can be part of another one
    this.secrets = secrets.stream()
        .filter(secret -> StringUtils.trimToEmpty(secret).length() >= MIN_SECRET_LENGTH)
        .distinct()
        .sorted(Comparator.comparingInt(String::length).reversed())
        .toList();
  }

  @NonNull
  public String redact(@NonNull String line) {
    String result = line;
    for (String secret : secrets) {
      result = result.replace(secret, MASK);
    }
    for (Rule rule : RULES) {
      result = rule.pattern().matcher(result).replaceAll(rule.replacement());
    }
    return result;
  }
}
