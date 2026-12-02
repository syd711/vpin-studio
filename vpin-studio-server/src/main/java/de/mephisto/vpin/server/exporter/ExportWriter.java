package de.mephisto.vpin.server.exporter;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.QuoteMode;
import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.util.List;

/**
 * Writes an {@link ExportTable} as CSV or as a self-contained HTML page.
 */
public class ExportWriter {

  @NonNull
  public static String toCsv(@NonNull ExportTable table, @NonNull ExportOptions options) throws IOException {
    CSVFormat.Builder builder = CSVFormat.DEFAULT.builder()
        .setHeader(table.getHeaders().toArray(new String[0]))
        .setDelimiter(options.delimiter())
        .setQuote(options.quote())
        .setEscape(options.escape())
        .setRecordSeparator("\r\n");
    if (options.quote() == null) {
      // without quote character every special character must be escaped, which requires an escape character
      builder.setQuoteMode(QuoteMode.NONE);
      if (options.escape() == null) {
        builder.setEscape('\\');
      }
    }

    StringBuilder out = new StringBuilder();
    try (CSVPrinter printer = builder.get().print(out)) {
      for (List<String> row : table.getRows()) {
        printer.printRecord(row);
      }
    }
    return out.toString();
  }

  /**
   * A page that works offline: table sorting, filtering, column toggles and a CSV download are done by an inline
   * script, no external resources are loaded.
   */
  @NonNull
  public static String toHtml(@NonNull ExportTable table, @NonNull String title) {
    StringBuilder html = new StringBuilder(32_000);
    html.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n");
    html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n");
    html.append("<title>").append(escapeHtml(title)).append("</title>\n");
    html.append("<style>\n")
        .append("body{font-family:system-ui,sans-serif;font-size:13px;margin:12px;color:#222;background:#fff}\n")
        .append(".bar{display:flex;gap:8px;align-items:center;margin-bottom:8px;flex-wrap:wrap}\n")
        .append(".bar input{padding:4px 6px;min-width:240px}\n")
        .append("details{position:relative}details div{position:absolute;z-index:2;background:#fff;border:1px solid #ccc;padding:6px;max-height:60vh;overflow:auto;white-space:nowrap}\n")
        .append(".wrap{overflow:auto;max-height:calc(100vh - 80px)}\n")
        .append("table{border-collapse:collapse;white-space:nowrap}\n")
        .append("th{position:sticky;top:0;background:#f2f2f2;cursor:pointer;user-select:none}\n")
        .append("td,th{padding:4px 6px;border:1px solid #ddd;text-align:left}\n")
        .append("tbody tr:nth-child(even){background:#fafafa}\n")
        .append("th.asc::after{content:' \\25B2'}th.desc::after{content:' \\25BC'}\n")
        .append(".hidden{display:none}\n")
        .append("</style>\n</head>\n<body>\n");

    html.append("<div class=\"bar\"><input id=\"filter\" type=\"search\" placeholder=\"Filter\">")
        .append("<span id=\"count\"></span>")
        .append("<details><summary>Columns</summary><div id=\"columns\"></div></details>")
        .append("<button id=\"csv\" type=\"button\">Download CSV</button></div>\n");

    html.append("<div class=\"wrap\"><table id=\"data\">\n<thead><tr>");
    for (String header : table.getHeaders()) {
      html.append("<th>").append(escapeHtml(header)).append("</th>");
    }
    html.append("</tr></thead>\n<tbody>\n");
    for (List<String> row : table.getRows()) {
      html.append("<tr>");
      for (String cell : row) {
        html.append("<td>").append(escapeHtml(cell)).append("</td>");
      }
      html.append("</tr>\n");
    }
    html.append("</tbody>\n</table></div>\n");

    html.append("<script>\n").append(SCRIPT).append("</script>\n");
    html.append("</body>\n</html>\n");
    return html.toString();
  }

  private static final String SCRIPT = """
      (function () {
        const table = document.getElementById('data');
        const headers = Array.from(table.tHead.rows[0].cells);
        const body = table.tBodies[0];
        const rows = Array.from(body.rows);
        const count = document.getElementById('count');
        const filter = document.getElementById('filter');
        const hidden = new Set();

        function visibleRows() { return rows.filter(r => !r.classList.contains('hidden')); }
        function updateCount() { count.textContent = visibleRows().length + ' / ' + rows.length; }

        filter.addEventListener('input', () => {
          const term = filter.value.toLowerCase();
          rows.forEach(r => r.classList.toggle('hidden', term !== '' && !r.textContent.toLowerCase().includes(term)));
          updateCount();
        });

        headers.forEach((th, index) => {
          th.addEventListener('click', () => {
            const asc = !th.classList.contains('asc');
            headers.forEach(h => h.classList.remove('asc', 'desc'));
            th.classList.add(asc ? 'asc' : 'desc');
            const collator = new Intl.Collator(undefined, {numeric: true, sensitivity: 'base'});
            rows.sort((a, b) => {
              const x = a.cells[index].textContent, y = b.cells[index].textContent;
              const nx = Number(x), ny = Number(y);
              const result = (x !== '' && y !== '' && !isNaN(nx) && !isNaN(ny)) ? nx - ny : collator.compare(x, y);
              return asc ? result : -result;
            });
            rows.forEach(r => body.appendChild(r));
          });

          const label = document.createElement('label');
          const box = document.createElement('input');
          box.type = 'checkbox';
          box.checked = true;
          box.addEventListener('change', () => {
            if (box.checked) { hidden.delete(index); } else { hidden.add(index); }
            [table.tHead.rows[0], ...rows].forEach(r => r.cells[index].classList.toggle('hidden', !box.checked));
          });
          label.append(box, ' ' + th.textContent);
          document.getElementById('columns').append(label, document.createElement('br'));
        });

        document.getElementById('csv').addEventListener('click', () => {
          const quote = v => '"' + v.replace(/"/g, '""') + '"';
          const line = cells => cells.filter((c, i) => !hidden.has(i)).map(c => quote(c.textContent)).join(';');
          const lines = [line(headers), ...visibleRows().map(r => line(Array.from(r.cells)))];
          const blob = new Blob(['\\uFEFF' + lines.join('\\r\\n')], {type: 'text/csv;charset=utf-8'});
          const a = document.createElement('a');
          a.href = URL.createObjectURL(blob);
          a.download = (document.title || 'export') + '.csv';
          a.click();
          URL.revokeObjectURL(a.href);
        });

        updateCount();
      })();
      """;

  @NonNull
  static String escapeHtml(String s) {
    if (s == null) {
      return "";
    }
    StringBuilder out = new StringBuilder(s.length() + 16);
    for (char c : s.toCharArray()) {
      switch (c) {
        case '&' -> out.append("&amp;");
        case '<' -> out.append("&lt;");
        case '>' -> out.append("&gt;");
        case '"' -> out.append("&quot;");
        case '\'' -> out.append("&#39;");
        default -> out.append(c);
      }
    }
    return out.toString();
  }
}
