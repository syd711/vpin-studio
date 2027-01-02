package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.connectors.vps.VPS;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.backups.BackupMameData;
import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadTargets;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.preferences.BackupRestoreSettings;
import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.backups.adapters.vpa.VpaService;
import de.mephisto.vpin.server.directb2s.BackglassDisplaysFile;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.directb2s.ScreenResFrame;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.fp.FuturePinballService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vr.VRTableIniSwapper;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.lingala.zip4j.ZipFile;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import de.mephisto.vpin.server.vpx.NixieUploadCheck;
import de.mephisto.vpin.server.vpx.VideoDisplays;
import org.springframework.context.annotation.Lazy;
import de.mephisto.vpin.server.vr.VRService;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class UniversalUploadService {
  private final static Logger LOG = LoggerFactory.getLogger(UniversalUploadService.class);

  @Autowired
  private GameService gameService;

  @Autowired
  private DMDService dmdService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private MameService mameService;

  @Autowired
  private FuturePinballService futurePinballService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private MusicService musicService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private MediasFolderService mediasFolderService;

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private DiscordService discordService;

  @Autowired
  private VPinMameRomAliasService VPinMameRomAliasService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private HighscoreBackupService highscoreBackupService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private DOFLinxService dofLinxService;

  @Autowired
  private VpaService vpaService;

  @Autowired
  private FrontendService frontendService;

  @Lazy
  @Autowired
  private VRService vrService;

  public UploadDescriptor process(@RequestBody UploadDescriptor uploadDescriptor) {
    Thread.currentThread().setName("Universal Upload Thread");
    long start = System.currentTimeMillis();
    LOG.info("*********** Importing {} ************************", uploadDescriptor.getTempFilename());
    try {
      File tempFile = new File(uploadDescriptor.getTempFilename());
      UploaderAnalysis analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, tempFile);
      analysis.analyze();
      analysis.setExclusions(uploadDescriptor.getExcludedFiles(), uploadDescriptor.getExcludedFolders());

      if (!uploadDescriptor.getEnablePlugins().isEmpty()) {
        // first, nothing is installed if that fails (VPX is running)
        vpxSettingsService.enablePlugins(emulatorService.getGameEmulator(uploadDescriptor.getEmulatorId()), uploadDescriptor.getEnablePlugins());
      }

      if (analysis.isVpxOrFpTable()) {
        LOG.info("Importing table bundle, not media bundle.");

        String tableFileName = analysis.getTableFileName(uploadDescriptor.getOriginalUploadFileName());
        File temporaryGameFile = writeTableFilenameBasedEntry(uploadDescriptor, tableFileName);
        importGame(temporaryGameFile, uploadDescriptor, analysis);
      }
      else {
        LOG.info("Skipped importing table, no game file found.");
      }

      processGameAssets(uploadDescriptor, analysis);

      if (analysis.isVpxTable() && !uploadDescriptor.isBackupRestoreMode()) {
        Game game = gameService.getGame(uploadDescriptor.getGameId());
        if (game != null) {
          gameMediaService.installMediasFolder(uploadDescriptor, analysis, game);
          installTableFolderFiles(uploadDescriptor, analysis, game);
          mediasFolderService.requestUpdate(game.getId());
        }
      }

      // a table installed in the VPX 10.8.1 layout without its ROM gets the one of the shared VPinMAME folder, a restored
      // one only on VPX 10.9 (the ROM, ALT sound, ... the backup did not contain), where the plugins don't read that folder
      if (analysis.isVpxTable() && uploadDescriptor.getGameId() > 0) {
        Game game = gameService.getGame(uploadDescriptor.getGameId());
        if (game != null && (!uploadDescriptor.isBackupRestoreMode() || isVpx109(game.getEmulator()))) {
          // without auto-match, the VPS id of the information file must not be linked either. Clones get the link of the
          // original table and backups their own one by this id.
          boolean linkVps = uploadDescriptor.isAutoFill() || uploadDescriptor.isBackupRestoreMode()
              || UploadType.uploadAndClone.equals(uploadDescriptor.getUploadType());
          gameMediaService.completePerTableInstallation(game, linkVps, uploadDescriptor.getCopySharedRomFiles());
        }
        if (game != null && isImportEnabled(uploadDescriptor, AssetType.DIRECTB2S)) {
          placeScoreViewDmd(analysis, game);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Processing \"{}\" failed: {}", uploadDescriptor.getTempFilename(), e.getMessage(), e);
      uploadDescriptor.setError(ServerMessages.msg("upload.error.processing_failed", e.getMessage()));
    }
    finally {
      uploadDescriptor.finalizeUpload();
      LOG.info("Import finished, took {} ms.", (System.currentTimeMillis() - start));
    }
    LOG.info("****************************** /Import Finished *************************************");
    return uploadDescriptor;
  }

  /**
   * Like {@link #placeScoreViewDmd(Game)}, if a backglass has been uploaded with the table.
   */
  private void placeScoreViewDmd(@NonNull UploaderAnalysis analysis, @NonNull Game game) {
    if (!analysis.getFileNamesForAssetType(AssetType.DIRECTB2S).isEmpty()) {
      placeScoreViewDmd(game);
    }
  }

  /**
   * A backglass uploaded without its table: the DMD is placed if it is the active backglass of the table. For table uploads
   * it is done at the end, see {@link #process(UploadDescriptor)}.
   */
  private void placeUploadedBackglassDmd(@Nullable UploaderAnalysis analysis, @NonNull Game game, @Nullable File installedFile) {
    if (analysis != null && analysis.isVpxTable()) {
      return;
    }
    if (installedFile != null && installedFile.getAbsoluteFile().equals(game.getDirectB2SFile().getAbsoluteFile())) {
      placeScoreViewDmd(game);
    }
  }

  /**
   * The B2S plugin of VPX 10.9 only shows a DMD that is placed on the backglass, like for moved tables it is done for the
   * backglass of the upload.
   */
  private void placeScoreViewDmd(@NonNull Game game) {
    try {
      if (isVpx109(game.getEmulator())
          && backglassService.isPluginDmd(game) && game.getDirectB2SFile().isFile()) {
        backglassService.placeScoreViewDmd(game.getEmulatorId(), BackglassNamingHelper.getRelativeBackglassFileName(game), game);
        gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.DIRECTB2S, null);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to place the DMD on the backglass of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
    }
  }

  public File writeTableFilenameBasedEntry(UploadDescriptor descriptor, String archiveFile) throws IOException {
    File tempFile = new File(descriptor.getTempFilename());
    String archiveSuffix = FilenameUtils.getExtension(tempFile.getName());
    if (PackageUtil.isSupportedArchive(archiveSuffix)) {
      File file = new File(archiveFile);
      String baseName = FilenameUtils.getBaseName(file.getName());
      String suffix = "." + FilenameUtils.getExtension(file.getName());
      File unpackedTempFile = File.createTempFile(baseName, suffix);
      PackageUtil.unpackTargetFile(tempFile, unpackedTempFile, archiveFile);
      descriptor.getTempFiles().add(unpackedTempFile);
      return unpackedTempFile;
    }
    return tempFile;
  }

  /**
   * Installs an uploaded table file, or the one of an uploaded archive. The descriptor has an error if there is none.
   */
  public void importFileBasedAssets(UploadDescriptor uploadDescriptor, AssetType assetType) throws Exception {
    File tempFile = new File(uploadDescriptor.getTempFilename());
    UploaderAnalysis analysis = null;
    boolean found;
    if (PackageUtil.isSupportedArchive(FilenameUtils.getExtension(tempFile.getName()))) {
      analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, tempFile);
      analysis.analyze();
      found = !analysis.getFileNamesForAssetType(assetType).isEmpty();
    }
    else {
      found = uploadDescriptor.isFileAsset(assetType);
    }
    if (!found) {
      LOG.warn("Skipped upload of \"{}\", it contains no {} file.", uploadDescriptor.getOriginalUploadFileName(), assetType.name());
      uploadDescriptor.setError(ServerMessages.msg("upload.error.no_matching_file", uploadDescriptor.getOriginalUploadFileName(), "." + assetType.getExtension()));
      return;
    }
    if (AssetType.NIX.equals(assetType)) {
      String error = getNixieError(uploadDescriptor, analysis);
      if (error != null) {
        LOG.warn("Skipped upload of \"{}\": {}", uploadDescriptor.getOriginalUploadFileName(), error);
        uploadDescriptor.setError(error);
        return;
      }
    }
    importFileBasedAssets(uploadDescriptor, analysis, assetType);
    if (AssetType.NIX.equals(assetType)) {
      Game game = gameService.getGame(uploadDescriptor.getGameId());
      uploadDescriptor.setWarning(game != null ? NixieUploadCheck.getWarning(game) : null);
    }
  }

  /**
   * An invalid layout is not installed, it would replace a working one and the Nixie plugin ignores it.
   */
  @Nullable
  private String getNixieError(@NonNull UploadDescriptor uploadDescriptor, @Nullable UploaderAnalysis analysis) throws IOException {
    if (analysis == null) {
      return NixieUploadCheck.getError(new File(uploadDescriptor.getTempFilename()), uploadDescriptor.getOriginalUploadFileName());
    }
    for (String entry : analysis.getFileNamesForAssetType(AssetType.NIX)) {
      File file = writeTableFilenameBasedEntry(uploadDescriptor, entry);
      uploadDescriptor.getTempFiles().add(file);
      String error = NixieUploadCheck.getError(file, FilenameUtils.getName(entry));
      if (error != null) {
        return error;
      }
    }
    return null;
  }

  public void importFileBasedAssets(UploadDescriptor uploadDescriptor, UploaderAnalysis analysis, AssetType assetType) throws Exception {
    // For backup imports, check if the AssetType was enabled
    if (!isImportEnabled(uploadDescriptor, assetType)) {
      LOG.info("Skipped import of asset type \"{}\", disabled for backup imports.", assetType.name());
      return;
    }

    LOG.info("---> Executing table asset archive import for type \"{}\" <---", assetType.name());
    File temporaryUploadDescriptorBundleFile = new File(uploadDescriptor.getTempFilename());
    Game game = gameService.getGame(uploadDescriptor.getGameId());
    if (game == null) {
      throw new Exception("No game found for id " + uploadDescriptor.getGameId());
    }
    try {
      if (PackageUtil.isSupportedArchive(FilenameUtils.getExtension(temporaryUploadDescriptorBundleFile.getName()))) {
        if (analysis == null) {
          analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, temporaryUploadDescriptorBundleFile);
          analysis.analyze();
        }

        List<String> fileNameForAssetTypes = analysis.getFileNamesForAssetType(assetType);
        if (AssetType.DIRECTB2S.equals(assetType) && fileNameForAssetTypes.size() > 1
            && !game.getEmulator().isZenEmulator() && !UploadType.uploadAndAppend.equals(uploadDescriptor.getUploadType())) {
          importBackglassVersions(uploadDescriptor, analysis, game, fileNameForAssetTypes);
          placeUploadedBackglassDmd(analysis, game, game.getDirectB2SFile());
          return;
        }
        for (String fileNameForAssetType : fileNameForAssetTypes) {
          if (isExistingSettingKept(uploadDescriptor, game, assetType, fileNameForAssetType)) {
            LOG.info("Skipped \"{}\" of the upload, the existing file of the table is kept", fileNameForAssetType);
            continue;
          }
          File temporaryAssetArchiveFile = writeTableFilenameBasedEntry(uploadDescriptor, fileNameForAssetType);
          uploadDescriptor.getTempFiles().add(temporaryAssetArchiveFile);
          File installedFile = copyGameFileAsset(temporaryAssetArchiveFile, game, assetType, uploadDescriptor.getUploadType(), fileNameForAssetType, uploadDescriptor.isBackupRestoreMode());
          if (AssetType.DIRECTB2S.equals(assetType) && installedFile != null) {
            installBackglassDisplaysFile(uploadDescriptor, analysis, fileNameForAssetType, installedFile);
            placeUploadedBackglassDmd(analysis, game, installedFile);
          }
          if (AssetType.RES.equals(assetType)) {
            installResFrame(uploadDescriptor, analysis, game, fileNameForAssetType);
          }
        }
      }
      else if (uploadDescriptor.isFileAsset(assetType)) {
        File installedFile = copyGameFileAsset(temporaryUploadDescriptorBundleFile, game, assetType, uploadDescriptor.getUploadType(), uploadDescriptor.getOriginalUploadFileName(), uploadDescriptor.isBackupRestoreMode());
        if (AssetType.RES.equals(assetType)) {
          installResFrame(uploadDescriptor, null, game, uploadDescriptor.getOriginalUploadFileName());
        }
        if (AssetType.DIRECTB2S.equals(assetType)) {
          placeUploadedBackglassDmd(null, game, installedFile);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to import {} file:{}", assetType.name(), e.getMessage(), e);
      throw e;
    }
    finally {
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, null);
    }

    // VPX runs the .vbs file instead of the script of the table, so the ROM, music etc. are taken from it. A restored
    // backup brings its own table details.
    if (AssetType.VBS.equals(assetType) && !uploadDescriptor.isBackupRestoreMode() && game.isVpxGame()
        && (analysis == null || !analysis.getFileNamesForAssetType(assetType).isEmpty())) {
      gameService.scanGame(game.getId(), true);
    }
  }

  /**
   * @return true if the table has the .ini, VR .ini or .nix file already and keeps it, see {@link UploadDescriptor#isKeepTableSettings()}.
   * A file named after the folder counts too, an uploaded one named after the table would hide it.
   */
  private boolean isExistingSettingKept(@NonNull UploadDescriptor uploadDescriptor, @NonNull Game game, @NonNull AssetType assetType, @NonNull String fileName) {
    if (!uploadDescriptor.isKeepTableSettings() || uploadDescriptor.isBackupRestoreMode()
        || !UploadType.uploadAndReplace.equals(uploadDescriptor.getUploadType())) {
      return false;
    }
    if (AssetType.NIX.equals(assetType)) {
      return VideoDisplays.findLayoutFile(game) != null;
    }
    if (!AssetType.INI.equals(assetType)) {
      return false;
    }
    // the VR ini has another name while it is swapped in
    vrService.restoreTableIni(game);
    String vrSuffix = VRTableIniSwapper.findSuffix(fileName);
    return vrSuffix != null ? VRTableIniSwapper.getVRIniFile(game.getIniFile(), vrSuffix).isFile() : game.getEffectiveIniFile().isFile();
  }

  /**
   * The frame of an uploaded .res file is referenced by an absolute path of the installation it comes from. If it does
   * not exist here, it is taken from the archive (the _Frames folder of a backup) or from the frames folder of the
   * table, and the path in the .res file is updated.
   */
  private void installResFrame(UploadDescriptor uploadDescriptor, @Nullable UploaderAnalysis analysis, Game game, @Nullable String resEntryName) {
    File resFile = game.getResFile();
    String framePath = ScreenResFrame.readFramePath(resFile);
    if (framePath == null || new File(framePath).isFile()) {
      return;
    }
    File b2sFile = game.getDirectB2SFile();
    String sourceBaseName = StringUtils.isNotEmpty(resEntryName) ? FilenameUtils.getBaseName(resEntryName) : null;
    if (analysis != null) {
      String frameName = FilenameUtils.getName(framePath);
      Optional<String> frameEntry = analysis.getFileNamesWithPath().stream()
          .filter(entry -> FilenameUtils.getName(entry).equalsIgnoreCase(frameName))
          .findFirst();
      if (frameEntry.isPresent()) {
        try {
          File frameFile = writeTableFilenameBasedEntry(uploadDescriptor, frameEntry.get());
          ScreenResFrame.installFrame(resFile, frameFile, frameName, sourceBaseName, b2sFile);
          return;
        }
        catch (IOException e) {
          LOG.error("Failed to install frame \"{}\" of {}: {}", frameEntry.get(), resFile.getAbsolutePath(), e.getMessage(), e);
        }
      }
    }
    File sourceB2sFile = sourceBaseName != null ? new File(b2sFile.getParentFile(), sourceBaseName + BackglassFileType.DIRECTB2S.getSuffix()) : null;
    ScreenResFrame.relocateFrame(resFile, sourceB2sFile, b2sFile, false);
  }

  /**
   * A successful installation must not hide the error of an asset of the same archive installed before.
   */
  private static void setErrorIfFailed(@NonNull UploadDescriptor uploadDescriptor, @NonNull JobDescriptor result) {
    if (!StringUtils.isEmpty(result.getError())) {
      uploadDescriptor.setError(result.getError());
    }
  }

  private boolean isImportEnabled(UploadDescriptor uploadDescriptor, @NonNull AssetType assetType) {
    if (uploadDescriptor.isBackupRestoreMode()) {
      BackupSettings restoreSettings = preferencesService.getJsonPreference(PreferenceNames.BACKUP_RESTORE_SETTINGS, BackupRestoreSettings.class);
      return restoreSettings.isAssetEnabled(assetType);
    }
    return true;
  }

  public void importArchiveBasedAssets(@NonNull UploadDescriptor uploadDescriptor, @Nullable UploaderAnalysis analysis, @NonNull AssetType assetType) throws Exception {
    importArchiveBasedAssets(uploadDescriptor, analysis, assetType, false);
  }

  public void importArchiveBasedAssets(@NonNull UploadDescriptor uploadDescriptor, @Nullable UploaderAnalysis analysis, @NonNull AssetType assetType, boolean validateAssetType) throws Exception {
    LOG.info("---> Executing asset archive import for type \"{}\" <---", assetType.name());
    // For backup imports, check if the AssetType was enabled
    if (!isImportEnabled(uploadDescriptor, assetType)) {
      LOG.info("Skipped import of asset type \"{}\", disabled for backup imports.", assetType.name());
      return;
    }

    if (AssetType.PUP_PACK.equals(assetType) && analysis != null && uploadDescriptor.isExcluded(analysis.getPUPPackFolder())) {
      LOG.info("Skipped import of asset type \"{}\", excluded path: {}", assetType.name(), analysis.getPUPPackFolder());
      // the upload of a PUP pack must not end as success without one, unlike other archives where it is optional
      if (!validateAssetType && analysis.getPUPPackFolder() == null) {
        uploadDescriptor.setError(ServerMessages.msg("puppack.error.no_pup_pack"));
      }
      return;
    }

    File tempFile = new File(uploadDescriptor.getTempFilename());
    if (analysis == null) {
      analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, tempFile);
      analysis.analyze();
    }

    Game game = gameService.getGame(uploadDescriptor.getGameId());
    GameEmulator gameEmulator = emulatorService.getGameEmulator(uploadDescriptor.getEmulatorId());
    String updatedAssetName = uploadDescriptor.getRom();

    switch (assetType) {
      case ALT_SOUND: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.ALT_SOUND) == null) {
          // in contrast to the shared ROM folder, the ALT sound is stored next to the table, so a table is required
          if (game == null) {
            LOG.error("Failed to install ALT sound bundle, no table found for id {}.", uploadDescriptor.getGameId());
            uploadDescriptor.setError(ServerMessages.msg("upload.error.altsound_needs_table"));
            break;
          }

          String rom = game.getRom();
          if (StringUtils.isEmpty(rom)) {
            rom = game.getScannedRom();
          }
          if (StringUtils.isEmpty(rom)) {
            rom = FilenameUtils.getBaseName(uploadDescriptor.getOriginalUploadFileName());
          }
          if (!StringUtils.isEmpty(rom)) {
            String altSoundFolder = analysis.getAltSoundFolder();
            JobDescriptor jobExecutionResult = altSoundService.installAltSound(game, rom, tempFile, altSoundFolder);
            setErrorIfFailed(uploadDescriptor, jobExecutionResult);
            gameLifecycleService.notifyGameAssetsChanged(assetType, rom);
          }
          else {
            LOG.error("Failed to install ALT sound bundle, no ROM name could be detected.");
          }
        }
        break;
      }
      case ALT_COLOR: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.ALT_COLOR) == null) {
          // the ALT color folders are resolved per table, see FolderLookupService, so a table is required
          if (game == null) {
            LOG.error("Failed to install ALT color bundle, no table found for id {}.", uploadDescriptor.getGameId());
            uploadDescriptor.setError(ServerMessages.msg("upload.error.altcolor_needs_table"));
            break;
          }

          String suffix = FilenameUtils.getExtension(tempFile.getName());
          if (PackageUtil.isSupportedArchive(suffix)) {
            String error = altColorService.installAltColorFromArchive(analysis, game, tempFile);
            if (error != null) {
              uploadDescriptor.setError(error);
            }
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
            break;
          }
          JobDescriptor jobExecutionResult = altColorService.installAltColorFromFile(game, tempFile);
          setErrorIfFailed(uploadDescriptor, jobExecutionResult);
          gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
        }
        break;
      }
      case DMD_PACK: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.DMD_PACK) == null) {
          if (game != null) {
            String error = dmdService.installDMDPackage(tempFile, analysis, game);
            if (error != null) {
              uploadDescriptor.setError(error);
            }
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
          }
        }
        break;
      }
      case FP_MODEL_PACK: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.FP_MODEL_PACK) == null) {
          if (game != null) {
            futurePinballService.installModelPackage(tempFile, analysis, game);
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
          }
        }
        break;
      }
      case PUP_PACK: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.PUP_PACK) == null) {
          pupPacksService.installPupPack(uploadDescriptor, analysis, uploadDescriptor.isAsync(), game, game != null ? getTablePupVideosFolder(game) : null);
          gameLifecycleService.notifyGameAssetsChanged(assetType, updatedAssetName);
        }
        break;
      }
      case FRONTEND_MEDIA: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.FRONTEND_MEDIA) == null) {
          gameMediaService.installMediaPack(uploadDescriptor, analysis);
          if (game != null) {
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
          }
        }
        break;
      }
      case MUSIC: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.MUSIC) == null) {
          String error = musicService.installMusic(tempFile, game, gameEmulator, analysis);
          if (error != null) {
            uploadDescriptor.setError(error);
          }
          if (game != null) {
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
          }
        }
        break;
      }
      case ROM: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.ROM) == null) {
          if (gameEmulator == null && game != null) {
            gameEmulator = game.getEmulator();
          }
          if (gameEmulator == null) {
            LOG.error("Failed to install ROM, no emulator found for id {}.", uploadDescriptor.getEmulatorId());
            uploadDescriptor.setError(ServerMessages.msg("upload.error.rom_no_emulator"));
            break;
          }
          if (gameEmulator.isMameEmulator()) {
            File file = mameService.installRom(uploadDescriptor, game, gameEmulator, tempFile, analysis);
            int gameId = frontendService.importGame(file, gameEmulator.getId());
            uploadDescriptor.setGameId(gameId);
          }
          else {
            vPinMameService.installRom(uploadDescriptor, game, gameEmulator, tempFile, analysis);
          }
          gameLifecycleService.notifyGameAssetsChanged(assetType, updatedAssetName);
        }
        break;
      }
      case FPL: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.FPL) == null) {
          futurePinballService.installLibrary(uploadDescriptor, gameEmulator, tempFile, analysis);
          gameLifecycleService.notifyGameAssetsChanged(assetType, updatedAssetName);
        }
        break;
      }
      case NV: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.NV) == null) {
          vPinMameService.installNvRam(uploadDescriptor, game, gameEmulator, tempFile, analysis);
          scanInstalledHighscores(uploadDescriptor, game, gameEmulator, analysis);
          gameLifecycleService.notifyGameAssetsChanged(assetType, updatedAssetName);
        }
        break;
      }
      case CFG: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.CFG) == null) {
          vPinMameService.installCfg(uploadDescriptor, game, gameEmulator, tempFile, analysis);
          gameLifecycleService.notifyGameAssetsChanged(assetType, updatedAssetName);
        }
        break;
      }
      case BAM_CFG: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.BAM_CFG) == null) {
          futurePinballService.installBAMCfg(uploadDescriptor, game, gameEmulator, tempFile, analysis);
          if (game != null) {
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
          }
        }
        break;
      }
      default: {
        throw new UnsupportedOperationException("No matching archive handler found for " + assetType);
      }
    }
  }

  /**
   * Installs several backglasses of an archive, e.g. a backup with "Table.directb2s", "Table.B2SPro" and
   * "Table (1).directb2s": each one keeps its type and version marker instead of replacing the previous one.
   * The archive replaces all existing versions of the table's backglass.
   */
  private void importBackglassVersions(UploadDescriptor uploadDescriptor, UploaderAnalysis analysis, Game game, List<String> fileNames) throws IOException {
    File active = BackglassNamingHelper.getBackglassFile(game);
    File folder = active.getParentFile();
    String baseName = FilenameUtils.getBaseName(active.getName());

    DirectB2S existing = backglassService.getDirectB2SAndVersions(game);
    List<File> replacedFiles = new ArrayList<>();
    if (existing != null) {
      for (String version : existing.getVersions()) {
        File versionFile = new File(folder, FilenameUtils.getName(version));
        if (versionFile.exists() && !versionFile.delete()) {
          LOG.error("Failed to delete replaced backglass {}", versionFile.getAbsolutePath());
        }
        replacedFiles.add(versionFile);
      }
    }

    for (String fileName : fileNames) {
      File temporaryAssetArchiveFile = writeTableFilenameBasedEntry(uploadDescriptor, fileName);
      uploadDescriptor.getTempFiles().add(temporaryAssetArchiveFile);
      File target = new File(folder, BackglassNamingHelper.toVersionFileName(fileName, baseName));
      org.apache.commons.io.FileUtils.copyFile(temporaryAssetArchiveFile, target);
      LOG.info("Installed backglass \"{}\" as \"{}\"", fileName, target.getAbsolutePath());
      installBackglassDisplaysFile(uploadDescriptor, analysis, fileName, target);
    }
    // the DMD positions are kept for backglasses that have been updated only
    replacedFiles.stream().filter(file -> !file.exists()).forEach(BackglassDisplaysFile::deleted);
    backglassService.getDirectB2SAndVersions(game);
  }

  /**
   * Installs the DMD positions of a .B2SPro backglass, if the archive (e.g. a backup) contains them.
   */
  private void installBackglassDisplaysFile(UploadDescriptor uploadDescriptor, UploaderAnalysis analysis, String backglassFileName, File backglassFile) throws IOException {
    if (!BackglassFileType.isB2SPro(backglassFileName) || !BackglassFileType.isB2SPro(backglassFile.getName())) {
      return;
    }
    String displaysFileName = backglassFileName + BackglassDisplaysFile.SUFFIX;
    for (String entry : analysis.getFileNamesForExtension(BackglassDisplaysFile.SUFFIX.substring(1))) {
      if (entry.equalsIgnoreCase(displaysFileName)) {
        File temporaryFile = writeTableFilenameBasedEntry(uploadDescriptor, entry);
        File target = BackglassDisplaysFile.of(backglassFile);
        org.apache.commons.io.FileUtils.copyFile(temporaryFile, target);
        LOG.info("Installed \"{}\" as \"{}\"", entry, target.getAbsolutePath());
        return;
      }
    }
  }

  /**
   * @return the installed file or null if there is no matching target
   */
  @Nullable
  private File copyGameFileAsset(File temporaryUploadDescriptorBundleFile, Game game, AssetType assetType, @Nullable UploadType uploadType, @Nullable String sourceFileName, boolean backupRestore) throws IOException {
    String fileName = FilenameUtils.getBaseName(game.getGameFileName()) + "." + assetType.getExtension();
    File gameAssetFile = new File(game.getGameFile().getParentFile(), fileName);

    if (AssetType.INI.equals(assetType)) {
      //while the VR ini is swapped in, an uploaded desktop ini would end up as the VR ini
      vrService.restoreTableIni(game);
    }

    boolean isBackglass = false;
    if (AssetType.DIRECTB2S.equals(assetType) && game.getEmulator().isZenEmulator()) {
      gameAssetFile = dofLinxService.getBackglassFile(game);
    }
    else if (AssetType.DIRECTB2S.equals(assetType)) {
      isBackglass = true;
      gameAssetFile = BackglassNamingHelper.getBackglassFile(game);
      // keep the type of the uploaded backglass, .directb2s or .B2SPro
      BackglassFileType fileType = BackglassFileType.fromFileName(sourceFileName);
      if (fileType != null) {
        gameAssetFile = new File(gameAssetFile.getParentFile(), FilenameUtils.getBaseName(gameAssetFile.getName()) + fileType.getSuffix());
      }
    }
    else if (AssetType.INI.equals(assetType) && VRTableIniSwapper.findSuffix(sourceFileName) != null) {
      // the VR ini of the table, e.g. from a backup, must not replace the table ini
      gameAssetFile = VRTableIniSwapper.getVRIniFile(game.getIniFile(), VRTableIniSwapper.findSuffix(sourceFileName));
    }
    else if (AssetType.INI.equals(assetType) && !backupRestore && game.getTableIniFile().isFile()) {
      // VPX would keep using an existing profile ini instead of the uploaded one; backups restore profile inis apart
      gameAssetFile = game.getTableIniFile();
    }

    if (gameAssetFile != null && UploadType.uploadAndAppend.equals(uploadType)) {
      gameAssetFile = isBackglass ? BackglassNamingHelper.uniqueBackglassFile(gameAssetFile) : FileUtils.uniqueFile(gameAssetFile);
      LOG.info("Creating unique game asset file {}", gameAssetFile.getAbsolutePath());
    }
    else if (isBackglass) {
      // the uploaded backglass replaces the existing one, whatever its type is
      for (File sibling : BackglassNamingHelper.getSiblingBackglassFiles(gameAssetFile)) {
        if (sibling.delete()) {
          LOG.info("Deleted replaced backglass \"{}\"", sibling.getAbsolutePath());
          BackglassDisplaysFile.deleted(sibling);
        }
        else {
          LOG.error("Failed to delete replaced backglass {}", sibling.getAbsolutePath());
        }
      }
    }

    boolean replaced = false;
    if (gameAssetFile != null) {
      if (gameAssetFile.exists()) {
        if (AssetType.INI.equals(assetType) && !backupRestore) {
          backupTableIni(game, gameAssetFile);
        }
        if (!gameAssetFile.delete()) {
          LOG.error("Failed to delete existing game asset file {}", gameAssetFile.getAbsolutePath());
          throw new UnsupportedOperationException("Failed to delete existing game asset file " + gameAssetFile.getAbsolutePath());
        }
        replaced = true;
      }

      org.apache.commons.io.FileUtils.copyFile(temporaryUploadDescriptorBundleFile, gameAssetFile);
      if (replaced) {
        LOG.info("Replaced \"{}\" with \"{}\"", gameAssetFile.getAbsolutePath(), temporaryUploadDescriptorBundleFile.getAbsolutePath());
      }
      else {
        LOG.info("Copied \"{}\" to \"{}\"", temporaryUploadDescriptorBundleFile.getAbsolutePath(), gameAssetFile.getAbsolutePath());
      }
      if (AssetType.INI.equals(assetType) && !backupRestore && isVpx109(game.getEmulator())) {
        // VPX 10.9 would show the windows an ini of 10.8 configures on the primary display
        GameMoveCopyService.removeLegacyDisplayKeys(gameAssetFile);
      }
    }
    else {
      LOG.warn("No matching game asset name found for game {} and asset type {}", game.getGameDisplayName(), assetType);
    }
    return gameAssetFile;
  }

  /**
   * Keeps the table ini an upload replaces, next to the backups of replaced table files: on VPX 10.9 it also has the
   * backglass and plugin settings of the table.
   */
  private static void backupTableIni(@NonNull Game game, @NonNull File ini) {
    File folder = game.getEmulator() != null ? game.getEmulator().getTableBackupsFolder() : null;
    if (folder == null) {
      return;
    }
    String timestamp = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss").format(java.time.LocalDateTime.now());
    File backup = new File(folder, FilenameUtils.getBaseName(ini.getName()) + "[" + timestamp + "].ini");
    try {
      org.apache.commons.io.FileUtils.copyFile(ini, backup);
      LOG.info("Created backup of the replaced ini \"{}\"", backup.getAbsolutePath());
    }
    catch (IOException e) {
      LOG.error("Failed to create the backup of \"{}\": {}", ini.getAbsolutePath(), e.getMessage(), e);
    }
  }

  public void processGameAssets(UploadDescriptor uploadDescriptor, UploaderAnalysis analysis) throws Exception {
    if (uploadDescriptor.getGameId() > 0) {
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.DIRECTB2S);
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.POV);
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.INI);
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.RES);
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.VBS);
      //Nixie and ScoreView plugin layouts of VPX 10.8.1+, named after the table file
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.NIX);
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.SCV);
      importFileBasedAssets(uploadDescriptor, analysis, AssetType.FP_MODEL_PACK);
    }
    else {
      LOG.info("Skipped table based assets since no gameId was set for the upload.");
    }

    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.DMD_PACK, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.PUP_PACK, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.FRONTEND_MEDIA, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.ALT_SOUND, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.ALT_COLOR, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.MUSIC, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.ROM, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.NV, true);
    importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.FPL, true);

    if (analysis.isVpxTable() || isMameCfgIncluded(uploadDescriptor, analysis)) {
      importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.CFG, true);
    }
    if (analysis.isFpTable()) {
      importArchiveBasedAssets(uploadDescriptor, analysis, AssetType.BAM_CFG, true);
    }

    /*
     * BACKUP MODE Restore
     */
    if (uploadDescriptor.isBackupRestoreMode()) {
      BackupSettings restoreSettings = preferencesService.getJsonPreference(PreferenceNames.BACKUP_RESTORE_SETTINGS, BackupRestoreSettings.class);
      File tempFile = new File(uploadDescriptor.getTempFilename());
      GameEmulator gameEmulator = emulatorService.getGameEmulator(uploadDescriptor.getEmulatorId());
      try (ZipFile zipFile = vpaService.openArchive(tempFile)) {
        Game restoredGame = gameService.getGame(uploadDescriptor.getGameId());
        if (restoredGame != null) {
          if (restoreSettings.isRom()) {
            restoreParentRoms(restoredGame, analysis);
          }
          restoreTableFolderFiles(restoredGame, zipFile, analysis, restoreSettings, uploadDescriptor);
          if (restoreSettings.isIni()) {
            restoreProfileInis(restoredGame, analysis, UploadType.uploadAndReplace.equals(uploadDescriptor.getUploadType()));
          }
        }

        if (restoreSettings.isRegistryData()) {
          BackupMameData mameData = VpaArchiveUtil.readMameData(zipFile);
          if (mameData != null) {
            vPinMameService.saveRegistryData(mameData);
            VPinMameRomAliasService.writeAlias(gameEmulator, mameData.getRom(), mameData.getAlias());
            // VPX 10.9 only reads the alias file of the table folder
            Game aliasGame = gameService.getGame(uploadDescriptor.getGameId());
            try {
              if (aliasGame != null && FolderLookupService.isPerTableFolder(aliasGame.getGameFolder(), gameEmulator.getGamesFolder())) {
                de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.writeTableAlias(aliasGame.getGameFolder(), mameData.getRom(), mameData.getAlias());
              }
              else {
                // VPX 10.9 without pinmame/roms next to the table: alias.txt of the plugin's PinMAME folder
                VPinMameRomAliasService.writePluginAlias(gameEmulator, mameData.getRom(), mameData.getAlias());
              }
            }
            catch (IOException e) {
              LOG.error("Failed to write the alias file of \"{}\": {}", aliasGame != null ? aliasGame.getGameDisplayName() : mameData.getRom(), e.getMessage(), e);
            }
          }
        }

        // the highscore backup contains the NVRAM, both options restore it
        String highscoreBackupZipEntry = analysis.getFileNameWithPathForExtension(HighscoreBackupService.FILE_SUFFIX);
        Game game = gameService.getGame(uploadDescriptor.getGameId());
        if ((restoreSettings.isHighscore() || restoreSettings.isNvRam()) && game != null && !StringUtils.isEmpty(highscoreBackupZipEntry)) {
          File highscoreBackupTempFile = VpaArchiveUtil.extractFile(zipFile, highscoreBackupZipEntry);
          if (highscoreBackupTempFile != null) {
            uploadDescriptor.getTempFiles().add(highscoreBackupTempFile);
            if (!highscoreBackupService.restoreBackupFile(game, gameEmulator, highscoreBackupTempFile) && StringUtils.isEmpty(uploadDescriptor.getError())) {
              uploadDescriptor.setError(ServerMessages.msg("backup.error.highscore_failed"));
            }
            gameService.scanScore(game.getId(), EventOrigin.USER_INITIATED);
          }
        }

        if (game != null) {
          restoreTableIniSettings(game, zipFile, analysis, restoreSettings, uploadDescriptor);
        }
      }
    }

    if (analysis.isVpxOrFpTable()) {
      notifyUpdates(uploadDescriptor);
    }
  }

  /**
   * @return true if the .cfg file that would be installed for the table is one of PinMAME, not one of a PUP pack etc.
   */
  private boolean isMameCfgIncluded(@NonNull UploadDescriptor uploadDescriptor, @NonNull UploaderAnalysis analysis) {
    Game game = uploadDescriptor.getGameId() > 0 ? gameService.getGame(uploadDescriptor.getGameId()) : null;
    if (game == null || !game.isVpxGame() || !analysis.isArchive()) {
      return false;
    }
    String entry = analysis.getFileNameWithPathForAssetType(AssetType.CFG, StringUtils.isNotEmpty(game.getRom()) ? game.getRom() : game.getScannedRom());
    return entry != null && !analysis.isPackageFile(entry);
  }

  /**
   * The folders the uploads of the table are installed into, shown in the upload dialogs.
   */
  @NonNull
  public UploadTargets getUploadTargets(@NonNull Game game) {
    UploadTargets targets = new UploadTargets();
    GameEmulator emulator = game.getEmulator();
    targets.setTableFolder(toPath(game.getGameFile() != null ? game.getGameFile().getParentFile() : null));
    if (emulator == null) {
      return targets;
    }
    File pupVideosFolder = pupPacksService.getPupVideosFolder(emulator);
    File tablePupVideosFolder = getTablePupVideosFolder(game);
    // the pack is installed into both folders, VPX reads the one next to the table
    targets.setPupPackFolder(pupVideosFolder != null && tablePupVideosFolder != null
        ? toPath(tablePupVideosFolder) + ", " + toPath(pupVideosFolder)
        : toPath(pupVideosFolder != null ? pupVideosFolder : tablePupVideosFolder));
    if (game.isVpxGame()) {
      targets.setAltSoundFolder(toPath(altSoundService.getAltSoundInstallFolder(game)));
      targets.setSerumFolder(toPath(altColorService.getInstallFolder(game, UploaderAnalysis.SERUM_SUFFIX)));
      targets.setVniFolder(toPath(altColorService.getInstallFolder(game, UploaderAnalysis.VNI_SUFFIX)));
      targets.setMusicFolder(toPath(folderLookupService.getMusicFolder(game)));
      targets.setRomFolder(toPath(folderLookupService.getRomFolder(game)));
      targets.setNvRamFolder(toPath(folderLookupService.getNvRamFolder(game)));
      targets.setCfgFolder(toPath(folderLookupService.getCfgFolder(game)));
    }
    return targets;
  }

  @Nullable
  private static String toPath(@Nullable File folder) {
    return folder != null ? folder.getAbsolutePath() : null;
  }

  /**
   * Restores the settings of a backup that end up in the table ini. This must happen after the table ini of the backup
   * has been installed, which replaces the whole file:
   * <ul>
   *   <li>the B2S table settings: the B2STableSettings.xml entry and, on VPX 10.9, the {@code [Plugin.B2S]} section;
   *   a backup of a VPX 10.8 table also gets its animation slowdowns migrated, see
   *   {@link BackglassService#restoreAnimationSlowDowns(Game, File, String)}</li>
   *   <li>on VPX 10.9: the VPinMAME cheat option of the backed up registry data becomes {@code [Plugin.PinMAME] Cheat},
   *   the PinMAME plugin does not read the registry, see {@link GameMoveCopyService#migratePinMameSettings}</li>
   * </ul>
   */
  void restoreTableIniSettings(@NonNull Game game, @NonNull ZipFile zipFile, @NonNull UploaderAnalysis analysis,
                               @NonNull BackupSettings restoreSettings, @NonNull UploadDescriptor uploadDescriptor) {
    if (restoreSettings.isB2sSettings()) {
      try {
        de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings tableSettings = VpaArchiveUtil.readB2STableSettings(analysis.getFile());
        if (tableSettings != null) {
          backglassService.saveTableSettings(game, tableSettings);
          LOG.info("Restored the B2S table settings of \"{}\"", game.getGameDisplayName());

          File settingsXml = VpaArchiveUtil.extractFile(zipFile, de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings.FILENAME);
          if (settingsXml != null) {
            uploadDescriptor.getTempFiles().add(settingsXml);
            backglassService.restoreAnimationSlowDowns(game, settingsXml, tableSettings.getRom());
          }
        }
      }
      catch (Exception e) {
        LOG.error("Failed to restore the B2S table settings of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      }
    }

    if (isVpx109(game.getEmulator())) {
      GameMoveCopyService.removeLegacyWindowSettings(game.getGameFile(), game.getIniProfile(), game.getVRIniFiles());
    }

    if (restoreSettings.isRegistryData() && isVpx109(game.getEmulator())) {
      BackupMameData mameData = VpaArchiveUtil.readMameData(zipFile);
      // only for a table of VPX 10.8: on 10.9 the registry data may be outdated, the setting is in the restored ini
      if (mameData != null && !mameData.isPinMamePlugin() && VPinMameService.isCheatEnabled(mameData.getRegistryData())) {
        GameMoveCopyService.updateTableIni(game.getGameFile(), game.getIniProfile(),
            ini -> !GameMoveCopyService.hasPinMameCheat(ini) && GameMoveCopyService.writePinMameCheat(ini, game.getGameDisplayName()));
      }
    }
  }

  /**
   * Folders of the VPX 10.8.1 layout (lower case) that are also taken from archives without a pinmame folder.
   */
  private static final java.util.Set<String> TABLE_LAYOUT_FOLDERS = java.util.Set.of("user", "scripts", "serum", "vni");

  /**
   * Top level folders (lower case) of archives in the classic layout of the installation, their content is installed as
   * assets and never copied into the table folder, see {@link #installTableFolderFiles}.
   */
  private static final java.util.Set<String> CLASSIC_LAYOUT_FOLDERS = java.util.Set.of("vpinmame", "pupvideos", "dmdext",
      "tables", "music", "visual pinball", "visualpinball", "pinupsystem", "pupsystem", "b2sserver", "altsound", "altcolor",
      "roms", "nvram");

  /**
   * The other files of the table folder of an archive in the VPX 10.8.1/10.9 layout (or with an information file) that
   * no asset installation takes: parent and alternate ROMs, samples, memory maps, game definitions, pinmame/alias.txt,
   * scripts, user files (VPReg.ini, highscore files), rule sheets, other inis and folders, ... They are extracted into
   * the folder of the installed table, if it has one of its own on a VPX 10.8.1+ emulator. Existing files are kept (the
   * assets installed before win, a replaced table keeps its NVRAM and settings), files named after the folder of the
   * archive are renamed after the table folder. Left out: the table files installed as assets (ini, script, backglass,
   * ...), other table files, the medias folder (see GameMediaService#installMediasFolder), VPX cache and autosaves, and
   * the PUP pack when it is copied next to the table anyway, see {@link #getTablePupVideosFolder(Game)}. The lines of
   * pinmame/alias.txt are merged. The highscores a replaced or cloned table still has in a shared folder are kept too, the
   * ones of the archive would hide them.
   *
   * @return the number of extracted files
   */
  int installTableFolderFiles(@NonNull UploadDescriptor uploadDescriptor, @NonNull UploaderAnalysis analysis, @NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    File tableFolder = game.getGameFile() != null ? game.getGameFile().getParentFile() : null;
    String archiveFolder = analysis.getTableFolderPath();
    if (emulator == null || tableFolder == null || archiveFolder == null || !emulator.isPerTableFileStructureSupported()
        || !FolderLookupService.isOwnTableFolder(tableFolder, emulator.getGamesFolder())
        || (!analysis.isPerTableLayout() && analysis.getTableInfoFileWithPath() == null)) {
      return 0;
    }
    java.util.Set<String> installedTableFiles = new java.util.HashSet<>();
    for (AssetType type : new AssetType[]{AssetType.INI, AssetType.VBS, AssetType.DIRECTB2S, AssetType.POV, AssetType.RES, AssetType.NIX, AssetType.SCV}) {
      analysis.getFileNamesForAssetType(type).forEach(name -> installedTableFiles.add(name.toLowerCase()));
    }
    boolean pupCopied = analysis.getPUPPackFolder() != null && getTablePupVideosFolder(game) != null;
    // an archive with an information file but not in the per table layout may have the classic layout (VPinMAME/roms,
    // PUPVideos/<rom>, Tables/...), whose folders are installed as assets: at the archive root only the files next to
    // the table file are taken, in a folder the folders of the classic layout are left out
    boolean pinmameLayout = analysis.hasPinmameFolder();
    boolean tableLayout = analysis.isPerTableLayout();
    boolean infoFile = analysis.getTableInfoFileWithPath() != null;
    boolean keepState = uploadDescriptor.isKeepTableState();
    boolean keepUserFolder = keepState && isHighscoreInLegacyUserFolder(game);
    boolean vpx109 = isVpx109(emulator);
    String archiveFolderName = analysis.getTableFolderName();
    File archive = new File(uploadDescriptor.getTempFilename());
    java.nio.file.Path root = tableFolder.toPath().toAbsolutePath().normalize();
    int count = 0;
    for (String entry : analysis.getTableFolderFiles()) {
      String relative = entry.substring(archiveFolder.length());
      String lower = relative.toLowerCase();
      String top = lower.contains("/") ? lower.substring(0, lower.indexOf('/')) : null;
      if (top == null) {
        String suffix = FilenameUtils.getExtension(lower);
        if (installedTableFiles.contains(lower) || java.util.Set.of("vpx", "vpt", "info").contains(suffix) || BackglassFileType.isBackglassFile(relative)) {
          continue;
        }
        if (archiveFolderName != null && FilenameUtils.getBaseName(relative).equalsIgnoreCase(archiveFolderName)
            && !archiveFolderName.equals(tableFolder.getName())) {
          relative = tableFolder.getName() + (suffix.isEmpty() ? "" : "." + FilenameUtils.getExtension(relative));
        }
      }
      else if (java.util.Set.of("medias", "cache", "autosave").contains(top) || (pupCopied && top.equals("pupvideos"))) {
        continue;
      }
      else if (!pinmameLayout && !(tableLayout && TABLE_LAYOUT_FOLDERS.contains(top))
          && (!infoFile || archiveFolder.isEmpty() || CLASSIC_LAYOUT_FOLDERS.contains(top))) {
        continue;
      }
      else if ((keepUserFolder && top.equals("user")) || (keepState && isSharedPinMameState(game, lower))) {
        LOG.info("Skipped \"{}\" of the archive, the existing highscores and settings are kept", entry);
        continue;
      }
      java.nio.file.Path target = root.resolve(relative).normalize();
      if (!target.startsWith(root)) {
        continue;
      }
      if (java.nio.file.Files.exists(target)) {
        if (lower.equals(de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.TABLE_ALIAS_FILE)) {
          mergeArchiveAliasFile(uploadDescriptor, archive, entry, target.toFile());
        }
        continue;
      }
      if (PackageUtil.unpackTargetFile(archive, target.toFile(), entry)) {
        if (vpx109 && top == null && lower.endsWith(".ini")) {
          GameMoveCopyService.removeLegacyDisplayKeys(target.toFile());
        }
        count++;
      }
      else {
        LOG.warn("Failed to extract \"{}\" to {}", entry, target);
      }
    }
    if (count > 0) {
      LOG.info("Extracted {} other file(s) of the table folder of the archive into \"{}\"", count, tableFolder.getAbsolutePath());
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ROM, null);
    }
    return count;
  }

  /**
   * @return true if VPX 10.9 still reads the highscores of the table from the user folder of the installation, which ends as
   * soon as the table has a user folder of its own
   */
  private boolean isHighscoreInLegacyUserFolder(@NonNull Game game) {
    HighscoreType type = game.getHighscoreType();
    return (HighscoreType.EM.equals(type) || HighscoreType.VPReg.equals(type)) && folderLookupService.getLegacyUserFolder(game) != null;
  }

  /**
   * @param relative the path relative to the table folder, lower case
   * @return true for an NVRAM or .cfg file the table already has in the shared VPinMAME folder. That one is copied next to
   * the table afterwards, see {@link GameMoveCopyService#copySharedPinMameFiles(Game)}.
   */
  private boolean isSharedPinMameState(@NonNull Game game, @NonNull String relative) {
    for (String folder : new String[]{"nvram", "cfg"}) {
      if (relative.startsWith("pinmame/" + folder + "/")) {
        return folderLookupService.findPinMameFile(game, folder, FilenameUtils.getName(relative)) != null;
      }
    }
    return false;
  }

  private static void mergeArchiveAliasFile(@NonNull UploadDescriptor uploadDescriptor, @NonNull File archive, @NonNull String entry, @NonNull File aliasFile) {
    try {
      File temp = File.createTempFile("alias", ".txt");
      uploadDescriptor.getTempFiles().add(temp);
      if (PackageUtil.unpackTargetFile(archive, temp, entry)) {
        try (InputStream in = new FileInputStream(temp)) {
          mergeAliasFile(in, aliasFile);
        }
      }
    }
    catch (IOException e) {
      LOG.error("Failed to merge \"{}\" into {}: {}", entry, aliasFile.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * Restores the table ini of the VPX profile of a backup ({@code <table><profile>.ini} in
   * {@link VpaService#PROFILE_INI_FOLDER}), named after the restored table (or its folder, for a
   * {@code <folder><profile>.ini}).
   *
   * @param replace true to replace an existing one: VPX prefers it over the restored table ini
   * @return the number of restored files
   */
  int restoreProfileInis(@NonNull Game game, @NonNull UploaderAnalysis analysis, boolean replace) {
    File tableFolder = game.getGameFile() != null ? game.getGameFile().getParentFile() : null;
    if (tableFolder == null) {
      return 0;
    }
    String sourceTableName = null;
    String sourceFolderName = null;
    try {
      de.mephisto.vpin.restclient.frontend.TableDetails manifest = VpaArchiveUtil.readTableDetails(analysis.getFile());
      String gameFileName = manifest != null ? manifest.getGameFileName() : null;
      if (gameFileName != null) {
        String normalized = gameFileName.replace('\\', '/');
        sourceTableName = FilenameUtils.getBaseName(normalized);
        String parent = FilenameUtils.getPath(normalized);
        sourceFolderName = parent.isEmpty() ? null : FilenameUtils.getName(StringUtils.removeEnd(parent, "/"));
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to read the manifest of \"{}\": {}", analysis.getFile().getName(), e.getMessage());
    }
    int count = 0;
    String prefix = VpaService.PROFILE_INI_FOLDER + "/";
    for (String entry : analysis.getFileNamesWithPath()) {
      if (!entry.startsWith(prefix) || entry.length() == prefix.length()) {
        continue;
      }
      String name = FilenameUtils.getName(entry);
      String targetName = renameProfileIni(name, sourceTableName, FilenameUtils.getBaseName(game.getGameFile().getName()), sourceFolderName, tableFolder.getName());
      File target = new File(tableFolder, targetName);
      if (target.exists() && replace) {
        // the VR ini may be in place of the profile ini
        vrService.restoreTableIni(game);
        if (target.exists() && !target.delete()) {
          LOG.error("Failed to replace profile ini {}", target.getAbsolutePath());
        }
      }
      if (!target.exists() && PackageUtil.unpackTargetFile(analysis.getFile(), target, entry)) {
        LOG.info("Restored profile ini {}", target.getAbsolutePath());
        count++;
      }
    }
    return count;
  }

  /**
   * @return the name of a restored profile ini: the part named after the backed up table (or its folder) is replaced by
   * the name of the restored table (or its folder)
   */
  static String renameProfileIni(@NonNull String name, @Nullable String sourceTableName, @NonNull String tableName,
                                 @Nullable String sourceFolderName, @NonNull String folderName) {
    boolean tablePrefix = sourceTableName != null && Strings.CI.startsWith(name, sourceTableName);
    boolean folderPrefix = sourceFolderName != null && Strings.CI.startsWith(name, sourceFolderName);
    // one name may start with the other ("Twister" in "Twister (Sega 1996)"): the longer match is the right one
    if (tablePrefix && folderPrefix) {
      if (sourceFolderName.length() > sourceTableName.length()) {
        tablePrefix = false;
      }
      else {
        folderPrefix = false;
      }
    }
    if (tablePrefix) {
      return tableName + name.substring(sourceTableName.length());
    }
    if (folderPrefix) {
      return folderName + name.substring(sourceFolderName.length());
    }
    return name;
  }

  /**
   * Restores the parent ROM of a split clone ROM, the ROM of the table is installed like the one of an upload. Existing
   * files are kept, other tables may use them.
   */
  void restoreParentRoms(@NonNull Game game, @NonNull UploaderAnalysis analysis) {
    File romFolder = folderLookupService.getRomFolder(game);
    if (romFolder == null) {
      return;
    }
    for (String entry : analysis.getFileNamesWithPath()) {
      if (!Strings.CI.startsWith(entry, "VPinMAME/roms/") || !Strings.CI.endsWith(entry, ".zip")) {
        continue;
      }
      File target = new File(romFolder, FilenameUtils.getName(entry));
      if (target.exists()) {
        continue;
      }
      if (!romFolder.isDirectory() && !romFolder.mkdirs()) {
        LOG.error("Failed to create ROM folder {}", romFolder.getAbsolutePath());
        return;
      }
      if (PackageUtil.unpackTargetFile(analysis.getFile(), target, entry)) {
        LOG.info("Restored ROM {}", target.getAbsolutePath());
      }
    }
  }

  /**
   * Restores the other files of the table folder of a backup of a table in the VPX 10.8.1 layout (the nested archive
   * {@link de.mephisto.vpin.restclient.backups.BackupPackageInfo#TABLE_FOLDER_ARCHIVE}): only into a table folder of its
   * own on a VPX 10.8.1+ emulator (otherwise into the shared folders, see {@link #extractToSharedFolders}), only the
   * folders of the asset types selected for the restore ({@link VpaService#isTableFolderFileEnabled}). Existing files are
   * only overwritten when the table is replaced, the table files restored before win (the highscores are restored after
   * this). Files named after the folder of the backed up table are renamed after the new one, the
   * lines of pinmame/alias.txt are merged.
   *
   * @return the number of restored files
   */
  int restoreTableFolderFiles(@NonNull Game game, @NonNull ZipFile zipFile, @NonNull UploaderAnalysis analysis,
                              @NonNull BackupSettings restoreSettings, @NonNull UploadDescriptor uploadDescriptor) {
    GameEmulator emulator = game.getEmulator();
    File tableFolder = game.getGameFile() != null ? game.getGameFile().getParentFile() : null;
    if (emulator == null || tableFolder == null) {
      return 0;
    }
    File archive = VpaArchiveUtil.extractFile(zipFile, de.mephisto.vpin.restclient.backups.BackupPackageInfo.TABLE_FOLDER_ARCHIVE);
    if (archive == null) {
      return 0;
    }
    uploadDescriptor.getTempFiles().add(archive);
    if (!emulator.isPerTableFileStructureSupported() || !FolderLookupService.isOwnTableFolder(tableFolder, emulator.getGamesFolder())) {
      return extractToSharedFolders(archive, game, restoreSettings);
    }
    String sourceFolderName = null;
    String sourceTableName = null;
    try {
      de.mephisto.vpin.restclient.frontend.TableDetails manifest = VpaArchiveUtil.readTableDetails(analysis.getFile());
      String gameFileName = manifest != null ? manifest.getGameFileName() : null;
      int separator = gameFileName != null ? FileUtils.lastSeparatorIndex(gameFileName) : -1;
      if (separator > 0) {
        sourceFolderName = FilenameUtils.getName(gameFileName.substring(0, separator).replace('\\', '/'));
      }
      sourceTableName = gameFileName != null ? FilenameUtils.getBaseName(gameFileName.replace('\\', '/')) : null;
    }
    catch (Exception e) {
      LOG.warn("Failed to read the manifest of \"{}\": {}", analysis.getFile().getName(), e.getMessage());
    }
    boolean replace = UploadType.uploadAndReplace.equals(uploadDescriptor.getUploadType());
    // a new table already got an information file, without the play counters, favorite flag, ... of the backed up one
    File infoFile = VpxTableInfoFile.find(game.getGameFile());
    int count = extractTableFolderFiles(archive, tableFolder, sourceFolderName, restoreSettings, sourceTableName,
        FilenameUtils.getBaseName(game.getGameFile().getName()), replace, infoFile);
    if (infoFile != null && !replace) {
      frontendService.writeTableInfoFile(game.getId(), null);
    }
    return count;
  }

  /**
   * Restores the files of the table folder of a VPX 10.8.1/10.9 table that is restored for an older VPX version or into the
   * tables folder: the PinMAME files into the shared VPinMAME folders, the user files into the User folder, scripts and
   * all other files next to the table if it has a folder of its own. Existing files are always kept, other tables use
   * these folders too. The ALT sound, ALT color, music and PUP pack are restored as assets.
   *
   * @return the number of restored files
   */
  int extractToSharedFolders(@NonNull File archive, @NonNull Game game, @NonNull BackupSettings restoreSettings) {
    GameEmulator emulator = game.getEmulator();
    File tableFolder = game.getGameFile().getParentFile();
    boolean ownFolder = FolderLookupService.isOwnTableFolder(tableFolder, emulator.getGamesFolder());
    int count = 0;
    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(archive)) {
      for (java.util.zip.ZipEntry entry : java.util.Collections.list(zip.entries())) {
        String name = entry.getName().replace('\\', '/');
        if (entry.isDirectory() || !VpaService.isTableFolderFileEnabled(name, restoreSettings)) {
          continue;
        }
        String[] parts = name.split("/");
        String top = parts.length > 1 ? parts[0].toLowerCase() : "";
        if (name.equalsIgnoreCase(de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.TABLE_ALIAS_FILE)) {
          restoreSharedAliases(zip, entry, emulator);
          continue;
        }
        File folder = switch (top) {
          case "pinmame" -> parts.length == 3 ? folderLookupService.getSharedPinMameFolder(emulator, parts[1].toLowerCase()) : null;
          // the VPReg.ini is only read by VPX 10.9, the highscores in it are part of the highscore backup
          case "user" -> parts.length == 2 && !parts[1].equalsIgnoreCase("VPReg.ini") ? folderLookupService.getUserFolder(game) : null;
          // older versions only find the scripts next to the table
          case "scripts" -> parts.length == 2 && ownFolder ? tableFolder : null;
          case "altsound", "serum", "vni", "music", "pupvideos" -> null;
          default -> ownFolder ? tableFolder : null;
        };
        if (folder == null) {
          LOG.info("Skipped \"{}\" of the backed up table folder, it is not used on \"{}\"", name, emulator.getName());
          continue;
        }
        boolean known = java.util.Set.of("pinmame", "user", "scripts").contains(top);
        java.nio.file.Path root = folder.toPath().toAbsolutePath().normalize();
        java.nio.file.Path target = root.resolve(known ? parts[parts.length - 1] : name).normalize();
        if (!target.startsWith(root) || java.nio.file.Files.exists(target)) {
          continue;
        }
        java.nio.file.Files.createDirectories(target.getParent());
        try (InputStream in = zip.getInputStream(entry)) {
          java.nio.file.Files.copy(in, target);
        }
        count++;
      }
      LOG.info("Restored {} file(s) of the backed up table folder for \"{}\"", count, game.getGameDisplayName());
    }
    catch (IOException e) {
      LOG.error("Failed to restore the table folder files of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
    }
    return count;
  }

  private void restoreSharedAliases(java.util.zip.@NonNull ZipFile zip, java.util.zip.@NonNull ZipEntry entry, @NonNull GameEmulator emulator) throws IOException {
    File temp = File.createTempFile("alias", ".txt");
    try {
      try (InputStream in = zip.getInputStream(entry)) {
        java.nio.file.Files.copy(in, temp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      }
      for (java.util.Map.Entry<String, String> mapping : de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.getAliasMapping(temp).entrySet()) {
        if (StringUtils.isEmpty(VPinMameRomAliasService.getRomForAlias(emulator, mapping.getKey()))) {
          VPinMameRomAliasService.writeAlias(emulator, mapping.getValue(), mapping.getKey());
        }
      }
    }
    finally {
      if (!temp.delete()) {
        temp.deleteOnExit();
      }
    }
  }

  /**
   * See {@link #restoreTableFolderFiles}.
   *
   * @param sourceFolderName the name of the folder of the backed up table, null if unknown
   */
  static int extractTableFolderFiles(@NonNull File archive, @NonNull File tableFolder, @Nullable String sourceFolderName,
                                     @NonNull BackupSettings restoreSettings) {
    return extractTableFolderFiles(archive, tableFolder, sourceFolderName, restoreSettings, null, null, false, null);
  }

  /**
   * @param sourceTableName the name of the backed up table file without extension, null if unknown
   * @param tableName       the name of the restored table file without extension, null if unknown
   * @param replace         true to overwrite existing files, except the ones named after the table: these have been
   *                        restored before. The information file of a replaced table is kept, like its play statistics.
   * @param infoFile        the information file of the restored table, null if it has none
   */
  static int extractTableFolderFiles(@NonNull File archive, @NonNull File tableFolder, @Nullable String sourceFolderName,
                                     @NonNull BackupSettings restoreSettings, @Nullable String sourceTableName,
                                     @Nullable String tableName, boolean replace, @Nullable File infoFile) {
    int count = 0;
    java.nio.file.Path root = tableFolder.toPath().toAbsolutePath().normalize();
    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(archive)) {
      for (java.util.zip.ZipEntry entry : java.util.Collections.list(zip.entries())) {
        String name = entry.getName().replace('\\', '/');
        if (entry.isDirectory() || !VpaService.isTableFolderFileEnabled(name, restoreSettings)) {
          continue;
        }
        boolean rootFile = !name.contains("/");
        String sourceBaseName = FilenameUtils.getBaseName(name);
        boolean overwrite = replace;
        if (rootFile && infoFile != null && FilenameUtils.isExtension(name.toLowerCase(), VpxTableInfoFile.SUFFIX)
            && (sourceBaseName.equalsIgnoreCase(sourceFolderName) || sourceBaseName.equalsIgnoreCase(sourceTableName))) {
          name = infoFile.getName();
          overwrite = !replace;
        }
        else if (rootFile && sourceBaseName.equalsIgnoreCase(sourceFolderName) && !sourceFolderName.equals(tableFolder.getName())) {
          String suffix = FilenameUtils.getExtension(name);
          name = tableFolder.getName() + (suffix.isEmpty() ? "" : "." + suffix);
          overwrite = false;
        }
        else if (rootFile && sourceBaseName.equalsIgnoreCase(tableName)) {
          overwrite = false;
        }
        java.nio.file.Path target = root.resolve(name).normalize();
        if (!target.startsWith(root)) {
          LOG.warn("Skipped \"{}\" of the table folder files, it is outside of the table folder", entry.getName());
          continue;
        }
        try (InputStream in = zip.getInputStream(entry)) {
          if (name.equalsIgnoreCase(de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.TABLE_ALIAS_FILE) && java.nio.file.Files.isRegularFile(target)) {
            mergeAliasFile(in, target.toFile());
            continue;
          }
          if (java.nio.file.Files.exists(target) && !overwrite) {
            continue;
          }
          java.nio.file.Files.createDirectories(target.getParent());
          java.nio.file.Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          count++;
        }
      }
      LOG.info("Restored {} file(s) of the table folder into \"{}\"", count, tableFolder.getAbsolutePath());
    }
    catch (IOException e) {
      LOG.error("Failed to restore the table folder files into \"{}\": {}", tableFolder.getAbsolutePath(), e.getMessage(), e);
    }
    return count;
  }

  private static void mergeAliasFile(@NonNull InputStream in, @NonNull File aliasFile) throws IOException {
    File temp = File.createTempFile("alias", ".txt");
    try {
      java.nio.file.Files.copy(in, temp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      for (java.util.Map.Entry<String, String> mapping : de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.getAliasMapping(temp).entrySet()) {
        de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.appendAliasLine(aliasFile, mapping.getValue(), mapping.getKey());
      }
    }
    finally {
      if (!temp.delete()) {
        temp.deleteOnExit();
      }
    }
  }

  /**
   * The PinUP Player plugin of VPX 10.9 reads the PUP pack from the pupvideos folder next to the table, the PUPVideos
   * folder of the PinUP system only when {@code [Plugin.PUP] PUPFolder} points to it. An uploaded or restored PUP pack is
   * installed into the PinUP system (PinUP Popper still uses it there) and also copied next to a table that has its own
   * folder on VPX 10.9 if that setting is empty, like the move does. VPX 10.8.1 reads this folder too, it is only used if
   * there is no shared folder (Standalone mode). A table that already has a pupvideos folder always gets the pack there: it
   * wins over the PUPFolder, so VPX would keep on playing the old pack.
   *
   * @return the pupvideos folder next to the table, null if the pack is not copied there
   */
  @Nullable
  File getTablePupVideosFolder(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    boolean vpx109 = isVpx109(emulator);
    if (emulator == null || game.getGameFile() == null
        || !(vpx109 || (emulator.isVpxEmulator() && emulator.isPerTableFileStructureSupported()))
        || !FolderLookupService.isOwnTableFolder(game.getGameFile().getParentFile(), emulator.getGamesFolder())) {
      return null;
    }
    File tablePupVideosFolder = new File(game.getGameFile().getParentFile(), "pupvideos");
    if (tablePupVideosFolder.isDirectory()) {
      return tablePupVideosFolder;
    }
    boolean supported = vpx109 || pupPacksService.getPupVideosFolder(emulator) == null;
    return supported && vpxSettingsService.getPluginFolders(emulator).pupFolder() == null ? tablePupVideosFolder : null;
  }

  private static boolean isVpx109(@Nullable GameEmulator emulator) {
    return emulator != null && emulator.isVpxEmulator() && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion());
  }

  /**
   * The scores of an installed nvram file have not been made on this cabinet. They are scanned right away, otherwise the scan of
   * the next launch (or the highscore monitor) would report them as new ones.
   */
  private void scanInstalledHighscores(@NonNull UploadDescriptor uploadDescriptor, @Nullable Game game, @Nullable GameEmulator emulator, @NonNull UploaderAnalysis analysis) {
    if (game != null) {
      gameService.scanScore(game.getId(), EventOrigin.USER_INITIATED);
      return;
    }
    if (emulator == null) {
      return;
    }
    String entry = analysis.getFileNameWithPathForAssetType(AssetType.NV, null);
    String rom = FilenameUtils.getBaseName(entry != null ? entry : uploadDescriptor.getOriginalUploadFileName());
    for (Game romGame : gameService.getGamesByRom(emulator.getId(), rom)) {
      gameService.scanScore(romGame.getId(), EventOrigin.USER_INITIATED);
    }
  }

  /**
   * Responsible for emitting updates about the newly installed table.
   * Right now this is kept simply, some event bus might be used in the future here.
   *
   * @param uploadDescriptor
   */
  public void notifyUpdates(UploadDescriptor uploadDescriptor) {
    if (uploadDescriptor.isBackupRestoreMode()) {
      //neither a new table nor an update
      return;
    }
    Long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    Long channelId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_UPDATES_CHANNEL_ID, -1);
    if (channelId > 0 && serverId > 0) {
      Game game = gameService.scanGame(uploadDescriptor.getGameId(), true);
      if (game != null) {
        EmbedBuilder embed = new EmbedBuilder();
        String url = null;
        String imgUrl = null;
        if (!StringUtils.isEmpty(game.getExtTableId())) {
          url = VPS.getVpsTableUrl(game.getExtTableId(), StringUtils.trimToNull(game.getExtTableVersionId()));
          VpsTable table = vpsService.getTableById(game.getExtTableId());
          if (table != null) {
            imgUrl = getTableImageUrl(table, game.getExtTableVersionId());
          }
        }

        embed.setTitle(game.getGameDisplayName(), url);
        if (imgUrl != null) {
          embed.setImage(imgUrl);
        }
        //the same table may be installed for several emulators, e.g. VPX 10.8 and 10.9
        String emulatorName = game.getEmulator() != null ? StringUtils.defaultString(game.getEmulator().getName()) : "";
        embed.addField(UploadType.uploadAndReplace.equals(uploadDescriptor.getUploadType()) ? "Table Updated" : "New Table Installed", emulatorName, false);
        embed.setColor(java.awt.Color.GREEN);
        MessageEmbed build = embed.build();

        discordService.sendMessage(serverId, channelId, build);
      }
    }
  }


  /**
   * The image of the installed table version, the first available one if it has none.
   */
  @Nullable
  static String getTableImageUrl(@NonNull VpsTable table, @Nullable String versionId) {
    List<VpsTableVersion> versions = table.getTableFiles().stream().filter(t -> !StringUtils.isEmpty(t.getImgUrl())).toList();
    return versions.stream().filter(t -> t.getId() != null && t.getId().equals(versionId)).findFirst()
        .or(() -> versions.stream().findFirst())
        .map(VpsTableVersion::getImgUrl).orElse(null);
  }

  public void importGame(File temporaryGameFile, UploadDescriptor uploadDescriptor, UploaderAnalysis analysis) throws Exception {
    UploadType uploadType = uploadDescriptor.getUploadType();
    switch (uploadType) {
      case uploadAndImport: {
        gameMediaService.uploadAndImport(temporaryGameFile, uploadDescriptor, analysis);
        break;
      }
      case uploadAndReplace: {
        gameMediaService.uploadAndReplace(temporaryGameFile, uploadDescriptor, analysis);
        break;
      }
      case uploadAndClone: {
        gameMediaService.uploadAndClone(temporaryGameFile, uploadDescriptor, analysis);
        break;
      }
      default: {
        throw new UnsupportedOperationException("Unmapped upload type " + uploadType);
      }
    }

    if (uploadDescriptor.getGameId() > 0) {
      gameLifecycleService.notifyGameCreated(uploadDescriptor.getGameId());
    }
  }

  //-------------------------------

  public UploadDescriptor create() {
    UploadDescriptor uploadDescriptor = new UploadDescriptor();
    return uploadDescriptor;
  }

  public UploadDescriptor error(String message) {
    UploadDescriptor descriptor = create();
    descriptor.setError(message);
    return descriptor;
  }

  public UploadDescriptor create(MultipartFile file, int gameId) {
    UploadDescriptor descriptor = create();
    descriptor.setGameId(gameId);
    descriptor.setFile(file);
    descriptor.setOriginalUploadFileName(file.getOriginalFilename());
    return descriptor;
  }

  public UploadDescriptor create(MultipartFile file) {
    return create(file, 0);
  }
}
