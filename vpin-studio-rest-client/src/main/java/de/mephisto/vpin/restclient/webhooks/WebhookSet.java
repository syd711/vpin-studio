package de.mephisto.vpin.restclient.webhooks;

import java.util.Objects;

public class WebhookSet {
  private String uuid;
  private String name;
  private boolean enabled = true;
  private Webhook scores = new Webhook();
  private Webhook games = new Webhook();
  private Webhook players = new Webhook();
  private Webhook pause = new Webhook();
  private Webhook unpause = new Webhook();
  private Webhook launch = new Webhook();
  private Webhook exit = new Webhook();

  public String getUuid() {
    return uuid;
  }

  public void setUuid(String uuid) {
    this.uuid = uuid;
  }

  public Webhook getPause() {
    return pause;
  }

  public void setPause(Webhook pause) {
    this.pause = pause;
  }

  public Webhook getUnpause() {
    return unpause;
  }

  public void setUnpause(Webhook unpause) {
    this.unpause = unpause;
  }

  public Webhook getLaunch() {
    return launch;
  }

  public void setLaunch(Webhook launch) {
    this.launch = launch;
  }

  public Webhook getExit() {
    return exit;
  }

  public void setExit(Webhook exit) {
    this.exit = exit;
  }

  public Webhook getScores() {
    return scores;
  }

  public void setScores(Webhook scores) {
    this.scores = scores;
  }

  public Webhook getGames() {
    return games;
  }

  public void setGames(Webhook games) {
    this.games = games;
  }

  public Webhook getPlayers() {
    return players;
  }

  public void setPlayers(Webhook players) {
    this.players = players;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  /**
   * A deep copy, used by editors so that a cancelled edit does not change the original.
   */
  public WebhookSet copy() {
    WebhookSet copy = new WebhookSet();
    copy.setUuid(uuid);
    copy.setName(name);
    copy.setEnabled(enabled);
    copy.setScores(scores.copy());
    copy.setGames(games.copy());
    copy.setPlayers(players.copy());
    copy.setPause(pause.copy());
    copy.setUnpause(unpause.copy());
    copy.setLaunch(launch.copy());
    copy.setExit(exit.copy());
    return copy;
  }

  /**
   * The webhook of the given type.
   */
  public Webhook getWebhook(WebhookType type) {
    return switch (type) {
      case game -> games;
      case score -> scores;
      case player -> players;
      case pause -> pause;
      case unpause -> unpause;
      case launch -> launch;
      case exit -> exit;
    };
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) return false;
    WebhookSet that = (WebhookSet) o;
    return Objects.equals(uuid, that.uuid);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(uuid);
  }

  @Override
  public String toString() {
    return getName();
  }
}
