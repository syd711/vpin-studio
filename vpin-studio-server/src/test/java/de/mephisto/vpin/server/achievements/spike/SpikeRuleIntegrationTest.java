package de.mephisto.vpin.server.achievements.spike;

import de.mephisto.vpin.server.achievements.nvram.NvramAuditReader;
import de.mephisto.vpin.server.achievements.rules.*;
import net.nvrams.mapping.spike.SpikeGameReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SpikeRuleIntegrationTest {
  @TempDir
  Path maps;

  @Test
  void standardRulesUseIndividualDecodedDeltasWithFrozenMap() throws Exception {
    String rom = "kiss15_141h";
    Files.createDirectories(maps.resolve("platforms"));
    Files.writeString(maps.resolve("index.json"), "{\"kiss15_141h\":\"test.map.json\"}");
    Files.writeString(maps.resolve("platforms/stern-spike1.1234abcd.json"),
        "{\"name\":\"SPIKE-1\",\"cpu\":\"arm\",\"endian\":\"little\",\"memory_layout\":[]}");
    int start = 0x356D38;
    Files.writeString(maps.resolve("test.map.json"), """
        {
          "_fileformat":0.7,
          "_metadata":{"platform":"stern-spike1.1234abcd","roms":["kiss15_141h"],
            "validation":{"checksum":[{"start":"0x%X","length":14,"bits":16,
              "complement":true,"repeat":{"count":200,"step":16}}]}},
          "audits":{"Feature Audits":{"10":{"label":"Total Extra Balls","start":"0x%X","length":4,"encoding":"int"}}}
        }
        """.formatted(start, start + (200 - 10) * 16));
    var reader = new NvramAuditReader(maps.toFile());
    assertEquals(0L, reader.getSyntheticAudits(rom).get("Total Extra Balls"));
    assertFalse(RomRuleGenerator.generate(rom, reader.getSyntheticAudits(rom), reader.getFields(rom)).isEmpty());
    // An exact map may not be reused for a related, unverified ROM.
    assertNull(reader.resolveMapRom("kiss15_999"));
    assertTrue(reader.isSpikeRom(rom));
    assertFalse(reader.isSpikeRom("kiss15_999"));
    var before = SpikeGameReader.read(SpikeTestFixtures.read(rom, "batch-before"), rom);
    var after = SpikeGameReader.read(SpikeTestFixtures.read(rom, "batch-split"), rom);
    var games = SpikeCompletedGames.read(before, after, 600);
    assertEquals(2, games.size());

    var progress = new PlayerProgress();
    for (var game : games) {
      var a = reader.readSpike(rom, game.start().snapshot(), game.start().save().generation());
      var b = reader.readSpike(rom, game.end().snapshot(), game.end().save().generation());
      var input = new RuleEvaluator.Input();
      input.rom = rom;
      input.durationSec = game.seconds();
      input.startAudits = a.audits();
      input.endAudits = b.audits();
      input.romRules = List.of(
          new AchievementRule("Second Chance", RuleCondition.nvramDelta("Total Extra Balls", 1), AchievementRule.SCOPE_SESSION),
          new AchievementRule("Bonus Life", RuleCondition.nvramDelta("Total Extra Balls", 2), AchievementRule.SCOPE_SESSION));
      var result = RuleEvaluator.evaluate(input, progress);
      assertEquals(1L, result.sessionDeltas.get("Total Extra Balls"));
      assertFalse(result.awards.stream().anyMatch(award -> award.title().equals("Bonus Life")));
    }
    assertTrue(progress.unlockedTitles.contains("Second Chance"));
    assertFalse(progress.unlockedTitles.contains("Bonus Life"));
  }
}
