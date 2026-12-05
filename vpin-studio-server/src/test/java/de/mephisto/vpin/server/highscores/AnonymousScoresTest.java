package de.mephisto.vpin.server.highscores;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class AnonymousScoresTest {

  @Test
  void roundTrip() {
    Map<Long, Long> values = new LinkedHashMap<>();
    values.put(5_000_000L, 2L);
    values.put(1_250L, 7L);
    String written = AnonymousScores.write(values);
    assertEquals("5000000:2|1250:7", written);
    assertEquals(values, AnonymousScores.parse(written));
  }

  @Test
  void emptyValues() {
    assertNull(AnonymousScores.write(new LinkedHashMap<>()));
    assertTrue(AnonymousScores.parse(null).isEmpty());
    assertTrue(AnonymousScores.parse(" ").isEmpty());
  }

  @Test
  void brokenEntriesAreIgnored() {
    assertEquals(Map.of(10L, 1L), AnonymousScores.parse("x:1|10:1|20|:3"));
  }

  @Test
  void keepsTheNewestEntries() {
    Map<Long, Long> values = new LinkedHashMap<>();
    for (long i = 1; i <= AnonymousScores.MAX_ENTRIES + 5; i++) {
      values.put(i, 1L);
    }
    Map<Long, Long> parsed = AnonymousScores.parse(AnonymousScores.write(values));
    assertEquals(AnonymousScores.MAX_ENTRIES, parsed.size());
    assertFalse(parsed.containsKey(1L));
    assertTrue(parsed.containsKey((long) AnonymousScores.MAX_ENTRIES + 5));
  }
}
