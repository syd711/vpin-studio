package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.altsound.AltSoundEntry;
import de.mephisto.vpin.restclient.altsound.AltSoundFormats;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobDescriptorFactory;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.validation.GameValidationCode;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.server.converter.AudioExtractor;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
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
import java.io.FilenameFilter;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ID,CHANNEL,DUCK,GAIN,LOOP,STOP,NAME,FNAME,GROUP,SHAKER,SERIAL,PRELOAD,STOPCMD
 * 0x0002,0,100,85,100,0,"normal_prelaunch","0x0002-normal_prelaunch.ogg",1,,,0,
 */
@Service
public class AltSoundService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private AltSoundBackupService altSoundBackupService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private FolderLookupService folderLookupService;

  /**
   * Audio formats that can be played by the JavaFX media player, everything else is transcoded to mp3.
   */
  private static final List<String> PLAYABLE_FORMATS = Arrays.asList("mp3", "wav", "aif", "aiff", "m4a", "aac");

  private final Map<String, AltSound> altSoundFolder2AltSound = new ConcurrentHashMap<>();

  private final Map<File, CsvCheck> csvChecks = new ConcurrentHashMap<>();

  /**
   * The check of a CSV file, valid as long as the file is not changed.
   */
  private record CsvCheck(long lastModified, long length, AltSoundCsvValidator.@Nullable Result result) {
  }

  public boolean isAltSoundAvailable(@NonNull Game game) {
    File altSoundFolder = getAltSoundFolder(game);
    if (altSoundFolder != null) {
      String altSoundKey = altSoundFolder.getAbsolutePath().toLowerCase();

      // auto discovery of non previously detected altSound
      if (!altSoundFolder2AltSound.containsKey(altSoundKey)) {
        AltSound altSound = AltSoundLoaderFactory.create(altSoundFolder);
        if (altSound != null) {
          altSoundFolder2AltSound.put(altSoundKey, altSound);
        }
      }
      return altSoundFolder2AltSound.get(altSoundKey) != null;
    }
    return false;
  }

  @Nullable
  public File getAltSoundFolder(@NonNull Game game) {
    if (!StringUtils.isEmpty(game.getRomAlias())) {
      return folderLookupService.getAltSoundFolder(game, game.getRomAlias());
    }
    if (!StringUtils.isEmpty(game.getRom())) {
      return folderLookupService.getAltSoundFolder(game, game.getRom());
    }
    return null;
  }

  /**
   * The folder new packs are installed to, which can differ from the folder of an existing pack.
   */
  @Nullable
  public File getAltSoundInstallFolder(@NonNull Game game) {
    String folderName = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
    return !StringUtils.isEmpty(folderName) ? folderLookupService.getAltSoundInstallFolder(game, folderName) : null;
  }

  public boolean delete(@NonNull Game game) {
    File folder = getAltSoundFolder(game);
    if (folder != null && folder.exists()) {
      // the folder name is derived from the ROM name, it must never resolve to the altsound folder itself or anything above
      String folderName = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
      File altSoundRoot = folderLookupService.getAltSoundRootFolder(game, folderName);
      if (!FileUtils.isStrictlyBelow(altSoundRoot, folder)) {
        LOG.error("Refusing to delete ALTSound folder \"{}\", it is not a subfolder of \"{}\"", folder.getAbsolutePath(), altSoundRoot.getAbsolutePath());
        return false;
      }
      altSoundFolder2AltSound.remove(folder.getAbsolutePath().toLowerCase());
      LOG.info("Deleting ALTSound folder {}", folder.getAbsolutePath());
      if (SystemUtil.deleteFileOrFolder(folder)) {
        return clearCache();
      }
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_SOUND, game.getRom());
      return false;
    }
    return true;
  }

  @Nullable
  public AltSound getAltSound(@NonNull Game game) {
    if (isAltSoundAvailable(game)) {
      File altSoundFolder = getAltSoundFolder(game);
      if (altSoundFolder != null) {
        String altSoundKey = altSoundFolder.getAbsolutePath().toLowerCase();
        AltSound altSound = altSoundFolder2AltSound.get(altSoundKey);
        altSound.setFolder(altSoundFolder.getAbsolutePath());
        altSound = AltSoundLoaderFactory.load(altSound);
        return altSound;
      }
    }
    return null;
  }

  /**
   * Checks the lines of the CSV file of the package.
   *
   * @return the options of the validation {@link GameValidationCode#CODE_ALT_SOUND_INVALID_ROWS}, empty if all lines are valid
   */
  @NonNull
  public List<String> getInvalidRowOptions(@NonNull Game game) {
    File folder = getAltSoundFolder(game);
    if (folder == null) {
      return List.of();
    }
    try {
      File csv = AltSoundCsvValidator.getCsvFile(folder);
      if (csv == null) {
        return List.of();
      }
      CsvCheck check = csvChecks.get(csv);
      if (check == null || check.lastModified() != csv.lastModified() || check.length() != csv.length()) {
        check = new CsvCheck(csv.lastModified(), csv.length(), AltSoundCsvValidator.validate(csv));
        csvChecks.put(csv, check);
      }
      AltSoundCsvValidator.Result result = check.result();
      return result == null ? List.of()
          : List.of(result.issue().name(), result.fileName(), String.valueOf(result.line()), StringUtils.abbreviate(result.content(), 120), String.valueOf(result.count()));
    }
    catch (IOException e) {
      LOG.warn("Failed to check the ALT sound CSV file of {}: {}", folder.getAbsolutePath(), e.getMessage());
      return List.of();
    }
  }

  /**
   * Removes the lines of the CSV file that VPX can not read. The original file is kept as .bak file.
   */
  public void removeInvalidRows(@NonNull Game game) throws IOException {
    File folder = getAltSoundFolder(game);
    File csv = folder != null ? AltSoundCsvValidator.getCsvFile(folder) : null;
    if (csv == null || AltSoundCsvValidator.validate(csv) == null) {
      return;
    }
    byte[] content = AltSoundCsvValidator.removeInvalidLines(csv);
    if (content == null) {
      throw new IOException(ServerMessages.msg("altsound.error.no_valid_lines", csv.getName()));
    }

    // an existing backup is the original of the package, which can be another version of the file
    File backup = new File(folder, csv.getName() + ".bak");
    if (!backup.exists() || Files.mismatch(csv.toPath(), backup.toPath()) != -1) {
      backup = FileUtils.uniqueFile(backup);
      Files.copy(csv.toPath(), backup.toPath());
    }
    File temp = new File(folder, csv.getName() + ".tmp");
    try {
      Files.write(temp.toPath(), content);
      Files.move(temp.toPath(), csv.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    finally {
      Files.deleteIfExists(temp.toPath());
    }
    LOG.info("Removed the invalid lines of \"{}\", the original is \"{}\"", csv.getAbsolutePath(), backup.getName());
    csvChecks.remove(csv);
    createAltSound(folder);
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_SOUND, game.getRom());
  }

  public boolean save(@NonNull Game game, @NonNull AltSound altSound) throws Exception {
    File altSoundFolder = getAltSoundFolder(game);
    if (altSoundFolder != null) {
      altSoundBackupService.synchronizeBackup(altSoundFolder);
      if (game.isAltSoundAvailable()) {
        if (AltSoundFormats.gsound.equals(altSound.getFormat())) {
          new AltSound2Writer(altSoundFolder).write(altSound);
        }
        else {
          new AltSoundWriter(altSoundFolder).write(altSound);
        }
        createAltSound(new File(altSound.getFolder()));
        gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_SOUND, game.getRom());
        return true;
      }
    }
    return false;
  }

  /**
   * Renames an audio file of the ALT sound package and updates all CSV entries referencing it.
   * The file extension must not change, the ALT sound processor relies on it.
   *
   * @param filename    the current filename as stored in the CSV, relative to the ALT sound folder
   * @param newFilename the new filename, relative to the ALT sound folder
   */
  public void renameAudioFile(@NonNull Game game, @NonNull String filename, @NonNull String newFilename) throws Exception {
    File altSoundFolder = getAltSoundFolder(game);
    if (altSoundFolder == null || !altSoundFolder.exists()) {
      throw new IllegalStateException("No ALT sound folder found for \"" + game.getGameDisplayName() + "\".");
    }

    File audioFile = resolveAudioFile(altSoundFolder, filename);
    File target = resolveAudioFile(altSoundFolder, newFilename);
    if (!audioFile.isFile()) {
      throw new IllegalArgumentException("The audio file \"" + filename + "\" does not exist.");
    }
    if (!FilenameUtils.getExtension(audioFile.getName()).equalsIgnoreCase(FilenameUtils.getExtension(target.getName()))) {
      throw new IllegalArgumentException("The file extension of \"" + filename + "\" must not be changed.");
    }
    // case-only renames point to the same file on Windows
    boolean sameFile = audioFile.getCanonicalPath().equalsIgnoreCase(target.getCanonicalPath());
    if (target.exists() && !sameFile) {
      throw new IllegalArgumentException("The audio file \"" + newFilename + "\" already exists.");
    }

    AltSound altSound = AltSoundLoaderFactory.load(altSoundFolder);
    if (altSound.getEntries().isEmpty()) {
      throw new IllegalStateException("Failed to read the ALT sound CSV of \"" + game.getGameDisplayName() + "\".");
    }

    altSoundBackupService.synchronizeBackup(altSoundFolder);
    Files.move(audioFile.toPath(), target.toPath());
    LOG.info("Renamed ALT sound file \"{}\" to \"{}\"", audioFile.getAbsolutePath(), target.getName());

    try {
      for (AltSoundEntry entry : altSound.getEntries()) {
        if (filename.equalsIgnoreCase(entry.getFilename())) {
          entry.setFilename(newFilename);
        }
      }
      // only the CSV is updated here, the ini settings may contain unsaved changes of the client
      boolean gSound = AltSoundFormats.gsound.equals(altSound.getFormat());
      File csvFile = new File(altSoundFolder, gSound ? "g-sound.csv" : "altsound.csv");
      org.apache.commons.io.FileUtils.writeStringToFile(csvFile, gSound ? altSound.toGSoundCSV() : altSound.toCSV(), StandardCharsets.UTF_8);
    }
    catch (Exception e) {
      // keep the CSV and the audio files in sync
      Files.move(target.toPath(), audioFile.toPath());
      throw e;
    }

    createAltSound(altSoundFolder);
    gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_SOUND, game.getRom());
  }

  @NonNull
  private static File resolveAudioFile(@NonNull File altSoundFolder, @NonNull String filename) throws IOException {
    File file = new File(altSoundFolder, filename.replace("\\", "/"));
    if (StringUtils.isBlank(FilenameUtils.getBaseName(file.getName()))
        || !file.getCanonicalPath().startsWith(altSoundFolder.getCanonicalPath() + File.separator)) {
      throw new IllegalArgumentException("Invalid ALT sound filename \"" + filename + "\".");
    }
    return file;
  }

  public void setAltSoundEnabled(@NonNull String rom, boolean b) {
    if (!StringUtils.isEmpty(rom)) {
      VPinMameOptions options = vPinMameService.getOptions(rom);
      options.setSoundMode(b ? 1 : 0);
      vPinMameService.saveOptions(options);
    }
  }

  public int getAltSoundMode(@NonNull Game game) {
    if (!StringUtils.isEmpty(game.getRom())) {
      VPinMameOptions options = vPinMameService.getOptions(game.getRom());
      return options.getSoundMode();
    }
    return -1;
  }

  public JobDescriptor installAltSound(@NonNull Game game, @NonNull String rom, @NonNull File archive, @Nullable String archivePath) {
    // must match getAltSoundInstallFolder(Game): the folder is named after the alias, while the ROM keeps the VPinMAME options
    String folderName = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : rom;
    File altSoundFolder = folderLookupService.getAltSoundInstallFolder(game, folderName);
    if (!altSoundFolder.exists() && !altSoundFolder.mkdirs()) {
      return JobDescriptorFactory.error(ServerMessages.msg("altsound.error.create_folder", altSoundFolder.getAbsolutePath()));
    }

    LOG.info("Extracting ALT sound to {}", altSoundFolder.getAbsolutePath());

    PackageUtil.unpackTargetFolder(archive, altSoundFolder, archivePath, Arrays.asList(".ogg", ".mp3", ".wav", ".flac", ".csv", ".ini"), null);
    setAltSoundEnabled(rom, true);
    clearCache();
    return JobDescriptorFactory.empty();
  }

  public boolean restore(Game game) {
    if (game != null) {
      File altSoundFolder = getAltSoundFolder(game);
      if (altSoundFolder != null) {
        this.altSoundBackupService.restore(altSoundFolder);
        gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.ALT_SOUND, game.getRom());
        return true;
      }
    }
    return false;
  }

  public boolean clearCache() {
    long start = System.currentTimeMillis();
    this.altSoundFolder2AltSound.clear();

    List<GameEmulator> vpxGameEmulators = emulatorService.getVpxGameEmulators();
    //folderLookupService.getAltSoundFolders(vpxGameEmulators).forEach(altSoundDir -> createAltSound(altSoundDir));

    for (GameEmulator emulator : vpxGameEmulators) {
      File altSoundFolder = new File(emulator.getMameFolder(), "altsound/");
      if (altSoundFolder.exists()) {
        File[] altSoundBundles = altSoundFolder.listFiles(new FilenameFilter() {
          @Override
          public boolean accept(File dir, String name) {
            return new File(dir, name).isDirectory();
          }
        });
        if (altSoundBundles != null) {
          for (File altSoundDir : altSoundBundles) {
            createAltSound(altSoundDir);
          }
        }
      }
    }
    LOG.info("Clearing cache of {} ALTSounds finished, took {}ms.", altSoundFolder2AltSound.size(), System.currentTimeMillis() - start);
    return true;
  }

  private void createAltSound(@Nullable File altSoundDir) {
    if (altSoundDir != null) {
      AltSound altSound = AltSoundLoaderFactory.create(altSoundDir);
      if (altSound != null) {
        altSoundFolder2AltSound.put(altSoundDir.getAbsolutePath().toLowerCase(), altSound);
      }
      else {
        LOG.warn("Skipped caching ALT sound '{}'", altSoundDir.getName());
      }
    }
  }

  /**
   * Returns the given ALT sound sample in a format playable by the JavaFX media player.
   * Unsupported formats like ogg are transcoded to mp3 into a temp cache folder.
   *
   * @param filename the filename as stored in the ALT sound csv, relative to the ALT sound folder
   */
  @Nullable
  public File getPlayableAudioFile(@NonNull Game game, @NonNull String filename) throws Exception {
    File altSoundFolder = getAltSoundFolder(game);
    if (altSoundFolder == null) {
      return null;
    }

    File audioFile = resolveAudioFile(altSoundFolder, filename);
    if (!audioFile.isFile()) {
      return null;
    }

    String extension = FilenameUtils.getExtension(audioFile.getName()).toLowerCase();
    if (PLAYABLE_FORMATS.contains(extension)) {
      return audioFile;
    }

    File cacheFolder = new File(System.getProperty("java.io.tmpdir"), "vpin-studio-altsound");
    if (!cacheFolder.exists() && !cacheFolder.mkdirs()) {
      throw new IOException("Failed to create ALT sound cache folder " + cacheFolder.getAbsolutePath());
    }
    String key = Integer.toHexString(audioFile.getAbsolutePath().toLowerCase().hashCode()) + "_" + audioFile.lastModified();
    File mp3File = new File(cacheFolder, key + ".mp3");
    synchronized (this) {
      if (!mp3File.exists()) {
        AudioExtractor.extractMp3(audioFile, mp3File);
      }
    }
    return mp3File;
  }

  @Override
  public void afterPropertiesSet() {
    new Thread(() -> {
      Thread.currentThread().setName("ALTSound Loader");
      clearCache();
    }).start();
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
