package de.mephisto.vpin.server.highscores;

import com.google.common.annotations.VisibleForTesting;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.highscores.HighscoreFiles;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.highscores.NVRamList;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.server.competitions.CompetitionsRepository;
import de.mephisto.vpin.server.competitions.RankedPlayer;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.highscores.parsing.PlayerLookup;
import de.mephisto.vpin.server.highscores.parsing.nvram.RamOutputToScoreTextConverter;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegFile;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegService;
import de.mephisto.vpin.server.listeners.EventOrigin;
import de.mephisto.vpin.server.nvrams.NVRamService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferencesService;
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
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class HighscoreService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(HighscoreService.class);

  @Autowired
  private HighscoreRepository highscoreRepository;

  @Autowired
  private HighscoreVersionRepository highscoreVersionRepository;

  @Autowired
  private CompetitionsRepository competitionsRepository;

  @Autowired
  private HighscoreParsingService highscoreParser;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private NVRamService nvRamService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private ScoreFilter scoreFilter;

  @Autowired
  private HighscoreResolver highscoreResolver;

  @Autowired
  private VPRegService vpRegService;

  @Autowired
  private FolderLookupService folderLookupService;

  // manually injected
  private GameService gameService;

  private boolean pauseHighscoreEvents;

  private final List<HighscoreChangeListener> listeners = new ArrayList<>();

  public File getHighscoreFile(@NonNull Game game) {
    return highscoreResolver.getHighscoreFile(game);
  }

  /**
   * @see HighscoreResolver#findHighscoreTextFile(Game)
   */
  @Nullable
  public File findHighscoreTextFile(@NonNull Game game) {
    return highscoreResolver.findHighscoreTextFile(game);
  }

  /**
   * @see HighscoreResolver#getHighscoreIniFile(Game)
   */
  @Nullable
  public File getHighscoreIniFile(@NonNull Game game) {
    return highscoreResolver.getHighscoreIniFile(game);
  }

  public boolean isSupportedRom(String rom) {
    return RamOutputToScoreTextConverter.isSupportedRom(rom);
  }

  public HighscoreFiles getHighscoreFiles(@NonNull Game game) {
    HighscoreFiles highscoreFiles = new HighscoreFiles();

    VPRegFile vpRegFile = vpRegService.getVPRegFile(game);
    if (vpRegFile != null && vpRegFile.isValid()) {
      highscoreFiles.setVpRegEntries(vpRegFile.getEntries());
    }

    File userFolder = folderLookupService.getUserFolder(game);
    // VPX 10.9 still reads the user folder of the installation while the table has none
    if (!userFolder.exists() && folderLookupService.getLegacyUserFolder(game) != null) {
      userFolder = folderLookupService.getLegacyUserFolder(game);
    }
    if (userFolder != null && userFolder.exists()) {
      File[] files = userFolder.listFiles((dir, name) -> name.endsWith(".txt"));
      if (files != null) {
        highscoreFiles.setTextFiles(Arrays.stream(files).map(File::getName).collect(Collectors.toList()));
      }
    }

    File nvRamFile = highscoreResolver.getNvRamFile(game);
    File nvramFolder = nvRamFile != null ? nvRamFile.getParentFile() : null;
    if (nvramFolder != null && nvramFolder.exists()) {
      File[] files = nvramFolder.listFiles((dir, name) -> name.endsWith(".nv"));
      if (files != null) {
        highscoreFiles.setNvRams(Arrays.stream(files)
            // "<rom> v<NVOffset>.nv" is another file of the same ROM
            .map(f -> FilenameUtils.getBaseName(f.getName()).replaceFirst(" v\\d+$", ""))
            .distinct()
            .collect(Collectors.toList()));
      }
    }
    return highscoreFiles;
  }

  public boolean resetHighscore(@NonNull Game game) {
    return resetHighscore(game, 0);
  }

  public boolean resetHighscore(@NonNull Game game, long score) {
    try {
      setPauseHighscoreEvents(true);
      HighscoreType highscoreType = game.getHighscoreType();
      //resolved before anything is deleted, this is the file the emulator uses
      File nvRamFile = highscoreResolver.getNvRamFile(game);
      boolean result = false;
      if (highscoreType != null) {
        switch (highscoreType) {
          case EM: {
            result = highscoreResolver.deleteTextScore(game, score);
            break;
          }
          case NVRam: {
            result = deleteNvRamFiles(game, nvRamFile);
            break;
          }
          case FPRam: {
            File fpRamFile = highscoreResolver.getFpRamFile(game);
            result = fpRamFile == null || !fpRamFile.exists() || fpRamFile.delete();
            break;
          }
          case Ini: {
            result = highscoreResolver.deleteIniScore(game, score);
            break;
          }
          case VPReg: {
            result = vpRegService.resetHighscores(game, score);
            break;
          }
          default: {
            LOG.error("No matching highscore type found for '{}'", highscoreType);
          }
        }
      }
      else {
        result = true;
      }

      //always check nvram in case the highscore type was not determined
      NVRamList nvRamList = nvRamService.getResettedNVRams();
      if (nvRamList.contains(game.getRom()) || nvRamList.contains(game.getTableName())) {
        if (nvRamFile != null && !nvRamService.copyResettedNvRam(nvRamFile)) {
          result = false;
        }
      }

      deleteScores(game.getId(), true);
      scanScore(game, EventOrigin.USER_INITIATED);
      return result;
    }
    catch (Exception e) {
      LOG.error("Failed to reset highscore: {}", e.getMessage(), e);
    }
    finally {
      setPauseHighscoreEvents(false);
    }
    return false;
  }

  public boolean isScoresOnlyResetSupported(@NonNull Game game) {
    if (!HighscoreType.NVRam.equals(game.getHighscoreType())) {
      return false;
    }
    File nvRamFile = highscoreResolver.getNvRamFile(game);
    return nvRamFile != null && nvRamFile.exists() && nvRamService.isScoresOnlyResetSupported(nvRamFile);
  }

  /**
   * Resets the scores inside the nvram file, but keeps the settings and audits of the ROM.
   * The score history is deleted, like for {@link #resetHighscore(Game)}.
   */
  public boolean resetScoresOnly(@NonNull Game game) {
    if (!isScoresOnlyResetSupported(game)) {
      return false;
    }
    try {
      setPauseHighscoreEvents(true);
      if (!nvRamService.resetScoresOnly(highscoreResolver.getNvRamFile(game))) {
        return false;
      }
      deleteScores(game.getId(), true);
      scanScore(game, EventOrigin.USER_INITIATED);
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to reset scores: {}", e.getMessage(), e);
      return false;
    }
    finally {
      setPauseHighscoreEvents(false);
    }
  }

  /**
   * Tables in the per table layout may have a second, older nvram file in the shared folder of VPinMAME (or vice versa).
   * It would be used again once the current one is deleted, so that the old scores are back.
   */
  private boolean deleteNvRamFiles(@NonNull Game game, @Nullable File nvRamFile) {
    boolean result = nvRamFile == null || !nvRamFile.exists() || nvRamFile.delete();
    for (File file : highscoreResolver.getNvRamFiles(game)) {
      if (file.equals(nvRamFile)) {
        continue;
      }
      if (isUsedByOtherGame(game, file)) {
        LOG.warn("Kept outdated nvram file {}, it is used by another table.", file.getAbsolutePath());
        continue;
      }
      //not part of the highscore backup
      File backup = new File(file.getParentFile(), file.getName() + ".bak");
      if ((!backup.exists() || backup.delete()) && file.renameTo(backup)) {
        LOG.info("Renamed outdated nvram file {} to {}", file.getAbsolutePath(), backup.getName());
      }
      else {
        LOG.error("Failed to rename outdated nvram file {}", file.getAbsolutePath());
        result = false;
      }
    }
    return result;
  }

  private boolean isUsedByOtherGame(@NonNull Game game, @NonNull File nvRamFile) {
    if (gameService == null || StringUtils.isEmpty(game.getRom())) {
      return false;
    }
    return gameService.getKnownGames(-1).stream()
        .filter(other -> other.getId() != game.getId() && game.getRom().equalsIgnoreCase(other.getRom()))
        .anyMatch(other -> nvRamFile.equals(highscoreResolver.getNvRamFile(other)));
  }

  /**
   * @return the highscore files that could not be deleted
   */
  @NonNull
  public List<File> deleteHighscore(Game game) {
    List<File> failed = new ArrayList<>();
    //the other types are reset to a score of 0 or deleted below, a missing entry is no failure
    boolean ramFile = HighscoreType.NVRam.equals(game.getHighscoreType()) || HighscoreType.FPRam.equals(game.getHighscoreType());
    File highscoreRamFile = ramFile ? getHighscoreFile(game) : null;
    if (!resetHighscore(game) && highscoreRamFile != null && highscoreRamFile.exists()) {
      failed.add(highscoreRamFile);
    }

    File highscoreTextFile = folderLookupService.getHighscoreTextFile(game);
    if (highscoreTextFile != null && highscoreTextFile.exists()) {
      if (!SystemUtil.deleteFileOrFolder(highscoreTextFile)) {
        LOG.error("Failed to delete highscore text file {}", highscoreTextFile.getAbsolutePath());
        failed.add(highscoreTextFile);
      }
    }

    File highscoreIniFile = highscoreResolver.getHighscoreIniFile(game);
    if (highscoreIniFile != null && highscoreIniFile.exists()) {
      if (!SystemUtil.deleteFileOrFolder(highscoreIniFile)) {
        LOG.error("Failed to delete ini file {}", highscoreIniFile.getAbsolutePath());
        failed.add(highscoreIniFile);
      }
    }
    return failed;
  }

    @NonNull
    public List<Score> parseScores(Instant createdAt, String raw, @NonNull Game game, long serverId) {
        return highscoreParser.parseScores(createdAt, raw, game, serverId);
    }

  @NonNull
  public List<RankedPlayer> getPlayersByRanks() {
    Map<String, RankedPlayer> playerMap = new HashMap<>();
    List<ScoreSummary> highscoresWithScore = getHighscoresWithScore();
    for (ScoreSummary summary : highscoresWithScore) {
      if (summary.getScores().size() >= 3) {
        List<Score> scores = summary.getScores();
        for (int i = 0; i < scores.size(); i++) {
          Score score = scores.get(i);
          if (score.getPlayer() == null) {
            continue;
          }

          if (!playerMap.containsKey(score.getPlayerInitials())) {
            RankedPlayer p = new RankedPlayer();
            Player player = score.getPlayer();
            p.setAvatarUrl(player.getAvatarUrl());
            if (player.getAvatar() != null) {
              p.setAvatarUuid(player.getAvatar().getUuid());
            }
            p.setName(player.getName());
            p.setInitials(player.getInitials());
            p.setCompetitionsWon(competitionsRepository.findByWinnerInitials(player.getInitials()).size());
            playerMap.put(score.getPlayerInitials(), p);
          }

          RankedPlayer player = playerMap.get(score.getPlayerInitials());
          player.addBy(i);
        }
      }
    }

    String rankingPoints = (String) preferencesService.getPreferenceValue(PreferenceNames.RANKING_POINTS, "4,2,1,0");
    List<Integer> points = Arrays.stream(rankingPoints.split(",")).map(Integer::parseInt).toList();

    List<RankedPlayer> rankedPlayers = new ArrayList<>(playerMap.values());
    for (RankedPlayer rankedPlayer : rankedPlayers) {
      rankedPlayer.setPoints(rankedPlayer.getPoints() + (points.get(0) * rankedPlayer.getFirst()));
      rankedPlayer.setPoints(rankedPlayer.getPoints() + (points.get(1) * rankedPlayer.getSecond()));
      rankedPlayer.setPoints(rankedPlayer.getPoints() + (points.get(2) * rankedPlayer.getThird()));
      rankedPlayer.setPoints(rankedPlayer.getPoints() + (points.get(3) * rankedPlayer.getCompetitionsWon()));
    }

    rankedPlayers.sort((o2, o1) -> o1.getPoints() - o2.getPoints());
    for (int i = 1; i <= rankedPlayers.size(); i++) {
      rankedPlayers.get(i - 1).setRank(i);
    }
    return rankedPlayers;
  }

  public List<ScoreSummary> getHighscoresWithScore() {
    List<ScoreSummary> result = new ArrayList<>();
    List<Highscore> byRawIsNotNull = distinctHighscoreFiles(highscoreRepository.findByRawIsNotNull());
    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    PlayerLookup players = new PlayerLookup(serverId);
    for (Highscore highscore : byRawIsNotNull) {
      Game game = gameService.getGame(highscore.getGameId());
      if (game == null) {
        continue;
      }
      List<Score> scores = highscoreParser.parseScores(highscore.getLastModified(), highscore.getRaw(), game, players);
      result.add(new ScoreSummary(scores, highscore.getCreatedAt(), highscore.getRaw()));
    }
    return result;
  }

  /**
   * Tables may share their highscore file, e.g. the same table installed for VPX 10.8 and 10.9 with one nvram folder: its
   * scores have only been made once. Keeps the highscore that has been modified last.
   */
  static List<Highscore> distinctHighscoreFiles(@NonNull List<Highscore> highscores) {
    List<Highscore> sorted = new ArrayList<>(highscores);
    sorted.sort(Comparator.comparing(Highscore::getLastModified, Comparator.nullsFirst(Comparator.naturalOrder())).reversed());
    Set<String> keys = new HashSet<>();
    List<Highscore> result = new ArrayList<>();
    for (Highscore highscore : sorted) {
      String filename = highscore.getFilename();
      if (!StringUtils.isEmpty(filename)) {
        // the other files (VPReg.stg, ...) may contain the scores of several tables
        boolean singleTable = FilenameUtils.isExtension(filename.toLowerCase(), "nv", "fpram");
        if (!keys.add(singleTable ? filename : filename + "|" + highscore.getRaw())) {
          continue;
        }
      }
      result.add(highscore);
    }
    return result;
  }

    public ScoreList getScoreHistory(@NonNull Game game) {
        long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
        return getScoresBetween(game, Instant.ofEpochMilli(0), Instant.now(), serverId);
    }

  /**
   * Returns all available scores for the game with the given id and time frame
   */
  public ScoreList getScoresBetween(@NonNull Game game, Instant start, Instant end, long serverId) {
    ScoreList scoreList = new ScoreList();
    PlayerLookup players = new PlayerLookup(serverId);
    List<HighscoreVersion> byGameIdAndCreatedAtBetween = highscoreVersionRepository.findByGameIdAndCreatedAtBetween(game.getId(), start, end);
    for (HighscoreVersion version : byGameIdAndCreatedAtBetween) {
      ScoreSummary scoreSummary = null;
      List<Score> scores = highscoreParser.parseScores(version.getCreatedAt(), version.getNewRaw(), game, players);
      if (!scores.isEmpty()) {
        scoreSummary = new ScoreSummary(scores, version.getCreatedAt(), version.getNewRaw());
      }
      if (scoreSummary != null) {
        scoreList.getScores().add(scoreSummary);
      }
      else {
        LOG.warn("Failed to create score history summary for version with id '{}', may happen because of older unsupported formats.", version.getId());
      }
    }
    scoreList.getScores().sort(Comparator.comparing(ScoreSummary::getCreatedAt));

    //sorted ascending by creation date, so the latest version is the last one
    if (!scoreList.getScores().isEmpty()) {
      scoreList.setLatestScore(scoreList.getScores().getLast());
    }
    return scoreList;
  }

  public ScoreSummary getAllHighscoresForPlayer(String initials) {
    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    return getAllHighscoresForPlayer(serverId, initials);
  }

  /**
   * Returns a list of all scores that are available for the player with the given initials
   *
   * @param initials the initials to filter for
   * @return all highscores of the given player
   */
  public ScoreSummary getAllHighscoresForPlayer(long serverId, String initials) {
    ScoreSummary summary = new ScoreSummary();
    PlayerLookup players = new PlayerLookup(serverId);
    List<Highscore> all = distinctHighscoreFiles(highscoreRepository.findByRawIsNotNull());
    for (Highscore highscore : all) {
      if (StringUtils.isEmpty(highscore.getRaw())) {
        continue;
      }
      Game game = gameService.getGame(highscore.getGameId());
      if (game == null) {
        continue;
      }
      List<Score> scores = highscoreParser.parseScores(highscore.getCreatedAt(), highscore.getRaw(), game, players);
      boolean dated = false;
      for (Score score : scores) {
        String playerInitials = score.getPlayerInitials();
        String altPlayerInitials = playerInitials.replaceAll(" ", "@");
        if (playerInitials.equalsIgnoreCase(initials) || altPlayerInitials.equalsIgnoreCase(initials)) {
          //FIXME Why ?????? considering parseScores() imposes a non null game and score is forcibly from the parsed game
          Game _game = frontendService.getOriginalGame(score.getGameId());
          if (_game == null && score.getGameId() > 0) {
            deleteScores(score.getGameId(), true);
            continue;
          }
          if (!dated) {
            //the highscore only knows when the table has been scanned for the first time
            applyDates(scores, game, players, false);
            dated = true;
          }
          summary.getScores().add(score);
        }
      }
    }
    return summary;
  }

  /**
   * Returns a list of all scores for the given game
   *
   * @param game the game to retrieve the highscores for
   * @return all highscores of the given player
   */
  @NonNull
  public ScoreSummary getScoreSummary(long serverId, @Nullable Game game) {
    return getScoreSummary(game, new PlayerLookup(serverId));
  }

  @NonNull
  private ScoreSummary getScoreSummary(@Nullable Game game, @NonNull PlayerLookup players) {
    ScoreSummary summary = new ScoreSummary();
    if (game != null) {
      Optional<Highscore> highscore = highscoreRepository.findByGameId(game.getId());
      if (highscore.isPresent()) {
        Highscore h = highscore.get();
        if (!StringUtils.isEmpty(h.getRaw())) {
          List<Score> scores = highscoreParser.parseScores(h.getLastModified() != null ? h.getLastModified() : h.getCreatedAt(), h.getRaw(), game, players);
          summary.setRaw(h.getRaw());
          summary.getScores().addAll(scores);
        }

        if (summary.getScores().size() < 5) {
          List<HighscoreVersion> highscoreVersions = highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(game.getId());
          for (HighscoreVersion highscoreVersion : highscoreVersions) {
            List<Score> scores = highscoreParser.parseScores(highscoreVersion.getCreatedAt(), highscoreVersion.getNewRaw(), game, players);
            summary.addScores(scores);
          }
          summary.sortScores();
          summary.setLimit(5);
        }
      }
    }
    return summary;
  }

  public ScoreSummary getScoreSummaryWithDates(long serverId, @NonNull Game game) {
    return getScoreSummaryWithDates(serverId, game, false);
  }

  /**
   * @param skipInitialScores the first scan of a table dates all scores with the time of the scan, although the default
   *                          scores of the ROM and scores made before are older. If set, these scores have no date.
   *                          If the scan has been run after a game, the scores of known players keep it, since one of
   *                          them may just have been made.
   */
  public ScoreSummary getScoreSummaryWithDates(long serverId, @NonNull Game game, boolean skipInitialScores) {
    PlayerLookup players = new PlayerLookup(serverId);
    ScoreSummary summary = getScoreSummary(game, players);
    applyDates(summary.getScores(), game, players, skipInitialScores);
    return summary;
  }

  /**
   * Sets the date each score was made, null if it is not known.
   */
  private void applyDates(@NonNull List<Score> scores, @NonNull Game game, @NonNull PlayerLookup players, boolean skipInitialScores) {
    if (!scores.isEmpty()) {
      List<HighscoreVersion> versions = getHighscoreVersionsByGame(game.getId());
      HighscoreVersion initialVersion = skipInitialScores ? versions.stream()
          .filter(version -> version.getChangedPosition() < 0 && version.getOldRaw() == null)
          .findFirst().orElse(null) : null;
      // to avoid parsing the same scores multiple times, use a local cache
      Map<String, List<Score>> parsedScores = new HashMap<>(versions.size());

      // for each line of scores, check when it has been lastly changed
      int offset = 0;
      for (int pos = 0; pos < scores.size(); pos++) {
        Score newScore = scores.get(pos);
        boolean found = false;
        for (HighscoreVersion version : versions) {
          //change positions start with 1!
          int changedPos = version.getChangedPosition() - 1;
          // last version where line has been changed
          // As better score could have been inserted before, check changedPos <= pos
          if (((pos - offset) <= changedPos) && (changedPos <= pos)) {
            List<Score> versionScores = parseVersionScores(version, version.getNewRaw(), game, players, parsedScores);
          // Guard against historical snapshots with fewer entries than changedPos implies
          if (changedPos >= versionScores.size()) {
              LOG.warn("Changed Position of {} is out of bounds for high score version {} with {} scores (game: {})",
                      changedPos, version.getId(), versionScores.size(), game.getGameDisplayName());
              continue;
          }
            Score oldScore = versionScores.get(changedPos);
            // verify same score and same player
            if (newScore.matches(oldScore)) {
              found = true;
              offset++;
              newScore.setCreatedAt(isUndated(initialVersion, version, newScore) ? null : version.getCreatedAt());
              // found score so stop iteration
              break;
            }
          }
        }
        if (!found) {
          // the positions of the summary differ from the ones of the version, e.g. if the scores of the file are not sorted
          HighscoreVersion version = findVersionOfNewScore(newScore, versions, game, players, parsedScores);
          // otherwise empty the date as it is the last modification date of the Highscore
          newScore.setCreatedAt(version == null || isUndated(initialVersion, version, newScore) ? null : version.getCreatedAt());
        }
      }
    }
  }

  private static boolean isUndated(@Nullable HighscoreVersion initialVersion, @NonNull HighscoreVersion version, @NonNull Score score) {
    return initialVersion != null && initialVersion.getNewRaw() != null
        && initialVersion.getNewRaw().equals(version.getOldRaw())
        && (initialVersion.getChangedPosition() == HighscoreVersion.INITIAL_VERSION_EXISTING_SCORES || score.getPlayer() == null);
  }

  /**
   * @return the latest version that has the score while its predecessor does not
   */
  @Nullable
  private HighscoreVersion findVersionOfNewScore(@NonNull Score score, @NonNull List<HighscoreVersion> versions, @NonNull Game game,
                                                 @NonNull PlayerLookup players, @NonNull Map<String, List<Score>> parsedScores) {
    if (score.getScore() <= 0) {
      return null;
    }
    for (HighscoreVersion version : versions) {
      if (version.getChangedPosition() > 0
          && parseVersionScores(version, version.getNewRaw(), game, players, parsedScores).stream().anyMatch(score::matches)
          && parseVersionScores(version, version.getOldRaw(), game, players, parsedScores).stream().noneMatch(score::matches)) {
        return version;
      }
    }
    return null;
  }

  @NonNull
  private List<Score> parseVersionScores(@NonNull HighscoreVersion version, @Nullable String raw, @NonNull Game game, @NonNull PlayerLookup players,
                                         @NonNull Map<String, List<Score>> parsedScores) {
    if (StringUtils.isEmpty(raw)) {
      return Collections.emptyList();
    }
    return parsedScores.computeIfAbsent(raw, r -> highscoreParser.parseScores(version.getCreatedAt(), r, game, players));
  }

  /**
   * The best known date of a score that has no exact one, see {@link #getScoreSummaryWithDates(long, Game, boolean)}:
   * the first time it was recorded. If it is in no version, it is newer than all of them, so the date of the highscore
   * file is used and not the one of the first scan, which may be years ago.
   */
  @NonNull
  public Instant getEstimatedScoreDate(long serverId, @NonNull Game game, @NonNull Score score) {
    Map<String, List<Score>> parsedScores = new HashMap<>();
    PlayerLookup players = new PlayerLookup(serverId);
    for (HighscoreVersion version : getHighscoreVersionsByGame(game.getId()).reversed()) {
      if (parseVersionScores(version, version.getNewRaw(), game, players, parsedScores).stream().anyMatch(score::matches)) {
        return version.getCreatedAt();
      }
    }
    return highscoreRepository.findByGameId(game.getId())
        .map(h -> h.getLastModified() != null ? h.getLastModified() : h.getLastScanned())
        .orElseGet(Instant::now);
  }

  /**
   * A copied table has the same scores as the original, so the anonymous ones belong to the same players.
   */
  public void copyAnonymousPlayers(@NonNull Game original, @NonNull Game copy) {
    try {
      Map<Long, Long> players = highscoreRepository.findByGameId(original.getId())
          .map(h -> AnonymousScores.parse(h.getAnonymousPlayers())).orElse(Collections.emptyMap());
      if (players.isEmpty()) {
        return;
      }
      if (highscoreRepository.findByGameId(copy.getId()).isEmpty()) {
        scanScore(copy, EventOrigin.USER_INITIATED);
      }
      Optional<Highscore> highscore = highscoreRepository.findByGameId(copy.getId());
      if (highscore.isPresent()) {
        Map<Long, Long> mapping = AnonymousScores.parse(highscore.get().getAnonymousPlayers());
        mapping.putAll(players);
        highscore.get().setAnonymousPlayers(AnonymousScores.write(mapping));
        highscoreRepository.saveAndFlush(highscore.get());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the players of the anonymous scores of {}: {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }


  public List<HighscoreVersion> getHighscoreVersionsByGame(int gameId) {
    return highscoreVersionRepository.findByGameIdOrderByCreatedAtDesc(gameId);
  }

  /**
   * The number of recorded score changes and new #1 scores of all games in one query.
   *
   * @return gameId -> [score changes, #1 scores]
   */
  public Map<Integer, int[]> getScoreChangeCountsByGame() {
    Map<Integer, int[]> result = new HashMap<>();
    for (Object[] row : highscoreVersionRepository.countScoreChangesByGame()) {
      result.put(((Number) row[0]).intValue(), new int[]{((Number) row[1]).intValue(), ((Number) row[2]).intValue()});
    }
    return result;
  }

  /**
   * Used for the dashboard widget to show the list of newly created highscores
   */
  public List<Score> getAllHighscoreVersions(@Nullable String initials) {
    List<Score> scores = new ArrayList<>();
    List<HighscoreVersion> all;
    if (!StringUtils.isEmpty(initials)) {
      //the raw data of scores credited to the player may contain "???" instead of the initials
      Map<Long, HighscoreVersion> versions = new LinkedHashMap<>();
      highscoreVersionRepository.findAllByInitials(initials).forEach(v -> versions.put(v.getId(), v));
      highscoreVersionRepository.findAllLimited().stream()
          .filter(v -> v.getNewRaw() != null && v.getNewRaw().contains("???")).forEach(v -> versions.putIfAbsent(v.getId(), v));
      all = new ArrayList<>(versions.values());
      all.sort(Comparator.comparing(HighscoreVersion::getCreatedAt).reversed());
    }
    else {
      all = highscoreVersionRepository.findAllLimited();
    }

    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    PlayerLookup players = new PlayerLookup(serverId);
    for (HighscoreVersion version : all) {
      Game game = gameService.getGame(version.getGameId());
      if (game == null) {
        continue;
      }

      List<Score> versionScores = highscoreParser.parseScores(version.getCreatedAt(), version.getNewRaw(), game, players);
      //change positions start with 1!
      if (version.getChangedPosition() > versionScores.size()) {
        LOG.error("Found invalid change position '{}' for {}", version.getChangedPosition(), version);
      }
      else {
        int changedPos = version.getChangedPosition() - 1;
        Score score = versionScores.get(changedPos);
        if (StringUtils.isEmpty(initials) || initials.trim().equalsIgnoreCase(score.getPlayerInitials().trim())) {
          scores.add(score);
        }
      }

    }
    return scores;
  }

  //--------------------------------------------------------------------

  @NonNull
  public Optional<Highscore> getHighscore(@NonNull Game game, boolean forceScan, EventOrigin eventOrigin) {
    Optional<Highscore> highscore = Optional.empty();
    try {
      highscore = highscoreRepository.findByGameId(game.getId());
      if (forceScan) {
        if (highscore.isEmpty() && !StringUtils.isEmpty(game.getRom())) {
          HighscoreMetadata metadata = scanScore(game, eventOrigin);
          if (metadata != null) {
            return updateHighscore(game, metadata, eventOrigin);
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Error updating highscores for \"{}\"/{}: {}", game.getGameDisplayName(), game.getId(), e.getMessage(), e);
    }
    return highscore;
  }

  @Nullable
  public HighscoreMetadata scanScore(@NonNull Game game, @NonNull EventOrigin eventOrigin) {
    if (!game.isVpxGame() && !game.isFpGame()) {
      SLOG.info("Game " + game.getGameDisplayName() + " is not a VPX or FP game, highscore parsing cancelled.");
      LOG.info("Game {} is not a VPX or FP game, highscore parsing cancelled.", game.getGameDisplayName());
      return null;
    }
    HighscoreMetadata highscoreMetadata = readHighscore(game);
    updateHighscore(game, highscoreMetadata, eventOrigin);
    return highscoreMetadata;
  }

  @NonNull
  public HighscoreMetadata readHighscore(@NonNull Game game) {
    return highscoreResolver.readHighscore(game);
  }

  /**
   * Rules for highscore versioning:
   * - a Highscore record is only created, when an RAW data is present
   * - for the first record Highscore, a version is created too with an empty OLD value
   * - for every newly recorded Highscore, an additional version is stored
   * The method must be synchronized because multiple UI threads access it after a competition creation.
   *
   * @param game        the game to update the highscore for
   * @param metadata    the extracted metadata from the system
   * @param eventOrigin the initiator of the scan, important for update emitting
   * @return the highscore optional if a score could be extracted
   */
  @VisibleForTesting
  protected synchronized Optional<Highscore> updateHighscore(@NonNull Game game, @NonNull HighscoreMetadata metadata, @NonNull EventOrigin eventOrigin) {
    //we don't do anything if not value is extract, this may lead to superflous system calls, but we have time
    if (StringUtils.isEmpty(metadata.getRaw())) {
      return Optional.empty();
    }

    boolean initialScore = false;

    //first highscore parsing situation: store the first record and the first version
    Optional<Highscore> existingHighscore = highscoreRepository.findByGameId(game.getId());
    if (existingHighscore.isEmpty()) {
      initialScore = true;
      Highscore newHighscore = Highscore.forGame(game, metadata);

      //create artificial empty init version
      List<Score> newScores = highscoreParser.parseScores(newHighscore.getLastModified(), newHighscore.getRaw(), game, -1);
      StringBuilder emptyRaw = new StringBuilder("HIGHEST SCORES\n");
      for (Score newScore : newScores) {
        emptyRaw.append("#");
        emptyRaw.append(newScore.getPosition());
        emptyRaw.append(" ");
        emptyRaw.append("???");
        emptyRaw.append("   ");
        emptyRaw.append("0");
        emptyRaw.append("\n");
      }
      newHighscore.setRaw(emptyRaw.toString());
      Highscore updatedNewHighScore = highscoreRepository.saveAndFlush(newHighscore);

      HighscoreVersion highscoreVersion = newHighscore.toVersion(eventOrigin.isAfterGame()
          ? HighscoreVersion.INITIAL_VERSION : HighscoreVersion.INITIAL_VERSION_EXISTING_SCORES, emptyRaw.toString());
      //!!! this is the first highscore version, so the old RAW value must be corrected to NULL
      highscoreVersion.setOldRaw(null);
      highscoreVersionRepository.saveAndFlush(highscoreVersion);

      existingHighscore = Optional.of(updatedNewHighScore);
      SLOG.info("Created new initial highscore record.");
    }

    Highscore newHighscore = Highscore.forGame(game, metadata);
    Highscore oldHighscore = existingHighscore.get();

    //check if there is a difference
    String oldRaw = oldHighscore.getRaw();
    String newRaw = newHighscore.getRaw();

    if (oldRaw == null || newRaw == null) {
      LOG.error("The highscore data of \"{}\" has become invalid, no RAW data can be extracted anymore.", game.getGameDisplayName());
      SLOG.info("The highscore data of \"" + game.getGameDisplayName() + "\" has become invalid, no RAW data can be extracted anymore.");
      return Optional.of(oldHighscore);
    }

    if (oldRaw.equals(newRaw)) {
      LOG.info("Skipped highscore change event for \"{}\" because there was no score change for rom '{}' detected.", game.getGameDisplayName(), game.getRom());
      SLOG.info("Skipped highscore change event for \"" + game.getRom() + "\" because there was no score change for rom '" + game.getRom() + "' detected.");
      return Optional.of(oldHighscore);
    }

    /*
     * Diff calculation:
     * Note that this only determines if the highscore has changed locally and a change event should be fired.
     */
    //new anonymous scores belong to the player of the game, stored before the parsing that resolves them
    String anonymousPlayers = highscoreParser.recordAnonymousScores(oldHighscore, newHighscore.getFilename(), oldRaw, newRaw, game, eventOrigin);
    if (anonymousPlayers != null) {
      oldHighscore.setAnonymousPlayers(anonymousPlayers);
      oldHighscore = highscoreRepository.saveAndFlush(oldHighscore);
    }

    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    List<Score> newScores = highscoreParser.parseScores(newHighscore.getLastModified(), newHighscore.getRaw(), game, serverId);
    List<Score> oldScores = getOrCloneOldHighscores(oldHighscore, game, oldRaw, serverId, newScores);
    List<HighscoreChangeEvent> highscoreChangeEvents = new ArrayList<>();
    //e.g. after the switch to the VPX 10.9 folders next to the table
    boolean fileChanged = !StringUtils.isEmpty(oldHighscore.getFilename()) && !StringUtils.isEmpty(newHighscore.getFilename())
        && !oldHighscore.getFilename().equals(newHighscore.getFilename());
    if (!oldScores.isEmpty()) {
      List<Integer> changedPositions = calculateChangedPositions(game.getGameDisplayName(), oldScores, newScores);
      if (changedPositions.isEmpty()) {
        LOG.info("No highscore change of rom '{}' detected for {}, skipping notification event.", game.getRom(), game);
        SLOG.info("No highscore change of rom '" + game.getRom() + "' detected for " + game + ", skipping notification event.");
      }
      else {
        LOG.info("Calculated changed positions for '{}': {}", game.getRom(), changedPositions);
        SLOG.info("Calculated changed positions for '" + game.getRom() + "': " + changedPositions.stream().map(String::valueOf).collect(Collectors.joining(", ")));
        if (!changedPositions.isEmpty()) {
          List<Score> sharedScores = getScoresOfSharedFile(game, newHighscore.getFilename(), serverId);
          for (Integer changedPosition : changedPositions) {
            //so we have a highscore update, let's decide the distribution
            Score oldScore = oldScores.get(changedPosition - 1);
            Score newScore = newScores.get(changedPosition - 1);

            //archive old existingScore only if it had actual data
            if (!StringUtils.isEmpty(oldRaw)) {
              HighscoreVersion version = oldHighscore.toVersion(changedPosition, newRaw);
              highscoreVersionRepository.saveAndFlush(version);
              LOG.info("Created highscore version for {}, changed position {}", game, changedPosition);
              SLOG.info("Created highscore version for " + game + ", changed position " + changedPosition);
            }

            if (!scoreFilter.isScoreFiltered(newScore)) {
              //finally, fire the update event to notify all listeners
              HighscoreChangeEvent event = new HighscoreChangeEvent(game, oldScore, newScore, newRaw, oldScores.size(), initialScore, eventOrigin);
              //the scores of another file are older, except the ones of known players after a game
              boolean olderScore = fileChanged && (!eventOrigin.isAfterGame() || newScore.getPlayer() == null);
              event.setEventReplay(olderScore || sharedScores.stream().anyMatch(score -> score.matches(newScore)));
              highscoreChangeEvents.add(event);
            }
          }
        }
      }
    }

    /*
     * The old and the new highscores are not matching.
     * Even if no diff was calculated, we update the latest score and generated the highscore card.
     */
    oldHighscore.setRaw(newHighscore.getRaw());
    oldHighscore.setType(newHighscore.getType());
    oldHighscore.setLastScanned(newHighscore.getLastScanned());
    oldHighscore.setLastModified(newHighscore.getLastModified());
    oldHighscore.setFilename(newHighscore.getFilename());
    oldHighscore.setStatus(null);
    oldHighscore.setDisplayName(newHighscore.getDisplayName());
    highscoreRepository.saveAndFlush(oldHighscore);
    LOG.info("Saved updated highscore for {} to Studio database.", game);
    SLOG.info("Saved updated highscore for " + game + " to Studio database.");

    triggerHighscoreChange(highscoreChangeEvents);

    triggerHighscoreUpdate(game, oldHighscore);

    return Optional.of(oldHighscore);
  }

  /**
   * The scores that are already known for the other tables with the same highscore file, e.g. if VPX 10.8 and 10.9 share
   * the nvram folder.
   */
  @NonNull
  private List<Score> getScoresOfSharedFile(@NonNull Game game, @Nullable String filename, long serverId) {
    List<Score> result = new ArrayList<>();
    if (StringUtils.isEmpty(filename) || gameService == null) {
      return result;
    }
    for (Highscore other : highscoreRepository.findByFilename(filename)) {
      if (other.getGameId() == game.getId() || StringUtils.isEmpty(other.getRaw())) {
        continue;
      }
      Game otherGame = gameService.getGame(other.getGameId());
      if (otherGame != null) {
        result.addAll(highscoreParser.parseScores(other.getLastModified(), other.getRaw(), otherGame, serverId));
      }
    }
    return result;
  }

  /**
   * Ensures both score list have the same length.
   *
   * @param newScores
   * @param oldScores
   */
  private void fillScores(int gameId, List<Score> newScores, List<Score> oldScores) {
    while (newScores.size() < oldScores.size()) {
      newScores.add(new Score(Instant.now(), gameId, "???", null, null, 0, newScores.size() + 1));
    }
    while (oldScores.size() < newScores.size()) {
      oldScores.add(new Score(Instant.now(), gameId, "???", null, null, 0, oldScores.size() + 1));
    }
  }

  /**
   * The old highscore may be empty if a competitions did reset them.
   */
  @NonNull
  private List<Score> getOrCloneOldHighscores(Highscore oldHighscore, Game game, String oldRaw, long serverId, List<Score> newScores) {
    List<Score> oldScores = new ArrayList<>();
    if (oldRaw != null) {
      oldScores = highscoreParser.parseScores(oldHighscore.getLastModified(), oldHighscore.getRaw(), game, serverId);
    }
    else {
      for (Score newScore : newScores) {
        Score score = new Score(newScore.getCreatedAt(), newScore.getGameId(), "???", null, "0", 0, newScore.getPosition());
        oldScores.add(score);
      }
    }
    return oldScores;
  }

  public void deleteScores(int gameId, boolean deleteVersions) {
    Optional<Highscore> byGameId = highscoreRepository.findByGameId(gameId);
    byGameId.ifPresent(highscore -> highscoreRepository.deleteById(highscore.getId()));
    LOG.info("Deleted latest highscore for {}", gameId);

    if (deleteVersions) {
      List<HighscoreVersion> versions = getHighscoreVersionsByGame(gameId);
      highscoreVersionRepository.deleteAll(versions);
      LOG.info("Deleted all highscore versions for {}", gameId);
    }
  }

  /**
   * Returns the highscore difference position, starting from 1.
   */
  public List<Integer> calculateChangedPositions(@NonNull String gameDisplayName, @NonNull List<Score> oldScores, @NonNull List<Score> newScores) {
    List<Integer> changes = new ArrayList<>();
    try {
      for (int i = 0; i < newScores.size(); i++) {
        Score newScore = newScores.get(i);
        if (newScore.isSkipped()) {
          continue;
        }

        if (i >= oldScores.size()) {
          LOG.info("The number of score entries of the old scores and the new scores do differ: {} vs. {}, this happens when resetted empty values are filtered.", oldScores.size(), newScores.size());
          continue;
        }


        boolean notFound = oldScores.stream().noneMatch(score -> score.matches(newScore));
        if (notFound) {
          changes.add(newScore.getPosition());
          LOG.info("{}: Calculated changed score [{}] has beaten [{}]", gameDisplayName, newScore, oldScores.get(newScore.getPosition() - 1));
        }
      }
    }
    catch (Exception e) {
      LOG.info("Failed to calculate score change: {}", e.getMessage(), e);
    }
    return changes;
  }

  public int calculateChangedPositionByScore(@NonNull List<Score> oldScores, @NonNull Score newScore) {
    for (int i = 0; i < oldScores.size(); i++) {
      if (oldScores.get(i).getScore() < newScore.getScore()) {
        LOG.info("Calculated changed score at position {}: [{}] has beaten [{}]", i + 1, newScore, oldScores.get(i));
        return i + 1;
      }
    }
    return -1;
  }

  public void setPauseHighscoreEvents(boolean pauseHighscoreEvents) {
    this.pauseHighscoreEvents = pauseHighscoreEvents;
    LOG.info("Setting highscore change events to: {}", pauseHighscoreEvents);
  }

  public void triggerHighscoreChange(@NonNull List<HighscoreChangeEvent> events) {
    if (pauseHighscoreEvents) {
      LOG.info("Skipping highscore change event because change events are paused.");
      return;
    }

    events.sort((o1, o2) -> Long.compare(o2.getNewScore().getScore(), o1.getNewScore().getScore()));
    for (HighscoreChangeEvent event : events) {
      for (HighscoreChangeListener listener : listeners) {
        //a failing listener (e.g. a network error) must not suppress the other listeners
        try {
          listener.highscoreChanged(event);
        }
        catch (Exception e) {
          LOG.error("Highscore change listener {} failed: {}", listener.getClass().getSimpleName(), e.getMessage(), e);
        }
      }
    }
  }

  private void triggerHighscoreUpdate(@NonNull Game game, @NonNull Highscore highscore) {
    if (pauseHighscoreEvents) {
      LOG.info("Skipping highscore update event because update events are paused.");
      return;
    }

    for (HighscoreChangeListener listener : new ArrayList<>(listeners)) {
      listener.highscoreUpdated(game, highscore);
    }
  }

  public void addHighscoreChangeListener(@NonNull HighscoreChangeListener listener) {
    this.listeners.add(listener);
    LOG.info("Registered highscore change listener: {}", listener.getClass().getSimpleName());
  }

  @Override
  public void afterPropertiesSet() {
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }

  public void setGameService(GameService gameService) {
    this.gameService = gameService;
  }

}
