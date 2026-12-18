package de.mephisto.vpin.connectors.mania.model;

/**
 * The settings of a user, changed on the VPin Mania website.
 */
public class UserSettings {
  private boolean allowInviteEmails = true;
  private boolean participateInDiscordChallenges = true;

  public boolean isAllowInviteEmails() {
    return allowInviteEmails;
  }

  public void setAllowInviteEmails(boolean allowInviteEmails) {
    this.allowInviteEmails = allowInviteEmails;
  }

  /**
   * False if the user disabled the participation in all Discord challenges, scores are not counted for any challenge then.
   */
  public boolean isParticipateInDiscordChallenges() {
    return participateInDiscordChallenges;
  }

  public void setParticipateInDiscordChallenges(boolean participateInDiscordChallenges) {
    this.participateInDiscordChallenges = participateInDiscordChallenges;
  }
}
