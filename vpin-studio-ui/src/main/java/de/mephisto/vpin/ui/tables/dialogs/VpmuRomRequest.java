package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.vpmu.VpmuRomOptions;
import org.jspecify.annotations.NonNull;

import java.util.List;

/**
 * The input of the ROM dialog, only kept in memory until the job is finished.
 *
 * @param paths  the selected files, on this computer if they have been uploaded
 * @param keys   the values of the two key fields
 * @param upload true if the files have been uploaded
 */
public record VpmuRomRequest(@NonNull GameRepresentation game, @NonNull VpmuRomOptions options, @NonNull List<String> paths,
                             @NonNull List<String> keys, boolean upload) {

  /** without the keys, they must not be logged */
  @Override
  public String toString() {
    return "VPMU request for \"" + game.getGameDisplayName() + "\"";
  }
}
