package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.commons.fx.ImageUtil;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.competitions.CompetitionType;
import de.mephisto.vpin.restclient.mcp.McpToolGroup;
import de.mephisto.vpin.server.achievements.AchievementsQueryService;
import de.mephisto.vpin.server.assets.Asset;
import de.mephisto.vpin.server.assets.AssetService;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionResource;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static de.mephisto.vpin.server.mcp.McpTableTools.prop;
import static de.mephisto.vpin.server.mcp.McpTableTools.schema;

/**
 * MCP tools for the players of the cabinet, their achievements and the changes of offline competitions.
 */
@Service
public class McpPlayerTools implements McpToolProvider {
  private final static Logger LOG = LoggerFactory.getLogger(McpPlayerTools.class);

  private static final int MAX_TABLES = 100;

  /**
   * Avatars are scaled down to this size, like the uploads of the VPin Studio.
   */
  static final int AVATAR_SIZE = 300;
  static final int MAX_AVATAR_BYTES = 10 * 1024 * 1024;

  @Autowired
  private PlayerService playerService;

  @Autowired
  private CompetitionService competitionService;

  @Autowired
  private ActivePlayerService activePlayerService;

  @Autowired
  private SystemService systemService;

  @Autowired
  private AchievementsQueryService achievementsQueryService;

  @Autowired
  private AssetService assetService;

  @Lazy
  @Autowired
  private CompetitionResource competitionResource;

  @Override
  public List<McpTool> getTools() {
    List<McpTool> tools = new ArrayList<>();
    Map<String, Object> playerId = schema(Map.of("id", prop("integer", "The player id, see list_players.")), List.of("id"));

    tools.add(McpTool.read("list_players", "List players",
        "Lists the players of the cabinet with their id, name, initials, whether they are the administrator, "
            + "whether achievements are tracked for them and whether they are linked with a VPin Mania account.",
        schema(Map.of(), List.of()), args -> playerService.getBuildInPlayers().stream().map(this::toPlayer).toList()));

    tools.add(McpTool.read("get_player_achievements", "Get player achievements",
        "Returns the achievements of a player: level, unlocked achievements and badges, and the tables with their "
            + "achievement progress. Without an id the overview of all players is returned.",
        schema(Map.of(
            "id", prop("integer", "The player id, see list_players. Without it all players are summarized."),
            "includeTables", prop("boolean", "Also return the achievement progress per table, default false.")), List.of()),
        this::getAchievements));

    tools.add(McpTool.read("get_active_player", "Get active player",
        "Returns the player who is currently playing on the cabinet. Anonymous (\"???\") highscores and the achievements "
            + "are credited to this player. Without a selection the default player (administrator) is active.",
        schema(Map.of(), List.of()), args -> {
          Player active = activePlayerService.getActivePlayer();
          if (active == null) {
            throw new McpToolException("There are no players, create one in the VPin Studio first.");
          }
          return toPlayer(active);
        }));

    tools.add(McpTool.write(McpToolGroup.COMPETITIONS, "set_active_player", "Set active player",
        "Makes a player the active player of the cabinet: anonymous highscores and achievements of the next games are "
            + "credited to this player. A notification is shown on the cabinet.",
        playerId, args -> {
          Player player = activePlayerService.setActivePlayer(requirePlayer(args.requireInt("id")).getId());
          if (player == null) {
            throw new McpToolException("The player could not be activated.");
          }
          return toPlayer(player);
        }));

    Map<String, Object> playerProps = new LinkedHashMap<>();
    playerProps.put("id", prop("integer", "The player id, see list_players."));
    playerProps.put("name", prop("string", "The name of the player."));
    playerProps.put("initials", prop("string", "The three letter initials used in the highscores, unique among the players."));
    playerProps.put("competitionName", prop("string", "The name shown in competitions, an empty string removes it."));
    playerProps.put("achievementsEnabled", prop("boolean", "Track achievements for this player."));
    playerProps.put("defaultPlayer", prop("boolean", "true makes this player the default player (administrator) of the cabinet, "
        + "the previous default player loses the role. To take the role away, make another player the default player."));
    tools.add(McpTool.write(McpToolGroup.COMPETITIONS, "update_player", "Update player",
        "Changes the name, initials, competition name, achievement tracking or the default player role of a player. "
            + "Only the given fields are changed.",
        schema(playerProps, List.of("id")), this::updatePlayer));

    Map<String, Object> createProps = new LinkedHashMap<>(playerProps);
    createProps.remove("id");
    createProps.put("achievementsEnabled", prop("boolean", "Track achievements for this player, default true."));
    createProps.put("defaultPlayer", prop("boolean", "true makes the new player the default player (administrator) of the cabinet, "
        + "the previous default player loses the role. The first player of a cabinet is always the default player."));
    tools.add(McpTool.write(McpToolGroup.COMPETITIONS, "create_player", "Create player",
        "Adds a player to the cabinet. Highscores with the initials of the player are credited to them. "
            + "An avatar, a VPin Mania account or a World of VPin key can only be set in the VPin Studio.",
        schema(createProps, List.of("name", "initials")), this::createPlayer));

    tools.add(McpTool.delete(McpToolGroup.COMPETITIONS, "delete_player", "Delete player",
        "Deletes a player together with the achievements recorded for them. The default player can not be deleted, "
            + "players linked with a VPin Mania account only in the VPin Studio (their online account is deleted too). "
            + "Highscores are kept. Ask the user for confirmation first.",
        playerId, this::deletePlayer));

    tools.add(McpTool.write(McpToolGroup.COMPETITIONS, "set_player_avatar", "Set player avatar",
        "Sets the avatar picture of a player from an image URL or from base64 encoded image data (PNG, JPG, GIF or "
            + "BMP, at most 10 MB). The image is scaled down to " + AVATAR_SIZE + " pixels and shown in the highscores, "
            + "competitions and the player switcher. The picture of a linked VPin Mania account is not changed.",
        schema(Map.of(
            "id", prop("integer", "The player id, see list_players."),
            "imageUrl", prop("string", "http(s) URL of the image, downloaded by the cabinet."),
            "imageBase64", prop("string", "The image as base64 data, optionally as data URI (\"data:image/png;base64,...\").")), List.of("id")),
        this::setAvatar));

    Map<String, Object> competitionProps = new LinkedHashMap<>();
    competitionProps.put("id", prop("integer", "The competition id, see list_competitions."));
    competitionProps.put("name", prop("string", "Name of the competition, at most 40 characters."));
    competitionProps.put("startDate", prop("string", "Start in local time, \"YYYY-MM-DD\" (midnight) or \"YYYY-MM-DDTHH:MM\". Only for competitions that have not started yet."));
    competitionProps.put("endDate", prop("string", "End in local time, \"YYYY-MM-DD\" (midnight) or \"YYYY-MM-DDTHH:MM\"."));
    competitionProps.put("badge", prop("string", "Badge, see list_competition_badges. An empty string removes it."));
    tools.add(McpTool.write(McpToolGroup.COMPETITIONS, "update_competition", "Update competition",
        "Changes the name, dates or badge of an offline competition that has not finished yet. Only the given fields are changed.",
        schema(competitionProps, List.of("id")), this::updateCompetition));
    return tools;
  }

