package de.mephisto.vpin.server.listeners;

import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.fx.notifications.Notification;
import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.cards.CardSettings;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.notifications.NotificationSettings;
import de.mephisto.vpin.restclient.representations.PreferenceEntryRepresentation;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.frontend.*;
import de.mephisto.vpin.server.games.*;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.cards.CardService;
import de.mephisto.vpin.server.notifications.NotificationService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.util.ServerMessages;
import javafx.application.Platform;

import java.io.File;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class DefaultTableAndFrontendStatusChangeListenerImpl implements InitializingBean, TableStatusChangeListener, FrontendStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(DefaultTableAndFrontendStatusChangeListenerImpl.class);
  public static final int EXIT_DELAY = 6000;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private VPinScreenService vpinScreenService;

  @Autowired
  private DiscordService discordService;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private GameService gameService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private NotificationService notificationService;

  /** the time of the last launch event */
  private volatile long lastLaunch;

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    Game game = event.getGame();
    lastLaunch = TableStatusChangedEvent.getEventTime(event);

    boolean pupPackDisabled = pupPacksService.isPupPackDisabled(game);
    if (pupPackDisabled && event.getOrigin().equals(TableStatusChangedOrigin.ORIGIN_POPPER)) {
      pupPacksService.writePUPHideNext(game);
    }

    discordService.setActivity(game.getGameDisplayName());
    highscoreService.scanScore(game, EventOrigin.TABLE_LAUNCH_EVENT);

    try {
      //rescan highscore of last game in case Discord was offline
      int activeTableId = (int) preferencesService.getPreferenceValue(PreferenceNames.ACTIVE_GAME);
      if (activeTableId >= 0) {
        Game lastGamePlayed = gameService.getGame(activeTableId);
        if (lastGamePlayed != null && lastGamePlayed.getId() != game.getId()) {
          highscoreService.scanScore(lastGamePlayed, EventOrigin.TABLE_EXIT_EVENT);
        }
      }
      preferencesService.savePreference(PreferenceNames.ACTIVE_GAME, game.getId(), false);
    }
    catch (Exception e) {
      LOG.info("Failed to refresh game: {}", e.getMessage(), e);
    }

    //with a frontend, only its own launches show the card. Standalone mode has none, all tables are launched by the Studio
    if (event.getOrigin().equals(TableStatusChangedOrigin.ORIGIN_POPPER)
        || (Features.IS_STANDALONE && event.getOrigin().equals(TableStatusChangedOrigin.ORIGIN_STUDIO))) {
      showTableStartupScreens(game);
    }
  }

  private void showTableStartupScreens(Game game) {
    try {
      PreferenceEntryRepresentation preference = ServerFX.client.getPreferenceService().getPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS);
      String value = preference.getValue();
      CardSettings cardSettings = JsonSettings.fromJson(CardSettings.class, value);

      String popperScreen = cardSettings.getPopperScreen();
      if (popperScreen != null && !popperScreen.isEmpty()) {
        VPinScreen screen = VPinScreen.valueOf(popperScreen);
        FrontendMediaItem defaultMediaItem = frontendService.getDefaultMediaItem(game, screen);
        if (defaultMediaItem != null && defaultMediaItem.getFile().exists()
            //the score view and topper usually have other media in Standalone mode
            && (!Features.IS_STANDALONE || CardService.isGeneratedCard(defaultMediaItem.getFile()))) {
          Platform.runLater(() -> {
            FrontendPlayerDisplay pupPlayerDisplay = null;
            if (cardSettings.isNotificationOnPopperScreen()) {
              if (Features.IS_STANDALONE) {
                pupPlayerDisplay = vpinScreenService.getRecordingScreenDisplay(VpxMediaFiles.getStandaloneScreen(screen), game);
              }
              else {
                frontendService.getFrontendPlayerDisplays(true);
                pupPlayerDisplay = vpinScreenService.getScreenDisplay(screen);
              }
            }
            FrontendPlayerDisplay display = pupPlayerDisplay;
            ServerFX.ifAvailable(fx -> fx.showHighscoreCard(cardSettings, display, defaultMediaItem.getMimeType(), defaultMediaItem.getFile()));
          });
        }
      }
    }
    catch (Exception e) {
      LOG.info("Error showing highscore card: {}", e.getMessage(), e);
    }
  }

  /**
   * Waits until the highscores have been written.
   */
  @Override
  public boolean isTableExitSlow() {
    return true;
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    Game game = event.getGame();
    LOG.info("Executing table exit commands for '{}'", game);
    SLOG.info("Executing table exit commands for '" + game + "'");
    //the next table may have been launched already, since other listeners are processed before
    if (lastLaunch <= TableStatusChangedEvent.getEventTime(event)) {
      discordService.setActivity(null);
    }

    long delay = EXIT_DELAY - event.getEventAgeMs();
    if (delay > 0) {
      LOG.info("Starting {}ms update delay before updating highscores.", delay);
      SLOG.info("Starting " + delay + "ms update delay before updating highscores.");
      try {
        Thread.sleep(delay);
      }
      catch (InterruptedException e) {
        //ignore
      }
      LOG.info("Finished {}ms update delay, updating highscores.", delay);
      SLOG.info("Finished " + delay + "ms update delay, updating highscores.");
    }
    else {
      LOG.info("Skipped highscore update delay, already exceeded.");
      SLOG.info("Skipped highscore update delay, already exceeded.");
    }

    highscoreService.scanScore(game, EventOrigin.TABLE_EXIT_EVENT);
    if (game.isVpxGame() && notificationService.isEnabled(NotificationSettings::isHighscoreCheckedNotification)) {
      File wheelImage = frontendService.getNotificationIcon(game);
      Notification notification = NotificationFactory.createNotification(wheelImage, game.getGameDisplayName(), ServerMessages.get("notification.highscore.scan_finished", ServerMessages.resolveLocalLocale()));
      notificationService.showNotification(notification);
    }
  }

  @Override
  public void frontendLaunched() {
    LOG.info("Frontend launch event");
    int activeTableId = (int) preferencesService.getPreferenceValue(PreferenceNames.ACTIVE_GAME);
    if (activeTableId >= 0) {
      Game game = gameService.getGame(activeTableId);
      if (game != null) {
        highscoreService.scanScore(game, EventOrigin.FRONTEND_LAUNCH_EVENT);
      }
    }
  }

  @Override
  public void frontendExited() {
    LOG.info("Frontend exit event");
    discordService.setActivity(null);
  }

  @Override
  public void frontendRestarted() {
    LOG.info("Frontend restarted event");
    discordService.setActivity(null);
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    frontendStatusService.addTableStatusChangeListener(this);
    frontendStatusService.addFrontendStatusChangeListener(this);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
