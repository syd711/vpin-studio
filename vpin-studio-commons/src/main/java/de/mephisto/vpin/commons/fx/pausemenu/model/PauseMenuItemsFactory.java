package de.mephisto.vpin.commons.fx.pausemenu.model;

import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.pausemenu.AchievementsMenuItemController;
import de.mephisto.vpin.commons.fx.pausemenu.PauseMenu;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.connectors.vps.model.VpsTutorialUrls;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.achievements.AchievementsSettings;
import de.mephisto.vpin.restclient.competitions.CompetitionRepresentation;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.PauseMenuSettings;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.commons.utils.PlayerAvatars;
import de.mephisto.vpin.restclient.system.FeaturesInfo;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.scene.image.Image;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static de.mephisto.vpin.commons.fx.ServerFX.client;

public class PauseMenuItemsFactory {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static String TUTORIALS_URL = "https://assets.vpin-mania.net/tutorials/kongedam/";

  public static List<PauseMenuItem> createPauseMenuItems(@NonNull PauseMenuState state, @Nullable VPinScreen cardScreen, @NonNull FrontendMediaRepresentation frontendMedia) {
    GameRepresentation game = state.getGame();
    PauseMenuSettings pauseMenuSettings = client.getJsonPreference(PreferenceNames.PAUSE_MENU_SETTINGS, PauseMenuSettings.class);

    // get application features
    FeaturesInfo Features = ServerFX.client.getSystemService().getFeatures();

    List<PauseMenuItem> pauseMenuItems = new ArrayList<>();
    PauseMenuItem item = new PauseMenuItem(PauseMenuItemTypes.exit, Messages.get("pausemenu.items_factory.continue"), Messages.get("pausemenu.items_factory.continue_game"), new Image(PauseMenu.class.getResourceAsStream("continue.png")));
    pauseMenuItems.add(item);

    if (pauseMenuSettings.isShowPlayerSwitcher()) {
      PauseMenuItem playerItem = createPlayerSwitchItem();
      if (playerItem != null) {
        pauseMenuItems.add(playerItem);
      }
    }

    if (state.isScoreSubmitterEnabled()) {
      Optional<CompetitionRepresentation> first = client.getCompetitionService().getWeeklyCompetitions().stream().filter(c -> c.getGameId() == game.getId()).findFirst();
      PauseMenuItem scoreSubmitterItem = new PauseMenuItem(PauseMenuItemTypes.wovp, Messages.get("pausemenu.items_factory.world_of_virtual_pinball"), Messages.get("pausemenu.items_factory.score_submitter_for_world_of_virtual_pinball"), new Image(PauseMenu.class.getResourceAsStream("wovp-wheel.png")));
      scoreSubmitterItem.setCompetition(first.get());
      pauseMenuItems.add(scoreSubmitterItem);
    }

    if (pauseMenuSettings.isShowIscoredScores() && Features.ISCORED_ENABLED) {
      List<CompetitionRepresentation> competitions = client.getCompetitionService().getIScoredSubscriptions();
      for (CompetitionRepresentation competition : competitions) {
        if (competition.isActive()
            && !StringUtils.isEmpty(game.getExtTableId())
            && String.valueOf(competition.getVpsTableId()).equalsIgnoreCase(String.valueOf(game.getExtTableId()))
            && String.valueOf(competition.getVpsTableVersionId()).equals(String.valueOf(game.getExtTableVersionId()))) {
          PauseMenuItem iScoredItem = new PauseMenuItem(PauseMenuItemTypes.iScored, Messages.get("pausemenu.items_factory.iscored"), Messages.get("pausemenu.items_factory.iscored_game_room_scores"), new Image(PauseMenu.class.getResourceAsStream("iscored.png")));
          iScoredItem.setCompetition(competition);
          pauseMenuItems.add(iScoredItem);
        }
      }
    }

    if (pauseMenuSettings.isShowManiaScores() && Features.MANIA_ENABLED) {
      VpsTableVersion tableVersion = client.getVpsService().getVpsTableVersion(game.getExtTableId(), game.getExtTableVersionId());
      if (tableVersion != null) {
        PauseMenuItem maniaItem = new PauseMenuItem(PauseMenuItemTypes.maniaScores, Messages.get("pausemenu.items_factory.vpin_mania"), Messages.get("pausemenu.items_factory.vpin_mania_scores"), new Image(PauseMenu.class.getResourceAsStream("mania-wheel.png")));
        pauseMenuItems.add(maniaItem);

        CompetitionRepresentation competition = new CompetitionRepresentation();
        competition.setType(CompetitionType.MANIA.name());
        competition.setName(Messages.get("pausemenu.items_factory.vpin_mania_scores"));
        competition.setGameId(game.getId());
        maniaItem.setCompetition(competition);
      }
    }

    if (!game.isCardDisabled()) {
      item = new PauseMenuItem(PauseMenuItemTypes.highscores, Messages.get("pausemenu.items_factory.highscores"), Messages.get("pausemenu.items_factory.highscore_card"), new Image(PauseMenu.class.getResourceAsStream("highscores.png")));
      pauseMenuItems.add(item);
    }

    if (pauseMenuSettings.isShowAchievements() && isAchievementsAvailable(game)) {
      item = new PauseMenuItem(PauseMenuItemTypes.achievements, Messages.get("pausemenu.items_factory.achievements"), Messages.get("pausemenu.items_factory.achievements_of_this_table"), new Image(PauseMenu.class.getResourceAsStream("achievements.png")));
      pauseMenuItems.add(item);
    }

    //only load the media of those screens that are not the highscore card screen or if no highscore card screen is set
    if (cardScreen == null || !cardScreen.equals(VPinScreen.GameInfo)) {
      if (pauseMenuSettings.isShowInfoCard()) {
        loadMedia(game, pauseMenuItems, PauseMenuItemTypes.info, VPinScreen.GameInfo, frontendMedia, Messages.get("pausemenu.items_factory.instructions"), Messages.get("pausemenu.items_factory.info_card"), "infocard.png", "tutorial.png");
      }
    }
    if (cardScreen == null || !cardScreen.equals(VPinScreen.Other2)) {
      loadMedia(game, pauseMenuItems, PauseMenuItemTypes.info, VPinScreen.Other2, frontendMedia, Messages.get("pausemenu.items_factory.instructions"), Messages.get("pausemenu.items_factory.info"), "infocard.png", "tutorial.png");
    }
    if (cardScreen == null || !cardScreen.equals(VPinScreen.GameHelp)) {
      if (pauseMenuSettings.isShowRules()) {
        loadMedia(game, pauseMenuItems, PauseMenuItemTypes.help, VPinScreen.GameHelp, frontendMedia, Messages.get("pausemenu.items_factory.rules"), Messages.get("pausemenu.items_factory.table_rules"), "rules.png", "rules.png");
      }
    }

    if (pauseMenuSettings.isShowTutorials() && (!pauseMenuSettings.isTutorialsOnScreen() || state.isTutorialScreenMissing())) {
      createTutorialEntries(game, pauseMenuSettings, pauseMenuItems);
    }

    if (pauseMenuSettings.isShowTodos()) {
      PauseMenuItem todoItem = new PauseMenuItem(PauseMenuItemTypes.todos, Messages.get("pausemenu.items_factory.todo_list"), Messages.get("pausemenu.items_factory.todo_list_for_this_table"), new Image(PauseMenu.class.getResourceAsStream("todo.png")));
      pauseMenuItems.add(todoItem);
    }

    return pauseMenuItems;
  }

