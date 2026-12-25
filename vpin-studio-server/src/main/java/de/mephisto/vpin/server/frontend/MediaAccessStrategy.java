package de.mephisto.vpin.server.frontend;

import java.io.File;
import java.util.Collections;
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
   * @param files the media files of the screen, see {@link #getScreenMediaFiles}
   * @return the file the frontend shows, or null if the first one (by name) or the one with a screen suffix is used
   */
  @Nullable
  default File getDefaultMediaFile(@NonNull Game game, @NonNull VPinScreen screen, @NonNull List<File> files) {
    return null;
  }

  /**
   * @return the file for media that replaces the current default media of the screen
   */
  default File createReplacement(@NonNull Game game, @NonNull VPinScreen screen, String suffix) {
    return createMedia(game, screen, suffix, false);
  }

  /**
   * @param replaced the default media before the replacement has been written, may be null
   * @param file     the written replacement
   * @return the old files to delete, because the frontend would show them instead of the replacement
   */
  @NonNull
  default List<File> getObsoleteMedia(@NonNull Game game, @NonNull VPinScreen screen, @Nullable File replaced, @NonNull File file) {
    return Collections.emptyList();
  }

  /**
   * @return true if the media of several tables can be in the same folder without being told apart by its name. Then
   * only the files returned by {@link #getObsoleteMedia} may be deleted when media is replaced, as
   * {@link #getScreenMediaFiles} can include the media of another table.
   */
  default boolean isMediaFolderShared() {
    return false;
  }

  /**
   * @return true if the frontend has nothing to show for the screen
   */
  default boolean isMediaMissing(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String mediaSearchTerm) {
    return getScreenMediaFiles(game, screen, mediaSearchTerm).isEmpty();
  }

  /**
   * @return true if the media file of the game is used by the other game too
   */
  default boolean isSharingMediaFile(@NonNull Game game, @NonNull Game other, @NonNull VPinScreen screen, @NonNull File file) {
    return isSharingMedia(game, other);
  }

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
