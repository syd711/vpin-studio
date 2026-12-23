package de.mephisto.vpin.ui.dropins;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Sort order of the drop-in files, stored as e.g. "DATE:desc" in the local settings.
 */
public record DropInSort(@NonNull Field field, boolean ascending) {

  public enum Field {
    NAME, DATE, SIZE
  }

  public static final DropInSort DEFAULT = new DropInSort(Field.DATE, false);

  private record Entry(File file, String name, long date, long size) {
  }

  /**
   * The order after a click on the given field: flips the direction of the active field,
   * another field starts with A-Z, newest or largest first.
   */
  @NonNull
  public DropInSort select(@NonNull Field selected) {
    if (selected == field) {
      return new DropInSort(field, !ascending);
    }
    return new DropInSort(selected, selected == Field.NAME);
  }

  @NonNull
  public List<File> sort(@NonNull List<File> files) {
    // read the attributes only once: they change while a download is running, which would break the comparator contract
    List<Entry> entries = new ArrayList<>();
    for (File file : files) {
      entries.add(new Entry(file, file.getName(), file.lastModified(), file.length()));
    }

    Comparator<Entry> byName = Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER);
    Comparator<Entry> comparator = switch (field) {
      case NAME -> byName;
      case DATE -> Comparator.comparingLong(Entry::date);
      case SIZE -> Comparator.comparingLong(Entry::size);
    };
    if (!ascending) {
      comparator = comparator.reversed();
    }
    entries.sort(comparator.thenComparing(byName));
    return entries.stream().map(Entry::file).toList();
  }

  @NonNull
  public String toSetting() {
    return field.name() + ":" + (ascending ? "asc" : "desc");
  }

  @NonNull
  public static DropInSort fromSetting(@Nullable String value) {
    if (value != null) {
      for (Field field : Field.values()) {
        for (boolean ascending : new boolean[]{true, false}) {
          DropInSort sort = new DropInSort(field, ascending);
          if (sort.toSetting().equals(value.trim())) {
            return sort;
          }
        }
      }
    }
    return DEFAULT;
  }
}
