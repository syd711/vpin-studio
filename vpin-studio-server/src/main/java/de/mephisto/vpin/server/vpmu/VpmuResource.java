package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.vpmu.VpmuRomInfo;
import de.mephisto.vpin.restclient.vpmu.VpmuRomOptions;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Creation of ROMs with VPMU.
 */
@RestController
@RequestMapping(API_SEGMENT + "vpmu")
public class VpmuResource {

  @Autowired
  private VpmuService vpmuService;

  @Autowired
  private GameService gameService;

  @GetMapping("/{gameId}")
  public VpmuRomInfo getRomInfo(@PathVariable("gameId") int gameId) {
    return vpmuService.getRomInfo(getGame(gameId));
  }

  @PostMapping("/{gameId}")
  public JobDescriptor createRom(@PathVariable("gameId") int gameId, @RequestBody VpmuRomOptions options) {
    return vpmuService.createRom(getGame(gameId), options);
  }

  private Game getGame(int gameId) {
    if (!Features.VPMU_ENABLED) {
      throw new ResponseStatusException(NOT_FOUND, "VPMU is disabled.");
    }
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "Game not found: " + gameId);
    }
    return game;
  }
}
