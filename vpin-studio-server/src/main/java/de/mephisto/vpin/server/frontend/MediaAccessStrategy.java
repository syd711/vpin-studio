package de.mephisto.vpin.server.frontend;

import java.io.File;
import java.util.List;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.restclient.frontend.VPinScreen;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public interface MediaAccessStrategy {

  File getEmulatorMediaFolder(@NonNull EmulatorType emulatorType);

  File getEmulatorMediaFolder(@NonNull GameEmulator emulator, @NonNull VPinScreen screen);

  File getPlaylistMediaFolder(@NonNull Playlist playlist, @NonNull VPinScreen screen, boolean create);

  File getGameMediaFolder(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String extension, boolean create);

  List<File> getScreenMediaFiles(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String mediaSearchTerm);

  void stopMonitoring(File gameMediaFolder);

  boolean deleteMedia(@NonNull Game game, @NonNull VPinScreen screen);

  boolean deleteMedia(@NonNull Playlist playlist, @NonNull VPinScreen screen);

  File createMedia(@NonNull Game game, @NonNull VPinScreen screen, String suffix, boolean append);

  File createMedia(@NonNull Playlist playlist, @NonNull VPinScreen screen, String suffix, boolean append);

  /**
   * @return true if the two games use the same media files, so that deleting the media of one would delete the media
   * of the other one too. By default the media is resolved through the game name inside the media folder of the
   * emulator, and emulators can share a media folder.
   */
  default boolean isSharingMedia(@NonNull Game game, @NonNull Game other) {
    if (other.getGameName() == null || !other.getGameName().equalsIgnoreCase(game.getGameName())) {
      return false;
    }
    if (game.getEmulatorId() == other.getEmulatorId()) {
      return true;
    }
    if (game.getEmulator() == null || other.getEmulator() == null) {
      // unknown folder: keep the media rather than deleting the files of another table
      return true;
    }
    File folder = getGameMediaFolder(game, VPinScreen.PlayField, null, false);
    File otherFolder = getGameMediaFolder(other, VPinScreen.PlayField, null, false);
    return folder == null || otherFolder == null || folder.getAbsoluteFile().equals(otherFolder.getAbsoluteFile());
  }
}
