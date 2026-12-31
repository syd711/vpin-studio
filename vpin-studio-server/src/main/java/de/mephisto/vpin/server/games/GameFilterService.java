package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.FilterSettings;
import de.mephisto.vpin.restclient.games.GameFilterRequest;
import de.mephisto.vpin.restclient.vps.VpsSettings;
import de.mephisto.vpin.server.backups.BackupService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.server.playlists.PlaylistService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Service
public class GameFilterService {

  @Autowired
  private GameService gameService;

  @Autowired
  private PlaylistService playlistService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private BackupService backupService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private EmulatorService emulatorService;

  private final GameFilterPredicateFactory predicateFactory = new GameFilterPredicateFactory();

  public List<Integer> filterGameIds(GameFilterRequest request) {
    FilterSettings filterSettings = request.getFilterSettings();
    if (filterSettings == null) {
      filterSettings = new FilterSettings();
    }

    List<Game> candidates = getCandidates(request.getEmulatorId());

    Playlist playlist = null;
    if (request.getPlaylistId() != null) {
      playlist = playlistService.getPlaylist(request.getPlaylistId());
    }

    VpsSettings vpsSettings = preferencesService.getJsonPreference(PreferenceNames.VPS_SETTINGS, VpsSettings.class);

    Integer emulatorId = request.getEmulatorId() == GameFilterRequest.ALL_VPX_ID ? null : request.getEmulatorId();
    // table details are read from the frontend database, so cache them for the duration of this request
    Map<Integer, Optional<TableDetails>> detailsCache = new HashMap<>();
    Function<Integer, TableDetails> tableDetailsLoader = id -> detailsCache.computeIfAbsent(id, k -> Optional.ofNullable(frontendService.getTableDetails(k))).orElse(null);

    Predicate<Game> predicate = predicateFactory.buildPredicate(request.getSearchTerm(), playlist, emulatorId, filterSettings, vpsSettings, backupService, tableDetailsLoader);

    return candidates.stream()
        .filter(predicate)
        .map(Game::getId)
        .collect(Collectors.toList());
  }

  /**
   * The games of the given emulator, for the client-facing "all vpx emulators" sentinel (GameFilterRequest.ALL_VPX_ID)
   * the games of every VPX emulator. Unlike GameService.getKnownGames(-1), this includes the emulators that are
   * disabled in the frontend: the table overview shows their tables as disabled. Emulators with a missing installation
   * folder are included too, their tables are also shown if the emulator is selected.
   */
  private List<Game> getCandidates(int emulatorId) {
    if (emulatorId == GameFilterRequest.ALL_VPX_ID) {
      List<Game> games = new ArrayList<>();
      for (GameEmulator emulator : emulatorService.getGameEmulators()) {
        if (!emulator.isVpxEmulator()) {
          continue;
        }
        games.addAll(gameService.getKnownGames(emulator.getId()));
      }
      return games;
    }
    return gameService.getKnownGames(emulatorId);
  }
}
