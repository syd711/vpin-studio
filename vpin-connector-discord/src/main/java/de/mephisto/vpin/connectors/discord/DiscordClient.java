package de.mephisto.vpin.connectors.discord;


import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.OnlineStatus;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Wrapper around the JDA bot connection.
 * Only ids are stored: JDA entities are always looked up from the JDA cache, because held entity objects become
 * stale after a reconnect.
 */
public class DiscordClient {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * The permissions the bot needs in a channel to post highscores and competition cards.
   */
  private final static List<Permission> POSTING_PERMISSIONS = List.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND,
      Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_ATTACH_FILES);

  private final JDA jda;
  private final DiscordListenerAdapter listenerAdapter;
  private final String botToken;
  private final long botId;
  private volatile long defaultGuildId;
  /**
   * The server that was not found by the last lookup. Logged once, since there is a lookup for every parsed score.
   */
  private volatile long missingGuildId;

  public DiscordClient(String botToken, DiscordCommandResolver commandResolver) throws Exception {
    this.listenerAdapter = new DiscordListenerAdapter(this, commandResolver);
    this.botToken = botToken;

    jda = JDABuilder.create(botToken.trim(), Arrays.asList(GatewayIntent.DIRECT_MESSAGES,
            GatewayIntent.GUILD_MESSAGES, GatewayIntent.GUILD_MEMBERS, GatewayIntent.MESSAGE_CONTENT))
        .setStatus(OnlineStatus.ONLINE)
        .setMemberCachePolicy(MemberCachePolicy.ALL)
        .addEventListeners(this.listenerAdapter)
        .build();
    jda.awaitReady();

    this.botId = jda.getSelfUser().getIdLong();
    this.loadMembers();
  }

  public DiscordMember getBot() {
    DiscordMember member = new DiscordMember();
    member.setName(jda.getSelfUser().getName());

    member.setInitials(resolveInitials(jda.getSelfUser().getName()));
    member.setId(this.botId);
    member.setAvatarUrl(jda.getSelfUser().getAvatarUrl());
    return member;
  }

  public void loadMembers() {
    List<Guild> guilds = this.jda.getGuilds();
    for (Guild guild : guilds) {
      guild.loadMembers().onSuccess(members -> {
        LOG.info("Loaded " + members.size() + " members for " + guild.getName());
      });
    }
  }

  public long getDefaultGuildId() {
    return defaultGuildId;
  }

  public void setDefaultGuildId(long defaultGuildId) {
    this.defaultGuildId = defaultGuildId;
  }

  @Nullable
  public GuildInfo getGuildById(long guildId) {
    Guild guild = getGuild(guildId);
    if (guild != null) {
      return new GuildInfo(guild);
    }
    return null;
  }

  public List<GuildInfo> getGuilds() {
    return jda.getGuilds().stream().map(GuildInfo::new).collect(Collectors.toList());
  }

  public List<DiscordMember> getMembers() {
    if (defaultGuildId > 0) {
      return this.getMembers(defaultGuildId);
    }
    return Collections.emptyList();
  }

  public List<DiscordMember> getMembers(long serverId) {
    Guild guild = getGuild(serverId);
    if (guild != null) {
      List<Member> members = guild.getMembers();
      return members.stream().map(this::toMember).collect(Collectors.toList());
    }
    return Collections.emptyList();
  }

  /**
   * Returns the members whose name contains the given initials in the format "Name | [ABC]".
   * Only the matching members are converted, so this is cheap even for large servers.
   */
  public List<DiscordMember> getMembersByInitials(long serverId, String initials) {
    Guild guild = getGuild(serverId);
    if (guild == null || initials == null) {
      return Collections.emptyList();
    }

    List<DiscordMember> result = new ArrayList<>();
    for (Member member : guild.getMembers()) {
      String memberInitials = resolveInitials(member.getEffectiveName());
      if (memberInitials != null && memberInitials.equalsIgnoreCase(initials)) {
        result.add(toMember(member));
      }
    }
    return result;
  }

  public long getBotId() {
    return botId;
  }

  public String getBotToken() {
    return botToken;
  }

  @Nullable
  public DiscordMember getMember(long serverId, long memberId) {
    Guild guild = this.getGuild(serverId);
    if (guild != null) {
      Member member = guild.getMemberById(memberId);
      if (member != null) {
        return toMember(member);
      }
    }

    return null;
  }

  @Nullable
  public DiscordMember getMember(long memberId) {
    User user = this.jda.getUserById(memberId);
    if (user != null) {
      return toMember(user);
    }
    return null;
  }

  public List<DiscordTextChannel> getChannels() {
    return getChannels(-1);
  }

  /**
   * Returns the text channels the bot can post highscores and competition cards into.
   */
  public List<DiscordTextChannel> getChannels(long serverId) {
    Guild guild = this.getGuild(serverId);
    List<DiscordTextChannel> channelList = new ArrayList<>();
    if (guild != null) {
      Member self = guild.getSelfMember();
      for (TextChannel channel : guild.getTextChannels()) {
        if (!self.hasPermission(channel, POSTING_PERMISSIONS)) {
          continue;
        }
        DiscordTextChannel t = new DiscordTextChannel();
        t.setId(channel.getIdLong());
        t.setName(channel.getName());
        t.setCreationDate(channel.getTimeCreated());
        channelList.add(t);
      }
    }
    return channelList;
  }

  public void shutdown() {
    listenerAdapter.shutdown();
    this.jda.shutdownNow();
  }

  /**
   * Sends the given text, split into several messages if it exceeds the Discord message limit.
   *
   * @return the id of the last sent message, -1 if nothing was sent
   */
  public long sendMessage(long serverId, long channelId, String msg) {
    TextChannel textChannel = getTextChannel(serverId, channelId);
    if (textChannel == null) {
      return -1;
    }

    long id = -1;
    for (String part : DiscordMessageSplitter.split(msg)) {
      Message complete = textChannel.sendMessage(part).complete();
      id = complete.getIdLong();
    }
    return id;
  }

  public long sendMessage(long serverId, long channelId, MessageEmbed msg) {
    TextChannel textChannel = getTextChannel(serverId, channelId);
    if (textChannel == null) {
      return -1;
    }
    Message complete = textChannel.sendMessageEmbeds(msg).complete();
    return complete.getIdLong();
  }

  public long sendMessage(long serverId, long channelId, String msg, byte[] image, String name, @Nullable String imageText) {
    TextChannel textChannel = getTextChannel(serverId, channelId);
    if (textChannel == null) {
      return -1;
    }

    EmbedBuilder embed = new EmbedBuilder();
    embed.setImage("attachment://" + URLEncoder.encode(name, StandardCharsets.UTF_8));
    if (imageText != null) {
      embed.setDescription(DiscordMessageSplitter.truncate(imageText, DiscordMessageSplitter.MAX_EMBED_DESCRIPTION_LENGTH));
    }
    String content = DiscordMessageSplitter.truncate(msg, DiscordMessageSplitter.MAX_MESSAGE_LENGTH);
    Message complete = textChannel.sendMessage(content).addFiles(FileUpload.fromData(image, name)).setEmbeds(embed.build()).complete();
    return complete.getIdLong();
  }

  @Nullable
  private TextChannel getTextChannel(long serverId, long channelId) {
    Guild guild = getGuild(serverId);
    if (guild == null) {
      LOG.error("No Discord server found for id '{}' to send the message to.", serverId);
      return null;
    }
    TextChannel textChannel = guild.getTextChannelById(channelId);
    if (textChannel == null) {
      LOG.error("No Discord channel found for id '{}' on server '{}' to send the message to.", channelId, guild.getName());
    }
    return textChannel;
  }

  private DiscordMember toMember(Member member) {
    String name = member.getEffectiveName();
    String initials = resolveInitials(name);

    DiscordMember discordMember = new DiscordMember();
    discordMember.setId(member.getIdLong());
    discordMember.setName(name);
    discordMember.setDisplayName(member.getEffectiveName());
    discordMember.setInitials(initials);
    discordMember.setBot(member.getUser().isBot());
    discordMember.setAvatarUrl(member.getEffectiveAvatarUrl());
    return discordMember;
  }

  private DiscordMember toMember(User member) {
    String name = member.getName();
    String initials = resolveInitials(name);

    DiscordMember discordMember = new DiscordMember();
    discordMember.setId(member.getIdLong());
    discordMember.setName(name);
    discordMember.setInitials(initials);
    discordMember.setBot(member.isBot());
    discordMember.setAvatarUrl(member.getEffectiveAvatarUrl());
    return discordMember;
  }

  /**
   * The pattern to match the user to initials
   *
   * @param effectiveName the name of the Discord User.
   */
  static String resolveInitials(String effectiveName) {
    String initials = null;
    if (effectiveName != null && effectiveName.contains("|") && effectiveName.contains("[")) {
      initials = effectiveName.substring(effectiveName.indexOf("[") + 1);
      if (initials.contains("]")) {
        initials = initials.substring(0, initials.indexOf("]"));
      }
      initials = initials.trim();
    }
    return initials;
  }

  /**
   * Updates the online status with the active game info.
   */
  public void setActivity(String status) {
    try {
      if (status == null) {
        this.jda.getPresence().setActivity(null);
      }
      else {
        this.jda.getPresence().setActivity(Activity.playing("\"" + status + "\""));
      }
    }
    catch (Exception e) {
      LOG.error("Discord activity update failed: " + e.getMessage());
    }
  }

  public void setCommandsAllowList(List<Long> commandsAllowList) {
    this.listenerAdapter.setCommandsAllowList(commandsAllowList);
  }

  public void setCommandsEnabled(boolean commandsEnabled) {
    this.listenerAdapter.setCommandsEnabled(commandsEnabled);
  }

  @Nullable
  private Guild getGuild(long serverId) {
    long id = serverId > 0 ? serverId : defaultGuildId;
    if (id <= 0) {
      return null;
    }
    Guild guild = jda.getGuildById(id);
    if (guild == null) {
      if (missingGuildId != id) {
        missingGuildId = id;
        LOG.warn("No Discord server found for id \"{}\", check the server selection in the bot settings.", id);
      }
    }
    else if (missingGuildId == id) {
      missingGuildId = 0;
    }
    return guild;
  }

  public void close() {
    listenerAdapter.shutdown();
    jda.shutdownNow();
    LOG.info("Discord client shutdown finished.");
  }
}
