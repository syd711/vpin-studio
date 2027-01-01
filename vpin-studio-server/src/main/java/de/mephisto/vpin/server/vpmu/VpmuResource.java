package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.vpmu.VpmuRomInfo;
import de.mephisto.vpin.restclient.vpmu.VpmuRomOptions;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSet;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.restclient.vpmu.VpmuScriptUpdate;
import de.mephisto.vpin.restclient.vpmu.VpmuUpload;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Collection;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static de.mephisto.vpin.server.VPinStudioServer.Features;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Creation of ROMs with VPMU.
 */
@RestController
@RequestMapping(API_SEGMENT + "vpmu")
public class VpmuResource {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuResource.class);

  @Autowired
  private VpmuService vpmuService;

  @Autowired
  private VpmuUploads vpmuUploads;

  @Autowired
  private GameService gameService;

  @GetMapping("/{gameId}")
  public VpmuRomInfo getRomInfo(@PathVariable("gameId") int gameId) {
    return vpmuService.getRomInfo(getGame(gameId));
  }

  /**
   * @return the known ROM sets, including the ones only the installed VPMU version knows
   */
  @GetMapping("/romsets")
  public Collection<VpmuRomSet> getRomSets() {
    checkEnabled();
    return VpmuRomSets.getAll();
  }

  @PostMapping("/{gameId}/plugin")
  public boolean enablePlugin(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    try {
      vpmuService.enablePlugin(game);
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to enable the VPMU plugin for \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }

  @PostMapping("/{gameId}/script")
  public VpmuScriptUpdate updateScript(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    try {
      return vpmuService.updateScript(game);
    }
    catch (Exception e) {
      LOG.error("Failed to update the VPMU script of \"{}\": {}", game.getGameDisplayName(), e.getMessage());
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }

  /**
   * The file is the body of the request, so it is written directly to its folder.
   */
  @PostMapping("/uploads")
  public VpmuUpload upload(@RequestParam("name") String name, HttpServletRequest request) {
    checkEnabled();
    try {
      return vpmuUploads.save(name, request.getContentLengthLong(), request.getInputStream());
    }
    catch (IOException e) {
      LOG.error("VPMU upload of \"{}\" failed: {}", name, e.getMessage());
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }

  @DeleteMapping("/uploads/{id}")
  public void deleteUpload(@PathVariable("id") String id) {
    checkEnabled();
    vpmuUploads.delete(id);
  }

  @PostMapping("/{gameId}")
  public JobDescriptor createRom(@PathVariable("gameId") int gameId, @RequestBody VpmuRomOptions options) {
    return vpmuService.createRom(getGame(gameId), options);
  }

  private static void checkEnabled() {
    if (!Features.VPMU_ENABLED) {
      throw new ResponseStatusException(NOT_FOUND, "VPMU is disabled.");
    }
  }

  private Game getGame(int gameId) {
    checkEnabled();
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "Game not found: " + gameId);
    }
    return game;
  }
}
