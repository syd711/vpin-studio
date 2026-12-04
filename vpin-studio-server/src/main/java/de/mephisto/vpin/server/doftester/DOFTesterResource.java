package de.mephisto.vpin.server.doftester;

import de.mephisto.vpin.restclient.doftester.DOFToyTest;
import de.mephisto.vpin.restclient.doftester.ToySummaries;
import de.mephisto.vpin.restclient.doftester.ToySummary;
import de.mephisto.vpin.restclient.util.ReturnMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "doftester")
public class DOFTesterResource {
  @Autowired
  private DOFTesterService dofTesterService;

  @GetMapping("/games/status")
  public ToySummaries getGamesDofStatus() {
    return dofTesterService.getGamesDofStatus();
  }

  @GetMapping("/toys/{gameId}")
  public ToySummary getToys(@PathVariable("gameId") int gameId) {
    return dofTesterService.getToys(gameId);
  }

  @PostMapping("/test/{gameId}")
  public ReturnMessage testToy(@PathVariable("gameId") int gameId, @RequestBody DOFToyTest test) {
    return dofTesterService.testToy(gameId, test.getToyName(), test.getDurationMs());
  }
}
