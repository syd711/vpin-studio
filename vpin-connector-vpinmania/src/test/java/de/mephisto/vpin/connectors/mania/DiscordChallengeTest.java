package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.DiscordChallengeOptOut;
import de.mephisto.vpin.connectors.mania.model.DiscordChallengeOptOutResponse;
import de.mephisto.vpin.connectors.mania.model.DiscordChallengesResponse;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

public class DiscordChallengeTest extends AbstractManiaClientTest {
  private static final String GUILD_ID = "123456789012345678";
  private static final String CHANNEL_ID = "876543210987654321";

  @Test
  public void testChallenges() {
    DiscordChallengesResponse response = getClient().getDiscordChallengeClient().getChallenges();
    assertNotNull(response);
    assertTrue(response.getChallenges().isEmpty());
    assertTrue(response.getOptOuts().isEmpty());
  }

  @Test
  public void testServersWithoutDiscord() {
    // the test user has no linked Discord account
    ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> getClient().getDiscordChallengeClient().getServers());
    assertEquals(409, e.getStatusCode().value());
  }

  @Test
  public void testOptOut() throws Exception {
    DiscordChallengeClient client = getClient().getDiscordChallengeClient();

    DiscordChallengeOptOutResponse response = client.optOut(GUILD_ID, CHANNEL_ID);
    assertEquals(1, response.getOptOuts().size());
    DiscordChallengeOptOut optOut = response.getOptOuts().get(0);
    assertEquals(GUILD_ID, optOut.getGuildId());
    assertEquals(CHANNEL_ID, optOut.getChannelId());
    assertFalse(optOut.isServerWide());
    assertNotNull(optOut.getCreationDate());

    response = client.optOut(GUILD_ID, null);
    assertEquals(2, response.getOptOuts().size());
    assertEquals(2, client.getChallenges().getOptOuts().size());

    response = client.optIn(GUILD_ID, CHANNEL_ID);
    assertEquals(1, response.getOptOuts().size());
    assertTrue(response.getOptOuts().get(0).isServerWide());

    response = client.optIn(GUILD_ID, null);
    assertTrue(response.getOptOuts().isEmpty());

    assertThrows(ResponseStatusException.class, () -> client.optIn(GUILD_ID, null));
    assertThrows(ResponseStatusException.class, () -> client.optOut("invalid", null));
  }
}
