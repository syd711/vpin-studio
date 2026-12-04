package de.mephisto.vpin.server.achievements.progression;

import java.util.Set;

/**
 * The Stern Spike 1 machines that exist as virtual tables. VPS has no information about the hardware platform, so the
 * VPS table ids are listed here. Spike 1 machines without a virtual table (WWE WrestleMania, Supreme, The Pin series)
 * are left out.
 */
public final class Spike1Tables {

  public static final Set<String> VPS_TABLE_IDS = Set.of(
      "iP_09ZqX",   // Whoa Nellie! Big Juicy Melons (2015)
      "_dOxi60nms", // KISS (2015)
      "0jCbA0Ttem", // Game of Thrones (2015)
      "DY3wUlic",   // Ghostbusters (2016)
      "3wWmd7Gt",   // The Pabst Can Crusher (2016)
      "MudNn9NB"    // Primus (2018)
  );

  private Spike1Tables() {
  }
}
