package de.mephisto.vpin.restclient.vpmu;

import org.jspecify.annotations.NonNull;

/**
 * A ROM set VPMU creates from the software of the machine.
 *
 * @param name          the ROM name, e.g. "gbust_117h"
 * @param system        the hardware or the manufacturer, e.g. "Stern SPIKE 1"
 * @param playedByVpmu  false for the sets PinMAME plays, true if the VPMU plugin of VPX is needed
 * @param keyNeeded     the software is encrypted, the user has to know the key
 * @param downloadNeeded VPMU downloads third-party parts the game needs, e.g. Python
 */
public record VpmuRomSet(@NonNull String name, @NonNull String system, @NonNull String title, boolean playedByVpmu, boolean keyNeeded,
                         boolean downloadNeeded) {
}
