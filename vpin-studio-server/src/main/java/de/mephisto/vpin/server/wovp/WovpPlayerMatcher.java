package de.mephisto.vpin.server.wovp;

import de.mephisto.vpin.server.players.Player;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Finds the VPin Studio player of a WOVP account by name, used to assign the API keys of older versions
 * (which were not bound to a player) to the players.
 */
public class WovpPlayerMatcher {

  private WovpPlayerMatcher() {
  }

  /**
   * @param firstName  the first name of the WOVP account
   * @param lastName   the last name of the WOVP account, WOVP may only return its initial ("F.")
   * @param candidates the players that do not have an API key yet
   * @return the only player that matches, null if none or more than one match
   */
  @Nullable
  public static Player match(@Nullable String firstName, @Nullable String lastName, @NonNull List<Player> candidates) {
    String first = normalize(firstName);
    String last = normalize(lastName);
    if (first.isEmpty() && last.isEmpty()) {
      return null;
    }
    String fullName = (first + " " + last).trim();

    //the full name is the best match
    Player player = unique(candidates, fullName, false);
    if (player != null) {
      return player;
    }

    //"Matthias F." matches "Matthias Faust"
    if (!first.isEmpty() && !last.isEmpty()) {
      player = unique(candidates, first + " " + last.charAt(0), true);
      if (player != null) {
        return player;
      }
    }

    //the first name only, e.g. the player is called "Matthias"
    if (!first.isEmpty()) {
      return unique(candidates, first, false);
    }
    return null;
  }

  @Nullable
  private static Player unique(@NonNull List<Player> candidates, @NonNull String name, boolean prefix) {
    List<Player> matches = new ArrayList<>();
    for (Player candidate : candidates) {
      if (matches(candidate.getName(), name, prefix) || matches(candidate.getCompetitionName(), name, prefix)) {
        matches.add(candidate);
      }
    }
    return matches.size() == 1 ? matches.getFirst() : null;
  }

  private static boolean matches(@Nullable String playerName, @NonNull String name, boolean prefix) {
    String normalized = normalize(playerName);
    if (normalized.isEmpty()) {
      return false;
    }
    return prefix ? normalized.startsWith(name) : normalized.equals(name);
  }

  /**
   * Lower case, accents removed, dots dropped and whitespace collapsed.
   */
  @NonNull
  static String normalize(@Nullable String name) {
    if (name == null) {
      return "";
    }
    String normalized = StringUtils.stripAccents(name).toLowerCase(Locale.ROOT).replace(".", " ");
    return StringUtils.normalizeSpace(normalized);
  }
}
