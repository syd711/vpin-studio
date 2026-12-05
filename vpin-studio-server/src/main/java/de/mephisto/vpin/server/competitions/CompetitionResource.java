package de.mephisto.vpin.server.competitions;

import de.mephisto.vpin.connectors.wovp.models.WovpPlayer;
import de.mephisto.vpin.restclient.competitions.CompetitionScore;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.competitions.IScoredSyncModel;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.wovp.ScoreSubmit;
import de.mephisto.vpin.server.competitions.iscored.IScoredCompetitionSynchronizer;
import de.mephisto.vpin.server.highscores.ScoreList;
import de.mephisto.vpin.server.wovp.WovpService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@RequestMapping(API_SEGMENT + "competitions")
public class CompetitionResource {

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private WovpService wovpService;

  @Autowired
  private IScoredCompetitionSynchronizer competitionSynchronizer;

  @GetMapping("/offline")
  public List<Competition> getOfflineCompetitions() {
    return competitionService.getOfflineCompetitions();
  }

  @GetMapping("/weekly")
  public List<Competition> getWeeklyCompetitions() {
    return competitionService.getWeeklyCompetitions();
  }

  @GetMapping("/weekly/synchronize/{forceReload}")
  public boolean synchronizeWeekly(@PathVariable("forceReload") boolean forceReload) {
    return wovpService.synchronize(forceReload);
  }

  @GetMapping("/weekly/scores/{uuid}")
  public List<CompetitionScore> getWeeklyScore(@PathVariable("uuid") String uuid) {
    return wovpService.getWeeklyScores(uuid);
  }

  @GetMapping("/submitter/enabled")
  public boolean isScoreSubmitEnabled() {
    return wovpService.isScoreSubmitEnabled();
  }

  @GetMapping("/submitter/enabled/{gameId}")
  public boolean isScoreSubmitEnabled(@PathVariable("gameId") int gameId) {
    return wovpService.isScoreSubmitEnabled(gameId);
  }

  @PostMapping("/weekly/submit")
  public ScoreSubmit submitScore(@RequestBody ScoreSubmit scoreSubmit) {
    //the key is resolved by the server: the key of the VPin Studio player, otherwise the one of the WOVP account
    WovpPlayer player = new WovpPlayer();
    player.setId(scoreSubmit.getPlayerId());
    player.setStudioPlayerId(scoreSubmit.getStudioPlayerId());
    WovpPlayer account = wovpService.getPlayer(scoreSubmit.getPlayerId());
    player.setName(account != null ? account.getName() : null);
    return wovpService.submitScore(player, scoreSubmit.getMessage(), scoreSubmit.isSimulate(), scoreSubmit.getGameId());
  }

  @GetMapping("/iscored")
  public List<Competition> getIScoredSubscriptions() {
    return competitionService.getIScoredSubscriptions();
  }

  @PostMapping("/iscored/synchronizeGameRoom")
  public IScoredSyncModel synchronize(@RequestBody IScoredSyncModel syncModel) {
    return competitionSynchronizer.synchronize(syncModel);
  }

  @PostMapping("/iscored/synchronize")
  public boolean synchronize() {
    return competitionSynchronizer.synchronizeGameRooms();
  }

  @GetMapping("/{id}")
  public Competition getCompetition(@PathVariable("id") int id) {
    Competition c = competitionService.getCompetition(id);
    if (c != null) {
      return c;
    }
    throw new ResponseStatusException(NOT_FOUND, "Not competition found for id " + id);
  }

  @GetMapping("/game/{id}")
  public List<Competition> existsForGame(@PathVariable("id") int id) {
    return competitionService.getCompetitionForGame(id);
  }

  @GetMapping("/competition/{uuid}")
  public Competition byUuid(@PathVariable("uuid") String uuid) {
    return competitionService.getCompetitionForUuid(uuid);
  }

  @GetMapping("/finished/{limit}")
  public List<Competition> getFinishedCompetitions(@PathVariable("limit") int limit) {
    return competitionService.getFinishedCompetitions(limit);
  }

  @GetMapping("/{type}/active")
  public Competition getActiveCompetition(@PathVariable("type") String type) {
    CompetitionType ct;
    try {
      ct = CompetitionType.valueOf(type);
    }
    catch (IllegalArgumentException e) {
      throw new ResponseStatusException(BAD_REQUEST, "Unknown competition type " + type);
    }
    return competitionService.getActiveCompetition(ct);
  }

  @GetMapping("/scores/{id}")
  public ScoreList getScores(@PathVariable("id") int id) {
    return competitionService.getCompetitionScores(id);
  }

  @GetMapping("/score/{id}")
  public ScoreSummary getScoreSummary(@PathVariable("id") int id) {
    return competitionService.getCompetitionScore(id);
  }

  @PutMapping("/finish/{id}")
  public boolean finishCompetition(@PathVariable("id") int id) {
    if (competitionService.finishCompetition(id) == null) {
      throw new ResponseStatusException(NOT_FOUND, "Not competition found for id " + id);
    }
    return true;
  }

  @PostMapping("/save")
  public Competition save(@RequestBody Competition c) {
    Competition save = competitionService.save(c);
    competitionService.runCompetitionsFinishedAndStartedCheck();
    //the check may have started or finished the competition
    Competition updated = competitionService.getCompetition(save.getId());
    return updated != null ? updated : save;
  }

  @DeleteMapping("/{id}")
  public void deleteCompetition(@PathVariable("id") int id) {
    competitionService.delete(id);
  }

}
