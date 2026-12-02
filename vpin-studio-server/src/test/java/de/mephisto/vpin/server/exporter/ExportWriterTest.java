package de.mephisto.vpin.server.exporter;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class ExportWriterTest {

  private static ExportTable table() {
    ExportTable table = new ExportTable(List.of("name", "path", "comment"));
    table.addRow(List.of("a;b", "C:\\Tables\\foo.vpx", "say \"hi\""));
    table.addRow(List.of("short"));
    return table;
  }

  @Test
  void toCsv_defaults_isRfc4180() throws Exception {
    String csv = ExportWriter.toCsv(table(), ExportOptions.parse(new HashMap<>()));

    assertThat(csv).startsWith("name;path;comment\r\n");
    assertThat(csv).contains("\"a;b\";C:\\Tables\\foo.vpx;\"say \"\"hi\"\"\"\r\n");
    assertThat(csv).contains("short;;\r\n");
    assertThat(csv).doesNotContain("\\\\");
  }

  @Test
  void toCsv_roundTripsWithCustomDelimiter() throws Exception {
    Map<String, String> query = new HashMap<>();
    query.put("delimiter", "|");
    String csv = ExportWriter.toCsv(table(), ExportOptions.parse(query));

    try (CSVParser parser = CSVParser.parse(new StringReader(csv),
        CSVFormat.DEFAULT.builder().setDelimiter('|').setHeader().setSkipHeaderRecord(true).get())) {
      List<CSVRecord> records = parser.getRecords();
      assertThat(parser.getHeaderNames()).containsExactly("name", "path", "comment");
      assertThat(records).hasSize(2);
      assertThat(records.get(0).toList()).containsExactly("a;b", "C:\\Tables\\foo.vpx", "say \"hi\"");
      assertThat(records.get(1).toList()).containsExactly("short", "", "");
    }
  }

  @Test
  void toCsv_withoutQuote_escapesSpecialCharacters() throws Exception {
    Map<String, String> query = new HashMap<>();
    query.put("quote", "");
    String csv = ExportWriter.toCsv(table(), ExportOptions.parse(query));

    assertThat(csv).contains("a\\;b");
  }

  @Test
  void toHtml_isSelfContainedAndEscaped() {
    ExportTable table = new ExportTable(List.of("<b>"));
    table.addRow(List.of("x & \"y\""));

    String html = ExportWriter.toHtml(table, "tables");

    assertThat(html).contains("<th>&lt;b&gt;</th>");
    assertThat(html).contains("<td>x &amp; &quot;y&quot;</td>");
    assertThat(html).doesNotContain("http://").doesNotContain("https://");
    assertThat(html).contains("\\uFEFF");
  }

  @Test
  void exportTable_rejectsTooLongRows() {
    ExportTable table = new ExportTable(List.of("a"));
    assertThatThrownBy(() -> table.addRow(List.of("1", "2"))).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void options_rejectInvalidValues() {
    assertThatThrownBy(() -> ExportOptions.parse(Map.of("quote", "ab"))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ExportOptions.parse(Map.of("delimiter", "\""))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ExportOptions.parse(Map.of("escape", "\""))).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void options_parseIds() {
    ExportOptions options = ExportOptions.parse(Map.of("gameId", "1, 2,x", "emulatorId", "3"));
    assertThat(options.gameIds()).containsExactly(1, 2);
    assertThat(options.emulatorIds()).containsExactly(3);
    assertThat(options.escape()).isNull();
    assertThat(options.quote()).isEqualTo('"');
  }

  @Test
  void converter_handlesCollectionsArraysAndLineBreaks() {
    assertThat(ExportEntityConverter.convert(List.of("a", "b"))).isEqualTo("a, b");
    assertThat(ExportEntityConverter.convert(new String[]{"x", "y"})).isEqualTo("x, y");
    assertThat(ExportEntityConverter.convert("line1\r\nline2\tx")).isEqualTo("line1 line2 x");
    assertThat(ExportEntityConverter.convert(null)).isEmpty();
    assertThat(ExportEntityConverter.convert(Thread.State.NEW)).isEqualTo("NEW");
  }
}
