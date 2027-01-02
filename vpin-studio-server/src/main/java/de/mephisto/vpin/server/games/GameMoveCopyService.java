package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.vpx.NixiePictures;
import de.mephisto.vpin.restclient.dmd.DMDBackupData;
import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheckDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyDescriptor;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vpx.VpxPluginFolders;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpmu.RomFileCopy;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VPXUtil;
import de.mephisto.vpin.server.util.FileUpdateWriter;
import de.mephisto.vpin.server.util.VPXFileScanner;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegSplitter;
import de.mephisto.vpin.restclient.system.ScoringDBMapping;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.playlists.Playlist;
import de.mephisto.vpin.server.puppack.PupDmdService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.server.directb2s.BackglassDisplaysFile;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.directb2s.ScreenResFrame;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import de.mephisto.vpin.server.highscores.cards.CardTemplatesService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import de.mephisto.vpin.server.vr.VRService;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import de.mephisto.vpin.server.competitions.CompetitionGameMoveService;
import de.mephisto.vpin.server.frontend.WheelAugmenter;
import de.mephisto.vpin.server.wovp.WovpPatchService;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

  private static final int MAX_SCRIPT_CHECKS = 25;
  static final String PLUGIN_PUP = "PUP";
  static final String PLUGIN_SERUM = "Serum";
  static final String PLUGIN_VNI = "VNI";
  static final String PLUGIN_ALTSOUND = "AltSound";
  static final String DEFAULT_CFG = "default.cfg";
  static final String PLUGIN_FLEXDMD = "FlexDMD";
  /**
   * The COM objects the FlexDMD plugin of VPX 10.9 replaces.
   */
  static final List<String> FLEXDMD_OBJECTS = List.of("FlexDMD.FlexDMD", "UltraDMD.DMDObject");
  static final String PLUGIN_SECTION_PREFIX = "Plugin.";
  static final String PINMAME_CHEAT = "Cheat";

  //Gottlieb System 80/80A tables use the speech samples of s3250u3.zip
  static final Set<String> SYS80_SCRIPTS = Set.of("sys80.vbs", "sys80a.vbs");
  static final String SYS80_SAMPLES = "s3250u3";

  /**
   * Longest path VPX can open (MAX_PATH without the terminating null), it is not "long path aware".
   */
  static final int MAX_PATH_LENGTH = 259;

  /**
   * Rule sheets, images and notes named after the table, see {@link #copyTableNamedFiles(File, File, String)}.
   */
  static final List<String> TABLE_NAMED_FILE_SUFFIXES = List.of("pdf", "png", "jpg", "txt");
  /**
   * Folders of an installation that are never copied as folders of a table, lowercase.
   */
  static final Set<String> RESERVED_FOLDER_NAMES = Set.of("music", "user", "scripts", "pov", "vpinmame", "pinmame", "roms",
      "nvram", "cfg", "altsound", "altcolor", "samples", "pupvideos", "medias", "tables", "cache", "backup", "backups", "docs",
      "plugins", "assets", "serum", "vni", "b2sserver", "directoutput", "pinupsystem", "flexdmd", "ultradmd", "dmd");
  /**
   * Files of the user folder that never belong to a single table, lowercase.
   */
  static final Set<String> USER_FILES_SKIPPED = Set.of("log.txt", "user.txt", "vpreg.stg", "vpreg.ini", "vpsaveedit.exe");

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
  private VpsService vpsService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private MediasFolderService mediasFolderService;

  @Autowired
  private CardTemplatesService cardTemplatesService;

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
  private PupDmdService pupDmdService;

  @Autowired
  private MoveCopySpaceService moveCopySpaceService;

  @Autowired
  private SystemService systemService;

  @Lazy
  @Autowired
  private VRService vrService;

  @Lazy
  @Autowired
  private CompetitionGameMoveService competitionGameMoveService;

  @Autowired
  private de.mephisto.vpin.server.highscores.HighscoreService highscoreService;

  @Autowired
  private VPinMameRomAliasService romAliasService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private de.mephisto.vpin.server.vpx.VpxSettingsService vpxSettingsService;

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
   *   <li>A move hands over the play statistics, the playlists, the favorites and the date the table has been added, see
   *   {@link FrontendService#transferGameData(int, int)}, and with {@link MoveCopyDescriptor#isExtendSqlPlaylists()} the
   *   target emulator is added to the SQL playlists that select the tables of the source emulator.</li>
   *   <li>{@link MoveCopyDescriptor#getEnablePlugins()}: these plugins are enabled in the VPinballX.ini of the target
   *   first, nothing is moved or copied if that fails.</li>
   *   <li>For VPX 10.9 targets that draw the backglass with the B2S plugin, the DMD is placed on the copied backglass,
   *   see {@link BackglassService#placeScoreViewDmd(int, String, Game)}. The .res file is not copied then, see
   *   {@link #copyResFile(Game, Game, File)}.</li>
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

    vpxSettingsService.enablePlugins(targetEmulator, descriptor.getEnablePlugins());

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
    TargetFile targetFile = resolveTargetFile(original, targetEmulator, createSubfolder ? subfolderNaming : null, descriptor.isOverwriteExistingFolder());
    File target = targetFile.file();
    File targetSubFolder = targetFile.subfolder();
    boolean overwriteExistingFolder = targetFile.existingFolder();
    if (overwriteExistingFolder) {
      LOG.info("Copying \"{}\" into the existing folder \"{}\", existing files are overwritten", original.getGameDisplayName(), targetSubFolder.getAbsolutePath());
    }
    if (targetSubFolder != null) {
      targetSubFolder.mkdirs();
      if (perTableTarget && !skipPinMAME) {
        //must exist before the moved table is resolved, so that all its files are looked up next to it
        folderLookupService.createPerTableFileStructure(targetSubFolder);
      }
    }

    org.apache.commons.io.FileUtils.copyFile(sourceFile, target);
    LOG.info("Copied \"{}\" to \"{}\"", sourceFile.getAbsolutePath(), target.getAbsolutePath());

    //before the table is registered: the information file of an existing folder may belong to another table of it
    if (overwriteExistingFolder) {
      try {
        VpxTableInfoFile.createOwnFile(target, VpxTableInfoFile.find(sourceFile));
      }
      catch (IOException e) {
        LOG.error("Failed to create the table information file of \"{}\": {}", target.getAbsolutePath(), e.getMessage(), e);
      }
    }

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
    TableDetails targetTableDetails = resolveTargetTableDetails(original, returningGameId, importedGame, targetEmulator, move);
    targetTableDetails.setGameFileName(targetFileName);
    targetTableDetails.setGameDisplayName(original.getGameDisplayName());
    gameMediaService.saveTableDetails(targetTableDetails, returningGameId, false);
    frontendService.updateTableFileUpdated(returningGameId);

    //copy media and directly associated files; without a media folder of the target the copies would end up in a
    //folder the frontend never reads (relative to the working directory) and a move would delete the originals
    boolean mediaCopied = false;
    //both without a media folder: the medias folder of the table is copied like in Standalone mode
    boolean mediasFolderCloned = !hasMediaFolder(targetEmulator) && isUsingMediasFolder(original) && isUsingMediasFolder(importedGame);
    if (hasMediaFolder(targetEmulator) || mediasFolderCloned) {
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
    //script override: the move deletes it from the source, it must be named exactly like the table file
    FileUtils.cloneFile(original.getVBSFile(), targetParent, target.getName());
    //Nixie and ScoreView plugin layouts of VPX 10.8.1+
    for (String suffix : TABLE_SIDECAR_SUFFIXES) {
      FileUtils.cloneFile(new File(sourceFile.getParentFile(), FilenameUtils.getBaseName(sourceFile.getName()) + "." + suffix), targetParent, target.getName());
    }
    NixiePictures.copy(sourceFile, target);
    gameMediaService.cloneVRIniFile(original, target);
    //a table folder in the VPX 10.8.1 layout is copied with all its content below
    if (!perTableSource) {
      String sourceProfile = vpxSettingsService.getProfileName(original.getEmulator());
      copyProfileIni(sourceFile, sourceProfile, targetParent, target.getName());
      if (original.isIniFallbackSupported()) {
        copyFolderCompanionFiles(sourceFile, sourceProfile, targetParent, target.getName());
      }
      copyTableNamedFiles(sourceFile, targetParent, target.getName());
      copyTableNamedFolders(sourceFile, targetParent);
    }
    copyTelemetryBackups(sourceFile, target);
    String script = readScript(original);

    //carry over ROM/NVRAM, ALT sound/color, DMD package and music assets, see method javadoc
    if (!skipPinMAME) {
      copyRomAndNvRam(original, importedGame);
      List<String> alternateRoms = copyAlternateRoms(original, script, importedGame, targetEmulator, targetParent, perTableTarget);
      copyCfg(original, importedGame);
      copySamples(original, importedGame, alternateRoms);
      copyFolderIfPresent(altSoundService.getAltSoundFolder(original), altSoundService.getAltSoundInstallFolder(importedGame), "ALT sound package");
      altColorService.copyAltColor(original, importedGame);
    }
    copyHighscoreFiles(original, importedGame);
    copyUserFiles(original, importedGame, script);
    copyDmdPackage(original, importedGame);
    copyMusic(original, importedGame);
    copyPupPack(original, importedGame);

    //a table folder in the VPX 10.8.1 layout may hold more than the files known above (rule sheets, scripts, PinMAME
    //memory maps, ...), which would get lost when the folder is deleted after a move
    if (perTableSource && targetSubFolder != null) {
      List<File> handledFiles = new ArrayList<>(copiedBackglasses);
      handledFiles.add(original.getResFile()); //see copyResFile(..)
      handledFiles.addAll(original.getVRIniFiles()); //see cloneVRIniFile(..), they are named after the target table
      File sourceInfo = VpxTableInfoFile.find(sourceFile);
      if (sourceInfo != null) {
        handledFiles.add(sourceInfo); //see copyTableInfoFile(..), it has been updated since
      }
      copyRemainingTableFiles(sourceFile, target, skipPinMAME, handledFiles, overwriteExistingFolder);
    }
    //scripts loaded with ExecuteGlobal GetTextFile(..) that the target installation does not have
    copyIncludedScripts(original, importedGame, targetEmulator);
    //VPX 10.9 plugins read their per table settings from the table ini only, after copyRemainingTableFiles(..).
    //Only into the ini of this table: a <folder>.ini is read by the other tables of the folder too, the table gets a
    //copy of it when something is written (Game#updateTableIni)
    String targetProfile = vpxSettingsService.getProfileName(targetEmulator);
    updateTableIni(target, targetProfile, ini -> backglassService.migrateTableSettingsToPlugin(original, targetEmulator, ini));
    updateTableIni(target, targetProfile, ini -> migratePinMameSettings(original, targetEmulator, ini));
    if (EmulatorVersion.isVpx109CommandLine(targetEmulator.getEmulatorVersion())) {
      updateTableIni(target, targetProfile, ini -> vpxSettingsService.resetMissingBackglassPlugin(ini, targetEmulator));
      removeLegacyWindowSettings(target, targetProfile, de.mephisto.vpin.server.vr.VRTableIniSwapper.findVRIniFiles(
          new File(targetParent, FilenameUtils.getBaseName(target.getName()) + ".ini")));
    }

    //after the table ini is complete, it can disable the B2S plugin
    boolean resSkipped = !copyResFile(original, importedGame, target);
    if (descriptor.isExportMediasFolder() && perTableTarget && targetSubFolder != null && !mediasFolderCloned) {
      boolean exported = exportMediasFolder(original, target);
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
    //the statistics and the favorite flag, before the original is deleted
    frontendService.writeTableInfoFileOfCopy(importedGame.getId(), original.getId());
    cardTemplatesService.copyAssignments(original, gameService.getGame(importedGame.getId()));
    copyBackglassRandomized(original, importedGame.getId());

    //the table has been scanned before its highscore files were copied, the highscore type is only known afterwards
    gameService.scanScore(returningGameId, EventOrigin.USER_INITIATED);

    //the position of the DMD on the PUP pack, VPX 10.9 has no DMD window on top of it
    pupDmdService.writeDmdPosition(original, importedGame);

    if (move) {
      //before the frontend entry of the original is deleted
      frontendService.transferGameData(original.getId(), returningGameId);
      if (descriptor.isExtendSqlPlaylists()) {
        frontendService.extendSqlPlaylists(original.getEmulatorId(), targetEmulator.getId());
      }
      //before the scores of the original are deleted
      competitionGameMoveService.reassign(original.getId(), returningGameId);
      //clean up the original table now that the copy at the target emulator succeeded;
      //assets not covered by copying above are intentionally left in place, see method javadoc
      DeleteDescriptor deleteDescriptor = new DeleteDescriptor();
      deleteDescriptor.setGameIds(Collections.singletonList(original.getId()));
      deleteDescriptor.setDeleteTable(true);
      deleteDescriptor.setDeleteDirectB2s(true);
      deleteDescriptor.setDeletePov(true);
      deleteDescriptor.setDeleteIni(true);
      //a .res file the target does not read has not been copied, so it must not get lost
      deleteDescriptor.setDeleteRes(!resSkipped);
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
      if (!sourceFile.exists()) {
        deleteTelemetryBackups(sourceFile);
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

    if (!move) {
      highscoreService.copyAnonymousPlayers(original, importedGame);
    }

    //the original keeps its backglass unchanged, unless it is moved: then the unchanged file is kept as ".backup"
    if (backglassService.isPluginDmd(importedGame) && importedGame.getDirectB2SFile().isFile()) {
      backglassService.placeScoreViewDmd(targetEmulator.getId(), BackglassNamingHelper.getRelativeBackglassFileName(importedGame), gameService.getGame(importedGame.getId()));
    }

    //the game has been scanned before its backglasses were copied: the backglass cache has no entry for them yet and
    //the cached game has no backglass versions (table overview, backglass side panel), both are refreshed here
    backglassService.getDirectB2SAndVersions(importedGame);

    //the media has been copied without a competition badge
    competitionGameMoveService.refreshWheelBadge(gameService.getGame(returningGameId));

    mediasFolderService.requestUpdate(returningGameId);
    LOG.info("{} of \"{}\" to emulator \"{}\" successful.", move ? "Move" : "Copy", importedGame.getGameDisplayName(), targetEmulator.getName());
    Game result = gameService.reload(returningGameId);
    return result != null ? result : gameService.getGame(returningGameId);
  }

  /**
   * Copies the .res file of the original table, unless the target draws the backglass with the B2S plugin of VPX 10.9,
   * which does not read it, see {@link BackglassService#isScreenResIgnored(int, Game)}.
   *
   * @return false if the original has a .res file that has been skipped
   */
  boolean copyResFile(@NonNull Game original, @NonNull Game importedGame, @NonNull File target) throws IOException {
    File sourceRes = original.getResFile();
    if (!sourceRes.exists()) {
      return true;
    }
    if (backglassService.isScreenResIgnored(importedGame.getEmulatorId(), importedGame)) {
      LOG.info("Skipped \"{}\", the B2S plugin of the target emulator does not read .res files", sourceRes.getAbsolutePath());
      return false;
    }

    File targetParent = target.getParentFile();
    String targetBaseName = FilenameUtils.getBaseName(target.getName());
    FileUtils.cloneFile(sourceRes, targetParent, target.getName());
    //the .res file references its frame by an absolute path, the copy must use its own one, a move deletes the
    //source frame together with the source .res file
    File targetRes = new File(targetParent, targetBaseName + ".res");
    if (targetRes.exists()) {
      ScreenResFrame.relocateFrame(targetRes, original.getDirectB2SFile(),
          new File(targetParent, targetBaseName + BackglassFileType.DIRECTB2S.getSuffix()), false);
    }
    return true;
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
   *   <li>the competition ids, see {@link CompetitionGameMoveService#resolveTourneyId(String, String, boolean)}</li>
   *   <li>the media search term is cleared, the cloned media files are named after the game name</li>
   * </ul>
   * Falls back to the table details of the imported game when the ones of the original can't be read.
   */
  private TableDetails resolveTargetTableDetails(Game original, int returningGameId, Game importedGame, GameEmulator targetEmulator, boolean move) {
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
    String importedTourneyId = importedTableDetails != null ? importedTableDetails.getTourneyId() : null;
    targetTableDetails.setTourneyId(CompetitionGameMoveService.resolveTourneyId(targetTableDetails.getTourneyId(), importedTourneyId, move));
    targetTableDetails.setEmulatorId(targetEmulator.getId());
    targetTableDetails.setGameName(importedGame.getGameName());
    return targetTableDetails;
  }

  /**
   * Prepares the folder of a cloned table for the VPX 10.8.1 layout. Must be called before the clone is scanned, otherwise
   * its ROM would be the alias name and its files would go into the shared folders.
   */
  public void prepareClone(@NonNull Game original, @NonNull File cloneFolder) {
    folderLookupService.createPerTableFileStructure(cloneFolder);
    copyRomAlias(original, original.getEmulator(), cloneFolder, true);
  }

  /**
   * Copies the files of the original table a clone needs in its own folder (VPX 10.8.1 layout): ROM, alias, NVRAM, .cfg,
   * samples, ALT sound, ALT color, music, highscore and user files, scripts, plugin layouts, the ini of the VPX profile and,
   * if the original uses this layout too, everything else in its folder. Script overrides of the original are left out,
   * they would replace the script of the uploaded table. Existing files of the clone are kept.
   */
  public void copyCloneFiles(@NonNull Game original, @NonNull Game clone) {
    File sourceFile = original.getGameFile();
    File target = clone.getGameFile();
    File targetFolder = target.getParentFile();
    GameEmulator emulator = clone.getEmulator();
    String script = readScript(original);

    copyRomAndNvRam(original, clone);
    List<String> alternateRoms = copyAlternateRoms(original, script, clone, emulator, targetFolder, true);
    copyCfg(original, clone);
    copySamples(original, clone, alternateRoms);
    copyFolderIfPresent(altSoundService.getAltSoundFolder(original), altSoundService.getAltSoundInstallFolder(clone), "ALT sound package");
    altColorService.copyAltColor(original, clone);
    copyHighscoreFiles(original, clone);
    copyUserFiles(original, clone, script);
    copyDmdPackage(original, clone);
    copyMusic(original, clone);
    if (isPupPackNeededNextToTable(original, emulator)) {
      copyPupPack(original, clone);
    }

    if (folderLookupService.isPerTableFileStructure(original)) {
      List<File> skipped = new ArrayList<>(List.of(original.getVBSFile(), original.getResFile(),
          WovpPatchService.getBackupFile(sourceFile), WovpPatchService.getScriptBackupFile(original.getVBSFile()),
          new File(sourceFile.getParentFile(), sourceFile.getParentFile().getName() + ".vbs")));
      skipped.addAll(original.getVRIniFiles()); // copied with the table already
      // files named after the table keep its name, also if the folder of the original has the same name
      File[] tableFiles = sourceFile.getParentFile().listFiles(file -> file.isFile() && !skipped.contains(file)
          && !FilenameUtils.isExtension(file.getName().toLowerCase(), "vpx")
          && FilenameUtils.getBaseName(file.getName()).equalsIgnoreCase(FilenameUtils.getBaseName(sourceFile.getName())));
      for (File file : tableFiles != null ? tableFiles : new File[0]) {
        skipped.add(file);
        try {
          copyAssetFile(file, new File(targetFolder, FilenameUtils.getBaseName(target.getName()) + "." + FilenameUtils.getExtension(file.getName())), "table file", false);
        }
        catch (Exception e) {
          LOG.error("Failed to copy \"{}\" to \"{}\": {}", file.getAbsolutePath(), targetFolder.getAbsolutePath(), e.getMessage(), e);
        }
      }
      copyRemainingTableFiles(sourceFile, target, false, skipped, false);
    }
    else {
      if (original.isIniFallbackSupported()) {
        copyFolderCompanionFiles(sourceFile, original.getIniProfile(), targetFolder, target.getName());
      }
      copyTableNamedFiles(sourceFile, targetFolder, target.getName());
      copyTableNamedFolders(sourceFile, targetFolder);
    }
    copyIncludedScripts(original, clone, emulator);

    String scriptName = FilenameUtils.getBaseName(target.getName()) + ".vbs";
    for (File override : List.of(new File(targetFolder, scriptName), new File(targetFolder, "user/" + scriptName), new File(targetFolder, "scripts/" + scriptName))) {
      if (override.isFile() && !override.delete()) {
        LOG.warn("Failed to delete the script override {} of the original table", override.getAbsolutePath());
      }
    }
  }

  /**
   * Copies the files next to a table that are named after it and not handled by the clone itself: Nixie and ScoreView
   * plugin layouts and the ini of the VPX profile.
   */
  public void copyCloneSidecarFiles(@NonNull Game original, @NonNull File cloneFile) throws IOException {
    File sourceFile = original.getGameFile();
    for (String suffix : TABLE_SIDECAR_SUFFIXES) {
      FileUtils.cloneFile(new File(sourceFile.getParentFile(), FilenameUtils.getBaseName(sourceFile.getName()) + "." + suffix), cloneFile.getParentFile(), cloneFile.getName());
    }
    NixiePictures.copy(sourceFile, cloneFile);
    if (original.isIniFallbackSupported()) {
      copyProfileIni(sourceFile, original.getIniProfile(), cloneFile.getParentFile(), cloneFile.getName());
    }
  }

  /**
   * A PUP pack of the PinUP system is still found for the clone, unless the plugin of VPX 10.9 only reads the table folder.
   */
  private boolean isPupPackNeededNextToTable(@NonNull Game original, @NonNull GameEmulator emulator) {
    boolean ownPack = new File(original.getGameFile().getParentFile(), "pupvideos").isDirectory()
        && FolderLookupService.isOwnTableFolder(original.getGameFile().getParentFile(), emulator.getGamesFolder());
    return ownPack || (EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())
        && vpxSettingsService.getPluginFolders(emulator).pupFolder() == null);
  }

  /**
   * Completes a table in the VPX 10.8.1 layout from the shared VPinMAME folders, e.g. a table file uploaded on its own:
   * the ROM alias (VPMAlias.txt → pinmame/alias.txt, VPX 10.9 only reads this one), the alternate ROMs the script names,
   * the NVRAM, the .cfg and default.cfg of the ROM and the PinMAME samples. The ROM itself, ALT sound and ALT color are
   * copied by {@link FolderLookupService}. Existing files next to the table are kept.
   */
  public void copySharedPinMameFiles(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!game.isVpxGame() || emulator == null || game.getGameFile() == null || !folderLookupService.isPerTableFileStructure(game)) {
      return;
    }
    File tableFolder = game.getGameFolder();
    String script = readScript(game);
    copyRomAlias(game, emulator, tableFolder, true);
    List<String> alternateRoms = copyAlternateRoms(game, script, game, emulator, tableFolder, true);
    String rom = StringUtils.isNotEmpty(game.getRom()) ? game.getRom() : game.getScannedRom();
    try {
      if (StringUtils.isNotEmpty(rom)) {
        File nvRam = folderLookupService.findPinMameFile(game, "nvram", rom + ".nv");
        if (nvRam != null) {
          copyAssetFile(nvRam, new File(folderLookupService.getNvRamFolder(game), nvRam.getName()), "NVRAM", false);
        }
      }
      File cfgFolder = folderLookupService.getCfgFolder(game);
      if (cfgFolder != null) {
        for (String name : StringUtils.isNotEmpty(rom) ? List.of(rom + ".cfg", DEFAULT_CFG) : List.of(DEFAULT_CFG)) {
          File cfg = folderLookupService.findPinMameFile(game, "cfg", name);
          if (cfg != null) {
            copyAssetFile(cfg, new File(cfgFolder, cfg.getName()), "PinMAME .cfg file", false);
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the NVRAM/cfg of \"{}\" next to the table: {}", game.getGameDisplayName(), e.getMessage(), e);
    }
    copySamples(game, game, alternateRoms);
  }

  /**
   * Adds the ROM alias of a table without its own pinmame/roms folder to the alias files of the shared folder: the PinMAME
   * plugin of VPX 10.9 does not read the VPMAlias.txt.
   */
  public void writeSharedRomAlias(@NonNull Game game) {
    copyRomAlias(game, game.getEmulator(), game.getGameFolder(), false);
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
          RomFileCopy.copy(sourceRom, targetRom);
          LOG.info("Copied ROM \"{}\" to \"{}\"", sourceRom.getAbsolutePath(), targetRom.getAbsolutePath());

          //a split clone ROM does not start without its parent, which must be next to it in pinmame/roms
          for (File parentRom : vPinMameService.getParentRomFiles(sourceRom)) {
            copyAssetFile(parentRom, new File(targetRomFolder, parentRom.getName()), "parent ROM", false);
          }
          File godotOverride = RomFileCopy.findGodotOverride(sourceRom);
          if (godotOverride != null) {
            copyAssetFile(godotOverride, new File(targetRomFolder, godotOverride.getName()), "VPMU settings", false);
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
      //PinMAME's settings for all ROMs; a table in the per table layout only reads the cfg folder next to it
      if (targetCfgFolder != null && folderLookupService.isPerTableFileStructure(importedGame)) {
        File defaultCfg = folderLookupService.findPinMameFile(original, "cfg", DEFAULT_CFG);
        if (defaultCfg != null) {
          copyAssetFile(defaultCfg, new File(targetCfgFolder, DEFAULT_CFG), "PinMAME default.cfg", false);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy PinMAME .cfg file for \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies the highscore files that do not belong to PinMAME: the highscore text file of EM tables, the "_glf.ini" file
   * next to the table, and the entries of the table in the VPReg.stg file (VPReg.ini of VPX 10.9) for tables saving
   * values via the script, see
   * {@link #copyVPRegEntries(Game, File)}.
   */
  private void copyHighscoreFiles(Game original, Game importedGame) {
    try {
      File targetUserFolder = folderLookupService.getUserFolder(importedGame);

      File sourceHsFile = highscoreService.findHighscoreTextFile(original);
      if (sourceHsFile != null) {
        copyAssetFile(sourceHsFile, new File(targetUserFolder, sourceHsFile.getName()), "highscore text file", true);
      }

      File sourceIniFile = highscoreService.getHighscoreIniFile(original);
      if (sourceIniFile != null && sourceIniFile.exists()) {
        copyAssetFile(sourceIniFile, new File(importedGame.getGameFile().getParentFile(), sourceIniFile.getName()), "highscore ini file", true);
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
    String script = readScript(original);
    if (!vpRegHighscores && !VPRegSplitter.usesVPReg(script)) {
      return;
    }

    File source = folderLookupService.getVPRegFileForGame(original).getFile();
    if (source == null || !source.isFile()) {
      //tables saving settings only (no highscores) are not found by the highscore lookup
      source = new File(folderLookupService.getUserFolder(original), "VPReg.stg");
      File legacyUserFolder = folderLookupService.getLegacyUserFolder(original);
      if (!source.isFile() && legacyUserFolder != null) {
        source = new File(legacyUserFolder, "VPReg.stg");
      }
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
   * looks for it. The PUP pack in the PinUP Popper folder is kept, as PinUP Popper still uses it. The plugin reads
   * pupvideos of every table folder, also without a pinmame folder ("skip VPinMAME files").
   */
  private void copyPupPack(Game original, Game importedGame) {
    GameEmulator targetEmulator = importedGame.getEmulator();
    boolean ownFolder = targetEmulator != null && targetEmulator.isPerTableFileStructureSupported()
        && FolderLookupService.isOwnTableFolder(importedGame.getGameFolder(), targetEmulator.getGamesFolder());
    if (!ownFolder) {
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
      // where new files go, even if VPX would also find the ones of a shared folder
      File targetMusicRoot = folderLookupService.getMusicFolder(importedGame);
      File targetMusicFolder = targetMusicRoot != null ? folderLookupService.getGameMusicFolder(importedGame, targetMusicRoot) : null;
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
   * The table file at the target of a move/copy.
   *
   * @param subfolder      the folder of the table, null if the file is placed directly into the tables folder
   * @param existingFolder true if the files are copied into an already existing table folder
   */
  record TargetFile(@NonNull File file, @Nullable File subfolder, boolean existingFolder) {
  }

  /**
   * Resolves where the table file is placed at the target, without creating anything. Also used for the preview of the
   * dialog, see {@link MoveCopyCheck#getTargetFiles()}.
   *
   * @param subfolderNaming   the naming of the new subfolder, null to preserve the subfolder structure of the source
   * @param useExistingFolder VPX 10.8.1/10.9 layout: use an existing table folder instead of a new one with a unique
   *                          name, the user has to confirm this, see {@link #check(List, int, SubfolderNaming)}
   */
  TargetFile resolveTargetFile(Game original, GameEmulator targetEmulator, @Nullable SubfolderNaming subfolderNaming, boolean useExistingFolder) {
    File gamesFolder = targetEmulator.getGamesFolder();
    String fileName = original.getGameFile().getName();
    String relativeName = original.getGameFileName();
    if (subfolderNaming != null) {
      File subfolder = new File(gamesFolder, resolveSubfolderName(original, subfolderNaming));
      boolean existing = targetEmulator.isPerTableFileStructureSupported() && useExistingFolder && subfolder.isDirectory()
          && !isSourceTableFolder(original, subfolder);
      if (!existing) {
        subfolder = FileUtils.uniqueFolder(subfolder);
      }
      return new TargetFile(new File(subfolder, fileName), subfolder, existing);
    }
    int separator = FileUtils.lastSeparatorIndex(relativeName);
    if (separator >= 0) {
      File subfolder = FileUtils.uniqueFolder(new File(gamesFolder, relativeName.substring(0, separator)));
      return new TargetFile(new File(subfolder, fileName), subfolder, false);
    }
    return new TargetFile(FileUtils.uniqueFile(new File(gamesFolder, fileName)), null, false);
  }

  /**
   * The preview of the table file at the target for every folder naming. An existing table folder is shown as it is,
   * because the user is asked to use it before anything is copied.
   */
  void addTargetFiles(MoveCopyCheck check, Game game, GameEmulator targetEmulator) {
    if (targetEmulator.getGamesFolder() == null || game.getGameFile() == null || StringUtils.isEmpty(game.getGameFileName())) {
      return;
    }
    for (SubfolderNaming naming : SubfolderNaming.values()) {
      check.getTargetFiles().put(naming, resolveTargetFile(game, targetEmulator, naming, true).file().getAbsolutePath());
    }
    if (!targetEmulator.isPerTableFileStructureSupported()) {
      check.setTargetFileWithoutSubfolder(resolveTargetFile(game, targetEmulator, null, false).file().getAbsolutePath());
    }
  }

  /**
   * Resolves the subfolder name a table is placed into when {@code createSubfolder} is enabled,
   * sanitizing it for use as a Windows folder name.
   */
  String resolveSubfolderName(Game original, SubfolderNaming subfolderNaming) {
    String name;
    switch (subfolderNaming) {
      case TABLE_DISPLAY_NAME:
        name = original.getGameDisplayName();
        break;
      case VPS_NAME:
        VpsTable vpsTable = StringUtils.isEmpty(original.getExtTableId()) ? null : vpsService.getTableById(original.getExtTableId());
        String vpsName = vpsTable != null ? FileUtils.toFolderName(vpsTable.getDisplayName()) : "";
        if (!vpsName.isEmpty()) {
          return vpsName;
        }
        //not linked with VPS or the entry has been removed there
        name = FilenameUtils.getBaseName(original.getGameFileName());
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
   * they need, which of their files would not be found at the target and whether the coin door settings (VPMKeys.vbs) of
   * the installations differ.
   */
  public MoveCopyCheck check(List<Integer> gameIds, int targetEmulatorId) {
    return check(gameIds, targetEmulatorId, SubfolderNaming.TABLE_NAME);
  }

  /**
   * See {@link #check(List, int)}, additionally the table folders that already exist at a target with the VPX
   * 10.8.1/10.9 layout are looked up with the given naming, see {@link MoveCopyCheck#getExistingFolders()}.
   */
  public MoveCopyCheck check(List<Integer> gameIds, int targetEmulatorId, @Nullable SubfolderNaming subfolderNaming) {
    MoveCopyCheckDescriptor descriptor = new MoveCopyCheckDescriptor();
    descriptor.setGameIds(gameIds);
    descriptor.setTargetEmulatorId(targetEmulatorId);
    descriptor.setSubfolderNaming(subfolderNaming);
    return check(descriptor);
  }

  public MoveCopyCheck check(MoveCopyCheckDescriptor descriptor) {
    List<Integer> gameIds = descriptor.getGameIds();
    int targetEmulatorId = descriptor.getTargetEmulatorId();
    SubfolderNaming subfolderNaming = descriptor.getSubfolderNaming();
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
    check.setMediaFolderMissing(!hasMediaFolder(targetEmulator));
    check.setMaxPathLength(MAX_PATH_LENGTH);
    if (gameIds.size() == 1) {
      addTargetFiles(check, games.get(0), targetEmulator);
    }
    if (sourceEmulator != null) {
      check.setSqlPlaylists(frontendService.getSqlPlaylistsToExtend(sourceEmulator.getId(), targetEmulator.getId()).stream().map(Playlist::getName).toList());
    }
    if (descriptor.isCheckSpace()) {
      check.setMissingSpace(moveCopySpaceService.getMissingSpace(games, targetEmulator, getMediaTarget(targetEmulator), descriptor));
    }

    if (!targetEmulator.isPerTableFileStructureSupported()) {
      return check;
    }
    SubfolderNaming naming = subfolderNaming != null ? subfolderNaming : SubfolderNaming.TABLE_NAME;
    addExistingFolders(check, games, targetEmulator, naming);

    //the files placed next to the table are only used by the plugins of VPX 10.8.1+
    Map<String, List<String>> neededPlugins = new LinkedHashMap<>();
    int scriptCount = 0;
    boolean vpx109 = EmulatorVersion.isVpx109CommandLine(targetEmulator.getEmulatorVersion());
    for (Game game : games) {
      String name = game.getGameDisplayName();
      if (StringUtils.isNotEmpty(game.getRom())) {
        neededPlugins.computeIfAbsent(PLUGIN_PINMAME, k -> new ArrayList<>()).add(name);
      }
      if (game.getDirectB2SFile().exists()) {
        neededPlugins.computeIfAbsent(PLUGIN_B2S, k -> new ArrayList<>()).add(name);
      }
      try {
        PupPack pupPack = pupPacksService.getPupPack(game);
        if (pupPack != null) {
          neededPlugins.computeIfAbsent(PLUGIN_PUP, k -> new ArrayList<>()).add(name);
        }
        //reading the script takes a moment, so it is only done for a limited number of tables
        String script = vpx109 && ++scriptCount <= MAX_SCRIPT_CHECKS ? readScript(game) : null;
        //the FlexDMD plugin replaces both COM objects
        DMDPackage dmdPackage = dmdService.getDMDPackage(game);
        if ((dmdPackage != null && dmdPackage.isValid()) || FLEXDMD_OBJECTS.stream().anyMatch(o -> VPXFileScanner.containsCode(script, o))) {
          neededPlugins.computeIfAbsent(PLUGIN_FLEXDMD, k -> new ArrayList<>()).add(name);
        }
        int longestPath = getLongestTargetPath(game, pupPack, new File(targetEmulator.getGamesFolder(), resolveSubfolderName(game, naming)));
        if (longestPath > MAX_PATH_LENGTH) {
          check.getLongPathTables().add(name + " (" + longestPath + ")");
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
          }
        }
      }
      catch (Exception e) {
        LOG.warn("Failed to check \"{}\" for the move/copy: {}", name, e.getMessage());
      }
    }

    Map<String, List<String>> disabledPlugins = VpxPluginFolders.findDisabledPlugins(vpxService.getVPXFile(targetEmulator),
        targetEmulator.getEmulatorVersion(), neededPlugins);
    //null: VPX 10.8.1 needs them to be enabled in the ini, but has not created it yet
    check.setVpxIniMissing(disabledPlugins == null);
    check.setDisabledPlugins(new ArrayList<>((disabledPlugins != null ? disabledPlugins : neededPlugins).keySet()));

    //the AltSound, Serum and VNI plugins never read the VPinMAME folder, only the folder next to the table or the one set
    //in the VPinballX.ini, which the files are not copied to when the VPinMAME files are skipped
    if (vpx109) {
      VpxPluginFolders pluginFolders = vpxSettingsService.getPluginFolders(targetEmulator);
      Set<String> skipTables = new LinkedHashSet<>();
      if (pluginFolders.altSoundFolder() == null) {
        skipTables.addAll(neededPlugins.getOrDefault(PLUGIN_ALTSOUND, List.of()));
      }
      if (pluginFolders.serumPath() == null) {
        skipTables.addAll(neededPlugins.getOrDefault(PLUGIN_SERUM, List.of()));
      }
      if (pluginFolders.vniPath() == null) {
        skipTables.addAll(neededPlugins.getOrDefault(PLUGIN_VNI, List.of()));
      }
      check.setSkippedAssetTables(new ArrayList<>(skipTables));
    }
    return check;
  }

  /**
   * The length of the longest path a file of the table gets in the given target folder (VPX 10.8.1 layout): the table
   * file, the PUP pack in pupvideos, the ALT sound in pinmame/altsound and, for a source in this layout, everything in
   * its folder. VPX is not "long path aware", it can not open files with longer paths than {@value #MAX_PATH_LENGTH}
   * characters.
   */
  int getLongestTargetPath(Game game, @Nullable PupPack pupPack, File targetFolder) {
    String base = targetFolder.getAbsolutePath();
    int longest = base.length() + 1 + game.getGameFile().getName().length();
    try {
      if (pupPack != null && pupPack.getPupPackFolder() != null && pupPack.getPupPackFolder().isDirectory()) {
        File folder = pupPack.getPupPackFolder();
        longest = Math.max(longest, getLongestPath(folder, base + File.separator + "pupvideos" + File.separator + folder.getName()));
      }
      File altSoundFolder = altSoundService.getAltSoundFolder(game);
      if (altSoundFolder != null && altSoundFolder.isDirectory()) {
        longest = Math.max(longest, getLongestPath(altSoundFolder,
            base + File.separator + FolderLookupService.PINMAME_FOLDER + File.separator + "altsound" + File.separator + altSoundFolder.getName()));
      }
      if (folderLookupService.isPerTableFileStructure(game)) {
        longest = Math.max(longest, getLongestPath(game.getGameFolder(), base));
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to check the path lengths of \"{}\": {}", game.getGameDisplayName(), e.getMessage());
    }
    return longest;
  }

  /**
   * @return the length of the longest path of a file in the folder, when the folder is placed at the given path
   */
  static int getLongestPath(File folder, String targetPath) throws IOException {
    int longest = 0;
    java.nio.file.Path root = folder.toPath();
    try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files.walk(root)) {
      for (java.nio.file.Path path : (Iterable<java.nio.file.Path>) paths::iterator) {
        if (java.nio.file.Files.isRegularFile(path)) {
          longest = Math.max(longest, targetPath.length() + 1 + root.relativize(path).toString().length());
        }
      }
    }
    return longest;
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
      Game copy = findCopy(game, targetEmulator, subfolderNaming);
      if (copy != null && copy.getId() != game.getId()) {
        check.getUpdatableGameIds().add(game.getId());
      }
    }
  }

  /**
   * The copy of the table that would be updated: registered with the target emulator, in the table folder of the given
   * naming and with the file name of the original.
   */
  @Nullable
  Game findCopy(@NonNull Game original, @NonNull GameEmulator targetEmulator, @NonNull SubfolderNaming naming) {
    if (original.getGameFile() == null || !targetEmulator.isPerTableFileStructureSupported()) {
      return null;
    }
    TargetFile target = resolveTargetFile(original, targetEmulator, naming, true);
    if (!target.existingFolder() || target.subfolder() == null || !target.file().isFile()) {
      return null;
    }
    return gameService.getGameByFilename(targetEmulator.getId(), FileUtils.joinGameFileName(target.subfolder().getName(), target.file().getName()));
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

  /**
   * @return a folder on the drive the frontend media is copied to, null if it is not copied
   */
  @Nullable
  private File getMediaTarget(GameEmulator emulator) {
    if (!hasMediaFolder(emulator)) {
      return null;
    }
    return StringUtils.isNotBlank(emulator.getMediaDirectory()) ? new File(emulator.getMediaDirectory()) : emulator.getGamesFolder();
  }

  private boolean isUsingMediasFolder(@Nullable Game game) {
    return MediaAccessStrategy.isUsingMediasFolder(frontendService.getFrontendConnector().getMediaAccessStrategy(), game);
  }

  private static void addOnce(List<String> names, String name) {
    if (!names.contains(name)) {
      names.add(name);
    }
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
    writeRomAlias(original, targetEmulator, targetFolder, tableAlias, rom, alias);
  }

  private void writeRomAlias(Game original, GameEmulator targetEmulator, File targetFolder, boolean tableAlias, String rom, String alias) {
    try {
      if (tableAlias) {
        VPinMameRomAliasService.writeTableAlias(targetFolder, rom, alias);
      }
      else {
        if (StringUtils.isNotEmpty(targetEmulator.getMameDirectory()) && romAliasService.getRomForAlias(targetEmulator, alias) == null) {
          romAliasService.writeAlias(targetEmulator, rom, alias);
        }
        //VPX 10.9 without pinmame/roms next to the table: libpinmame reads alias.txt of the plugin's PinMAME folder only
        romAliasService.writePluginAlias(targetEmulator, rom, alias);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the ROM alias {},{} of \"{}\": {}", alias, rom, original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Tables that let the player choose the ROM version ({@code Select Case RomSet}, ...) need all the ROMs the script
   * names, not only the active one, see {@link VPXFileScanner#findRomCandidates(String)}. For each one that exists at
   * the source, the ROM (with its split-set parent), NVRAM and PinMAME .cfg are copied, an aliased name also gets its
   * alias line, as for the active ROM.
   *
   * @return the names of the copied ROMs, also the alias names
   */
  private List<String> copyAlternateRoms(Game original, @Nullable String script, Game importedGame, GameEmulator targetEmulator,
                                         File targetFolder, boolean tableAlias) {
    List<String> copied = new ArrayList<>();
    try {
      Set<String> known = new java.util.HashSet<>();
      for (String name : new String[]{original.getRom(), original.getRomAlias(), original.getScannedRom()}) {
        if (!StringUtils.isEmpty(name)) {
          known.add(name.trim().toLowerCase());
        }
      }
      File targetRomFolder = folderLookupService.getRomFolder(importedGame);
      for (String name : VPXFileScanner.findRomCandidates(script)) {
        if (!known.add(name.toLowerCase())) {
          continue;
        }
        String rom = name;
        File sourceRom = folderLookupService.findPinMameFile(original, "roms", name + ".zip");
        if (sourceRom == null) {
          String aliasedRom = romAliasService.getRomForAlias(original.getEmulator(), original.getGameFolder(), name);
          if (StringUtils.isEmpty(aliasedRom)) {
            continue;
          }
          rom = aliasedRom.trim();
          sourceRom = folderLookupService.findPinMameFile(original, "roms", rom + ".zip");
          if (sourceRom == null) {
            continue;
          }
          writeRomAlias(original, targetEmulator, targetFolder, tableAlias, rom, name);
        }

        copyAssetFile(sourceRom, new File(targetRomFolder, sourceRom.getName()), "alternate ROM", false);
        for (File parentRom : vPinMameService.getParentRomFiles(sourceRom)) {
          copyAssetFile(parentRom, new File(targetRomFolder, parentRom.getName()), "parent ROM", false);
        }
        //PinMAME saves under the name the script runs, an alias name too
        for (String stateName : new LinkedHashSet<>(List.of(name, rom))) {
          File nvRam = folderLookupService.findPinMameFile(original, "nvram", stateName + ".nv");
          if (nvRam != null) {
            copyAssetFile(nvRam, new File(folderLookupService.getNvRamFolder(importedGame), nvRam.getName()), "NVRAM", false);
          }
          File cfg = folderLookupService.findPinMameFile(original, "cfg", stateName + ".cfg");
          File targetCfgFolder = folderLookupService.getCfgFolder(importedGame);
          if (cfg != null && targetCfgFolder != null) {
            copyAssetFile(cfg, new File(targetCfgFolder, cfg.getName()), "PinMAME .cfg file", false);
          }
        }
        copied.add(name);
        if (!rom.equalsIgnoreCase(name)) {
          copied.add(rom);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the alternate ROMs of \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
    return copied;
  }

  @Nullable
  private static String readScript(Game game) {
    try {
      return game.getGameFile() != null && game.getGameFile().isFile() ? VPXUtil.readEffectiveScript(game) : null;
    }
    catch (Exception e) {
      LOG.error("Failed to read the script of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      return null;
    }
  }

  /**
   * Copies the table ini of the profile of the source ({@code <table><profile>.ini}, {@code [Global] ProfileName} of its
   * VPinballX.ini), named after the target table. An existing one is kept.
   *
   * @return true if it was copied
   */
  static boolean copyProfileIni(File sourceFile, @Nullable String profile, File targetFolder, String targetFileName) {
    if (StringUtils.isEmpty(profile)) {
      return false;
    }
    File source = new File(sourceFile.getParentFile(), FilenameUtils.getBaseName(sourceFile.getName()) + profile + ".ini");
    File target = new File(targetFolder, FilenameUtils.getBaseName(targetFileName) + profile + ".ini");
    try {
      if (source.isFile() && !target.exists() && !source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
        org.apache.commons.io.FileUtils.copyFile(source, target);
        LOG.info("Copied profile ini \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
        return true;
      }
    }
    catch (IOException e) {
      LOG.error("Failed to copy \"{}\": {}", source.getAbsolutePath(), e.getMessage(), e);
    }
    return false;
  }

  /**
   * A table in a folder shared with other tables may use the ini and the script override of the folder
   * ({@code <folder>.ini}, {@code <folder><profile>.ini}, {@code <folder>.vbs}) or a script override in the user or
   * scripts folder (VPX 10.8.1+, see {@link Game#findEffectiveIniFile(File, String)}, {@link Game#findEffectiveVBSFile(File)}).
   * The target gets a copy of the ones it uses, named after the target table, as long as there is no file named after
   * the table: the source files stay, they are shared. Existing target files are kept.
   *
   * @return the number of copied files
   */
  static int copyFolderCompanionFiles(File sourceFile, @Nullable String profile, File targetFolder, String targetFileName) {
    String sourceName = FilenameUtils.getBaseName(sourceFile.getName());
    String targetName = FilenameUtils.getBaseName(targetFileName);
    File sourceFolder = sourceFile.getAbsoluteFile().getParentFile();
    int count = 0;

    if (!new File(sourceFolder, sourceName + ".ini").exists()) {
      File ini = Game.findEffectiveIniFile(sourceFile, null);
      if (ini.isFile() && Game.isFolderIni(ini, sourceFile, null)) {
        count += copyIfMissing(ini, new File(targetFolder, targetName + ".ini"));
      }
    }
    if (!StringUtils.isEmpty(profile) && !new File(sourceFolder, sourceName + profile + ".ini").exists()) {
      File profileIni = Game.findEffectiveIniFile(sourceFile, profile);
      if (profileIni.isFile() && Game.isFolderIni(profileIni, sourceFile, profile)
          && profileIni.getName().toLowerCase().endsWith((profile + ".ini").toLowerCase())) {
        count += copyIfMissing(profileIni, new File(targetFolder, targetName + profile + ".ini"));
      }
    }
    File tableVbs = new File(sourceFolder, sourceName + ".vbs");
    if (!tableVbs.exists()) {
      File vbs = Game.findEffectiveVBSFile(sourceFile);
      if (vbs.isFile() && !vbs.getAbsoluteFile().equals(tableVbs.getAbsoluteFile())) {
        count += copyIfMissing(vbs, new File(targetFolder, targetName + ".vbs"));
      }
    }
    return count;
  }

  private static int copyIfMissing(File source, File target) {
    try {
      if (!target.exists() && !source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
        org.apache.commons.io.FileUtils.copyFile(source, target);
        LOG.info("Copied \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
        return 1;
      }
    }
    catch (IOException e) {
      LOG.error("Failed to copy \"{}\": {}", source.getAbsolutePath(), e.getMessage(), e);
    }
    return 0;
  }

  /**
   * Copies the rule sheets, images and notes named after the table ({@code <table>.pdf}, ...) that lie next to it in a
   * folder shared with other tables, named after the target table. Existing files are kept, the source files too.
   *
   * @return the number of copied files
   */
  static int copyTableNamedFiles(File sourceFile, File targetFolder, String targetFileName) {
    String baseName = FilenameUtils.getBaseName(sourceFile.getName());
    File[] files = sourceFile.getParentFile().listFiles(file -> file.isFile()
        && FilenameUtils.getBaseName(file.getName()).equalsIgnoreCase(baseName)
        && TABLE_NAMED_FILE_SUFFIXES.contains(FilenameUtils.getExtension(file.getName()).toLowerCase()));
    int count = 0;
    for (File file : files != null ? files : new File[0]) {
      File target = new File(targetFolder, FilenameUtils.getBaseName(targetFileName) + "." + FilenameUtils.getExtension(file.getName()));
      try {
        if (!target.exists() && !file.getAbsoluteFile().equals(target.getAbsoluteFile())) {
          org.apache.commons.io.FileUtils.copyFile(file, target);
          LOG.info("Copied \"{}\" to \"{}\"", file.getAbsolutePath(), target.getAbsolutePath());
          count++;
        }
      }
      catch (IOException e) {
        LOG.error("Failed to copy \"{}\": {}", file.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return count;
  }

  /**
   * The backups created by the WOVP telemetry patch mark the tables whose telemetry has to be removed once the challenge
   * is over, so they must stay with the patched table. A backup of an overwritten table is deleted.
   */
  static void copyTelemetryBackups(File sourceFile, File target) {
    String sourceName = FilenameUtils.getBaseName(sourceFile.getName()) + ".vbs";
    String targetName = FilenameUtils.getBaseName(target.getName()) + ".vbs";
    copyTelemetryBackup(WovpPatchService.getBackupFile(sourceFile), WovpPatchService.getBackupFile(target));
    copyTelemetryBackup(WovpPatchService.getScriptBackupFile(new File(sourceFile.getParentFile(), sourceName)),
        WovpPatchService.getScriptBackupFile(new File(target.getParentFile(), targetName)));
  }

  private static void copyTelemetryBackup(File source, File target) {
    try {
      if (source.isFile()) {
        org.apache.commons.io.FileUtils.copyFile(source, target);
        LOG.info("Copied \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
      }
      else if (target.isFile() && !target.delete()) {
        LOG.warn("Failed to delete outdated backup \"{}\"", target.getAbsolutePath());
      }
    }
    catch (IOException e) {
      LOG.error("Failed to copy \"{}\": {}", source.getAbsolutePath(), e.getMessage(), e);
    }
  }

  private static void deleteTelemetryBackups(File sourceFile) {
    File script = new File(sourceFile.getParentFile(), FilenameUtils.getBaseName(sourceFile.getName()) + ".vbs");
    for (File backup : List.of(WovpPatchService.getBackupFile(sourceFile), WovpPatchService.getScriptBackupFile(script))) {
      if (backup.isFile() && !backup.delete()) {
        LOG.warn("Failed to delete \"{}\"", backup.getAbsolutePath());
      }
    }
  }

  /**
   * Copies the folders named after the table that lie next to it in a folder shared with other tables, e.g.
   * {@code <table>.UltraDMD} or {@code <table>_assets}: {@code <table>}, {@code <table>.*} and {@code <table>_*}. Folders of
   * the installation (music, user, ...) and folders holding a table are left out. They keep their name, the script
   * refers to them by it. Existing files are kept.
   *
   * @return the number of copied files
   */
  static int copyTableNamedFolders(File sourceFile, File targetFolder) {
    String baseName = FilenameUtils.getBaseName(sourceFile.getName());
    File[] folders = sourceFile.getParentFile().listFiles(File::isDirectory);
    int count = 0;
    for (File folder : folders != null ? folders : new File[0]) {
      String name = folder.getName();
      boolean named = name.equalsIgnoreCase(baseName) || Strings.CI.startsWith(name, baseName + ".") || Strings.CI.startsWith(name, baseName + "_");
      if (!named || RESERVED_FOLDER_NAMES.contains(name.toLowerCase()) || containsTable(folder)) {
        continue;
      }
      File target = new File(targetFolder, name);
      if (folder.getAbsoluteFile().equals(target.getAbsoluteFile())) {
        continue;
      }
      try {
        int copied = copyFolder(folder, target, false);
        LOG.info("Copied {} file(s) of folder \"{}\" to \"{}\"", copied, folder.getAbsolutePath(), target.getAbsolutePath());
        count += copied;
      }
      catch (IOException e) {
        LOG.error("Failed to copy folder \"{}\": {}", folder.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return count;
  }

  private static boolean containsTable(File folder) {
    File[] tables = folder.listFiles((dir, name) -> FilenameUtils.isExtension(name.toLowerCase(), "vpx"));
    return tables != null && tables.length > 0;
  }

  /**
   * Copies the files of the user folder the script names (e.g. {@code "MyTable_settings.txt"}), tables keep their own
   * settings and scores there. The shared VPReg file is handled by {@link #copyVPRegEntries(Game, File)}, log files
   * and the VPReg editor are left out. Existing files are kept.
   */
  void copyUserFiles(Game original, Game importedGame, @Nullable String script) {
    try {
      File sourceFolder = folderLookupService.getUserFolder(original);
      File targetFolder = folderLookupService.getUserFolder(importedGame);
      //VPX 10.9 still reads the user folder of the installation while the table has none
      File legacySourceFolder = folderLookupService.getLegacyUserFolder(original);
      if (!sourceFolder.isDirectory() && legacySourceFolder != null) {
        sourceFolder = legacySourceFolder;
      }
      if (!sourceFolder.isDirectory() || sourceFolder.getAbsoluteFile().equals(targetFolder.getAbsoluteFile())) {
        return;
      }
      for (String literal : VPXFileScanner.findStringLiterals(script)) {
        String name = FilenameUtils.getName(literal.replace('\\', '/')).trim();
        if (name.isEmpty() || !name.contains(".") || USER_FILES_SKIPPED.contains(name.toLowerCase())) {
          continue;
        }
        File file = new File(sourceFolder, name);
        if (file.isFile()) {
          copyAssetFile(file, new File(targetFolder, file.getName()), "user file", false);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the user files of \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies the PinMAME samples (sample zips named after the ROM or its parent) of the table. Gottlieb System 80/80A
   * tables use the speech samples of s3250u3.zip. With the per table layout the PinMAME plugin of VPX 10.9 only looks
   * into the pinmame folder next to the table, see {@link FolderLookupService#getSamplesFolder(Game)}. Existing samples
   * are kept.
   */
  void copySamples(Game original, Game importedGame, List<String> alternateRoms) {
    try {
      File targetFolder = folderLookupService.getSamplesFolder(importedGame);
      if (targetFolder == null) {
        return;
      }
      Set<String> names = new LinkedHashSet<>();
      List<String> roms = new ArrayList<>(alternateRoms);
      roms.add(0, original.getScannedRom());
      roms.add(0, original.getRomAlias());
      roms.add(0, original.getRom());
      Map<String, String> cloneParents = vPinMameService.getCloneParents();
      for (String rom : roms) {
        if (!StringUtils.isEmpty(rom)) {
          String key = rom.trim().toLowerCase();
          names.add(key);
          if (cloneParents.containsKey(key)) {
            names.add(cloneParents.get(key));
          }
        }
      }
      if (original.getScripts() != null && Arrays.stream(original.getScripts()).map(String::toLowerCase).anyMatch(SYS80_SCRIPTS::contains)) {
        names.add(SYS80_SAMPLES);
      }
      for (String name : names) {
        File sample = folderLookupService.findPinMameFile(original, "samples", name + ".zip");
        if (sample != null) {
          copyAssetFile(sample, new File(targetFolder, sample.getName()), "PinMAME samples", false);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the PinMAME samples of \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  /**
   * Copies the scripts the table loads with {@code ExecuteGlobal GetTextFile(..)} that VPX would not find at the target,
   * e.g. own helper scripts the 10.8 installation had in its scripts folder: a new VPX 10.9 installation only has the
   * scripts of its release. They are placed into the scripts folder of the table for the VPX 10.8.1 layout (VPX
   * searches it), next to the table otherwise. The scripts folder of the target installation is never changed.
   */
  void copyIncludedScripts(Game original, Game importedGame, GameEmulator targetEmulator) {
    Set<String> scripts = new LinkedHashSet<>();
    for (String[] list : new String[][]{original.getScripts(), importedGame.getScripts()}) {
      if (list != null) {
        Arrays.stream(list).filter(StringUtils::isNotBlank).map(String::trim).forEach(scripts::add);
      }
    }
    File tableFolder = importedGame.getGameFile().getParentFile();
    boolean ownFolder = targetEmulator.isPerTableFileStructureSupported()
        && FolderLookupService.isOwnTableFolder(tableFolder, targetEmulator.getGamesFolder());
    File targetFolder = ownFolder ? new File(tableFolder, "scripts") : tableFolder;
    for (String script : scripts) {
      try {
        if (folderLookupService.findScriptFile(importedGame, script) != null) {
          continue;
        }
        File source = folderLookupService.findScriptFile(original, script);
        if (source == null) {
          LOG.info("Script \"{}\" of \"{}\" not found, it has not been copied", script, original.getGameDisplayName());
          continue;
        }
        // the name comes from the table script: never outside of the target folder ("..\scripts\core.vbs", "C:\x.vbs")
        java.nio.file.Path root = targetFolder.toPath().toAbsolutePath().normalize();
        java.nio.file.Path target = root.resolve(script.replace('\\', '/')).normalize();
        if (!target.startsWith(root) || target.equals(root)) {
          LOG.warn("Script \"{}\" of \"{}\" is outside of the table folder, it has not been copied", script, original.getGameDisplayName());
          continue;
        }
        copyAssetFile(source, target.toFile(), "script", false);
      }
      catch (Exception e) {
        LOG.error("Failed to copy script \"{}\" of \"{}\": {}", script, original.getGameDisplayName(), e.getMessage(), e);
      }
    }
  }

  /**
   * The PinMAME plugin of VPX 10.9 does not read the per ROM settings of VPinMAME in the registry. The only one it has a
   * table setting for is the cheat option (skip the startup test), {@code [Plugin.PinMAME] Cheat} of the table ini.
   */
  boolean migratePinMameSettings(Game original, GameEmulator targetEmulator, File targetIni) {
    if (!EmulatorVersion.isVpx109CommandLine(targetEmulator.getEmulatorVersion())
        || (original.getEmulator() != null && EmulatorVersion.isVpx109CommandLine(original.getEmulator().getEmulatorVersion()))
        || StringUtils.isEmpty(original.getRom())) {
      return false;
    }
    try {
      if (vPinMameService.isCheat(original.getRomAlias(), original.getRom(), original.getScannedRom())) {
        return writePinMameCheat(targetIni, original.getGameDisplayName());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to migrate the VPinMAME settings of \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
    return false;
  }

  /**
   * {@link Game#updateTableIni(File, String, Game.IniUpdate)}, errors are logged.
   */
  static boolean updateTableIni(@NonNull File gameFile, @Nullable String profile, Game.@NonNull IniUpdate update) {
    try {
      return Game.updateTableIni(gameFile, profile, update);
    }
    catch (Exception e) {
      LOG.error("Failed to update the table ini of {}: {}", gameFile.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * A table ini of VPX 10.8.x may set the display of a window by its index, VPX 10.9 then shows it on the primary display,
   * see {@link de.mephisto.vpin.server.vpx.VpxTableIniWindows}.
   */
  static void removeLegacyWindowSettings(@NonNull File gameFile, @Nullable String profile, @NonNull List<File> vrInis) {
    // the profile ini and the plain table ini, a folder ini is copied to the table ini first (it is shared)
    updateTableIni(gameFile, profile, GameMoveCopyService::removeLegacyDisplayKeys);
    if (profile != null && !profile.isEmpty()) {
      updateTableIni(gameFile, null, GameMoveCopyService::removeLegacyDisplayKeys);
    }
    vrInis.forEach(GameMoveCopyService::removeLegacyDisplayKeys);
  }

  static boolean removeLegacyDisplayKeys(@NonNull File ini) {
    try {
      return !de.mephisto.vpin.server.vpx.VpxTableIniWindows.removeLegacyDisplayKeys(ini).isEmpty();
    }
    catch (Exception e) {
      LOG.error("Failed to check the window settings of {}: {}", ini.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * @return true if the ini sets {@code [Plugin.PinMAME] Cheat}, whatever its value is
   */
  static boolean hasPinMameCheat(@NonNull File ini) throws IOException {
    if (!ini.isFile()) {
      return false;
    }
    boolean inSection = false;
    // ISO-8859-1 reads any file, only ASCII keys are compared
    for (String line : java.nio.file.Files.readAllLines(ini.toPath(), java.nio.charset.StandardCharsets.ISO_8859_1)) {
      String value = line.trim();
      if (value.startsWith("[")) {
        inSection = value.equalsIgnoreCase("[" + PLUGIN_SECTION_PREFIX + PLUGIN_PINMAME + "]");
      }
      else if (inSection && value.contains("=")) {
        String[] entry = value.split("=", 2);
        if (entry[0].trim().equalsIgnoreCase(PINMAME_CHEAT) && !entry[1].isBlank()) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Writes {@code [Plugin.PinMAME] Cheat = 1} into the given table ini, the cheat option of the VPinMAME registry for
   * the PinMAME plugin of VPX 10.9, see {@link #migratePinMameSettings(Game, GameEmulator, File)}.
   *
   * @return true if the ini was written
   */
  static boolean writePinMameCheat(@NonNull File targetIni, @Nullable String tableName) {
    try {
      FileUpdateWriter writer = new FileUpdateWriter();
      if (targetIni.isFile()) {
        writer.read(targetIni.toPath());
      }
      if (writer.updateLine(PINMAME_CHEAT, "1", PLUGIN_SECTION_PREFIX + PLUGIN_PINMAME)) {
        writer.write(targetIni.toPath());
        LOG.info("Migrated the VPinMAME cheat option of \"{}\" to {}", tableName, targetIni.getAbsolutePath());
        return true;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to write the cheat option of \"{}\" to {}: {}", tableName, targetIni.getAbsolutePath(), e.getMessage(), e);
    }
    return false;
  }

  /**
   * Copies all files and folders of a source table folder in the VPX 10.8.1 layout that are not at the target yet,
   * existing files are never overwritten. Other table files, the VPX cache and (if skipped) the PinMAME folder are
   * left out. Files named after the source folder (VPX also finds companion files by the folder name) are renamed
   * after the target folder.
   */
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
   * Carries over the options to activate another backglass version after each game (all versions have been copied), to
   * handle the table as LCD table and the launch options of Future Pinball tables.
   */
  void copyBackglassRandomized(@NonNull Game original, int targetGameId) {
    try {
      Game target = gameService.getGame(targetGameId);
      if (target != null && (target.isBackglassRandomized() != original.isBackglassRandomized() || target.isLcdTable() != original.isLcdTable()
          || !Objects.equals(target.getFpPinEvent(), original.getFpPinEvent()) || !Objects.equals(target.getFpDmdExt(), original.getFpDmdExt()))) {
        target.setBackglassRandomized(original.isBackglassRandomized());
        target.setLcdTable(original.isLcdTable());
        target.setFpPinEvent(original.getFpPinEvent());
        target.setFpDmdExt(original.getFpDmdExt());
        gameService.save(target);
      }
    }
    catch (Exception e) {
      //not worth to abort the move or copy
      LOG.error("Failed to copy the backglass option of \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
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

  /**
   * Files named after the source folder are named after the target folder, or after the table file if the target folder
   * holds other tables too: these use the files named after the folder.
   */
  static void copyRemainingTableFiles(File sourceFile, File targetFile, boolean skipPinMAME, List<File> alreadyCopied, boolean overwrite) {
    File sourceFolder = sourceFile.getParentFile();
    File targetFolder = targetFile.getParentFile();
    boolean sharedTarget = MediasFolderService.hasOtherTables(targetFile);
    String targetFolderName = MediasFolderService.getMediaName(targetFile);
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
          if (name.equalsIgnoreCase(MEDIAS_FOLDER) && !sourceFolder.getName().equals(targetFolderName)) {
            count += copyMediasFolder(entry, new File(targetFolder, name), sourceFolder.getName(), targetFolderName);
            continue;
          }
          count += copyFolder(entry, new File(targetFolder, name), overwrite);
          continue;
        }
        if (FilenameUtils.isExtension(name.toLowerCase(), "vpx") || alreadyCopied.stream().anyMatch(f -> f.getAbsoluteFile().equals(entry.getAbsoluteFile()))) {
          continue;
        }
        String targetName = name;
        boolean folderFile = FilenameUtils.getBaseName(name).equalsIgnoreCase(sourceFolder.getName())
            && !sourceFolder.getName().equals(targetFolderName);
        if (folderFile) {
          String suffix = FilenameUtils.getExtension(name);
          targetName = targetFolderName + (suffix.isEmpty() ? "" : "." + suffix);
        }
        File target = new File(targetFolder, targetName);
        //the file named after the table wins over the one of the folder and has been copied already
        if ((overwrite && !(sharedTarget && folderFile)) || !target.exists()) {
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
        java.nio.file.Files.copy(WheelAugmenter.getOriginal(file).toPath(), targetFile.toPath());
        count++;
      }
    }
    return count;
  }

  /**
   * Copies the folder, existing files are only overwritten if {@code overwrite} is set.
   */
  private static int copyFolder(File source, File target, boolean overwrite) throws IOException {
    int count = 0;
    try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files.walk(source.toPath())) {
      for (java.nio.file.Path path : (Iterable<java.nio.file.Path>) paths::iterator) {
        java.nio.file.Path relative = source.toPath().relativize(path);
        if (isWheelThumbsPath(relative)) {
          continue;
        }
        File targetFile = target.toPath().resolve(relative).toFile();
        if (java.nio.file.Files.isDirectory(path)) {
          targetFile.mkdirs();
        }
        else if (overwrite || !targetFile.exists()) {
          targetFile.getParentFile().mkdirs();
          java.nio.file.Files.copy(WheelAugmenter.getOriginal(path.toFile()).toPath(), targetFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          new WheelAugmenter(targetFile).discardBackup();
          count++;
        }
      }
    }
    return count;
  }

  /**
   * The thumbnails of the wheel icons and the backups of the ones with a competition badge, both belong to the source.
   */
  private static boolean isWheelThumbsPath(java.nio.file.Path relative) {
    for (java.nio.file.Path element : relative) {
      String name = element.toString();
      if (name.equalsIgnoreCase("vsthumbs") || name.equalsIgnoreCase("pthumbs")) {
        return true;
      }
    }
    return false;
  }

  /**
   * Copies the frontend media into the medias folder of the table, as proposed by the VPX file layout for frontends
   * ("zero install" tables, also used by the built-in frontend of VPX 10.9), see
   * {@link #exportMedias(FrontendMedia, File, String)}. In Standalone mode the medias folder is the media folder of
   * the frontend, so the media has already been cloned into it.
   *
   * @return true if all frontend media of the table has been copied
   */
  boolean exportMediasFolder(Game original, File target) {
    if (frontendService.getFrontendConnector().getMediaAccessStrategy() instanceof StandaloneMediaAccessStrategy) {
      return false;
    }
    try {
      FrontendMedia media = frontendService.getGameMedia(original);
      return media != null && exportMedias(media, new File(target.getParentFile(), MEDIAS_FOLDER), MediasFolderService.getMediaName(target));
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
      List<File> files = media.getMediaItems(screen).stream()
          .map(FrontendMediaItem::getFile)
          .filter(file -> file != null && file.isFile())
          .sorted(MediasFolderService.COPY_ORDER)
          .map(WheelAugmenter::getOriginal)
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
