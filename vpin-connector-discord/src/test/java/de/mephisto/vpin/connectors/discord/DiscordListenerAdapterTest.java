package de.mephisto.vpin.connectors.discord;

import net.dv8tion.jda.api.entities.channel.ChannelType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiscordListenerAdapterTest {

  private final DiscordListenerAdapter adapter = new DiscordListenerAdapter(null, cmd -> () -> "ok " + cmd.getCommand());

  @Test
  void directMessage_isAccepted_whenAllowListIsEmpty() {
    assertTrue(adapter.isAccepted(ChannelType.PRIVATE, 1L));
  }

  @Test
  void guildMessage_isNeverAccepted() {
    assertFalse(adapter.isAccepted(ChannelType.TEXT, 1L));
  }

  @Test
  void allowList_filtersUnknownUsers() {
    adapter.setCommandsAllowList(List.of(42L));
    assertTrue(adapter.isAccepted(ChannelType.PRIVATE, 42L));
    assertFalse(adapter.isAccepted(ChannelType.PRIVATE, 1L));
  }

  @Test
  void disabledCommands_areNeverAccepted() {
    adapter.setCommandsEnabled(false);
    assertFalse(adapter.isAccepted(ChannelType.PRIVATE, 1L));
  }

  @Test
  void execute_passesCommandToResolver() {
    assertEquals("ok hs", adapter.execute("/hs medieval"));
  }

  @Test
  void resolveInitials_parsesNicknames() {
    assertEquals("ABC", DiscordClient.resolveInitials("Matthias | [ABC]"));
    assertNull(DiscordClient.resolveInitials("Matthias [ABC]"));
    assertNull(DiscordClient.resolveInitials(null));
  }
}
