package de.mephisto.vpin.server;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.popper.PopperSettings;
import de.mephisto.vpin.server.assets.AssetRepository;
import de.mephisto.vpin.server.assets.AssetService;
import de.mephisto.vpin.server.backups.BackupService;
import de.mephisto.vpin.server.backups.adapters.TableBackupAdapterFactory;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.competitions.CompetitionsRepository;
import de.mephisto.vpin.server.frontend.FrontendResource;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusEventsResource;
import de.mephisto.vpin.server.games.*;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.parsing.HighscoreParsingService;
import de.mephisto.vpin.server.players.PlayerRepository;
import de.mephisto.vpin.server.playlists.PlaylistMediaService;
import de.mephisto.vpin.server.system.SystemService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract public class AbstractVPinServerTest {
    private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final String EM_TABLE_NAME = "Baseball (1970).vpx";
  public static final String EM_ROM_NAME = "Baseball_1970";
  public static final String EM_B2S_NAME = "Baseball (1970).directb2s";
  public static final File EM_TABLE = new File("../testsystem/vPinball/VisualPinball/Tables/" + EM_TABLE_NAME);

  public static final String VPREG_TABLE_NAME = "Jaws.vpx";
  public static final String VPREG_ROM_NAME = "Jaws";
  public static final String VPREG_B2S_NAME = "Jaws.directb2s";
  public static final File VPREG_TABLE = new File("../testsystem/vPinball/VisualPinball/Tables/" + VPREG_TABLE_NAME);

  public static final String NVRAM_TABLE_NAME = "Twister (1996).vpx";
  public static final String NVRAM_B2S_NAME = "Twister (1996).directb2s";
  public static final String NVRAM_ROM_NAME = "twst_405";
  public static final File NVRAM_TABLE = new File("../testsystem/vPinball/VisualPinball/Tables/" + NVRAM_TABLE_NAME);

  public static final List<String> ROM = Arrays.asList(EM_ROM_NAME, VPREG_ROM_NAME, NVRAM_ROM_NAME);
  public static final List<String> TABLE_NAMES = Arrays.asList(EM_TABLE_NAME, VPREG_TABLE_NAME, NVRAM_TABLE_NAME);

  static {
    SystemService.RESOURCES = "../resources/";
    Features.MANIA_ENABLED = false;
  }

  @Autowired
  protected FrontendService frontendService;

  @Autowired
  protected GameService gameService;

  @Autowired
  protected GameMediaService gameMediaService;

  @Autowired
  protected PlaylistMediaService playlistMediaService;

  @Autowired
  private GameDetailsRepositoryService gameDetailsRepositoryService;

  @Autowired
  private GameCachingService gameCachingService;

  @Autowired
  protected SystemService systemService;

  @Autowired
  protected CompetitionService competitionService;

  @Autowired
  protected CompetitionsRepository competitionsRepository;

  @Autowired
  protected PlayerRepository playerRepository;

  @Autowired
  protected AssetRepository assetRepository;

  @Autowired
  protected AssetService assetService;

  @Autowired
  protected HighscoreService highscoreService;

  @Autowired
  protected FrontendStatusEventsResource frontendStatusEventsResource;

  @Autowired
  protected HighscoreParsingService highscoreParsingService;

  @Autowired
  protected FrontendResource frontendResource;

  @Autowired
  protected TableBackupAdapterFactory tableBackupAdapterFactory;

  @Autowired
  protected BackupService backupService;

  /**
   * To force usage of a given Frontend
   */
  protected GameEmulator buildGameEmulator() {
    GameEmulator emulator = new GameEmulator();
    emulator.setDescription("VPX");
    emulator.setType(EmulatorType.VisualPinball);
    emulator.setSafeName("VPX");
    emulator.setName("VPX");
    emulator.setInstallationDirectory("../testsystem/vPinball/VisualPinball/");
    emulator.setMameDirectory("../testsystem/vPinball/VisualPinball/VPinMAME/");
    emulator.setRomDirectory("../testsystem/vPinball/VisualPinball/VPinMAME/roms/");
    emulator.setMediaDirectory("../testsystem/vPinball/PinUPSystem/POPMedia");
    emulator.setGamesDirectory("../testsystem/vPinball/VisualPinball/Tables/");
    emulator.setGameExt("vpx");

    return emulator;
  }

  public void setupSystem(FrontendType frontendType) {
    systemService.setFrontendType(frontendType);
    // notify frontendService 
    frontendService.afterPropertiesSet();
    System.setProperty("java.awt.headless", "true");
    setupSystem();
  }

  public void setupSystem() {
    try {
      frontendService.deleteGames(1);
      clearVPinStudioDatabase();

      // configure popper global settings for tests
      JsonSettings settings = frontendService.getSettings();
      if (settings instanceof PopperSettings) {
        PopperSettings popperSettings = (PopperSettings) settings;
        popperSettings.setGlobalMediaDir("../testsystem/vPinball/PinUPSystem/POPMedia/Default");
        frontendService.saveSettings(popperSettings);
      }

      frontendService.importGame(EM_TABLE, 1);
      frontendService.importGame(VPREG_TABLE, 1);
      frontendService.importGame(NVRAM_TABLE, 1);
    }
    catch (Exception e) {
      LOG.error("Failed to setup test system: {}", e.getMessage(), e);
    }
  }

  protected void clearVPinStudioDatabase() {
    gameDetailsRepositoryService.deleteAll();
    competitionsRepository.deleteAll();
    assetRepository.deleteAll();
    playerRepository.deleteAll();
    // the ids of deleted games are reused, a cached game would be returned without creating its game details again
    gameCachingService.clearCache();
  }

  protected Competition createOfflineCompetition(String filename) {
    int emuId = 1;
    Game game = gameService.getGameByFilename(emuId, filename);

    Competition competition = new Competition();
    competition.setGameId(game.getId());
    competition.setType(CompetitionType.OFFLINE.name());
    competition.setName(String.valueOf(OffsetDateTime.now().toInstant().toEpochMilli()));
    competition.setStartDate(Instant.now());
    competition.setEndDate(Instant.now());

    return competitionService.save(competition);
  }

}
