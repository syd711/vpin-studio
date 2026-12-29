package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.jobs.JobDescriptorFactory;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.connectors.vps.model.VpsDiffTypes;
import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.system.FileInfo;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.games.*;
import org.jspecify.annotations.NonNull;
import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.Map;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static de.mephisto.vpin.server.util.RequestUtil.CONTENT_TYPE;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@RequestMapping(API_SEGMENT + "altsound")
public class AltSoundResource {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameValidationService validationService;

  @Autowired
  private UniversalUploadService universalUploadService;

  @GetMapping("{id}")
  public AltSound getAltSound(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    if (game != null) {
      return getAltSound(game);
    }
    return new AltSound();
  }

  @GetMapping("{id}/fileinfo")
  public FileInfo getAltSoundFolder(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    if (game == null) {
      return null;
    }
    // the fallback is the closest existing parent, e.g. the shared VPinMAME folder of the legacy layout,
    // the table folder of VPX 10.9 (its plugin never reads the shared one) and the VPX 10.8.1 layout or the DMDext folder of a Zen game
    File folder = altSoundService.getAltSoundInstallFolder(game);
    return folder != null ? GameFileInfoService.folder(folder, folder.getParentFile()) : null;
  }

  @DeleteMapping("{id}")
  public boolean delete(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    if (game != null) {
      return altSoundService.delete(game);
    }
    return false;
  }

  @GetMapping("/clearcache")
  public boolean clearCache() {
    return altSoundService.clearCache();
  }

  @PostMapping("/save/{id}")
  public AltSound save(@PathVariable("id") int id, @RequestBody AltSound altSound) throws Exception {
    Game game = gameService.getGame(id);
    if (game != null) {
      altSoundService.save(game, altSound);
      return getAltSound(game);
    }
    return null;
  }

  @PostMapping("/rename/{id}")
  public boolean rename(@PathVariable("id") int id, @RequestBody Map<String, String> values) {
    Game game = gameService.getGame(id);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No game found for id " + id);
    }
    try {
      altSoundService.renameAudioFile(game, values.get("filename"), values.get("newFilename"));
      return true;
    }
    catch (IllegalArgumentException | IllegalStateException e) {
      throw new ResponseStatusException(BAD_REQUEST, e.getMessage());
    }
    catch (Exception e) {
      LOG.error("Failed to rename ALT sound file: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to rename ALT sound file: " + e.getMessage());
    }
  }

  /**
   * Removes the lines of the CSV file that VPX can not read.
   */
  @PostMapping("{id}/removeinvalidrows")
  public JobDescriptor removeInvalidRows(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND);
    }
    try {
      altSoundService.removeInvalidRows(game);
      return JobDescriptorFactory.ok(id);
    }
    catch (Exception e) {
      LOG.error("Failed to remove the invalid ALT sound lines of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      return JobDescriptorFactory.error(e.getMessage(), id);
    }
  }

  @GetMapping("/restore/{id}")
  public boolean restore(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    return altSoundService.restore(game);
  }

  @GetMapping("/mode/{id}")
  public int getAltSoundMode(@PathVariable("id") int id) {
    Game game = gameService.getGame(id);
    if (game != null) {
      return altSoundService.getAltSoundMode(game);
    }
    return -1;
  }

  @PostMapping("/upload")
  public UploadDescriptor upload(@RequestParam(value = "file", required = false) MultipartFile file,
                                 @RequestParam("gameId") Integer gameId,
                                 @RequestParam("objectId") Integer emulatorId) {
    UploadDescriptor descriptor = universalUploadService.create(file);
    descriptor.setGameId(gameId);
    descriptor.setEmulatorId(emulatorId);
    try {
      descriptor.upload();

      UploaderAnalysis analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, new File(descriptor.getTempFilename()));
      analysis.analyze();

      universalUploadService.importArchiveBasedAssets(descriptor, analysis, AssetType.ALT_SOUND);

      Game game = gameService.getGame(gameId);
      if (game != null) {
        gameService.resetUpdate(game.getRom(), VpsDiffTypes.altSound);
      }
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("{} upload failed: {}", AssetType.ALT_SOUND.name(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, AssetType.ALT_SOUND + " upload failed: " + e.getMessage());
    }
    finally {
      descriptor.finalizeUpload();
    }
  }

  /**
   * Streams an ALT sound sample, unsupported formats (e.g. ogg) are transcoded to mp3 so that the client can play them.
   *
   * @param filename the filename as stored in the ALT sound csv, relative to the ALT sound folder
   */
  @GetMapping("/stream/{gameId}")
  public ResponseEntity<Resource> stream(@PathVariable("gameId") int gameId, @RequestParam("file") String filename) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      return ResponseEntity.notFound().build();
    }

    try {
      File file = altSoundService.getPlayableAudioFile(game, filename);
      if (file == null) {
        return ResponseEntity.notFound().build();
      }

      HttpHeaders responseHeaders = new HttpHeaders();
      responseHeaders.set(CONTENT_TYPE, getAudioMimeType(file));
      responseHeaders.set("Access-Control-Allow-Origin", "*");
      responseHeaders.set("Access-Control-Expose-Headers", "origin, range");
      responseHeaders.set("Cache-Control", "public, max-age=3600");
      return ResponseEntity.ok().headers(responseHeaders).body(new FileSystemResource(file));
    }
    catch (Exception e) {
      LOG.error("Failed to stream ALT sound file \"{}\": {}", filename, e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to stream ALT sound file: " + e.getMessage());
    }
  }

  private static String getAudioMimeType(@NonNull File file) {
    switch (FilenameUtils.getExtension(file.getName()).toLowerCase()) {
      case "wav":
        return "audio/wav";
      case "aif":
      case "aiff":
        return "audio/aiff";
      case "m4a":
      case "aac":
        return "audio/mp4";
      default:
        return "audio/mpeg";
    }
  }

  private AltSound getAltSound(@NonNull Game game) {
    AltSound altSound = altSoundService.getAltSound(game);
    if (altSound != null) {
      altSound.setValidationStates(validationService.validateAltSound(game));
    }
    return altSound;
  }
}
