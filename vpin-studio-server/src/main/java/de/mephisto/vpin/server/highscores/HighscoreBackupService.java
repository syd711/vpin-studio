package de.mephisto.vpin.server.highscores;

import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.restclient.highscores.HighscoreBackup;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.ZipUtil;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegFile;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipOutputStream;

@Service
public class HighscoreBackupService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreBackupService.class);

  public static final String FILE_SUFFIX = "hsbckp";
  public static final String DESCRIPTOR_JSON = "descriptor.json";
  public static final String VPREG_STG_JSON = "vpreg-stg.json";

  private static final DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss");

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private HighscoreResolver highscoreResolver;

  @Autowired
  private SystemService systemService;

  @Autowired
  private VPRegService vpRegService;

  @Autowired
  private FolderLookupService folderLookupService;

  public boolean delete(@NonNull Game game, String filename) {
    File folder = getBackupFolder(game);
    File archive = new File(folder, filename);
    if (archive.exists() && !archive.delete()) {
      throw new UnsupportedOperationException("Failed to delete " + archive.getAbsolutePath());
    }
    LOG.info("Deleted {}", archive.getAbsolutePath());
    return true;
  }

  public List<HighscoreBackup> getBackups(@NonNull Game game) {
    List<HighscoreBackup> result = new ArrayList<>();
    File folder = getBackupFolder(game);

    if (folder.exists()) {
      File[] files = folder.listFiles((dir, name) -> name.endsWith("." + FILE_SUFFIX));
      if (files != null) {
        for (File file : files) {
          HighscoreBackup highscoreBackup = readBackupFile(file);
          if (highscoreBackup != null) {
            result.add(highscoreBackup);
          }
        }
      }
    }

    result.sort(Comparator.comparing(HighscoreBackup::getCreationDate));
    Collections.reverse(result);
    return result;
  }

  @Nullable
  public File backup(Game game) {
    if (game.isVpxGame()) {
      String rom = game.getRom();
      if (StringUtils.isEmpty(rom)) {
        rom = game.getTableName();
      }
      if (!StringUtils.isEmpty(rom)) {
        File folder = new File(systemService.getBackupFolder(), rom);
        return writeBackupFile(game, folder);
      }
    }
    else if (game.isFpGame()) {
      String gameName = game.getGameName();
      File folder = new File(systemService.getBackupFolder(), gameName);
      return writeBackupFile(game, folder);
    }
    return null;
  }

  public boolean restore(@NonNull Game game, @NonNull List<Game> games, @NonNull String filename) {
    File backupFolder = getBackupFolder(game);
    File backupFile = new File(backupFolder, filename);
    boolean result = restoreBackupFile(game, game.getEmulator(), backupFile);
    if (result) {
      highscoreService.setPauseHighscoreEvents(true);
      for (Game allRomGames : games) {
        highscoreService.scanScore(allRomGames, EventOrigin.USER_INITIATED);
      }
      highscoreService.setPauseHighscoreEvents(false);
    }
    return result;
  }


  //--------------------------------------
  public HighscoreBackup readBackupFile(@NonNull File archiveFile) {
    try {

      JsonMapper objectMapper = JsonMapper.builder()
          .enable(SerializationFeature.INDENT_OUTPUT)
          .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
          .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
          .build();

      String json = ZipUtil.readZipFile(archiveFile, DESCRIPTOR_JSON);

      return objectMapper.readValue(json, HighscoreBackup.class);
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", archiveFile.getAbsolutePath(), e.getMessage(), e);
    }
    return null;
  }

  private File writeDescriptorJson(Game game, File folder, Highscore highscore, String filename) throws IOException {
    JsonMapper objectMapper = JsonMapper.builder()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .build();

    HighscoreBackup backup = new HighscoreBackup();
    backup.setCreationDate(OffsetDateTime.now());
    backup.setHighscoreType(game.getHighscoreType());
    backup.setRaw(highscore.getRaw());
    backup.setFilename(filename);

    String rom = game.getRom();
    if (StringUtils.isEmpty(rom)) {
      rom = game.getTableName();
    }
    backup.setRom(rom);
    backup.setHighscoreFilename(new File(highscore.getFilename()).getName());

    if (!folder.exists() && !folder.mkdirs()) {
      LOG.error("Failed to create {}", folder.getAbsolutePath());
    }

    File descriptorFile = new File(folder, DESCRIPTOR_JSON);
    if (descriptorFile.exists() && !descriptorFile.delete()) {
      LOG.error("Failed to delete existing backup descriptor file {}", descriptorFile.getAbsolutePath());
    }

    String json = objectMapper.writeValueAsString(backup);
    Files.write(descriptorFile.toPath(), json.getBytes());
    LOG.info("Written temporary highscore export descriptor file {}", descriptorFile.getAbsolutePath());
    return descriptorFile;
  }

  private boolean writeHighscoreBackup(Game game, GameEmulator emulator, Highscore highscore, File
      romBackupFolder, File tempFile, String filename) {
    boolean highscoreWritten = false;

    try (FileOutputStream fos = new FileOutputStream(tempFile);
         ZipOutputStream zipOut = new ZipOutputStream(fos)) {

      File descriptorJsonFile = writeDescriptorJson(game, romBackupFolder, highscore, filename);

      ZipUtil.zipFile(descriptorJsonFile, descriptorJsonFile.getName(), zipOut);

      //store highscore
      //zip EM file
      File highscoreTextFile = folderLookupService.getHighscoreTextFile(game);
      if (highscoreTextFile != null && highscoreTextFile.exists()) {
        ZipUtil.zipFile(highscoreTextFile, highscoreTextFile.getName(), zipOut);
        highscoreWritten = true;
      }

      //zip the file the highscore was read from if it is another one: the _glf.ini next to the table or a text file with
      //the name of the scoring database. The restore looks for this name.
      if (HighscoreType.Ini.equals(game.getHighscoreType()) || HighscoreType.EM.equals(game.getHighscoreType())) {
        File highscoreFile = new File(highscore.getFilename());
        boolean zipped = highscoreTextFile != null && highscoreTextFile.exists() && highscoreTextFile.getName().equalsIgnoreCase(highscoreFile.getName());
        if (!zipped && highscoreFile.isFile()) {
          ZipUtil.zipFile(highscoreFile, highscoreFile.getName(), zipOut);
          highscoreWritten = true;
        }
      }

      //zip nvram file
      File nvRamFile = highscoreResolver.getNvRamFile(game);
      if (nvRamFile != null && nvRamFile.exists()) {
        ZipUtil.zipFile(nvRamFile, nvRamFile.getName(), zipOut);
        highscoreWritten = true;
      }

      //zip fpRam file
      File fpRamFile = highscoreResolver.getFpRamFile(game);
      if (fpRamFile != null && fpRamFile.exists()) {
        ZipUtil.zipFile(fpRamFile, fpRamFile.getName(), zipOut);
        highscoreWritten = true;
      }

      //write VPReg.stg data
      if (HighscoreType.VPReg.equals(game.getHighscoreType())) {
        String gameData = vpRegService.getVPRegJson(game);
        if (gameData != null) {
          File regBackupTemp = File.createTempFile("vpreg-stg", "json");
          regBackupTemp.deleteOnExit();
          Files.write(regBackupTemp.toPath(), gameData.getBytes());
          ZipUtil.zipFile(regBackupTemp, VPRegFile.ARCHIVE_FILENAME, zipOut);
          if (!regBackupTemp.delete()) {
            throw new UnsupportedEncodingException("Failed to delete " + regBackupTemp.getAbsolutePath());
          }
          highscoreWritten = true;
        }
      }

      if (!descriptorJsonFile.delete()) {
        throw new UnsupportedEncodingException("Failed to delete " + descriptorJsonFile.getAbsolutePath());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to create highscore archive file: {}", e.getMessage(), e);
    }
    return highscoreWritten;
  }

  @Nullable
  public File writeBackupFile(@NonNull Game game, @NonNull File romBasedBackupFolder) {
    Optional<Highscore> hs = highscoreService.getHighscore(game, true, EventOrigin.USER_INITIATED);
    if (hs.isPresent()) {

      String filename = dateFormatter.format(OffsetDateTime.now());
      filename = filename + "." + FILE_SUFFIX;

      if (!romBasedBackupFolder.exists() && !romBasedBackupFolder.mkdirs()) {
        LOG.error("Failed to create highscore backup folder {}", romBasedBackupFolder.getAbsolutePath());
      }

      File target = new File(romBasedBackupFolder, filename);
      target = FileUtils.uniqueFile(target);

      File tempFile = new File(target.getParentFile(), target.getName() + ".bak");
      LOG.info("Creating temporary archive file {}", tempFile.getAbsolutePath());

      boolean written = writeHighscoreBackup(game, game.getEmulator(), hs.get(), romBasedBackupFolder, tempFile, filename);
      if (written && !tempFile.renameTo(target)) {
        LOG.error("Failed to rename highscore zip file {}", tempFile.getAbsolutePath());
        return null;
      }

      if (!written && !tempFile.delete()) {
        LOG.error("No data written backup and deletion of temp data failed: {}", tempFile.getAbsolutePath());
        return null;
      }

      if (written) {
        LOG.info("Written highscore backup {}", target.getAbsolutePath());
        return target;
      }
      else {
        LOG.info("No highscore backup created, no matching source found for \"{}\"", game.getRom());
        return null;
      }
    }

    LOG.info("Skipped creating highscore backup of \"{}\", no existing highscore data found.", game.getGameDisplayName());
    return null;
  }

  public boolean restoreBackupFile(@NonNull Game game, @NonNull GameEmulator gameEmulator, @NonNull File backupFile) {
    HighscoreBackup highscoreBackup = readBackupFile(backupFile);
    if (highscoreBackup == null) {
      return false;
    }
    HighscoreType highscoreType = highscoreBackup.getHighscoreType();
    if (highscoreType == null && game.isFpGame()) {
      highscoreType = HighscoreType.FPRam;
    }

    if (highscoreType == null) {
      LOG.warn("Not highscore type set for game {}/{}", game.getGameDisplayName(), game.getId());
      return false;
    }

    switch (highscoreType) {
      case NVRam: {
        File target = new File(folderLookupService.getNvRamFolder(game), highscoreBackup.getHighscoreFilename());
        return ZipUtil.writeZippedFile(backupFile, highscoreBackup.getHighscoreFilename(), target);
      }
      case FPRam: {
        File target = new File(folderLookupService.getFpRamFile(game).getParentFile(), highscoreBackup.getHighscoreFilename());
        return ZipUtil.writeZippedFile(backupFile, highscoreBackup.getHighscoreFilename(), target);
      }
      case EM: {
        File target = new File(folderLookupService.getUserFolder(game), highscoreBackup.getHighscoreFilename());
        return ZipUtil.writeZippedFile(backupFile, highscoreBackup.getHighscoreFilename(), target);
      }
      case Ini: {
        // next to the table, see HighscoreResolver#getHighscoreIniFile
        File target = new File(game.getGameFile().getParentFile(), highscoreBackup.getHighscoreFilename());
        return ZipUtil.writeZippedFile(backupFile, highscoreBackup.getHighscoreFilename(), target);
      }
      case VPReg: {
        try {
          String json = ZipUtil.readZipFile(backupFile, VPREG_STG_JSON);
          if (!StringUtils.isEmpty(json)) {
            vpRegService.restore(game, json);
            LOG.info("Imported VPReg.stg data from {}", backupFile.getParentFile().getAbsolutePath());
          }
          return true;
        }
        catch (Exception e) {
          LOG.error("Failed to restore backup for VPReg.stg file: {}", e.getMessage(), e);
        }
        break;
      }
      default: {
        throw new UnsupportedOperationException("Unknown highscore type to restore: " + highscoreType);
      }
    }
    return false;
  }

  private File getBackupFolder(@NotNull Game game) {
    File folder = systemService.getBackupFolder();
    if (game.isVpxGame()) {
      String rom = game.getRom();
      if (StringUtils.isEmpty(rom)) {
        rom = game.getTableName();
      }
      folder = new File(systemService.getBackupFolder(), rom);
    }
    else if (game.isFpGame()) {
      folder = new File(systemService.getBackupFolder(), game.getGameName());
    }
    return folder;
  }

  @Override
  public void afterPropertiesSet() throws Exception {

  }
}
