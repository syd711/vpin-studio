package de.mephisto.vpin.server.players;

import de.mephisto.vpin.restclient.players.PlayerDomain;
import de.mephisto.vpin.server.assets.Asset;
import de.mephisto.vpin.server.assets.AssetRepository;
import de.mephisto.vpin.server.discord.DiscordService;
import de.mephisto.vpin.server.highscores.Score;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class PlayerService {
  private final static Logger LOG = LoggerFactory.getLogger(PlayerService.class);

  @Autowired
  private PlayerRepository playerRepository;

  @Autowired
  private DiscordService discordService;

  @Autowired
  private AssetRepository assetRepository;

  private final List<PlayerLifecycleListener> lifecycleListeners = new ArrayList<>();

  public List<Player> getBuildInPlayers() {
    List<Player> all = null;
    try {
      all = playerRepository.findAll();
      all.sort(new Comparator<Player>() {
        @Override
        public int compare(Player o1, Player o2) {
          if (o1.getName() != null && o2.getName() != null) {
            return o1.getName().compareTo(o2.getName());
          }
          return 0;
        }
      });
    }
    catch (Exception e) {
      LOG.error("Failed to load all players: {}", e.getMessage(), e);
      all = new ArrayList<>();
    }

    PlayerDomain[] domains = PlayerDomain.values();
    List<Player> allPlayers = new ArrayList<>();
    allPlayers.addAll(all);
    for (PlayerDomain domain : domains) {
      allPlayers.addAll(getPlayersForDomain(domain));
    }

    duplicatesCheck(allPlayers);
    return all;
  }

  public Player getBuildInPlayer(long id) {
    Optional<Player> player = playerRepository.findById(id);
    return player.orElse(null);
  }

  public List<Player> getPlayersForDomain(PlayerDomain domain) {
    if (domain.equals(PlayerDomain.DISCORD) && discordService.isEnabled()) {
      List<Player> players = discordService.getPlayers();
      duplicatesCheck(players);
      return players;
    }
    return Collections.emptyList();
  }

  public String getAdminPlayerInitials() {
    Player adminPlayer = getAdminPlayer();
    if (adminPlayer != null) {
      return adminPlayer.getInitials();
    }
    return null;
  }

  @Nullable
  public Player getAdminPlayer() {
    List<Player> buildInPlayers = getBuildInPlayers();
    return buildInPlayers.stream().filter(Player::isAdministrative).findFirst().orElse(null);
  }

  @Nullable
  public synchronized Player getPlayerForInitials(long serverId, @Nullable String initials) {
    if (StringUtils.isEmpty(initials)) {
      return null;
    }

    List<Player> players = new ArrayList<>();
    try {
      players = playerRepository.findByInitials(initials.toUpperCase());
      if (players.size() > 1) {
        LOG.warn("Found duplicate player for initials '{}', using first one.", initials);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to find players by initials: {}", e.getMessage(), e);
    }

    if (!players.isEmpty()) {
      return players.getFirst();
    }

    Player discordPlayer = discordService.getPlayerByInitials(serverId, initials);
    if (discordPlayer != null) {
      return discordPlayer;
    }

    return null;
  }

  /**
   * Checks the rules that only apply to edits sent by a client: changed initials must not be used by another
   * built-in player and there must not be more than one administrative player.
   * The player must be a detached object (e.g. a request body), not the managed entity of the same player.
   *
   * @return null if the player can be saved, otherwise the reason why not
   */
  @Nullable
  public String validate(@NonNull Player player) {
    Player existing = isExisting(player) ? getBuildInPlayer(player.getId()) : null;
    String initials = normalizeInitials(player.getInitials());
    // only changes are checked, so existing duplicates do not block unrelated edits
    boolean initialsChanged = existing == null || !StringUtils.equalsIgnoreCase(initials, existing.getInitials());
    boolean adminGranted = player.isAdministrative() && (existing == null || !existing.isAdministrative());

    for (Player other : getBuildInPlayers()) {
      if (Objects.equals(other.getId(), player.getId())) {
        continue;
      }
      if (initialsChanged && initials != null && initials.equalsIgnoreCase(other.getInitials())) {
        return "The initials " + initials + " are already used by " + other.getName() + ".";
      }
      if (adminGranted && other.isAdministrative()) {
        return other.getName() + " is already the default player.";
      }
    }
    return null;
  }

  public Player save(Player player) {
    Player model = new Player();
    boolean existingPlayer = isExisting(player);
    if (existingPlayer) {
      model = playerRepository.findById(player.getId())
          .orElseThrow(() -> new NoSuchElementException("No player found for id " + player.getId()));
    }

    Asset replacedAvatar = null;
    if (player.getAvatar() != null) {
      Optional<Asset> asset = assetRepository.findByUuid(player.getAvatar().getUuid());
      if (asset.isPresent()) {
        if (model.getAvatar() != null && !Objects.equals(model.getAvatar().getId(), asset.get().getId())) {
          replacedAvatar = model.getAvatar();
        }
        model.setAvatar(asset.get());
      }
    }

    model.setDomain(player.getDomain());
    model.setName(player.getName());
    model.setCompetitionName(player.getCompetitionName());
    model.setInitials(normalizeInitials(player.getInitials()));
    // the first player of the cabinet is always the default player
    model.setAdministrative(player.isAdministrative() || (!existingPlayer && playerRepository.count() == 0));
    model.setAchievementsEnabled(player.isAchievementsEnabled());
    model.setWovpApiKey(StringUtils.trimToNull(player.getWovpApiKey()));
    model.setManiaAccountUuid(player.getManiaAccountUuid());

    Player updated = playerRepository.saveAndFlush(model);
    LOG.info("Saved {}", updated);

    if (replacedAvatar != null) {
      assetRepository.delete(replacedAvatar);
      LOG.info("Deleted replaced avatar asset {}", replacedAvatar);
    }

    if (existingPlayer) {
      notifyPlayerUpdated(updated);
    }
    else {
      notifyPlayerCreated(updated);
    }
    return updated;
  }

  private static boolean isExisting(@NonNull Player player) {
    return player.getId() != null && player.getId() > 0;
  }

  @Nullable
  private static String normalizeInitials(@Nullable String initials) {
    String trimmed = StringUtils.trimToNull(initials);
    return trimmed != null ? trimmed.toUpperCase(Locale.ROOT) : null;
  }

  /**
   * Deletes the player with the given id.
   *
   * @throws IllegalStateException if the player is the default player of the cabinet, which can't be deleted
   */
  public void delete(long id) {
    Optional<Player> byId = playerRepository.findById(id);
    if (byId.isPresent()) {
      Player player = byId.get();
      if (player.isAdministrative()) {
        throw new IllegalStateException("\"" + player.getName() + "\" is the default player and can't be deleted.");
      }
      Asset avatar = player.getAvatar();

      playerRepository.deleteById(id);
      LOG.info("Deleted player {}", id);

      if (avatar != null) {
        assetRepository.delete(avatar);
        LOG.info("Deleted asset {}", avatar);
      }

      notifyPlayerDeleted(player);
    }
  }

  private void duplicatesCheck(List<Player> players) {
    Map<String, Player> initials = new HashMap<>();
    for (Player player : players) {
      if (StringUtils.isEmpty(player.getInitials())) {
        continue;
      }

      if (initials.containsKey(player.getInitials())) {
        Player duplicate = initials.get(player.getInitials());

        if ((duplicate.getDomain() == null && player.getDomain() == null) ||
            duplicate.getDomain() != null && player.getDomain() != null) {
          duplicate.setDuplicatePlayerName(player.getName());
          player.setDuplicatePlayerName(duplicate.getName());
        }
      }
      else {
        initials.put(player.getInitials(), player);
      }
    }
  }

  public void validateInitials(Score newScore) {
    String defaultInitials = getAdminPlayerInitials();
    if (String.valueOf(newScore.getPlayerInitials()).equals("???") && defaultInitials != null && newScore.getScore() > 0) {
      newScore.setPlayerInitials(defaultInitials);
    }
  }

  public void addPlayerLifecycleListener(@NonNull PlayerLifecycleListener lifecycleListener) {
    this.lifecycleListeners.add(lifecycleListener);
  }

  private void notifyPlayerCreated(@NonNull Player player) {
    for (PlayerLifecycleListener lifecycleListener : lifecycleListeners) {
      lifecycleListener.playerCreated(player);
    }
  }

  private void notifyPlayerUpdated(@NonNull Player player) {
    for (PlayerLifecycleListener lifecycleListener : lifecycleListeners) {
      lifecycleListener.playerUpdated(player);
    }
  }

  private void notifyPlayerDeleted(@NonNull Player player) {
    for (PlayerLifecycleListener lifecycleListener : lifecycleListeners) {
      lifecycleListener.playerDeleted(player);
    }
  }
}