  /**
   * The player switcher, only with two or more players. "Start" switches to the next player.
   */
  @Nullable
  private static PauseMenuItem createPlayerSwitchItem() {
    try {
      if (client.getPlayerService().getPlayers().size() < 2) {
        return null;
      }
      PlayerRepresentation active = client.getPlayerService().getActivePlayer();
      if (active == null) {
        return null;
      }
      PauseMenuItem item = new PauseMenuItem(PauseMenuItemTypes.playerSwitch, Messages.get("pausemenu.items_factory.player"), null, null);
      applyActivePlayer(item, active);
      return item;
    }
    catch (Exception e) {
      LOG.warn("Failed to create the player switcher for the pause menu: {}", e.getMessage());
      return null;
    }
  }

  /**
   * Shows the given player as active player on the player switcher item.
   */
  public static void applyActivePlayer(@NonNull PauseMenuItem item, @NonNull PlayerRepresentation active) {
    item.setDescription(Messages.get("pausemenu.items_factory.player_active", StringUtils.defaultIfBlank(active.getName(), active.getInitials())));
    item.setImage(PlayerAvatars.createBadge(client, active));
  }

  /**
   * The achievements entry needs a ROM and a player that tracks achievements.
   */
  private static boolean isAchievementsAvailable(@NonNull GameRepresentation game) {
    try {
      if (AchievementsMenuItemController.romOf(game) == null) {
        return false;
      }
      AchievementsSettings settings = client.getJsonPreference(PreferenceNames.ACHIEVEMENTS_SETTINGS, AchievementsSettings.class);
      return settings.isEnabled() && AchievementsMenuItemController.trackedPlayer() != null;
    }
    catch (Exception e) {
      LOG.warn("Failed to check achievements for the pause menu: {}", e.getMessage());
      return false;
    }
  }

