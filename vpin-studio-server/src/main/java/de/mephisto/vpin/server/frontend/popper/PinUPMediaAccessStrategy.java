package de.mephisto.vpin.server.frontend.popper;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.server.frontend.DefaultMediaAccessStrategy;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * Media access for PinUP Popper: every emulator has a media folder ("DirMedia") with a subfolder per screen.
 * <p>
 * A VPX 10.8.1+ emulator without a media folder is not shown by Popper itself, but e.g. by the built-in frontend of VPX
 * or another "zero install" frontend. The media of its tables is read from and written to the medias folder next to the
 * table then, like in Standalone mode, see {@link #isUsingMediasFolder(Game)}. For all other games without a media
 * folder there is no place for media: an empty path must never be resolved, {@code new File("", "Topper")} is a folder
 * in the root of the current drive.
 */
public class PinUPMediaAccessStrategy extends DefaultMediaAccessStrategy {

  private final PinUPConnector pinUPConnector;

  private final StandaloneMediaAccessStrategy mediasFolderStrategy = new StandaloneMediaAccessStrategy();

  public PinUPMediaAccessStrategy(PinUPConnector pinUPConnector) {
    this.pinUPConnector = pinUPConnector;
  }

  @Override
  public File getEmulatorMediaFolder(@NonNull EmulatorType emulatorType) {
    File defaultMedia = new File(pinUPConnector.getSettings().getGlobalMediaDir());
    return new File(defaultMedia.getParentFile(), emulatorType.folderName());
  }

  @Override
  public boolean isUsingMediasFolder(@Nullable Game game) {
    GameEmulator emulator = game != null ? game.getEmulator() : null;
    return emulator != null && StringUtils.isBlank(emulator.getMediaDirectory())
        && emulator.isVpxEmulator() && emulator.isPerTableFileStructureSupported()
        && game.getGameFile() != null
        && FolderLookupService.isOwnTableFolder(game.getGameFolder(), emulator.getGamesFolder());
  }

  private static boolean hasMediaFolder(@NonNull Game game) {
    return game.getEmulator() != null && StringUtils.isNotBlank(game.getEmulator().getMediaDirectory());
  }

  /**
   * @return null if there is no folder for the media of the game
   */
  @Override
  @Nullable
  public File getGameMediaFolder(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String extension, boolean create) {
    if (isUsingMediasFolder(game)) {
      return mediasFolderStrategy.getGameMediaFolder(game, screen, extension, create);
    }
    if (!hasMediaFolder(game)) {
      return null;
    }
    String mediaDirectory = game.getEmulator().getMediaDirectory();
    File mediaFile = new File(mediaDirectory, screen.name());
    return ensureDirExist(mediaFile, create);
  }

  @Override
  public List<File> getScreenMediaFiles(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String mediaSearchTerm) {
    if (isUsingMediasFolder(game)) {
      return mediasFolderStrategy.getScreenMediaFiles(game, screen, mediaSearchTerm);
    }
    return hasMediaFolder(game) ? super.getScreenMediaFiles(game, screen, mediaSearchTerm) : Collections.emptyList();
  }

  @Override
  public File createMedia(@NonNull Game game, @NonNull VPinScreen screen, String suffix, boolean append) {
    if (isUsingMediasFolder(game)) {
      return mediasFolderStrategy.createMedia(game, screen, suffix, append);
    }
    if (!hasMediaFolder(game)) {
      throw new UnsupportedOperationException("The emulator of \"" + game.getGameDisplayName() + "\" has no media folder");
    }
    return super.createMedia(game, screen, suffix, append);
  }

  @Override
  @Nullable
  public File getDefaultMediaFile(@NonNull Game game, @NonNull VPinScreen screen, @NonNull List<File> files) {
    return isUsingMediasFolder(game) ? mediasFolderStrategy.getDefaultMediaFile(game, screen, files) : super.getDefaultMediaFile(game, screen, files);
  }

  @Override
  public File createReplacement(@NonNull Game game, @NonNull VPinScreen screen, String suffix) {
    return isUsingMediasFolder(game) ? mediasFolderStrategy.createReplacement(game, screen, suffix) : super.createReplacement(game, screen, suffix);
  }

  @Override
  @NonNull
  public List<File> getObsoleteMedia(@NonNull Game game, @NonNull VPinScreen screen, @Nullable File replaced, @NonNull File file) {
    return isUsingMediasFolder(game) ? mediasFolderStrategy.getObsoleteMedia(game, screen, replaced, file) : super.getObsoleteMedia(game, screen, replaced, file);
  }

  @Override
  public File createGeneratedMedia(@NonNull Game game, @NonNull VPinScreen screen, String suffix) {
    return isUsingMediasFolder(game) ? mediasFolderStrategy.createGeneratedMedia(game, screen, suffix) : super.createGeneratedMedia(game, screen, suffix);
  }

  @Override
  public boolean isMediaFolderShared(@NonNull Game game) {
    return isUsingMediasFolder(game);
  }

  /**
   * The FullDMD media is the score view media of the medias folder, see {@link StandaloneMediaAccessStrategy#getMediaScreen}.
   */
  @Override
  public boolean isMediaMissing(@NonNull Game game, @NonNull VPinScreen screen, @Nullable String mediaSearchTerm) {
    if (isUsingMediasFolder(game)) {
      return mediasFolderStrategy.isMediaMissing(game, StandaloneMediaAccessStrategy.getMediaScreen(screen), mediaSearchTerm);
    }
    return super.isMediaMissing(game, screen, mediaSearchTerm);
  }

  @Override
  public boolean isSharingMediaFile(@NonNull Game game, @NonNull Game other, @NonNull VPinScreen screen, @NonNull File file) {
    if (isUsingMediasFolder(game) && isUsingMediasFolder(other)) {
      return mediasFolderStrategy.isSharingMediaFile(game, other, screen, file);
    }
    return super.isSharingMediaFile(game, other, screen, file);
  }

  /**
   * A copied table has the same game name as the original, but its medias folder is never the media folder of another
   * emulator.
   */
  @Override
  public boolean isSharingMedia(@NonNull Game game, @NonNull Game other) {
    boolean mediasFolder = isUsingMediasFolder(game);
    if (mediasFolder != isUsingMediasFolder(other)) {
      return false;
    }
    if (mediasFolder) {
      return mediasFolderStrategy.isSharingMedia(game, other);
    }
    if (game.getEmulator() != null && other.getEmulator() != null && (!hasMediaFolder(game) || !hasMediaFolder(other))) {
      return false;
    }
    return super.isSharingMedia(game, other);
  }

  @Override
  public boolean deleteMedia(@NonNull Game game, @NonNull VPinScreen screen) {
    if (isUsingMediasFolder(game)) {
      return mediasFolderStrategy.deleteMedia(game, screen);
    }
    if (!hasMediaFolder(game)) {
      return true;
    }
    String mediaDirectory = game.getEmulator().getMediaDirectory();
    File screenFolder = new File(mediaDirectory, screen.name());
    if (screenFolder.exists()) {
      File[] files = screenFolder.listFiles();
      for (File file : files) {
        SystemUtil.deleteFileOrFolder(file);
      }
    }
    return true;
  }

  @Override
  public boolean deleteMedia(@NonNull Playlist playlist, @NonNull VPinScreen screen) {
    File defaultMedia = new File(pinUPConnector.getSettings().getGlobalMediaDir());
    File playlistScreen = new File(defaultMedia, screen.getSegment());
    if (playlistScreen.exists()) {
      File[] files = playlistScreen.listFiles();
      for (File file : files) {
        SystemUtil.deleteFileOrFolder(file);
      }
    }
    return true;
  }

  @Override
  @Nullable
  public File getEmulatorMediaFolder(@NonNull GameEmulator emu, @NonNull VPinScreen screen) {
    String mediaDirectory = emu.getMediaDirectory();
    if (StringUtils.isBlank(mediaDirectory)) {
      return null;
    }
    return new File(mediaDirectory, screen.name());
  }

  @Override
  public File getPlaylistMediaFolder(@NonNull Playlist playlist, @NonNull VPinScreen screen, boolean create) {
    File defaultMedia = new File(pinUPConnector.getSettings().getGlobalMediaDir());
    return ensureDirExist(new File(defaultMedia, screen.getSegment()), create);
  }
}
