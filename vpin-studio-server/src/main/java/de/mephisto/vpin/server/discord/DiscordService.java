package de.mephisto.vpin.server.discord;

import de.mephisto.vpin.connectors.discord.BotCommand;
import de.mephisto.vpin.connectors.discord.BotCommandResponse;
import de.mephisto.vpin.connectors.discord.DiscordClient;
import de.mephisto.vpin.connectors.discord.DiscordCommandResolver;
import de.mephisto.vpin.connectors.discord.DiscordMember;
import de.mephisto.vpin.connectors.discord.DiscordTextChannel;
import de.mephisto.vpin.connectors.discord.GuildInfo;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.discord.DiscordBotStatus;
import de.mephisto.vpin.restclient.discord.DiscordChannel;
import de.mephisto.vpin.restclient.discord.DiscordServer;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.restclient.players.PlayerDomain;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.util.ServerMessages;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class DiscordService implements InitializingBean, PreferenceChangedListener, DiscordCommandResolver {
  private final static Logger LOG = LoggerFactory.getLogger(DiscordService.class);

  private volatile DiscordClient discordClient;

  @Autowired
  private PreferencesService preferencesService;

  private volatile DiscordBotCommandListener botCommandListener;

  @NonNull
  public List<DiscordMember> getMembers(long serverId) {
    DiscordClient client = this.discordClient;
    if (client != null) {
      return client.getMembers(serverId);
    }
    return Collections.emptyList();
  }

  @Nullable
  public DiscordChannel getChannel(long serverId, long channelId) {
    return getChannels(serverId).stream().filter(c -> c.getId() == channelId).findFirst().orElse(null);
  }

  /**
   * The channels of the default server the bot can post into.
   */
  public List<DiscordChannel> getChannels() {
    return getChannels(-1);
  }

  /**
   * The channels of the given server the bot can post into.
   */
  public List<DiscordChannel> getChannels(long guildId) {
    DiscordClient client = this.discordClient;
    if (client != null) {
      return client.getChannels(guildId).stream().map(this::toChannel).collect(Collectors.toList());
    }
    return Collections.emptyList();
  }

  /**
   * Sends the given text, split into several messages if it exceeds the Discord limit.
   *
   * @return the id of the (last) sent message, -1 if the message could not be sent
   */
  public long sendMessage(long serverId, long channelId, String message) {
    DiscordClient client = this.discordClient;
    if (client != null) {
      try {
        SLOG.info("Sending discord message to channel " + channelId);
        return client.sendMessage(serverId, channelId, message);
      }
      catch (Exception e) {
        LOG.error("Failed to send Discord message: {}", e.getMessage(), e);
      }
    }
    return -1;
  }

  public long sendMessage(long serverId, long channelId, MessageEmbed message) {
    DiscordClient client = this.discordClient;
    if (client != null) {
      try {
        SLOG.info("Sending discord message to channel " + channelId);
        return client.sendMessage(serverId, channelId, message);
      }
      catch (Exception e) {
        LOG.error("Failed to send Discord message: {}", e.getMessage(), e);
      }
    }
    return -1;
  }

  public long sendMessage(long serverId, long channelId, String message, byte[] data, String name, @Nullable String imageText) {
    DiscordClient client = this.discordClient;
    if (client != null) {
      try {
        SLOG.info("Sending discord message with image to channel " + channelId);
        return client.sendMessage(serverId, channelId, message, data, name, imageText);
      }
      catch (Exception e) {
        LOG.error("Failed to send Discord message with image: {}", e.getMessage(), e);
      }
    }
    return -1;
  }

  /**
   * Sends the message to the default highscore channel.
   *
   * @return the id of the sent message, -1 if no default channel is configured or sending failed
   */
  public long sendDefaultHighscoreMessage(String message) {
    long guildId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    long channelId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_CHANNEL_ID, -1);
    if (this.discordClient != null && guildId > 0 && channelId > 0) {
      return this.sendMessage(guildId, channelId, message);
    }
    return -1;
  }

  public long getBotId() {
    DiscordClient client = this.discordClient;
    if (client != null) {
      return client.getBotId();
    }
    return -1;
  }

  @Nullable
  public DiscordMember getBot() {
    DiscordClient client = this.discordClient;
    if (client != null) {
      return client.getBot();
    }
    return null;
  }

  public boolean isEnabled() {
    return this.discordClient != null;
  }

  /**
   * (Re-)creates the bot connection for the current token. Synchronized, so that the startup initialization and a
   * settings validation can't create two connections for the same token.
   */
  private synchronized DiscordClient recreateDiscordClient() throws Exception {
    String botToken = (String) preferencesService.getPreferenceValue(PreferenceNames.DISCORD_BOT_TOKEN);
    DiscordClient existing = this.discordClient;

    if (existing != null) {
      if (!StringUtils.isEmpty(botToken) && botToken.equals(existing.getBotToken())) {
        return existing;
      }
      this.discordClient = null;
      try {
        existing.shutdown();
        LOG.info("Discord client has been shutdown, because the token was changed.");
      }
      catch (Exception e) {
        LOG.warn("Error in JDA shutdown: {}", e.getMessage());
      }
    }

    if (StringUtils.isEmpty(botToken)) {
      LOG.info("Skipped discord client creation, no bot token set.");
      return null;
    }

    try {
      DiscordClient client = new DiscordClient(botToken, this);
      applyDefaultDiscordSettings(client);
      this.discordClient = client;
      LOG.info("Recreated Discord client.");
      return client;
    }
    catch (Exception e) {
      LOG.error("Failed to create discord client: {}. Try to update your settings to create a valid client.", e.getMessage());
      throw e;
    }
  }

  public void setBotCommandListener(DiscordBotCommandListener listener) {
    this.botCommandListener = listener;
  }

  @Override
  public BotCommandResponse resolveCommand(BotCommand cmd) {
    DiscordBotCommandListener listener = this.botCommandListener;
    if (listener != null) {
      return listener.onBotCommand(cmd);
    }
    return null;
  }

  /**
   * Shows the given table as activity of the bot, null clears it.
   */
  public void setActivity(@Nullable String status) {
    DiscordClient client = this.discordClient;
    if (client != null) {
      if (status != null && !isBotActivityEnabled()) {
        return;
      }
      client.setActivity(status);
    }
  }

  @Nullable
  public DiscordServer getServer(long serverId) {
    DiscordClient client = this.discordClient;
    if (client != null) {
      GuildInfo guild = client.getGuildById(serverId);
      if (guild != null) {
        return toServer(guild);
      }
    }
    return null;
  }

  public List<DiscordServer> getServers() {
    DiscordClient client = this.discordClient;
    if (client != null) {
      return client.getGuilds().stream().map(this::toServer).collect(Collectors.toList());
    }
    return Collections.emptyList();
  }

  @Nullable
  public Player getPlayerByInitials(long serverId, @Nullable String initials) {
    DiscordClient client = this.discordClient;
    if (serverId <= 0 || client == null || StringUtils.isEmpty(initials)) {
      return null;
    }

    List<DiscordMember> results = client.getMembersByInitials(serverId, initials);
    if (results.isEmpty()) {
      return null;
    }

    Optional<DiscordMember> realPlayer = results.stream().filter(member -> !member.isBot()).findFirst();
    return toPlayer(realPlayer.orElse(results.getFirst()));
  }

  /**
   * All members of the given server, e.g. for the allow list selection.
   */
  public List<Player> getPlayers(long serverId) {
    List<Player> players = new ArrayList<>();
    for (DiscordMember member : this.getMembers(serverId)) {
      players.add(toPlayer(member));
    }
    players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
    return players;
  }

  /**
   * The members of the default server that can be matched with highscores, i.e. that have initials in their name.
   */
  public List<Player> getPlayers() {
    DiscordClient client = this.discordClient;
    if (client == null) {
      return Collections.emptyList();
    }

    List<Player> players = new ArrayList<>();
    for (DiscordMember member : client.getMembers()) {
      if (!StringUtils.isEmpty(member.getInitials())) {
        players.add(toPlayer(member));
      }
    }
    players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
    return players;
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    try {
      if (propertyName.equals(PreferenceNames.DISCORD_BOT_TOKEN)) {
        LOG.info("Detected Discord config change, updating BOT.");
        recreateDiscordClient();
      }
      else if (propertyName.equals(PreferenceNames.DISCORD_GUILD_ID)
          || propertyName.equals(PreferenceNames.DISCORD_BOT_ALLOW_LIST)
          || propertyName.equals(PreferenceNames.DISCORD_BOT_COMMANDS_ENABLED)) {
        DiscordClient client = this.discordClient;
        if (client != null) {
          applyDefaultDiscordSettings(client);
          LOG.info("Re-applied discord settings.");
        }
      }
      else if (propertyName.equals(PreferenceNames.DISCORD_BOT_ACTIVITY_ENABLED) && !isBotActivityEnabled()) {
        setActivity(null);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to update discord preferences: {}", e.getMessage());
    }
  }

  private void applyDefaultDiscordSettings(@NonNull DiscordClient client) {
    client.setCommandsAllowList(getAllowListIds());
    client.setCommandsEnabled(getBooleanPreference(PreferenceNames.DISCORD_BOT_COMMANDS_ENABLED, true));
    client.setDefaultGuildId(preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1));
  }

  private boolean isBotActivityEnabled() {
    return getBooleanPreference(PreferenceNames.DISCORD_BOT_ACTIVITY_ENABLED, true);
  }

  private boolean getBooleanPreference(String key, boolean defaultValue) {
    Object value = preferencesService.getPreferenceValue(key);
    if (value instanceof Boolean b) {
      return b;
    }
    if (value != null && !StringUtils.isEmpty(String.valueOf(value))) {
      return Boolean.parseBoolean(String.valueOf(value));
    }
    return defaultValue;
  }

  public void shutdown() {
    DiscordClient client = this.discordClient;
    if (client != null) {
      client.close();
    }
  }

  //------------------------------ Model Helper ------------------------------------------------------------------------

  private Player toPlayer(@NonNull DiscordMember member) {
    DiscordPlayer player = new DiscordPlayer();
    player.setId(member.getId());
    player.setName(member.getName());
    player.setInitials(member.getInitials());
    player.setAvatarUrl(member.getAvatarUrl());
    player.setDomain(PlayerDomain.DISCORD.name());
    player.setBot(member.isBot());
    return player;
  }

  private DiscordServer toServer(@NonNull GuildInfo guild) {
    DiscordServer s = new DiscordServer();
    s.setOwnerId(guild.getOwnerId());
    s.setId(guild.getId());
    s.setName(guild.getName());
    s.setAvatarUrl(guild.getAvatarUrl());
    return s;
  }

  private DiscordChannel toChannel(@NonNull DiscordTextChannel channel) {
    DiscordChannel s = new DiscordChannel();
    s.setId(channel.getId());
    s.setName(channel.getName());
    s.setCreationDate(channel.getCreationDate());
    return s;
  }

  /**
   * The raw user ids of the allow list. Used for the command filter, so users that can't be resolved
   * (e.g. not cached yet) still count and the list never turns into "everyone" by accident.
   */
  public List<Long> getAllowListIds() {
    List<Long> result = new ArrayList<>();
    String allowList = (String) preferencesService.getPreferenceValue(PreferenceNames.DISCORD_BOT_ALLOW_LIST);
    if (!StringUtils.isEmpty(allowList)) {
      for (String item : allowList.split(",")) {
        try {
          if (!StringUtils.isBlank(item)) {
            result.add(Long.parseLong(item.trim()));
          }
        }
        catch (NumberFormatException e) {
          LOG.warn("Ignored invalid Discord allow list entry \"{}\"", item);
        }
      }
    }
    return result;
  }

  /**
   * The allow list for display. Users that can't be resolved are returned with their id as name,
   * so they stay visible and are not dropped when the list is edited.
   */
  public List<Player> getAllowList() {
    List<Player> result = new ArrayList<>();
    DiscordClient client = this.discordClient;
    for (Long id : getAllowListIds()) {
      DiscordMember member = client != null ? client.getMember(id) : null;
      if (member != null) {
        result.add(toPlayer(member));
      }
      else {
        DiscordPlayer player = new DiscordPlayer();
        player.setId(id);
        player.setName(String.valueOf(id));
        player.setDomain(PlayerDomain.DISCORD.name());
        result.add(player);
      }
    }
    return result;
  }

  /**
   * Nothing is cached on the server anymore, the JDA cache is always up to date. Kept for the REST API.
   */
  public boolean clearCache() {
    return true;
  }

  /**
   * Checks the bot connection and the configured server and channels.
   * Problems are only reported: the configuration is never changed here, since a lookup can also fail temporarily.
   */
  public DiscordBotStatus validateSettings() {
    DiscordBotStatus status = new DiscordBotStatus();
    DiscordClient client;
    try {
      client = this.discordClient;
      if (client == null) {
        client = this.recreateDiscordClient();
      }
    }
    catch (Exception e) {
      LOG.error("Failed to initialize Discord client: {}", e.getMessage(), e);
      status.setError(ServerMessages.msg("discord.settings.error.init", e.getMessage()));
      return status;
    }

    if (client == null) {
      return status;
    }

    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    long channelId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_CHANNEL_ID, -1);
    long updatesChannelId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_UPDATES_CHANNEL_ID, -1);

    try {
      status.setName(client.getBot().getName());
      status.setBotId(client.getBotId());

      if (serverId > 0) {
        if (client.getGuildById(serverId) == null) {
          status.setError(ServerMessages.msg("discord.settings.error.no_server"));
          return status;
        }

        for (long id : new long[]{channelId, updatesChannelId}) {
          if (id > 0 && getChannel(serverId, id) == null) {
            status.setError(ServerMessages.msg("discord.settings.error.no_channel"));
            return status;
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to validate Discord settings: {}", e.getMessage(), e);
      status.setError(ServerMessages.msg("discord.settings.error.validate", e.getMessage()));
    }

    return status;
  }

  @Override
  public void afterPropertiesSet() {
    preferencesService.addChangeListener(this);
    //async discord init
    Thread initializer = new Thread(() -> {
      try {
        this.recreateDiscordClient();
      }
      catch (Exception e) {
        LOG.error("Failed to initialize Discord Service: {}", e.getMessage());
      }
    }, "Discord Initializer");
    initializer.setDaemon(true);
    initializer.start();
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
