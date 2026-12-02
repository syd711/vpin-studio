package de.mephisto.vpin.server.exporter;

import de.mephisto.vpin.server.util.ServerMessages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

/**
 * CSV/HTML exports of the tables, highscores, backglasses and media.
 * <p>
 * {@code GET /export/<type>} returns a download, {@code GET /export/<type>/plain} returns the export inline (no BOM).
 * Parameters: "filetype" (csv or html), "delimiter", "quote", "escape", "emulatorId", "gameId" (comma separated ids)
 * and the exporter specific ones.
 * <p>
 * The former parameter "filepath" (write the export to a file on the server) was removed: it allowed any web page or
 * LAN host to overwrite files on the cabinet.
 */
@RestController
@RequestMapping(API_SEGMENT + "export")
public class ExporterResource {
  private final static Logger LOG = LoggerFactory.getLogger(ExporterResource.class);

  static final String PARAM_FILETYPE = "filetype";
  static final String PARAM_FILEPATH = "filepath";
  static final String FILETYPE_CSV = "csv";
  static final String FILETYPE_HTML = "html";

  private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

  @Autowired
  private TableExporterService tableExporterService;

  @Autowired
  private HighscoreExportService highscoreExportService;

  @Autowired
  private BackglassExportService backglassExportService;

  @Autowired
  private MediaExportService mediaExportService;

  @GetMapping("/tables")
  public ResponseEntity<byte[]> exportTables(@RequestParam Map<String, String> query) {
    return export(tableExporterService, query, true);
  }

  @GetMapping("/tables/plain")
  public ResponseEntity<byte[]> exportTablesPlain(@RequestParam Map<String, String> query) {
    return export(tableExporterService, query, false);
  }

  @GetMapping("/highscores")
  public ResponseEntity<byte[]> exportScores(@RequestParam Map<String, String> query) {
    return export(highscoreExportService, query, true);
  }

  @GetMapping("/highscores/plain")
  public ResponseEntity<byte[]> exportScoresPlain(@RequestParam Map<String, String> query) {
    return export(highscoreExportService, query, false);
  }

  @GetMapping("/backglasses")
  public ResponseEntity<byte[]> exportBackglasses(@RequestParam Map<String, String> query) {
    return export(backglassExportService, query, true);
  }

  @GetMapping("/backglasses/plain")
  public ResponseEntity<byte[]> exportBackglassesPlain(@RequestParam Map<String, String> query) {
    return export(backglassExportService, query, false);
  }

  @GetMapping("/media")
  public ResponseEntity<byte[]> exportMedia(@RequestParam Map<String, String> query) {
    return export(mediaExportService, query, true);
  }

  @GetMapping("/media/plain")
  public ResponseEntity<byte[]> exportMediaPlain(@RequestParam Map<String, String> query) {
    return export(mediaExportService, query, false);
  }

  ResponseEntity<byte[]> export(ExporterService service, Map<String, String> query, boolean download) {
    if (query.containsKey(PARAM_FILEPATH)) {
      return error(HttpStatus.BAD_REQUEST, ServerMessages.msg("export.error.filepath", PARAM_FILEPATH));
    }
    String filetype = query.getOrDefault(PARAM_FILETYPE, FILETYPE_CSV).toLowerCase();
    if (!FILETYPE_CSV.equals(filetype) && !FILETYPE_HTML.equals(filetype)) {
      return error(HttpStatus.BAD_REQUEST, ServerMessages.msg("export.error.invalid_option", PARAM_FILETYPE + "=" + filetype));
    }

    try {
      ExportOptions options = ExportOptions.parse(query);
      ExportTable table = service.exportTable(options);

      boolean html = FILETYPE_HTML.equals(filetype);
      String content = html ? ExportWriter.toHtml(table, service.getName()) : ExportWriter.toCsv(table, options);

      ByteArrayOutputStream out = new ByteArrayOutputStream();
      if (download && !html) {
        // Excel only detects UTF-8 in a CSV file with BOM
        out.write(UTF8_BOM);
      }
      out.write(content.getBytes(StandardCharsets.UTF_8));

      MediaType mediaType = html ? new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8)
          : new MediaType("text", "csv", StandardCharsets.UTF_8);
      ResponseEntity.BodyBuilder response = ResponseEntity.ok().contentType(mediaType);
      if (download) {
        ContentDisposition disposition = ContentDisposition.attachment().filename(service.getName() + "." + filetype).build();
        response.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
      }
      return response.body(out.toByteArray());
    }
    catch (IllegalArgumentException e) {
      return error(HttpStatus.BAD_REQUEST, ServerMessages.msg("export.error.invalid_option", e.getMessage()));
    }
    catch (Exception e) {
      LOG.error("Export of {} failed: {}", service.getName(), e.getMessage(), e);
      return error(HttpStatus.INTERNAL_SERVER_ERROR, ServerMessages.msg("export.error.failed", e.getMessage()));
    }
  }

  private static ResponseEntity<byte[]> error(HttpStatus status, String message) {
    return ResponseEntity.status(status)
        .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
        .body(message.getBytes(StandardCharsets.UTF_8));
  }
}
