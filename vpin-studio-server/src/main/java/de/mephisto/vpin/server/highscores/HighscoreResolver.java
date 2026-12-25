package de.mephisto.vpin.server.highscores;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.system.ScoringDBMapping;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.highscores.parsing.ScoreParsingSummary;
import de.mephisto.vpin.server.highscores.parsing.ini.IniHighscoreAdapters;
import de.mephisto.vpin.server.highscores.parsing.nvram.RamOutputToScoreTextConverter;
import de.mephisto.vpin.server.highscores.parsing.text.TextHighscoreAdapters;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegFile;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
public class HighscoreResolver implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreResolver.class);

  @Autowired
  private SystemService systemService;

  @Autowired
  private TextHighscoreAdapters textHighscoreAdapters;

  @Autowired
  private IniHighscoreAdapters initHighscoreAdapters;

  @Autowired
  private VPRegService vpRegService;

  @Autowired
  private FolderLookupService folderLookupService;


  //--------------------------------------------
  // Resolution of highscore files

  @Nullable
  public File getHighscoreFile(Game game) {
    HighscoreType highscoreType = game.getHighscoreType();
    if (highscoreType != null) {
        return switch (highscoreType) {
            case EM -> folderLookupService.getHighscoreTextFile(game);
            case VPReg -> {
                VPRegFile vpRegFileForGame = folderLookupService.getVPRegFileForGame(game);
                yield vpRegFileForGame.getFile();
            }
            case NVRam -> getNvRamFile(game);
            case FPRam -> getFPRamFile(game);
            case Ini -> getHighscoreIniFile(game);
        };
    }
    return null;
  }

  private File getFPRamFile(Game game) {
    return folderLookupService.getFpRamFile(game);
  }

  @Nullable
  private File getAlternateHighscoreTextFile(Game game, @NonNull String name) {
    if (!StringUtils.isEmpty(name)) {
      if (!name.endsWith(".txt")) {
        name = name + ".txt";
      }
      File file = new File(folderLookupService.getUserFolder(game), name);
      // VPX 10.9 still reads the user folder of the installation while the table has none
      File legacyUserFolder = folderLookupService.getLegacyUserFolder(game);
      if (!file.exists() && legacyUserFolder != null && new File(legacyUserFolder, name).exists()) {
        return new File(legacyUserFolder, name);
      }
      return file;
    }
    return null;
  }

  @Nullable
  public File getHighscoreIniFile(Game game) {
    File iniFile = null;
    if (!StringUtils.isEmpty(game.getRom())) {
      String iniScoreName = FilenameUtils.getBaseName(game.getRom()) + "_glf.ini";
      iniFile = new File(game.getGameFile().getParentFile(), iniScoreName);
    }

    if (iniFile == null || !iniFile.exists()) {
      if (!StringUtils.isEmpty(game.getTableName())) {
        String iniScoreName = FilenameUtils.getBaseName(game.getTableName()) + "_glf.ini";
        iniFile = new File(game.getGameFile().getParentFile(), iniScoreName);
      }
    }
    return iniFile;
  }

  @Nullable
  public File getNvRamFile(@NonNull Game game) {
    return folderLookupService.getNvRamFile(game);
  }

  /**
   * All existing nvram files of the game, see {@link FolderLookupService#getNvRamFiles(Game)}.
   */
  @NonNull
  public List<File> getNvRamFiles(@NonNull Game game) {
    return folderLookupService.getNvRamFiles(game);
  }

  @Nullable
  public File getFpRamFile(@NonNull Game game) {
    return folderLookupService.getFpRamFile(game);
  }


  //--------------------------------------------

  public boolean deleteTextScore(Game game, long score) {
    File hsFile = folderLookupService.getHighscoreTextFile(game);
    if ((hsFile == null || !hsFile.exists())) {
      hsFile = getAlternateHighscoreTextFile(game, game.getTableName());
    }

    if ((hsFile == null || !hsFile.exists())) {
      if (!StringUtils.isEmpty(game.getRom())) {
        ScoringDBMapping highscoreMapping = systemService.getScoringDatabase().getHighscoreMapping(game.getRom());
        if (highscoreMapping != null && !StringUtils.isEmpty(highscoreMapping.getTextFile())) {
          hsFile = getAlternateHighscoreTextFile(game, highscoreMapping.getTextFile());
        }
      }
    }

    if (hsFile != null && hsFile.exists()) {
      return textHighscoreAdapters.resetHighscores(systemService.getScoringDatabase(), hsFile, score);
    }
    return false;
  }

  public boolean deleteIniScore(Game game, long score) {
    File iniFile = getHighscoreIniFile(game);
    if (iniFile != null && iniFile.exists()) {
      return initHighscoreAdapters.resetHighscores(systemService.getScoringDatabase(), iniFile, score);
    }
    return false;
  }

  /**
   * Return a highscore object for the given table or null if no highscore has been achieved or created yet.
   */
  @NonNull
  public synchronized HighscoreMetadata readHighscore(Game game) {
    HighscoreMetadata metadata = new HighscoreMetadata();
    metadata.setScanned(OffsetDateTime.now());
    try {
      String rawScore = null;
      if (game.isFpGame()) {
        rawScore = readFPHighscore(game, metadata);
      }
      else {
        String romName = game.getRom();
        if (StringUtils.isEmpty(romName)) {
          romName = game.getTableName();
        }

        if (StringUtils.isEmpty(romName)) {
          String msg = ServerMessages.msg("highscore.status.no_rom");
          SLOG.info("Game " + game.getGameDisplayName() + " is not a VPX game.");
          metadata.setStatus(msg);
          return metadata;
        }

        metadata.setRom(romName);

        //always check NV ram first, the table might store additional data into the VPReg.stg too
        rawScore = readNvHighscore(game, metadata);
        if (rawScore == null) {
          rawScore = readVPRegHighscore(game, metadata);
        }
        if (rawScore == null) {
          rawScore = readIniHighscore(game, metadata);
        }
        if (rawScore == null) {
          rawScore = readHSFileHighscore(game, metadata);
        }
      }


      if (rawScore == null) {
        if (metadata.getStatus() == null) {
          if(game.isVpxGame()) {
            metadata.setStatus(ServerMessages.msg("highscore.status.no_score_vpx"));
          }
          else if(game.isFpGame()) {
            metadata.setStatus(ServerMessages.msg("highscore.status.no_score_fp"));
          }
          else {
            metadata.setStatus(ServerMessages.msg("highscore.status.unknown_game_type"));
          }
        }
      }
      else {
        LOG.debug("Successfully read highscore for {}", game.getGameDisplayName());
        metadata.setRaw(rawScore);
      }

    }
    catch (Exception e) {
      LOG.error("Failed to find highscore for table {}: {}", game.getGameFileName(), e.getMessage(), e);
    }
    return metadata;
  }

  private String readHSFileHighscore(@NonNull Game game, @NonNull HighscoreMetadata metadata) throws IOException {
    File hsFile = folderLookupService.getHighscoreTextFile(game);
    if ((hsFile == null || !hsFile.exists())) {
      hsFile = getAlternateHighscoreTextFile(game, game.getTableName());
    }

    if ((hsFile == null || !hsFile.exists())) {
      if (!StringUtils.isEmpty(game.getRom())) {
        ScoringDBMapping highscoreMapping = systemService.getScoringDatabase().getHighscoreMapping(game.getRom());
        if (highscoreMapping != null && !StringUtils.isEmpty(highscoreMapping.getTextFile())) {
          hsFile = getAlternateHighscoreTextFile(game, highscoreMapping.getTextFile());
        }
      }
    }

    if (hsFile != null && hsFile.exists()) {
      metadata.setType(HighscoreType.EM);
      metadata.setFilename(hsFile.getCanonicalPath());
      metadata.setModified(OffsetDateTime.ofInstant(Instant.ofEpochMilli(hsFile.lastModified()), ZoneId.systemDefault()));
      metadata.setStatus(null);

      return textHighscoreAdapters.convertTextFileTextToMachineReadable(metadata, systemService.getScoringDatabase(), hsFile);
    }
    return null;
  }

  private String readIniHighscore(@NonNull Game game, @NonNull HighscoreMetadata metadata) throws IOException {
    File iniFile = getHighscoreIniFile(game);
    if (iniFile != null && iniFile.exists()) {
      metadata.setType(HighscoreType.Ini);
      metadata.setFilename(iniFile.getCanonicalPath());
      metadata.setModified(OffsetDateTime.ofInstant(Instant.ofEpochMilli(iniFile.lastModified()), ZoneId.systemDefault()));
      metadata.setStatus(null);

      return initHighscoreAdapters.convertTextFileTextToMachineReadable(metadata, systemService.getScoringDatabase(), iniFile);
    }
    return null;
  }

  /**
   * We use the manual set rom name to find the highscore in the "/User/VPReg.stg" file.
   */
  private String readVPRegHighscore(@NonNull Game game, HighscoreMetadata metadata) throws IOException {
    if (game.getRom() != null && systemService.getScoringDatabase().getIgnoredVPRegEntries().contains(game.getRom())) {
      SLOG.info("\"" + game.getGameDisplayName() + "\" was marked as to be ignored for VPReg.stg highscores.");
      return null;
    }

    if (game.getTableName() != null && systemService.getScoringDatabase().getIgnoredVPRegEntries().contains(game.getTableName())) {
      SLOG.info("\"" + game.getGameDisplayName() + "\" was marked as to be ignored for VPReg.stg highscores.");
      return null;
    }

    VPRegFile vpRegFile = vpRegService.getVPRegFile(game);
    if (vpRegFile != null && vpRegFile.isValid()) {
      metadata.setType(HighscoreType.VPReg);
      metadata.setFilename(vpRegFile.getCanonicalPath());
      metadata.setModified(vpRegFile.getLastModified());

      ScoreParsingSummary summary = vpRegFile.getScoreParsingSummary();
      if (summary != null) {
        metadata.setStatus(null);
        metadata.setRaw(summary.toRaw());
      }
      if (StringUtils.isEmpty(metadata.getRaw())) {
        metadata.setStatus(ServerMessages.msg("highscore.status.vpreg_empty"));
        SLOG.info("Found VPReg entry, but no highscore entries in it.");
      }
      return metadata.getRaw();
    }
    LOG.debug("No VPReg highscore file found for '{}'", game.getRom());
    return null;
  }

  /**
   * Executes a single PINemHi command for the given game.
   *
   * @param game     the game to parse the highscore for
   * @param metadata the metadata that are collected while parsing
   * @return the Highscore object or null if no highscore could be parsed.
   */
  @Nullable
  private String readNvHighscore(@NonNull Game game, HighscoreMetadata metadata) {
    try {
      File nvRam = getNvRamFile(game);
      if (nvRam == null || !nvRam.exists()) {
        return null;
      }

      String nvRamFileName = nvRam.getCanonicalFile().getName().toLowerCase();
      String nvRamName = FilenameUtils.getBaseName(nvRamFileName).toLowerCase();
      if (nvRamFileName.contains(" ")) {
        LOG.info("Stripping NV offset from nvram file \"{}\" to check if supported.", nvRamFileName);
        nvRamName = nvRamFileName.substring(0, nvRamFileName.indexOf(" "));
      }

      metadata.setFilename(nvRam.getCanonicalPath());
      metadata.setModified(OffsetDateTime.ofInstant(Instant.ofEpochMilli(nvRam.lastModified()), ZoneId.systemDefault()));

      if (!RamOutputToScoreTextConverter.isSupportedRom(nvRamName)) {
        setNvRamUnsupported(metadata, nvRamName);
        return null;
      }
      metadata.setType(HighscoreType.NVRam);

      String raw = RamOutputToScoreTextConverter.convertRamTextToMachineReadable(game, nvRam);
      //the ROM is known, but its NVRAM map may not contain any highscore entries
      if (raw != null && StringUtils.isBlank(raw)) {
        setNvRamUnsupported(metadata, nvRamName);
        return null;
      }
      return raw;
    }
    catch (Exception e) {
      String msg = "Failed to parse highscore: " + e.getMessage();
      SLOG.error(msg);
      metadata.setStatus(ServerMessages.msg("highscore.status.parse_failed", e.getMessage()));
      LOG.error(msg, e);
    }
    return null;
  }

  private void setNvRamUnsupported(@NonNull HighscoreMetadata metadata, @NonNull String nvRamName) {
    SLOG.info("The NV ram file \"" + nvRamName + ".nv\" is currently not supported.");
    metadata.setStatus(ServerMessages.msg("highscore.status.nvram_unsupported", nvRamName));
  }

  /**
   * Executes a single PINemHi command for the given game.
   *
   * @param game     the game to parse the highscore for
   * @param metadata the metadata that are collected while parsing
   * @return the Highscore object or null if no highscore could be parsed.
   */
  @Nullable
  private String readFPHighscore(@NonNull Game game, HighscoreMetadata metadata) {
    try {
      File fpRamFile = getFPRamFile(game);
      if (fpRamFile == null || !fpRamFile.exists()) {
        return null;
      }

      LOG.info("Reading fpRAM file: {}", fpRamFile.getAbsolutePath());
      metadata.setFilename(fpRamFile.getCanonicalPath());
      metadata.setModified(OffsetDateTime.ofInstant(Instant.ofEpochMilli(fpRamFile.lastModified()), ZoneId.systemDefault()));
      metadata.setType(HighscoreType.FPRam);

      return RamOutputToScoreTextConverter.convertRamTextToMachineReadable(game, fpRamFile);
    }
    catch (Exception e) {
      String msg = "Failed to parse highscore: " + e.getMessage();
      SLOG.error(msg);
      metadata.setStatus(ServerMessages.msg("highscore.status.parse_failed", e.getMessage()));
      LOG.error(msg, e);
    }
    return null;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    //nothing
  }
}
