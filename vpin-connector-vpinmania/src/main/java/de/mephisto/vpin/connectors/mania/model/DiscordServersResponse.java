package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

public class DiscordServersResponse {
  private List<DiscordServer> servers = new ArrayList<>();

  public List<DiscordServer> getServers() {
    return servers;
  }

  public void setServers(List<DiscordServer> servers) {
    this.servers = servers;
  }
}
