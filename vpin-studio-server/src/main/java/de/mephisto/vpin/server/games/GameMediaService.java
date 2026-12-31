package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.vpx.NixiePictures;
import de.mephisto.vpin.connectors.vps.matcher.VpsMatch;
import de.mephisto.vpin.connectors.vps.model.VpsDiffTypes;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.backups.BackupDataStudio;
import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.dmd.DMDBackupData;
import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.games.descriptors.DeleteCheck;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.DeleteOption;
import de.mephisto.vpin.restclient.games.descriptors.DeleteResult;
import de.mephisto.vpin.commons.utils.CommonImageUtil;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.preferences.BackupRestoreSettings;
import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.assets.Asset;
import de.mephisto.vpin.server.assets.AssetRepository;
import de.mephisto.vpin.server.assets.AssetService;
import de.mephisto.vpin.server.directb2s.BackglassDisplaysFile;
import de.mephisto.vpin.server.directb2s.DirectB2SDataUpdater;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.directb2s.ScreenResFrame;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.MediaService;
import de.mephisto.vpin.server.frontend.WheelAugmenter;
import de.mephisto.vpin.server.frontend.WheelIconDelete;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.cards.CardService;
import de.mephisto.vpin.server.highscores.cards.CardTemplatesService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxMediasFolder;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.server.pinvol.PinVolService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.system.DefaultPictureService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vr.VRService;
import de.mephisto.vpin.server.vr.VRTableIniSwapper;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import de.mephisto.vpin.server.puppack.PupPack;
import java.util.stream.Collectors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.Locale;
import java.time.OffsetDateTime;

@Service
public class GameMediaService extends MediaService {
  private final static Logger LOG = LoggerFactory.getLogger(GameMediaService.class);

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private DMDService dmdService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private VPinMameRomAliasService VPinMameRomAliasService;

  @Autowired
  private PinVolService pinVolService;

  @Autowired
  private AssetRepository assetRepository;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private GameService gameService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private DefaultPictureService defaultPictureService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private GameDetailsRepositoryService gameDetailsRepositoryService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private MusicService musicService;

  @Autowired
  private CardService cardService;

  @Autowired
  private CardTemplatesService cardTemplatesService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private AssetService assetService;

  @Autowired
  private BackglassService backglassService;

  @Lazy
  @Autowired
  private VRService vrService;

  @Lazy
  @Autowired
  private GameMoveCopyService gameMoveCopyService;

  /**
   * Imports a table file that already exists in the games folder of the emulator (Table Importer). A table in the
   * VPX 10.8.1 file layout gets the values of its information file and the ROM from the shared VPinMAME folder if it
   * has none next to it, see {@link #completePerTableInstallation(Game)}. A table that is not linked with VPS by its
   * information file is matched with VPS by its file name and script.
   *
   * @param importMedias true to copy the media of the medias folder next to the table into the frontend
   * @return the id of the new game, or -1 if the import failed
   */
  public int importTableFile(@NonNull File tableFile, int emulatorId, boolean importMedias) {
    if (!tableFile.exists()) {
      LOG.warn("Skipped import of \"{}\", the file does not exist.", tableFile.getAbsolutePath());
      return -1;
    }
    int gameId = frontendService.importGame(tableFile, true, -1, emulatorId);
    if (gameId > 0) {
      Game game = gameService.scanGame(gameId, true);
      if (game != null) {
        completePerTableInstallation(game);
        if (StringUtils.isEmpty(game.getExtTableId())) {
          try {
            VpsMatch match = autoMatch(game, false, false);
            LOG.info("Auto-matched imported table \"{}\" with VPS: {}", game.getGameDisplayName(),
                match != null && StringUtils.isNotEmpty(match.getExtTableId()) ? match.getExtTableId() : "no match");
          }
          catch (Exception e) {
            LOG.error("VPS auto-match of imported table \"{}\" failed: {}", game.getGameDisplayName(), e.getMessage(), e);
          }
        }
        if (importMedias) {
          importMediasFolder(game, false);
        }
      }
    }
    return gameId;
  }

  /**
   * Copies the media of the medias folder next to the table into the media folders of the frontend, named after the
   * game. The medias folder is not changed.
   *
   * @param replace true to replace the existing media of the screens, false to skip screens that already have media for
   *                this game name
   * @return the number of imported files
   */
  public int importMediasFolder(@NonNull Game game, boolean replace) {
    return importMedias(game, frontendService.getImportableMedias(game.getEmulator(), game.getGameFile()), replace);
  }