  //-------------------------------- read -------------------------------------------------------------

  private Object getAchievements(McpArguments args) {
    Integer id = args.getInt("id");
    if (id == null) {
      return achievementsQueryService.getPlayers();
    }
    requirePlayer(id);
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("player", achievementsQueryService.getPlayerAchievements(id));
    if (args.getBoolean("includeTables", false)) {
      result.put("tables", achievementsQueryService.getTables(id).stream().limit(MAX_TABLES).toList());
    }
    return result;
  }

  //-------------------------------- write ------------------------------------------------------------

  private Object updatePlayer(McpArguments args) {
    Player player = requirePlayer(args.requireInt("id"));
    List<String> updated = applyPlayerFields(player, args);
    boolean makeDefault = args.getBoolean("defaultPlayer", false);
    if (args.has("defaultPlayer") && !makeDefault && player.isAdministrative()) {
      throw new McpToolException("There must be a default player: make another player the default player instead.");
    }
    if (makeDefault && !player.isAdministrative()) {
      updated.add("defaultPlayer");
    }
    if (updated.isEmpty()) {
      throw new McpToolException("Nothing to update: pass name, initials, competitionName, achievementsEnabled or defaultPlayer.");
    }
    Player saved = playerService.save(player);
    if (updated.contains("defaultPlayer")) {
      saved = makeDefaultPlayer(saved);
    }
    LOG.info("MCP: updated player \"{}\": {}", saved.getName(), updated);
    Map<String, Object> result = toPlayer(saved);
    result.put("updated", updated);
    return result;
  }

  private Object createPlayer(McpArguments args) {
    if (!args.has("name") || !args.has("initials")) {
      throw new McpToolException("A new player needs a name and initials.");
    }
    Player player = new Player();
    player.setAchievementsEnabled(true);
    applyPlayerFields(player, args);
    Player saved = playerService.save(player);
    if (args.getBoolean("defaultPlayer", false) && !saved.isAdministrative()) {
      saved = makeDefaultPlayer(saved);
    }
    LOG.info("MCP: created player \"{}\" ({})", saved.getName(), saved.getInitials());
    return toPlayer(saved);
  }

