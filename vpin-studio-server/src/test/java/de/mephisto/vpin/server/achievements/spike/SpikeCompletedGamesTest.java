package de.mephisto.vpin.server.achievements.spike;

import net.nvrams.mapping.spike.SpikeGameReader;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SpikeCompletedGamesTest {
  private List<SpikeCompletedGames.Game> read(String rom, String before, String after, long seconds) throws IOException {
    var a = SpikeGameReader.read(SpikeTestFixtures.read(rom, before), rom);
    var b = SpikeGameReader.read(SpikeTestFixtures.read(rom, after), rom);
    return SpikeCompletedGames.read(a, b, seconds);
  }

  @Test
  void twoGamesStaySeparateAcrossEveryExactRom() throws Exception {
    for (String rom : SpikeGameReader.supportedRoms()) {
      long low = rom.startsWith("got") ? 60000000 : rom.startsWith("kiss") || rom.startsWith("gbust") ? 15000000 : 600;
      var games = read(rom, "batch-before", "batch-split", 600);
      assertEquals(2, games.size());
      assertEquals(List.of(low, low), games.stream().map(SpikeCompletedGames.Game::score).toList());
      assertEquals(List.of(90L, 90L), games.stream().map(SpikeCompletedGames.Game::seconds).toList());
      assertEquals(games.get(0).ordinal() + 1, games.get(1).ordinal());
    }
  }

  @Test
  void abandonedGameDoesNotEraseCompletedPrefix() throws IOException {
    for (String rom : SpikeGameReader.supportedRoms()) {
      var one = read(rom, "abort-before", "abort-one", 600);
      var two = read(rom, "abort-before", "abort-two", 600);
      assertEquals(1, one.size());
      assertEquals(2, two.size());
      assertEquals(one.get(0).score(), two.get(0).score());
      assertEquals(90L, one.get(0).seconds());
      assertEquals(List.of(), read(rom, "abort-before", "abort-zero", 600));
    }
  }

  @Test
  void rejectsDamagedMultiplayerAndUnreconciledHistories() {
    for (String rom : SpikeGameReader.supportedRoms()) {
      for (String bad : List.of("batch-multi", "batch-hist-bad", "batch-combined")) {
        assertThrows(IOException.class, () -> read(rom, "batch-before", bad, 600));
      }
      for (String bad : List.of("abort-corrupt", "abort-reset", "abort-bad-pin", "abort-bad-hist", "abort-multiplayer")) {
        assertThrows(IOException.class, () -> read(rom, "abort-before", bad, 600));
      }
    }
  }

  @Test
  void historicalOffsetRequiresExactIndividualGames() throws IOException {
    String rom = "gbust_117h";
    var games = read(rom, "historical-offset-before", "historical-offset-rotated", 400);
    assertEquals(List.of(31000000L, 55000000L), games.stream().map(SpikeCompletedGames.Game::score).toList());
    assertEquals(List.of(120L, 150L), games.stream().map(SpikeCompletedGames.Game::seconds).toList());
    assertEquals(1, read(rom, "historical-offset-before", "historical-offset-single-exact", 400).size());
    assertEquals(List.of(31000000L, 55000000L), read(rom, "historical-offset-before", "historical-offset-long-gap", 400)
        .stream().map(SpikeCompletedGames.Game::score).toList());
    for (String bad : List.of("bad-individual-score", "changed-anchor", "combined-pin", "corrupt", "dirty-bridge",
        "midgame-multiplayer", "no-pin-anchor", "noncredit", "offset-increased", "pending-exit")) {
      assertThrows(IOException.class, () -> read(rom, "historical-offset-before", "historical-offset-" + bad, 400));
    }
    assertThrows(IOException.class, () -> read(rom, "historical-offset-before", "historical-offset-rotated", 269));
  }

  @Test
  void ghostbustersRetainedBoundariesExcludeUnobservedActivity() throws IOException {
    String rom = "gbust_117h";
    var games = read(rom, "historical-offset-before", "retained-retained", 400);
    assertEquals(List.of(14000000L, 90000000L), games.stream().map(SpikeCompletedGames.Game::score).toList());
    assertEquals(List.of(120L, 180L), games.stream().map(SpikeCompletedGames.Game::seconds).toList());
    assertEquals(7L, games.get(0).start().save().value(65));
    assertEquals(10L, games.get(0).end().save().value(65));
    assertEquals(14L, games.get(1).end().save().value(65));
    for (String bad : List.of("started-gap", "dirty-gap", "missing-first")) {
      assertThrows(IOException.class, () -> read(rom, "historical-offset-before", "retained-" + bad, 400));
    }
    assertThrows(IOException.class, () -> read(rom, "historical-offset-before", "retained-retained", 299));
  }

  @Test
  void primusOffsetAndConservativeDuration() throws IOException {
    var games = read("primus_103", "primus-offset-before", "primus-offset-single", 6000);
    assertEquals(1, games.size());
    assertEquals(90L, games.get(0).seconds());
    var mixed = read("primus_103", "batch-before", "batch-mixed", 6000);
    assertEquals(List.of(0L, 90L), mixed.stream().map(SpikeCompletedGames.Game::seconds).toList());
  }
}
