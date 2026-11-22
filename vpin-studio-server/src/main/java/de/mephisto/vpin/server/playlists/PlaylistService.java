package de.mephisto.vpin.server.playlists;

import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.PlaylistOrder;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.frontend.FrontendService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class PlaylistService {
  private final static Logger LOG = LoggerFactory.getLogger(PlaylistService.class);

  @Autowired
  private FrontendService frontendService;

  @Lazy
  @Autowired
  private PlaylistMediaService playlistMediaService;

  public List<Playlist> getPlaylists() {
    return frontendService.getPlaylists();
  }

  public Playlist getPlaylistTree() {
    return frontendService.getPlaylistTree();
  }

  public Playlist getPlaylist(int playlistId) {
    return frontendService.getPlayList(playlistId);
  }
  public Playlist clearPlaylist(int playlistId) {
    return frontendService.clearPlayList(playlistId);
  }

  public Playlist removeFromPlaylist(int playlistId, int gameId) {
    frontendService.deleteFromPlaylist(playlistId, gameId);
    return frontendService.getPlayList(playlistId);
  }

  public void removeFromPlaylists(int gameId) {
    frontendService.deleteFromPlaylists(gameId);
  }

  public Playlist addToPlaylist(int playlistId, int gameId, int favMode) {
    frontendService.addToPlaylist(playlistId, gameId, favMode);
    return frontendService.getPlayList(playlistId);
  }

  public Playlist updatePlaylistGame(int playlistId, int gameId, int favMode) {
    frontendService.updatePlaylistGame(playlistId, gameId, favMode);
    return frontendService.getPlayList(playlistId);
  }

  /**
   * Deletes the playlist, its child playlists (where the frontend supports them) and their media files.
   */
  public boolean delete(int playlistId) {
    // the playlist data is needed for the media lookup, so collect it before the deletion
    List<Playlist> allPlaylists = getPlaylists();
    List<Playlist> deleted = collectSubtree(allPlaylists, playlistId);

    boolean result = frontendService.deletePlaylist(playlistId);
    if (result) {
      Set<Integer> deletedIds = new HashSet<>();
      deleted.forEach(p -> deletedIds.add(p.getId()));

      // media folders are shared, so keep the media of names still used by remaining playlists
      Set<String> mediaNamesInUse = new HashSet<>();
      for (Playlist playlist : allPlaylists) {
        if (!deletedIds.contains(playlist.getId())) {
          mediaNamesInUse.add(PlaylistMediaService.getMediaBaseName(playlist).toLowerCase());
        }
      }

      for (Playlist playlist : deleted) {
        String mediaName = PlaylistMediaService.getMediaBaseName(playlist);
        if (mediaNamesInUse.contains(mediaName.toLowerCase())) {
          LOG.info("Skipped media deletion for playlist \"{}\", media name \"{}\" is used by another playlist", playlist.getName(), mediaName);
          continue;
        }
        try {
          playlistMediaService.deleteAllMedia(playlist);
        }
        catch (Exception e) {
          LOG.error("Failed to delete media of playlist \"{}\": {}", playlist.getName(), e.getMessage(), e);
        }
      }
    }
    return result;
  }

  /**
   * Returns the playlist with the given id and all of its descendants, based on the parent ids.
   */
  private List<Playlist> collectSubtree(List<Playlist> playlists, int playlistId) {
    Map<Integer, Playlist> byId = new HashMap<>();
    for (Playlist playlist : playlists) {
      byId.put(playlist.getId(), playlist);
    }

    List<Playlist> result = new ArrayList<>();
    Set<Integer> visited = new HashSet<>();
    Deque<Integer> queue = new ArrayDeque<>();
    queue.add(playlistId);
    while (!queue.isEmpty()) {
      int id = queue.poll();
      if (!visited.add(id)) {
        continue;
      }
      Playlist playlist = byId.get(id);
      if (playlist != null) {
        result.add(playlist);
      }
      // only PinUP Popper maintains a playlist hierarchy, the parent id is meaningless for the other frontends
      if (!FrontendType.Popper.equals(frontendService.getFrontendType())) {
        break;
      }
      for (Playlist candidate : playlists) {
        if (candidate.getParentId() == id && candidate.getId() != id) {
          queue.add(candidate.getId());
        }
      }
    }
    return result;
  }

  public Playlist save(Playlist playlist) {
    return frontendService.savePlaylist(playlist);
  }

  public PlaylistOrder saveOrder(PlaylistOrder playlistOrder) {
    frontendService.savePlaylistOrder(playlistOrder);
    return playlistOrder;
  }

  public boolean clearCache() {
    FrontendConnector connector = frontendService.getFrontendConnector();
    if (connector != null) {
      connector.reloadCache();
    }
    return true;
  }
}
