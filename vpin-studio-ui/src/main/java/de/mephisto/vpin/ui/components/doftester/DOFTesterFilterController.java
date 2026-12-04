package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.ui.tables.GameRepresentationModel;
import de.mephisto.vpin.ui.tables.panels.BaseFilterController;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.function.Predicate;

/**
 * Search field and playlist filter of the DOF tester. There is no filter panel, the DOF status is filtered by pills.
 */
public class DOFTesterFilterController extends BaseFilterController<GameRepresentation, GameRepresentationModel> {

  @Override
  protected void resetFilters() {
  }

  @Override
  protected boolean hasFilter() {
    return false;
  }

  @Override
  public Predicate<GameRepresentationModel> buildPredicate(String searchTerm, PlaylistRepresentation playlist) {
    return model -> (playlist == null || playlist.containsGame(model.getGameId()))
        && (StringUtils.isEmpty(searchTerm) || Strings.CI.contains(model.getName(), searchTerm));
  }
}
