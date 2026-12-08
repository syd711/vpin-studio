package de.mephisto.vpin.server.mania;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.mania.ManiaChallengeParticipation;
import de.mephisto.vpin.restclient.mania.ManiaChallengesResult;
import org.jspecify.annotations.NonNull;
import de.mephisto.vpin.server.competitions.mania.ManiaChallengeCompetitionSynchronizer;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Keeps the VPin Mania Discord challenges in sync with the competitions of type MANIA_CHALLENGE.
 */
@Service
public class ManiaChallengesService implements InitializingBean, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(ManiaChallengesService.class);

  @Autowired
  private PreferencesService preferencesService;

  private static final Duration SYNC_INTERVAL = Duration.ofMinutes(60);

  @Autowired
  private ManiaChallengeCompetitionSynchronizer maniaChallengeCompetitionSynchronizer;

  @Autowired
  private ThreadPoolTaskScheduler scheduler;

  public boolean synchronize(boolean forceReload) {
    return maniaChallengeCompetitionSynchronizer.synchronizeChallenges(forceReload);
  }

  public ManiaChallengesResult getChallenges(boolean forceReload) {
    return maniaChallengeCompetitionSynchronizer.getChallenges(forceReload);
  }

  public ManiaChallengesResult updateParticipation(@NonNull ManiaChallengeParticipation participation) throws Exception {
    return maniaChallengeCompetitionSynchronizer.updateParticipation(participation);
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.MANIA_SETTINGS.equals(propertyName)) {
      new Thread(() -> {
        Thread.currentThread().setName("VPin Mania Challenges Synchronizer");
        synchronize(false);
      }).start();
    }
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    if (Features.MANIA_ENABLED) {
      preferencesService.addChangeListener(this);
    }
    LOG.info("Initialized {}", this.getClass().getSimpleName());
  }

  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    if (Features.MANIA_ENABLED) {
      new Thread(() -> {
        Thread.currentThread().setName("VPin Mania Challenges Synchronizer");
        synchronize(false);
      }).start();

      //pick up new challenges and remove the competitions of challenges that have been finished in the meantime
      scheduler.scheduleAtFixedRate(this::runPeriodicSync, Instant.now().plus(SYNC_INTERVAL), SYNC_INTERVAL);
    }
  }

  private void runPeriodicSync() {
    //never synchronize while a table is played: the sync may reset highscores and rewrite the table data
    if (SystemService.isPinballEmulatorRunning()) {
      LOG.info("Skipped periodic VPin Mania challenges sync, an emulator is running.");
      return;
    }
    if (!synchronize(false)) {
      //VPin Mania is not available, at least remove the competitions that have passed their end date
      maniaChallengeCompetitionSynchronizer.runFinishedChallengesCheck();
    }
  }
}
