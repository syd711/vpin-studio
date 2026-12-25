package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadTargets;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "games")
public class UniversalUploadResource {
  private final static Logger LOG = LoggerFactory.getLogger(UniversalUploadResource.class);

  @Autowired
  private UniversalUploadService universalUploadService;

  @Autowired
  private GameService gameService;

  /**
   * The folders the uploaded assets of the table are installed into.
   */
  @GetMapping("/upload/targets/{gameId}")
  public UploadTargets getUploadTargets(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No game found for id " + gameId);
    }
    return universalUploadService.getUploadTargets(game);
  }

  @PostMapping("/upload")
  public UploadDescriptor upload(@RequestParam(value = "file") MultipartFile file,
                                 @RequestParam(value = "gameId") int gameId,
                                 @RequestParam(value = "emuId") int emuId,
                                 @RequestParam(value = "mode") UploadType mode) {
    UploadDescriptor descriptor = universalUploadService.create(file, gameId);
    try {
      descriptor.setUploadType(mode);
      descriptor.setEmulatorId(emuId);

      descriptor.upload();
    }
    catch (Exception e) {
      LOG.error("Table upload failed: {}", e.getMessage(), e);
      descriptor.setError(ServerMessages.msg("upload.error.table_failed", e.getMessage()));
      descriptor.finalizeUpload();
    }
    return descriptor;
  }

  @PostMapping("/process")
  public UploadDescriptor processUploaded(@RequestBody UploadDescriptor uploadDescriptor) {
    return universalUploadService.process(uploadDescriptor);
  }

}
