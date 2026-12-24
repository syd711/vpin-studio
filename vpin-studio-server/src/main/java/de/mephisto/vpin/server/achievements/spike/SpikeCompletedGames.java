package de.mephisto.vpin.server.achievements.spike;

import net.nvrams.mapping.spike.SpikeGameReader;
import net.nvrams.mapping.spike.SpikeGameReader.AuditSave;
import net.nvrams.mapping.spike.SpikeGameReader.AuditSnapshot;
import net.nvrams.mapping.spike.SpikeGameReader.PinSave;
import net.nvrams.mapping.spike.SpikeGameReader.Snapshot;

import java.io.IOException;
import java.math.BigInteger;
import java.util.*;

/**
 * Individual completed single-player SPIKE-1 games from persisted audit and score histories.
 * The two save areas have independent generations; join only on the completed-player ordinal.
 * Based on PinRead (https://github.com/buffdriver/PinRead), MIT, copyright 2026 PinRead contributors.
 */
public final class SpikeCompletedGames {
  private SpikeCompletedGames() {
  }

  public record Boundary(AuditSnapshot snapshot, AuditSave save) {
  }

  public record Game(long ordinal, long score, long seconds, Boundary start, Boundary end) {
  }

  public static List<Game> read(Snapshot before, Snapshot after, long tableSeconds) throws IOException {
    require(before.rom().equals(after.rom()), "different ROMs");
    require(before.rejected().isEmpty() && after.rejected().isEmpty()
        && before.audit().rejected().isEmpty() && after.audit().rejected().isEmpty(), "invalid retained generation");
    checkHistory(before.saves(), after.saves(), PinSave::digest);
    checkHistory(before.audit().saves(), after.audit().saves(), AuditSave::digest);

    String rom = before.rom();
    int shift = rom.startsWith("gbust_") || rom.startsWith("got_") ? 1 : 0;
    PinSave first = before.latest();
    PinSave last = after.latest();
    AuditSave launch = before.audit().latest();
    AuditSave exit = after.audit().latest();
    long count = last.completedPlayers() - first.completedPlayers();
    require(count >= 0 && last.cumulativeScore().compareTo(first.cumulativeScore()) >= 0, "score accumulator reset");
    if (count == 0) {
      return List.of();
    }

    // A single historical extra audit completion was observed on exactly these ROMs.
    // Never count it as a new game; it must be identical at both endpoints.
    long offset = completions(launch, shift) - first.completedPlayers();
    require(offset == 0 || (offset == 1 && Set.of("gbust_117h", "primus_103").contains(rom)),
        "unreconciled launch completion count");
    require(completions(exit, shift) - last.completedPlayers() == offset, "unreconciled exit completion count");
    if (offset != 0) {
      require(launch.pending() == 0 && exit.pending() == 0
          && after.saves().containsKey(first.generation()), "historical offset needs settled exact PIN anchor");
    }
    monotonic(launch, exit);
    for (int slot = 48 + shift; slot <= 50 + shift; slot++) {
      require(launch.value(slot) == exit.value(slot), "multiplayer session");
    }

    // Missing generations do not license a guessed game. A retained pair can still prove a later game.
    var scores = new TreeMap<Long, Long>();
    PinSave previous = first;
    for (PinSave save : after.saves().tailMap(first.generation(), false).values()) {
      long delta = save.completedPlayers() - previous.completedPlayers();
      BigInteger points = save.cumulativeScore().subtract(previous.cumulativeScore());
      require(delta >= 0 && points.signum() >= 0 && (delta != 0 || points.signum() == 0), "invalid PIN history");
      require(save.countCandidate() == 1, "multiplayer PIN history");
      if (save.generation() == previous.generation() + 1 && delta == 1 && save.countCandidate() == 1) {
        if (save.rawScores() != null) {
          require(save.rawScores().get(0).equals(points)
              && save.rawScores().subList(1, 4).stream().allMatch(v -> v.signum() == 0), "score array mismatch");
        }
        if (points.signum() > 0 && points.bitLength() <= 63) {
          scores.put(save.completedPlayers(), points.longValue());
        }
      } else if (delta > 0 && save.generation() == previous.generation() + 1) {
        require(false, "non-single-player completion");
      }
      previous = save;
    }

    var earliest = new TreeMap<Long, Boundary>();
    var latest = new TreeMap<Long, Boundary>();
    if (launch.pending() == 0) {
      put(earliest, latest, first.completedPlayers(), new Boundary(before.audit(), launch));
    }
    AuditSave prior = launch;
    for (AuditSave save : after.audit().saves().tailMap(launch.generation(), false).values()) {
      monotonic(prior, save);
      long ordinal = completions(save, shift) - offset;
      require(ordinal >= first.completedPlayers() && ordinal <= last.completedPlayers(), "audit completion outside session");
      int gap = save.generation() - prior.generation();
      if (gap > 1) {
        boolean bridge = gap <= 3 && creditOnly(prior, save, shift);
        if (offset != 0) {
          // GB LE may rotate out non-game audit saves before the first retained
          // settled boundary. Never use the missing interval for an award.
          boolean retainedStart = "gbust_117h".equals(rom) && prior.generation() == launch.generation()
              && ordinal == first.completedPlayers() && prior.pending() == 0 && save.pending() == 0
              && prior.value(47 + shift) == save.value(47 + shift);
          require((bridge || retainedStart) && before.audit().saves().size() == 4 && after.audit().saves().size() == 4,
              "historical offset needs a settled pre-game bridge");
        }
        if (!bridge) {
          // Do not attribute counters over an unobserved gap. Later adjacent boundaries remain usable.
          latest.clear();
        }
      }
      if (save.pending() == 0) {
        put(earliest, latest, ordinal, new Boundary(after.audit(), save));
      }
      prior = save;
    }

    List<Game> games = new ArrayList<>();
    long seconds = 0;
    for (var entry : scores.entrySet()) {
      long ordinal = entry.getKey();
      Boundary start = latest.get(ordinal - 1);
      Boundary end = earliest.get(ordinal);
      if (start == null || end == null || end.save().generation() <= start.save().generation()) {
        continue;
      }
      AuditSave a = start.save();
      AuditSave b = end.save();
      if (b.value(47 + shift) - a.value(47 + shift) != 1) {
        continue; // an abandoned prior start cannot be assigned to the completed game
      }
      int scoreBucket = bucket(a, b, 20 + shift, 36 + shift);
      int timeBucket = bucket(a, b, 51 + shift, 63 + shift);
      if (scoreBucket < 0 || timeBucket < 0 || scoreBucket != scoreBucket(rom, entry.getValue()) + 20 + shift) {
        continue;
      }
      long duration = new long[]{0, 60, 90, 120, 150, 180, 210, 240, 300, 360, 480, 600, 900}[timeBucket - 51 - shift];
      seconds += duration;
      games.add(new Game(ordinal, entry.getValue(), duration, start, end));
    }
    if (offset != 0) {
      require(games.size() == count, "historical offset needs individual game proof");
    }
    require(seconds <= tableSeconds, "persisted duration exceeds table time");
    return List.copyOf(games);
  }

