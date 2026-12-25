package de.mephisto.vpin.server.recorder;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.restclient.recorder.RecordingDataSummary;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.RequestUtil;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.util.List;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

/**
 *
 */
@RestController
@RequestMapping(API_SEGMENT + "recorder")
public class RecorderResource {
  private final static Logger LOG = LoggerFactory.getLogger(RecorderResource.class);

  @Autowired
  private RecorderService recorderService;

  @Autowired
  private ScreenshotService screenshotService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private PreferencesService preferencesService;

  @GetMapping("/screens")
  public List<FrontendPlayerDisplay> getRecordingScreens() {
    return recorderService.getRecordingScreens();
  }

  @GetMapping("/recording")
  public JobDescriptor isRecording() {
    return recorderService.isRecording();
  }

  /**
   * true while ffmpeg is capturing, previews are delivered before, e.g. while the table is launched
   */
  @GetMapping("/capturing")
  public boolean isCapturing() {
    return recorderService.isCapturing();
  }

  @GetMapping("/preview/{screen}")
  public ResponseEntity<byte[]> preview(@PathVariable("screen") VPinScreen screen) throws Exception {
    if (recorderService.isCapturing()) {
      // screen captures compete with ffmpeg and the emulator and could cause dropped frames, the client keeps the last preview
      return ResponseEntity.noContent().build();
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    recorderService.refreshPreview(out, screen);
    return RequestUtil.serializeImage(out.toByteArray(), screen.name() + ".jpg");
  }

  @GetMapping("/previewmonitor/{monitorId}")
  public ResponseEntity<byte[]> preview(@PathVariable("monitorId") int monitorId) throws Exception {
    if (recorderService.isCapturing()) {
      return ResponseEntity.noContent().build();
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    recorderService.refreshPreview(out, monitorId);
    return RequestUtil.serializeImage(out.toByteArray(), "monitor-" + monitorId + ".jpg");
  }

  @PostMapping("/start")
  public JobDescriptor startRecording(@RequestBody RecordingDataSummary recordingData) {
    return recorderService.startRecording(recordingData);
  }

  @GetMapping("/stop/{jobId}")
  public boolean stopRecording(@PathVariable("jobId") String uuid) {
    return recorderService.stopRecording(uuid);
  }

  @GetMapping("/screenshots")
  public void takeScreenshots(@RequestParam(value = "monitors", defaultValue = "false") boolean monitors, HttpServletResponse response) {
    if (recorderService.isCapturing()) {
      // see preview
      throw new ResponseStatusException(HttpStatus.CONFLICT, "No screenshots are taken while the screens are recorded.");
    }
    InputStream in = null;
    OutputStream out = null;
    File target = null;
    try {
      target = File.createTempFile("vpin-studio-screenshots", ".zip");
      LOG.info("Created temporary screenshot archive {}", target.getAbsolutePath());
      screenshotService.takeScreenshots(target, monitors);

      in = new FileInputStream(target);
      out = response.getOutputStream();
      IOUtils.copy(in, out);
      response.flushBuffer();

      LOG.info("Finished exporting screenshots.");
    }
    catch (IOException ex) {
      LOG.info("Error writing screenshots: {}", ex.getLocalizedMessage(), ex);
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "IOError writing screenshots file to output stream");
    }
    finally {
      try {
        if (in != null) {
          in.close();
        }
        if (out != null) {
          out.close();
        }
      }
      catch (IOException e) {
        LOG.error("Error closing streams: {}", e.getMessage(), e);
      }
      if (target != null && target.exists() && !target.delete()) {
        LOG.warn("Failed to delete temporary screenshot archive {}", target.getAbsolutePath());
      }
    }
  }

  @GetMapping("/screenshot")
  public String takeScreenshot() {
    boolean rotate = systemService.isPrimaryMonitorRotated();
    return screenshotService.screenshot(rotate);
  }

  /**
   * Use from the pause menu
   * @return
   */
  @GetMapping("/scorescreenshot")
  public String takeScoreScreenshot() {
    PauseMenuSettings pauseMenuSettings = preferencesService.getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);
    boolean rotate = pauseMenuSettings.getRotation() != 0;
    return screenshotService.screenshot(rotate);
  }

  @GetMapping("/screenshot/{uuid}")
  public void getScreenshot(@PathVariable("uuid") String uuid, HttpServletResponse response) {
    InputStream in = null;
    OutputStream out = null;
    try {
      LOG.info("Creating summary screenshot...");
      out = response.getOutputStream();

      if (uuid != null && uuid.equalsIgnoreCase("latest")) {
        uuid = null;
      }
      File screenshotFile = screenshotService.getScreenshotFile(uuid);
      if (screenshotFile.exists()) {
        in = new FileInputStream(screenshotFile);
      }
      else {
        boolean rotate = systemService.isPrimaryMonitorRotated();
        in = screenshotService.takeScreenshot(rotate);
      }

      IOUtils.copy(in, out);
      LOG.info("Finished exporting summary screenshot.");
    }
    catch (Exception ex) {
      LOG.info("Error writing summary screenshot: {}", ex.getMessage());
    }
    finally {
      try {
        if (in != null) {
          in.close();
        }
        if (out != null) {
          out.close();
        }
      }
      catch (IOException e) {
        LOG.error("Error closing streams: {}", e.getMessage());
      }
    }
  }
}
