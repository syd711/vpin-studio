package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.vpmu.RomFileCopy;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.games.LegacyAsset;
import de.mephisto.vpin.restclient.games.LegacyAssetType;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.WheelAugmenter;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxPluginFolders;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds the files of a VPX 10.8 installation that are missing for a table of a VPX 10.9 emulator, and copies them to it:
 * the VPinMAME files, the PUP pack, the music and the frontend media. Only what VPX 10.9 (or the frontend) does not find
 * is reported, e.g. nothing for folders that are set for a plugin in the VPinballX.ini. The source files are kept and
 * existing files of the table are never overwritten.
 * <p>
 * The ROM, NVRAM, .cfg and samples are only checked for tables with a pinmame folder. Without it, the PinMAME plugin
 * uses the shared VPinMAME folder, which is an option of the move/copy dialog. With "copySharedRomFiles" of the server
 * settings disabled, this also applies to tables with a pinmame folder without a roms folder.
 */
@Service
public class LegacyAssetsService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * Suffix of files and folders while they are copied, an aborted copy must not look like an installed asset.
   */
  static final String TEMP_SUFFIX = ".studio-copy";

  /**
   * The whole table list is validated at once, so the games of the other emulators are only read once for it.
   */
  private static final long LEGACY_GAMES_TTL_MILLIS = 30 * 1000;

  /**
   * The colorizations VPX 10.9 has plugins for. There is none for .pac files, they are converted.
   */
  private static final Set<String> COLORIZATION_SUFFIXES = Set.of(UploaderAnalysis.SERUM_SUFFIX.toLowerCase(Locale.ROOT),
      UploaderAnalysis.CROMC_SUFFIX.toLowerCase(Locale.ROOT), UploaderAnalysis.VNI_SUFFIX.toLowerCase(Locale.ROOT),
      UploaderAnalysis.PAL_SUFFIX.toLowerCase(Locale.ROOT));

  @Lazy
  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private MusicService musicService;

  @Lazy
  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private PreferencesService preferencesService;

  private record LegacyGames(long created, List<Game> games) {
  }

  private final Object legacyGamesLock = new Object();

  private volatile LegacyGames legacyGames;

  /**
   * An asset to copy: the files (or complete folders) with their target.
   */
  record Candidate(LegacyAssetType type, @Nullable VPinScreen screen, Map<File, File> copies) {
    String id() {
      return screen != null ? type.name() + ":" + screen.name() : type.name();
    }
  }

  /**
   * @return the types of the missing assets, used by the validation of all tables: no file sizes are read
   */
  @NonNull
  public List<LegacyAssetType> getMissingAssetTypes(@NonNull Game game) {
    return findCandidates(game).stream().map(Candidate::type).distinct().toList();
  }

  @NonNull
  public List<LegacyAsset> getMissingAssets(@NonNull Game game) {
    return findCandidates(game).stream().map(LegacyAssetsService::toAsset).toList();
  }

  /**
   * Copies a missing asset next to the table, frontend media into the media folders of the frontend.
   *
   * @param assetId the id of one of the {@link #getMissingAssets(Game)}
   */
  public synchronized void copyAsset(@NonNull Game game, @NonNull String assetId) throws IOException {
    Candidate candidate = findCandidates(game).stream().filter(c -> c.id().equals(assetId)).findFirst().orElse(null);
    if (candidate == null) {
      // copied in the meantime, e.g. by another client
      LOG.info("The asset \"{}\" of \"{}\" is not missing anymore, nothing has been copied", assetId, game.getGameDisplayName());
      return;
    }

    try {
      for (Map.Entry<File, File> copy : candidate.copies().entrySet()) {
        if (candidate.type() == LegacyAssetType.ALT_COLOR && isPacFile(copy.getKey())) {
          altColorService.installPacFile(game, copy.getKey(), true);
        }
        else {
          copy(copy.getKey(), copy.getValue());
        }
      }
      if (candidate.type() == LegacyAssetType.ALT_COLOR) {
        altColorService.convertInstalledSerumFile(game);
      }
      if (candidate.type() == LegacyAssetType.ROM) {
        // the plugin does not read the VPMAlias.txt of VPinMAME
        VPinMameRomAliasService.writeTableAlias(game.getGameFolder(), game.getRom(), game.getRomAlias());
      }
    }
    finally {
      // also after an error, a part of the files may have been copied
      notifyChange(game, candidate);
    }
  }

  private void notifyChange(@NonNull Game game, @NonNull Candidate candidate) {
    AssetType assetType = switch (candidate.type()) {
      case ROM, SAMPLES -> AssetType.ROM;
      case NVRAM -> AssetType.NV;
      case CFG -> AssetType.CFG;
      case ALT_SOUND -> AssetType.ALT_SOUND;
      case ALT_COLOR -> AssetType.ALT_COLOR;
      case PUP_PACK -> AssetType.PUP_PACK;
      case MUSIC -> AssetType.MUSIC;
      case MEDIA -> AssetType.FRONTEND_MEDIA;
    };
    if (candidate.type() == LegacyAssetType.NVRAM) {
      highscoreService.scanScore(game, EventOrigin.USER_INITIATED);
    }
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, null);
  }

  //------------------------------------------- lookup ----------------------------------------------------------------

  @NonNull
  List<Candidate> findCandidates(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (!game.isVpxGame() || !isVpx109(emulator) || game.getGameFile() == null || !game.getGameFile().isFile()
        || !FolderLookupService.isOwnTableFolder(game.getGameFolder(), emulator.getGamesFolder())) {
      return List.of();
    }

    List<GameEmulator> legacyEmulators = emulatorService.getGameEmulators().stream()
        .filter(e -> e.isVpxEmulator() && !isVpx109(e)).toList();
    List<Candidate> result = new ArrayList<>();
    if (folderLookupService.isPinMamePluginUsed(game)) {
      List<Game> originals = getOriginals(game, legacyEmulators);
      Set<GameEmulator> emulators = new LinkedHashSet<>(legacyEmulators);
      // the VPinMAME folder is still there if the 10.8 emulator has been removed
      emulators.add(emulator);
      if (folderLookupService.isPerTableFileStructure(game) && !isSharedPinMameFolderWanted(game)) {
        addPinMameFiles(game, originals, emulators, result);
      }
      addAltSound(game, emulators, result);
      addAltColor(game, emulators, result);
    }
    addPupPack(game, result);
    addMusic(game, legacyEmulators, result);
    addMedia(game, getOriginals(game, legacyEmulators), result);
    return result;
  }

  private boolean isSharedPinMameFolderWanted(@NonNull Game game) {
    return !new File(game.getGameFolder(), FolderLookupService.PINMAME_FOLDER + "/roms").isDirectory()
        && !preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class).isCopySharedRomFiles();
  }

  private void addPinMameFiles(@NonNull Game game, @NonNull List<Game> originals, @NonNull Set<GameEmulator> emulators, @NonNull List<Candidate> result) {
    String rom = !StringUtils.isEmpty(game.getRom()) ? game.getRom() : game.getScannedRom();
    if (!isSafeName(rom)) {
      return;
    }

    File romFolder = folderLookupService.getRomFolder(game);
    if (!new File(romFolder, rom + ".zip").isFile()) {
      File source = findPinMameFile(originals, emulators, "roms", rom + ".zip");
      if (source != null) {
        Map<File, File> copies = new LinkedHashMap<>();
        copies.put(source, new File(romFolder, source.getName()));
        // a split clone ROM does not start without its parent
        for (File parent : vPinMameService.getParentRomFiles(source)) {
          copies.put(parent, new File(romFolder, parent.getName()));
        }
        File godotOverride = RomFileCopy.findGodotOverride(source);
        if (godotOverride != null) {
          copies.put(godotOverride, new File(romFolder, godotOverride.getName()));
        }
        addFiles(LegacyAssetType.ROM, null, copies, result);
      }
    }

    // PinMAME saves under the name the script runs, which may be the alias
    Set<String> names = getRomNames(rom, game.getScannedRom(), game.getRomAlias());
    addPinMameState(LegacyAssetType.NVRAM, "nvram", ".nv", folderLookupService.getNvRamFolder(game), names, originals, emulators, result);
    addPinMameState(LegacyAssetType.CFG, "cfg", ".cfg", folderLookupService.getCfgFolder(game), names, originals, emulators, result);
    addSamples(game, names, originals, emulators, result);
  }

  private void addPinMameState(@NonNull LegacyAssetType type, @NonNull String subfolder, @NonNull String suffix, @Nullable File targetFolder,
                               @NonNull Set<String> names, @NonNull List<Game> originals, @NonNull Set<GameEmulator> emulators, @NonNull List<Candidate> result) {
    if (targetFolder == null || names.stream().anyMatch(name -> new File(targetFolder, name + suffix).isFile())) {
      return;
    }
    for (String name : names) {
      File source = findPinMameFile(originals, emulators, subfolder, name + suffix);
      if (source != null) {
        Map<File, File> copies = new LinkedHashMap<>();
        copies.put(source, new File(targetFolder, source.getName()));
        if (type == LegacyAssetType.CFG) {
          File defaultCfg = new File(source.getParentFile(), GameMoveCopyService.DEFAULT_CFG);
          if (defaultCfg.isFile()) {
            copies.put(defaultCfg, new File(targetFolder, defaultCfg.getName()));
          }
        }
        addFiles(type, null, copies, result);
        return;
      }
    }
  }

  private void addSamples(@NonNull Game game, @NonNull Set<String> romNames, @NonNull List<Game> originals, @NonNull Set<GameEmulator> emulators,
                          @NonNull List<Candidate> result) {
    File targetFolder = folderLookupService.getSamplesFolder(game);
    if (targetFolder == null) {
      return;
    }
    Set<String> names = new LinkedHashSet<>(romNames);
    Map<String, String> cloneParents = vPinMameService.getCloneParents();
    for (String name : romNames) {
      String parent = cloneParents.get(name.toLowerCase(Locale.ROOT));
      if (parent != null) {
        names.add(parent);
      }
    }
    if (game.getScripts() != null && Arrays.stream(game.getScripts()).filter(s -> s != null)
        .anyMatch(s -> GameMoveCopyService.SYS80_SCRIPTS.contains(s.toLowerCase(Locale.ROOT)))) {
      names.add(GameMoveCopyService.SYS80_SAMPLES);
    }

    Map<File, File> copies = new LinkedHashMap<>();
    for (String name : names) {
      File source = findPinMameFile(originals, emulators, "samples", name + ".zip");
      if (source != null) {
        copies.put(source, new File(targetFolder, source.getName()));
      }
    }
    addFiles(LegacyAssetType.SAMPLES, null, copies, result);
  }

  /**
   * The pinmame folder next to the 10.8 table (VPX 10.8.1 test builds) first, then the VPinMAME folders.
   */
  @Nullable
  private File findPinMameFile(@NonNull List<Game> originals, @NonNull Set<GameEmulator> emulators, @NonNull String subfolder, @NonNull String fileName) {
    for (Game original : originals) {
      File file = new File(original.getGameFolder(), FolderLookupService.PINMAME_FOLDER + "/" + subfolder + "/" + fileName);
      if (folderLookupService.isPerTableFileStructure(original) && file.isFile()) {
        return file;
      }
    }
    for (GameEmulator emulator : emulators) {
      File folder = folderLookupService.getSharedPinMameFolder(emulator, subfolder);
      File file = folder != null ? new File(folder, fileName) : null;
      if (file != null && file.isFile()) {
        return file;
      }
    }
    return null;
  }

  private void addAltSound(@NonNull Game game, @NonNull Set<GameEmulator> emulators, @NonNull List<Candidate> result) {
    Set<String> names = getRomNames(game.getRomAlias(), game.getRom());
    if (names.isEmpty()) {
      return;
    }
    // VPX finds the ones next to the table and in the folder set for the plugin
    List<File> roots = new ArrayList<>(List.of(new File(game.getGameFolder(), "altsound"),
        new File(game.getGameFolder(), FolderLookupService.PINMAME_FOLDER + "/altsound")));
    File pluginFolder = getPluginFolders(game).altSoundFolder();
    if (pluginFolder != null) {
      roots.add(pluginFolder);
    }
    if (roots.stream().anyMatch(root -> names.stream().anyMatch(name -> containsFiles(new File(root, name))))) {
      return;
    }
    File source = findMameSubfolder(emulators, "altsound", names);
    File target = source != null ? altSoundService.getAltSoundInstallFolder(game) : null;
    if (target != null) {
      addFolder(LegacyAssetType.ALT_SOUND, source, target, result);
    }
  }

  private void addAltColor(@NonNull Game game, @NonNull Set<GameEmulator> emulators, @NonNull List<Candidate> result) {
    Set<String> names = getRomNames(game.getRomAlias(), game.getRom());
    if (names.isEmpty()) {
      return;
    }
    VpxPluginFolders pluginFolders = getPluginFolders(game);
    List<File> roots = new ArrayList<>();
    for (String folder : List.of("serum", "serum/pinmame", "vni", "vni/pinmame", FolderLookupService.PINMAME_FOLDER + "/altcolor")) {
      roots.add(new File(game.getGameFolder(), folder));
    }
    for (File pluginFolder : new File[]{pluginFolders.serumPath(), pluginFolders.vniPath()}) {
      if (pluginFolder != null) {
        roots.add(pluginFolder);
        roots.add(new File(pluginFolder, "pinmame"));
      }
    }
    if (roots.stream().anyMatch(root -> names.stream().anyMatch(name -> getColorizationFiles(new File(root, name)).length > 0))) {
      return;
    }
    File source = findMameSubfolder(emulators, "altcolor", names);
    if (source == null) {
      return;
    }
    Map<File, File> copies = new LinkedHashMap<>();
    for (File file : getColorizationFiles(source)) {
      File folder = altColorService.getInstallFolder(game, FilenameUtils.getExtension(file.getName()));
      // the install folder is the shared one if the Serum or VNI plugin is disabled
      if (folder != null && FileUtils.isStrictlyBelow(game.getGameFolder(), folder)) {
        copies.put(file, new File(folder, file.getName()));
      }
    }
    File[] pacFiles = getPacFiles(source);
    if (copies.isEmpty() && pacFiles.length > 0 && folderLookupService.isVniPluginUsed(game)
        // the one next to the table is converted by the validation of the unsupported assets
        && roots.stream().noneMatch(root -> names.stream().anyMatch(name -> getPacFiles(new File(root, name)).length > 0))) {
      File folder = altColorService.getInstallFolder(game, UploaderAnalysis.PAC_SUFFIX);
      if (folder != null && FileUtils.isStrictlyBelow(game.getGameFolder(), folder)) {
        copies.put(AltColorService.getLatest(pacFiles), new File(folder, "pin2dmd." + UploaderAnalysis.PAL_SUFFIX));
      }
    }
    addFiles(LegacyAssetType.ALT_COLOR, null, copies, result);
  }

  private static boolean isPacFile(@NonNull File file) {
    return UploaderAnalysis.PAC_SUFFIX.equalsIgnoreCase(FilenameUtils.getExtension(file.getName()));
  }

  private static File[] getPacFiles(@NonNull File folder) {
    File[] files = folder.listFiles(file -> file.isFile() && isPacFile(file));
    return files != null ? files : new File[0];
  }

  private static File[] getColorizationFiles(@NonNull File folder) {
    File[] files = folder.listFiles(file -> file.isFile()
        && COLORIZATION_SUFFIXES.contains(FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT)));
    return files != null ? files : new File[0];
  }

  @Nullable
  private File findMameSubfolder(@NonNull Set<GameEmulator> emulators, @NonNull String subfolder, @NonNull Set<String> names) {
    for (GameEmulator emulator : emulators) {
      File mameFolder = folderLookupService.getSharedMameFolder(emulator);
      if (mameFolder != null) {
        for (String name : names) {
          File folder = new File(mameFolder, subfolder + "/" + name);
          if (containsFiles(folder)) {
            return folder;
          }
        }
      }
    }
    return null;
  }

  /**
   * The PinUP Player packs, unless PUPFolder of the VPinballX.ini is set to them.
   */
  private void addPupPack(@NonNull Game game, @NonNull List<Candidate> result) {
    if (pupPacksService.isScanActive() || !pupPacksService.isPupPackUnused(game)) {
      return;
    }
    PupPack pupPack = pupPacksService.getPupPackCached(game);
    File source = pupPack != null ? pupPack.getPupPackFolder() : null;
    if (source != null && source.isDirectory()) {
      addFolder(LegacyAssetType.PUP_PACK, source, new File(game.getGameFolder(), "pupvideos/" + source.getName()), result);
    }
  }

  private void addMusic(@NonNull Game game, @NonNull List<GameEmulator> legacyEmulators, @NonNull List<Candidate> result) {
    if (StringUtils.isBlank(game.getAssets())) {
      return;
    }
    List<File> musicFolders = folderLookupService.getMusicFolders(game);
    File targetFolder = new File(game.getGameFolder(), "music");
    Map<File, File> copies = new LinkedHashMap<>();
    for (GameEmulator emulator : legacyEmulators) {
      File sourceFolder = folderLookupService.getMusicFolder(emulator);
      // the emulators may use the same installation folder
      if (sourceFolder == null || !sourceFolder.isDirectory() || musicFolders.stream().anyMatch(f -> isSame(f, sourceFolder))) {
        continue;
      }
      for (File file : musicService.getMp3Files(game, sourceFolder)) {
        String path = sourceFolder.toPath().relativize(file.toPath()).toString();
        if (musicFolders.stream().noneMatch(folder -> new File(folder, path).isFile())) {
          copies.put(file, new File(targetFolder, path));
        }
      }
      if (!copies.isEmpty()) {
        break;
      }
    }
    addFiles(LegacyAssetType.MUSIC, null, copies, result);
  }

  /**
   * The screens without any media the 10.8 table has media for.
   */
  private void addMedia(@NonNull Game game, @NonNull List<Game> originals, @NonNull List<Candidate> result) {
    if (originals.isEmpty()) {
      return;
    }
    boolean standalone = frontendService.getFrontendConnector().getMediaAccessStrategy() instanceof StandaloneMediaAccessStrategy;
    if (!standalone && StringUtils.isBlank(game.getEmulator().getMediaDirectory())) {
      addMediasFolder(game, originals, result);
      return;
    }

    for (VPinScreen screen : frontendService.getFrontend().getSupportedScreens()) {
      if (!frontendService.getMediaFiles(game, screen).isEmpty()) {
        continue;
      }
      for (Game original : originals) {
        List<File> files = frontendService.getMediaFiles(original, screen).stream().filter(File::isFile).toList();
        if (files.isEmpty()) {
          continue;
        }
        Map<File, File> copies = new LinkedHashMap<>();
        Set<File> usedTargets = new HashSet<>();
        for (File file : files) {
          File folder = frontendService.getMediaFolder(game, screen, FilenameUtils.getExtension(file.getName()), false);
          if (folder == null) {
            continue;
          }
          File target = standalone
              ? GameMediaService.resolveStandaloneCloneMediaFile(folder, file, original, game)
              : GameMediaService.resolveCloneMediaFile(folder, file, original.getGameName(), game.getGameName(), usedTargets);
          usedTargets.add(target.getAbsoluteFile());
          copies.put(file, target);
        }
        addFiles(LegacyAssetType.MEDIA, screen, copies, result);
        break;
      }
    }
  }

  /**
   * The emulator has no media folder in the frontend, so its media is in the medias folder next to the table like after a
   * move, see {@link GameMoveCopyService#exportMedias}.
   */
  private void addMediasFolder(@NonNull Game game, @NonNull List<Game> originals, @NonNull List<Candidate> result) {
    File mediasFolder = new File(game.getGameFolder(), VpxMediaFiles.FOLDER);
    Set<String> existingTypes = new HashSet<>();
    String[] names = mediasFolder.list();
    for (String name : names != null ? names : new String[0]) {
      VpxMediaFiles.MediaFile mediaFile = VpxMediaFiles.parse(name);
      if (mediaFile != null) {
        existingTypes.add(mediaFile.type().toLowerCase(Locale.ROOT));
      }
    }

    String mediaName = MediasFolderService.getMediaName(game);
    for (Game original : originals) {
      FrontendMedia media = frontendService.getGameMedia(original);
      for (Map.Entry<VPinScreen, String> type : GameMoveCopyService.getMediaTypes(media).entrySet()) {
        if (existingTypes.contains(type.getValue().toLowerCase(Locale.ROOT))) {
          continue;
        }
        Map<File, File> copies = new LinkedHashMap<>();
        List<File> files = media.getMediaItems(type.getKey()).stream().map(item -> item.getFile())
            .filter(file -> file != null && file.isFile()).sorted(MediasFolderService.COPY_ORDER).toList();
        for (File file : files) {
          String index = copies.isEmpty() ? "" : String.format("%02d", copies.size());
          copies.put(file, new File(mediasFolder, "(" + type.getValue() + ") " + mediaName + index + "."
              + FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT)));
        }
        if (addFiles(LegacyAssetType.MEDIA, type.getKey(), copies, result)) {
          existingTypes.add(type.getValue().toLowerCase(Locale.ROOT));
        }
      }
    }
  }

  /**
   * The table in the 10.8 emulators: the ones with the same filename, otherwise the ones with the same VPS table version.
   * The games are the ones of the frontend, without the values of the game details.
   */
  @NonNull
  private List<Game> getOriginals(@NonNull Game game, @NonNull List<GameEmulator> legacyEmulators) {
    if (legacyEmulators.isEmpty()) {
      return List.of();
    }
    List<Game> games = getLegacyGames().stream().filter(g -> legacyEmulators.contains(g.getEmulator())).toList();
    String fileName = FilenameUtils.getName(game.getGameFileName());
    List<Game> originals = games.stream().filter(g -> FilenameUtils.getName(g.getGameFileName()).equalsIgnoreCase(fileName)).toList();
    if (originals.isEmpty() && !StringUtils.isEmpty(game.getExtTableId()) && !StringUtils.isEmpty(game.getExtTableVersionId())) {
      originals = games.stream().filter(g -> game.getExtTableId().equals(g.getExtTableId())
          && game.getExtTableVersionId().equals(g.getExtTableVersionId())).toList();
    }
    return originals;
  }

  @NonNull
  private List<Game> getLegacyGames() {
    LegacyGames current = legacyGames;
    if (current == null || System.currentTimeMillis() - current.created() > LEGACY_GAMES_TTL_MILLIS) {
      synchronized (legacyGamesLock) {
        current = legacyGames;
        if (current == null || System.currentTimeMillis() - current.created() > LEGACY_GAMES_TTL_MILLIS) {
          List<Game> games = frontendService.getGames().stream()
              .filter(g -> g.getEmulator() != null && g.getEmulator().isVpxEmulator() && !isVpx109(g.getEmulator())
                  && g.getGameFile() != null && !StringUtils.isEmpty(g.getGameFileName()) && !StringUtils.isEmpty(g.getGameName()))
              .toList();
          current = new LegacyGames(System.currentTimeMillis(), games);
          legacyGames = current;
        }
      }
    }
    return current.games();
  }

  //------------------------------------------- helpers ---------------------------------------------------------------

  @NonNull
  private VpxPluginFolders getPluginFolders(@NonNull Game game) {
    VpxPluginFolders folders = vpxSettingsService.getPluginFolders(game.getEmulator());
    return folders != null ? folders : VpxPluginFolders.NONE;
  }

  private static boolean isVpx109(@Nullable GameEmulator emulator) {
    return emulator != null && emulator.isVpxEmulator() && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion());
  }

  /**
   * The names are used in paths, they come from the table script.
   */
  @NonNull
  private static Set<String> getRomNames(@Nullable String... names) {
    Set<String> result = new LinkedHashSet<>();
    for (String name : names) {
      if (isSafeName(name) && result.stream().noneMatch(name.trim()::equalsIgnoreCase)) {
        result.add(name.trim());
      }
    }
    return result;
  }

  private static boolean isSafeName(@Nullable String name) {
    return !StringUtils.isBlank(name) && FileUtils.isSafeRelativePath(name);
  }

  private static boolean containsFiles(@NonNull File folder) {
    String[] names = folder.list();
    return names != null && names.length > 0;
  }

  private static boolean isSame(@NonNull File a, @NonNull File b) {
    return a.getAbsoluteFile().toPath().normalize().equals(b.getAbsoluteFile().toPath().normalize());
  }

  /**
   * Adds the files that do not exist at the target yet.
   */
  private static boolean addFiles(@NonNull LegacyAssetType type, @Nullable VPinScreen screen, @NonNull Map<File, File> copies, @NonNull List<Candidate> result) {
    Map<File, File> missing = new LinkedHashMap<>(copies);
    missing.values().removeIf(File::exists);
    if (missing.isEmpty()) {
      return false;
    }
    result.add(new Candidate(type, screen, missing));
    return true;
  }

  private static void addFolder(@NonNull LegacyAssetType type, @NonNull File source, @NonNull File target, @NonNull List<Candidate> result) {
    if (!containsFiles(target)) {
      result.add(new Candidate(type, null, Map.of(source, target)));
    }
  }

  @NonNull
  private static LegacyAsset toAsset(@NonNull Candidate candidate) {
    LegacyAsset asset = new LegacyAsset();
    asset.setId(candidate.id());
    asset.setType(candidate.type());
    asset.setScreen(candidate.screen());
    int count = 0;
    long size = 0;
    for (File source : candidate.copies().keySet()) {
      if (source.isDirectory()) {
        for (File file : org.apache.commons.io.FileUtils.listFiles(source, null, true)) {
          count++;
          size += file.length();
        }
      }
      else {
        count++;
        size += source.length();
      }
    }
    asset.setFileCount(count);
    asset.setSize(size);

    Map.Entry<File, File> first = candidate.copies().entrySet().iterator().next();
    boolean single = candidate.copies().size() == 1;
    asset.setSource((single ? first.getKey() : first.getKey().getParentFile()).getAbsolutePath());
    asset.setTarget((single ? first.getValue() : first.getValue().getParentFile()).getAbsolutePath());
    return asset;
  }

  /**
   * Copies the file or folder with a temporary name first.
   */
  static void copy(@NonNull File source, @NonNull File target) throws IOException {
    if (target.isFile() || containsFiles(target)) {
      return;
    }
    File temp = new File(target.getParentFile(), target.getName() + TEMP_SUFFIX);
    Files.createDirectories(target.getParentFile().toPath());
    org.apache.commons.io.FileUtils.deleteQuietly(temp);
    try {
      if (source.isDirectory()) {
        org.apache.commons.io.FileUtils.copyDirectory(source, temp);
      }
      else {
        // wheels without the badge of a competition
        org.apache.commons.io.FileUtils.copyFile(WheelAugmenter.getOriginal(source), temp);
      }
      // only replaces an empty folder
      Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      LOG.info("Copied \"{}\" to \"{}\"", source.getAbsolutePath(), target.getAbsolutePath());
    }
    finally {
      org.apache.commons.io.FileUtils.deleteQuietly(temp);
    }
  }
}