  private static void put(Map<Long, Boundary> earliest, Map<Long, Boundary> latest, long ordinal, Boundary boundary) {
    earliest.putIfAbsent(ordinal, boundary);
    latest.put(ordinal, boundary);
  }

  private static long completions(AuditSave save, int shift) throws IOException {
    long scores = 0;
    long duration = 0;
    for (int i = 20 + shift; i <= 36 + shift; i++) scores += save.value(i);
    for (int i = 51 + shift; i <= 63 + shift; i++) duration += save.value(i);
    require(scores == duration, "score and duration histogram mismatch");
    return scores;
  }

  private static int bucket(AuditSave a, AuditSave b, int first, int last) {
    int bucket = -1;
    for (int i = first; i <= last; i++) {
      long delta = b.value(i) - a.value(i);
      if (delta == 1 && bucket < 0) bucket = i;
      else if (delta != 0) return -1;
    }
    return bucket;
  }

  private static int scoreBucket(String rom, long score) {
    long[] limits = rom.startsWith("got_")
        ? new long[]{0, 25000000, 50000000, 100000000, 150000000, 200000000, 250000000, 300000000, 350000000, 400000000, 450000000, 500000000, 600000000, 700000000, 800000000, 900000000, 1000000000}
        : rom.startsWith("kiss15_") || rom.startsWith("gbust_")
        ? new long[]{0, 2000000, 4000000, 6000000, 8000000, 10000000, 12500000, 15000000, 17500000, 20000000, 25000000, 30000000, 40000000, 50000000, 75000000, 100000000, 150000000}
        : new long[]{0, 250, 500, 750, 1000, 1250, 1500, 2000, 2500, 3000, 4000, 5000, 6000, 7000, 8000, 9000, 10000};
    int bucket = 0;
    while (bucket + 1 < limits.length && score >= limits[bucket + 1]) bucket++;
    return bucket;
  }

  private static void monotonic(AuditSave a, AuditSave b) throws IOException {
    require(a.records().size() == b.records().size(), "audit size changed");
    for (int i = 1; i <= a.records().size(); i++) {
      require(b.value(i) >= a.value(i), "audit reset or wrap");
    }
  }

  private static boolean creditOnly(AuditSave a, AuditSave b, int shift) {
    if (a.pending() != 0 || b.pending() != 0) return false;
    for (int i = 9; i <= a.records().size(); i++) {
      if (i != 37 + shift && a.value(i) != b.value(i)) return false;
    }
    return true;
  }

  private static <T> void checkHistory(NavigableMap<Integer, T> before, NavigableMap<Integer, T> after,
                                       java.util.function.Function<T, String> digest) throws IOException {
    require(!before.isEmpty() && !after.isEmpty() && after.lastKey() >= before.lastKey(), "stale history");
    require(before.lastKey() - before.firstKey() + 1 == before.size()
        && after.lastKey() - after.firstKey() + 1 == after.size(), "incomplete retained history");
    for (var entry : before.entrySet()) {
      T other = after.get(entry.getKey());
      require(other == null || digest.apply(entry.getValue()).equals(digest.apply(other)), "changed history");
    }
  }

  private static void require(boolean valid, String message) throws IOException {
    if (!valid) throw new IOException(message);
  }
}
