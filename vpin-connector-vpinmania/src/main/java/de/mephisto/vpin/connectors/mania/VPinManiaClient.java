package de.mephisto.vpin.connectors.mania;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VPinManiaClient {
  private final static Logger LOG = LoggerFactory.getLogger(VPinManiaClient.class);

  private final RestClient restClient;

  private final UserClient userClient;
  private final CabinetClient cabinetClient;
  private final ContactClient contactClient;
  private final AccountClient accountClient;
  private final HighscoreClient highscoreClient;
  private final VPSTableClient vpsTableClient;
  private final DiscordChallengeClient discordChallengeClient;
  private final AchievementClient achievementClient;
  private final BugReportClient bugReportClient;

  public VPinManiaClient(String host, String token) {
    restClient = RestClient.createInstance(host, token);

    this.userClient = new UserClient(this);
    this.cabinetClient = new CabinetClient(this);
    this.contactClient = new ContactClient(this);
    this.accountClient = new AccountClient(this);
    this.highscoreClient = new HighscoreClient(this);
    this.vpsTableClient = new VPSTableClient(this);
    this.discordChallengeClient = new DiscordChallengeClient(this);
    this.achievementClient = new AchievementClient(this);
    this.bugReportClient = new BugReportClient(this);
  }

  public UserClient getUserClient() {
    return userClient;
  }

  public VPSTableClient getVpsTableClient() {
    return vpsTableClient;
  }

  public ContactClient getContactClient() {
    return contactClient;
  }

  public CabinetClient getCabinetClient() {
    return cabinetClient;
  }

  public AccountClient getAccountClient() {
    return accountClient;
  }

  public HighscoreClient getHighscoreClient() {
    return highscoreClient;
  }

  public AchievementClient getAchievementClient() {
    return achievementClient;
  }

  public BugReportClient getBugReportClient() {
    return bugReportClient;
  }

  public DiscordChallengeClient getDiscordChallengeClient() {
    return discordChallengeClient;
  }

  public RestClient getRestClient() {
    return restClient;
  }
}
