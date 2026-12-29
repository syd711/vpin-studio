package de.mephisto.vpin.server.pinvol;

import de.mephisto.vpin.restclient.pinvol.PinVolExtendedSettings;
import de.mephisto.vpin.restclient.pinvol.PinVolExtendedStatus;
import de.mephisto.vpin.restclient.pinvol.PinVolPreferences;
import de.mephisto.vpin.restclient.pinvol.PinVolUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "pinvol")
public class PinVolResource {
  private final static Logger LOG = LoggerFactory.getLogger(PinVolResource.class);

  @Autowired
  private PinVolService pinVolService;

  @Autowired
  private PinVolExtendedService pinVolExtendedService;

  @GetMapping("/running")
  public boolean isProcessRunning() {
    return pinVolService.isRunning();
  }

  @GetMapping("/restart")
  public boolean restart() {
    return pinVolService.restart();
  }

  @GetMapping("/kill")
  public boolean kill() {
    return pinVolService.killPinVol();
  }

  @GetMapping("/valid")
  public boolean isValid() {
    return pinVolService.isValid();
  }

  @GetMapping("/preferences")
  public PinVolPreferences getPreferences() {
    return pinVolService.getPinVolTablePreferences();
  }

  @GetMapping("/setvolume")
  public boolean setVolume() {
    return pinVolService.setSystemVolume();
  }

  @PostMapping("/save")
  public PinVolPreferences save(@RequestBody PinVolUpdate update) throws Exception {
    return pinVolService.save(update);
  }

  /**
   * The state of the experimental PinVol (Ltek), may wait for GitHub.
   */
  @GetMapping("/extended")
  public PinVolExtendedStatus getExtendedStatus() {
    return pinVolExtendedService.getStatus();
  }

  @PostMapping("/extended/install")
  public PinVolExtendedStatus installExtended() {
    try {
      return pinVolExtendedService.install();
    }
    catch (Exception e) {
      throw error("Installing PinVol (Ltek) failed", e);
    }
  }

  @PostMapping("/extended/settings")
  public PinVolExtendedSettings saveExtendedSettings(@RequestBody PinVolExtendedSettings settings) {
    try {
      pinVolService.saveExtendedSettings(settings);
      return pinVolService.getExtendedSettings();
    }
    catch (Exception e) {
      throw error("Saving the settings of PinVol (Ltek) failed", e);
    }
  }

  private static ResponseStatusException error(String message, Exception e) {
    LOG.error("{}: {}", message, e.getMessage(), e);
    return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage(), e);
  }
}
