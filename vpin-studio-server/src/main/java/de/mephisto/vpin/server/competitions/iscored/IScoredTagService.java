package de.mephisto.vpin.server.competitions.iscored;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.iscored.IScoredGameRoom;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Applies the tags that are configured for the iScored game rooms to the tables of their subscriptions.
 */
@Service
public class IScoredTagService {

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private PreferencesService preferencesService;

  public void addTags(@NonNull IScoredGameRoom gameRoom, @NonNull Game game) {
    updateTags(game, TaggingUtil.getTags(gameRoom.getTags()), true);
  }

  /**
   * Removes the tags of the subscription's game room, except the ones of other subscriptions the table belongs to.
   */
  public void removeTags(@NonNull Competition subscription, @NonNull Game game) {
    List<IScoredGameRoom> gameRooms = preferencesService.getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class).getGameRooms();
    List<String> tags = new ArrayList<>(getTags(gameRooms, subscription));
    if (tags.isEmpty()) {
      return;
    }
    for (Competition other : competitionService.getIScoredSubscriptions()) {
      if (!Objects.equals(other.getId(), subscription.getId()) && CompetitionService.isCompetitionForGame(other, game)) {
        tags.removeAll(getTags(gameRooms, other));
      }
    }
    updateTags(game, tags, false);
  }

  private static List<String> getTags(@NonNull List<IScoredGameRoom> gameRooms, @NonNull Competition subscription) {
    return gameRooms.stream()
        .filter(r -> r.getUrl() != null && r.getUrl().equals(subscription.getUrl()))
        .flatMap(r -> TaggingUtil.getTags(r.getTags()).stream())
        .toList();
  }

  private void updateTags(@NonNull Game game, @NonNull List<String> tags, boolean add) {
    if (tags.isEmpty()) {
      return;
    }
    TableDetails tableDetails = frontendService.getTableDetails(game.getId());
    if (tableDetails == null) {
      return;
    }
    List<String> tagList = TaggingUtil.getTags(tableDetails.getTags());
    boolean dirty = false;
    for (String tag : tags) {
      if (add && !tagList.contains(tag)) {
        dirty = tagList.add(tag);
      }
      else if (!add && tagList.remove(tag)) {
        dirty = true;
      }
    }
    if (dirty) {
      tableDetails.setTags(TaggingUtil.join(tagList));
      frontendService.saveTableDetails(game.getId(), tableDetails);
    }
  }
}
