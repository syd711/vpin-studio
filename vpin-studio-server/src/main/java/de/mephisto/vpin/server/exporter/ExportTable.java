package de.mephisto.vpin.server.exporter;

import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The result of an export: a header row and data rows that always have exactly one cell per header.
 */
public class ExportTable {

  private final List<String> headers;
  private final List<List<String>> rows = new ArrayList<>();

  public ExportTable(@NonNull List<String> headers) {
    this.headers = List.copyOf(headers);
  }

  /**
   * Adds a row. Missing trailing cells are filled with empty values.
   *
   * @throws IllegalArgumentException when the row has more cells than there are headers
   */
  public void addRow(@NonNull List<String> cells) {
    if (cells.size() > headers.size()) {
      throw new IllegalArgumentException("Row has " + cells.size() + " cells, but there are only " + headers.size() + " headers.");
    }
    List<String> row = new ArrayList<>(headers.size());
    for (String cell : cells) {
      row.add(cell != null ? cell : "");
    }
    while (row.size() < headers.size()) {
      row.add("");
    }
    rows.add(Collections.unmodifiableList(row));
  }

  @NonNull
  public List<String> getHeaders() {
    return headers;
  }

  @NonNull
  public List<List<String>> getRows() {
    return Collections.unmodifiableList(rows);
  }
}
