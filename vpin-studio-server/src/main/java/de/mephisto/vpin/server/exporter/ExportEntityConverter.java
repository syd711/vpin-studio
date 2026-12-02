package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.games.GameEmulator;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.lang.reflect.Array;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Converts a bean property value into a single line export cell.
 */
public class ExportEntityConverter {

  private static final String LIST_SEPARATOR = ", ";

  public static String convert(@Nullable Object property) {
    return singleLine(toText(property));
  }

  private static String toText(@Nullable Object property) {
    if (property == null) {
      return "";
    }
    if (property instanceof File f) {
      return String.valueOf(f.exists());
    }
    if (property instanceof ValidationState s) {
      return String.valueOf(s.getCode());
    }
    if (property instanceof OffsetDateTime d) {
      return DateUtil.formatDateTime(d);
    }
    if (property instanceof Instant d) {
      return DateUtil.formatDateTime(d);
    }
    if (property instanceof Date d) {
      return DateUtil.formatDateTime(d);
    }
    if (property instanceof GameEmulator e) {
      return String.valueOf(e.getName());
    }
    if (property instanceof Enum<?> e) {
      return e.name();
    }
    if (property instanceof Collection<?> c) {
      return join(c);
    }
    if (property instanceof Map<?, ?> m) {
      return join(m.entrySet());
    }
    if (property.getClass().isArray()) {
      List<Object> values = new ArrayList<>();
      for (int i = 0; i < Array.getLength(property); i++) {
        values.add(Array.get(property, i));
      }
      return join(values);
    }
    return String.valueOf(property);
  }

  private static String join(Collection<?> values) {
    List<String> texts = new ArrayList<>(values.size());
    for (Object value : values) {
      texts.add(toText(value));
    }
    return String.join(LIST_SEPARATOR, texts);
  }

  private static String singleLine(String value) {
    return value.replace("\r\n", " ").replace('\n', ' ').replace("\r", "").replace("\t", " ");
  }
}
