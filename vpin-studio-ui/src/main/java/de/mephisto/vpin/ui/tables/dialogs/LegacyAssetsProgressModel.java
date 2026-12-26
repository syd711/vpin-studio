package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.LegacyAsset;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.Iterator;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Copies the selected files of the VPX 10.8 installation to the VPX 10.9 table, one asset per step. A failed asset does
 * not stop the other ones, the results are the error messages.
 */
public class LegacyAssetsProgressModel extends ProgressModel<LegacyAsset> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final GameRepresentation game;
  private final List<LegacyAsset> assets;
  private final Iterator<LegacyAsset> iterator;

  public LegacyAssetsProgressModel(GameRepresentation game, List<LegacyAsset> assets) {
    super(Messages.get("dialog.legacy_assets"));
    this.game = game;
    this.assets = assets;
    this.iterator = assets.iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public boolean isIndeterminate() {
    return assets.size() == 1;
  }

  @Override
  public int getMax() {
    return assets.size();
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  @Override
  public LegacyAsset getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(LegacyAsset asset) {
    return Messages.get("tables.legacy_assets.copying", LegacyAssetsController.getName(asset));
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, LegacyAsset asset) {
    try {
      client.getGameService().copyLegacyAsset(game.getId(), asset.getId());
      progressResultModel.addProcessed();
    }
    catch (Exception e) {
      LOG.error("Failed to copy {} from \"{}\": {}", asset.getId(), asset.getSource(), e.getMessage(), e);
      progressResultModel.addError();
      progressResultModel.getResults().add(LegacyAssetsController.getName(asset) + ": " + e.getMessage());
    }
  }
}
