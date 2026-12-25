package de.mephisto.vpin.server.achievements.spike;

import de.mephisto.vpin.server.achievements.rules.AchievementRule;
import de.mephisto.vpin.server.achievements.rules.PlayerProgress;
import de.mephisto.vpin.server.achievements.rules.RuleCondition;
import de.mephisto.vpin.server.achievements.rules.RuleEvaluator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SpikeRuleConditionsTest {
  @Test
  void confirmedScoreRequiresThresholdAndSinglePlayer() {
    RuleCondition condition = new RuleCondition();
    condition.setType(RuleCondition.SCORE_AT_LEAST);
    condition.setMin(1000L);
    var input = input(condition);
    assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty());
    input.finalScore = 999L;
    assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty());
    input.finalScore = 1000L;
    awardOnce(input);
  }

  @Test
  void scoreThresholdMayExceedTheIntRange() {
    RuleCondition condition = new ObjectMapper().readValue("{\"type\":\"score_at_least\",\"min\":5000000000}", RuleCondition.class);
    assertEquals(5_000_000_000L, condition.getMin());
    var input = input(condition);
    input.finalScore = 4_999_999_999L;
    assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty());
    input.finalScore = 5_000_000_000L;
    awardOnce(input);
  }

  @Test
  void anyDeltaRequiresKnownBaselineAndIndividualThreshold() {
    RuleCondition condition = new RuleCondition();
    condition.setType(RuleCondition.NVRAM_DELTA_ANY);
    condition.setFields(List.of("Audit A", "Audit B"));
    condition.setMin(2L);
    var input = input(condition);
    input.endAudits = Map.of("Audit B", 100L);
    assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty());
    input.startAudits = Map.of("Audit A", 100L, "Audit B", 100L);
    input.endAudits = Map.of("Audit A", 101L, "Audit B", 101L);
    assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty());
    input.endAudits = Map.of("Audit A", 101L, "Audit B", 102L);
    awardOnce(input);
  }

  private static RuleEvaluator.Input input(RuleCondition condition) {
    var input = new RuleEvaluator.Input();
    input.rom = "test_rom";
    input.romRules = List.of(new AchievementRule("Test Achievement", condition, AchievementRule.SCOPE_SESSION));
    return input;
  }

  private static void awardOnce(RuleEvaluator.Input input) {
    input.multiplayer = true;
    assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty());
    input.multiplayer = false;
    var progress = new PlayerProgress();
    assertEquals(1, RuleEvaluator.evaluate(input, progress).awards.size());
    assertTrue(RuleEvaluator.evaluate(input, progress).awards.isEmpty());
  }
}
