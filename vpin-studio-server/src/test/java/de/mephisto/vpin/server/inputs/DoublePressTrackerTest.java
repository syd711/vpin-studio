package de.mephisto.vpin.server.inputs;

import org.junit.jupiter.api.Test;

import java.util.List;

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

  @Test
  void keyBoundToSingleAndDoublePressIsDetected() {
    List<InputEventService.Binding> bindings = List.of(
        new InputEventService.Binding("A", false),
        new InputEventService.Binding("A", true),
        new InputEventService.Binding("B", false),
        new InputEventService.Binding("C", true),
        new InputEventService.Binding("D", false),
        new InputEventService.Binding("D", false),
        new InputEventService.Binding(null, true));
    assertThat(InputEventService.isBoundToSingleAndDoublePress("A", bindings)).isTrue();
    assertThat(InputEventService.isBoundToSingleAndDoublePress("B", bindings)).isFalse();
    assertThat(InputEventService.isBoundToSingleAndDoublePress("C", bindings)).isFalse();
    assertThat(InputEventService.isBoundToSingleAndDoublePress("D", bindings)).isFalse();
  }

  @Test
  void actionKeySeparatesSingleAndDoublePressActions() {
    // the delayed single press: only the single press actions
    assertThat(InputEventService.actionKey("A", false, false, true, false)).isEqualTo("A");
    assertThat(InputEventService.actionKey("A", true, false, true, false)).isNull();
    // the completed double press: only the double press actions
    assertThat(InputEventService.actionKey("A", true, true, false, true)).isEqualTo("A");
    assertThat(InputEventService.actionKey("A", false, true, false, true)).isNull();
  }
}
