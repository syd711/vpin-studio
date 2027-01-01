package de.mephisto.vpin.restclient.vpmu;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A ROM set VPMU creates from the software of the machine.
 *
 * @param name           the ROM name, e.g. "gbust_117h"
 * @param system         the hardware or the manufacturer, e.g. "Stern SPIKE 1"
 * @param playedByVpmu   false for the sets PinMAME plays, true if the VPMU plugin of VPX is needed
 * @param keys           the number of keys the user has to know, 0 if the software is not encrypted
 * @param downloadNeeded VPMU downloads third-party parts the game needs, e.g. Python
 * @param gameFolder     the update only has the changed files, a zip file with the game folder of the machine is needed too
 * @param files          the names or suffixes of the files to select, e.g. "dune.fun", empty if they are not known
 * @param downloadSize   the size of the third-party parts in MB, 0 if it is not known
 * @param playsFrom      the set whose file this one is played from, VPMU does not create an own file. Null for all others
 */
public record VpmuRomSet(@NonNull String name, @NonNull String system, @NonNull String title, boolean playedByVpmu, int keys,
                         boolean downloadNeeded, boolean gameFolder, @NonNull List<String> files, int downloadSize,
                         @Nullable String playsFrom) {

  /** not named like a getter, it is no part of the JSON */
  public boolean needsKey() {
    return keys > 0;
  }

  /**
   * @return the name of the ROM file without suffix
   */
  @NonNull
  public String romFileName() {
    return playsFrom != null ? playsFrom : name;
  }
}
