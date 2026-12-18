package de.mephisto.vpin.popper;

import java.nio.charset.StandardCharsets;

public class UrlEncoder {
  public static String encodeUrlPath(String pathSegment) {
    final StringBuilder sb = new StringBuilder();

    for (int i = 0; i < pathSegment.length(); i++) {
      final char c = pathSegment.charAt(i);

      if (((c >= 'A') && (c <= 'Z')) || ((c >= 'a') && (c <= 'z')) || ((c >= '0') && (c <= '9'))
          || (c == '-') || (c == '.') || (c == '_') || (c == '~')) {
        sb.append(c);
      } else {
        final byte[] bytes = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
          sb.append('%') //
              .append(Integer.toHexString((b >> 4) & 0xf)) //
              .append(Integer.toHexString(b & 0xf));
        }
      }
    }

    return sb.toString();
  }
}
