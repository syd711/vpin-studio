package de.mephisto.vpin.server.achievements;

import de.mephisto.vpin.server.achievements.model.AchievementPlayerState;
import de.mephisto.vpin.server.achievements.rules.PlayerProgress;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * An unreadable JSON column must never be replaced by the empty value the getters return for it.
 */
public class AchievementStateStoreTest {

  private static final String CORRUPT = "{\"broken\":";

  private final AchievementStateStore store = new AchievementStateStore();

  private static AchievementPlayerState state() {
    AchievementPlayerState state = new AchievementPlayerState();
    state.setPlayerId(1L);
    return state;
  }

  @Test
  public void readableStateIsUpdated() {
    AchievementPlayerState state = state();
    store.checkWritable(state);

    store.updateFieldBest(state, "afm_113", Map.of("Ramps", 5L));
    store.updateFieldBest(state, "afm_113", Map.of("Ramps", 3L, "Loops", 2L));
    assertThat(store.getFieldBest(state).get("afm_113")).containsEntry("Ramps", 5L).containsEntry("Loops", 2L);

    store.setBadges(state, Set.of("first_game"));
    assertThat(store.getBadges(state)).containsExactly("first_game");

    PlayerProgress progress = new PlayerProgress();
    progress.romsPlayed.add("afm_113");
    store.applyProgress(state, progress);
    assertThat(store.getRomsPlayed(state)).containsExactly("afm_113");
    store.checkWritable(state);
  }

  @Test
  public void corruptFieldBestIsNotOverwritten() {
    AchievementPlayerState state = state();
    state.setFieldBest(CORRUPT);

    assertThat(store.getFieldBest(state)).isEmpty();
    assertThatThrownBy(() -> store.checkWritable(state)).isInstanceOf(AchievementStateStore.CorruptStateException.class);
    assertThatThrownBy(() -> store.updateFieldBest(state, "afm_113", Map.of("Ramps", 5L)))
        .isInstanceOf(AchievementStateStore.CorruptStateException.class);
    assertThat(state.getFieldBest()).isEqualTo(CORRUPT);
  }

  @Test
  public void corruptBadgesAreNotOverwritten() {
    AchievementPlayerState state = state();
    state.setBadges(CORRUPT);

    assertThatThrownBy(() -> store.setBadges(state, Set.of("first_game")))
        .isInstanceOf(AchievementStateStore.CorruptStateException.class);
    assertThat(state.getBadges()).isEqualTo(CORRUPT);
  }

  @Test
  public void corruptTallyIsNotOverwritten() {
    AchievementPlayerState state = state();
    state.setGlobalTally(CORRUPT);
    state.setRomsPlayed(AchievementStateStore.write(List.of("afm_113")));

    PlayerProgress progress = store.toProgress(state, List.of());
    assertThat(progress.globalTally).isEmpty();
    assertThatThrownBy(() -> store.applyProgress(state, progress))
        .isInstanceOf(AchievementStateStore.CorruptStateException.class);
    assertThat(state.getGlobalTally()).isEqualTo(CORRUPT);
  }
}
