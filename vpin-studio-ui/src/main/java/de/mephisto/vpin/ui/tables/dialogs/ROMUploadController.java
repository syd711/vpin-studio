package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import org.jetbrains.annotations.Nullable;

public class ROMUploadController extends BaseUploadController {

  public ROMUploadController() {
    super(AssetType.ROM, true, true, "zip");
  }

  @Override
  protected UploadProgressModel createUploadModel() {
    return new RomUploadProgressModel(Messages.get("dialog.upload_rom"), getSelections(), getSelectedEmulatorId(), getSelectedGameId());
  }

  @Override
  protected void onUploadDone(ProgressResultModel result) {
    // also after errors, some of the selected ROMs may have been installed
    EventManager.getInstance().notifyTablesChanged();
    super.onUploadDone(result);
  }

  @Override
  public void setSelectedEmulator(@Nullable GameEmulatorRepresentation emulator) {
    super.setSelectedEmulator(emulator);

    if(emulator != null && emulator.isMameEmulator()) {
      descriptionLabel.setText(Messages.get("tables.rom_upload.the_select_game_for_this_rom_will_be"));
    }
  }
}
