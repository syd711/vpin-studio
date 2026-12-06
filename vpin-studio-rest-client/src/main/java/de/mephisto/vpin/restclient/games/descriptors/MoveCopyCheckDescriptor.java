package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

/**
 * The tables to check before they are moved or copied to the given VPX emulator, see {@link MoveCopyCheck}.
 */
public class MoveCopyCheckDescriptor {
  private List<Integer> gameIds = new ArrayList<>();
  private int targetEmulatorId;

  public List<Integer> getGameIds() {
    return gameIds;
  }

  public void setGameIds(List<Integer> gameIds) {
    this.gameIds = gameIds;
  }

  public int getTargetEmulatorId() {
    return targetEmulatorId;
  }

  public void setTargetEmulatorId(int targetEmulatorId) {
    this.targetEmulatorId = targetEmulatorId;
  }
}
