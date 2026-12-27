package de.mephisto.vpin.server.support;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "support")
public class SupportResource {
  private final static Logger LOG = LoggerFactory.getLogger(SupportResource.class);

  @Autowired
  private SupportService supportService;

  /**
   * The redacted log files of the cabinet for a bug report. The Studio adds its own files and sends the report.
   */
  @GetMapping("/report/{gameId}")
  public void getReportFiles(@PathVariable("gameId") int gameId, HttpServletResponse response) throws IOException {
    LOG.info("Collecting the files for a bug report (table {}).", gameId);
    response.setContentType("application/zip");
    supportService.writeReportFiles(response.getOutputStream(), gameId);
  }
}
