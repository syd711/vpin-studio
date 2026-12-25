package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.util.UploadProgressModel;

public class AltColorUploadController extends BaseUploadController {

  private GameRepresentation game;

  public AltColorUploadController() {
    super(AssetType.ALT_COLOR, false, false, "zip", "pac", "rar", "vni", "pal", "cRZ", "cROMc");
  }

  public void setGame(GameRepresentation game) {
    this.game = game;
  }

  @Override
  protected GameRepresentation getPluginGame() {
    return game;
  }

  @Override
  protected UploadProgressModel createUploadModel() {
    return new AltColorUploadProgressModel(this.game.getId(), Messages.get("dialog.upload_altcolor"), getSelection(), "altcolor");
  }

}