  private Object deletePlayer(McpArguments args) {
    Player player = requirePlayer(args.requireInt("id"));
    if (player.isAdministrative()) {
      throw new McpToolException("\"" + player.getName() + "\" is the default player and can not be deleted. "
          + "Make another player the default player first.");
    }
    if (StringUtils.isNotEmpty(player.getManiaAccountUuid())) {
      throw new McpToolException("\"" + player.getName() + "\" is linked with a VPin Mania account. "
          + "Delete the player in the VPin Studio, so the online account is deleted too.");
    }
    playerService.delete(player.getId());
    LOG.info("MCP: deleted player \"{}\" ({})", player.getName(), player.getId());
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("deleted", player.getId());
    result.put("name", player.getName());
    return result;
  }

  private Object setAvatar(McpArguments args) {
    Player player = requirePlayer(args.requireInt("id"));
    String url = StringUtils.trimToNull(args.getString("imageUrl"));
    String base64 = StringUtils.trimToNull(args.getString("imageBase64"));
    if ((url == null) == (base64 == null)) {
      throw new McpToolException("Pass either imageUrl or imageBase64.");
    }
    byte[] data = url != null ? McpDownloads.downloadBytes(url, MAX_AVATAR_BYTES, Duration.ofSeconds(30)) : decodeBase64(base64);
    byte[] avatar = toAvatar(data);

    long assetId = player.getAvatar() != null && player.getAvatar().getId() != null ? player.getAvatar().getId() : -1;
    Asset asset = assetService.saveOrUpdate(avatar, assetId, "avatar.png", AssetType.AVATAR.name(), null);
    player.setAvatar(asset);
    Player saved = playerService.save(player);
    LOG.info("MCP: set the avatar of player \"{}\" ({} bytes)", saved.getName(), avatar.length);
    Map<String, Object> result = toPlayer(saved);
    result.put("avatar", "updated");
    return result;
  }

  /**
   * Checks that the data is an image and scales it down like the avatar uploads of the VPin Studio.
   *
   * @return the avatar as PNG
   */
  static byte[] toAvatar(byte[] data) {
    try {
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
      if (image == null) {
        throw new McpToolException("The data is not a supported image (PNG, JPG, GIF or BMP).");
      }
      if (image.getWidth() > AVATAR_SIZE && image.getHeight() > AVATAR_SIZE) {
        image = ImageUtil.resizeImage(image, AVATAR_SIZE);
      }
      return ImageUtil.toBytes(image);
    }
    catch (IOException e) {
      throw new McpToolException("The image could not be read: " + e.getMessage());
    }
  }

  static byte[] decodeBase64(String value) {
    String data = value;
    int comma = data.indexOf(',');
    if (data.startsWith("data:") && comma > 0) {
      data = data.substring(comma + 1);
    }
    try {
      byte[] bytes = Base64.getMimeDecoder().decode(data);
      if (bytes.length > MAX_AVATAR_BYTES) {
        throw new McpToolException("The image is larger than 10 MB.");
      }
      return bytes;
    }
    catch (IllegalArgumentException e) {
      throw new McpToolException("imageBase64 is not valid base64 data.");
    }
  }

  /**
   * Applies name, initials, competition name and achievement tracking of the arguments to the player.
   *
   * @return the names of the changed fields
   */
  private List<String> applyPlayerFields(Player player, McpArguments args) {
    List<String> updated = new ArrayList<>();
    if (args.has("name")) {
      String name = StringUtils.trimToNull(args.getString("name"));
      if (name == null) {
        throw new McpToolException("The name must not be empty.");
      }
      player.setName(name);
      updated.add("name");
    }
    if (args.has("initials")) {
      String initials = StringUtils.trimToEmpty(args.getString("initials")).toUpperCase(Locale.ROOT);
      if (initials.length() != 3) {
        throw new McpToolException("The initials must have exactly three characters.");
      }
      Optional<Player> duplicate = playerService.getBuildInPlayers().stream()
          .filter(p -> !Objects.equals(p.getId(), player.getId()) && initials.equalsIgnoreCase(p.getInitials())).findFirst();
      if (duplicate.isPresent()) {
        throw new McpToolException("The initials " + initials + " are already used by " + duplicate.get().getName() + ".");
      }
      player.setInitials(initials);
      updated.add("initials");
    }
    if (args.has("competitionName")) {
      player.setCompetitionName(StringUtils.trimToNull(args.getString("competitionName")));
      updated.add("competitionName");
    }
    Boolean achievements = args.getBooleanOrNull("achievementsEnabled");
    if (achievements != null) {
      player.setAchievementsEnabled(achievements);
      updated.add("achievementsEnabled");
    }
    return updated;
  }