  private int importMedias(@NonNull Game game, @NonNull Map<VPinScreen, List<File>> medias, boolean replace) {
    int count = 0;
    for (Map.Entry<VPinScreen, List<File>> entry : medias.entrySet()) {
      VPinScreen screen = entry.getKey();
      if (replace) {
        count += replaceMedia(game, screen, entry.getValue());
        continue;
      }
      if (frontendService.getMediaFiles(game, screen).stream().anyMatch(f -> isMediaNamedAfter(f, game.getGameName()))) {
        LOG.info("Skipped media import of screen {} for \"{}\", it already has media.", screen, game.getGameDisplayName());
        continue;
      }
      for (File file : entry.getValue()) {
        try {
          String suffix = FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT);
          File target = frontendService.getFrontendConnector().getMediaAccessStrategy().createMedia(game, screen, suffix, true);
          org.apache.commons.io.FileUtils.copyFile(file, target);
          target = CommonImageUtil.convertWebPToPngIfNeeded(target);
          LOG.info("Imported media \"{}\" to \"{}\"", file.getAbsolutePath(), target.getAbsolutePath());
          count++;
          notifyGameScreenAssetsChanged(game.getId(), screen, target);
        }
        catch (Exception e) {
          LOG.error("Failed to import media \"{}\": {}", file.getAbsolutePath(), e.getMessage(), e);
        }
      }
    }
    if (count > 0) {
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.FRONTEND_MEDIA, null);
    }
    return count;
  }

  /**
   * Replaces the media of a screen. The new files are copied to a temporary folder first, so that the existing ones are
   * only deleted when the new ones could be read.
   *
   * @return the number of new files
   */
  private int replaceMedia(@NonNull Game game, @NonNull VPinScreen screen, @NonNull List<File> files) {
    File tempFolder = null;
    int count = 0;
    try {
      tempFolder = Files.createTempDirectory("vpin-studio-medias").toFile();
      List<File> tempFiles = new ArrayList<>();
      for (File file : files) {
        File tempFile = new File(tempFolder, tempFiles.size() + "." + FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT));
        org.apache.commons.io.FileUtils.copyFile(file, tempFile);
        tempFiles.add(CommonImageUtil.convertWebPToPngIfNeeded(tempFile));
      }

      deleteMedia(game.getId(), screen);
      for (File tempFile : tempFiles) {
        File target = frontendService.getFrontendConnector().getMediaAccessStrategy().createMedia(game, screen, FilenameUtils.getExtension(tempFile.getName()), true);
        org.apache.commons.io.FileUtils.copyFile(tempFile, target);
        LOG.info("Imported media \"{}\"", target.getAbsolutePath());
        count++;
        notifyGameScreenAssetsChanged(game.getId(), screen, target);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to replace the media of screen {} for \"{}\": {}", screen, game.getGameDisplayName(), e.getMessage(), e);
    }
    finally {
      if (tempFolder != null) {
        org.apache.commons.io.FileUtils.deleteQuietly(tempFolder);
      }
    }
    return count;
  }

  /**
   * Extracts the medias folder of a table archive (VPX 10.8.1 layout) next to the installed table, if this has its own
   * folder. Files named after the table or the table folder of the archive are renamed for the installed table,
   * otherwise neither VPX nor Standalone mode would find them. Existing files are only overwritten when the table is
   * replaced.
   */
  public void installMediasFolder(@NonNull UploadDescriptor uploadDescriptor, @NonNull UploaderAnalysis analysis, @NonNull Game game) {
    List<String> entries = analysis.getTableMediasFiles();
    GameEmulator emulator = game.getEmulator();
    if (entries.isEmpty() || emulator == null || !game.isVpxGame()) {
      return;
    }
    boolean standalone = frontendService.getFrontendConnector().getMediaAccessStrategy() instanceof StandaloneMediaAccessStrategy;
    if (!standalone && (!emulator.isPerTableFileStructureSupported() || !FolderLookupService.isOwnTableFolder(game.getGameFolder(), emulator.getGamesFolder()))) {
      return;
    }

    File archive = new File(uploadDescriptor.getTempFilename());
    File mediasFolder = new File(game.getGameFolder(), VpxMediasFolder.NAME);
    String archiveTableName = FilenameUtils.getBaseName(analysis.getTableFileName(uploadDescriptor.getOriginalUploadFileName()));
    String archiveFolderName = analysis.getTableFolderName();
    boolean replace = UploadType.uploadAndReplace.equals(uploadDescriptor.getUploadType());
    int count = 0;
    for (String entry : entries) {
      String name = FilenameUtils.getName(entry);
      String renamed = StandaloneMediaAccessStrategy.renameMediaFileName(name, archiveTableName, StandaloneMediaAccessStrategy.getTableFileName(game));
      if (renamed == null && archiveFolderName != null) {
        renamed = StandaloneMediaAccessStrategy.renameMediaFileName(name, archiveFolderName, StandaloneMediaAccessStrategy.getMediaName(game));
      }
      File target = new File(mediasFolder, renamed != null ? renamed : name);
      if (target.exists() && !replace) {
        continue;
      }
      if (PackageUtil.unpackTargetFile(archive, target, entry)) {
        count++;
      }
      else {
        LOG.error("Failed to unpack \"{}\" to {}", entry, target.getAbsolutePath());
      }
    }
    LOG.info("Installed {} media file(s) of the archive into \"{}\"", count, mediasFolder.getAbsolutePath());
  }

  /**
   * True for "name.ext", "name01.ext" and "name(SCREEN3).ext": PinballX and PinballY also return the media of games
   * whose name only starts with the given one.
   */
  static boolean isMediaNamedAfter(@NonNull File file, @NonNull String gameName) {
    String baseName = FilenameUtils.getBaseName(file.getName());
    return StringUtils.startsWithIgnoreCase(baseName, gameName) && baseName.substring(gameName.length()).matches("\\d{0,2}(\\(.*\\))?");
  }

  /**
   * Links the game with the VPS table of its information file (see {@link VpxTableInfoFile}), if it has one with a VPS
   * id that exists in the VPS database.
   *
   * @param vpsVersionId the version to link, see {@link #getTableInfoVpsVersionId(Game)}. Without it, an auto-match
   *                     without overwrite finds the version.
   * @return true if the game was linked
   */
  private boolean linkTableInfoVpsId(@NonNull Game game, @Nullable String vpsVersionId) {
    File gameFile = game.getGameFile();
    if (!game.isVpxGame() || gameFile == null) {
      return false;
    }
    VpxTableInfoFile info = VpxTableInfoFile.read(gameFile);
    if (info == null || !linkVpsTable(game, info.getVpsId(), vpsVersionId)) {
      return false;
    }
    LOG.info("Linked \"{}\" with VPS table {} of its information file.", game.getGameDisplayName(), info.getVpsId());
    return true;
  }

  /**
   * @return the VPS version id of the information file of the game, null if it does not belong to the VPS table of the file
   */
  @Nullable
  private String getTableInfoVpsVersionId(@NonNull Game game) {
    String versionId = frontendService.getTableInfoVpsVersionId(game.getId());
    String vpsTableId = versionId != null ? frontendService.getTableInfoVpsId(game.getId()) : null;
    VpsTable vpsTable = vpsTableId != null ? vpsService.getTableById(vpsTableId) : null;
    VpsTableVersion version = vpsTable != null ? vpsTable.getTableVersionById(versionId) : null;
    return version != null ? version.getId() : null;
  }

  /**
   * Links the VPS version selected in the upload dialog, if it belongs to the VPS table of the game.
   */
  private void linkSelectedVpsVersion(@NonNull Game game, @NonNull UploadDescriptor uploadDescriptor) {
    String vpsTableId = uploadDescriptor.getVpsTableId();
    String vpsVersionId = uploadDescriptor.getVpsVersionId();
    if (StringUtils.isEmpty(vpsVersionId) || StringUtils.isEmpty(vpsTableId) || !vpsTableId.equals(game.getExtTableId())
        || vpsVersionId.equals(game.getExtTableVersionId())) {
      return;
    }
    VpsTable vpsTable = vpsService.getTableById(vpsTableId);
    if (vpsTable == null || vpsTable.getTableVersionById(vpsVersionId) == null) {
      LOG.warn("The selected VPS version {} of table {} does not exist, keeping the matched one.", vpsVersionId, vpsTableId);
      return;
    }
    gameService.vpsLink(game.getId(), vpsTableId, vpsVersionId);
    game.setExtTableVersionId(vpsVersionId);
  }

  /**
   * @return false if there is no such VPS table
   */
  private boolean linkVpsTable(@NonNull Game game, @Nullable String vpsTableId, @Nullable String vpsVersionId) {
    if (StringUtils.isEmpty(vpsTableId) || vpsService.getTableById(vpsTableId) == null) {
      return false;
    }
    if (!vpsTableId.equals(game.getExtTableId())) {
      gameService.vpsLink(game.getId(), vpsTableId, vpsVersionId);
      game.setExtTableId(vpsTableId);
      game.setExtTableVersionId(vpsVersionId);
    }
    return true;
  }

  /**
   * Finishes the installation of a new table: when it uses the VPX 10.8.1 file layout, the VPS id of its information
   * file is linked and a missing ROM, ALT sound and ALT color is copied from the shared VPinMAME folder next to it, also
   * its alias, alternate ROMs, NVRAM, .cfg files and samples, see {@link GameMoveCopyService#copySharedPinMameFiles(Game)}.
   * With {@link ServerSettings#isCopySharedRomFiles()} disabled, a table without a ROM of its own keeps using the shared
   * folder. ALT sound and ALT color are still copied, the plugins of VPX 10.9 do not read them from there.
   */
  public void completePerTableInstallation(@NonNull Game game) {
    completePerTableInstallation(game, true);
  }

  /**
   * @param linkVps false to not link the VPS id of the information file, e.g. for uploads without auto-match
   */
  public void completePerTableInstallation(@NonNull Game game, boolean linkVps) {
    completePerTableInstallation(game, linkVps, null);
  }

  /**
   * @param copySharedRomFiles the choice made for this table, null to use {@link ServerSettings#isCopySharedRomFiles()}
   */
  public void completePerTableInstallation(@NonNull Game game, boolean linkVps, @Nullable Boolean copySharedRomFiles) {
    if (!game.isVpxGame() || !folderLookupService.isPerTableFileStructure(game)) {
      return;
    }

    if (linkVps && StringUtils.isEmpty(game.getExtTableId())) {
      linkTableInfoVpsId(game, getTableInfoVpsVersionId(game));
    }

    File altSound = folderLookupService.copySharedAltSoundToTableFolder(game);
    if (altSound != null) {
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_SOUND, altSound.getName());
    }

    List<File> altColor = folderLookupService.copySharedAltColorToTableFolder(game);
    if (!altColor.isEmpty()) {
      if (altColorService.getAltColorType(game) == AltColorTypes.pac && folderLookupService.isVniPluginUsed(game)) {
        try {
          altColorService.convertPacFile(game);
        }
        catch (IOException e) {
          LOG.error("Failed to convert the .pac file of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
        }
      }
      altColorService.convertInstalledSerumFile(game);
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_COLOR, altColor.get(0).getName());
    }

    // last, the table may not be in the per table layout anymore if it uses the shared folder
    boolean copyFiles = copySharedRomFiles != null ? copySharedRomFiles
        : preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class).isCopySharedRomFiles();
    if (!copyFiles && folderLookupService.useSharedPinMameFolder(game)) {
      gameMoveCopyService.writeSharedRomAlias(game);
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ROM, null);
      return;
    }

    File rom = folderLookupService.copySharedRomToTableFolder(game);
    if (rom != null) {
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ROM, FilenameUtils.getBaseName(rom.getName()));
    }
    gameMoveCopyService.copySharedPinMameFiles(game);
  }

  public VpsMatch autoMatch(int gameId, boolean overwrite) {
    Game game = gameService.getGame(gameId);
    return autoMatch(game, overwrite, false);
  }

  /**
   * moved from VpsService to break circular dependency.
   */
  public VpsMatch autoMatch(Game game, boolean overwrite, boolean simulate) {
    return autoMatch(game, overwrite, simulate, false);
  }

  /**
   * @param overwriteMetadata if true, the table metadata is overwritten with the data of the matched VPS entry
   */
  public VpsMatch autoMatch(Game game, boolean overwrite, boolean simulate, boolean overwriteMetadata) {
    VpsMatch vpsMatch = vpsService.autoMatch(game, overwrite);
    if (vpsMatch != null && !simulate) {
      gameService.vpsLink(game.getId(), vpsMatch.getExtTableId(), vpsMatch.getExtTableVersionId());
      //immediately re-apply the new match since the post processing access it
      game.setExtTableId(vpsMatch.getExtTableId());
      game.setExtTableVersionId(vpsMatch.getExtTableVersionId());
      if (StringUtils.isNotEmpty(vpsMatch.getVersion())) {
        fixGameVersion(game.getId(), vpsMatch.getVersion(), false);
      }

      if (overwriteMetadata) {
        TableDetails tableDetails = getTableDetails(game.getId());
        if (tableDetails != null) {
          frontendService.autoFill(game, tableDetails, vpsMatch.getExtTableId(), vpsMatch.getExtTableVersionId(), false, true);
        }
      }
    }
    return vpsMatch;
  }

  /**
   * Removes the VPS link of the game and the table data that has been filled from it.
   */
  public void resetVpsLink(int gameId) {
    Game game = gameService.getGame(gameId);
    TableDetails tableDetails = getTableDetails(gameId);
    if (game != null && tableDetails != null && !StringUtils.isEmpty(game.getExtTableId())) {
      frontendService.removeVpsData(game, tableDetails, game.getExtTableId(), game.getExtTableVersionId());
      saveTableDetails(tableDetails, gameId, false);
    }
    // must be last, saving the table details writes the VPS ids they still have
    gameService.vpsLink(gameId, null, null);
  }

  public void fixGameVersion(int gameId, String version, boolean overwrite) {
    // keep track of the version  in the internal database
    if (gameService.fixVersion(gameId, version, overwrite)) {
      // update the table in the frontend
      TableDetails tableDetails = getTableDetails(gameId);
      if (tableDetails != null) {
        tableDetails.setGameVersion(version);
        saveTableDetails(tableDetails, gameId, false);
      }
    }
  }

  public TableDetails getTableDetails(int gameId) {
    return frontendService.getTableDetails(gameId);
  }


  public synchronized TableDetails saveTableDetails(TableDetails updatedTableDetails, int gameId, boolean renamingChecks) {
    //fetch existing data first
    TableDetails originalTableDetails = getTableDetails(gameId);
    Game game = frontendService.getOriginalGame(gameId);

    //fix input and save input
    String gameFilename = updatedTableDetails.getGameFileName();
    if (game.isVpxGame() && (!gameFilename.endsWith(".vpx") && !gameFilename.endsWith(".vpt"))) {
      gameFilename = gameFilename + ".vpx";
      updatedTableDetails.setGameFileName(gameFilename);
    }
    else if (game.isFpGame() && !gameFilename.endsWith(".fpt")) {
      gameFilename = gameFilename + ".fpt";
      updatedTableDetails.setGameFileName(gameFilename);
    }

    gameService.fixVersion(gameId, updatedTableDetails.getGameVersion(), true);
    frontendService.saveTableDetails(gameId, updatedTableDetails);

    //for upload and replace, we do not need any renaming
    if (game.isVpxGame() || game.isFpGame()) {
      if (!renamingChecks) {
        if (game.isVpxGame()) {
          runHighscoreRefreshCheck(game, originalTableDetails, updatedTableDetails);
        }
        return updatedTableDetails;
      }

      //rename game filename which results in renaming VPX related files
      if (!updatedTableDetails.getGameFileName().equals(originalTableDetails.getGameFileName())) {
        String name = FilenameUtils.getBaseName(updatedTableDetails.getGameFileName());
        String existingName = FilenameUtils.getBaseName(game.getGameFile().getName());
        if (!existingName.equalsIgnoreCase(name)) {
          //a swapped VR ini would be renamed as the desktop ini and leave the parked desktop ini behind
          vrService.restoreTableIni(game);
          if (game.getGameFile().exists()) {
            de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(game.getGameFile(), name);
          }

          // rename all versions of the backglass named after the table, of all types (.directb2s, .B2SPro, "Table (1).directb2s"...)
          // a backglass named after the folder (VPX 10.8.1) is shared by the tables of the folder, it keeps its name
          File tableFolder = game.getGameFile().getParentFile();
          File[] backglassFiles = tableFolder != null ? tableFolder.listFiles(f -> f.isFile()
              && de.mephisto.vpin.restclient.directb2s.BackglassFileType.isBackglassFile(f.getName())
              && FileUtils.baseUniqueFile(f.getName()).equalsIgnoreCase(existingName)) : null;
          if (backglassFiles != null && backglassFiles.length > 0) {
            for (File backglassFile : backglassFiles) {
              if (FileUtils.assetRename(backglassFile, existingName, name)) {
                BackglassDisplaysFile.renamed(backglassFile, new File(tableFolder, name + backglassFile.getName().substring(existingName.length())));
              }
            }

            // update the backglass cache, the backglass versions of the game are resolved from it
            String relativeFolder = FilenameUtils.getPath(game.getGameFileName());
            String extension = FilenameUtils.getExtension(backglassFiles[0].getName());
            backglassService.removeDirectB2SAndVersions(game.getEmulatorId(), relativeFolder + existingName + "." + extension);
            backglassService.getDirectB2SAndVersions(game.getEmulatorId(), relativeFolder + name + "." + extension);
          }

          if (game.getPOVFile().exists()) {
            de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(game.getPOVFile(), name);
          }

          if (game.getResFile().exists() && de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(game.getResFile(), name)
              && backglassFiles != null && backglassFiles.length > 0) {
            // the frame is named after the renamed backglass and referenced by its absolute path
            String b2sSuffix = de.mephisto.vpin.restclient.directb2s.BackglassFileType.DIRECTB2S.getSuffix();
            ScreenResFrame.relocateFrame(new File(tableFolder, name + ".res"),
                new File(tableFolder, existingName + b2sSuffix), new File(tableFolder, name + b2sSuffix), true);
          }

          if (game.getIniFile().exists()) {
            de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(game.getIniFile(), name);
          }

          //renameToBaseName() would turn "<table>.vr.ini" into "<name>.ini"
          for (File vrIniFile : game.getVRIniFiles()) {
            de.mephisto.vpin.restclient.util.FileUtils.rename(vrIniFile, VRTableIniSwapper.getVRIniFile(
                new File(game.getGameFolder(), name + ".ini"), VRTableIniSwapper.findSuffix(vrIniFile.getName())));
          }

          if (game.getBAMCfgFile().exists()) {
            de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(game.getBAMCfgFile(), name);
          }

          if (game.getVBSFile().exists()) {
            de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(game.getVBSFile(), name);
          }

          //VPX 10.8.1+: the ini of the VPX profile (<table><profile>.ini) and the script overrides of the user and
          //scripts folder are found by the table name too
          if (game.isIniFallbackSupported()) {
            File gameFolder = game.getGameFile().getParentFile();
            String profile = game.getIniProfile();
            if (StringUtils.isNotEmpty(profile)) {
              File profileIni = new File(gameFolder, existingName + profile + ".ini");
              File renamedProfileIni = new File(gameFolder, name + profile + ".ini");
              if (profileIni.isFile() && !renamedProfileIni.exists()) {
                de.mephisto.vpin.restclient.util.FileUtils.rename(profileIni, renamedProfileIni);
              }
            }
            for (String overrideFolder : new String[]{"user", "scripts"}) {
              File overrideVbs = new File(new File(gameFolder, overrideFolder), existingName + ".vbs");
              File renamedVbs = new File(overrideVbs.getParentFile(), name + ".vbs");
              if (overrideVbs.isFile() && !renamedVbs.exists()) {
                de.mephisto.vpin.restclient.util.FileUtils.rename(overrideVbs, renamedVbs);
              }
            }
          }

          //an information file named after the table file (VPX 10.8.1), one named after the folder keeps its name
          File infoFile = new File(game.getGameFile().getParentFile(), existingName + "." + VpxTableInfoFile.SUFFIX);
          if (infoFile.isFile()) {
            de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(infoFile, name);
          }

          //Nixie and ScoreView plugin layouts of VPX 10.8.1+, named after the table file
          for (String suffix : GameMoveCopyService.TABLE_SIDECAR_SUFFIXES) {
            File sidecarFile = new File(game.getGameFile().getParentFile(), existingName + "." + suffix);
            if (sidecarFile.isFile()) {
              de.mephisto.vpin.restclient.util.FileUtils.renameToBaseName(sidecarFile, name);
            }
          }
          NixiePictures.rename(game.getGameFile().getParentFile(), existingName, name);

          //media of the medias folder named after the table file, e.g. captured by the built-in frontend of VPX
          if (game.isVpxGame() && tableFolder != null) {
            StandaloneMediaAccessStrategy.renameTableMedia(tableFolder, existingName, name);
          }

          String oldFileName = originalTableDetails.getGameFileName();
          String pinVolKey = PinVolService.getKey(game, oldFileName);
          boolean pinVolKeyShared = gameService.getKnownGames(-1).stream()
              .anyMatch(g -> g.getId() != game.getId() && pinVolKey.equals(resolve(o -> PinVolService.getKey(o, o.getGameFileName()), g)));
          pinVolService.rename(game, oldFileName, updatedTableDetails.getGameFileName(), pinVolKeyShared);
          LOG.info("Finished game file renaming from \"{}\" to \"{}\"", originalTableDetails.getGameFileName(), updatedTableDetails.getGameFileName());
        }
        else {
          //revert to old value
          updatedTableDetails.setGameFileName(originalTableDetails.getGameFileName());
          frontendService.saveTableDetails(gameId, updatedTableDetails);
          LOG.info("Renaming game file from \"{}\" to \"{}\" failed, game file renaming failed.", originalTableDetails.getGameFileName(), updatedTableDetails.getGameFileName());
        }
      }
    }


    //rename the game name, which results in renaming all assets
    if (!updatedTableDetails.getGameName().equals(originalTableDetails.getGameName())) {
      renameGameMedia(game, originalTableDetails.getGameName(), updatedTableDetails.getGameName());
    }

    if (game.isVpxGame()) {
      runHighscoreRefreshCheck(game, originalTableDetails, updatedTableDetails);
    }

    gameLifecycleService.notifyGameDataChanged(game.getId(), originalTableDetails, updatedTableDetails);
    if (game.isVpxGame()) {
      //the table file may have been renamed after the table details were saved
      frontendService.writeTableInfoFile(gameId, updatedTableDetails);
    }

    return updatedTableDetails;
  }


  public void runHighscoreRefreshCheck(Game game, TableDetails oldDetails, TableDetails newDetails) {
    boolean romChanged = !Strings.CI.equals(oldDetails.getRomName(), newDetails.getRomName());
    boolean hsChanged = !Strings.CI.equals(oldDetails.getHsFilename(), newDetails.getHsFilename());

    if (romChanged || hsChanged) {
      LOG.info("Game highscore data fields have been changed, triggering score check.");
      highscoreService.scanScore(game, EventOrigin.USER_INITIATED);
      cardService.generateHighscoreCard(game);
    }
  }

  public void uploadAndReplace(File temporaryVPXFile, UploadDescriptor uploadDescriptor, UploaderAnalysis analysis) throws Exception {
    GameEmulator gameEmulator = emulatorService.getGameEmulator(uploadDescriptor.getEmulatorId());
    if (gameEmulator == null) {
      throw new Exception("No emulator found for id " + uploadDescriptor.getEmulatorId() + " to replace table for.");
    }

    TableDetails tableDetails = getTableDetails(uploadDescriptor.getGameId());
    if (tableDetails == null) {
      throw new Exception("No table details found for the selected game to replace (ID: " + uploadDescriptor.getGameId() + ").");
    }
    tableDetails.setEmulatorId(gameEmulator.getId()); //update emulator id in case it has changed too

    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    boolean keepExistingFilename = serverSettings.isVpxKeepFileNames();
    boolean keepExistingDisplayName = serverSettings.isVpxKeepDisplayNames();
    boolean keepCopy = serverSettings.isBackupTableOnOverwrite();
    boolean keepModificationDate = serverSettings.isKeepModificationDate();
    boolean autoFill = uploadDescriptor.isAutoFill();

    //create backup first and delete existing table
    File existingVPXFile = new File(gameEmulator.getGamesDirectory(), tableDetails.getGameFileName());
    long existingModificationDate = existingVPXFile.lastModified();
    if (existingVPXFile.exists()) {
      if (keepCopy) {
        backupReplacedFile(gameEmulator, existingVPXFile);
      }

      if (!existingVPXFile.delete()) {
        LOG.error("Failed to delete existing old game file \"{}\"", existingVPXFile.getAbsolutePath());
        throw new Exception("Failed to delete existing old game file \"" + existingVPXFile.getName() + "\"");
      }
    }
    else {
      LOG.warn("VPX file to overwrite \"{}\" was not found.", existingVPXFile.getAbsolutePath());
    }

    //delete existing .vbs file, unless a backup is restored without its script
    boolean deleteVbs = !uploadDescriptor.isBackupRestoreMode()
        || preferencesService.getJsonPreference(PreferenceNames.BACKUP_RESTORE_SETTINGS, BackupRestoreSettings.class).isVbs();
    Game replacedGame = gameService.getGame(uploadDescriptor.getGameId());
    // the other script folders of a backup are restored with the table folder
    boolean searchOverrides = !uploadDescriptor.isBackupRestoreMode() && replacedGame != null && replacedGame.isVpxGame() && replacedGame.isIniFallbackSupported();
    if (deleteVbs) {
      deleteScriptOverrides(gameEmulator, existingVPXFile, searchOverrides, keepCopy);
    }

    //Determine target name
    File target = new File(existingVPXFile.getParentFile(), existingVPXFile.getName());
    if (!keepExistingFilename) {
      String vpxFileName = analysis.getTableFileName(uploadDescriptor.getOriginalUploadFileName());
      if (vpxFileName == null) {
        vpxFileName = uploadDescriptor.getOriginalUploadFileName();
      }
      target = new File(existingVPXFile.getParentFile(), vpxFileName);
      LOG.info("Resolved target VPX file \"{}\"", target.getAbsolutePath());
    }

    //copy file
    org.apache.commons.io.FileUtils.copyFile(temporaryVPXFile, target);
    LOG.info("Copied temporary VPX file \"{}\" to target \"{}\"", temporaryVPXFile.getAbsolutePath(), target.getAbsolutePath());

    //keep modification date
    if (keepModificationDate) {
      boolean b = target.setLastModified(existingModificationDate);
      if (b) {
        LOG.info("Reverted modification of VPX file \"{}\" to \"{}\"", temporaryVPXFile.getAbsolutePath(), OffsetDateTime.ofInstant(Instant.ofEpochMilli(existingModificationDate), ZoneId.systemDefault()));
      }
      else {
        LOG.warn("Revetring modification of VPX file \"{}\" failed.", temporaryVPXFile.getAbsolutePath());
      }
    }


    //delete possibly existing .vbs file that matches with the new name
    if (deleteVbs) {
      deleteScriptOverrides(gameEmulator, target, searchOverrides, keepCopy);
    }

    //update frontend table database entry
    //if the VPX file is inside a subfolder, we have to prepend the folder name
    String name = target.getName();
    String oldName = tableDetails.getGameFileName();
    int separatorIndex = FileUtils.lastSeparatorIndex(oldName);
    if (separatorIndex >= 0) {
      name = oldName.substring(0, separatorIndex + 1) + target.getName();
    }

    LOG.info("Updated database filename to \"{}\"", name);
    tableDetails.setGameFileName(name);
    if (!keepExistingDisplayName) {
      tableDetails.setGameDisplayName(FilenameUtils.getBaseName(analysis.getTableFileName(uploadDescriptor.getOriginalUploadFileName())));
    }

    saveTableDetails(tableDetails, uploadDescriptor.getGameId(), !keepExistingFilename);
    frontendService.updateTableFileUpdated(uploadDescriptor.getGameId());

    Game game = gameService.scanGame(uploadDescriptor.getGameId(), true);
    if (game != null) {
      gameService.resetUpdate(game.getId(), VpsDiffTypes.tableNewVPX);
      gameService.resetUpdate(game.getId(), VpsDiffTypes.tableNewVersionVPX);

      if (uploadDescriptor.isAutoFill()) {
        autoMatch(game, true, false);
      }

      tableDetails = getTableDetails(game.getId());
      if (tableDetails != null && autoFill) {
        frontendService.autoFill(game, tableDetails, false);
      }

      if (uploadDescriptor.isBackupRestoreMode()) {
        restoreBackupData(game, uploadDescriptor, analysis, true);
      }
      else {
        TableDataUtil.setMappedFieldValue(tableDetails, serverSettings.getMappingPatchVersion(), uploadDescriptor.getPatchVersion());
        frontendService.saveTableDetails(game.getId(), tableDetails);
      }
      LOG.info("Import of \"{}\" successful.", game.getGameDisplayName());
    }
  }

  /**
   * Replaces the table file with its patched version. The name, the table data and all files next to it are kept, except the
   * script override: VPX would run it instead of the patched script.
   */
  public void replaceWithPatchedTable(@NonNull Game game, @NonNull File patchedFile, @NonNull UploadDescriptor uploadDescriptor) throws Exception {
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    GameEmulator gameEmulator = game.getEmulator();
    File gameFile = game.getGameFile();
    long modificationDate = gameFile.lastModified();
    boolean keepCopy = serverSettings.isBackupTableOnOverwrite();
    if (keepCopy) {
      backupReplacedFile(gameEmulator, gameFile);
    }

    if (!gameFile.delete()) {
      throw new UnsupportedOperationException("Failed to delete existing game file \"" + gameFile.getAbsolutePath() + "\"");
    }
    org.apache.commons.io.FileUtils.copyFile(patchedFile, gameFile);
    LOG.info("Replaced game file {} with {}", gameFile.getAbsolutePath(), patchedFile.getAbsolutePath());
    if (serverSettings.isKeepModificationDate() && !gameFile.setLastModified(modificationDate)) {
      LOG.warn("Reverting the modification date of \"{}\" failed.", gameFile.getAbsolutePath());
    }
    deleteScriptOverrides(gameEmulator, gameFile, game.isVpxGame() && game.isIniFallbackSupported(), keepCopy);

    frontendService.updateTableFileUpdated(game.getId());
    gameService.scanGame(game.getId(), true);

    if (!StringUtils.isEmpty(uploadDescriptor.getPatchVersion())) {
      TableDetails tableDetails = getTableDetails(game.getId());
      if (tableDetails != null) {
        TableDataUtil.setMappedFieldValue(tableDetails, serverSettings.getMappingPatchVersion(), uploadDescriptor.getPatchVersion());
        frontendService.saveTableDetails(game.getId(), tableDetails);
      }
    }
  }

  private static void backupReplacedFile(@NonNull GameEmulator gameEmulator, @NonNull File file) throws IOException {
    File tableBackupsFolder = gameEmulator.getTableBackupsFolder();
    tableBackupsFolder.mkdirs();
    String format = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss").format(OffsetDateTime.now());
    File backup = new File(tableBackupsFolder, FilenameUtils.getBaseName(file.getName()) + "[" + format + "]." + FilenameUtils.getExtension(file.getName()));
    // the script overrides of a table have the same name
    backup = de.mephisto.vpin.restclient.util.FileUtils.uniqueFile(backup);
    org.apache.commons.io.FileUtils.copyFile(file, backup);
    LOG.info("Created backup of the replaced file \"{}\"", backup.getAbsolutePath());
  }

  /**
   * Deletes the .vbs files VPX would run instead of the script of the new table file.
   *
   * @param searchOverrides true to search them like VPX 10.8.1 and newer, see {@link Game#findEffectiveVBSFile(File)}. The
   *                        script named after the folder is kept if there are other tables in it.
   */
  static void deleteScriptOverrides(@NonNull GameEmulator gameEmulator, @NonNull File gameFile, boolean searchOverrides, boolean backup) {
    String name = FilenameUtils.getBaseName(gameFile.getName()) + ".vbs";
    File script = new File(gameFile.getParentFile(), name);
    while (true) {
      if (script.isFile()) {
        if (!script.getName().equalsIgnoreCase(name) && hasOtherTables(gameFile)) {
          LOG.warn("Kept the script \"{}\", other tables use it too.", script.getAbsolutePath());
          return;
        }
        try {
          if (backup) {
            backupReplacedFile(gameEmulator, script);
          }
        }
        catch (IOException e) {
          LOG.error("Kept the script \"{}\", the backup failed: {}", script.getAbsolutePath(), e.getMessage(), e);
          return;
        }
        if (!script.delete()) {
          LOG.error("Failed to delete existing .vbs file \"{}\"", script.getAbsolutePath());
          return;
        }
        LOG.info("Deleted the script \"{}\" of the replaced table", script.getAbsolutePath());
      }
      if (!searchOverrides) {
        return;
      }
      script = Game.findEffectiveVBSFile(gameFile);
      if (!script.isFile()) {
        return;
      }
    }
  }

  private static boolean hasOtherTables(@NonNull File gameFile) {
    File[] tables = gameFile.getAbsoluteFile().getParentFile().listFiles(file -> file.isFile()
        && FilenameUtils.isExtension(file.getName().toLowerCase(), "vpx") && !file.getName().equalsIgnoreCase(gameFile.getName()));
    return tables != null && tables.length > 0;
  }

  public void uploadAndImport(File temporaryVPXFile, UploadDescriptor uploadDescriptor, UploaderAnalysis analysis) throws Exception {
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    GameEmulator gameEmulator = emulatorService.getGameEmulator(uploadDescriptor.getEmulatorId());

    String tableFileName = uploadDescriptor.getOriginalUploadFileName();
    for (String archiveSuffix : PackageUtil.ARCHIVE_SUFFIXES) {
      if (FilenameUtils.getExtension(uploadDescriptor.getTempFilename()).equalsIgnoreCase(archiveSuffix)) {
        tableFileName = analysis.getTableFileName(uploadDescriptor.getOriginalUploadFileName());
        break;
      }
    }

    // an archive packed in the VPX 10.8.1 file layout (also used by VPX 10.9) is installed in this layout too, when
    // the VPX version of the emulator supports it: all the table files go into the folder of the table
    boolean perTableArchive = analysis != null && !uploadDescriptor.isBackupRestoreMode() && analysis.isPerTableLayout()
        && gameEmulator.isPerTableFileStructureSupported();

    File tablesFolder = gameEmulator.getGamesFolder();
    if (uploadDescriptor.isFolderBasedImport()) {
      LOG.info("Using folder based import.");
      String subFolderName = uploadDescriptor.getSubfolderName();
      if (StringUtils.isEmpty(subFolderName)) {
        subFolderName = FilenameUtils.getBaseName(uploadDescriptor.getOriginalUploadFileName());
      }
      tablesFolder = new File(tablesFolder, subFolderName);
      if (uploadDescriptor.isUniqueSubfolder()) {
        // another version of the table would share its NVRAM, user files, ... otherwise
        tablesFolder = FileUtils.uniqueFolder(tablesFolder);
      }
    }
    else if (perTableArchive) {
      String subFolderName = analysis.getTableFolderName();
      if (StringUtils.isEmpty(subFolderName)) {
        subFolderName = FilenameUtils.getBaseName(tableFileName);
      }
      LOG.info("Using folder based import, the archive uses the VPX 10.8.1 file layout.");
      tablesFolder = new File(tablesFolder, subFolderName);
    }
    else if (gameEmulator.isPerTableFileStructure()) {
      // emulators without the legacy file structure always keep the table files next to the table, so it needs its own
      // folder. For VPX 10.8.1+ with the shared VPinMAME folder, the subfolder is the choice of the user.
      LOG.info("Using folder based import, the emulator has no shared VPinMAME folder.");
      tablesFolder = new File(tablesFolder, FilenameUtils.getBaseName(tableFileName));
    }
    File targetVPXFile = FileUtils.uniqueFile(new File(tablesFolder, tableFileName));

    LOG.info("Resolve target VPX: {}", targetVPXFile.getAbsolutePath());
    org.apache.commons.io.FileUtils.copyFile(temporaryVPXFile, targetVPXFile);
    LOG.info("Copied for import '{}' to '{}'", temporaryVPXFile.getAbsolutePath(), targetVPXFile.getAbsolutePath());

    // a table in its own folder of a VPX 10.8.1+ emulator uses the per table layout, like a moved table: otherwise
    // its ROM, NVRAM, ... would go into the shared VPinMAME folders, which VPX 10.9 does not read by default.
    // Must exist before the table is scanned, so that the ROM, NVRAM, ALT sound, ... of the upload go next to it.
    // A restored backup only gets it on VPX 10.9, where the plugins do not read the shared folders; on VPX 10.8.1 it
    // goes back where it came from (BackupInstallerJob gives a backup of a 10.9 target its own folder).
    File tableFolder = targetVPXFile.getParentFile();
    boolean restore = uploadDescriptor.isBackupRestoreMode();
    if (perTableArchive || (gameEmulator.isVpxEmulator() && gameEmulator.isPerTableFileStructureSupported()
        && FolderLookupService.isOwnTableFolder(tableFolder, gameEmulator.getGamesFolder())
        && (!restore || EmulatorVersion.isVpx109CommandLine(gameEmulator.getEmulatorVersion()) || isPerTableBackup(analysis)))) {
      folderLookupService.createPerTableFileStructure(tableFolder);
      if (restore && analysis != null) {
        restoreTableAlias(analysis.getFile(), tableFolder);
      }
    }
    if (perTableArchive) {
      extractTableInfoFile(uploadDescriptor, analysis, targetVPXFile);
    }

    int returningGameId = frontendService.importGame(targetVPXFile, true, -1, gameEmulator.getId());
    if (returningGameId >= 0) {
      Game game = gameService.scanGame(returningGameId, true);
      if (game != null) {
        if (!uploadDescriptor.isBackupRestoreMode()) {
          if (uploadDescriptor.isAutoFill()) {
            // the VPS table of the upload dialog wins, then the VPS id of the information file of the archive: the
            // auto-match only adds the table version for them
            // read before the links below are written into the file
            String infoVpsId = perTableArchive ? frontendService.getTableInfoVpsId(game.getId()) : null;
            String infoVersionId = perTableArchive ? getTableInfoVpsVersionId(game) : null;
            boolean linked = linkVpsTable(game, uploadDescriptor.getVpsTableId(), null) || (perTableArchive && linkTableInfoVpsId(game, null));
            autoMatch(game, !linked, false);
            // the auto-match is still needed for the version of the table itself, but the VPS version of the file is exact
            if (infoVersionId != null && infoVpsId.equals(game.getExtTableId()) && !infoVersionId.equals(game.getExtTableVersionId())) {
              gameService.vpsLink(game.getId(), infoVpsId, infoVersionId);
              game.setExtTableVersionId(infoVersionId);
            }
            linkSelectedVpsVersion(game, uploadDescriptor);
          }

          TableDetails tableDetails = getTableDetails(game.getId());
          if (tableDetails != null && uploadDescriptor.isAutoFill()) {
            tableDetails = frontendService.autoFill(game, tableDetails, false);
          }

          TableDataUtil.setMappedFieldValue(tableDetails, serverSettings.getMappingPatchVersion(), uploadDescriptor.getPatchVersion());
          frontendService.saveTableDetails(game.getId(), tableDetails);
        }
        else {
          restoreBackupData(game, uploadDescriptor, analysis, false);
        }

        //a table uploaded to a VPX 10.8.1+ emulator gets an information file, even when no table details were saved
        frontendService.writeTableInfoFile(game.getId(), null);

        uploadDescriptor.setGameId(returningGameId);
        LOG.info("Import of \"{}\" successful.", game.getGameDisplayName());
      }
    }
  }

  /**
   * Restores the data of a backup that is not a file: the table details of the frontend, the backglass settings,
   * the VPin Studio data and the DMD device settings.
   *
   * @param replaced true when an installed table was replaced, its play statistics and competition are kept then
   */
  private void restoreBackupData(Game game, UploadDescriptor uploadDescriptor, UploaderAnalysis analysis, boolean replaced) throws Exception {
    //we have read the table details, including the mapping from the VPA file.
    TableDetails newTableDetails = getTableDetails(game.getId());
    TableDetails backedUpTableDetails = VpaArchiveUtil.readTableDetails(analysis.getFile());
    if (backedUpTableDetails != null && newTableDetails != null) {
      Integer backedUpNumberPlays = backedUpTableDetails.getNumberPlays();
      OffsetDateTime backedUpLastPlayed = backedUpTableDetails.getLastPlayed();
      backedUpTableDetails.setGameName(newTableDetails.getGameName());
      backedUpTableDetails.setGameFileName(newTableDetails.getGameFileName());
      if (replaced) {
        backedUpTableDetails.setDateAdded(newTableDetails.getDateAdded());
        backedUpTableDetails.setTourneyId(newTableDetails.getTourneyId());
        backedUpTableDetails.setLastPlayed(newTableDetails.getLastPlayed());
      }
      else {
        backedUpTableDetails.setDateAdded(OffsetDateTime.now());
        backedUpTableDetails.setTourneyId(null);
        backedUpTableDetails.setLastPlayed(null);
      }
      backedUpTableDetails.setEmulatorId(uploadDescriptor.getEmulatorId());
      frontendService.saveTableDetails(game.getId(), backedUpTableDetails);

      if (!replaced) {
        //the restored table gets a new game id, so the play stats of the backup must be written for it explicitly
        frontendService.restoreStats(game.getId(), backedUpNumberPlays, backedUpLastPlayed);
      }
    }
    else {
      LOG.warn("No table details found in backup \"{}\", keeping the current ones.", analysis.getFile().getName());
    }

    //the B2S settings are restored after the table ini, see UniversalUploadService#restoreTableIniSettings
    BackupSettings restoreSettings = preferencesService.getJsonPreference(PreferenceNames.BACKUP_RESTORE_SETTINGS, BackupRestoreSettings.class);
    if (restoreSettings.isStudioData()) {
      BackupDataStudio backupDataStudio = VpaArchiveUtil.readStudioDetails(analysis.getFile());
      if (backupDataStudio != null) {
        game.setComment(backupDataStudio.getComment());
        game.setCardDisabled(backupDataStudio.isCardsDisabled());
        game.setBackglassRandomized(backupDataStudio.isBackglassRandomized());
        game.setFpPinEvent(backupDataStudio.getFpPinEvent());
        game.setFpDmdExt(backupDataStudio.getFpDmdExt());
        game.setLcdTable(backupDataStudio.isLcdTable());
        game.setIgnoredValidations(ValidationState.toIds(backupDataStudio.getIgnoredValidations()));
        gameService.save(game);
        LOG.info("Restored VPin-Studio data for {}", game.getGameDisplayName());
      }
    }

    if (restoreSettings.isDmdDeviceData()) {
      DMDBackupData dmdBackupData = VpaArchiveUtil.readDMDDeviceData(analysis.getFile());
      if (dmdBackupData != null) {
        dmdDeviceIniService.restore(game, dmdBackupData);
      }
    }
  }

  /**
   * @return true if the backup is of a table in the VPX 10.8.1 layout, it contains the files of its table folder then
   */
  static boolean isPerTableBackup(@Nullable UploaderAnalysis analysis) {
    return analysis != null && analysis.getFileNamesWithPath().stream()
        .anyMatch(name -> name.equalsIgnoreCase(de.mephisto.vpin.restclient.backups.BackupPackageInfo.TABLE_FOLDER_ARCHIVE));
  }

  /**
   * Writes the ROM alias of a backup into pinmame/alias.txt of the table folder, the only alias file the PinMAME plugin
   * of VPX 10.9 reads for a table in the per table layout. Done before the table is scanned, otherwise its ROM would be
   * the alias name. It belongs to the table, so it is written whether or not the registry data is restored.
   */
  private void restoreTableAlias(@NonNull File archive, @NonNull File tableFolder) {
    try (net.lingala.zip4j.ZipFile zipFile = VpaArchiveUtil.createZipFile(archive)) {
      de.mephisto.vpin.restclient.backups.BackupMameData mameData = VpaArchiveUtil.readMameData(zipFile);
      if (mameData != null && StringUtils.isNotEmpty(mameData.getRom()) && StringUtils.isNotEmpty(mameData.getAlias())) {
        VPinMameRomAliasService.writeTableAlias(tableFolder, mameData.getRom(), mameData.getAlias());
        LOG.info("Restored the ROM alias {} → {} into \"{}\"", mameData.getAlias(), mameData.getRom(), tableFolder.getAbsolutePath());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to restore the ROM alias of \"{}\": {}", archive.getName(), e.getMessage(), e);
    }
  }

  /**
   * Extracts the information file of a table in the VPX 10.8.1 layout next to the installed table, named after the
   * table file or the table folder like in the archive, so that it is used for the frontend entry, see {@link VpxTableInfoFile}.
   */
  private void extractTableInfoFile(UploadDescriptor uploadDescriptor, UploaderAnalysis analysis, File targetVPXFile) {
    String infoEntry = analysis.getTableInfoFileWithPath();
    if (infoEntry == null) {
      return;
    }
    File archive = new File(uploadDescriptor.getTempFilename());
    // VPX only finds it if it is named after the table file or its folder, whose names may differ from the archive
    boolean namedAfterTable = FilenameUtils.getBaseName(infoEntry).equalsIgnoreCase(
        FilenameUtils.getBaseName(analysis.getTableFileName(uploadDescriptor.getOriginalUploadFileName())));
    String infoName = namedAfterTable ? FilenameUtils.getBaseName(targetVPXFile.getName()) : targetVPXFile.getParentFile().getName();
    File target = new File(targetVPXFile.getParentFile(), infoName + "." + VpxTableInfoFile.SUFFIX);
    try {
      if (!target.exists() && PackageUtil.unpackTargetFile(archive, target, infoEntry)) {
        LOG.info("Extracted table information file \"{}\"", target.getAbsolutePath());
        // Standalone mode links tables by this id, which is not wanted without auto-match
        if (!uploadDescriptor.isAutoFill()) {
          VpxTableInfoFile.removeVpsId(targetVPXFile);
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to extract table information file \"{}\": {}", infoEntry, e.getMessage());
    }
  }

  public void uploadAndClone(File temporaryVPXFile, UploadDescriptor uploadDescriptor, UploaderAnalysis analysis) throws Exception {
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);

    LOG.info("Starting cloning for {}", temporaryVPXFile.getAbsolutePath());
    GameEmulator gameEmulator = emulatorService.getGameEmulator(uploadDescriptor.getEmulatorId());
    TableDetails tableDetails = getTableDetails(uploadDescriptor.getGameId());
    tableDetails.setEmulatorId(gameEmulator.getId()); //update emulator id in case it has changed too

    boolean autoFill = uploadDescriptor.isAutoFill();

    File existingVPXFile = new File(gameEmulator.getGamesDirectory(), tableDetails.getGameFileName());
    if (!existingVPXFile.exists()) {
      throw new UnsupportedOperationException("The VPX file to clone \"" + tableDetails.getGameFileName() + "\" does not exist.");
    }

    //Determine target name
    File target = new File(existingVPXFile.getParentFile(), existingVPXFile.getName());
    File targetSubFolder = null;
    String fileName = target.getName();
    // emulators without the legacy file structure always keep the table files next to the table, so the clone needs its
    // own folder
    boolean folderBased = uploadDescriptor.isFolderBasedImport() || gameEmulator.isPerTableFileStructure();
    if (folderBased) {
      String subFolderName = uploadDescriptor.isFolderBasedImport() ? uploadDescriptor.getSubfolderName() : null;
      if (StringUtils.isEmpty(subFolderName)) {
        subFolderName = FilenameUtils.getBaseName(target.getName());
      }
      //use the parents parent so that we are back inside the tables folder
      targetSubFolder = new File(gameEmulator.getGamesFolder(), subFolderName);
      targetSubFolder = FileUtils.uniqueFolder(targetSubFolder);
      targetSubFolder.mkdirs();
      target = new File(targetSubFolder, target.getName());
      fileName = FileUtils.joinGameFileName(targetSubFolder.getName(), target.getName());

      LOG.info("Clone of {} is created into subfolder \"{}\"", existingVPXFile.getName(), targetSubFolder.getAbsolutePath());
    }
    else {
      target = FileUtils.uniqueFile(target);
      // the clone is created next to the original, which may be located in a subfolder
      fileName = FilenameUtils.getPath(tableDetails.getGameFileName()) + target.getName();
    }

    //copy file
    org.apache.commons.io.FileUtils.copyFile(temporaryVPXFile, target);
    LOG.info("Copied temporary VPX file \"{}\" to target \"{}\"", temporaryVPXFile.getAbsolutePath(), target.getAbsolutePath());


    // like every other table in its own folder, the clone uses the VPX 10.8.1 layout if it is supported
    boolean perTableClone = targetSubFolder != null && gameEmulator.isVpxEmulator() && gameEmulator.isPerTableFileStructureSupported();
    if (perTableClone) {
      gameMoveCopyService.prepareClone(gameService.getGame(uploadDescriptor.getGameId()), targetSubFolder);
    }

    int returningGameId = frontendService.importGame(target, true, -1, gameEmulator.getId());
    if (returningGameId >= 0) {
      Game importedGame = gameService.scanGame(returningGameId, true);
      Game original = gameService.getGame(uploadDescriptor.getGameId());

      //update table details after new entry creation
      TableDetails tableDetailsClone = getTableDetails(returningGameId);
      tableDetailsClone.setEmulatorId(gameEmulator.getId()); //update emulator id in case it has changed too
      tableDetailsClone.setGameFileName(fileName);
      tableDetailsClone.setGameDisplayName(original.getGameDisplayName() + " (cloned)");
      tableDetailsClone.setGameName(importedGame.getGameName()); //update the game name since this has changed
      TableDataUtil.setMappedFieldValue(tableDetailsClone, serverSettings.getMappingPatchVersion(), uploadDescriptor.getPatchVersion());

      saveTableDetails(tableDetailsClone, returningGameId, false);
      frontendService.updateTableFileUpdated(returningGameId);
      frontendService.copyStats(original.getId(), returningGameId);
      LOG.info("Created database clone entry with game name \"{}\"", tableDetailsClone.getGameName());

      //clone media
      LOG.info("Cloning assets from game name \"{}\" to \"{}\"", original.getGameName(), importedGame.getGameName());
      cloneGameMedia(original, importedGame);

      //clone additional files, the desktop ini of the original must be in place
      vrService.restoreTableIni(original);
      File originalBackglass = original.getDirectB2SFile();
      FileUtils.cloneFile(originalBackglass, targetSubFolder, target.getName());
      BackglassDisplaysFile.copied(originalBackglass, new File(targetSubFolder != null ? targetSubFolder : originalBackglass.getParentFile(),
          FilenameUtils.getBaseName(target.getName()) + "." + FilenameUtils.getExtension(originalBackglass.getName())));
      FileUtils.cloneFile(original.getPOVFile(), targetSubFolder, target.getName());
      FileUtils.cloneFile(original.getIniFile(), targetSubFolder, target.getName());
      FileUtils.cloneFile(original.getResFile(), targetSubFolder, target.getName());
      // the clone gets its own frame, named after its backglass
      File cloneFolder = targetSubFolder != null ? targetSubFolder : original.getResFile().getParentFile();
      File cloneRes = new File(cloneFolder, FilenameUtils.getBaseName(target.getName()) + ".res");
      if (original.getResFile().exists() && cloneRes.exists()) {
        ScreenResFrame.relocateFrame(cloneRes, original.getDirectB2SFile(), new File(cloneFolder, FilenameUtils.getBaseName(target.getName())
            + de.mephisto.vpin.restclient.directb2s.BackglassFileType.DIRECTB2S.getSuffix()), false);
      }
      cloneVRIniFile(original, target);
      if (original.isVpxGame()) {
        gameMoveCopyService.copyCloneSidecarFiles(original, target);
      }
      if (perTableClone) {
        gameMoveCopyService.copyCloneFiles(original, importedGame);
        // the table has been scanned before its NVRAM was there
        highscoreService.scanScore(importedGame, EventOrigin.USER_INITIATED);
      }
      highscoreService.copyAnonymousPlayers(original, importedGame);

      if (uploadDescriptor.isAutoFill()) {
        autoMatch(importedGame, true, false);
      }

      tableDetails = getTableDetails(importedGame.getId());
      if (tableDetails != null && autoFill) {
        frontendService.autoFill(importedGame, tableDetails, false);
      }
      else {
        frontendService.vpsLink(importedGame.getId(), original.getExtTableId(), original.getExtTableVersionId());
      }
      cardTemplatesService.copyAssignments(original, gameService.getGame(importedGame.getId()));
      LOG.info("Cloning of \"{}\" successful.", importedGame.getGameDisplayName());
    }

    //update the game id to the new table
    uploadDescriptor.setGameId(returningGameId);
  }

  /**
   * Copies the VR inis of the original table (of all VR profiles) next to the given target table file.
   * FileUtils.cloneFile() can't be used, it would turn "&lt;table&gt;.vr.ini" into "&lt;target&gt;.ini".
   */
  public void cloneVRIniFile(Game original, File targetGameFile) throws IOException {
    File targetIniFile = new File(targetGameFile.getParentFile(), FilenameUtils.getBaseName(targetGameFile.getName()) + ".ini");
    for (File vrIniFile : original.getVRIniFiles()) {
      File clone = VRTableIniSwapper.getVRIniFile(targetIniFile, VRTableIniSwapper.findSuffix(vrIniFile.getName()));
      org.apache.commons.io.FileUtils.copyFile(vrIniFile, clone);
      LOG.info("Cloned VR ini {} → {}", vrIniFile.getAbsolutePath(), clone.getAbsolutePath());
    }
  }

  /**
   * Copies all frontend media of the original game to the media folders of the clone, renamed to the game name of
   * the clone. The part of the file name after the game name (e.g. the "01" of "Table01.png" or the "(Screen)" of
   * "Table(Screen).mp4") is preserved, so that multiple media items of a screen do not overwrite each other.
   *
   * @return true if every media file of the original now exists as a separate copy for the clone; false if a copy
   * failed or if a media file of the original is also the media file of the clone (e.g. both emulators share the
   * same media folder and the game names are identical). Deleting the media of the original is only safe on true.
   */
  public boolean cloneGameMedia(Game original, Game clone) {
    boolean separateCopies = true;
    // the media of the medias folder is named after the table folder, which differs for the clone
    MediaAccessStrategy mediaStrategy = frontendService.getFrontendConnector().getMediaAccessStrategy();
    boolean standalone = MediaAccessStrategy.isUsingMediasFolder(mediaStrategy, clone);
    boolean originalStandalone = MediaAccessStrategy.isUsingMediasFolder(mediaStrategy, original);
    if (originalStandalone && !standalone) {
      return cloneMediasFolderToFrontend(original, clone);
    }
    FrontendMedia originalMedia = frontendService.getGameMedia(original);
    if (standalone && !originalStandalone) {
      return GameMoveCopyService.exportMedias(originalMedia, new File(clone.getGameFolder(), VpxMediasFolder.NAME),
          MediasFolderService.getMediaName(clone));
    }
    for (VPinScreen screen : VPinScreen.values()) {
      Set<File> usedTargets = new HashSet<>();
      for (FrontendMediaItem frontendMediaItem : originalMedia.getMediaItems(screen)) {
        File mediaFile = frontendMediaItem.getFile();
        if (!mediaFile.exists()) {
          continue;
        }
        try {
          String suffix = FilenameUtils.getExtension(mediaFile.getName());
          File cloneMediaFolder = frontendService.getMediaFolder(clone, screen, suffix, true);
          if (cloneMediaFolder == null) {
            LOG.warn("Media asset {} has not been cloned, the clone has no media folder.", mediaFile.getAbsolutePath());
            separateCopies = false;
            continue;
          }
          File cloneTarget = standalone
              ? resolveStandaloneCloneMediaFile(cloneMediaFolder, mediaFile, original, clone)
              : resolveCloneMediaFile(cloneMediaFolder, mediaFile, original.getGameName(), clone.getGameName(), usedTargets);
          usedTargets.add(cloneTarget.getAbsoluteFile());

          // the path alone is not enough: two emulators may reach the same media folder through different paths
          // (junction, symbolic link, "..", 8.3 or UNC names), deleting the target would delete the original then
          if (isSameFile(mediaFile, cloneTarget)) {
            LOG.info("Media asset {} is shared by the original and the clone ({}), skipping cloning.", mediaFile.getAbsolutePath(), cloneTarget.getAbsolutePath());
            separateCopies = false;
            continue;
          }

          // never delete the target up front: Files.copy() replaces it and does nothing if it is the source itself
          cloneTarget.getParentFile().mkdirs();
          // without the badge of a competition, the clone does not have to be part of it
          Files.copy(WheelAugmenter.getOriginal(mediaFile).toPath(), cloneTarget.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
          new WheelAugmenter(cloneTarget).discardBackup();
          LOG.info("Cloned media asset: {} to {}", mediaFile.getAbsolutePath(), cloneTarget.getAbsolutePath());
        }
        catch (Exception e) {
          LOG.error("Failed to clone media asset {}: {}", mediaFile.getAbsolutePath(), e.getMessage(), e);
          separateCopies = false;
        }
      }
    }
    return separateCopies;
  }

  /**
   * The original has its media in the medias folder, but the emulator of the clone has a media folder. Existing media of
   * the clone is kept.
   *
   * @return true if all media has been copied
   */
  private boolean cloneMediasFolderToFrontend(@NonNull Game original, @NonNull Game clone) {
    Map<VPinScreen, List<File>> medias = VpxMediasFolder.findMedias(original.getGameFile());
    int expected = medias.values().stream().mapToInt(List::size).sum();
    if (expected > 0 && frontendService.getMediaFolder(clone, VPinScreen.PlayField, null, false) == null) {
      LOG.warn("The media of \"{}\" has not been cloned, the clone has no media folder.", original.getGameDisplayName());
      return false;
    }
    medias.keySet().retainAll(frontendService.getFrontend().getSupportedScreens());
    return importMedias(clone, medias, false) == expected;
  }

  /**
   * True if both files are the same file on disk, also when they are reached through different paths.
   */
  static boolean isSameFile(File a, File b) {
    if (a.getAbsoluteFile().equals(b.getAbsoluteFile())) {
      return true;
    }
    if (!a.exists() || !b.exists()) {
      return false;
    }
    try {
      return Files.isSameFile(a.toPath(), b.toPath());
    }
    catch (IOException e) {
      LOG.warn("Failed to compare {} and {}: {}", a.getAbsolutePath(), b.getAbsolutePath(), e.getMessage());
      // unknown: treat it as shared, so that nothing is overwritten or deleted
      return true;
    }
  }

  /**
   * Resolves the media file name of the clone: the game name of the original is replaced with the one of the clone,
   * the remaining part of the base name is kept. Files that do not start with the game name of the original (found
   * via a media search term) get a numbered name. Names already used for another media item are never reused.
   */
  static File resolveCloneMediaFile(File cloneMediaFolder, File mediaFile, String originalGameName, String cloneGameName, Set<File> usedTargets) {
    String suffix = FilenameUtils.getExtension(mediaFile.getName());
    String baseName = FilenameUtils.getBaseName(mediaFile.getName());
    String remainder = StringUtils.startsWithIgnoreCase(baseName, originalGameName) ? baseName.substring(originalGameName.length()) : "";

    File target = new File(cloneMediaFolder, cloneGameName + remainder + "." + suffix);
    int index = 1;
    while (usedTargets.contains(target.getAbsoluteFile())) {
      String nameIndex = index <= 9 ? "0" + index : String.valueOf(index);
      target = new File(cloneMediaFolder, cloneGameName + nameIndex + remainder + "." + suffix);
      index++;
    }
    return target;
  }

  /**
   * Standalone mode: {@code (Type) <original folder>[index].ext} becomes {@code (Type) <clone folder>[index].ext} in
   * the medias folder of the clone, so that the clone finds its media. The same applies to media named after the table
   * file. Other files keep their name.
   */
  static File resolveStandaloneCloneMediaFile(File cloneMediaFolder, File mediaFile, Game original, Game clone) {
    String renamed = StandaloneMediaAccessStrategy.renameMediaFileName(mediaFile.getName(),
        StandaloneMediaAccessStrategy.getMediaName(original), StandaloneMediaAccessStrategy.getMediaName(clone));
    if (renamed == null) {
      // captured by the built-in frontend of VPX, named after the table file
      renamed = StandaloneMediaAccessStrategy.renameMediaFileName(mediaFile.getName(),
          StandaloneMediaAccessStrategy.getTableFileName(original), StandaloneMediaAccessStrategy.getTableFileName(clone));
    }
    return new File(cloneMediaFolder, renamed != null ? renamed : mediaFile.getName());
  }

  public void renameGameMedia(Game game, String oldBaseName, String newBaseName) {
    if (MediaAccessStrategy.isUsingMediasFolder(frontendService.getFrontendConnector().getMediaAccessStrategy(), game)) {
      // the media of the medias folder is named after the table folder, not after the game name
      LOG.info("Skipped renaming the media of \"{}\", the media of the medias folder is not named after the game name.", game.getGameDisplayName());
      return;
    }
    VPinScreen[] values = VPinScreen.values();
    int assetRenameCounter = 0;
    for (VPinScreen screen : values) {
      List<FrontendMediaItem> frontendMediaItems = frontendService.getGameMedia(game).getMediaItems(screen);
      for (FrontendMediaItem frontendMediaItem : frontendMediaItems) {
        File gameMediaFile = frontendMediaItem.getFile();
        if (gameMediaFile.exists()) {
          if (screen.equals(VPinScreen.Wheel)) {
            new WheelAugmenter(gameMediaFile).deAugment();
            new WheelIconDelete(gameMediaFile).delete();
          }

          // media of the new name may already exist (e.g. left behind by a deleted table): it is never overwritten,
          // the renamed asset takes the next free numbered name instead, otherwise the game would lose its media
          String baseName = FilenameUtils.getBaseName(gameMediaFile.getName());
          String baseNameSuffix = StringUtils.startsWithIgnoreCase(baseName, oldBaseName) ? baseName.substring(oldBaseName.length()) : "";
          File target = new File(gameMediaFile.getParentFile(), newBaseName + baseNameSuffix + "." + FilenameUtils.getExtension(gameMediaFile.getName()));
          if (target.exists()) {
            target = de.mephisto.vpin.restclient.util.FileUtils.uniqueAsset(new File(gameMediaFile.getParentFile(), newBaseName + "." + FilenameUtils.getExtension(gameMediaFile.getName())));
            LOG.info("[{}] Media asset \"{}\" already exists, using \"{}\" instead.", screen, newBaseName + baseNameSuffix, target.getName());
          }
          if (de.mephisto.vpin.restclient.util.FileUtils.rename(gameMediaFile, target)) {
            assetRenameCounter++;
            LOG.info("[{}] Renamed media asset from \"{}\" to \"{}\"", screen, gameMediaFile.getName(), target.getName());
          }
          else {
            LOG.warn("[{}] Renaming media asset from \"{}\" to name \"{}\" failed.", screen, gameMediaFile.getName(), newBaseName);
          }
        }
      }
    }
    LOG.info("Finished asset renaming for \"{}\" to \"{}\", renamed {} assets.", oldBaseName, newBaseName, assetRenameCounter);
  }

  /**
   * Standalone mode has no FullDMD screen, the DMD screen is the score view of VPX. The FullDMD media of a backup or
   * media pack of another frontend is the one for the score view (the third monitor), the DMD media is only used if
   * there is none: both would be written as "(ScoreView)" media and only one of them is shown by VPX. The backup of a
   * Standalone cabinet has all its score view media in "Screens/DMD", also "(FullDMD)" files, which match both screens.
   */
  static List<String> getStandaloneMediaPackFiles(@NonNull UploaderAnalysis analysis, @NonNull VPinScreen screen) {
    if (VPinScreen.DMD.equals(screen)) {
      List<String> dmdFiles = analysis.getPopperMediaFiles(VPinScreen.DMD);
      List<String> fullDmdFiles = analysis.getPopperMediaFiles(VPinScreen.Menu);
      if (!dmdFiles.containsAll(fullDmdFiles)) {
        LOG.info("Using the FullDMD media of the archive for the ScoreView, skipped {} DMD media file(s).", dmdFiles.size());
        return fullDmdFiles;
      }
      return dmdFiles;
    }
    return analysis.getPopperMediaFiles(screen);
  }

  /**
   * The media of a backup keeps its index and screen suffix ("Table01.mp4", "Table(SCREEN3).png"), they decide which file
   * the frontend shows.
   *
   * @return the name without extension for the restored table, null if the file is not named after the backed up table
   */
  @Nullable
  static String getRestoredMediaName(@NonNull String mediaFile, @Nullable String sourceGameName, @NonNull String gameName) {
    String name = FilenameUtils.getBaseName(mediaFile);
    if (StringUtils.isEmpty(sourceGameName) || !name.toLowerCase().startsWith(sourceGameName.toLowerCase())) {
      return null;
    }
    String index = name.substring(sourceGameName.length());
    return index.matches("\\d{0,2}(\\(.*\\))?") ? gameName + index : null;
  }

  public void installMediaPack(@NonNull UploadDescriptor uploadDescriptor, @NonNull UploaderAnalysis analysis) throws Exception {
    File tempFile = new File(uploadDescriptor.getTempFilename());

    Game game = frontendService.getOriginalGame(uploadDescriptor.getGameId());
    List<VPinScreen> values = frontendService.getFrontend().getSupportedScreens();
    // the medias folder of a table archive is installed next to the table, the copy for the frontend is optional
    List<String> mediasFiles = uploadDescriptor.isImportMedias() ? List.of() : analysis.getTableMediasFiles();
    boolean standalone = MediaAccessStrategy.isUsingMediasFolder(frontendService.getFrontendConnector().getMediaAccessStrategy(), game);
    boolean restore = uploadDescriptor.isBackupRestoreMode();
    TableDetails manifest = restore ? VpaArchiveUtil.readTableDetails(tempFile) : null;
    String sourceGameName = manifest != null ? manifest.getGameName() : null;
    for (VPinScreen screen : values) {
      if (standalone && StandaloneMediaAccessStrategy.getMediaScreen(screen) != screen) {
        // the FullDMD media is installed for the DMD screen, see getStandaloneMediaPackFiles
        continue;
      }
      List<String> filesForScreen = standalone ? getStandaloneMediaPackFiles(analysis, screen) : analysis.getPopperMediaFiles(screen);

      // a backup is restored completely
      int maxAssets = restore ? Integer.MAX_VALUE : 3;
      // the files of this archive must not replace each other, a screen may have several (Table.png, Table01.png, ...)
      Set<File> written = new HashSet<>();
      for (String mediaFile : filesForScreen) {
        if (mediaFile.toLowerCase().contains("macosx") || mediasFiles.contains(mediaFile)) {
          continue;
        }

        String suffix = FilenameUtils.getExtension(mediaFile);
        if ("webp".equalsIgnoreCase(suffix)) {
          // the frontends do not support WebP, the content is converted below
          suffix = "png";
        }
        File out = uniqueMediaAsset(game, screen, suffix);
        boolean replace = UploadType.uploadAndReplace.equals(uploadDescriptor.getUploadType());
        String restoredName = restore && !standalone && game != null ? getRestoredMediaName(mediaFile, sourceGameName, game.getGameName()) : null;
        if (replace || restoredName != null) {
          File target = frontendService.getFrontendConnector().getMediaAccessStrategy().createMedia(game, screen, suffix, false);
          if (restoredName != null) {
            target = new File(target.getParentFile(), restoredName + "." + suffix);
          }
          if (!target.exists() || (replace && !written.contains(target) && target.delete())) {
            out = target;
          }
        }

        if (PackageUtil.unpackTargetFile(tempFile, out, mediaFile)) {
          out = CommonImageUtil.convertWebPToPngIfNeeded(out);
          written.add(out);
          LOG.info("Created \"{}\" for screen \"{}\" from archive file \"{}\"", out.getAbsolutePath(), screen.name(), mediaFile);

          if (game != null) {
            notifyGameScreenAssetsChanged(game.getId(), screen, out);
          }
        }
        else {
          LOG.error("Failed to unpack {} from {}", out.getAbsolutePath(), tempFile.getAbsolutePath());
        }

        maxAssets--;
        if (maxAssets == 0) {
          break;
        }
      }
    }
  }

  /**
   * @param fileName the path of the game file relative to the games folder, it may be in a subfolder, e.g. a table
   *                 folder of the VPX 10.8.1 layout
   */
  public boolean deleteGameFile(int emulatorId, String fileName) {
    GameEmulator gameEmulator = emulatorService.getGameEmulator(emulatorId);
    if (gameEmulator != null && !StringUtils.isEmpty(fileName)) {
      File gamesFolder = gameEmulator.getGamesFolder();
      File gameFile = new File(gamesFolder, fileName);
      try {
        if (!gameFile.getCanonicalPath().startsWith(gamesFolder.getCanonicalPath() + File.separator)) {
          LOG.warn("Refused to delete game file \"{}\", it is not located in the games folder {}", fileName, gamesFolder.getAbsolutePath());
          return false;
        }
      }
      catch (IOException e) {
        LOG.error("Failed to resolve game file \"{}\": {}", fileName, e.getMessage());
        return false;
      }
      if (gameFile.isFile() && gameFile.delete()) {
        LOG.info("Delete game file {}", gameFile.getAbsolutePath());
        return true;
      }
    }
    return false;
  }

  /**
   * @return true if every selected part has been deleted, see {@link #deleteGames(DeleteDescriptor)}
   */
  public boolean deleteGame(@NonNull DeleteDescriptor descriptor) {
    return deleteGames(descriptor).isSuccess();
  }

  /**
   * @return the parts of the tables that could not be deleted
   */
  @NonNull
  public DeleteResult deleteGames(@NonNull DeleteDescriptor descriptor) {
    LOG.info("************* Game Deletion ************");
    DeleteResult result = new DeleteResult();

    //the tables deleted together with this request, their ROM files must not be kept because of each other
    Set<Integer> deletedTogether = new HashSet<>(descriptor.getGameIds());
    deletedTogether.addAll(descriptor.getSelectionIds());
    List<Game> knownGames = gameService.getKnownGames(-1);

    //collected here, so that the folder is judged when all tables of the folder have been processed
    Map<File, TableFolderDeletion> tableFolders = new LinkedHashMap<>();

    //resources that are still referenced by games which are not deleted must be kept
    List<Game> otherGames = knownGames.stream().filter(g -> !deletedTogether.contains(g.getId())).toList();

    for (Integer gameId : descriptor.getGameIds()) {
      try {
        Game game = gameService.getGame(gameId);
        if (game == null) {
          LOG.warn("Game {} not found, its deletion has been skipped", gameId);
          result.addFailure(null, List.of());
          continue;
        }

        DeleteDescriptor gameDescriptor = forGame(descriptor, game, knownGames, deletedTogether);

        //only the tables of Visual Pinball and Future Pinball have a folder of their own
        GameEmulator emulator = game.getEmulator();
        if (emulator != null && (emulator.isVpxEmulator() || emulator.isFpEmulator())) {
          File tableFolder = game.getGameFile().getParentFile();
          tableFolders.computeIfAbsent(tableFolder, f -> new TableFolderDeletion(emulator)).add(gameDescriptor);
        }
        deleteGameData(result, gameDescriptor, game, otherGames);
      }
      catch (Exception e) {
        LOG.error("Deletion of game {} failed: {}", gameId, e.getMessage(), e);
        result.addFailure(null, List.of());
      }
    }

    for (Map.Entry<File, TableFolderDeletion> entry : tableFolders.entrySet()) {
      try {
        if (!deleteTableFolder(entry.getKey(), entry.getValue(), otherGames)) {
          addTableFolderFailure(result, entry.getKey());
        }
      }
      catch (Exception e) {
        LOG.error("Deletion of table folder \"{}\" failed: {}", entry.getKey(), e.getMessage(), e);
        addTableFolderFailure(result, entry.getKey());
      }
    }

    result.removeDeletedFiles();
    LOG.info("*********** /Game Deletion End **********");
    return result;
  }

  /**
   * The folder can't be deleted as long as one of its files is locked, so it is only reported if no file in it is.
   */
  private static void addTableFolderFailure(@NonNull DeleteResult result, @NonNull File tableFolder) {
    boolean fileReported = result.getFailures().stream()
        .flatMap(f -> f.getFiles().stream())
        .anyMatch(f -> FileUtils.isStrictlyBelow(tableFolder, new File(f)));
    if (!fileReported) {
      result.addFailure(DeleteOption.GAME_FILE, List.of(tableFolder));
    }
  }

  /**
   * Which options of the given tables are locked by another table and which have their file in a shared folder of
   * the installation, for the table deletion dialog. The same rules as for the deletion itself, see
   * {@link #forGame(DeleteDescriptor, Game, List, Set)}.
   */
  @NonNull
  public DeleteCheck getDeleteCheck(@NonNull List<Integer> gameIds) {
    Set<Integer> deletedTogether = new HashSet<>(gameIds);
    List<Game> knownGames = gameService.getKnownGames(-1);

    Set<DeleteOption> locked = EnumSet.noneOf(DeleteOption.class);
    Set<DeleteOption> sharedFolder = EnumSet.noneOf(DeleteOption.class);
    boolean romShared = false;
    for (Integer gameId : gameIds) {
      Game game = gameService.getGame(gameId);
      if (game == null) {
        continue;
      }
      EmulatorType emulatorType = game.getEmulator() != null ? game.getEmulator().getType() : null;
      Variants variants = getVariants(game, knownGames, deletedTogether);
      romShared |= variants.exists();
      for (DeleteOption option : DeleteOption.values()) {
        if (!option.isSupported(emulatorType)) {
          continue;
        }
        Location location = getLocation(game, option);
        if (location == Location.SHARED_FOLDER) {
          sharedFolder.add(option);
        }
        if (isLocked(game, option, location, variants)) {
          locked.add(option);
        }
      }
    }

    DeleteCheck check = new DeleteCheck();
    check.setLockedOptions(new ArrayList<>(locked));
    check.setSharedFolderOptions(new ArrayList<>(sharedFolder));
    check.setRomShared(romShared);
    return check;
  }

  /**
   * Narrows the requested deletion down to what the given table has: the options of other emulators are dropped
   * (e.g. a "ROM" of a Zen table is its display name, its "game file" no real table file), and the files that are
   * keyed by the ROM are kept while another table that is not deleted uses the same ROM.
   * A file keyed by the ROM that is located next to the table (VPX 10.8.1 / 10.9 per table layout: ROM, NVRAM,
   * config, ALTSound, ALT color, music, pupvideos) is only shared with the tables of that folder, one in a shared folder
   * of the installation with every table of the ROM. DMDDevice.ini and B2STableSettings.xml are always shared.
   */
  @NonNull
  DeleteDescriptor forGame(@NonNull DeleteDescriptor descriptor, @NonNull Game game, @NonNull List<Game> knownGames, @NonNull Set<Integer> deletedTogether) {
    GameEmulator emulator = game.getEmulator();
    EmulatorType emulatorType = emulator != null ? emulator.getType() : null;
    Variants variants = getVariants(game, knownGames, deletedTogether);

    DeleteDescriptor result = new DeleteDescriptor();
    result.setGameIds(descriptor.getGameIds());
    result.setSelectionIds(descriptor.getSelectionIds());
    result.setKeepAssets(descriptor.isKeepAssets());
    for (DeleteOption option : DeleteOption.values()) {
      boolean enabled = descriptor.isEnabled(option, emulatorType);
      if (option.isSelected(descriptor) && !enabled) {
        LOG.debug("Skipped \"{}\" for \"{}\", tables of the emulator type {} don't have it", option, game.getGameDisplayName(), emulatorType);
      }

      if (enabled && isLocked(game, option, getLocation(game, option), variants)) {
        LOG.info("Kept \"{}\" of \"{}\", another table uses the same ROM \"{}\"", option, game.getGameDisplayName(), game.getRom());
        enabled = false;
      }
      option.setSelected(result, enabled);
    }
    return result;
  }

  /**
   * The other VPX tables with the same ROM that are not deleted, anywhere and in the folder of the table.
   */
  private record Variants(boolean exists, boolean inSameFolder) {
  }

  @NonNull
  private static Variants getVariants(@NonNull Game game, @NonNull List<Game> knownGames, @NonNull Set<Integer> deletedTogether) {
    boolean variantExists = false;
    boolean folderVariantExists = false;
    if (game.isVpxGame() && !StringUtils.isEmpty(game.getRom())) {
      for (Game other : knownGames) {
        if (other.getId() != game.getId() && !deletedTogether.contains(other.getId()) && other.isVpxGame() && game.getRom().equalsIgnoreCase(other.getRom())) {
          variantExists = true;
          folderVariantExists |= isSameFolder(game, other);
        }
      }
    }
    return new Variants(variantExists, folderVariantExists);
  }

  /**
   * Where the file of an option that is keyed by the ROM is located, see {@link #getRomKeyedFile(Game, DeleteOption)}.
   */
  enum Location {
    /** next to the table, in a folder of its own */
    TABLE_FOLDER,
    /** in a shared folder of the installation (VPinMAME, PUPVideos, Music, …) or the games folder itself */
    SHARED_FOLDER,
    /** not keyed by the ROM, or there is no such file */
    NONE
  }

  private boolean isLocked(@NonNull Game game, @NonNull DeleteOption option, @NonNull Location location, @NonNull Variants variants) {
    if (option.getSharing() == DeleteOption.Sharing.TABLE) {
      return false;
    }
    if (option.getSharing() == DeleteOption.Sharing.ROM && option != DeleteOption.PUP_PACK) {
      return variants.exists();
    }
    return switch (location) {
      case TABLE_FOLDER -> variants.inSameFolder();
      case SHARED_FOLDER -> variants.exists();
      // nothing to delete: judged by the layout of the emulator
      case NONE -> option != DeleteOption.PUP_PACK && game.getEmulator() != null && game.getEmulator().isPerTableFileStructure()
          ? variants.inSameFolder() : variants.exists();
    };
  }

  @NonNull
  Location getLocation(@NonNull Game game, @NonNull DeleteOption option) {
    try {
      File file = getRomKeyedFile(game, option);
      if (file == null || !file.exists()) {
        return Location.NONE;
      }
      GameEmulator emulator = game.getEmulator();
      File tableFolder = game.getGameFolder();
      if (FolderLookupService.isOwnTableFolder(tableFolder, emulator != null ? emulator.getGamesFolder() : null)
          && file.getAbsoluteFile().toPath().normalize().startsWith(tableFolder.getAbsoluteFile().toPath().normalize())) {
        return Location.TABLE_FOLDER;
      }
      return Location.SHARED_FOLDER;
    }
    catch (Exception e) {
      LOG.warn("Failed to resolve the {} of \"{}\", it is treated as shared: {}", option, game.getGameDisplayName(), e.getMessage());
      return Location.SHARED_FOLDER;
    }
  }

  /**
   * The file or folder of a VPX table that belongs to its ROM: the VPinMAME files and the PUP pack.
   */
  @Nullable
  private File getRomKeyedFile(@NonNull Game game, @NonNull DeleteOption option) {
    if (!game.isVpxGame() || StringUtils.isEmpty(game.getRom())) {
      return null;
    }
    return switch (option) {
      case ROM -> vPinMameService.getRomFile(game);
      case MAME_CFG -> folderLookupService.getCfgFile(game);
      case ALT_SOUND -> altSoundService.getAltSoundFolder(game);
      case ALT_COLOR -> altColorService.getAltColorFolder(game);
      case DMD -> dmdService.getDmdFolder(game);
      case MUSIC -> folderLookupService.getGameMusicFolder(game);
      case PUP_PACK -> {
        File tablePupPack = folderLookupService.getTablePupPackFolder(game);
        yield tablePupPack != null ? tablePupPack : getPupPackFolder(game);
      }
      case HIGHSCORES -> {
        //only the NVRAM, the highscores of VPReg.stg and the text files are not shared by the ROM
        File highscoreFile = highscoreService.getHighscoreFile(game);
        yield highscoreFile != null && "nv".equalsIgnoreCase(FilenameUtils.getExtension(highscoreFile.getName())) ? highscoreFile : null;
      }
      default -> null;
    };
  }

  private static boolean isSameFolder(@NonNull Game game, @NonNull Game other) {
    File folder = game.getGameFile().getParentFile();
    File otherFolder = other.getGameFile() != null ? other.getGameFile().getParentFile() : null;
    return folder != null && otherFolder != null
        && folder.getAbsoluteFile().toPath().normalize().equals(otherFolder.getAbsoluteFile().toPath().normalize());
  }

  /**
   * The table file is always a file, a game without file name would point to the games folder itself.
   */
  private static boolean deleteTableFile(@NonNull Game game) {
    File gameFile = game.getGameFile();
    if (!gameFile.exists()) {
      return true;
    }
    if (!gameFile.isFile()) {
      LOG.warn("Skipped deletion of the game file \"{}\" of \"{}\", it is not a file", gameFile.getAbsolutePath(), game.getGameDisplayName());
      return false;
    }
    return SystemUtil.deleteFileOrFolder(gameFile);
  }

  private static boolean deleteBackglassFile(@NonNull File backglassFile) {
    boolean deleted = SystemUtil.deleteFileOrFolder(backglassFile);
    if (deleted) {
      BackglassDisplaysFile.deleted(backglassFile);
      File backup = DirectB2SDataUpdater.getBackupFile(backglassFile);
      if (backup.isFile()) {
        deleted = SystemUtil.deleteFileOrFolder(backup);
      }
    }
    return deleted;
  }

  /**
   * Every step runs on its own, a step that fails is added to the result and does not skip the steps after it.
   */
  private void deleteGameData(@NonNull DeleteResult result, @NonNull DeleteDescriptor descriptor, @NonNull Game game, @NonNull List<Game> otherGames) {
    //a swapped VR ini would leave the parked desktop ini behind
    vrService.restoreTableIni(game);

    if (descriptor.isDeleteHighscores()) {
      //the highscore (e.g. nvram) is ROM based and resetting it would reset the highscore of every table using it
      List<File> failed = new ArrayList<>();
      step(result, DeleteOption.HIGHSCORES, game, "highscores", () -> {
        if (!isShared(game, otherGames, "highscore", g -> highscoreService.getHighscoreFile(g))) {
          failed.addAll(highscoreService.deleteHighscore(game));
        }
        return failed.isEmpty();
      }, () -> failed);
    }

    if (descriptor.isDeleteTable()) {
      step(result, DeleteOption.GAME_FILE, game, "table file", () -> isShared(game, otherGames, "table file", Game::getGameFile) || deleteTableFile(game),
          () -> filesOf(game.getGameFile()));
      //the information file of the VPX 10.8.1 layout, one named after the table folder may belong to other tables too
      if (game.isVpxGame()) {
        deleteFileStep(result, DeleteOption.GAME_FILE, game, otherGames, "table information file",
            g -> g.isVpxGame() && g.getGameFile() != null ? VpxTableInfoFile.find(g.getGameFile()) : null);
        //Nixie and ScoreView plugin layouts of VPX 10.8.1+, named after the table file
        for (String suffix : GameMoveCopyService.TABLE_SIDECAR_SUFFIXES) {
          deleteFileStep(result, DeleteOption.GAME_FILE, game, otherGames, "." + suffix + " file",
              g -> g.getGameFile() != null ? new File(g.getGameFile().getParentFile(), FilenameUtils.getBaseName(g.getGameFile().getName()) + "." + suffix) : null);
        }
        for (File picture : NixiePictures.find(game.getGameFile())) {
          deleteFileStep(result, DeleteOption.GAME_FILE, game, otherGames, "background image of the .nix file",
              g -> g.getGameFile() != null ? NixiePictures.find(g.getGameFile()).stream().filter(picture::equals).findFirst().orElse(null) : null);
        }
      }
    }

    if (descriptor.isDeleteDirectB2s()) {
      step(result, DeleteOption.DIRECTB2S, game, "default pictures", () -> defaultPictureService.deleteAllPictures(game),
          () -> filesOf(defaultPictureService.getRawDefaultPicture(game), defaultPictureService.getDefaultPreview(game), defaultPictureService.getDMDPicture(game)));
      if (!isShared(game, otherGames, "directb2s file", Game::getDirectB2SFile)) {
        // all versions of all backglass types, else the remaining ones show up as orphans in the backglass manager
        de.mephisto.vpin.restclient.directb2s.DirectB2S b2s = backglassService.getDirectB2SAndVersions(game);
        if (b2s != null) {
          File backglassFolder = game.getDirectB2SFile().getParentFile();
          for (String version : b2s.getVersions()) {
            File versionFile = new File(backglassFolder, FilenameUtils.getName(version));
            step(result, DeleteOption.DIRECTB2S, game, "backglass file", () -> deleteBackglassFile(versionFile),
                () -> filesOf(versionFile, DirectB2SDataUpdater.getBackupFile(versionFile)));
          }
          backglassService.removeDirectB2SAndVersions(game.getEmulatorId(), b2s.getFileName());
        }
        else {
          for (File sibling : BackglassNamingHelper.getSiblingBackglassFiles(game.getDirectB2SFile())) {
            step(result, DeleteOption.DIRECTB2S, game, "backglass file", () -> deleteBackglassFile(sibling),
                () -> filesOf(sibling, DirectB2SDataUpdater.getBackupFile(sibling)));
          }
          step(result, DeleteOption.DIRECTB2S, game, "directb2s file", () -> deleteBackglassFile(game.getDirectB2SFile()),
              () -> filesOf(game.getDirectB2SFile(), DirectB2SDataUpdater.getBackupFile(game.getDirectB2SFile())));
        }
      }
    }

    if (descriptor.isDeleteIni()) {
      deleteFileStep(result, DeleteOption.INI, game, otherGames, "ini file", Game::getIniFile);
      for (File vrIniFile : game.getVRIniFiles()) {
        String suffix = VRTableIniSwapper.findSuffix(vrIniFile.getName());
        deleteFileStep(result, DeleteOption.INI, game, otherGames, "VR ini file", g -> VRTableIniSwapper.getVRIniFile(g.getIniFile(), suffix));
      }
    }

    if (descriptor.isDeleteBAMCfg()) {
      deleteFileStep(result, DeleteOption.BAM_CFG, game, otherGames, "BAM cfg file", Game::getBAMCfgFile);
    }

    if (descriptor.isDeleteRes()) {
      step(result, DeleteOption.RES, game, "res file", () -> {
        // the frame of the .res file goes with it, unless another .res file uses it too
        File frame = game.getResFile().exists() && !isShared(game, otherGames, "res file", Game::getResFile) ?
            ScreenResFrame.getFrameToDelete(game.getResFile()) : null;
        boolean deleted = deleteFileUnlessShared(game, otherGames, "res file", Game::getResFile);
        if (deleted && !game.getResFile().exists()) {
          ScreenResFrame.deleteFrame(frame);
        }
        return deleted;
      }, () -> filesOf(game.getResFile()));
    }

    if (descriptor.isDeleteVbs()) {
      deleteFileStep(result, DeleteOption.VBS, game, otherGames, "vbs file", Game::getVBSFile);
    }

    if (descriptor.isDeletePov()) {
      deleteFileStep(result, DeleteOption.POV, game, otherGames, "pov file", Game::getPOVFile);
    }

    if (descriptor.isDeletePupPack()) {
      step(result, DeleteOption.PUP_PACK, game, "PUP pack", () -> {
        //VPX 10.8.1 and newer prefer the PUP pack next to the table over the one of the PinUP Player installation
        File tablePupPack = folderLookupService.getTablePupPackFolder(game);
        if (tablePupPack != null) {
          return isShared(game, otherGames, "PUP pack", g -> folderLookupService.getTablePupPackFolder(g)) || SystemUtil.deleteFileOrFolder(tablePupPack);
        }
        return isShared(game, otherGames, "PUP pack", this::getPupPackFolder) || pupPacksService.delete(game);
      }, () -> {
        File tablePupPack = folderLookupService.getTablePupPackFolder(game);
        return filesOf(tablePupPack != null ? tablePupPack : getPupPackFolder(game));
      });
    }

    if (descriptor.isDeletePinVol()) {
      step(result, DeleteOption.PINVOL, game, "PinVol", () -> {
        if (!isShared(game, otherGames, "PinVol entry", g -> PinVolService.getKey(g, g.getGameFileName()))) {
          pinVolService.delete(game);
        }
        return true;
      });
    }

    if (descriptor.isDeleteDMDs()) {
      step(result, DeleteOption.DMD, game, "DMD package", () -> {
        DMDPackage dmdPackage = dmdService.getDMDPackage(game);
        //not valid: the script names a DMD folder, but there are no files
        return dmdPackage == null || !dmdPackage.isValid() || isShared(game, otherGames, "DMD package", g -> dmdService.getDmdFolder(g)) || dmdService.delete(game);
      }, () -> filesOf(dmdService.getDmdFolder(game)));
    }

    if (descriptor.isDeleteAlias() && game.isVpxGame()) {
      step(result, DeleteOption.ALIAS, game, "ROM alias", () -> isShared(game, otherGames, "ROM alias", GameMediaService::getRomAliasKey)
          || VPinMameRomAliasService.deleteAlias(emulatorService.getGameEmulator(game.getEmulatorId()), game.getGameFolder(), game.getRomAlias()));
    }

    if (descriptor.isDeleteAltSound()) {
      step(result, DeleteOption.ALT_SOUND, game, "ALTSound", () -> isShared(game, otherGames, "ALTSound", g -> altSoundService.getAltSoundFolder(g)) || altSoundService.delete(game),
          () -> filesOf(altSoundService.getAltSoundFolder(game)));
    }

    if (descriptor.isDeleteAltColor()) {
      step(result, DeleteOption.ALT_COLOR, game, "ALT color", () -> isShared(game, otherGames, "ALT color", g -> altColorService.getAltColorFolder(g)) || altColorService.delete(game),
          () -> altColorService.getAltColorFolders(game).stream().flatMap(folder -> filesOf(folder.listFiles(File::isFile)).stream()).toList());
    }

    if (descriptor.isDeleteB2STableSettings()) {
      //Only relevant for tables that are located in a separate folder
      step(result, DeleteOption.B2S_TABLE_SETTINGS, game, "B2STableSettings file", () -> {
        File b2STableSettingsFile = game.getB2STableSettingsFile();
        return b2STableSettingsFile == null || !b2STableSettingsFile.exists()
            || isShared(game, otherGames, "B2STableSettings file", Game::getB2STableSettingsFile)
            || SystemUtil.deleteFileOrFolder(b2STableSettingsFile);
      }, () -> filesOf(game.getB2STableSettingsFile()));

      //Delete the regular entry, it is stored by ROM name
      step(result, DeleteOption.B2S_TABLE_SETTINGS, game, "B2STableSettings entry", () -> isShared(game, otherGames, "B2STableSettings entry", Game::getRom)
          || backglassService.deleteB2STableSettings(game));
    }

    if (descriptor.isDeleteDMDDeviceIni()) {
      //the entry is stored by ROM name, table name or DMD name
      step(result, DeleteOption.DMD_DEVICE_INI, game, "DMDDevice.ini entry", () -> isShared(game, otherGames, "DMDDevice.ini entry", Game::getRom)
          || isShared(game, otherGames, "DMDDevice.ini entry", Game::getTableName)
          || isShared(game, otherGames, "DMDDevice.ini entry", g -> dmdDeviceIniService.getStoreName(g))
          || dmdDeviceIniService.deleteEntry(game));
    }

    //cfg files belong to MAME
    if (descriptor.isDeleteCfg() && game.isVpxGame()) {
      step(result, DeleteOption.MAME_CFG, game, "MAME cfg file", () -> isShared(game, otherGames, "MAME cfg file", g -> folderLookupService.getCfgFile(g)) || vPinMameService.deleteCfg(game),
          () -> filesOf(folderLookupService.getCfgFile(game)));

      if (!StringUtils.isEmpty(game.getRom())) {
        //the options are stored globally by ROM name
        step(result, DeleteOption.MAME_CFG, game, "MAME options", () -> isShared(game, otherGames, "MAME options", Game::getRom) || vPinMameService.deleteOptions(game.getRom()));
      }
    }

    if (descriptor.isDeleteRom() && !StringUtils.isEmpty(game.getRom())) {
      step(result, DeleteOption.ROM, game, "ROM", () -> isShared(game, otherGames, "ROM", g -> folderLookupService.getRomFile(g)) || vPinMameService.deleteRom(game),
          () -> filesOf(folderLookupService.getRomFile(game)));
    }

    if (descriptor.isDeleteMusic() && game.isVpxGame()) {
      step(result, DeleteOption.MUSIC, game, "music", () -> {
        Set<String> usedByOthers = getMusicFilesUsedByOthers(game, otherGames);
        return musicService.delete(game, f -> {
          if (usedByOthers.contains(resourceKey(f))) {
            LOG.info("Skipped deletion of music file \"{}\", it is also used by another table", f.getAbsolutePath());
            return true;
          }
          return false;
        });
      }, () -> {
        Set<String> usedByOthers = getMusicFilesUsedByOthers(game, otherGames);
        return musicService.getMp3Files(game).stream().filter(f -> !usedByOthers.contains(resourceKey(f))).toList();
      });
    }

    if (descriptor.isDeleteTable() || descriptor.isDeleteFromFrontend()) {
      step(result, DeleteOption.FRONTEND, game, "default background", () -> {
        assetService.deleteDefaultBackground(game.getId());
        return true;
      });
    }

    if (descriptor.isDeleteFromFrontend()) {
      deleteFromFrontend(result, descriptor, game);
      if (!descriptor.isKeepAssets()) {
        List<File> failed = new ArrayList<>();
        step(result, DeleteOption.FRONTEND, game, "medias folder", () -> {
          failed.addAll(deleteTableMedias(game, otherGames));
          return failed.isEmpty();
        }, () -> failed);
      }
    }
  }

  /**
   * Deletes the media in the {@value VpxMediasFolder#NAME} folder next to a VPX table (VPX 10.8.1 / 10.9 layout), used
   * by the built-in frontend of VPX. PinUP Popper and the other frontends have media folders of their own, which
   * {@link #deleteScreenAssets(Game)} handles; in Standalone mode the medias folder is the frontend media folder, so it
   * has been handled there already.
   * While another table remains in the folder, only the media named after the table file is deleted, the media named
   * after the folder or with another name may belong to the remaining table. Otherwise the whole folder content goes,
   * including the manifest of the copies written by {@link MediasFolderService}.
   *
   * @return the files that could not be deleted
   */
  @NonNull
  private List<File> deleteTableMedias(@NonNull Game game, @NonNull List<Game> otherGames) {
    GameEmulator emulator = game.getEmulator();
    File gameFile = game.getGameFile();
    if (!game.isVpxGame() || emulator == null || gameFile == null
        || frontendService.getFrontendConnector().getMediaAccessStrategy() instanceof StandaloneMediaAccessStrategy) {
      return List.of();
    }
    File tableFolder = gameFile.getParentFile();
    if (!FolderLookupService.isOwnTableFolder(tableFolder, emulator.getGamesFolder())) {
      return List.of();
    }
    File mediasFolder = new File(tableFolder, VpxMediasFolder.NAME);
    File[] files = mediasFolder.listFiles(File::isFile);
    if (files == null) {
      return List.of();
    }

    boolean tablesRemaining = otherGames.stream().anyMatch(other -> other.getGameFile() != null && isSameFolder(game, other));
    String tableName = FilenameUtils.getBaseName(gameFile.getName());
    List<File> failed = new ArrayList<>();
    int deleted = 0;
    for (File file : files) {
      if (tablesRemaining) {
        VpxMediaFiles.MediaFile media = VpxMediaFiles.parse(file.getName());
        if (media == null || tableName.equalsIgnoreCase(tableFolder.getName()) || !isNamedAfter(media.name(), tableName)) {
          continue;
        }
      }
      if (file.delete()) {
        deleted++;
      }
      else {
        LOG.warn("Failed to delete media file {}", file.getAbsolutePath());
        failed.add(file);
      }
    }

    String[] remaining = mediasFolder.list();
    if (remaining != null && remaining.length == 0 && !mediasFolder.delete()) {
      LOG.warn("Failed to delete the empty medias folder {}", mediasFolder.getAbsolutePath());
    }
    LOG.info("Deleted {} file(s) of the medias folder of \"{}\"", deleted, game.getGameDisplayName());
    return failed;
  }

  /**
   * True for "name" and its numbered variants "name01", "name02", …, see {@link StandaloneMediaAccessStrategy#createMedia}.
   */
  private static boolean isNamedAfter(@NonNull String mediaName, @NonNull String name) {
    return mediaName.regionMatches(true, 0, name, 0, name.length()) && mediaName.substring(name.length()).matches("(\\d{2,})?");
  }

  //------------------------------------------- shared resources

  private boolean deleteFileUnlessShared(@NonNull Game game, @NonNull List<Game> otherGames, @NonNull String name, @NonNull Function<Game, File> resolver) {
    File file = resolver.apply(game);
    if (file == null || !file.exists()) {
      return true;
    }
    return isShared(game, otherGames, name, resolver) || SystemUtil.deleteFileOrFolder(file);
  }

  /**
   * Returns true (and logs it) if one of the other games resolves the same resource as the given game,
   * which means that the resource must not be deleted.
   */
  private boolean isShared(@NonNull Game game, @NonNull List<Game> otherGames, @NonNull String name, @NonNull Function<Game, ?> resolver) {
    Object key = resourceKey(resolve(resolver, game));
    if (key == null) {
      return false;
    }
    List<String> sharingGames = otherGames.stream()
        .filter(other -> key.equals(resourceKey(resolve(resolver, other))))
        .map(Game::getGameDisplayName)
        .toList();
    if (!sharingGames.isEmpty()) {
      LOG.info("Skipped deletion of {} of \"{}\", it is also used by {} other table(s): {}", name, game.getGameDisplayName(), sharingGames.size(),
          sharingGames.stream().limit(5).collect(Collectors.joining(", ")));
      return true;
    }
    return false;
  }

  @Nullable
  private static Object resolve(@NonNull Function<Game, ?> resolver, @NonNull Game game) {
    try {
      return resolver.apply(game);
    }
    catch (Exception e) {
      LOG.debug("Failed to resolve resource of {}: {}", game, e.getMessage());
      return null;
    }
  }

  /**
   * Files are compared by their canonical path, names case insensitive. Comparing case insensitive on
   * case sensitive file systems only means that a resource is kept more often.
   */
  @Nullable
  static Object resourceKey(@Nullable Object resource) {
    if (resource instanceof File file) {
      try {
        return file.getCanonicalPath().toLowerCase(Locale.ROOT);
      }
      catch (IOException e) {
        return file.getAbsolutePath().toLowerCase(Locale.ROOT);
      }
    }
    if (resource instanceof String value) {
      return StringUtils.isBlank(value) ? null : StringUtils.deleteWhitespace(value).toLowerCase(Locale.ROOT);
    }
    return resource;
  }

  @Nullable
  private static String getRomAliasKey(@NonNull Game game) {
    return StringUtils.isBlank(game.getRomAlias()) ? null : game.getEmulatorId() + ":" + game.getRomAlias();
  }

  @Nullable
  private File getPupPackFolder(@NonNull Game game) {
    PupPack pupPack = pupPacksService.getPupPackCached(game);
    return pupPack != null ? pupPack.getPupPackFolder() : null;
  }

  /**
   * The music files of the games that use the same music folder, e.g. the shared Music folder of the legacy
   * layout or the music folder in the games folder for tables that are not located in a folder of their own.
   */
  @NonNull
  private Set<String> getMusicFilesUsedByOthers(@NonNull Game game, @NonNull List<Game> otherGames) {
    File musicFolder = (File) resolve(g -> folderLookupService.getUsedMusicFolder(g), game);
    Object musicRoot = resourceKey(musicFolder);
    Set<String> result = new HashSet<>();
    if (musicRoot == null) {
      return result;
    }
    for (Game other : otherGames) {
      if (other.isVpxGame() && isMusicFolderRead(other, musicRoot)) {
        try {
          for (File file : musicService.getMp3Files(other, musicFolder)) {
            result.add((String) resourceKey(file));
          }
        }
        catch (Exception e) {
          LOG.warn("Failed to resolve music files of {}: {}", other, e.getMessage());
        }
      }
    }
    return result;
  }

  private boolean isMusicFolderRead(@NonNull Game game, @NonNull Object musicRoot) {
    return resolve(g -> folderLookupService.getMusicFolders(g), game) instanceof List<?> folders
        && folders.stream().anyMatch(folder -> musicRoot.equals(resourceKey(folder)));
  }

  private void deleteFromFrontend(@NonNull DeleteResult result, @NonNull DeleteDescriptor descriptor, @NonNull Game game) {
    int gameId = game.getId();

    step(result, DeleteOption.FRONTEND, game, "game details", () -> {
      GameDetails byPupId = gameDetailsRepositoryService.findByPupId(gameId);
      if (byPupId != null) {
        gameDetailsRepositoryService.delete(byPupId);
      }
      return true;
    });

    step(result, DeleteOption.FRONTEND, game, "scores", () -> {
      highscoreService.deleteScores(gameId, true);
      return true;
    });

    step(result, DeleteOption.FRONTEND, game, "assets entry", () -> {
      Optional<Asset> byId = assetRepository.findByExternalId(String.valueOf(gameId));
      byId.ifPresent(asset -> assetRepository.delete(asset));
      return true;
    });

    step(result, DeleteOption.FRONTEND, game, "frontend entry", () -> frontendService.deleteGame(gameId));

    if (!descriptor.isKeepAssets()) {
      step(result, DeleteOption.FRONTEND, game, "screen assets", () -> {
        deleteScreenAssets(result, game);
        return true;
      });
    }

    LOG.info("Deleted \"{}\" from frontend.", game.getGameDisplayName());
    step(result, DeleteOption.FRONTEND, game, "deletion notification", () -> {
      gameLifecycleService.notifyGameDeleted(gameId);
      return true;
    });
  }

  /**
   * Deletes all media of the game, unless another game uses the same media files, see
   * {@link MediaAccessStrategy#isSharingMedia(Game, Game)}. Single files can still be deleted.
   */
  @Override
  public boolean deleteMedia(int gameId) {
    Game game = frontendService.getOriginalGame(gameId);
    if (game == null) {
      return false;
    }
    if (isSharingMedia(game)) {
      return false;
    }
    return super.deleteMedia(gameId);
  }

  /**
   * @return the names of the other games that use the media file too
   */
  @NonNull
  public List<String> getSharingGames(int gameId, @NonNull VPinScreen screen, @NonNull String filename) {
    Game game = frontendService.getOriginalGame(gameId);
    MediaAccessStrategy mediaStrategy = frontendService.getFrontendConnector().getMediaAccessStrategy();
    File file = game != null && mediaStrategy != null ? getMediaFile(gameId, screen, filename) : null;
    if (file == null) {
      return Collections.emptyList();
    }
    return frontendService.getGames().stream()
        .filter(g -> g.getId() != gameId && mediaStrategy.isSharingMediaFile(game, g, screen, file))
        .map(Game::getGameDisplayName)
        .toList();
  }

  /**
   * @return the file for uploaded media that overwrites the current default media of the screen
   */
  @Nullable
  public File createReplacement(int gameId, @NonNull VPinScreen screen, String suffix) {
    Game game = frontendService.getOriginalGame(gameId);
    return game != null ? frontendService.getFrontendConnector().getMediaAccessStrategy().createReplacement(game, screen, suffix) : null;
  }

  @Nullable
  public File getDefaultMediaFile(int gameId, @NonNull VPinScreen screen) {
    Game game = frontendService.getOriginalGame(gameId);
    FrontendMediaItem item = game != null ? frontendService.getDefaultMediaItem(game, screen) : null;
    return item != null ? item.getFile() : null;
  }

  /**
   * Deletes the old files the frontend would show instead of the replacement.
   *
   * @param replaced the default media before the replacement has been written
   */
  public void deleteObsoleteMedia(int gameId, @NonNull VPinScreen screen, @Nullable File replaced, @NonNull File file) {
    Game game = frontendService.getOriginalGame(gameId);
    if (game == null) {
      return;
    }
    for (File obsolete : frontendService.getFrontendConnector().getMediaAccessStrategy().getObsoleteMedia(game, screen, replaced, file)) {
      if (screen.equals(VPinScreen.Wheel)) {
        new WheelAugmenter(obsolete).deAugment();
        new WheelIconDelete(obsolete).delete();
      }
      if (obsolete.delete()) {
        LOG.info("Deleted {}, replaced by {}", obsolete.getAbsolutePath(), file.getName());
      }
      else {
        LOG.warn("Failed to delete {}, replaced by {}", obsolete.getAbsolutePath(), file.getName());
      }
    }
  }

  /**
   * @return true if another game uses the same media, e.g. with the same "Game Name" or the same medias folder
   */
  private boolean isSharingMedia(@NonNull Game game) {
    MediaAccessStrategy mediaStrategy = frontendService.getFrontendConnector().getMediaAccessStrategy();
    if (mediaStrategy == null) {
      return false;
    }
    // all emulators: several emulators can use the same media folder, e.g. two VPX versions with "POPMedia/Visual Pinball X"
    long sharingTables = this.frontendService.getGames()
        .stream().filter(g -> g.getId() != game.getId())
        .filter(t -> mediaStrategy.isSharingMedia(game, t))
        .count();
    if (sharingTables > 0) {
      LOG.info("Deletion of assets has been skipped, because {} tables share the media of \"{}\"", sharingTables, game.getGameDisplayName());
      return true;
    }
    return false;
  }

  private void deleteScreenAssets(@NonNull DeleteResult result, @NonNull Game game) {
    //only delete the assets, if there is no other game using the same media
    if (isSharingMedia(game)) {
      return;
    }

    LOG.info("Deleting screen assets for \"{}\"", game.getGameDisplayName());
    for (VPinScreen screen : VPinScreen.values()) {
      step(result, DeleteOption.FRONTEND, game, "media assets of screen " + screen, () -> {
        for (FrontendMediaItem mediaItem : frontendService.getMediaItems(game, screen)) {
          step(result, DeleteOption.FRONTEND, game, "media asset of screen " + screen, () -> {
            File mediaFile = mediaItem.getFile();
            if (screen.equals(VPinScreen.Wheel)) {
              new WheelAugmenter(mediaFile).deAugment();
              new WheelIconDelete(mediaFile).delete();
            }
            return !mediaFile.exists() || SystemUtil.deleteFileOrFolder(mediaFile);
          }, () -> filesOf(mediaItem.getFile()));
        }
        return true;
      });
    }
  }

  private void deleteFileStep(@NonNull DeleteResult result, @NonNull DeleteOption option, @NonNull Game game, @NonNull List<Game> otherGames,
                              @NonNull String name, @NonNull Function<Game, File> resolver) {
    step(result, option, game, name, () -> deleteFileUnlessShared(game, otherGames, name, resolver), () -> filesOf(resolver.apply(game)));
  }

  private void step(@NonNull DeleteResult result, @NonNull DeleteOption option, @NonNull Game game, @NonNull String name, @NonNull BooleanSupplier action) {
    step(result, option, game, name, action, List::of);
  }

  /**
   * @param files the files and folders the step deletes, only evaluated if it fails: the ones that still exist are reported
   */
  private void step(@NonNull DeleteResult result, @NonNull DeleteOption option, @NonNull Game game, @NonNull String name, @NonNull BooleanSupplier action,
                    @NonNull Supplier<List<File>> files) {
    try {
      if (action.getAsBoolean()) {
        return;
      }
      LOG.warn("Deletion step \"{}\" was not successful for \"{}\"", name, game.getGameDisplayName());
    }
    catch (Exception e) {
      LOG.error("Deletion step \"{}\" failed for \"{}\": {}", name, game.getGameDisplayName(), e.getMessage(), e);
    }

    List<File> remaining = List.of();
    try {
      remaining = files.get().stream().filter(File::exists).toList();
    }
    catch (Exception e) {
      LOG.warn("Failed to resolve the remaining files of the deletion step \"{}\" for \"{}\": {}", name, game.getGameDisplayName(), e.getMessage());
    }
    result.addFailure(option, remaining);
  }

  @NonNull
  private static List<File> filesOf(File @Nullable ... files) {
    return files == null ? List.of() : Arrays.stream(files).filter(Objects::nonNull).toList();
  }

  /**
   * Deletes the folder of a table that has been deleted. An empty folder is always removed.
   * With the per table file structure (VPX 10.8.1/10.9), the folder also holds the ROM, NVRAM, config, music and so
   * on, so it is removed with all its content if nothing of it should be kept. Otherwise it is still removed when only
   * empty folders are left in it (e.g. pinmame/roms after the ROM has been kept in the shared VPinMAME folder) or the
   * folders VPX writes on its own ({@link #VPX_GENERATED_FOLDERS}).
   * The games folder itself and folders that still hold another table are never removed, neither are folders with
   * media or a PUP pack that should be kept.
   *
   * @return false if the folder should have been deleted, but that failed
   */
  private boolean deleteTableFolder(@Nullable File tableFolder, @NonNull TableFolderDeletion deletion, @NonNull List<Game> otherGames) {
    GameEmulator emulator = deletion.emulator;
    if (tableFolder == null || emulator == null || !tableFolder.exists()) {
      return true;
    }

    //compared canonical, so that paths like "Tables\." or a different case never match as a subfolder
    File gamesFolder = emulator.getGamesFolder();
    if (!FileUtils.isStrictlyBelow(gamesFolder, tableFolder)) {
      return true;
    }

    String[] content = tableFolder.list();
    boolean empty = content == null || content.length == 0;
    boolean perTableLayout = emulator.isPerTableFileStructureSupported() || emulator.isPerTableFileStructure()
        || FolderLookupService.isPerTableFolder(tableFolder, gamesFolder);
    if (!empty && perTableLayout) {
      Set<String> ignored = emulator.isVpxEmulator() ? VPX_GENERATED_FOLDERS : Set.of();
      if (containsNoFiles(tableFolder, ignored)) {
        LOG.info("Table folder \"{}\" contains empty or VPX generated folders only", tableFolder.getAbsolutePath());
        empty = true;
      }
    }
    if (!empty) {
      if (!deletion.deleteContent || (!emulator.isPerTableFileStructure() && !FolderLookupService.isPerTableFolder(tableFolder, gamesFolder))) {
        return true;
      }
      if (deletion.keepMedias && hasFiles(new File(tableFolder, VpxMediasFolder.NAME))) {
        LOG.info("Kept table folder \"{}\", its media has not been selected for deletion", tableFolder.getAbsolutePath());
        return true;
      }
      if (deletion.keepPupPacks && hasFiles(new File(tableFolder, PUPVIDEOS_FOLDER))) {
        LOG.info("Kept table folder \"{}\", its PUP pack has not been selected for deletion", tableFolder.getAbsolutePath());
        return true;
      }

      List<String> referencingGames = otherGames.stream()
          .filter(g -> g.getGameFile() != null && FileUtils.isStrictlyBelow(tableFolder, g.getGameFile()))
          .map(Game::getGameDisplayName)
          .toList();
      if (!referencingGames.isEmpty()) {
        LOG.info("Kept table folder \"{}\", it is still used by {}", tableFolder.getAbsolutePath(), String.join(", ", referencingGames));
        return true;
      }

      boolean noExt = emulator.getGameExtensions().isEmpty();
      try (Stream<Path> walk = Files.walk(tableFolder.toPath())) {
        long otherTables = walk.filter(Files::isRegularFile)
            .map(f -> f.getFileName().toString())
            .filter(name -> noExt ? FilenameUtils.isExtension(name.toLowerCase(), "vpx") : emulator.isGameFile(name))
            .count();
        if (otherTables > 0) {
          LOG.info("Kept table folder \"{}\", it still contains {} table file(s)", tableFolder.getAbsolutePath(), otherTables);
          return true;
        }
      }
      catch (IOException e) {
        LOG.warn("Kept table folder \"{}\", failed to check its content: {}", tableFolder.getAbsolutePath(), e.getMessage());
        return true;
      }
    }

    if (SystemUtil.deleteFileOrFolder(tableFolder)) {
      LOG.info("Deleted table folder {}", tableFolder.getAbsolutePath());
      return true;
    }
    LOG.warn("Failed to delete table folder {}", tableFolder.getAbsolutePath());
    return false;
  }


  /**
   * @return true if the folder and all its subfolders contain no file, false if one is found or the check failed
   */
  static boolean containsNoFiles(@NonNull File folder) {
    return containsNoFiles(folder, Set.of());
  }

  /**
   * @param ignoredFolders names of direct subfolders whose content is not counted, lowercase
   * @return true if the folder and all its subfolders contain no file, false if one is found or the check failed
   */
  static boolean containsNoFiles(@NonNull File folder, @NonNull Set<String> ignoredFolders) {
    Path root = folder.toPath();
    try (Stream<Path> walk = Files.walk(root)) {
      return walk.filter(p -> !Files.isDirectory(p))
          .noneMatch(p -> ignoredFolders.isEmpty() || root.relativize(p).getNameCount() < 2
              || !ignoredFolders.contains(root.relativize(p).getName(0).toString().toLowerCase(Locale.ROOT)));
    }
    catch (IOException | UncheckedIOException e) {
      LOG.warn("Failed to check the content of \"{}\": {}", folder.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  private static boolean hasFiles(@NonNull File folder) {
    return folder.isDirectory() && !containsNoFiles(folder);
  }

  /**
   * The folders VPX writes next to a table on its own: the texture/shader cache and the autosave of the editor. They
   * hold nothing of the user, so they don't keep a table folder whose content has been deleted otherwise.
   */
  static final Set<String> VPX_GENERATED_FOLDERS = Set.of("cache", "autosave");

  private static final String PUPVIDEOS_FOLDER = "pupvideos";

  /**
   * What the tables deleted from one folder ask for, collected over all of them: the content of the folder is only
   * deleted if every table deletes it, media and PUP packs next to the tables are kept if one table keeps them.
   */
  private static final class TableFolderDeletion {
    private final GameEmulator emulator;
    private boolean deleteContent = true;
    private boolean keepMedias = false;
    private boolean keepPupPacks = false;

    private TableFolderDeletion(GameEmulator emulator) {
      this.emulator = emulator;
    }

    private void add(@NonNull DeleteDescriptor descriptor) {
      deleteContent &= descriptor.isDeleteTableFolder();
      keepMedias |= !descriptor.isDeleteFromFrontend() || descriptor.isKeepAssets();
      keepPupPacks |= !descriptor.isDeletePupPack();
    }
  }

  //--------------------------------------
  private File uniqueMediaAsset(Game game, VPinScreen screen, String suffix) {
    if (game != null) {
      return frontendService.getFrontendConnector().getMediaAccessStrategy().createMedia(game, screen, suffix, true);
    }
    return null;
  }

  @Override
  public File uniqueMediaAsset(int gameId, VPinScreen screen, String suffix, boolean append) {
    Game game = frontendService.getOriginalGame(gameId);
    if (game != null) {
      return frontendService.getFrontendConnector().getMediaAccessStrategy().createMedia(game, screen, suffix, append);
    }
    return null;
  }

@NonNull
  @Override
  public List<File> getMediaFiles(int gameId, VPinScreen screen) {
    Game game = frontendService.getOriginalGame(gameId);
    return frontendService.getMediaFiles(game, screen);
  }

  @Override
  protected void notifyGameScreenAssetsChanged(int objectId, VPinScreen screen, File asset) {
    gameLifecycleService.notifyGameScreenAssetsChanged(objectId, screen, asset);
  }
}
