package de.mephisto.vpin.server.achievements.rules;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reviewed exact-ROM, single-player SPIKE-1 session rules. */
final class SpikeRuleCatalog {
  private SpikeRuleCatalog() {
  }

  static List<AchievementRule> load(String rom, String titleRom, Map<String, Object> audits) throws IOException {
    try (InputStream in = SpikeRuleCatalog.class.getResourceAsStream("/achievements/spike1/" + rom + ".ach.json")) {
      if (in == null) {
        return List.of();
      }
      String prefix = rom + " – ";
      Set<String> titles = new HashSet<>();
      List<AchievementRule> rules = new ArrayList<>();
      for (AchievementRule rule : AchievementRuleSet.load(in).getRules()) {
        RuleCondition condition = rule.getCondition();
        if (rule.getTitle() == null || !rule.getTitle().startsWith(prefix)
            || !titles.add(rule.getTitle()) || !AchievementRule.SCOPE_SESSION.equals(rule.getScope())
            || condition == null || condition.getType() == null) {
          throw new IOException("Invalid SPIKE-1 rule for " + rom);
        }
        boolean usable = switch (condition.getType()) {
          case RuleCondition.NVRAM_DELTA -> condition.getMin() != null && condition.getMin() > 0
              && condition.getField() != null && audits.get(condition.getField()) instanceof Number;
          case RuleCondition.NVRAM_DELTA_ANY -> condition.getMin() != null && condition.getMin() > 0
              && condition.getFields() != null && !condition.getFields().isEmpty()
              && condition.getFields().stream().allMatch(field -> audits.get(field) instanceof Number);
          case RuleCondition.SCORE_AT_LEAST -> condition.getMin() != null && condition.getMin() > 0;
          case RuleCondition.SESSION_TIME -> condition.getMinSeconds() != null && condition.getMinSeconds() > 0;
          default -> throw new IOException("Unsupported SPIKE-1 condition for " + rom);
        };
        // Do not freeze a partial rule set if the source map changed. Existing
        // frozen maps/rules stay intact through RuleBundleBuilder's held-back path.
        if (!usable) {
          return List.of();
        }
        rules.add(new AchievementRule(titleRom + rule.getTitle().substring(rom.length()), condition, rule.getScope()));
      }
      return rules;
    }
  }
}
