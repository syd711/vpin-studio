package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.preferences.MediasFolderSettings;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.highscores.cards.CardService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Keeps copies of the frontend media in the medias folder next to a table, see VPX-10.8.1-FileLayout.md. PinUP Popper
 * only reads its own media folders, while the built-in frontend of VPX 10.9 only reads the medias folder. The copies are
 * updated after every media change for the emulators selected in {@link MediasFolderSettings#getEmulatorIds()}.
 * <p>
 * The files written by the Studio are listed in {@value #MANIFEST} of the medias folder. Only these are overwritten or
 * deleted, all others (shipped with the table or captured by VPX) are never changed.
 */
@Service
public class MediasFolderService implements InitializingBean, GameDataChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(MediasFolderService.class);

  static final String MANIFEST = ".vpin-studio-medias.properties";

  /**
   * Several events are fired per change, and the media monitors need a moment to notice it.
   */
  private static final int UPDATE_DELAY_SECONDS = 3;

  /**
   * The first file of a screen gets the name without a number, which VPX prefers: a generated highscore card or wheel,
   * otherwise "Table.mp4" and not "Table01.mp4".
   */
  static final Comparator<File> COPY_ORDER = Comparator.comparing((File file) -> !CardService.isGeneratedCard(file))
      .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER);

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  private final Set<Integer> pendingGameIds = ConcurrentHashMap.newKeySet();

  private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread thread = new Thread(r, "Medias Folder Updater");
    thread.setDaemon(true);
    return thread;
  });

  /**
   * @return true if the media of the game can be copied next to the table: a VPX 10.8.1+ table in its own folder. In
   * Standalone mode and for emulators without a media folder, the medias folder is the only media folder already.
   */
  public boolean isSupported(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !game.isVpxGame() || !emulator.isPerTableFileStructureSupported() || game.getGameFile() == null) {
      return false;
    }
    MediaAccessStrategy strategy = frontendService.getFrontendConnector().getMediaAccessStrategy();
    return strategy != null && !strategy.isUsingMediasFolder(game)
        && game.getGameFile().exists()
        && FolderLookupService.isOwnTableFolder(game.getGameFolder(), emulator.getGamesFolder());
  }

  /**
   * Copies the frontend media of the game into the medias folder of its table.
   *
   * @return the number of written files, or -1 if the game does not support it or a file failed
   */
  public synchronized int copyMedia(int gameId) {
    Game game = frontendService.getOriginalGame(gameId);
    if (game == null || !isSupported(game)) {
      return -1;
    }
    try {
      return updateCopies(frontendService.getGameMedia(game), game.getGameFolder(), getMediaName(game));
    }
    catch (IOException e) {
      LOG.error("Failed to copy the media of \"{}\" into its medias folder: {}", game.getGameDisplayName(), e.getMessage(), e);
      return -1;
    }
  }

  /**
   * Updates the copies of the game in the background, if this is enabled for its emulator.
   */
  public void requestUpdate(int gameId) {
    if (gameId <= 0 || getEnabledEmulatorIds().isEmpty() || !pendingGameIds.add(gameId)) {
      return;
    }
    executor.schedule(() -> {
      pendingGameIds.remove(gameId);
      try {
        Game game = frontendService.getOriginalGame(gameId);
        if (game != null && getEnabledEmulatorIds().contains(game.getEmulatorId()) && isSupported(game)) {
          copyMedia(gameId);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to update the medias folder of game {}: {}", gameId, e.getMessage(), e);
      }
    }, UPDATE_DELAY_SECONDS, TimeUnit.SECONDS);
  }

  private List<Integer> getEnabledEmulatorIds() {
    MediasFolderSettings settings = preferencesService.getJsonPreference(PreferenceNames.MEDIAS_FOLDER_SETTINGS, MediasFolderSettings.class);
    return settings != null ? settings.getEmulatorIds() : List.of();
  }

  /**
   * The media is named after the table folder like everywhere else, unless the folder holds several tables.
   */
  @NonNull
  static String getMediaName(@NonNull Game game) {
    return getMediaName(game.getGameFile());
  }

  @NonNull
  static String getMediaName(@NonNull File tableFile) {
    return hasOtherTables(tableFile) ? FilenameUtils.getBaseName(tableFile.getName()) : tableFile.getParentFile().getName();
  }

  /**
   * @return true if the folder of the table holds other tables too: files named after the folder do not belong to it alone
   */
  static boolean hasOtherTables(@NonNull File tableFile) {
    File[] tables = tableFile.getParentFile().listFiles(f -> f.isFile() && !f.getName().equalsIgnoreCase(tableFile.getName())
        && FilenameUtils.isExtension(f.getName().toLowerCase(Locale.ROOT), "vpx", "vpt"));
    return tables != null && tables.length > 0;
  }

  /**
   * Writes every media file as {@code (Type) <name>.ext}, additional ones of a screen are numbered. A media file that
   * already exists in the folder (with any name, but not written by the Studio) is not copied again.
   *
   * @return the number of written files
   */
  static int updateCopies(@NonNull FrontendMedia media, @NonNull File tableFolder, @NonNull String name) throws IOException {
    File mediasFolder = new File(tableFolder, VpxMediaFiles.FOLDER);
    Properties manifest = readManifest(mediasFolder);
    File[] existing = mediasFolder.listFiles(File::isFile);
    List<File> foreignFiles = new ArrayList<>();
    for (File file : existing != null ? existing : new File[0]) {
      if (!isWrittenByStudio(manifest, file)) {
        foreignFiles.add(file);
      }
    }

    int count = 0;
    Set<String> used = new HashSet<>();
    for (Map.Entry<VPinScreen, String> type : GameMoveCopyService.getMediaTypes(media).entrySet()) {
      List<File> files = media.getMediaItems(type.getKey()).stream()
          .map(FrontendMediaItem::getFile)
          .filter(file -> file != null && file.isFile())
          .sorted(COPY_ORDER)
          .toList();
      int index = 0;
      for (File file : files) {
        if (containsMedia(foreignFiles, type.getValue(), file)) {
          continue;
        }
        String suffix = "." + FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT);
        File target;
        do {
          target = new File(mediasFolder, "(" + type.getValue() + ") " + name + (index == 0 ? "" : String.format("%02d", index)) + suffix);
          index++;
        }
        while (foreignFiles.contains(target));

        used.add(target.getName());
        if (!target.exists() || !FileUtils.contentEquals(file, target)) {
          FileUtils.copyFile(file, target);
          count++;
        }
        manifest.setProperty(target.getName(), signature(target));
      }
    }

    int deleted = 0;
    for (String fileName : new ArrayList<>(manifest.stringPropertyNames())) {
      // the copies of the other tables in this folder have another name
      if (used.contains(fileName) || StandaloneMediaAccessStrategy.renameMediaFileName(fileName, name, name) == null) {
        continue;
      }
      File file = new File(mediasFolder, fileName);
      if (isWrittenByStudio(manifest, file)) {
        if (!file.delete()) {
          LOG.warn("Failed to delete outdated media copy {}", file.getAbsolutePath());
          continue;
        }
        deleted++;
      }
      manifest.remove(fileName);
    }

    writeManifest(mediasFolder, manifest);
    if (count > 0 || deleted > 0) {
      LOG.info("Updated \"{}\": {} media file(s) written, {} deleted", mediasFolder.getAbsolutePath(), count, deleted);
    }
    return count;
  }

  /**
   * Compares the type, not the screen: "(ScoreView)" media is read for the DMD screen, but may be the copy of the
   * FullDMD media.
   */
  private static boolean containsMedia(List<File> files, String type, File media) throws IOException {
    for (File file : files) {
      VpxMediaFiles.MediaFile parsed = VpxMediaFiles.parse(file.getName());
      if (parsed != null && parsed.type().equalsIgnoreCase(type) && FileUtils.contentEquals(file, media)) {
        return true;
      }
    }
    return false;
  }

  /**
   * False too if the file has been changed or replaced since, e.g. by a capture of VPX.
   */
  private static boolean isWrittenByStudio(Properties manifest, File file) {
    return file.isFile() && signature(file).equals(manifest.getProperty(file.getName()));
  }

  private static String signature(File file) {
    return file.length() + ":" + file.lastModified() / 1000;
  }

  private static Properties readManifest(File mediasFolder) throws IOException {
    Properties manifest = new Properties();
    File file = new File(mediasFolder, MANIFEST);
    if (file.isFile()) {
      try (FileInputStream in = new FileInputStream(file)) {
        manifest.load(in);
      }
    }
    return manifest;
  }

  private static void writeManifest(File mediasFolder, Properties manifest) throws IOException {
    File file = new File(mediasFolder, MANIFEST);
    if (manifest.isEmpty()) {
      if (file.exists() && !file.delete()) {
        LOG.warn("Failed to delete {}", file.getAbsolutePath());
      }
      return;
    }
    try (FileOutputStream out = new FileOutputStream(file)) {
      manifest.store(out, "Media copied by VPin Studio");
    }
  }

  @Override
  public void gameDataChanged(@NonNull GameDataChangedEvent changedEvent) {
    requestUpdate(changedEvent.getGameId());
  }

  @Override
  public void gameAssetChanged(@NonNull GameAssetChangedEvent changedEvent) {
    if (AssetType.FRONTEND_MEDIA.equals(changedEvent.getAssetType())) {
      requestUpdate(changedEvent.getGameId());
    }
  }

  @Override
  public void gameScreenAssetChanged(@NonNull GameScreenAssetChangedEvent changedEvent) {
    requestUpdate(changedEvent.getGameId());
  }

  @Override
  public void afterPropertiesSet() {
    gameLifecycleService.addGameDataChangedListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
