package de.mephisto.vpin.server.backups.adapters.vpa;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.commons.fx.ImageUtil;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.backups.*;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.dmd.DMDBackupData;
import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.directb2s.BackglassDisplaysFile;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.directb2s.ScreenResFrame;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.WheelAugmenter;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameMoveCopyService;
import de.mephisto.vpin.server.highscores.HighscoreBackupService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.resources.ResourceLoader;
import de.mephisto.vpin.server.util.PngFrameCapture;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vr.VRService;
import de.mephisto.vpin.server.vr.VRTableIniSwapper;
import net.lingala.zip4j.ZipFile;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.function.BiConsumer;

/**
 *
 */
@Service
public class VpaService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(VpaService.class);


  private final static String MAME_FOLDER = "VPinMAME";

  /**
   * The folder of the backup with the table ini of the VPX profile ({@code <table><profile>.ini}). It is not next to the
   * table file in the archive, so that the restore does not take it for the table ini.
   */
  public final static String PROFILE_INI_FOLDER = "ProfileIni";

  /**
   * The crash report and the memory dump VPX writes into its working directory, which may be the table folder.
   */
  private final static Set<String> CRASH_FILES = Set.of("crash.txt", "crash.dmp");

  private final static JsonMapper objectMapper;

  static {
    objectMapper = JsonMapper.builder()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
        .build();
  }

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private MusicService musicService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private HighscoreBackupService highscoreBackupService;

  @Autowired
  private DMDService dmdService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private VRService vrService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private FolderLookupService folderLookupService;

  public ZipFile openArchive(@NonNull File target) {
    return VpaArchiveUtil.createZipFile(target);
  }

  //-------------------------------
  public void createBackup(BackupPackageInfo packageInfo,
                           JobDescriptor jobDescriptor,
                           BiConsumer<File, String> zipOut,
                           Game game, TableDetails tableDetails) throws IOException {
    BackupSettings backupSettings = preferencesService.getJsonPreference(PreferenceNames.BACKUP_SETTINGS, BackupSettings.class);
    backup(packageInfo, jobDescriptor, zipOut, game, tableDetails, backupSettings);
  }

  private void backup(BackupPackageInfo packageInfo,
                      JobDescriptor jobDescriptor,
                      BiConsumer<File, String> archiveOut,
                      Game game, TableDetails tableDetails,
                      BackupSettings backupSettings) throws IOException {
    File gameFolder = game.getGameFile().getParentFile();
    //the files and folders in the archive, the other files of a table folder are packed apart, see zipTableFolderFiles
    Set<Path> archived = new HashSet<>();
    BiConsumer<File, String> zipOut = (file, name) -> {
      archived.add(file.toPath().toAbsolutePath().normalize());
      archiveOut.accept(file, name);
    };

    File romFile = folderLookupService.getRomFile(game);
    if (romFile != null && backupSettings.isRom() && romFile.exists()) {
      packageInfo.setRom(BackupFileInfoFactory.create(romFile));
      if (!zipFile(jobDescriptor, romFile, MAME_FOLDER + "/roms/" + romFile.getName(), zipOut)) {
        return;
      }
      //a split clone ROM does not start without its parent, after the ROM: the first one in the archive is the ROM of the table
      for (File parentRom : vPinMameService.getParentRomFiles(romFile)) {
        if (!zipFile(jobDescriptor, parentRom, MAME_FOLDER + "/roms/" + parentRom.getName(), zipOut)) {
          return;
        }
      }
    }

    File povFile = game.getPOVFile();
    if (backupSettings.isPov() && povFile.exists()) {
      packageInfo.setPov(BackupFileInfoFactory.create(povFile));
      if (!zipFile(jobDescriptor, povFile, povFile.getName(), zipOut)) {
        return;
      }
    }


    File resFile = game.getResFile();
    if (backupSettings.isRes() && resFile.exists()) {
      packageInfo.setRes(BackupFileInfoFactory.create(resFile));
      if (!zipFile(jobDescriptor, resFile, resFile.getName(), zipOut)) {
        return;
      }
      //the frame is referenced by an absolute path, the restore puts it into the frames folder and updates the path
      File frameFile = getResFrame(resFile);
      if (frameFile != null && !zipFile(jobDescriptor, frameFile, ScreenResFrame.FRAMES_FOLDER + "/" + frameFile.getName(), zipOut)) {
        return;
      }
    }

    //the override VPX loads, also one in the user or scripts folder of the table or named after its folder; it is restored
    //as the override of the table
    File vbsFile = game.getEffectiveVBSFile();
    if (backupSettings.isVbs() && vbsFile.exists()) {
      packageInfo.setVbs(BackupFileInfoFactory.create(vbsFile));
      if (!zipFile(jobDescriptor, vbsFile, game.getVBSFile().getName(), zipOut)) {
        return;
      }
    }

    //while the table is played in VR, the VR ini is in place of the table ini and the desktop ini is parked
    //the ini VPX uses without a profile, also a <folder>.ini; it is restored as the ini of the table. A profile ini is
    //packed apart, see PROFILE_INI_FOLDER
    File iniFile = Game.findEffectiveIniFile(game.getGameFile());
    //the VR ini of the default VR profile, the ones of the other profiles are packed with the profile ini
    File defaultVrIni = VRTableIniSwapper.getVRIniFile(game.getIniFile());
    File vrIniFile = defaultVrIni;
    Map<String, File> profileVrInis = new LinkedHashMap<>();
    for (File file : game.getVRIniFiles()) {
      if (!file.getName().equalsIgnoreCase(defaultVrIni.getName())) {
        profileVrInis.put(file.getName(), file);
      }
    }
    File profileIni = game.getEffectiveIniFile();
    String profileIniName = profileIni.getName();
    File swappedIni = vrService.getSwappedTableIni(game);
    if (swappedIni != null) {
      File swappedVrIni = vrService.getSwappedVRIni(game);
      if (swappedVrIni == null || swappedVrIni.getName().equalsIgnoreCase(defaultVrIni.getName())) {
        vrIniFile = swappedIni;
      }
      else {
        profileVrInis.put(swappedVrIni.getName(), swappedIni);
      }
      File parkedIni = VRTableIniSwapper.getParkedDesktopIniFile(swappedIni);
      if (swappedIni.getAbsoluteFile().equals(game.getIniFile().getAbsoluteFile())) {
        iniFile = parkedIni;
      }
      else {
        //the VR ini replaces the profile ini
        profileIni = parkedIni;
        profileIniName = swappedIni.getName();
      }
    }

    if (backupSettings.isIni() && iniFile.exists()) {
      packageInfo.setIni(BackupFileInfoFactory.create(iniFile));
      if (!zipFile(jobDescriptor, iniFile, game.getIniFile().getName(), zipOut)) {
        return;
      }
    }

    //the ini of the profile of the VPinballX.ini (<table><profile>.ini), restored named after the restored table
    if (backupSettings.isIni() && profileIni.isFile() && !profileIni.getAbsoluteFile().equals(iniFile.getAbsoluteFile())
        && !profileIni.getAbsoluteFile().equals(game.getIniFile().getAbsoluteFile())
        && !zipFile(jobDescriptor, profileIni, PROFILE_INI_FOLDER + "/" + profileIniName, zipOut)) {
      return;
    }

    if (backupSettings.isIni() && vrIniFile.exists()) {
      packageInfo.setVrIni(BackupFileInfoFactory.create(vrIniFile));
      if (!zipFile(jobDescriptor, vrIniFile, defaultVrIni.getName(), zipOut)) {
        return;
      }
    }
    if (backupSettings.isIni()) {
      for (Map.Entry<String, File> entry : profileVrInis.entrySet()) {
        if (!zipFile(jobDescriptor, entry.getValue(), PROFILE_INI_FOLDER + "/" + entry.getKey(), zipOut)) {
          return;
        }
      }
    }

    File gameFile = game.getGameFile();
    if (gameFile.exists()) {
      packageInfo.setVpx(BackupFileInfoFactory.create(gameFile));
      if (!zipFile(jobDescriptor, gameFile, gameFile.getName(), zipOut)) {
        return;
      }
    }

    //Nixie and ScoreView plugin layouts of VPX 10.8.1+, they belong to the table file and are restored with it
    for (File sidecarFile : getTableSidecarFiles(game)) {
      if (!zipFile(jobDescriptor, sidecarFile, sidecarFile.getName(), zipOut)) {
        return;
      }
    }

    if (backupSettings.isDirectb2s()) {
      DirectB2S directB2SAndVersions = backglassService.getDirectB2SAndVersions(game);
      if (directB2SAndVersions != null) {
        List<String> versions = directB2SAndVersions.getVersions();
        List<File> files = new ArrayList<>();
        for (String version : versions) {
          String versionFileName = version;
          if (versionFileName.contains(File.separator)) {
            versionFileName = versionFileName.substring(versionFileName.lastIndexOf(File.separator) + 1);
          }
          File directB2SFile = new File(gameFolder, versionFileName);
          if (directB2SFile.exists()) {
            files.add(directB2SFile);
            if (!zipFile(jobDescriptor, directB2SFile, directB2SFile.getName(), zipOut)) {
              return;
            }
            // the DMD positions of a .B2SPro backglass
            File displaysFile = BackglassDisplaysFile.of(directB2SFile);
            if (BackglassDisplaysFile.exists(directB2SFile) && !zipFile(jobDescriptor, displaysFile, displaysFile.getName(), zipOut)) {
              return;
            }
          }
        }

        if (backupSettings.isB2sSettings()) {
          DirectB2STableSettings tableSettings = backglassService.getStoredTableSettings(game);
          if (tableSettings != null) {
            zipB2STableSettings(jobDescriptor, tableSettings, zipOut);
          }

          File b2STableSettingsFile = game.getB2STableSettingsFile();
          if (b2STableSettingsFile != null && b2STableSettingsFile.exists()) {
            zipFile(jobDescriptor, b2STableSettingsFile, DirectB2STableSettings.FILENAME, zipOut);
          }
        }

        if (!files.isEmpty()) {
          packageInfo.setDirectb2s(BackupFileInfoFactory.create(files.getFirst(), files));
        }
      }
    }


    //store highscore
    if (backupSettings.isHighscore() || backupSettings.isNvRam()) {
      File highscoreBackupFile = highscoreBackupService.backup(game);
      if (highscoreBackupFile != null && highscoreBackupFile.exists()) {
        packageInfo.setHighscore(BackupFileInfoFactory.create(highscoreBackupFile));
        if (!zipFile(jobDescriptor, highscoreBackupFile, "Highscore/" + highscoreBackupFile.getName(), zipOut)) {
          return;
        }
      }
    }

    //the highscore backup only has the NVRAM if a score could be read from it, which is not possible for every ROM
    File nvRamFile = backupSettings.isNvRam() && game.isVpxGame() && !StringUtils.isEmpty(game.getRom()) ? folderLookupService.getNvRamFile(game) : null;
    if (nvRamFile != null && nvRamFile.isFile()) {
      packageInfo.setNvRam(BackupFileInfoFactory.create(nvRamFile));
      if (!zipFile(jobDescriptor, nvRamFile, MAME_FOLDER + "/nvram/" + nvRamFile.getName(), zipOut)) {
        return;
      }
    }

    // DMDs
    if (backupSettings.isDmd()) {
      DMDPackage dmdPackage = dmdService.getDMDPackage(game);
      if (dmdPackage != null && dmdPackage.isValid()) {
        File dmdFolder = dmdService.getDmdFolder(game);
        if (dmdFolder != null && dmdFolder.exists()) {
          dmdPackage.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(dmdFolder.lastModified()), ZoneId.systemDefault()));
          if (!zipFile(jobDescriptor, dmdFolder, "DMD/" + dmdPackage.getName() + "/", zipOut)) {
            return;
          }
          packageInfo.setDmd(BackupFileInfoFactory.create(dmdFolder));
        }
      }
    }

    if (backupSettings.isMusic()) {
      List<File> mp3Files = musicService.getMp3Files(game);
      File musicFolder = folderLookupService.getUsedMusicFolder(game);
      if (!mp3Files.isEmpty() && musicFolder != null) {
        packageInfo.setMusic(BackupFileInfoFactory.create(game.getRom(), null, mp3Files));
        for (File mp3File : mp3Files) {
          Path relativize = musicFolder.toPath().relativize(mp3File.toPath());
          if (!zipFile(jobDescriptor, mp3File, "Music/" + relativize, zipOut)) {
            return;
          }
        }
      }
    }

    // sounds
    if (backupSettings.isAltSound() && game.isAltSoundAvailable()) {
      File altSoundFolder = altSoundService.getAltSoundFolder(game);
      if (altSoundFolder != null) {
        packageInfo.setAltSound(BackupFileInfoFactory.create(altSoundFolder));
        if (!zipFile(jobDescriptor, altSoundFolder, MAME_FOLDER + "/altsound/" + altSoundFolder.getName(), zipOut)) {
          return;
        }
      }
      else {
        LOG.warn("ALT sound was detected but no folder was found.");
      }
    }

    // Cfg, the VPinMAME machine settings, packed and restored together with the registry entries
    File cfgFile = folderLookupService.getCfgFile(game);
    if (backupSettings.isRegistryData() && cfgFile != null && cfgFile.exists()) {
      packageInfo.setCfg(BackupFileInfoFactory.create(cfgFile));
      if (!zipFile(jobDescriptor, cfgFile, MAME_FOLDER + "/cfg/" + cfgFile.getName(), zipOut)) {
        return;
      }
    }

    //colored DMD
    //all folders: VPX 10.8.1+ keeps Serum (serum/<rom>) and VNI (vni/<rom>) files apart, the restore sorts them by type
    if (backupSettings.isAltColor()) {
      for (File altColorFolder : altColorService.getAltColorFolders(game).stream().filter(File::isDirectory).distinct().toList()) {
        // zipped recursively, this includes the "backups" subfolder
        if (!zipFile(jobDescriptor, altColorFolder, MAME_FOLDER + "/altcolor/" + altColorFolder.getName(), zipOut)) {
          return;
        }
        if (packageInfo.getAltColor() == null) {
          packageInfo.setAltColor(BackupFileInfoFactory.create(altColorFolder));
        }
      }
    }

    if (backupSettings.isPupPack()) {
      if (!zipPupPack(jobDescriptor, packageInfo, game, zipOut, archived)) {
        return;
      }
    }

    if (backupSettings.isFrontendMedia()) {
      if (!zipFrontendMedia(jobDescriptor, packageInfo, game, zipOut)) {
        return;
      }
    }

    zipTableDetails(jobDescriptor, game, tableDetails, zipOut);

    if (backupSettings.isRegistryData()) {
      Map<String, Object> options = vPinMameService.getOptionsRaw(game.getRom());
      if (options == null) {
        options = new HashMap<>();
      }
      packageInfo.setMameData(BackupFileInfoFactory.create(game.getRom(), null, null));

      BackupMameData mameData = new BackupMameData();
      mameData.setRegistryData(options);
      mameData.setRom(game.getRom());
      mameData.setAlias(game.getRomAlias());
      mameData.setPinMamePlugin(game.getEmulator() != null && EmulatorVersion.isVpx109CommandLine(game.getEmulator().getEmulatorVersion()));
      if (!zipMameRegistryData(jobDescriptor, mameData, zipOut)) {
        return;
      }
    }

    if (backupSettings.isStudioData()) {
      BackupDataStudio studioData = new BackupDataStudio();
      studioData.setComment(game.getComment());
      studioData.setCardsDisabled(game.isCardDisabled());
      studioData.setBackglassRandomized(game.isBackglassRandomized());
      studioData.setFpPinEvent(game.getFpPinEvent());
      studioData.setFpDmdExt(game.getFpDmdExt());
      studioData.setLcdTable(game.isLcdTable());
      studioData.setIgnoredValidations(ValidationState.toIdString(game.getIgnoredValidations()));
      if (!zipStudioDetails(jobDescriptor, studioData, zipOut)) {
        return;
      }
    }

    if (backupSettings.isDmdDeviceData()) {
      DMDBackupData backupData = dmdDeviceIniService.getBackupData(game);
      if (backupData != null && !zipDmdDeviceIni(jobDescriptor, backupData, zipOut)) {
        return;
      }
    }

    if (!zipTableFolderFiles(jobDescriptor, game, backupSettings, archived, zipOut)) {
      return;
    }

    if (!jobDescriptor.isCancelled()) {
      writeWheelToPackageInfo(packageInfo, game);
    }
  }

  /**
   * A table in the VPX 10.8.1/10.9 layout keeps everything in its folder, also files the backup does not know as an
   * asset: parent and alternate ROMs, samples, memory maps, the alias file, scripts, user files, the folder ini, rule
   * sheets, ... These are packed into the nested archive {@link BackupPackageInfo#TABLE_FOLDER_ARCHIVE} with their path
   * in the table folder. Files already in the backup, other table files, the VPX cache and autosaves and the medias
   * folder (the frontend media is in the backup) are left out, folders of asset types that are not backed up too, see
   * {@link #isTableFolderFileEnabled(String, BackupSettings)}.
   *
   * @return false if the backup has been cancelled
   * @throws IOException if a file could not be packed: the backup must fail then, it would replace a complete one
   */
  private boolean zipTableFolderFiles(@NonNull JobDescriptor jobDescriptor, @NonNull Game game, @NonNull BackupSettings backupSettings,
                                      @NonNull Set<Path> archived, @NonNull BiConsumer<File, String> zipOut) throws IOException {
    File tableFolder = game.getGameFile().getParentFile();
    if (!folderLookupService.isPerTableFileStructure(game) || game.getEmulator() == null
        || !FolderLookupService.isOwnTableFolder(tableFolder, game.getEmulator().getGamesFolder())) {
      return true;
    }
    File temp = null;
    try {
      List<Path> files = collectTableFolderFiles(tableFolder.toPath(), backupSettings, archived);
      if (files.isEmpty()) {
        return true;
      }
      temp = File.createTempFile("table-folder", ".zip");
      try (java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(temp))) {
        for (Path file : files) {
          out.putNextEntry(new java.util.zip.ZipEntry(toEntryName(tableFolder.toPath(), file)));
          Files.copy(file, out);
          out.closeEntry();
        }
      }
      LOG.info("Packing {} other file(s) of the table folder \"{}\"", files.size(), tableFolder.getAbsolutePath());
      return zipFile(jobDescriptor, temp, BackupPackageInfo.TABLE_FOLDER_ARCHIVE, zipOut);
    }
    catch (IOException e) {
      LOG.error("Failed to pack the table folder files of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      throw e;
    }
    finally {
      if (temp != null && !temp.delete()) {
        temp.deleteOnExit();
      }
    }
  }

  /**
   * @return the files of the table folder for the nested archive, see {@link #zipTableFolderFiles}
   */
  @NonNull
  public static List<Path> collectTableFolderFiles(@NonNull Path tableFolder, @NonNull BackupSettings backupSettings, @NonNull Set<Path> archived) throws IOException {
    Path root = tableFolder.toAbsolutePath().normalize();
    List<Path> result = new ArrayList<>();
    try (java.util.stream.Stream<Path> paths = Files.walk(root)) {
      for (Path path : (Iterable<Path>) paths::iterator) {
        if (!Files.isRegularFile(path)) {
          continue;
        }
        Path normalized = path.toAbsolutePath().normalize();
        if (archived.stream().anyMatch(normalized::startsWith)) {
          continue;
        }
        String relative = toEntryName(root, normalized);
        if (isTableFolderFileEnabled(relative, backupSettings)) {
          result.add(normalized);
        }
      }
    }
    return result;
  }

  @NonNull
  public static String toEntryName(@NonNull Path root, @NonNull Path file) {
    return root.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
  }

  /**
   * Whether a file of a table folder (path relative to it, with '/') is backed up and restored with the table folder
   * files: never the table files, the backups of changed backglasses, the VPX crash files, the VPX cache, autosaves and
   * the medias folder; the folders of an asset type only if
   * that type is selected (pinmame/roms, samples, memmaps, gamedefs and alias.txt with the ROM, pinmame/nvram and user
   * with the highscores, pinmame/cfg with the registry data, altsound, serum, vni, pinmame/altcolor, music,
   * pupvideos), the files of the folder root of an asset type only with it (ini, vbs, backglass, POV, res). Everything
   * else (scripts folder, rule sheets, ...) belongs to the table.
   */
  public static boolean isTableFolderFileEnabled(@NonNull String relativePath, @NonNull BackupSettings settings) {
    String[] parts = relativePath.replace('\\', '/').toLowerCase(Locale.ROOT).split("/");
    if (parts.length == 0 || Arrays.asList(parts).contains("..")) {
      return false;
    }
    if (CRASH_FILES.contains(parts[parts.length - 1])) {
      return false;
    }
    if (parts.length == 1) {
      return isTableFolderRootFileEnabled(parts[0], settings);
    }
    return switch (parts[0]) {
      case "cache", "autosave", "medias" -> false;
      case "pinmame" -> switch (parts.length > 2 ? parts[1] : "") {
        case "nvram" -> settings.isNvRam() || settings.isHighscore();
        case "cfg" -> settings.isRegistryData();
        case "altsound" -> settings.isAltSound();
        case "altcolor" -> settings.isAltColor();
        default -> settings.isRom();
      };
      case "user" -> settings.isHighscore();
      case "altsound" -> settings.isAltSound();
      case "serum", "vni" -> settings.isAltColor();
      case "music" -> settings.isMusic();
      case "pupvideos" -> settings.isPupPack();
      default -> true;
    };
  }

  /**
   * The files of the table folder root that belong to an asset type follow its setting, also the ones not named after
   * the table (folder ini/vbs, other backglass versions): ini files with the ini, scripts with the vbs, backglasses with
   * the backglass, POV and res files with theirs. Never the table files and the backups of changed backglasses.
   */
  private static boolean isTableFolderRootFileEnabled(@NonNull String lowerCaseName, @NonNull BackupSettings settings) {
    // the ".directb2s.backup" files are the originals of backglasses changed by the Studio
    if (FilenameUtils.isExtension(lowerCaseName, "vpx") || lowerCaseName.endsWith(".directb2s.backup")) {
      return false;
    }
    if (lowerCaseName.contains(".directb2s") || lowerCaseName.contains(".b2spro")) {
      return settings.isDirectb2s();
    }
    return switch (FilenameUtils.getExtension(lowerCaseName)) {
      case "ini" -> settings.isIni();
      case "vbs" -> settings.isVbs();
      case "pov" -> settings.isPov();
      case "res" -> settings.isRes();
      default -> true;
    };
  }

  public long calculateTotalSize(Game game) {
    long totalSizeExpected = 0;

    // only the packaged files, the music folder may be shared or the folder of the table itself
    for (File mp3File : musicService.getMp3Files(game)) {
      totalSizeExpected += mp3File.length();
    }

    VPinScreen[] values = VPinScreen.values();
    for (VPinScreen value : values) {
      List<FrontendMediaItem> items = frontendService.getMediaItems(game, value);
      for (FrontendMediaItem mediaItem : items) {
        totalSizeExpected += mediaItem.getFile().length();
      }
    }

    PupPack pupPack = pupPacksService.getPupPack(game);
    if (pupPack != null) {
      totalSizeExpected += org.apache.commons.io.FileUtils.sizeOfDirectory(pupPack.getPupPackFolder());
    }

    if (game.getGameFile().exists()) {
      totalSizeExpected += game.getGameFile().length();
    }

    //all versions of the backglass are backed up, see above
    DirectB2S backglassVersions = backglassService.getDirectB2SAndVersions(game);
    if (backglassVersions != null) {
      File backglassFolder = game.getDirectB2SFile().getParentFile();
      for (String version : backglassVersions.getVersions()) {
        File versionFile = new File(backglassFolder, FilenameUtils.getName(version));
        if (versionFile.exists()) {
          totalSizeExpected += versionFile.length();
          if (BackglassDisplaysFile.exists(versionFile)) {
            totalSizeExpected += BackglassDisplaysFile.of(versionFile).length();
          }
        }
      }
    }
    else if (game.getDirectB2SFile().exists()) {
      totalSizeExpected += game.getDirectB2SFile().length();
    }

    DMDPackage dmdPackage = dmdService.getDMDPackage(game);
    if (dmdPackage != null && dmdPackage.isValid()) {
      totalSizeExpected += dmdPackage.getSize();
    }

    for (File file : new File[]{folderLookupService.getRomFile(game), game.getPOVFile(), game.getResFile(), getResFrame(game.getResFile()), game.getVBSFile(), game.getIniFile()}) {
      if (file != null && file.isFile()) {
        totalSizeExpected += file.length();
      }
    }
    for (File sidecarFile : getTableSidecarFiles(game)) {
      totalSizeExpected += sidecarFile.length();
    }

    if (game.isAltSoundAvailable()) {
      File altSoundFolder = altSoundService.getAltSoundFolder(game);
      if (altSoundFolder != null && altSoundFolder.isDirectory()) {
        totalSizeExpected += org.apache.commons.io.FileUtils.sizeOfDirectory(altSoundFolder);
      }
    }

    File altColorFolder = altColorService.getAltColorFolder(game);
    if (altColorFolder != null && altColorFolder.isDirectory()) {
      totalSizeExpected += org.apache.commons.io.FileUtils.sizeOfDirectory(altColorFolder);
    }

    return totalSizeExpected;
  }

  private boolean zipFrontendMedia(JobDescriptor jobDescriptor, BackupPackageInfo packageInfo, Game game, BiConsumer<File, String> zipOut) {
    VPinScreen[] values = VPinScreen.values();
    List<File> screenFiles = new ArrayList<>();
    for (VPinScreen value : values) {
      List<FrontendMediaItem> items = frontendService.getMediaItems(game, value);
      for (FrontendMediaItem item : items) {
        if (item.getFile().exists()) {
          LOG.info("Packing {}", item.getFile().getAbsolutePath());
          File mediaFile = item.getFile();

          //do not archive augmented icons
          if (value.equals(VPinScreen.Wheel)) {
            WheelAugmenter augmenter = new WheelAugmenter(item.getFile());
            if (augmenter.getBackupWheelIcon().exists()) {
              mediaFile = augmenter.getBackupWheelIcon();
            }
          }
          screenFiles.add(mediaFile);
          if (!zipFile(jobDescriptor, mediaFile, "Screens/" + value.name() + "/" + mediaFile.getName(), zipOut)) {
            return false;
          }
        }
      }
    }

    if (!screenFiles.isEmpty()) {
      packageInfo.setPopperMedia(BackupFileInfoFactory.create(game.getGameName(), null, screenFiles));
    }
    return true;
  }

  /**
   * Archives the PUP pack
   */
  private boolean zipPupPack(@NonNull JobDescriptor jobDescriptor, BackupPackageInfo packageInfo, Game game, BiConsumer<File, String> zipOut,
                             @NonNull Set<Path> archived) {
    PupPack pupPack = pupPacksService.getPupPack(game);
    if (pupPack != null) {
      File pupackFolder = pupPack.getPupPackFolder();
      LOG.info("Packing {}", pupackFolder.getAbsolutePath());
      if (!zipFile(jobDescriptor, pupackFolder, "PUPPack/" + pupackFolder.getName(), zipOut)) {
        return false;
      }
      packageInfo.setPupPack(BackupFileInfoFactory.create(pupackFolder));
      //VPX 10.9 may have a copy of the pack in the table folder (pupvideos/<pack>), the restore installs the pack where
      //the target needs it, so the copy is not packed a second time with the table folder files
      File gameFolder = game.getGameFile().getParentFile();
      if (gameFolder != null) {
        File[] copies = new File(gameFolder, "pupvideos").listFiles((dir, name) -> name.equalsIgnoreCase(pupackFolder.getName()));
        if (copies != null) {
          for (File copy : copies) {
            archived.add(copy.toPath().toAbsolutePath().normalize());
          }
        }
      }
    }
    return true;
  }

  private boolean zipMameRegistryData(@NonNull JobDescriptor jobDescriptor, @NonNull BackupMameData registryData, BiConsumer<File, String> zipOut) throws IOException {
    String tableDetailsJson = objectMapper.writeValueAsString(registryData);

    File tableDetailsTmpFile = File.createTempFile("registry", ".json");
    tableDetailsTmpFile.deleteOnExit();
    Files.write(tableDetailsTmpFile.toPath(), tableDetailsJson.getBytes());
    if (!zipFile(jobDescriptor, tableDetailsTmpFile, BackupPackageInfo.REGISTRY_FILENAME, zipOut)) {
      return false;
    }
    if (!tableDetailsTmpFile.delete()) {
      LOG.warn("Failed to delete temporary registry.json file {}", tableDetailsTmpFile.getName());
    }
    return true;
  }

  private boolean zipStudioDetails(@NonNull JobDescriptor jobDescriptor, @NonNull BackupDataStudio backupDataStudio, BiConsumer<File, String> zipOut) throws IOException {
    String studioDataJson = objectMapper.writeValueAsString(backupDataStudio);

    File tmpStudioDataJson = File.createTempFile("vpin-studio", ".json");
    tmpStudioDataJson.deleteOnExit();
    Files.write(tmpStudioDataJson.toPath(), studioDataJson.getBytes());
    if (!zipFile(jobDescriptor, tmpStudioDataJson, BackupDataStudio.BACKUP_FILENAME, zipOut)) {
      return false;
    }
    if (!tmpStudioDataJson.delete()) {
      LOG.warn("Failed to delete temporary file {}", tmpStudioDataJson.getName());
    }
    return true;
  }

  private boolean zipDmdDeviceIni(@NonNull JobDescriptor jobDescriptor, @NonNull DMDBackupData data, BiConsumer<File, String> zipOut) throws IOException {
    String studioDataJson = objectMapper.writeValueAsString(data);

    File tmpDmdDeviceData = File.createTempFile("dmddevice", ".json");
    tmpDmdDeviceData.deleteOnExit();
    Files.write(tmpDmdDeviceData.toPath(), studioDataJson.getBytes());
    if (!zipFile(jobDescriptor, tmpDmdDeviceData, DMDBackupData.BACKUP_FILENAME, zipOut)) {
      return false;
    }
    if (!tmpDmdDeviceData.delete()) {
      LOG.warn("Failed to delete temporary file {}", tmpDmdDeviceData.getName());
    }
    return true;
  }

  private void writeWheelToPackageInfo(BackupPackageInfo packageInfo, Game game) throws IOException {
    try {
      //store wheel icon as archive preview
      File originalFile = frontendService.getWheelImage(game);
      File mediaFile = originalFile;
      if (mediaFile != null && mediaFile.exists()) {
        //do not archive augmented icons
        WheelAugmenter augmenter = new WheelAugmenter(mediaFile);
        if (augmenter.getBackupWheelIcon().exists()) {
          mediaFile = augmenter.getBackupWheelIcon();
        }

        String wheelFileName = FilenameUtils.getExtension(mediaFile.getName());
        if (wheelFileName.equalsIgnoreCase("apng")) {
          byte[] bytes = PngFrameCapture.captureFirstFrame(mediaFile);
          BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
          BufferedImage resizedImage = ImageUtil.resizeImage(image, BackupPackageInfo.TARGET_WHEEL_SIZE_WIDTH);
          byte[] resizedBytes = ImageUtil.toBytes(resizedImage);
          packageInfo.setThumbnail(Base64.getEncoder().encodeToString(resizedBytes));
        }
        else {
          BufferedImage image = ImageUtil.loadImage(mediaFile);
          BufferedImage resizedImage = ImageUtil.resizeImage(image, BackupPackageInfo.TARGET_WHEEL_SIZE_WIDTH);
          byte[] bytes = ImageUtil.toBytes(resizedImage);
          packageInfo.setThumbnail(Base64.getEncoder().encodeToString(bytes));
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to write original wheel png as thumbnail, using empty wheel instead: {}", e.getMessage());
      BufferedImage wheelImage = ResourceLoader.getResource("avatar-default.png");
      byte[] bytes = ImageUtil.toBytes(wheelImage);
      packageInfo.setThumbnail(Base64.getEncoder().encodeToString(bytes));
    }
  }

  private void zipTableDetails(@NonNull JobDescriptor jobDescriptor, Game game, TableDetails tableDetails, BiConsumer<File, String> zipOut) throws IOException {
    if (StringUtils.isEmpty(tableDetails.getGameFileName())) {
      tableDetails.setGameFileName(game.getGameFileName());
    }

    if (StringUtils.isEmpty(tableDetails.getGameName())) {
      tableDetails.setGameName(game.getGameName());
      tableDetails.setGameDisplayName(game.getGameDisplayName());
    }

    String tableDetailsJson = objectMapper.writeValueAsString(tableDetails);

    File tableDetailsTmpFile = File.createTempFile("table-details", ".json");
    tableDetailsTmpFile.deleteOnExit();
    Files.write(tableDetailsTmpFile.toPath(), tableDetailsJson.getBytes());
    zipFile(jobDescriptor, tableDetailsTmpFile, TableDetails.ARCHIVE_FILENAME, zipOut);
    if (!tableDetailsTmpFile.delete()) {
      LOG.warn("Failed to delete temporary table-details file {}", tableDetailsTmpFile.getName());
    }
  }

  private void zipB2STableSettings(@NonNull JobDescriptor jobDescriptor, DirectB2STableSettings directB2STableSettings, BiConsumer<File, String> zipOut) throws IOException {
    String tableDetailsJson = objectMapper.writeValueAsString(directB2STableSettings);
    File tableDetailsTmpFile = File.createTempFile("B2STableSettings", ".json");
    tableDetailsTmpFile.deleteOnExit();
    Files.write(tableDetailsTmpFile.toPath(), tableDetailsJson.getBytes());
    zipFile(jobDescriptor, tableDetailsTmpFile, DirectB2STableSettings.ARCHIVE_FILENAME, zipOut);
    if (!tableDetailsTmpFile.delete()) {
      LOG.warn("Failed to delete temporary B2STableSettings file {}", tableDetailsTmpFile.getName());
    }
  }

  /**
   * The existing Nixie (.nix) and ScoreView (.scv) plugin layouts next to the table, named after the table file.
   */
  private static List<File> getTableSidecarFiles(@NonNull Game game) {
    List<File> result = new ArrayList<>();
    File gameFile = game.getGameFile();
    if (gameFile == null) {
      return result;
    }
    for (String suffix : GameMoveCopyService.TABLE_SIDECAR_SUFFIXES) {
      File sidecarFile = new File(gameFile.getParentFile(), FilenameUtils.getBaseName(gameFile.getName()) + "." + suffix);
      if (sidecarFile.isFile()) {
        result.add(sidecarFile);
      }
    }
    return result;
  }

  @Nullable
  private static File getResFrame(@NonNull File resFile) {
    String framePath = ScreenResFrame.readFramePath(resFile);
    if (framePath == null) {
      return null;
    }
    File frameFile = new File(framePath);
    return frameFile.isFile() ? frameFile : null;
  }

  private boolean zipFile(@NonNull JobDescriptor jobDescriptor, File fileToZip, String fileName, BiConsumer<File, String> zipOut) {
    if (jobDescriptor.isCancelled()) {
      LOG.info("Cancelled backup, skipped writing {}", fileToZip.getAbsolutePath());
      return false;
    }
    zipOut.accept(fileToZip, fileName);
    LOG.info("Zipped archive file: {}", fileToZip);
    return true;
  }

  @Override
  public void afterPropertiesSet() {
  }
}
