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
  void fixedScoreTiersMatchReviewedFactoryBenchmarkCalibration() throws Exception {
    Map<String, List<Long>> thresholds = Map.of(
        "gbust_117", List.of(50_000_000L, 100_000_000L, 200_000_000L, 300_000_000L),
        "gbust_117h", List.of(50_000_000L, 100_000_000L, 200_000_000L, 300_000_000L),
        "got_137", List.of(200_000_000L, 400_000_000L, 750_000_000L, 1_100_000_000L),
        "got_137h", List.of(200_000_000L, 400_000_000L, 750_000_000L, 1_100_000_000L),
        "kiss15_141", List.of(20_000_000L, 40_000_000L, 75_000_000L, 115_000_000L),
        "kiss15_141h", List.of(20_000_000L, 40_000_000L, 75_000_000L, 115_000_000L),
        "pabst_101", List.of(500L, 1_000L, 2_000L, 3_000L),
        "primus_103", List.of(500L, 1_000L, 2_000L, 3_000L),
        "wnbjm_155", List.of(500L, 1_000L, 2_000L, 3_000L));
    List<String> tiers = List.of("Bronze", "Silver", "Gold", "Platinum");
    for (var entry : thresholds.entrySet()) {
      String rom = entry.getKey();
      var scoreRules = bundle.getRules(rom).stream()
          .filter(rule -> RuleCondition.SCORE_AT_LEAST.equals(rule.getCondition().getType())).toList();
      assertEquals(4, scoreRules.size(), rom);
      Map<String, AchievementRule> byTitle = new HashMap<>();
      scoreRules.forEach(rule -> byTitle.put(rule.getTitle(), rule));
      for (int i = 0; i < tiers.size(); i++) {
        String title = rom + " – Score " + tiers.get(i);
        AchievementRule rule = byTitle.get(title);
        assertNotNull(rule, title);
        long threshold = entry.getValue().get(i);
        assertEquals(Long.valueOf(threshold), rule.getCondition().getMin(), title);
        var input = new RuleEvaluator.Input();
        input.rom = rom;
        input.romRules = List.of(rule);
        input.finalScore = threshold - 1;
        assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty(), title);
        input.finalScore = threshold;
        assertEquals(List.of(title), RuleEvaluator.evaluate(input, new PlayerProgress())
            .awards.stream().map(RuleEvaluator.Award::title).toList(), title);
        input.multiplayer = true;
        assertTrue(RuleEvaluator.evaluate(input, new PlayerProgress()).awards.isEmpty(), title);
      }
    }
  }

  @Test
  void kissContinentAndWorldTitlesMatchTheirSeparateAuditConditions() throws Exception {
    for (String rom : List.of("kiss15_141", "kiss15_141h")) {
      Map<String, String> expected = Map.of(
          rom + " – Rock City — Continent Completed", "Rock City Continents Completed",
          rom + " – Rock City — World Completed", "Rock City World Completed");
      var rockCityRules = bundle.getRules(rom).stream()
          .filter(rule -> rule.getCondition().getField() != null
              && expected.containsValue(rule.getCondition().getField())).toList();
      assertEquals(2, rockCityRules.size(), rom);
      assertEquals(expected.keySet(), rockCityRules.stream().map(AchievementRule::getTitle)
          .collect(java.util.stream.Collectors.toSet()), rom);
      assertFalse(bundle.getRules(rom).stream().anyMatch(rule ->
          rule.getTitle().equals(rom + " – Rock City") || rule.getTitle().equals(rom + " – World Tour")));
      var zero = bundle.getReader().getSyntheticAudits(rom);
      for (var rule : rockCityRules) {
        assertEquals(RuleCondition.NVRAM_DELTA, rule.getCondition().getType(), rule.getTitle());
        assertEquals(expected.get(rule.getTitle()), rule.getCondition().getField(), rule.getTitle());
        assertEquals(Long.valueOf(1), rule.getCondition().getMin(), rule.getTitle());
      }
      // Each separate audit increment must award exactly its own, unambiguous title.
      for (var entry : expected.entrySet()) {
        var input = new RuleEvaluator.Input();
        input.rom = rom;
        input.romRules = rockCityRules;
        input.startAudits = zero;
        input.endAudits = new HashMap<>(zero);
        input.endAudits.put(entry.getValue(), 1L);
        assertEquals(List.of(entry.getKey()), RuleEvaluator.evaluate(input, new PlayerProgress())
            .awards.stream().map(RuleEvaluator.Award::title).toList(), entry.getKey());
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
