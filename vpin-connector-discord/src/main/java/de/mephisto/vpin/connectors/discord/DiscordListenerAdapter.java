package de.mephisto.vpin.connectors.discord;

import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Answers the bot commands sent as direct message to the bot.
 * Commands are executed on an own thread, so slow commands (e.g. a highscore scan) don't block the JDA event handling.
 */
public class DiscordListenerAdapter extends ListenerAdapter {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private volatile List<Long> commandsAllowList = List.of();
  private volatile boolean commandsEnabled = true;

  private final DiscordClient discordClient;
  private final DiscordCommandResolver commandResolver;
  private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "Discord Bot Commands");
    t.setDaemon(true);
    return t;
  });

  public DiscordListenerAdapter(DiscordClient discordClient, DiscordCommandResolver commandResolver) {
    this.discordClient = discordClient;
    this.commandResolver = commandResolver;
  }

  /**
   * The ids of the users that may execute bot commands, an empty list allows everyone.
   */
  public void setCommandsAllowList(List<Long> commandsAllowList) {
    this.commandsAllowList = List.copyOf(commandsAllowList);
  }

  public void setCommandsEnabled(boolean commandsEnabled) {
    this.commandsEnabled = commandsEnabled;
  }

  public void shutdown() {
    executor.shutdownNow();
  }

  /**
   * Bot commands are only accepted as direct message and only from allowed users.
   */
  boolean isAccepted(ChannelType channelType, long authorId) {
    if (!commandsEnabled) {
      LOG.info("Discord bot command ignored, bot commands are disabled.");
      return false;
    }
    if (channelType != ChannelType.PRIVATE) {
      return false;
    }

    List<Long> allowList = commandsAllowList;
    if (allowList.isEmpty() || allowList.contains(authorId)) {
      return true;
    }
    LOG.info("Discord bot command has been filtered by the allow list.");
    return false;
  }

  @Override
  public void onMessageReceived(MessageReceivedEvent event) {
    if (event.getAuthor().isBot()) {
      return;
    }

    String content = event.getMessage().getContentRaw();
    if (!content.startsWith("/") || !isAccepted(event.getChannelType(), event.getAuthor().getIdLong())) {
      return;
    }

    MessageChannel channel = event.getChannel();
    executor.submit(() -> {
      try {
        String result = execute(content);
        for (String part : DiscordMessageSplitter.split(result)) {
          channel.sendMessage(part).queue(null, e -> LOG.error("Failed to send bot command response: {}", e.getMessage()));
        }
      }
      catch (Exception e) {
        LOG.error("Failed to execute bot command '{}': {}", content, e.getMessage(), e);
      }
    });
  }

  String execute(String content) {
    if (commandResolver == null) {
      return "No command resolver found.";
    }

    BotCommand command = new BotCommand(discordClient != null ? discordClient.getDefaultGuildId() : -1, content, commandResolver);
    BotCommandResponse response = command.execute();
    if (response == null) {
      LOG.error("Unknown bot command '{}'", content);
      return null;
    }
    return response.toDiscordMarkup();
  }
}