  /**
   * Moves the default player role to the given player: there is only one default player.
   */
  private Player makeDefaultPlayer(Player player) {
    Player previous = playerService.getAdminPlayer();
    if (previous != null && !Objects.equals(previous.getId(), player.getId())) {
      previous.setAdministrative(false);
      playerService.save(previous);
      LOG.info("MCP: \"{}\" is no longer the default player", previous.getName());
    }
    player.setAdministrative(true);
    return playerService.save(player);
  }

  private Object updateCompetition(McpArguments args) {
    int id = args.requireInt("id");
    Competition competition = competitionService.getCompetition(id);
    if (competition == null) {
      throw new McpToolException("No competition found for id " + id + ", use list_competitions to look up the id.");
    }
    if (!CompetitionType.OFFLINE.name().equals(competition.getType())) {
      throw new McpToolException("Only offline competitions can be changed. " + competition.getType()
          + " competitions are synchronized with their online service.");
    }
    if (competition.getWinnerInitials() != null) {
      throw new McpToolException("The competition is already finished.");
    }

    List<String> updated = new ArrayList<>();
    if (args.has("name")) {
      String name = StringUtils.trimToNull(args.getString("name"));
      if (name == null || name.length() > 40) {
        throw new McpToolException("The name must not be empty or longer than 40 characters.");
      }
      competition.setName(name);
      updated.add("name");
    }
    Instant now = Instant.now();
    if (args.has("startDate")) {
      if (competition.getStartDate() != null && !competition.getStartDate().isAfter(now)) {
        throw new McpToolException("The competition has already started, its start date can not be changed.");
      }
      competition.setStartDate(McpCompetitionTools.parseDate(args.getString("startDate"), "startDate"));
      updated.add("startDate");
    }
    if (args.has("endDate")) {
      competition.setEndDate(McpCompetitionTools.parseDate(args.getString("endDate"), "endDate"));
      updated.add("endDate");
    }
    if (competition.getStartDate() != null && competition.getEndDate() != null && !competition.getStartDate().isBefore(competition.getEndDate())) {
      throw new McpToolException("The end date must be after the start date.");
    }
    if (args.has("endDate") && !competition.getEndDate().isAfter(now)) {
      throw new McpToolException("The end date must be in the future. Use finish_competition to end it now.");
    }
    if (args.has("badge")) {
      String badge = StringUtils.trimToNull(args.getString("badge"));
      if (badge != null && !systemService.getCompetitionBadges().contains(badge)) {
        throw new McpToolException("Unknown badge \"" + badge + "\", see list_competition_badges.");
      }
      competition.setBadge(badge);
      updated.add("badge");
    }
    if (updated.isEmpty()) {
      throw new McpToolException("Nothing to update: pass name, startDate, endDate or badge.");
    }
    Competition saved = competitionResource.save(competition);
    LOG.info("MCP: updated competition \"{}\": {}", saved.getName(), updated);
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("id", saved.getId());
    result.put("name", saved.getName());
    result.put("start", saved.getStartDate() != null ? saved.getStartDate().toString() : null);
    result.put("end", saved.getEndDate() != null ? saved.getEndDate().toString() : null);
    result.put("badge", saved.getBadge());
    result.put("updated", updated);
    return result;
  }

  //-------------------------------- helpers ----------------------------------------------------------

  private Player requirePlayer(long id) {
    Player player = playerService.getBuildInPlayer(id);
    if (player == null) {
      throw new McpToolException("No player found for id " + id + ", use list_players to look up the id.");
    }
    return player;
  }

  private Map<String, Object> toPlayer(Player p) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", p.getId());
    m.put("name", p.getName());
    m.put("initials", p.getInitials());
    m.put("competitionName", p.getCompetitionName());
    m.put("administrator", p.isAdministrative());
    Player active = activePlayerService.getActivePlayer();
    m.put("active", active != null && Objects.equals(active.getId(), p.getId()));
    m.put("achievementsEnabled", p.isAchievementsEnabled());
    m.put("maniaAccountLinked", StringUtils.isNotEmpty(p.getManiaAccountUuid()));
    m.put("wovpApiKeySet", StringUtils.isNotBlank(p.getWovpApiKey()));
    return m;
  }
}
