package de.mephisto.vpin.server.vr;

import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.vr.VRFilesInfo;
import de.mephisto.vpin.restclient.vr.VRProfile;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.util.UploadUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.IOException;
import java.util.function.Supplier;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@RequestMapping(API_SEGMENT + "vr")
public class VRResource {
  private final static Logger LOG = LoggerFactory.getLogger(VRResource.class);

  @Autowired
  private VRService vrService;

  @Autowired
  private GameService gameService;

  @GetMapping("toggle")
  public boolean toggleVR() {
    try {
      boolean b = vrService.toggleVRMode();
      LOG.info("VR Mode enabled: {}", b);
      return b;
    }
    catch (IllegalStateException e) {
      LOG.warn("VR mode not switched: {}", e.getMessage());
      throw new ResponseStatusException(CONFLICT, e.getMessage());
    }
  }

  @PostMapping("profiles")
  public VRSettings createProfile(@RequestBody VRProfile profile) {
    return changeProfiles(() -> vrService.createProfile(profile.getName()));
  }

  @PutMapping("profiles/{id}")
  public VRSettings renameProfile(@PathVariable("id") String id, @RequestBody VRProfile profile) {
    return changeProfiles(() -> vrService.renameProfile(id, profile.getName()));
  }

  @PutMapping("profiles/{id}/active")
  public VRSettings activateProfile(@PathVariable("id") String id) {
    return changeProfiles(() -> vrService.activateProfile(id));
  }

  @PostMapping("profiles/{id}/delete")
  public VRSettings deleteProfile(@PathVariable("id") String id) {
    return changeProfiles(() -> vrService.deleteProfile(id));
  }

  private static VRSettings changeProfiles(Supplier<VRSettings> change) {
    try {
      return change.get();
    }
    catch (IllegalArgumentException e) {
      throw new ResponseStatusException(BAD_REQUEST, e.getMessage());
    }
    catch (IllegalStateException e) {
      LOG.warn("VR profiles not changed: {}", e.getMessage());
      throw new ResponseStatusException(CONFLICT, e.getMessage());
    }
  }

  @PutMapping("files/{emulatorId}/current/{file}")
  public boolean useCurrentFile(@PathVariable("emulatorId") int emulatorId, @PathVariable("file") String file) {
    try {
      vrService.useCurrentFile(emulatorId, "vpinballx".equals(file));
      return true;
    }
    catch (IllegalArgumentException e) {
      throw new ResponseStatusException(BAD_REQUEST, e.getMessage());
    }
    catch (IllegalStateException e) {
      LOG.warn("Current file not used for VR: {}", e.getMessage());
      throw new ResponseStatusException(CONFLICT, e.getMessage());
    }
    catch (IOException e) {
      LOG.error("Failed to use the current file for VR: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to save the VR file: " + e.getMessage());
    }
  }

  @GetMapping("launchscript/{emulatorId}")
  public GameEmulatorScript getEmulatorVRLaunchScript(@PathVariable("emulatorId") int emulatorId) {
    return vrService.getEmulatorVRLaunchScript(emulatorId);
  }

  @GetMapping("files/{emulatorId}")
  public VRFilesInfo getVRFiles(@PathVariable("emulatorId") int emulatorId) {
    return vrService.getVRFiles(emulatorId);
  }

  @PostMapping("/save/{emulatorId}")
  public GameEmulatorScript saveVrLaunchScript(@PathVariable("emulatorId") int emulatorId,
                                               @RequestBody GameEmulatorScript script) {
    return vrService.saveVRLaunchScript(emulatorId, script);
  }

  @PostMapping("/tableini/{gameId}")
  public boolean createTableVRIni(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No game found for id " + gameId);
    }
    return vrService.createTableVRIni(game);
  }

  @GetMapping("/tableini/{gameId}/active")
  public boolean isTableVRIniActive(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No game found for id " + gameId);
    }
    return vrService.isTableIniSwapped(game);
  }

  @PutMapping("/tableini/{gameId}/toggle")
  public boolean toggleTableVRIni(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No game found for id " + gameId);
    }
    return vrService.toggleTableIni(game);
  }

  @DeleteMapping("/tableini/{gameId}")
  public boolean deleteTableVRIni(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No game found for id " + gameId);
    }
    return vrService.deleteTableVRIni(game);
  }

  @PostMapping("/files/{emulatorId}")
  public boolean fileUpload(@PathVariable("emulatorId") int emulatorId,
                            @RequestParam(value = "file", required = false) MultipartFile file) {
    if (file == null) {
      throw new ResponseStatusException(BAD_REQUEST, "No file uploaded.");
    }
    //only the config files of the emulator are accepted, stored under their runtime name
    File out = vrService.getVRUploadTarget(emulatorId, file.getOriginalFilename());
    if (out == null) {
      throw new ResponseStatusException(BAD_REQUEST, "\"" + file.getOriginalFilename() + "\" is not a supported VR file of emulator " + emulatorId + ".");
    }
    if (vrService.isVRModeActive() && vrService.isVpxRunning()) {
      //the upload replaces the active file, which VPX overwrites
      throw new ResponseStatusException(CONFLICT, "VPX is running and overwrites its settings when it exits. Close it first.");
    }
    try {
      UploadUtil.upload(file, out);
      vrService.vrFileUploaded(emulatorId, out);
      return true;
    }
    catch (Exception e) {
      LOG.error("VR file upload failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "VR file upload failed: " + e.getMessage());
    }
  }
}
