package de.mephisto.vpin.server.exporter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ExporterResourceTest {

  @Mock
  private TableExporterService tableExporterService;

  @Mock
  private HighscoreExportService highscoreExportService;

  @Mock
  private BackglassExportService backglassExportService;

  @Mock
  private MediaExportService mediaExportService;

  @InjectMocks
  private ExporterResource resource;

  private void table() throws Exception {
    ExportTable table = new ExportTable(List.of("a", "b"));
    table.addRow(List.of("Ä", "2"));
    when(highscoreExportService.exportTable(any())).thenReturn(table);
    lenient().when(highscoreExportService.getName()).thenReturn("highscores");
  }

  @Test
  void download_isUtf8CsvWithBom() throws Exception {
    table();

    ResponseEntity<byte[]> response = resource.exportScores(Map.of());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getContentType().toString()).startsWith("text/csv");
    assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("highscores.csv");
    byte[] body = response.getBody();
    assertThat(body[0]).isEqualTo((byte) 0xEF);
    assertThat(new String(body, 3, body.length - 3, StandardCharsets.UTF_8)).isEqualTo("a;b\r\nÄ;2\r\n");
  }

  @Test
  void plain_hasNoBomAndNoAttachment() throws Exception {
    table();

    ResponseEntity<byte[]> response = resource.exportScoresPlain(Map.of());

    assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).isNull();
    assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).startsWith("a;b");
  }

  @Test
  void html_download() throws Exception {
    table();

    ResponseEntity<byte[]> response = resource.exportScores(Map.of("filetype", "html"));

    assertThat(response.getHeaders().getContentType().toString()).startsWith("text/html");
    assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("highscores.html");
    assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).contains("<td>Ä</td>");
  }

  @Test
  void filepath_isRejected() throws Exception {
    ResponseEntity<byte[]> response = resource.exportTables(Map.of("filepath", "C:/Windows/evil.bat"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    verify(tableExporterService, never()).exportTable(any());
  }

  @Test
  void unknownFiletype_isRejected() throws Exception {
    ResponseEntity<byte[]> response = resource.exportTables(Map.of("filetype", "bat\"; x"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    verify(tableExporterService, never()).exportTable(any());
  }

  @Test
  void invalidOption_isBadRequest() throws Exception {
    ResponseEntity<byte[]> response = resource.exportScores(Map.of("quote", "ab"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void failure_isServerError() throws Exception {
    when(highscoreExportService.exportTable(any())).thenThrow(new IllegalStateException("boom"));
    when(highscoreExportService.getName()).thenReturn("highscores");

    ResponseEntity<byte[]> response = resource.exportScores(Map.of());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).contains("boom");
  }
}
