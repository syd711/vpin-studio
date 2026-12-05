package de.mephisto.vpin.server.inputs;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DoublePressTrackerTest {

  @Test
  void secondPressWithinIntervalIsDoublePress() {
    DoublePressTracker tracker = new DoublePressTracker();
    assertThat(tracker.registerPress("A", 1000, 500)).isFalse();
    assertThat(tracker.registerPress("A", 1400, 500)).isTrue();
  }

  @Test
  void secondPressAfterIntervalStartsNewPair() {
    DoublePressTracker tracker = new DoublePressTracker();
    assertThat(tracker.registerPress("A", 1000, 500)).isFalse();
    assertThat(tracker.registerPress("A", 1600, 500)).isFalse();
    assertThat(tracker.registerPress("A", 1900, 500)).isTrue();
  }

  @Test
  void thirdPressDoesNotTriggerAgain() {
    DoublePressTracker tracker = new DoublePressTracker();
    tracker.registerPress("A", 1000, 500);
    assertThat(tracker.registerPress("A", 1100, 500)).isTrue();
    assertThat(tracker.registerPress("A", 1200, 500)).isFalse();
  }

  @Test
  void keysAreTrackedSeparately() {
    DoublePressTracker tracker = new DoublePressTracker();
    tracker.registerPress("A", 1000, 500);
    assertThat(tracker.registerPress("B", 1100, 500)).isFalse();
    assertThat(tracker.registerPress("A", 1200, 500)).isTrue();
  }

  @Test
  void clearForgetsPendingPresses() {
    DoublePressTracker tracker = new DoublePressTracker();
    tracker.registerPress("A", 1000, 500);
    tracker.clear();
    assertThat(tracker.registerPress("A", 1100, 500)).isFalse();
  }

  @Test
  void actionKeyIsHiddenUntilDoublePressed() {
    assertThat(InputEventService.actionKey("A", false, false)).isEqualTo("A");
    assertThat(InputEventService.actionKey("A", true, false)).isNull();
    assertThat(InputEventService.actionKey("A", true, true)).isEqualTo("A");
    assertThat(InputEventService.actionKey(null, true, true)).isNull();
  }
}
