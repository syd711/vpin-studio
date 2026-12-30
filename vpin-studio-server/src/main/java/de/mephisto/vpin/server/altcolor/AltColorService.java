package de.mephisto.vpin.server.altcolor;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.altcolor.AltColor;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobDescriptorFactory;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 *
 */
@Service
public class AltColorService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private DOFLinxService dofLinxService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private SerumConverterService serumConverterService;

  public void setAltColorEnabled(@NonNull Game game, boolean b) {
    String rom = game.getRom();
    if (game.isVpxGame() && !StringUtils.isEmpty(rom)) {
      VPinMameOptions options = vPinMameService.getOptions(rom);
      options.setColorizeDmd(b);
      options.setUseExternalDmd(b);
      vPinMameService.saveOptions(options);
      gameLifecycleService.notifyGameAssetsChanged(AssetType.ALT_COLOR, rom);
    }
  }

  public AltColorTypes getAltColorType(@NonNull Game game) {
    AltColor altColor = getAltColor(game);
    if (altColor.isAvailable()) {
      return altColor.getAltColorType();
    }
    return null;
  }

  /**
   * @return false if a file could not be deleted, true if there is no colorization
   */
  public boolean delete(@NonNull Game game) {
    try {
      AltColor altColor = getAltColor(game);
      if (altColor.isAvailable()) {
        boolean success = true;
        boolean folderFound = false;
        for (File dir : getAltColorFolders(game)) {
          if (!dir.exists()) {
            continue;
          }
          folderFound = true;
          File[] files = dir.listFiles();
          if (files != null) {
            for (File file : files) {
              if (file.isFile() && !SystemUtil.deleteFileOrFolder(file)) {
                LOG.error("Failed to delete ALT color file {}", file.getAbsolutePath());
                success = false;
              }
            }
          }
        }

        if (folderFound) {
          gameLifecycleService.notifyGameAssetsChanged(AssetType.ALT_COLOR, altColor.getName());
          gameLifecycleService.notifyGameUpdated(game.getId());
        }
        return success;
      }
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to delete altcolor directory for {}: {}", game, e.getMessage(), e);
    }
    return false;
  }

  /**
   * The folder that shows the colorization of the game, the first existing one of {@link #getAltColorFolders(Game)}.
   */
  public File getAltColorFolder(@NonNull Game game) {
    List<File> folders = getAltColorFolders(game);
    return folders.stream().filter(File::exists).findFirst().orElse(folders.isEmpty() ? null : folders.get(0));
  }

  /**
   * The folder to open for the user, see {@link FolderLookupService#getAltColorOpenFolder(Game, File)}.
   */
  @Nullable
  public File getOpenFolder(@NonNull Game game) {
    File folder = getAltColorFolder(game);
    return folder == null || game.isZenGame() ? folder : folderLookupService.getAltColorOpenFolder(game, folder);
  }

  /**
   * All folders that may hold the colorization of the game. There is only one in the legacy layout, but
   * VPX 10.8.1 keeps the Serum files (serum/&lt;rom&gt;) apart from the VNI/PAL/PAC files (vni/&lt;rom&gt;).
   */
  @NonNull
  public List<File> getAltColorFolders(@NonNull Game game) {
    List<File> folders = Collections.emptyList();
    if (game.isZenGame()) {
      File altColorFolderRoot = vPinMameService.getAltColorFolder();
      folders = List.of(new File(altColorFolderRoot, dofLinxService.getGameNameForAltColor(game)));
    }

    if (game.getEmulator() != null) {
      for (String name : Arrays.asList(game.getRomAlias(), game.getRom(), game.getTableName())) {
        if (folders.stream().anyMatch(File::exists)) {
          break;
        }
        // the name is used as subfolder, it must never resolve to the altcolor folder itself or anything above
        if (de.mephisto.vpin.restclient.util.FileUtils.isSafeRelativePath(name)) {
          List<File> candidates = folderLookupService.getAltColorFolders(game, name);
          // a Zen game keeps its DMDext folder unless the colorization exists under one of the ROM names
          if (!game.isZenGame() || candidates.stream().anyMatch(File::exists)) {
            folders = candidates;
          }
        }
      }
    }
    return folders;
  }

  /**
   * Whether the .cROMc file the Serum plugin of VPX 10.9 loads for the game, the first one with the name of the alias or
   * the ROM, has a Serum v1 colorization.
   */
  public boolean isSerumV1(@NonNull Game game) {
    String fileName = getRomName(game) + "." + UploaderAnalysis.CROMC_SUFFIX;
    return getAltColorFolders(game).stream()
        .map(folder -> folder.listFiles(file -> file.isFile() && fileName.equalsIgnoreCase(file.getName())))
        .filter(files -> files != null && files.length > 0)
        .findFirst()
        .map(files -> CROMcFile.readSerumVersion(files[0]) == CROMcFile.SERUM_V1)
        .orElse(false);
  }

  /**
   * The folder to write a file of the given type to. The legacy layout has one folder for all types. It can differ from the
   * folder of the existing colorization, see {@link FolderLookupService#getSerumInstallFolder(Game, String)}.
   */
  @Nullable
  public File getInstallFolder(@NonNull Game game, @NonNull String suffix) {
    File folder = getAltColorFolder(game);
    if (folder == null || game.isZenGame()) {
      return folder;
    }

    // the plugins only find the folder with the name of the alias, an existing folder may have the name of the ROM
    String name = getRomName(game);
    if (!folderLookupService.isColorizationPluginUsed(game) || !de.mephisto.vpin.restclient.util.FileUtils.isSafeRelativePath(name)) {
      name = folder.getName();
    }
    return isSerum(suffix) ? folderLookupService.getSerumInstallFolder(game, name) : folderLookupService.getVniInstallFolder(game, name);
  }

  private static String getRomName(@NonNull Game game) {
    return !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
  }

  private static boolean hasSuffix(@NonNull File file, @NonNull String suffix) {
    return suffix.equalsIgnoreCase(FilenameUtils.getExtension(file.getName()));
  }

  private static boolean isSerum(@NonNull String suffix) {
    return UploaderAnalysis.SERUM_SUFFIX.equalsIgnoreCase(suffix) || UploaderAnalysis.CROMC_SUFFIX.equalsIgnoreCase(suffix);
  }

  /**
   * Copies the colorization of a game, including its backups, to the folders of another game. The files are
   * distributed by type, since the target may keep the Serum and the VNI files apart while the source does not.
   */
  public void copyAltColor(@NonNull Game original, @NonNull Game target) {
    // the VNI plugin does not read .pac files, one that is not used next to another colorization is only kept as backup
    boolean vniPlugin = folderLookupService.isVniPluginUsed(target);
    boolean convertPac = vniPlugin && getAltColorType(original) == AltColorTypes.pac;
    for (File source : getAltColorFolders(original)) {
      copyAltColorFiles(source, target, false, vniPlugin, convertPac);
      copyAltColorFiles(new File(source, "backups"), target, true, false, false);
    }
    convertInstalledSerumFile(target);
  }

  private void copyAltColorFiles(@NonNull File source, @NonNull Game target, boolean backups, boolean vniPlugin, boolean convertPac) {
    File[] files = source.listFiles(File::isFile);
    if (files == null) {
      return;
    }

    File pacFile = null;
    if (vniPlugin) {
      File[] pacFiles = Arrays.stream(files).filter(f -> hasSuffix(f, UploaderAnalysis.PAC_SUFFIX)).toArray(File[]::new);
      boolean unpacked = Arrays.stream(files).anyMatch(f -> hasSuffix(f, UploaderAnalysis.PAL_SUFFIX));
      pacFile = convertPac && !unpacked && pacFiles.length > 0 ? getLatest(pacFiles) : null;
    }
    if (pacFile != null) {
      try {
        installPacFile(target, pacFile, true);
      }
      catch (IOException e) {
        LOG.error("Failed to convert \"{}\", it is copied as it is: {}", pacFile.getAbsolutePath(), e.getMessage());
        pacFile = null;
        vniPlugin = false;
      }
    }

    for (File file : files) {
      File folder = getInstallFolder(target, FilenameUtils.getExtension(file.getName()));
      if (folder == null) {
        continue;
      }

      File targetFile = new File(backups ? new File(folder, "backups") : folder, file.getName());
      if (targetFile.getAbsoluteFile().equals(file.getAbsoluteFile())) {
        continue;
      }

      if (file.equals(pacFile) || (pacFile != null && hasSuffix(file, UploaderAnalysis.VNI_SUFFIX))) {
        // a .vni file without a .pal file is not used, it must not replace the converted one
        continue;
      }
      if (vniPlugin && hasSuffix(file, UploaderAnalysis.PAC_SUFFIX)) {
        copyToBackups(file, folder);
        continue;
      }

      try {
        FileUtils.copyFile(file, targetFile);
        LOG.info("Copied ALT color file \"{}\" to \"{}\"", file.getAbsolutePath(), targetFile.getAbsolutePath());
      }
      catch (IOException e) {
        LOG.error("Failed to copy ALT color file \"{}\": {}", file.getAbsolutePath(), e.getMessage(), e);
      }
    }
  }

  public AltColor getAltColor(@NonNull Game game) {
    AltColor altColor = new AltColor();

    File altColorFolder = getAltColorFolder(game);
    if (altColorFolder == null || !altColorFolder.exists()) {
      return altColor;
    }

    List<File> existingFolders = getAltColorFolders(game).stream().filter(File::exists).collect(Collectors.toList());
    altColor.setFolder(altColorFolder.getAbsolutePath());
    File[] altColorFiles = existingFolders.stream()
        .map(folder -> folder.listFiles((dir, name) -> new File(dir, name).isFile()))
        .filter(Objects::nonNull)
        .flatMap(Arrays::stream)
        .toArray(File[]::new);
    if (altColorFiles.length > 0) {
      altColor.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(altColorFolder.lastModified()), ZoneId.systemDefault()));
      altColor.setName(altColorFolder.getName());
      altColor.setAvailable(true);
      altColor.setFiles(Arrays.stream(altColorFiles).map(File::getName).collect(Collectors.toList()));

      AltColorTypes type = AltColorTypes.mame;
      Optional<File> pacFile = Arrays.stream(altColorFiles).filter(f -> hasSuffix(f, UploaderAnalysis.PAC_SUFFIX)).findFirst();
      Optional<File> palFile = Arrays.stream(altColorFiles).filter(f -> hasSuffix(f, UploaderAnalysis.PAL_SUFFIX)).findFirst();
      Optional<File> crzFile = Arrays.stream(altColorFiles).filter(f -> hasSuffix(f, UploaderAnalysis.SERUM_SUFFIX)).findFirst();
      Optional<File> cROMcFile = Arrays.stream(altColorFiles).filter(f -> hasSuffix(f, UploaderAnalysis.CROMC_SUFFIX)).findFirst();

      // Serum wins over the PIN2DMD files, as in the DMD drivers: VPX 10.8.1 keeps both in separate folders
      if (cROMcFile.isPresent()) {
        altColor.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(cROMcFile.get().lastModified()), ZoneId.systemDefault()));
        type = AltColorTypes.cROMc;
      }
      else if (crzFile.isPresent()) {
        altColor.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(crzFile.get().lastModified()), ZoneId.systemDefault()));
        type = AltColorTypes.serum;
      }
      // the VNI plugin reads the .pal file next to a .pac file, DmdDevice prefers the .pac file
      else if (pacFile.isPresent() && !(palFile.isPresent() && folderLookupService.isVniPluginUsed(game))) {
        altColor.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(pacFile.get().lastModified()), ZoneId.systemDefault()));
        type = AltColorTypes.pac;
      }
      else if (palFile.isPresent()) {
        altColor.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(palFile.get().lastModified()), ZoneId.systemDefault()));
        type = AltColorTypes.pal;
      }
      altColor.setAltColorType(type);
    }

    List<String> backedUpFiles = new ArrayList<>();
    for (File folder : existingFolders) {
      File backupFolder = new File(folder, "backups/");
      if (backupFolder.exists()) {
        String[] list = backupFolder.list((dir, name) -> name.contains("["));
        if (list != null) {
          backedUpFiles.addAll(Arrays.asList(list));
        }
      }
    }
    if (!backedUpFiles.isEmpty()) {
      altColor.setBackedUpFiles(backedUpFiles);
    }

    return altColor;
  }

  /**
   * Unpacks the .pac file of a table that is colorized by the VNI plugin of VPX 10.9, which only reads the .pal and .vni
   * files. The files are written to the folder next to the table, a .pac file of the table is moved to the backups. A
   * .pac file in a shared folder is kept, other tables or VPinMAME may use it.
   *
   * @throws IOException with a localized message if there is nothing to convert or the file can not be decoded
   */
  public void convertPacFile(@NonNull Game game) throws IOException {
    if (!folderLookupService.isVniPluginUsed(game)) {
      throw new IOException(ServerMessages.msg("altcolor.error.pac_plugin_disabled"));
    }
    File pacFile = getAltColorFolders(game).stream()
        .map(folder -> folder.listFiles(file -> file.isFile() && hasSuffix(file, UploaderAnalysis.PAC_SUFFIX)))
        .filter(files -> files != null && files.length > 0)
        .findFirst()
        .map(AltColorService::getLatest)
        .orElseThrow(() -> new IOException(ServerMessages.msg("altcolor.error.pac_missing")));
    installPacFile(game, pacFile, false);
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_COLOR, null);
  }

  /**
   * Whether the Serum plugin of VPX 10.9 is used for a table that only has a .cRZ file, and the file can be converted.
   */
  public boolean isSerumFileConvertible(@NonNull Game game) {
    if (!folderLookupService.isSerumPluginUsed(game) || !serumConverterService.isSupported() || getAltColorType(game) != AltColorTypes.serum) {
      return false;
    }
    File crzFile = findSerumFile(game);
    return crzFile != null && CRZFile.readSerumVersion(crzFile) == CROMcFile.SERUM_V2;
  }

  /**
   * Converts the .cRZ file of a table that is colorized by the Serum plugin of VPX 10.9, which only reads .cROMc files. The
   * file is written to the folder next to the table, the .cRZ file is kept.
   *
   * @throws IOException with a localized message if there is nothing to convert or the conversion fails
   */
  public void convertSerumFile(@NonNull Game game) throws IOException {
    if (!folderLookupService.isSerumPluginUsed(game)) {
      throw new IOException(ServerMessages.msg("altcolor.error.crz_plugin_disabled"));
    }
    // a .cROMc file is never replaced
    File crzFile = getAltColorType(game) == AltColorTypes.serum ? findSerumFile(game) : null;
    File folder = getInstallFolder(game, UploaderAnalysis.CROMC_SUFFIX);
    if (crzFile == null || folder == null) {
      throw new IOException(ServerMessages.msg("altcolor.error.crz_missing"));
    }
    serumConverterService.convert(crzFile, new File(folder, getRomName(game) + "." + UploaderAnalysis.CROMC_SUFFIX));
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_COLOR, null);
  }

  /**
   * Converts a .cRZ file that has just been installed. Without a conversion the table validation still reports the file.
   */
  public void convertInstalledSerumFile(@NonNull Game game) {
    if (isSerumFileConvertible(game)) {
      try {
        convertSerumFile(game);
      }
      catch (IOException e) {
        LOG.error("Failed to convert the .cRZ file of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      }
    }
  }

  /**
   * The .cRZ file of the first folder that has one, preferably the one with the name of the alias or the ROM.
   */
  @Nullable
  private File findSerumFile(@NonNull Game game) {
    String fileName = getRomName(game) + "." + UploaderAnalysis.SERUM_SUFFIX;
    return getAltColorFolders(game).stream()
        .map(folder -> folder.listFiles(file -> file.isFile() && hasSuffix(file, UploaderAnalysis.SERUM_SUFFIX)))
        .filter(files -> files != null && files.length > 0)
        .findFirst()
        .map(files -> Arrays.stream(files).filter(file -> fileName.equalsIgnoreCase(file.getName())).findFirst().orElseGet(() -> getLatest(files)))
        .orElse(null);
  }

  /**
   * DmdDevice uses the latest file if there are several ones.
   */
  @NonNull
  public static File getLatest(@NonNull File... files) {
    return Arrays.stream(files).max(Comparator.comparingLong(File::lastModified)).orElseThrow();
  }

  /**
   * Installs the .pal and .vni file of a .pac file, replacing the existing colorization of the table.
   *
   * @param keepOriginal true to copy the .pac file into the backups of the table
   */
  public void installPacFile(@NonNull Game game, @NonNull File pacFile, boolean keepOriginal) throws IOException {
    // nothing is replaced if the file can not be decoded
    PacFile content = PacFile.read(pacFile);
    File folder = getInstallFolder(game, UploaderAnalysis.PAC_SUFFIX);
    if (folder == null) {
      throw new IOException(ServerMessages.msg("altcolor.error.pac_plugin_disabled"));
    }

    File palFile = new File(folder, "pin2dmd." + UploaderAnalysis.PAL_SUFFIX);
    File vniFile = new File(folder, "pin2dmd." + UploaderAnalysis.VNI_SUFFIX);
    boolean shared = game.getGameFolder() == null || !de.mephisto.vpin.restclient.util.FileUtils.isStrictlyBelow(game.getGameFolder(), folder);
    if (!shared || keepOriginal) {
      backupCounterpartFolder(game, UploaderAnalysis.PAC_SUFFIX);
      backupFolder(folder, UploaderAnalysis.PAC_SUFFIX);
    }
    else if (vniFile.isFile()) {
      copyToBackups(vniFile, folder);
    }
    if (keepOriginal) {
      copyToBackups(pacFile, folder);
    }

    Files.createDirectories(folder.toPath());
    if (content.vni() != null) {
      Files.write(vniFile.toPath(), content.vni());
    }
    else {
      // it would not belong to the new palettes
      Files.deleteIfExists(vniFile.toPath());
    }
    Files.write(palFile.toPath(), content.pal());
    LOG.info("Converted \"{}\" to \"{}\"{}", pacFile.getAbsolutePath(), palFile.getAbsolutePath(), content.vni() != null ? " and " + vniFile.getName() : "");
  }

  private static void copyToBackups(@NonNull File file, @NonNull File folder) {
    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss");
    OffsetDateTime time = OffsetDateTime.now();
    File backup;
    do {
      backup = new File(folder, "backups/pin2dmd[" + time.format(formatter) + "]." + FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT));
      time = time.plusSeconds(1);
    }
    while (backup.exists());

    try {
      FileUtils.copyFile(file, backup);
      LOG.info("Copied \"{}\" to \"{}\"", file.getAbsolutePath(), backup.getAbsolutePath());
    }
    catch (IOException e) {
      LOG.error("Failed to copy \"{}\" to the backups: {}", file.getAbsolutePath(), e.getMessage(), e);
    }
  }

  /**
   * @return the error message, null if the colorization has been installed
   */
  @Nullable
  public String installAltColorFromArchive(@NonNull UploaderAnalysis analysis, Game game, File out) {
    boolean serum = containsAltColorFile(analysis, AssetType.CRZ) || containsAltColorFile(analysis, AssetType.CROMC);
    boolean vni = containsAltColorFile(analysis, AssetType.PAC) || containsAltColorFile(analysis, AssetType.PAL) || containsAltColorFile(analysis, AssetType.VNI);
    if (serum != vni) {
      backupCounterpartFolder(game, serum ? UploaderAnalysis.SERUM_SUFFIX : UploaderAnalysis.VNI_SUFFIX);
    }

    installAltColorFromArchive(analysis, game, out, AssetType.PAC, "pin2dmd.pac");
    String error = null;
    if (containsAltColorFile(analysis, AssetType.PAC) && !containsAltColorFile(analysis, AssetType.PAL)
        && folderLookupService.isVniPluginUsed(game)) {
      try {
        convertPacFile(game);
      }
      catch (IOException e) {
        LOG.error("Failed to convert the .pac file of \"{}\": {}", out.getAbsolutePath(), e.getMessage(), e);
        error = e.getMessage();
      }
    }
    installAltColorFromArchive(analysis, game, out, AssetType.PAL, "pin2dmd.pal");
    installAltColorFromArchive(analysis, game, out, AssetType.VNI, "pin2dmd.vni");

    if (game.isZenGame()) {
      String name = dofLinxService.getGameNameForAltColor(game);
      installAltColorFromArchive(analysis, game, out, AssetType.CRZ, name + "." + UploaderAnalysis.SERUM_SUFFIX);
      installAltColorFromArchive(analysis, game, out, AssetType.CROMC, name + "." + UploaderAnalysis.CROMC_SUFFIX);
    }
    else {
      String romName = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
      installAltColorFromArchive(analysis, game, out, AssetType.CRZ, romName + "." + UploaderAnalysis.SERUM_SUFFIX);
      installAltColorFromArchive(analysis, game, out, AssetType.CROMC, romName + "." + UploaderAnalysis.CROMC_SUFFIX);
    }
    convertInstalledSerumFile(game);

    setAltColorEnabled(game, true);
    return error;
  }

  private void installAltColorFromArchive(@NonNull UploaderAnalysis analysis, @NonNull Game game, @NonNull File out, @NonNull AssetType assetType, @NonNull String fileName) {
    List<String> assetFileNames = analysis.getFileNamesForAssetType(assetType);
    File gameAltColorFolder = getInstallFolder(game, FilenameUtils.getExtension(fileName));
    if (assetFileNames.isEmpty() || gameAltColorFolder == null) {
      return;
    }

    for (String assetFileName : assetFileNames) {
      //copy directly into the backups folder
      if (assetFileName.contains("[")) {
        File backupsFolder = new File(gameAltColorFolder, "backups/");
        PackageUtil.unpackTargetFile(out, new File(backupsFolder, assetFileName), assetFileName);
        continue;
      }

      backupFolder(gameAltColorFolder, FilenameUtils.getExtension(fileName));
      PackageUtil.unpackTargetFile(out, new File(gameAltColorFolder, fileName), assetFileName);
    }
  }

  public JobDescriptor installAltColorFromFile(@NonNull Game game, File out) {
    if (getAltColorFolder(game) != null) {
      String name = out.getName();
      try {
        String altColorName = "pin2dmd";
        if (game.isZenGame()) {
          altColorName = dofLinxService.getGameNameForAltColor(game);
        }

        if (UploaderAnalysis.PAC_SUFFIX.equalsIgnoreCase(FilenameUtils.getExtension(name)) && folderLookupService.isVniPluginUsed(game)) {
          installPacFile(game, out, true);
        }
        else {
          installAltColorFromFile(game, name, out, altColorName + ".pac");
        }
        installAltColorFromFile(game, name, out, altColorName + ".vni");
        installAltColorFromFile(game, name, out, altColorName + ".pal");
        if (game.isZenGame()) {
          installAltColorFromFile(game, name, out, altColorName + "." + UploaderAnalysis.SERUM_SUFFIX);
          installAltColorFromFile(game, name, out, altColorName + "." + UploaderAnalysis.CROMC_SUFFIX);
        }
        else {
          String romName = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
          installAltColorFromFile(game, name, out, romName + "." + UploaderAnalysis.SERUM_SUFFIX);
          installAltColorFromFile(game, name, out, romName + "." + UploaderAnalysis.CROMC_SUFFIX);
        }
        convertInstalledSerumFile(game);
      }
      catch (IOException e) {
        LOG.error("Failed to copy alt color file: {}", e.getMessage(), e);
        return JobDescriptorFactory.error(ServerMessages.msg("altcolor.error.copy_failed", e.getMessage()));
      }
    }
    LOG.info("Successfully imported ALT color from temp file {}", out.getAbsolutePath());
    setAltColorEnabled(game, true);
    return JobDescriptorFactory.empty();
  }

  private void installAltColorFromFile(@NonNull Game game, String name, File out, String fileName) throws IOException {
    String suffix = FilenameUtils.getExtension(fileName);
    if (suffix.equalsIgnoreCase(FilenameUtils.getExtension(name))) {
      File folder = getInstallFolder(game, suffix);
      backupCounterpartFolder(game, suffix);
      backupFolder(folder, suffix);
      File f = new File(folder, fileName);
      FileUtils.copyFile(out, f);
      LOG.info("Written ALT color file {}", f.getAbsolutePath());
    }
  }

  private static boolean containsAltColorFile(@NonNull UploaderAnalysis analysis, @NonNull AssetType assetType) {
    return analysis.getFileNamesForAssetType(assetType).stream().anyMatch(name -> !name.contains("["));
  }

  /**
   * VPX 10.8.1 keeps the Serum files (serum/&lt;rom&gt;) apart from the VNI/PAL/PAC files (vni/&lt;rom&gt;). A new
   * colorization of one kind moves the files of the other kind to their backups, like the single folder of the
   * legacy layout does, otherwise a replaced colorization would stay next to the new one.
   */
  private void backupCounterpartFolder(@NonNull Game game, @NonNull String suffix) {
    File folder = getAltColorFolder(game);
    if (folder == null || game.isZenGame()) {
      return;
    }

    // only the folders new files are written to, a shared colorization is kept for the other tables
    File serumFolder = getInstallFolder(game, UploaderAnalysis.SERUM_SUFFIX);
    File vniFolder = getInstallFolder(game, UploaderAnalysis.VNI_SUFFIX);
    if (serumFolder.equals(vniFolder)) {
      return;
    }

    backupFolder(isSerum(suffix) ? vniFolder : serumFolder, suffix);
  }

  private void backupFolder(File folder, String targetSuffix) {
    if (!folder.exists()) {
      return;
    }

    File[] existingFiles = folder.listFiles((dir, name) -> new File(dir, name).isFile());
    File backupsFolder = new File(folder, "backups/");
    backupsFolder.mkdirs();
    if (existingFiles != null) {
      DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss");
      String format = OffsetDateTime.now().format(formatter);
      for (File existingFile : existingFiles) {
        String existingSuffix = FilenameUtils.getExtension(existingFile.getName());
        if (targetSuffix.equalsIgnoreCase(UploaderAnalysis.PAL_SUFFIX) && existingSuffix.equalsIgnoreCase(UploaderAnalysis.VNI_SUFFIX)) {
          continue;
        }
        if (targetSuffix.equalsIgnoreCase(UploaderAnalysis.VNI_SUFFIX) && existingSuffix.equalsIgnoreCase(UploaderAnalysis.PAL_SUFFIX)) {
          continue;
        }

        try {
          String name = existingFile.getName();
          File backup = new File(backupsFolder, FilenameUtils.getBaseName(name) + "[" + format + "]." + FilenameUtils.getExtension(name));
          while (backup.exists()) {
            Thread.sleep(1000);
            format = OffsetDateTime.now().format(formatter);
            backup = new File(backupsFolder, FilenameUtils.getBaseName(name) + "[" + format + "]." + FilenameUtils.getExtension(name));
          }
          FileUtils.copyFile(existingFile, backup);
          LOG.info("Created backup ALTColor backup file \"{}\"", backup.getAbsolutePath());
          if (!existingFile.delete()) {
            LOG.error("Failed to delete existing ALTColor file \"{}\"", existingFile.getAbsolutePath());
          }
        }
        catch (Exception e) {
          LOG.error("Failed to backup ALTColor file \"{}\": {}", existingFile.getAbsolutePath(), e.getMessage(), e);
        }
      }
    }

  }

  /**
   * Restores a backup to the folder new files are installed to, the backup may be in another folder, e.g. the shared one.
   *
   * @return false if the backup was not found or could not be restored
   */
  public boolean restore(Game game, String filename) {
    File backupFile = findBackup(game, filename);
    if (backupFile == null || !filename.contains("[")) {
      LOG.error("Failed to restore ALT color backup \"{}\" of {}, no such backup found.", filename, game);
      return false;
    }

    try {
      String suffix = FilenameUtils.getExtension(filename);
      if (UploaderAnalysis.PAC_SUFFIX.equalsIgnoreCase(suffix) && folderLookupService.isVniPluginUsed(game)) {
        installPacFile(game, backupFile, false);
        return true;
      }
      File folder = getInstallFolder(game, suffix);
      backupCounterpartFolder(game, suffix);
      backupFolder(folder, suffix);

      String name = filename.substring(0, filename.indexOf("["));
      if (isSerum(suffix) && !game.isZenGame() && !StringUtils.isEmpty(getRomName(game)) && folderLookupService.isColorizationPluginUsed(game)) {
        name = getRomName(game);
      }
      File target = new File(folder, name + "." + suffix);
      FileUtils.copyFile(backupFile, target);
      LOG.info("Restored backup {} to {}", backupFile.getAbsolutePath(), target.getAbsolutePath());
      convertInstalledSerumFile(game);
      return true;
    }
    catch (Exception e) {
      LOG.error("ALT color backup restore failed: {}", e.getMessage(), e);
      return false;
    }
  }

  public boolean deleteBackup(Game game, String filename) {
    File file = findBackup(game, filename);
    if (file != null && file.delete()) {
      LOG.info("Deleted ALT color file {}", file.getAbsolutePath());
      gameLifecycleService.notifyGameAssetsChanged(AssetType.ALT_COLOR, file.getParentFile().getParentFile().getName());
      return true;
    }
    return false;
  }

  @Nullable
  private File findBackup(@NonNull Game game, @NonNull String filename) {
    return getAltColorFolders(game).stream()
        .map(folder -> new File(folder, "backups"))
        .map(backups -> new File(backups, filename))
        .filter(file -> file.isFile() && de.mephisto.vpin.restclient.util.FileUtils.isStrictlyBelow(file.getParentFile(), file))
        .findFirst().orElse(null);
  }

  @Override
  public void afterPropertiesSet() {
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
