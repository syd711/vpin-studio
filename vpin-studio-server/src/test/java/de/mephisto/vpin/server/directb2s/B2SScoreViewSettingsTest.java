package de.mephisto.vpin.server.directb2s;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class B2SScoreViewSettingsTest {

  private static Map<String, Map<String, String>> scoreView(Map<String, String> values) {
    return Map.of("scoreview", values);
  }

  @Test
  void disabledScoreViewIsNotDrawnByB2S() {
    assertThat(B2SScoreViewSettings.isB2SScoreView(Map.of())).isFalse();
    assertThat(B2SScoreViewSettings.isB2SScoreView(scoreView(Map.of("scoreviewoutput", "0")))).isFalse();
  }

  @Test
  void enabledScoreViewIsDrawnByB2SByDefault() {
    assertThat(B2SScoreViewSettings.isB2SScoreView(scoreView(Map.of("scoreviewoutput", "1")))).isTrue();
    assertThat(B2SScoreViewSettings.isB2SScoreView(scoreView(Map.of("scoreviewoutput", "2", "priority.nixie", "0")))).isTrue();
  }

  @Test
  void priorityCanMoveB2SDown() {
    assertThat(B2SScoreViewSettings.isB2SScoreView(scoreView(Map.of("scoreviewoutput", "1", "priority.b2s", "-1")))).isFalse();
    assertThat(B2SScoreViewSettings.isB2SScoreView(scoreView(Map.of("scoreviewoutput", "1", "priority.nixie", "1")))).isFalse();
    assertThat(B2SScoreViewSettings.isB2SScoreView(scoreView(Map.of("scoreviewoutput", "1", "priority.nixie", "1", "priority.b2s", "2")))).isTrue();
  }
}
