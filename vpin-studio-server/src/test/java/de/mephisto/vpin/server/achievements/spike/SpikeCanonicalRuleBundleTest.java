package de.mephisto.vpin.server.achievements.spike;

import de.mephisto.vpin.server.achievements.bundle.RuleBundle;
import de.mephisto.vpin.server.achievements.rules.AchievementRule;
import de.mephisto.vpin.server.achievements.rules.PlayerProgress;
import de.mephisto.vpin.server.achievements.rules.RomRuleGenerator;
import de.mephisto.vpin.server.achievements.rules.RuleCondition;
import de.mephisto.vpin.server.achievements.rules.RuleEvaluator;
import net.nvrams.mapping.spike.SpikeGameReader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SpikeCanonicalRuleBundleTest {
  private static final Map<String, Integer> COUNTS = Map.of(
      "gbust_117", 29, "gbust_117h", 29, "got_137", 33, "got_137h", 35,
      "kiss15_141", 26, "kiss15_141h", 26, "pabst_101", 10, "primus_103", 10, "wnbjm_155", 10);

  @TempDir
  static File folder;
  static RuleBundle bundle;

  @BeforeAll
  static void install() {
    bundle = RuleBundle.install(folder);
    assertNotNull(bundle);
  }

  @Test
  void exactlyNineSupportedProfilesHaveAllReviewedRules() throws Exception {
    int count = 0;
    for (var entry : COUNTS.entrySet()) {
      String rom = entry.getKey();
      var rules = bundle.getRules(rom);
      assertNotNull(rules, rom);
      assertEquals(entry.getValue().intValue(), rules.size(), rom);
      assertEquals(rules.size(), rules.stream().map(AchievementRule::getTitle).distinct().count(), rom);
      assertEquals(rules.size(), RomRuleGenerator.generateForRom(rom, rom, bundle.getReader()).size(), rom);
      count += rules.size();
    }
    assertEquals(208, count);
    for (String rom : Set.of("pabst_102", "primus_104", "wwe_135", "wwe_135h", "smancp_101", "supreme_101", "kiss15_999")) {
      assertFalse(bundle.contains(rom), rom);
    }
  }

  @Test
  void eachRuleCanBeEvaluatedUsingOnlyAvailableFields() throws Exception {
    for (String rom : COUNTS.keySet()) {
      var zero = bundle.getReader().getSyntheticAudits(rom);
      assertFalse(zero.isEmpty(), rom);
      for (AchievementRule rule : bundle.getRules(rom)) {
        RuleCondition condition = rule.getCondition();
        var input = new RuleEvaluator.Input();
        input.rom = rom;
        input.startAudits = zero;
        input.endAudits = new HashMap<>(zero);
        input.romRules = List.of(rule);
        input.finalScore = 0L;
        assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty(), rule.getTitle());
        switch (condition.getType()) {
          case RuleCondition.NVRAM_DELTA -> {
            assertInstanceOf(Number.class, zero.get(condition.getField()), rule.getTitle());
            input.endAudits.put(condition.getField(), condition.getMin());
          }
          case RuleCondition.NVRAM_DELTA_ANY -> {
            for (String field : condition.getFields()) {
              assertInstanceOf(Number.class, zero.get(field), rule.getTitle());
            }
            input.endAudits.put(condition.getFields().getFirst(), condition.getMin());
          }
          case RuleCondition.SCORE_AT_LEAST -> input.finalScore = condition.getMin();
          case RuleCondition.SESSION_TIME -> input.durationSec = condition.getMinSeconds();
          default -> fail("Unexpected condition " + condition.getType());
        }
        assertEquals(List.of(rule.getTitle()), RuleEvaluator.evaluate(input, new PlayerProgress())
            .awards.stream().map(RuleEvaluator.Award::title).toList(), rule.getTitle());
        input.multiplayer = true;
        assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty(), rule.getTitle());
      }
    }
  }

  @Test
  void realProjectionOfSyntheticCompletedGamesDoesNotCombineAuditDeltas() throws Exception {
    for (String rom : COUNTS.keySet()) {
      var before = SpikeGameReader.read(SpikeTestFixtures.read(rom, "batch-before"), rom);
      var after = SpikeGameReader.read(SpikeTestFixtures.read(rom, "batch-split"), rom);
      var games = SpikeCompletedGames.read(before, after, 600);
      assertEquals(2, games.size(), rom);
      var reader = bundle.getReader();
      var progress = new PlayerProgress();
      for (var game : games) {
        var a = reader.readSpike(rom, game.start().snapshot(), game.start().save().generation());
        var b = reader.readSpike(rom, game.end().snapshot(), game.end().save().generation());
        assertEquals(a.audits().keySet(), b.audits().keySet(), rom);
        var input = new RuleEvaluator.Input();
        input.rom = rom;
        input.startAudits = a.audits();
        input.endAudits = b.audits();
        input.finalScore = game.score();
        input.durationSec = game.seconds();
        input.romRules = bundle.getRules(rom);
        var result = RuleEvaluator.evaluate(input, progress);
        assertEquals(1L, result.sessionDeltas.get("Total Extra Balls"), rom);
        assertFalse(result.awards.stream().anyMatch(award -> award.title().equals(rom + " – Bonus Life")), rom);
      }
      assertTrue(progress.unlockedTitles.contains(rom + " – Second Chance"), rom);
      assertFalse(progress.unlockedTitles.contains(rom + " – Bonus Life"), rom);
    }
  }
}
