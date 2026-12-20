package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.dmd.DMDBackupData;
import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyHint;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.pinemhi.PINemHiService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VPXUtil;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegSplitter;
import de.mephisto.vpin.restclient.system.ScoringDBMapping;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.server.directb2s.BackglassDisplaysFile;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.directb2s.ScreenResFrame;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import de.mephisto.vpin.server.vr.VRService;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Moves or copies a VPX table between VPX emulators, see {@link #moveOrCopyGame(int, int, boolean, boolean, SubfolderNaming, boolean)}.
 */
@Service
public class GameMoveCopyService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * Files next to the table that are named after it: Nixie (.nix) and ScoreView (.scv) plugin layouts of VPX 10.8.1+.
   */
  public static final List<String> TABLE_SIDECAR_SUFFIXES = List.of("nix", "scv");

  static final String MEDIAS_FOLDER = "medias";
  static final String VPMKEYS_FILE = "VPMKeys.vbs";

  //plugin ids of the VPinballX.ini sections [Plugin.<id>], compared case-insensitively
  static final String PLUGIN_PINMAME = "PinMAME";
  static final String PLUGIN_B2S = "B2S";

  private static final int MAX_DMD_DISPLAY_CHECKS = 25;
  static final String PLUGIN_PUP = "PUP";
  static final String PLUGIN_SERUM = "Serum";
  static final String PLUGIN_VNI = "VNI";
  static final String PLUGIN_ALTSOUND = "AltSound";

  /**
   * The media types of the medias folder ("(Type) name.ext") for the frontend screens, see the VPX file layout.
   * VPX 10.9 shows only "(ScoreView)" media on its single score window, the type of the DMD and FullDMD screen depends
   * on the media of the game, see {@link #getMediaTypes(FrontendMedia)}.
   */
  static final Map<VPinScreen, String> MEDIA_TYPES = new LinkedHashMap<>();

  static {
    MEDIA_TYPES.put(VPinScreen.PlayField, "Playfield");
    MEDIA_TYPES.put(VPinScreen.BackGlass, "Backglass");
    MEDIA_TYPES.put(VPinScreen.DMD, VpxMediaFiles.TYPE_SCORE_VIEW);
    MEDIA_TYPES.put(VPinScreen.Menu, VpxMediaFiles.TYPE_FULL_DMD);
    MEDIA_TYPES.put(VPinScreen.Topper, "Topper");
    MEDIA_TYPES.put(VPinScreen.Other2, "Other");
    MEDIA_TYPES.put(VPinScreen.Wheel, "Wheel");
    MEDIA_TYPES.put(VPinScreen.GameHelp, "GameHelp");
    MEDIA_TYPES.put(VPinScreen.GameInfo, "GameInfo");
    MEDIA_TYPES.put(VPinScreen.Loading, "Loading");
    MEDIA_TYPES.put(VPinScreen.Logo, "Logo");
    MEDIA_TYPES.put(VPinScreen.Audio, "Audio");
    MEDIA_TYPES.put(VPinScreen.AudioLaunch, "AudioLaunch");
  }

  /**
   * The media types for the media of a game: the media of the screen shown on the score view of VPX
   * ({@link VpxMediaFiles#getScoreViewScreen(boolean)}, the FullDMD screen if it has media) is written as "(ScoreView)",
   * the media of the other one keeps its legacy type ("(DMD)"), VPX ignores it, but nothing is lost.
   */
  static Map<VPinScreen, String> getMediaTypes(FrontendMedia media) {
    Map<VPinScreen, String> types = new LinkedHashMap<>(MEDIA_TYPES);
    if (VpxMediaFiles.getScoreViewScreen(hasMediaFiles(media, VPinScreen.Menu)) == VPinScreen.Menu) {
      types.put(VPinScreen.Menu, VpxMediaFiles.TYPE_SCORE_VIEW);
      types.put(VPinScreen.DMD, VpxMediaFiles.TYPE_DMD);
    }
    return types;
  }

  private static boolean hasMediaFiles(FrontendMedia media, VPinScreen screen) {
    return media.getMediaItems(screen).stream().map(FrontendMediaItem::getFile).anyMatch(file -> file != null && file.isFile());
  }

  @Autowired
  private GameService gameService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private MediasFolderService mediasFolderService;

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private DMDService dmdService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private MusicService musicService;

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private SystemService systemService;

  @Lazy
  @Autowired
  private VRService vrService;

  @Autowired
  private VPinMameRomAliasService romAliasService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private PINemHiService piNemHiService;

  /**
   * Moves or copies a VPX table to a different VPX emulator, copying the table file, its directly
   * associated files (.directb2s/.pov/.ini/.vr.ini/.res), frontend metadata and media, ROM, NVRAM, PinMAME .cfg,
   * highscore text file / VPReg.stg, ALT sound/color packages, FlexDMD/UltraDMD package, music files
   * and (for the VPX 10.8.1 layout) the PUP pack, whenever present. For a move, the
   * original table entry and its VPX-adjacent files (media, .directb2s/.pov/.ini/.res/.vbs) are deleted
   * once the copy at the target emulator has succeeded. The ROM/NVRAM/ALT sound/ALT color/music/DMD
   * assets are only ever copied, never deleted from the source: they are commonly keyed by ROM name
   * rather than by table, so another table under the source emulator may still reference the very same
   * files (this also matches how the ROM/NVRAM folders are frequently a single, registry-configured
   * location shared by every VPX emulator on the machine, in which case source and target resolve to
   * the same file and the copy is a no-op).
   * <p>
   * When {@code createSubfolder} is set, the table is placed into a new subfolder of the target
   * emulator's games folder instead of preserving any existing subfolder structure, named after the
   * table according to {@code subfolderNaming}.
   * <p>
   * The file layout is decided by the target emulator, see {@link GameEmulator#isPerTableFileStructureSupported()}:
   * <ul>
   *   <li>VPX 10.8.1 or newer: the table always gets its own subfolder, which uses the VPX 10.8.1 file layout, see
   *   {@link FolderLookupService#isPerTableFileStructure(Game)}. All files except the frontend media are placed into
   *   it (pinmame/roms, pinmame/nvram, pinmame/cfg, altsound, serum, vni, music, user, pupvideos). The frontend
   *   media stays in the media folders of the frontend, as PinUP Popper does not support the medias folder of the
   *   VPX 10.8.1 layout yet.</li>
   *   <li>Older versions: the subfolder is optional, the files are placed into the shared folders of the
   *   installation (VPinMAME roms/nvram/cfg/altsound/altcolor, Music, User, PUPVideos).</li>
   * </ul>
   * When a table in the VPX 10.8.1 layout is moved, its files belong to this table only, so the source table folder
   * is deleted with all its content once the move has succeeded, unless it still holds another table.
   * <p>
   * When {@code skipVPinMAMEFiles} is set and the target emulator supports the VPX 10.8.1 layout, the VPinMAME
   * related files (ROM, NVRAM, PinMAME .cfg, ALT sound, ALT color) are not copied and no {@code pinmame} folder is
   * created next to the table, so the table keeps using the shared VPinMAME installation. A source folder in the
   * VPX 10.8.1 layout is not deleted on a move then, as it still holds the VPinMAME files that were not copied.
   */
  public Game moveOrCopyGame(int gameId, int targetEmulatorId, boolean move, boolean createSubfolder, SubfolderNaming subfolderNaming,
                             boolean skipVPinMAMEFiles) throws Exception {
    MoveCopyDescriptor descriptor = new MoveCopyDescriptor();
    descriptor.setGameId(gameId);
    descriptor.setTargetEmulatorId(targetEmulatorId);
    descriptor.setMove(move);
    descriptor.setCreateSubfolder(createSubfolder);
    descriptor.setSubfolderNaming(subfolderNaming);
    descriptor.setSkipVPinMAMEFiles(skipVPinMAMEFiles);
    return moveOrCopyGame(descriptor);
  }

  /**
   * See {@link #moveOrCopyGame(int, int, boolean, boolean, SubfolderNaming, boolean)}, additionally:
   * <ul>
   *   <li>{@link MoveCopyDescriptor#isCopyCoinDoorSettings()}: VPMKeys.vbs of the source installation is copied into
   *   the scripts folder of the target installation (the previous one is kept as VPMKeys.vbs.bak), VPX 10.9 still
   *   reads the coin door switches from there only.</li>
   *   <li>{@link MoveCopyDescriptor#isExportMediasFolder()}: for the VPX 10.8.1 layout, the frontend media is also
   *   copied into the medias folder of the table, see {@link #exportMediasFolder(Game, File)}. If the target emulator
   *   has no media folder in the frontend, a move deletes the original media once all of it has been copied there.</li>
   * </ul>
   */
  public Game moveOrCopyGame(MoveCopyDescriptor descriptor) throws Exception {
    int gameId = descriptor.getGameId();
    int targetEmulatorId = descriptor.getTargetEmulatorId();
    boolean move = descriptor.isMove();
    boolean createSubfolder = descriptor.isCreateSubfolder();
    SubfolderNaming subfolderNaming = descriptor.getSubfolderNaming() != null ? descriptor.getSubfolderNaming() : SubfolderNaming.TABLE_NAME;
    boolean skipVPinMAMEFiles = descriptor.isSkipVPinMAMEFiles();

    Game original = gameService.getGame(gameId);
    if (original == null) {
      throw new Exception("No game found for id " + gameId);
    }
    if (!original.isVpxGame()) {
      throw new Exception("Only VPX tables can be moved or copied between emulators.");
    }

    GameEmulator targetEmulator = emulatorService.getGameEmulator(targetEmulatorId);
    if (targetEmulator == null || !targetEmulator.isVpxEmulator()) {
      throw new Exception("No VPX emulator found for id " + targetEmulatorId);
    }
    if (targetEmulator.getId() == original.getEmulatorId()) {
      throw new Exception("Source and target emulator are identical.");
    }

    File sourceFile = original.getGameFile();
    if (!sourceFile.exists()) {
      throw new Exception("The table file \"" + sourceFile.getName() + "\" does not exist.");
    }

    LOG.info("Starting {} of \"{}\" from emulator \"{}\" to \"{}\"", move ? "move" : "copy",
        original.getGameDisplayName(), original.getEmulator().getName(), targetEmulator.getName());

    //a swapped VR ini would be copied as the desktop ini and the parked desktop ini would be left behind
    vrService.restoreTableIni(original);

    //VPX 10.8.1 keeps the ROM, NVRAM, ... next to the table, so every table needs its own folder there
    boolean perTableTarget = targetEmulator.isPerTableFileStructureSupported();
    if (perTableTarget) {
      createSubfolder = true;
    }
    //the option only exists for the VPX 10.8.1 layout, older versions always use the shared VPinMAME folders
    boolean skipPinMAME = perTableTarget && skipVPinMAMEFiles;
    if (skipPinMAME) {
      LOG.info("Skipping the VPinMAME related files of \"{}\"", original.getGameDisplayName());
    }
    boolean perTableSource = folderLookupService.isPerTableFileStructure(original);
    LOG.info("File layout of the source: {}, of the target: {} (VPX version {})", perTableSource ? "per table" : "shared",
        perTableTarget ? "per table" : "shared", targetEmulator.getEmulatorVersion());

    //resolve the target file, preserving a possible subfolder structure
    String relativeName = original.getGameFileName();
    File target;
    File targetSubFolder = null;
    boolean overwriteExistingFolder = false;
    if (createSubfolder) {
      String subFolderName = resolveSubfolderName(original, subfolderNaming);
      targetSubFolder = new File(targetEmulator.getGamesFolder(), subFolderName);
      //VPX 10.8.1/10.9: the user has confirmed to copy into the existing folder, see check(..)
      boolean overwrite = perTableTarget && descriptor.isOverwriteExistingFolder() && targetSubFolder.isDirectory()
          && !isSourceTableFolder(original, targetSubFolder);
      if (overwrite) {
        LOG.info("Copying \"{}\" into the existing folder \"{}\", existing files are overwritten", original.getGameDisplayName(), targetSubFolder.getAbsolutePath());
        overwriteExistingFolder = true;
      }
      else {
        targetSubFolder = FileUtils.uniqueFolder(targetSubFolder);
      }
      targetSubFolder.mkdirs();
      if (perTableTarget && !skipPinMAME) {
        //must exist before the moved table is resolved, so that all its files are looked up next to it
        folderLookupService.createPerTableFileStructure(targetSubFolder);
      }
      target = new File(targetSubFolder, sourceFile.getName());
    }
    else if (FileUtils.lastSeparatorIndex(relativeName) >= 0) {
      String subFolderName = relativeName.substring(0, FileUtils.lastSeparatorIndex(relativeName));
      targetSubFolder = FileUtils.uniqueFolder(new File(targetEmulator.getGamesFolder(), subFolderName));
      targetSubFolder.mkdirs();
      target = new File(targetSubFolder, sourceFile.getName());
    }
    else {
      target = FileUtils.uniqueFile(new File(targetEmulator.getGamesFolder(), sourceFile.getName()));
    }

    org.apache.commons.io.FileUtils.copyFile(sourceFile, target);
    LOG.info("Copied \"{}\" to \"{}\"", sourceFile.getAbsolutePath(), target.getAbsolutePath());

    //must exist before the table is scanned, otherwise the ROM of the copy is the alias name
    copyRomAlias(original, targetEmulator, target.getParentFile(), perTableTarget && !skipPinMAME);

    //the overwritten table file may already be registered with the target emulator, it must not be added twice
    Game existingGame = overwriteExistingFolder
        ? gameService.getGameByFilename(targetEmulator.getId(), FileUtils.joinGameFileName(targetSubFolder.getName(), target.getName())) : null;
    int returningGameId;
    if (existingGame != null) {
      LOG.info("\"{}\" is already registered as \"{}\" (id {}), its entry is updated", target.getAbsolutePath(), existingGame.getGameDisplayName(), existingGame.getId());
      returningGameId = existingGame.getId();
    }
    else {
      returningGameId = frontendService.importGame(target, true, -1, targetEmulator.getId());
    }
    if (returningGameId < 0) {
      throw new Exception("Failed to register \"" + target.getName() + "\" with emulator \"" + targetEmulator.getName() + "\".");
    }

    Game importedGame = gameService.scanGame(returningGameId, true);

    //carry over the information file (incl. the "User" part of the frontends), it is updated with the table details below
    copyTableInfoFile(sourceFile, target, targetEmulator);

    String targetFileName = targetSubFolder != null ? FileUtils.joinGameFileName(targetSubFolder.getName(), target.getName()) : target.getName();
    TableDetails targetTableDetails = resolveTargetTableDetails(original, returningGameId, importedGame, targetEmulator);
    targetTableDetails.setGameFileName(targetFileName);
    targetTableDetails.setGameDisplayName(move ? original.getGameDisplayName() : original.getGameDisplayName() + " (copy)");
    gameMediaService.saveTableDetails(targetTableDetails, returningGameId, false);
    frontendService.updateTableFileUpdated(returningGameId);

    //copy media and directly associated files; without a media folder of the target the copies would end up in a
    //folder the frontend never reads (relative to the working directory) and a move would delete the originals
    boolean mediaCopied = false;
    if (hasMediaFolder(targetEmulator)) {
      mediaCopied = gameMediaService.cloneGameMedia(original, importedGame);
    }
    else {
      LOG.warn("Emulator \"{}\" has no media folder, the frontend media of \"{}\" has not been copied.", targetEmulator.getName(), original.getGameDisplayName());
    }
    File targetParent = target.getParentFile();
    //all versions of the backglass, the move deletes all of them at the source
    List<File> copiedBackglasses = copyBackglassVersions(original, targetParent, target.getName(),
        EmulatorVersion.isVpx109CommandLine(targetEmulator.getEmulatorVersion()));
    FileUtils.cloneFile(original.getPOVFile(), targetParent, target.getName());
    FileUtils.cloneFile(original.getIniFile(), targetParent, target.getName());
    FileUtils.cloneFile(original.getResFile(), targetParent, target.getName());
    //script override: the move deletes it from the source, it must be named exactly like the table file
    FileUtils.cloneFile(original.getVBSFile(), targetParent, target.getName());
    //Nixie and ScoreView plugin layouts of VPX 10.8.1+
    for (String suffix : TABLE_SIDECAR_SUFFIXES) {
      FileUtils.cloneFile(new File(sourceFile.getParentFile(), FilenameUtils.getBaseName(sourceFile.getName()) + "." + suffix), targetParent, target.getName());
    }
    gameMediaService.cloneVRIniFile(original, target);

    //carry over ROM/NVRAM, ALT sound/color, DMD package and music assets, see method javadoc
    if (!skipPinMAME) {
      copyRomAndNvRam(original, importedGame);
      copyCfg(original, importedGame);
      copyFolderIfPresent(altSoundService.getAltSoundFolder(original), altSoundService.getAltSoundFolder(importedGame), "ALT sound package");
      altColorService.copyAltColor(original, importedGame);
    }
    copyHighscoreFiles(original, importedGame);
    copyDmdPackage(original, importedGame);
    copyMusic(original, importedGame);
    copyPupPack(original, importedGame);

    //a table folder in the VPX 10.8.1 layout may hold more than the files known above (rule sheets, scripts, PinMAME
    //memory maps, ...), which would get lost when the folder is deleted after a move
    if (perTableSource && targetSubFolder != null) {
      copyRemainingTableFiles(sourceFile, targetSubFolder, skipPinMAME, copiedBackglasses, overwriteExistingFolder);
    }
    //the .res file references its frame by an absolute path, the copy must use its own one, a move deletes the
    //source frame together with the source .res file below
    File targetRes = new File(targetParent, FilenameUtils.getBaseName(target.getName()) + ".res");
    if (targetRes.exists()) {
      ScreenResFrame.relocateFrame(targetRes, original.getDirectB2SFile(),
          new File(targetParent, FilenameUtils.getBaseName(target.getName()) + BackglassFileType.DIRECTB2S.getSuffix()), false);
    }
    if (descriptor.isExportMediasFolder() && perTableTarget && targetSubFolder != null) {
      boolean exported = exportMediasFolder(original, targetSubFolder);
      //with a media folder of the target, mediaCopied=false means a failed copy or media shared with the moved table,
      //the original must be kept then
      if (exported && !hasMediaFolder(targetEmulator)) {
        mediaCopied = true;
      }
    }
    if (descriptor.isCopyCoinDoorSettings()) {
      copyCoinDoorSettings(original.getEmulator(), targetEmulator);
    }

    //must go through the GameService: the VPS mapping is stored in the GameDetails too (the only storage when the
    //frontend has no VPS mapping columns) and the cached game has to be refreshed, the frontend only is not enough
    if (StringUtils.isNotEmpty(original.getExtTableId())) {
      gameService.vpsLink(importedGame.getId(), original.getExtTableId(), original.getExtTableVersionId());
    }

    if (move) {
      //clean up the original table now that the copy at the target emulator succeeded;
      //assets not covered by copying above are intentionally left in place, see method javadoc
      DeleteDescriptor deleteDescriptor = new DeleteDescriptor();
      deleteDescriptor.setGameIds(Collections.singletonList(original.getId()));
      deleteDescriptor.setDeleteTable(true);
      deleteDescriptor.setDeleteDirectB2s(true);
      deleteDescriptor.setDeletePov(true);
      deleteDescriptor.setDeleteIni(true);
      deleteDescriptor.setDeleteRes(true);
      deleteDescriptor.setDeleteVbs(true);
      deleteDescriptor.setDeleteFromFrontend(true);
      //the frontend media of the original must only be deleted when all of it exists as a separate copy for the
      //moved table, otherwise (shared media folder or a failed copy) it would get lost
      deleteDescriptor.setKeepAssets(!mediaCopied);
      if (!mediaCopied) {
        LOG.info("Kept the frontend media of \"{}\", not all of it has been copied to separate files.", original.getGameDisplayName());
      }
      deleteDescriptor.setDeleteBAMCfg(false);
      deleteDescriptor.setDeleteHighscores(false);
      deleteDescriptor.setDeleteDMDs(false);
      deleteDescriptor.setDeletePinVol(false);
      deleteDescriptor.setDeleteAlias(false);
      deleteDescriptor.setDeleteB2STableSettings(false);
      deleteDescriptor.setDeleteDMDDeviceIni(false);
      deleteDescriptor.setDeletePupPack(false);
      deleteDescriptor.setDeleteMusic(false);
      deleteDescriptor.setDeleteAltSound(false);
      deleteDescriptor.setDeleteAltColor(false);
      deleteDescriptor.setDeleteCfg(false);
      deleteDescriptor.setDeleteRom(false);
      if (!gameMediaService.deleteGame(deleteDescriptor)) {
        LOG.warn("Failed to fully clean up the original table \"{}\" after moving it.", original.getGameDisplayName());
      }

      if (perTableSource) {
        if (skipPinMAME) {
          //the VPinMAME files in it have not been copied, so they must not get lost
          LOG.info("Kept table folder \"{}\", its VPinMAME files have not been copied", sourceFile.getParentFile().getAbsolutePath());
        }
        else {
          deleteSourceTableFolder(sourceFile.getParentFile(), original.getEmulator());
        }
      }
    }

    mediasFolderService.requestUpdate(returningGameId);
    LOG.info("{} of \"{}\" to emulator \"{}\" successful.", move ? "Move" : "Copy", importedGame.getGameDisplayName(), targetEmulator.getName());
    return gameService.getGame(returningGameId);
  }

  /**
   * Copies the information file of the original table (VPX 10.8.1 layout, see {@link VpxTableInfoFile}) next to the
   * target table when the target emulator supports this layout. It is named after the target folder (or table file),
   * as the folder name usually differs. The file is created or updated from the table details when they are saved.
   */
  private void copyTableInfoFile(File sourceFile, File target, GameEmulator targetEmulator) {
    if (!targetEmulator.isPerTableFileStructureSupported()) {
      return;
    }
    File sourceInfo = VpxTableInfoFile.find(sourceFile);
    if (sourceInfo == null) {
      return;
    }
    try {
      File targetInfo = VpxTableInfoFile.resolveTarget(target, targetEmulator.getGamesFolder());
      copyAssetFile(sourceInfo, targetInfo, "table information file", false);
    }
    catch (Exception e) {
      LOG.error("Failed to copy table information file \"{}\": {}", sourceInfo.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * Builds the frontend table details of the imported game from the ones of the original, so that the metadata
   * (manufacturer, year, rating, notes, tags, custom fields, ...) is carried over. Only the values that identify the
   * new frontend entry or depend on the target emulator are taken from the imported game:
   * <ul>
   *   <li>emulator id, game name (the media of the copy is named after it)</li>
   *   <li>the launcher list of the target emulator; the alternative launcher of the original is only kept if the
   *   target emulator offers it too</li>
   *   <li>the media search term is cleared, the cloned media files are named after the game name</li>
   * </ul>
   * Falls back to the table details of the imported game when the ones of the original can't be read.
   */
  private TableDetails resolveTargetTableDetails(Game original, int returningGameId, Game importedGame, GameEmulator targetEmulator) {
    TableDetails importedTableDetails = gameMediaService.getTableDetails(returningGameId);
    TableDetails targetTableDetails = gameMediaService.getTableDetails(original.getId());
    if (targetTableDetails == null) {
      LOG.warn("Failed to read the table details of \"{}\", its metadata is not copied.", original.getGameDisplayName());
      targetTableDetails = importedTableDetails;
    }
    else {
      List<String> targetLaunchers = importedTableDetails != null ? importedTableDetails.getLauncherList() : Collections.emptyList();
      targetTableDetails.setLauncherList(targetLaunchers);
      String altLaunchExe = targetTableDetails.getAltLaunchExe();
      if (StringUtils.isNotEmpty(altLaunchExe) && targetLaunchers.stream().noneMatch(altLaunchExe::equalsIgnoreCase)) {
        LOG.info("The alternative launcher \"{}\" of \"{}\" does not exist for emulator \"{}\", it has been reset.",
            altLaunchExe, original.getGameDisplayName(), targetEmulator.getName());
        targetTableDetails.setAltLaunchExe(null);
      }
      targetTableDetails.setMediaSearch(null);
    }
    targetTableDetails.setEmulatorId(targetEmulator.getId());
    targetTableDetails.setGameName(importedGame.getGameName());
    return targetTableDetails;
  }

  /**
   * Copies the ROM and NVRAM/highscore file resolved for the original game to wherever they resolve
   * to for the imported game (usually the target emulator's own MAME folder, unless ROM/NVRAM storage
   * is configured machine-wide via the VPinMAME registry settings, in which case source and target are
   * the very same file and nothing is copied).
   */
  private void copyRomAndNvRam(Game original, Game importedGame) {
    try {
      File sourceRom = folderLookupService.getRomFile(original);
      if (sourceRom != null && sourceRom.exists()) {
        File targetRomFolder = folderLookupService.getRomFolder(importedGame);
        File targetRom = new File(targetRomFolder, sourceRom.getName());
        if (!sourceRom.getAbsoluteFile().equals(targetRom.getAbsoluteFile())) {
          targetRomFolder.mkdirs();
          org.apache.commons.io.FileUtils.copyFile(sourceRom, targetRom);
          LOG.info("Copied ROM \"{}\" to \"{}\"", sourceRom.getAbsolutePath(), targetRom.getAbsolutePath());

          //a split clone ROM does not start without its parent, which must be next to it in pinmame/roms
          File parentRom = vPinMameService.getParentRomFile(sourceRom);
          if (parentRom != null) {
            copyAssetFile(parentRom, new File(targetRomFolder, parentRom.getName()), "parent ROM", false);
          }
        }
      }

      File sourceNvRam = folderLookupService.getNvRamFile(original);
      if (sourceNvRam != null && sourceNvRam.exists()) {
        File targetNvRamFolder = folderLookupService.getNvRamFolder(importedGame);
        File targetNvRam = new File(targetNvRamFolder, sourceNvRam.getName());
        if (!sourceNvRam.getAbsoluteFile().equals(targetNvRam.getAbsoluteFile())) {
          targetNvRamFolder.mkdirs();
          org.apache.commons.io.FileUtils.copyFile(sourceNvRam, targetNvRam);
          LOG.info("Copied NVRAM \"{}\" to \"{}\"", sourceNvRam.getAbsolutePath(), targetNvRam.getAbsolutePath());
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy ROM/NVRAM for \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies the PinMAME .cfg file (DIP switches, key mappings) of the ROM.
   */
  private void copyCfg(Game original, Game importedGame) {
    try {
      File sourceCfg = folderLookupService.getCfgFile(original);
      File targetCfgFolder = folderLookupService.getCfgFolder(importedGame);
      if (sourceCfg != null && sourceCfg.exists() && targetCfgFolder != null) {
        copyAssetFile(sourceCfg, new File(targetCfgFolder, sourceCfg.getName()), "PinMAME .cfg file", true);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy PinMAME .cfg file for \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies the highscore files kept in the user folder: the highscore text file of EM tables, and the entries of the
   * table in the VPReg.stg file (VPReg.ini of VPX 10.9) for tables saving values via the script, see
   * {@link #copyVPRegEntries(Game, File)}.
   */
  private void copyHighscoreFiles(Game original, Game importedGame) {
    try {
      File targetUserFolder = folderLookupService.getUserFolder(importedGame);

      File sourceHsFile = folderLookupService.getHighscoreTextFile(original);
      if (sourceHsFile != null && sourceHsFile.exists()) {
        copyAssetFile(sourceHsFile, new File(targetUserFolder, sourceHsFile.getName()), "highscore text file", true);
      }

      copyVPRegEntries(original, targetUserFolder);
    }
    catch (Exception e) {
      LOG.error("Failed to copy highscore files for \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * The VPReg.stg of the source holds the entries of all tables (one storage per name the scripts pass to
   * SaveValue), so only the storages of this table are copied into the VPReg file of the target user folder, which is
   * created if needed. Storages that already exist in the target are kept. The storage names are taken from the
   * script, the ROM and the table name of the highscore mapping. If none of them is found in the source although the
   * table keeps its highscores there, the whole file is copied as before, unless the target already has one.
   */
  private void copyVPRegEntries(Game original, File targetUserFolder) throws Exception {
    boolean vpRegHighscores = HighscoreType.VPReg.equals(original.getHighscoreType());
    String script = original.getGameFile().isFile() ? VPXUtil.readScript(original.getGameFile()) : null;
    if (!vpRegHighscores && !VPRegSplitter.usesVPReg(script)) {
      return;
    }

    File source = folderLookupService.getVPRegFileForGame(original).getFile();
    if (source == null || !source.isFile()) {
      //tables saving settings only (no highscores) are not found by the highscore lookup
      source = new File(folderLookupService.getUserFolder(original), "VPReg.stg");
      if (!source.isFile()) {
        return;
      }
    }
    File target = new File(targetUserFolder, source.getName());
    if (source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
      return;
    }

    Set<String> names = new LinkedHashSet<>(VPRegSplitter.getStorageNames(script));
    for (String rom : new String[]{original.getRom(), original.getScannedRom()}) {
      if (!StringUtils.isEmpty(rom)) {
        names.add(rom);
        names.add(rom + "_VPX");
      }
    }
    if (!StringUtils.isEmpty(original.getTableName())) {
      names.add(original.getTableName());
    }
    ScoringDBMapping mapping = !StringUtils.isEmpty(original.getRom()) ? systemService.getScoringDatabase().getHighscoreMapping(original.getRom()) : null;
    if (mapping != null && !StringUtils.isEmpty(mapping.getTableName())) {
      names.add(mapping.getTableName());
    }

    List<String> copied = VPRegSplitter.copyStorages(source, target, names);
    if (!copied.isEmpty()) {
      LOG.info("VPReg entries {} of \"{}\" are in \"{}\"", copied, original.getGameDisplayName(), target.getAbsolutePath());
    }
    else if (vpRegHighscores) {
      LOG.warn("No VPReg entry of \"{}\" found in \"{}\" (tried {}), copying the whole file", original.getGameDisplayName(), source.getAbsolutePath(), names);
      copyAssetFile(source, target, "VPReg file", false);
    }
  }

  /**
   * Copies the PUP pack into the pupvideos folder next to the table, where the PinUP Player plugin of VPX 10.8.1
   * looks for it. The PUP pack in the PinUP Popper folder is kept, as PinUP Popper still uses it.
   */
  private void copyPupPack(Game original, Game importedGame) {
    if (!folderLookupService.isPerTableFileStructure(importedGame)) {
      copyPupPacksToPinUPSystem(original);
      return;
    }
    try {
      PupPack pupPack = pupPacksService.getPupPack(original);
      if (pupPack != null && pupPack.getPupPackFolder() != null) {
        File source = pupPack.getPupPackFolder();
        File target = new File(new File(importedGame.getGameFolder(), "pupvideos"), source.getName());
        copyFolderIfPresent(source, target, "PUP pack");
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy PUP pack for \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies the PUP packs from the pupvideos folder of a table in the VPX 10.8.1 layout into the PUPVideos folder of
   * the PinUP system, which is used by older VPX versions. Existing PUP packs are not overwritten.
   */
  private void copyPupPacksToPinUPSystem(Game original) {
    if (!folderLookupService.isPerTableFileStructure(original)) {
      return;
    }
    try {
      File[] packs = new File(original.getGameFolder(), "pupvideos").listFiles(File::isDirectory);
      if (packs == null || packs.length == 0) {
        return;
      }
      File pupVideosFolder = new File(systemService.getPinupInstallationFolder(), "PUPVideos");
      if (!pupVideosFolder.exists()) {
        LOG.warn("Skipped copying the PUP packs of \"{}\", there is no PUPVideos folder {}", original.getGameDisplayName(), pupVideosFolder.getAbsolutePath());
        return;
      }
      for (File pack : packs) {
        File target = new File(pupVideosFolder, pack.getName());
        if (!target.exists()) {
          copyFolderIfPresent(pack, target, "PUP pack");
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the PUP packs of \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Deletes the folder of a moved table in the VPX 10.8.1 layout: the ROM, NVRAM, ... in it belong to this table only
   * and have been copied to the target. The games folder and folders that still hold another table are kept.
   */
  private void deleteSourceTableFolder(File tableFolder, GameEmulator emulator) {
    try {
      File gamesFolder = emulator.getGamesFolder();
      if (!tableFolder.exists() || tableFolder.getAbsoluteFile().equals(gamesFolder.getAbsoluteFile())
          || !tableFolder.toPath().toAbsolutePath().normalize().startsWith(gamesFolder.toPath().toAbsolutePath().normalize())) {
        return;
      }

      boolean noExt = emulator.getGameExtensions().isEmpty();
      File[] otherTables = tableFolder.listFiles((dir, name) -> noExt ? FilenameUtils.isExtension(name.toLowerCase(), "vpx") : emulator.isGameFile(name));
      if (otherTables != null && otherTables.length > 0) {
        LOG.info("Kept table folder \"{}\", it still contains {} table file(s)", tableFolder.getAbsolutePath(), otherTables.length);
        return;
      }

      if (SystemUtil.deleteFileOrFolder(tableFolder)) {
        LOG.info("Deleted table folder \"{}\" of the moved table", tableFolder.getAbsolutePath());
      }
      else {
        LOG.warn("Failed to delete table folder \"{}\" of the moved table", tableFolder.getAbsolutePath());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to delete table folder \"{}\": {}", tableFolder.getAbsolutePath(), e.getMessage(), e);
    }
  }

  private void copyAssetFile(File source, File target, String label, boolean overwrite) throws Exception {
    if (source.getAbsoluteFile().equals(target.getAbsoluteFile()) || (!overwrite && target.exists())) {
      return;
    }
    target.getParentFile().mkdirs();
    org.apache.commons.io.FileUtils.copyFile(source, target);
    LOG.info("Copied {} \"{}\" to \"{}\"", label, source.getAbsolutePath(), target.getAbsolutePath());
  }

  /**
   * Copies the FlexDMD/UltraDMD package folder, if any, plus its position/size entry in the source
   * emulator's DmdDevice.ini (restored into the target emulator's own DmdDevice.ini).
   */
  private void copyDmdPackage(Game original, Game importedGame) {
    try {
      DMDPackage dmdPackage = dmdService.getDMDPackage(original);
      if (dmdPackage != null && dmdPackage.isValid()) {
        copyFolderIfPresent(dmdService.getDmdFolder(original), dmdService.getDmdFolder(importedGame), "DMD package");
      }

      DMDBackupData dmdBackupData = dmdDeviceIniService.getBackupData(original);
      if (dmdBackupData != null) {
        dmdDeviceIniService.restore(importedGame, dmdBackupData);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy DMD package for \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies the music files referenced by the table script (resolved the same way {@link MusicService}
   * resolves them) from the original game's music folder to the imported game's music folder.
   */
  private void copyMusic(Game original, Game importedGame) {
    try {
      List<File> sourceFiles = musicService.getMp3Files(original);
      if (sourceFiles.isEmpty()) {
        return;
      }

      File sourceMusicFolder = folderLookupService.getGameMusicFolder(original);
      File targetMusicFolder = folderLookupService.getGameMusicFolder(importedGame);
      if (sourceMusicFolder == null || targetMusicFolder == null || sourceMusicFolder.getAbsoluteFile().equals(targetMusicFolder.getAbsoluteFile())) {
        return;
      }

      for (File sourceFile : sourceFiles) {
        String relative = sourceMusicFolder.toPath().relativize(sourceFile.toPath()).toString();
        File targetFile = new File(targetMusicFolder, relative);
        targetFile.getParentFile().mkdirs();
        org.apache.commons.io.FileUtils.copyFile(sourceFile, targetFile);
      }
      LOG.info("Copied {} music file(s) from \"{}\" to \"{}\"", sourceFiles.size(), sourceMusicFolder.getAbsolutePath(), targetMusicFolder.getAbsolutePath());
    }
    catch (Exception e) {
      LOG.error("Failed to copy music for \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Resolves the subfolder name a table is placed into when {@code createSubfolder} is enabled,
   * sanitizing it for use as a Windows folder name.
   */
  private String resolveSubfolderName(Game original, SubfolderNaming subfolderNaming) {
    String name;
    switch (subfolderNaming) {
      case TABLE_DISPLAY_NAME:
        name = original.getGameDisplayName();
        break;
      case TABLE_FILENAME:
        name = FilenameUtils.getBaseName(original.getGameFileName());
        break;
      case TABLE_NAME:
      default:
        name = original.getGameName();
        break;
    }
    return FileUtils.replaceWindowsChars(name).trim();
  }

  private void copyFolderIfPresent(@Nullable File source, @Nullable File target, String label) {
    try {
      if (source == null || target == null || !source.exists() || source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
        return;
      }
      org.apache.commons.io.FileUtils.copyDirectory(source, target);
      LOG.info("Copied {} \"{}\" to \"{}\"", label, source.getAbsolutePath(), target.getAbsolutePath());
    }
    catch (Exception e) {
      LOG.error("Failed to copy {} \"{}\": {}", label, source.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * Checks the given tables before they are moved or copied to the given emulator: which plugins of VPX 10.8.1/10.9
   * they need, what has to be set up by hand on the target and whether the coin door settings (VPMKeys.vbs) of the
   * installations differ.
   */
  public MoveCopyCheck check(List<Integer> gameIds, int targetEmulatorId) {
    return check(gameIds, targetEmulatorId, SubfolderNaming.TABLE_NAME);
  }

  /**
   * See {@link #check(List, int)}, additionally the table folders that already exist at a target with the VPX
   * 10.8.1/10.9 layout are looked up with the given naming, see {@link MoveCopyCheck#getExistingFolders()}.
   */
  public MoveCopyCheck check(List<Integer> gameIds, int targetEmulatorId, @Nullable SubfolderNaming subfolderNaming) {
    MoveCopyCheck check = new MoveCopyCheck();
    GameEmulator targetEmulator = emulatorService.getGameEmulator(targetEmulatorId);
    if (targetEmulator == null || !targetEmulator.isVpxEmulator() || gameIds == null) {
      return check;
    }
    List<Game> games = gameIds.stream().map(id -> gameService.getGame(id)).filter(g -> g != null && g.isVpxGame()).toList();
    if (games.isEmpty()) {
      return check;
    }

    GameEmulator sourceEmulator = games.get(0).getEmulator();
    check.setCoinDoorSettingsDiffer(sourceEmulator != null && isCoinDoorSettingsDiffer(sourceEmulator, targetEmulator));
    if (!hasMediaFolder(targetEmulator)) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.NO_MEDIA_FOLDER));
    }

    if (!targetEmulator.isPerTableFileStructureSupported()) {
      return check;
    }
    addExistingFolders(check, games, targetEmulator, subfolderNaming != null ? subfolderNaming : SubfolderNaming.TABLE_NAME);

    //the files placed next to the table are only used by the plugins of VPX 10.8.1+
    Map<String, List<String>> neededPlugins = new LinkedHashMap<>();
    List<String> pacTables = new ArrayList<>();
    List<String> pupTables = new ArrayList<>();
    List<String> b2sTables = new ArrayList<>();
    List<String> b2sProTables = new ArrayList<>();
    int b2sCount = 0;
    List<String> dmdDeviceTables = new ArrayList<>();
    for (Game game : games) {
      String name = game.getGameDisplayName();
      if (StringUtils.isNotEmpty(game.getRom())) {
        neededPlugins.computeIfAbsent(PLUGIN_PINMAME, k -> new ArrayList<>()).add(name);
      }
      if (game.getDirectB2SFile().exists()) {
        neededPlugins.computeIfAbsent(PLUGIN_B2S, k -> new ArrayList<>()).add(name);
        if (BackglassFileType.isB2SPro(game.getDirectB2SFile().getName())) {
          b2sProTables.add(name);
        }
        // reading a backglass takes a moment, so it is only done for a limited number of tables
        if (++b2sCount > MAX_DMD_DISPLAY_CHECKS || !hasDmdDisplay(game)) {
          b2sTables.add(name);
        }
      }
      try {
        if (pupPacksService.getPupPack(game) != null) {
          neededPlugins.computeIfAbsent(PLUGIN_PUP, k -> new ArrayList<>()).add(name);
          pupTables.add(name);
        }
        File altSoundFolder = altSoundService.getAltSoundFolder(game);
        if (altSoundFolder != null && altSoundFolder.isDirectory()) {
          neededPlugins.computeIfAbsent(PLUGIN_ALTSOUND, k -> new ArrayList<>()).add(name);
        }
        for (File folder : altColorService.getAltColorFolders(game)) {
          File[] files = folder.listFiles(File::isFile);
          if (files == null) {
            continue;
          }
          for (File file : files) {
            String suffix = FilenameUtils.getExtension(file.getName());
            if (UploaderAnalysis.SERUM_SUFFIX.equalsIgnoreCase(suffix) || UploaderAnalysis.CROMC_SUFFIX.equalsIgnoreCase(suffix)) {
              addOnce(neededPlugins.computeIfAbsent(PLUGIN_SERUM, k -> new ArrayList<>()), name);
            }
            else if (UploaderAnalysis.VNI_SUFFIX.equalsIgnoreCase(suffix) || UploaderAnalysis.PAL_SUFFIX.equalsIgnoreCase(suffix)) {
              addOnce(neededPlugins.computeIfAbsent(PLUGIN_VNI, k -> new ArrayList<>()), name);
            }
            else if (UploaderAnalysis.PAC_SUFFIX.equalsIgnoreCase(suffix)) {
              addOnce(pacTables, name);
            }
          }
        }
        if (dmdDeviceIniService.getBackupData(game) != null) {
          dmdDeviceTables.add(name);
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to check \"{}\" for the move/copy: {}", name, e.getMessage());
      }
    }

    File ini = vpxService.getVPXFile(targetEmulator);
    if (ini == null || !ini.isFile()) {
      if (!neededPlugins.isEmpty()) {
        check.getHints().add(new MoveCopyHint(MoveCopyHint.NO_VPX_INI));
      }
    }
    else {
      for (Map.Entry<String, List<String>> entry : neededPlugins.entrySet()) {
        try {
          if (!VpxIni.isPluginEnabled(ini, entry.getKey())) {
            check.getHints().add(new MoveCopyHint(MoveCopyHint.PLUGIN_DISABLED, entry.getKey(), joinNames(entry.getValue())));
          }
        }
        catch (IOException e) {
          LOG.warn("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage());
        }
      }
    }

    if (!pacTables.isEmpty()) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.PAC_FILES, joinNames(pacTables)));
    }
    if (!pupTables.isEmpty()) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.PUP_PACK_SETUP, joinNames(pupTables)));
    }
    if (!b2sTables.isEmpty()) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.B2S_DMD_SETUP, joinNames(b2sTables)));
    }
    boolean vpx109 = EmulatorVersion.isVpx109CommandLine(targetEmulator.getEmulatorVersion());
    if (vpx109 && !b2sProTables.isEmpty()) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.B2SPRO_PLUGIN, joinNames(b2sProTables)));
    }
    if (vpx109 && !dmdDeviceTables.isEmpty()) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.DMDDEVICE_INI, joinNames(dmdDeviceTables)));
    }
    if (vpx109 && piNemHiService.getAutoStart()) {
      check.getHints().add(new MoveCopyHint(MoveCopyHint.PINEMHI_UNSUPPORTED));
    }
    return check;
  }

  /**
   * True if the frontend media of a table of this emulator has a place: the media folder of the emulator (PinUP
   * Popper, PinballX, PinballY) or, in Standalone mode, the medias folder next to the table.
   */
  /**
   * The table folders (VPX 10.8.1/10.9 layout) that already exist at the target. The own folder of a table is not
   * reported (emulators sharing their tables folder), a new folder with a unique name is created for it.
   * Several selected tables with the same folder name are reported once, only the first one may use the existing
   * folder, the others get a folder with a unique name.
   */
  private void addExistingFolders(MoveCopyCheck check, List<Game> games, GameEmulator targetEmulator, SubfolderNaming subfolderNaming) {
    File gamesFolder = targetEmulator.getGamesFolder();
    if (gamesFolder == null) {
      return;
    }
    for (Game game : games) {
      String name = resolveSubfolderName(game, subfolderNaming);
      File folder = new File(gamesFolder, name);
      if (StringUtils.isEmpty(name) || !folder.isDirectory() || isSourceTableFolder(game, folder)
          || check.getExistingFolders().stream().anyMatch(name::equalsIgnoreCase)) {
        continue;
      }
      check.getExistingFolderGameIds().add(game.getId());
      check.getExistingFolders().add(name);
    }
  }

  private static boolean isSourceTableFolder(Game game, File folder) {
    File sourceFolder = game.getGameFile() != null ? game.getGameFile().getParentFile() : null;
    return sourceFolder != null && sourceFolder.getAbsoluteFile().toPath().normalize().equals(folder.getAbsoluteFile().toPath().normalize());
  }

  private boolean hasMediaFolder(GameEmulator emulator) {
    if (frontendService.getFrontendConnector().getMediaAccessStrategy() instanceof StandaloneMediaAccessStrategy) {
      return true;
    }
    return StringUtils.isNotBlank(emulator.getMediaDirectory());
  }

  private static void addOnce(List<String> names, String name) {
    if (!names.contains(name)) {
      names.add(name);
    }
  }

  /**
   * Joins table names for a hint, long lists are cut.
   */
  private static String joinNames(List<String> names) {
    int max = 5;
    if (names.size() <= max) {
      return String.join(", ", names);
    }
    return String.join(", ", names.subList(0, max)) + ", … (+" + (names.size() - max) + ")";
  }

  /**
   * The ROM alias of the table (VPMAlias.txt) is needed at the target too, otherwise the table resolves to a ROM that
   * does not exist. VPX 10.9 ignores VPMAlias.txt (even if the PinMAME plugin points to the VPinMAME folder) and only
   * reads pinmame/alias.txt of the table folder, so the alias line is written there for the VPX 10.8.1 layout.
   */
  private void copyRomAlias(Game original, GameEmulator targetEmulator, File targetFolder, boolean tableAlias) {
    String alias = original.getRomAlias();
    String rom = original.getRom();
    if (StringUtils.isEmpty(alias) || StringUtils.isEmpty(rom)) {
      return;
    }
    try {
      if (tableAlias) {
        VPinMameRomAliasService.writeTableAlias(targetFolder, rom, alias);
      }
      else if (StringUtils.isNotEmpty(targetEmulator.getMameDirectory()) && romAliasService.getRomForAlias(targetEmulator, alias) == null) {
        romAliasService.writeAlias(targetEmulator, rom, alias);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the ROM alias {},{} of \"{}\": {}", alias, rom, original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies all files and folders of a source table folder in the VPX 10.8.1 layout that are not at the target yet,
   * existing files are never overwritten. Other table files, the VPX cache and (if skipped) the PinMAME folder are
   * left out. Files named after the source folder (VPX also finds companion files by the folder name) are renamed
   * after the target folder.
   */
  /**
   * @return true if a DMD has already been added to the backglass with the B2S plugin
   */
  private boolean hasDmdDisplay(Game game) {
    try {
      DirectB2SData data = backglassService.getDirectB2SData(game);
      return data != null && data.getDmdDisplays() > 0;
    }
    catch (Exception e) {
      LOG.warn("Failed to read the backglass of \"{}\": {}", game.getGameDisplayName(), e.getMessage());
      return false;
    }
  }

  /**
   * Copies all versions of the backglass of a table, of all types ("Table.directb2s", "Table.B2SPro",
   * "Table (1).directb2s", ...), named after the target table and keeping their version marker, and the parked
   * backglasses, see {@link #copyParkedBackglasses(Game, File, File, String, boolean, List)}.
   *
   * @param restoreParked true to restore parked backglasses as backglass of the target table (VPX 10.9 targets)
   * @return the copied source files, including the {@link BackglassDisplaysFile}s
   */
  List<File> copyBackglassVersions(Game original, File targetFolder, String targetFileName, boolean restoreParked) throws IOException {
    File active = original.getDirectB2SFile();
    File backglassFolder = active.getParentFile();
    List<File> sources = new ArrayList<>();
    de.mephisto.vpin.restclient.directb2s.DirectB2S b2s = backglassService.getDirectB2SAndVersions(original);
    if (b2s != null) {
      for (String version : b2s.getVersions()) {
        sources.add(new File(backglassFolder, FilenameUtils.getName(version)));
      }
    }
    if (!sources.contains(active)) {
      sources.add(active);
      sources.addAll(BackglassNamingHelper.getSiblingBackglassFiles(active));
    }

    String targetBaseName = FilenameUtils.getBaseName(targetFileName);
    List<File> copied = new ArrayList<>();
    for (File source : sources) {
      if (!source.isFile() || copied.contains(source)) {
        continue;
      }
      File target = new File(targetFolder, BackglassNamingHelper.toVersionFileName(source.getName(), targetBaseName));
      if (!source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
        org.apache.commons.io.FileUtils.copyFile(source, target);
        LOG.info("Copied backglass \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
        BackglassDisplaysFile.copied(source, target);
      }
      copied.add(source);
      if (BackglassDisplaysFile.exists(source)) {
        copied.add(BackglassDisplaysFile.of(source));
      }
    }

    copyParkedBackglasses(original, backglassFolder, targetFolder, targetBaseName, restoreParked, copied);
    return copied;
  }

  /**
   * Copies the backglasses that were "parked" next to the table by other tools or by hand, usually to let a PUP pack
   * show the backglass instead: "Table.BG", "Table.directb2s.bak", "Table.directb2s.disabled", ... They are recognized
   * by their content, see {@link #findParkedBackglasses(File, String...)}.
   * <p>
   * With {@code restore} (VPX 10.9 target, where the renderer priorities decide between PUP and B2S), the first one
   * becomes the backglass of the table if the target has none, the others become disabled versions
   * ("Table (1).directb2s"). Otherwise they keep their name suffix, so that nothing changes for the target.
   */
  private void copyParkedBackglasses(Game original, @Nullable File backglassFolder, File targetFolder, String targetBaseName,
                                     boolean restore, List<File> copied) throws IOException {
    if (backglassFolder == null) {
      return;
    }
    String tableBaseName = FilenameUtils.getBaseName(original.getGameFile().getName());
    String backglassBaseName = FilenameUtils.getBaseName(original.getDirectB2SFile().getName());
    for (ParkedBackglass parked : findParkedBackglasses(backglassFolder, tableBaseName, backglassBaseName)) {
      if (copied.contains(parked.file())) {
        continue;
      }
      File target;
      if (restore) {
        File activeTarget = new File(targetFolder, targetBaseName + parked.type().getSuffix());
        boolean hasActive = BackglassNamingHelper.findExistingBackglassFileName(targetFolder, targetBaseName) != null;
        target = hasActive ? BackglassNamingHelper.uniqueBackglassFile(activeTarget) : activeTarget;
      }
      else {
        target = new File(targetFolder, targetBaseName + parked.suffix());
      }
      if (!parked.file().getAbsoluteFile().equals(target.getAbsoluteFile())) {
        org.apache.commons.io.FileUtils.copyFile(parked.file(), target);
        LOG.info("Copied parked backglass \"{}\" to \"{}\"", parked.file().getAbsolutePath(), target.getAbsolutePath());
      }
      copied.add(parked.file());
    }
  }

  /**
   * A backglass file next to the table that is not named like one.
   *
   * @param suffix the part of the file name after the base name, e.g. ".directb2s.bak"
   */
  record ParkedBackglass(File file, String suffix, BackglassFileType type) {
  }

  /**
   * @return the files "&lt;base name&gt;.&lt;anything&gt;" in the folder that are no backglass file by their name but by
   * their content (the DirectB2SData XML root), e.g. "Table.BG" or "Table.directb2s.bak"
   */
  static List<ParkedBackglass> findParkedBackglasses(File folder, String... baseNames) {
    List<ParkedBackglass> result = new ArrayList<>();
    String[] names = folder.list();
    if (names == null) {
      return result;
    }
    java.util.Arrays.sort(names, String.CASE_INSENSITIVE_ORDER);
    for (String name : names) {
      String extension = FilenameUtils.getExtension(name);
      if (BackglassFileType.isBackglassExtension(extension) || "vpx".equalsIgnoreCase(extension)) {
        continue;
      }
      for (String baseName : baseNames) {
        if (StringUtils.isEmpty(baseName) || name.length() <= baseName.length() + 1
            || !name.regionMatches(true, 0, baseName + ".", 0, baseName.length() + 1)) {
          continue;
        }
        File file = new File(folder, name);
        if (file.isFile() && isBackglassContent(file) && result.stream().noneMatch(p -> p.file().equals(file))) {
          String suffix = name.substring(baseName.length());
          BackglassFileType type = suffix.toLowerCase().startsWith(BackglassFileType.B2SPRO.getSuffix().toLowerCase() + ".")
              ? BackglassFileType.B2SPRO : BackglassFileType.DIRECTB2S;
          result.add(new ParkedBackglass(file, suffix, type));
        }
        break;
      }
    }
    return result;
  }

  /**
   * @return true if the file starts with the DirectB2SData XML root of .directb2s / .B2SPro files
   */
  static boolean isBackglassContent(File file) {
    try (java.io.InputStream in = new java.io.FileInputStream(file)) {
      byte[] head = in.readNBytes(1024);
      return new String(head, java.nio.charset.StandardCharsets.ISO_8859_1).toLowerCase().contains("<directb2sdata");
    }
    catch (IOException e) {
      return false;
    }
  }

  private void copyRemainingTableFiles(File sourceFile, File targetFolder, boolean skipPinMAME, List<File> alreadyCopied, boolean overwrite) {
    File sourceFolder = sourceFile.getParentFile();
    File[] entries = sourceFolder != null ? sourceFolder.listFiles() : null;
    if (entries == null || sourceFolder.getAbsoluteFile().equals(targetFolder.getAbsoluteFile())) {
      return;
    }
    int count = 0;
    for (File entry : entries) {
      String name = entry.getName();
      try {
        if (entry.isDirectory()) {
          if (name.equalsIgnoreCase("cache") || (skipPinMAME && name.equalsIgnoreCase(FolderLookupService.PINMAME_FOLDER))) {
            continue;
          }
          if (name.equalsIgnoreCase(MEDIAS_FOLDER) && !sourceFolder.getName().equals(targetFolder.getName())) {
            count += copyMediasFolder(entry, new File(targetFolder, name), sourceFolder.getName(), targetFolder.getName());
            continue;
          }
          count += copyFolder(entry, new File(targetFolder, name), overwrite);
          continue;
        }
        if (FilenameUtils.isExtension(name.toLowerCase(), "vpx") || alreadyCopied.stream().anyMatch(f -> f.getAbsoluteFile().equals(entry.getAbsoluteFile()))) {
          continue;
        }
        String targetName = name;
        if (FilenameUtils.getBaseName(name).equalsIgnoreCase(sourceFolder.getName()) && !sourceFolder.getName().equals(targetFolder.getName())) {
          String suffix = FilenameUtils.getExtension(name);
          targetName = targetFolder.getName() + (suffix.isEmpty() ? "" : "." + suffix);
        }
        File target = new File(targetFolder, targetName);
        if (overwrite || !target.exists()) {
          org.apache.commons.io.FileUtils.copyFile(entry, target);
          count++;
        }
      }
      catch (Exception e) {
        LOG.error("Failed to copy \"{}\" to \"{}\": {}", entry.getAbsolutePath(), targetFolder.getAbsolutePath(), e.getMessage(), e);
      }
    }
    if (count > 0) {
      LOG.info("Copied {} remaining file(s) of table folder \"{}\" to \"{}\"", count, sourceFolder.getAbsolutePath(), targetFolder.getAbsolutePath());
    }
  }

  /**
   * Copies the medias folder of a table into a table folder with another name: the media is named after the table
   * folder ({@code (Type) <folder name>.ext}), so these files are renamed for the new folder, otherwise neither VPX
   * nor Standalone mode would find them. Other files keep their name, existing files are not overwritten (the media
   * may already have been cloned, see {@link GameMediaService#cloneGameMedia(Game, Game)}).
   */
  static int copyMediasFolder(File source, File target, String oldName, String newName) throws IOException {
    int count = 0;
    File[] files = source.listFiles();
    if (files == null) {
      return 0;
    }
    for (File file : files) {
      if (file.isDirectory()) {
        // e.g. thumbnails of the wheel icons, they are re-created
        continue;
      }
      String renamed = StandaloneMediaAccessStrategy.renameMediaFileName(file.getName(), oldName, newName);
      File targetFile = new File(target, renamed != null ? renamed : file.getName());
      if (!targetFile.exists()) {
        target.mkdirs();
        java.nio.file.Files.copy(file.toPath(), targetFile.toPath());
        count++;
      }
    }
    return count;
  }

  /**
   * Copies the folder, existing files are only overwritten if {@code overwrite} is set.
   */
  private int copyFolder(File source, File target, boolean overwrite) throws IOException {
    int count = 0;
    try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files.walk(source.toPath())) {
      for (java.nio.file.Path path : (Iterable<java.nio.file.Path>) paths::iterator) {
        File targetFile = target.toPath().resolve(source.toPath().relativize(path)).toFile();
        if (java.nio.file.Files.isDirectory(path)) {
          targetFile.mkdirs();
        }
        else if (overwrite || !targetFile.exists()) {
          targetFile.getParentFile().mkdirs();
          java.nio.file.Files.copy(path, targetFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          count++;
        }
      }
    }
    return count;
  }

  /**
   * Copies the frontend media into the medias folder of the table, as proposed by the VPX file layout for frontends
   * ("zero install" tables, also used by the built-in frontend of VPX 10.9), see
   * {@link #exportMedias(FrontendMedia, File, String)}. In Standalone mode the medias folder is the media folder of
   * the frontend, so the media has already been cloned into it.
   *
   * @return true if all frontend media of the table has been copied
   */
  boolean exportMediasFolder(Game original, File targetFolder) {
    if (frontendService.getFrontendConnector().getMediaAccessStrategy() instanceof StandaloneMediaAccessStrategy) {
      return false;
    }
    try {
      FrontendMedia media = frontendService.getGameMedia(original);
      return media != null && exportMedias(media, new File(targetFolder, MEDIAS_FOLDER), targetFolder.getName());
    }
    catch (Exception e) {
      LOG.error("Failed to export the media of \"{}\" into the medias folder: {}", original.getGameDisplayName(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * Copies all media items as {@code (Type) <name>.ext}. Additional items of a screen are numbered like in Standalone
   * mode ({@code (Type) <name>01.ext}), VPX prefers the one without a number. Existing files are not overwritten.
   *
   * @return true if every media file exists in the medias folder now
   */
  static boolean exportMedias(FrontendMedia media, File mediasFolder, String name) {
    boolean complete = true;
    int count = 0;
    Map<VPinScreen, String> mediaTypes = getMediaTypes(media);
    for (VPinScreen screen : VPinScreen.values()) {
      //sorted, so that "Table.mp4" gets the name without a number and not "Table01.mp4"
      List<File> files = media.getMediaItems(screen).stream()
          .map(FrontendMediaItem::getFile)
          .filter(file -> file != null && file.isFile())
          .sorted(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER))
          .toList();
      int index = 0;
      for (File file : files) {
        String type = mediaTypes.get(screen);
        if (type == null) {
          complete = false;
          continue;
        }
        try {
          String suffix = "." + FilenameUtils.getExtension(file.getName()).toLowerCase();
          File target;
          do {
            target = new File(mediasFolder, "(" + type + ") " + name + (index == 0 ? "" : String.format("%02d", index)) + suffix);
            index++;
          }
          while (target.exists() && !org.apache.commons.io.FileUtils.contentEquals(file, target));

          if (!target.exists()) {
            org.apache.commons.io.FileUtils.copyFile(file, target);
            count++;
          }
        }
        catch (IOException e) {
          LOG.error("Failed to copy \"{}\" into \"{}\": {}", file.getAbsolutePath(), mediasFolder.getAbsolutePath(), e.getMessage(), e);
          complete = false;
        }
      }
    }
    LOG.info("Exported {} media file(s) into \"{}\"", count, mediasFolder.getAbsolutePath());
    return complete;
  }

  /**
   * VPMKeys.vbs in the scripts folder of a VPX installation holds the coin door switch settings, which VPX 10.9 has no
   * ini setting or UI for yet.
   */
  @Nullable
  private static File getCoinDoorSettingsFile(@Nullable GameEmulator emulator) {
    if (emulator == null || emulator.getInstallationFolder() == null) {
      return null;
    }
    File scripts = new File(emulator.getInstallationFolder(), "scripts");
    File[] matches = scripts.listFiles((dir, name) -> name.equalsIgnoreCase(VPMKEYS_FILE));
    return matches != null && matches.length > 0 ? matches[0] : new File(scripts, VPMKEYS_FILE);
  }

  boolean isCoinDoorSettingsDiffer(GameEmulator sourceEmulator, GameEmulator targetEmulator) {
    File source = getCoinDoorSettingsFile(sourceEmulator);
    File target = getCoinDoorSettingsFile(targetEmulator);
    if (source == null || target == null || !source.isFile() || source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
      return false;
    }
    try {
      return !target.isFile() || !org.apache.commons.io.FileUtils.contentEquals(source, target);
    }
    catch (IOException e) {
      LOG.warn("Failed to compare \"{}\" with \"{}\": {}", source.getAbsolutePath(), target.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  private void copyCoinDoorSettings(GameEmulator sourceEmulator, GameEmulator targetEmulator) {
    if (!isCoinDoorSettingsDiffer(sourceEmulator, targetEmulator)) {
      return;
    }
    File source = getCoinDoorSettingsFile(sourceEmulator);
    File target = getCoinDoorSettingsFile(targetEmulator);
    try {
      if (target.isFile()) {
        File backup = new File(target.getParentFile(), target.getName() + ".bak");
        org.apache.commons.io.FileUtils.copyFile(target, backup);
      }
      target.getParentFile().mkdirs();
      org.apache.commons.io.FileUtils.copyFile(source, target);
      LOG.info("Copied coin door settings \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
    }
    catch (Exception e) {
      LOG.error("Failed to copy \"{}\" to \"{}\": {}", source.getAbsolutePath(), target.getAbsolutePath(), e.getMessage(), e);
    }
  }
}
