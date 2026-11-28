package de.mephisto.vpin.restclient.games.descriptors;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * The parts of a table that can be deleted, and the emulators they exist for. The table deletion dialog only offers
 * the options of the emulators of the selected tables, the server skips an option for a table of another emulator.
 * <p>
 * Only Visual Pinball and Future Pinball tables own their files. A MAME game file is its ROM zip. The tables of
 * Zen, Zaccaria, Pinball Arcade and "other" emulators live inside their game, only their frontend entry
 * (with its media) and their highscore history can be removed.
 */
public enum DeleteOption {
  // table files
  GAME_FILE(Support.TABLE_FILE_OWNER, Sharing.TABLE, DeleteDescriptor::isDeleteTable, DeleteDescriptor::setDeleteTable),
  DIRECTB2S(Support.B2S, Sharing.TABLE, DeleteDescriptor::isDeleteDirectB2s, DeleteDescriptor::setDeleteDirectB2s),
  POV(Support.VPX, Sharing.TABLE, DeleteDescriptor::isDeletePov, DeleteDescriptor::setDeletePov),
  INI(Support.VPX, Sharing.TABLE, DeleteDescriptor::isDeleteIni, DeleteDescriptor::setDeleteIni),
  RES(Support.VPX, Sharing.TABLE, DeleteDescriptor::isDeleteRes, DeleteDescriptor::setDeleteRes),
  VBS(Support.VPX, Sharing.TABLE, DeleteDescriptor::isDeleteVbs, DeleteDescriptor::setDeleteVbs),
  ROM(Support.VPX, Sharing.ROM_FOLDER, DeleteDescriptor::isDeleteRom, DeleteDescriptor::setDeleteRom),

  // media and extras
  PUP_PACK(Support.B2S, Sharing.ROM, DeleteDescriptor::isDeletePupPack, DeleteDescriptor::setDeletePupPack),
  DMD(Support.VPX, Sharing.ROM_FOLDER, DeleteDescriptor::isDeleteDMDs, DeleteDescriptor::setDeleteDMDs),
  ALT_SOUND(Support.VPX, Sharing.ROM_FOLDER, DeleteDescriptor::isDeleteAltSound, DeleteDescriptor::setDeleteAltSound),
  ALT_COLOR(Support.VPX, Sharing.ROM_FOLDER, DeleteDescriptor::isDeleteAltColor, DeleteDescriptor::setDeleteAltColor),
  MUSIC(Support.VPX, Sharing.ROM_FOLDER, DeleteDescriptor::isDeleteMusic, DeleteDescriptor::setDeleteMusic),

  // settings
  HIGHSCORES(Support.B2S, Sharing.ROM_FOLDER, DeleteDescriptor::isDeleteHighscores, DeleteDescriptor::setDeleteHighscores),
  PINVOL(Support.B2S, Sharing.TABLE, DeleteDescriptor::isDeletePinVol, DeleteDescriptor::setDeletePinVol),
  BAM_CFG(Support.FP, Sharing.TABLE, DeleteDescriptor::isDeleteBAMCfg, DeleteDescriptor::setDeleteBAMCfg),
  ALIAS(Support.VPX, Sharing.TABLE, DeleteDescriptor::isDeleteAlias, DeleteDescriptor::setDeleteAlias),
  MAME_CFG(Support.VPX, Sharing.ROM_FOLDER, DeleteDescriptor::isDeleteCfg, DeleteDescriptor::setDeleteCfg),
  DMD_DEVICE_INI(Support.VPX, Sharing.ROM, DeleteDescriptor::isDeleteDMDDeviceIni, DeleteDescriptor::setDeleteDMDDeviceIni),
  B2S_TABLE_SETTINGS(Support.B2S, Sharing.ROM, DeleteDescriptor::isDeleteB2STableSettings, DeleteDescriptor::setDeleteB2STableSettings),

  // frontend, every emulator
  FRONTEND(type -> true, Sharing.TABLE, DeleteDescriptor::isDeleteFromFrontend, DeleteDescriptor::setDeleteFromFrontend);

  private final Predicate<EmulatorType> supported;
  private final Sharing sharing;
  private final Predicate<DeleteDescriptor> getter;
  private final BiConsumer<DeleteDescriptor, Boolean> setter;

  DeleteOption(Predicate<EmulatorType> supported, Sharing sharing, Predicate<DeleteDescriptor> getter, BiConsumer<DeleteDescriptor, Boolean> setter) {
    this.supported = supported;
    this.sharing = sharing;
    this.getter = getter;
    this.setter = setter;
  }

  /**
   * @return true if tables of the given emulator type have this part. A table without emulator only has a frontend entry.
   */
  public boolean isSupported(@Nullable EmulatorType type) {
    if (type == null) {
      return this == FRONTEND;
    }
    return supported.test(type);
  }

  /**
   * @return how this part is shared with the other tables that use the same ROM
   */
  public Sharing getSharing() {
    return sharing;
  }

  public boolean isSelected(DeleteDescriptor descriptor) {
    return getter.test(descriptor);
  }

  public void setSelected(DeleteDescriptor descriptor, boolean selected) {
    setter.accept(descriptor, selected);
  }

  public enum Sharing {
    /** belongs to the table alone (named after the table file, or the frontend entry) */
    TABLE,
    /**
     * keyed by the ROM and stored in the shared VPinMAME / VPX folders, or with the per table file structure in the
     * table folder: shared with the tables of the same ROM (of the same folder)
     */
    ROM_FOLDER,
    /** keyed by the ROM in a shared place in both layouts (PUP pack, DMDDevice.ini, B2STableSettings.xml) */
    ROM
  }

  private static final class Support {
    static final Predicate<EmulatorType> VPX = EmulatorType::isVpxEmulator;
    static final Predicate<EmulatorType> FP = EmulatorType::isFpEmulator;
    /** the backglass server, PinVol and PUP packs are used by Visual Pinball and Future Pinball */
    static final Predicate<EmulatorType> B2S = type -> type.isVpxEmulator() || type.isFpEmulator();
    static final Predicate<EmulatorType> TABLE_FILE_OWNER = type -> type.isVpxEmulator() || type.isFpEmulator() || type.isMameEmulator();
  }
}
