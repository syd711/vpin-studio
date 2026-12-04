package de.mephisto.vpin.server.achievements;

import de.mephisto.vpin.server.players.Player;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Display names of the VPin Mania accounts of the players, filled by the cloud service.
 */
@Component
public class ManiaAccountNames {

  private final Map<String, String> names = new ConcurrentHashMap<>();

  /**
   * @param displayName null if the account does not exist
   */
  public void put(@NonNull String accountUuid, @Nullable String displayName) {
    if (StringUtils.isBlank(displayName)) {
      names.remove(accountUuid);
    }
    else {
      names.put(accountUuid, displayName);
    }
  }

  /**
   * True if the VPin Mania account of the player has the name of the player, ignoring case and surrounding spaces.
   */
  public boolean matches(@Nullable Player player) {
    if (player == null || StringUtils.isBlank(player.getName()) || StringUtils.isEmpty(player.getManiaAccountUuid())) {
      return false;
    }
    String name = names.get(player.getManiaAccountUuid());
    return name != null && name.trim().equalsIgnoreCase(player.getName().trim());
  }
}
