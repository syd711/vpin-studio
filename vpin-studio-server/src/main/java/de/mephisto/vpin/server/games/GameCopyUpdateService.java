package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.vpmu.RomFileCopy;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.games.descriptors.TableUpdateResult;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.directb2s.BackglassDisplaysFile;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.puppack.PupDmdService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Brings the copy of a table at another VPX emulator up to date, if the original has been changed since: only missing
 * files and files that are older than the ones of the original are copied. Files the user or VPX changes for the copy are
 * never touched: settings (.ini), highscores (NVRAM, .cfg, user files, VPReg), the .info and .nix files, the DMD position
 * of the PUP pack.
 */
@Service
public class GameCopyUpdateService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * Copied files keep their date, but FAT drives only store even seconds.
   */
  static final long TOLERANCE_MILLIS = 2000;
  private static final String TEMP_SUFFIX = ".studio-copy";

  @Autowired
  private GameService gameService;

  @Autowired
  private GameMoveCopyService gameMoveCopyService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private PupDmdService pupDmdService;

  @Autowired
  private DMDService dmdService;

  @Autowired
  private MusicService musicService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  private interface UpdateStep {
    void run() throws Exception;
  }

  public TableUpdateResult update(@NonNull MoveCopyDescriptor descriptor) throws Exception {
    Game original = gameService.getGame(descriptor.getGameId());
    GameEmulator targetEmulator = emulatorService.getGameEmulator(descriptor.getTargetEmulatorId());
    if (original == null || targetEmulator == null) {
      throw new Exception("No game or emulator found for the ids " + descriptor.getGameId() + " and " + descriptor.getTargetEmulatorId());
    }
    SubfolderNaming naming = descriptor.getSubfolderNaming() != null ? descriptor.getSubfolderNaming() : SubfolderNaming.TABLE_NAME;
    Game found = gameMoveCopyService.findCopy(original, targetEmulator, naming);
    if (found == null || found.getId() == original.getId()) {
      throw new Exception("No copy of \"" + original.getGameDisplayName() + "\" found at \"" + targetEmulator.getName() + "\".");
    }
    vpxSettingsService.enablePlugins(targetEmulator, descriptor.getEnablePlugins());

    TableUpdateResult result = new TableUpdateResult();
    Updater updater = new Updater(found.getGameFolder(), result);
    //without the table the other files are pointless
    boolean tableUpdated = updater.file(original.getGameFile(), found.getGameFile());
    boolean scriptUpdated = updater.file(original.getVBSFile(), found.getVBSFile());
    if (tableUpdated && !scriptUpdated && found.getVBSFile().isFile()) {
      //VPX runs this script instead of the one of the new table file
      updater.kept(found.getVBSFile());
    }
    //the script decides which music and PUP pack the table uses
    Game copy = tableUpdated || scriptUpdated ? gameService.scanGame(found.getId(), true) : found;

    List<Exception> errors = new ArrayList<>();
    boolean backglassUpdated = run(errors, updater, AssetType.DIRECTB2S, copy, () -> updateBackglass(original, copy, updater));
    boolean pupPackUpdated = run(errors, updater, AssetType.PUP_PACK, copy, () -> updatePupPack(original, copy, updater));
    run(errors, updater, AssetType.MUSIC, copy, () -> updateMusic(original, copy, updater));
    run(errors, updater, AssetType.DMD_PACK, copy, () -> updater.folder(dmdService.getDmdFolder(original), dmdService.getDmdFolder(copy)));
    if (!descriptor.isSkipVPinMAMEFiles()) {
      run(errors, updater, AssetType.ROM, copy, () -> updateRom(original, copy, updater));
      run(errors, updater, AssetType.ALT_SOUND, copy, () ->
          updater.folder(altSoundService.getAltSoundFolder(original), altSoundService.getAltSoundInstallFolder(copy)));
      run(errors, updater, AssetType.ALT_COLOR, copy, () -> updateAltColor(original, copy, updater));
    }

    if (tableUpdated) {
      if (StringUtils.isNotEmpty(original.getExtTableId())) {
        gameService.vpsLink(copy.getId(), original.getExtTableId(), original.getExtTableVersionId());
      }
      TableDetails details = gameMediaService.getTableDetails(original.getId());
      if (details != null && !StringUtils.isEmpty(details.getGameVersion())) {
        gameMediaService.fixGameVersion(copy.getId(), details.getGameVersion(), true);
      }
      frontendService.updateTableFileUpdated(copy.getId());
    }
    if (backglassUpdated) {
      if (backglassService.isPluginDmd(copy) && copy.getDirectB2SFile().isFile()) {
        backglassService.placeScoreViewDmd(targetEmulator.getId(), BackglassNamingHelper.getRelativeBackglassFileName(copy), copy);
      }
      backglassService.getDirectB2SAndVersions(copy);
    }
    if (pupPackUpdated) {
      pupDmdService.writeDmdPosition(original, copy);
    }
    if (!result.getUpdatedFiles().isEmpty()) {
      gameService.reload(copy.getId());
    }
    LOG.info("Updated the copy of \"{}\" at \"{}\": {} file(s) copied, {} newer file(s) kept {}", original.getGameDisplayName(), targetEmulator.getName(),
        result.getUpdatedFiles().size(), result.getKeptFiles().size(), result.getKeptFiles());
    if (!errors.isEmpty()) {
      throw errors.getFirst();
    }
    return result;
  }

  /**
   * @return true if the step has copied something, also if it failed afterwards
   */
  private boolean run(@NonNull List<Exception> errors, @NonNull Updater updater, @NonNull AssetType assetType, @NonNull Game copy, @NonNull UpdateStep step) {
    int count = updater.result.getUpdatedFiles().size();
    try {
      step.run();
    }
    catch (Exception e) {
      LOG.error("Failed to update the {} of \"{}\": {}", assetType, copy.getGameDisplayName(), e.getMessage(), e);
      errors.add(e);
    }
    boolean changed = updater.result.getUpdatedFiles().size() > count;
    if (changed) {
      gameLifecycleService.notifyGameAssetsChanged(copy.getId(), assetType, null);
    }
    return changed;
  }

  private void updateBackglass(@NonNull Game original, @NonNull Game copy, @NonNull Updater updater) throws IOException {
    File source = original.getDirectB2SFile();
    if (source == null || !source.isFile()) {
      return;
    }
    String baseName = FilenameUtils.getBaseName(copy.getGameFile().getName());
    File target = new File(copy.getGameFolder(), baseName + "." + FilenameUtils.getExtension(source.getName()));
    //a backglass of another type must not get a second active one
    if (!target.isFile() && BackglassNamingHelper.findExistingBackglassFileName(copy.getGameFolder(), baseName) != null) {
      return;
    }
    if (updater.file(source, target)) {
      BackglassDisplaysFile.copied(source, target);
    }
  }

  private void updatePupPack(@NonNull Game original, @NonNull Game copy, @NonNull Updater updater) throws IOException {
    PupPack pupPack = pupPacksService.getPupPack(original);
    if (pupPack != null && pupPack.getPupPackFolder() != null) {
      updater.folder(pupPack.getPupPackFolder(), new File(new File(copy.getGameFolder(), "pupvideos"), pupPack.getPupPackFolder().getName()), PupDmdService.DISPLAYS_PUP);
    }
  }

  private void updateMusic(@NonNull Game original, @NonNull Game copy, @NonNull Updater updater) throws IOException {
    List<File> files = musicService.getMp3Files(original);
    File source = folderLookupService.getGameMusicFolder(original);
    File targetRoot = folderLookupService.getMusicFolder(copy);
    File target = targetRoot != null ? folderLookupService.getGameMusicFolder(copy, targetRoot) : null;
    if (source != null && target != null) {
      for (File file : files) {
        updater.file(file, new File(target, source.toPath().relativize(file.toPath()).toString()));
      }
    }
  }

  private void updateRom(@NonNull Game original, @NonNull Game copy, @NonNull Updater updater) throws IOException {
    File source = folderLookupService.getRomFile(original);
    File targetFolder = folderLookupService.getRomFolder(copy);
    if (source == null || !source.isFile() || targetFolder == null) {
      return;
    }
    List<File> files = new ArrayList<>(vPinMameService.getParentRomFiles(source));
    files.add(source);
    File godotOverride = RomFileCopy.findGodotOverride(source);
    if (godotOverride != null) {
      files.add(godotOverride);
    }
    for (File file : files) {
      updater.file(file, new File(targetFolder, file.getName()));
    }
  }

  /**
   * The colorization may have been converted for the copy, so its files can not be compared one by one.
   */
  private void updateAltColor(@NonNull Game original, @NonNull Game copy, @NonNull Updater updater) {
    long source = getLastModified(altColorService.getAltColorFolders(original));
    long target = getLastModified(altColorService.getAltColorFolders(copy));
    if (source > target + TOLERANCE_MILLIS) {
      altColorService.copyAltColor(original, copy);
      updater.result.getUpdatedFiles().add(AssetType.ALT_COLOR.name());
    }
  }

  private static long getLastModified(@NonNull List<File> folders) {
    return folders.stream().map(folder -> folder.listFiles(File::isFile)).filter(files -> files != null)
        .flatMap(Arrays::stream).mapToLong(File::lastModified).max().orElse(0);
  }

  static final class Updater {
    private final Path root;
    private final TableUpdateResult result;

    Updater(@NonNull File root, @NonNull TableUpdateResult result) {
      this.root = root.toPath().toAbsolutePath().normalize();
      this.result = result;
    }

    /**
     * @return true if the file has been copied
     */
    boolean file(@Nullable File source, @Nullable File target) throws IOException {
      if (source == null || target == null || !source.isFile() || source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
        return false;
      }
      if (target.exists()) {
        long difference = source.lastModified() - target.lastModified();
        if (difference < -TOLERANCE_MILLIS) {
          kept(target);
        }
        if (difference <= TOLERANCE_MILLIS) {
          return false;
        }
      }
      //an aborted copy must not replace a working file
      File temp = new File(target.getParentFile(), target.getName() + TEMP_SUFFIX);
      try {
        org.apache.commons.io.FileUtils.copyFile(source, temp);
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      finally {
        Files.deleteIfExists(temp.toPath());
      }
      LOG.info("Updated \"{}\" with \"{}\"", target.getAbsolutePath(), source.getAbsolutePath());
      result.getUpdatedFiles().add(toName(target));
      return true;
    }

    void folder(@Nullable File source, @Nullable File target, @NonNull String... skippedNames) throws IOException {
      if (source == null || target == null || !source.isDirectory() || source.getAbsoluteFile().equals(target.getAbsoluteFile())) {
        return;
      }
      List<Path> files;
      try (Stream<Path> paths = Files.walk(source.toPath())) {
        files = paths.filter(Files::isRegularFile).toList();
      }
      for (Path file : files) {
        if (Arrays.stream(skippedNames).noneMatch(file.getFileName().toString()::equalsIgnoreCase)) {
          file(file.toFile(), target.toPath().resolve(source.toPath().relativize(file)).toFile());
        }
      }
    }

    void kept(@NonNull File target) {
      String name = toName(target);
      if (!result.getKeptFiles().contains(name)) {
        result.getKeptFiles().add(name);
      }
    }

    private String toName(@NonNull File file) {
      Path path = file.toPath().toAbsolutePath().normalize();
      return path.startsWith(root) ? root.relativize(path).toString() : path.toString();
    }
  }
}