  private static void createTutorialEntries(GameRepresentation game, PauseMenuSettings pauseMenuSettings, List<PauseMenuItem> pauseMenuItems) {
    PauseMenuItem item;
    List<VpsTutorialUrls> videoTutorials = getVideoTutorials(game, pauseMenuSettings);
    for (VpsTutorialUrls videoTutorial : videoTutorials) {
      item = new PauseMenuItem(PauseMenuItemTypes.help, Messages.get("pausemenu.items_factory.tutorial"), Messages.get("pausemenu.items_factory.tutorial_colon") + videoTutorial.getTitle(), new Image(PauseMenu.class.getResourceAsStream("tutorial.png")));
      String videoUrl = createVideoUrl(game);
      item.setVideoUrl(videoUrl);
      LOG.info("\"" + game.getGameDisplayName() + "\": found tutorial video " + videoUrl);
      String url = "https://img.youtube.com/vi/" + videoTutorial.getYoutubeId() + "/0.jpg";
      item.setDataImageUrl(url);
      pauseMenuItems.add(item);
    }
  }

  public static String createVideoUrl(GameRepresentation game) {
    return TUTORIALS_URL + game.getExtTableId() + ".mp4";
  }

  /**
   * Tutorials can be downloaded as media of the table, this copy is used then instead of streaming the video again.
   * The download has the name of the table, so it is recognized by its size. Must not be called on the FX thread.
   */
  @NonNull
  public static String resolveVideoUrl(@NonNull String videoUrl, @Nullable FrontendMediaRepresentation frontendMedia) {
    if (!videoUrl.startsWith(TUTORIALS_URL) || frontendMedia == null || findVideos(frontendMedia).isEmpty()) {
      return videoUrl;
    }
    try (HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()) {
      HttpRequest request = HttpRequest.newBuilder(URI.create(videoUrl)).timeout(Duration.ofSeconds(3)).method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
      HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
      long size = response.statusCode() == 200 ? response.headers().firstValueAsLong("Content-Length").orElse(-1) : -1;
      FrontendMediaItemRepresentation download = findDownloadedVideo(frontendMedia, size);
      if (download != null) {
        LOG.info("Using the downloaded tutorial \"{}\" of screen {}.", download.getName(), download.getScreen());
        return client.getURL(download.getUri() + "/" + URLEncoder.encode(download.getName(), Charset.defaultCharset()));
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to check for a downloaded copy of {}: {}", videoUrl, e.getMessage());
    }
    return videoUrl;
  }

  @Nullable
  static FrontendMediaItemRepresentation findDownloadedVideo(@NonNull FrontendMediaRepresentation frontendMedia, long size) {
    return size <= 0 ? null : findVideos(frontendMedia).stream().filter(item -> item.getSize() == size).findFirst().orElse(null);
  }

  private static List<FrontendMediaItemRepresentation> findVideos(@NonNull FrontendMediaRepresentation frontendMedia) {
    return frontendMedia.getMedia().values().stream()
        .flatMap(List::stream)
        .filter(item -> item.getMimeType() != null && item.getMimeType().startsWith("video/"))
        .toList();
  }

  public static List<VpsTutorialUrls> getVideoTutorials(@NonNull GameRepresentation game, @NonNull PauseMenuSettings pauseMenuSettings) {
    List<VpsTutorialUrls> tutorials = new ArrayList<>();
    String extTableId = game.getExtTableId();
    if (!StringUtils.isEmpty(extTableId)) {
      VpsTable tableById = ServerFX.client.getVpsService().getTableById(extTableId);
      if (tableById != null) {
        List<VpsTutorialUrls> tutorialFiles = tableById.getTutorialFiles();
        if (tutorialFiles != null && !tutorialFiles.isEmpty()) {
          for (VpsTutorialUrls tutorialFile : tutorialFiles) {
            if (!StringUtils.isEmpty(tutorialFile.getYoutubeId()) && tutorialFile.getAuthors().contains("Kongedam")) {
              tutorials.add(tutorialFile);
            }
          }
        }
      }
      else {
        LOG.warn("The table \"" + game.getGameDisplayName() + "\" is not mapped against VPS, no additional tutorials links will be loaded.");
      }
    }
    return tutorials;
  }

  private static boolean excludeTutorial(List<String> authorAllowList, VpsTutorialUrls tutorialFile) {
    if (authorAllowList.isEmpty()) {
      return false;
    }

    List<String> authors = tutorialFile.getAuthors();
    if (!authorAllowList.isEmpty()) {
      for (String author : authors) {
        if (authorAllowList.contains(author.toLowerCase())) {
          return false;
        }
      }
    }

    return true;
  }

  private static void loadMedia(GameRepresentation game, List<PauseMenuItem> pauseMenuItems, PauseMenuItemTypes pauseType, VPinScreen screen, FrontendMediaRepresentation frontendMedia, String title, String text, String pictureImage, String videoImage) {
    List<FrontendMediaItemRepresentation> mediaItems = frontendMedia.getMediaItems(screen);
    for (FrontendMediaItemRepresentation mediaItem : mediaItems) {
      String mimeType = mediaItem.getMimeType();
      String baseType = mimeType.split("/")[0];
      if (baseType.equals("image")) {
        PauseMenuItem item = new PauseMenuItem(pauseType, title, text, new Image(PauseMenu.class.getResourceAsStream(pictureImage)));
        String url = ServerFX.client.getURL(mediaItem.getUri() + "/" + URLEncoder.encode(mediaItem.getName(), Charset.defaultCharset()));
        item.setDataImageUrl(url);
        pauseMenuItems.add(item);
      }
      else if (baseType.equals("video")) {
        PauseMenuItem item = new PauseMenuItem(pauseType, title, text, new Image(PauseMenu.class.getResourceAsStream(videoImage)));
        String url = ServerFX.client.getURL(mediaItem.getUri() + "/" + URLEncoder.encode(mediaItem.getName(), Charset.defaultCharset()));
        item.setVideoUrl(url);
        pauseMenuItems.add(item);
      }
    }
  }
}
