package de.mephisto.vpin.restclient.games.descriptors;

import java.util.ArrayList;
import java.util.List;

/**
 * What the table deletion dialog offers for a selection of tables, as judged by the server from the real location
 * of the files that are keyed by the ROM (ROM, NVRAM, cfg, ALTSound, ALT color, DMD, music, PUP pack).
 * <p>
 * Such a file next to the table (per table layout of VPX 10.8.1 / 10.9) belongs to the tables of that folder only.
 * A file in a shared folder of the installation (VPinMAME, PUPVideos, …) may also be used by tables the Studio does
 * not know about, e.g. through an alias, so "Select all" leaves it out.
 */
public class DeleteCheck {
  /**
   * The options that are locked, because another table that is not deleted uses the same file.
   */
  private List<DeleteOption> lockedOptions = new ArrayList<>();

  /**
   * The options with a file in a shared folder of the installation for at least one of the selected tables.
   */
  private List<DeleteOption> sharedFolderOptions = new ArrayList<>();

  /**
   * True if another table that is not deleted uses the ROM of one of the selected tables.
   */
  private boolean romShared;

  public List<DeleteOption> getLockedOptions() {
    return lockedOptions;
  }

  public void setLockedOptions(List<DeleteOption> lockedOptions) {
    this.lockedOptions = lockedOptions;
  }

  public List<DeleteOption> getSharedFolderOptions() {
    return sharedFolderOptions;
  }

  public void setSharedFolderOptions(List<DeleteOption> sharedFolderOptions) {
    this.sharedFolderOptions = sharedFolderOptions;
  }

  public boolean isRomShared() {
    return romShared;
  }

  public void setRomShared(boolean romShared) {
    this.romShared = romShared;
  }
}
