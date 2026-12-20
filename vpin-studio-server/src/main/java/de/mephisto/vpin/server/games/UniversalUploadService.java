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
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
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
import de.mephisto.vpin.server.fp.FuturePinballService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.mame.MameService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vr.VRTableIniSwapper;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.lingala.zip4j.ZipFile;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
      analysis.setExclusions(uploadDescriptor.getExcludedFiles(), uploadDescriptor.getExcludedFiles());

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
          mediasFolderService.requestUpdate(game.getId());
        }
      }

      // a table installed in the VPX 10.8.1 layout without its ROM gets the one of the shared VPinMAME folder
      if (analysis.isVpxTable() && uploadDescriptor.getGameId() > 0 && !uploadDescriptor.isBackupRestoreMode()) {
        Game game = gameService.getGame(uploadDescriptor.getGameId());
        if (game != null) {
          gameMediaService.completePerTableInstallation(game);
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

  public void importFileBasedAssets(UploadDescriptor uploadDescriptor, AssetType assetType) throws Exception {
    importFileBasedAssets(uploadDescriptor, null, assetType);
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
          return;
        }
        for (String fileNameForAssetType : fileNameForAssetTypes) {
          File temporaryAssetArchiveFile = writeTableFilenameBasedEntry(uploadDescriptor, fileNameForAssetType);
          uploadDescriptor.getTempFiles().add(temporaryAssetArchiveFile);
          File installedFile = copyGameFileAsset(temporaryAssetArchiveFile, game, assetType, uploadDescriptor.getUploadType(), fileNameForAssetType);
          if (AssetType.DIRECTB2S.equals(assetType) && installedFile != null) {
            installBackglassDisplaysFile(uploadDescriptor, analysis, fileNameForAssetType, installedFile);
          }
          if (AssetType.RES.equals(assetType)) {
            installResFrame(uploadDescriptor, analysis, game, fileNameForAssetType);
          }
        }
      }
      else if (uploadDescriptor.isFileAsset(assetType)) {
        copyGameFileAsset(temporaryUploadDescriptorBundleFile, game, assetType, uploadDescriptor.getUploadType(), uploadDescriptor.getOriginalUploadFileName());
        if (AssetType.RES.equals(assetType)) {
          installResFrame(uploadDescriptor, null, game, uploadDescriptor.getOriginalUploadFileName());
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
            uploadDescriptor.setError(jobExecutionResult.getError());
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
            altColorService.installAltColorFromArchive(analysis, game, tempFile);
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
            break;
          }
          JobDescriptor jobExecutionResult = altColorService.installAltColorFromFile(game, tempFile);
          uploadDescriptor.setError(jobExecutionResult.getError());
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
          pupPacksService.installPupPack(uploadDescriptor, analysis, uploadDescriptor.isAsync());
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
          musicService.installMusic(tempFile, game, gameEmulator, analysis);
          if (game != null) {
            gameLifecycleService.notifyGameAssetsChanged(game.getId(), assetType, updatedAssetName);
          }
        }
        break;
      }
      case ROM: {
        if (!validateAssetType || analysis.validateAssetTypeInArchive(AssetType.ROM) == null) {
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
  private File copyGameFileAsset(File temporaryUploadDescriptorBundleFile, Game game, AssetType assetType, @Nullable UploadType uploadType, @Nullable String sourceFileName) throws IOException {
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
    else if (AssetType.INI.equals(assetType) && sourceFileName != null && sourceFileName.toLowerCase().endsWith(VRTableIniSwapper.VR_INI_SUFFIX)) {
      // the VR ini of the table, e.g. from a backup, must not replace the table ini
      gameAssetFile = game.getVRIniFile();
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
    }
    else {
      LOG.warn("No matching game asset name found for game {} and asset type {}", game.getGameDisplayName(), assetType);
    }
    return gameAssetFile;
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

    if (analysis.isVpxTable()) {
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
      try (ZipFile zipFile = vpaService.createProtectedArchive(tempFile)) {
        if (restoreSettings.isRegistryData()) {
          BackupMameData mameData = VpaArchiveUtil.readMameData(zipFile);
          if (mameData != null) {
            vPinMameService.saveRegistryData(mameData);
            VPinMameRomAliasService.writeAlias(gameEmulator, mameData.getRom(), mameData.getAlias());
            // VPX 10.9 only reads the alias file of the table folder
            Game aliasGame = gameService.getGame(uploadDescriptor.getGameId());
            if (aliasGame != null && FolderLookupService.isPerTableFolder(aliasGame.getGameFolder(), gameEmulator.getGamesFolder())) {
              try {
                de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService.writeTableAlias(aliasGame.getGameFolder(), mameData.getRom(), mameData.getAlias());
              }
              catch (IOException e) {
                LOG.error("Failed to write the alias file of \"{}\": {}", aliasGame.getGameDisplayName(), e.getMessage(), e);
              }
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
            highscoreBackupService.restoreBackupFile(game, gameEmulator, highscoreBackupTempFile);
          }
        }
      }
    }

    if (analysis.isVpxOrFpTable()) {
      notifyUpdates(uploadDescriptor);
    }
  }

  /**
   * Responsible for emitting updates about the newly installed table.
   * Right now this is kept simply, some event bus might be used in the future here.
   *
   * @param uploadDescriptor
   */
  public void notifyUpdates(UploadDescriptor uploadDescriptor) {
    Long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    Long channelId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_UPDATES_CHANNEL_ID, -1);
    if (channelId > 0 && serverId > 0) {
      Game game = gameService.scanGame(uploadDescriptor.getGameId(), true);
      if (game != null) {
        EmbedBuilder embed = new EmbedBuilder();
        String url = null;
        String imgUrl = null;
        if (!StringUtils.isEmpty(game.getExtTableId())) {
          url = VPS.getVpsTableUrl(game.getExtTableId());
          VpsTable table = vpsService.getTableById(game.getExtTableId());
          if (table != null) {
            Optional<VpsTableVersion> first = table.getTableFiles().stream().filter(t -> t.getImgUrl() != null).findFirst();
            if (first.isPresent()) {
              imgUrl = first.get().getImgUrl();
            }
          }
        }

        embed.setTitle(game.getGameDisplayName(), url);
        if (imgUrl != null) {
          embed.setImage(imgUrl);
        }
        if (uploadDescriptor.getUploadType().equals(UploadType.uploadAndImport)) {
          embed.addField("New Table Installed", "", false);
        }
        else {
          embed.addField("Table Updated", "", false);
        }
        embed.setColor(java.awt.Color.GREEN);
        MessageEmbed build = embed.build();

        discordService.sendMessage(serverId, channelId, build);
      }
    }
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
