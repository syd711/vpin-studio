package de.mephisto.vpin.ui.components.emulators;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;

public class EmulatorSaveProgressModel extends ProgressModel<GameEmulatorRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(EmulatorSaveProgressModel.class);

  private final List<GameEmulatorRepresentation> emulators;
  private final EmulatorsController emulatorsController;
  private final Iterator<GameEmulatorRepresentation> iterator;

  /** the games folder was changed: offer the import of the tables found in the new folder */
  private final boolean gamesFolderChanged;
  private GameEmulatorRepresentation saved;

  public EmulatorSaveProgressModel(GameEmulatorRepresentation emulator, EmulatorsController emulatorsController, boolean gamesFolderChanged) {
    super(Messages.get("dialog.saving", emulator.getName()));
    this.emulators = Arrays.asList(emulator);
    this.emulatorsController = emulatorsController;
    this.gamesFolderChanged = gamesFolderChanged;
    this.iterator = emulators.iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public GameEmulatorRepresentation getNext() {
    return iterator.next();
  }

  @Override
  public boolean isIndeterminate() {
    return this.emulators.size() == 1;
  }

  @Override
  public String nextToString(GameEmulatorRepresentation c) {
    return Messages.get("dialog.saving_emulator_and_validating");
  }

  @Override
  public int getMax() {
    return emulators.size();
  }

  @Override
  public void finalizeModel(ProgressResultModel progressResultModel) {
    super.finalizeModel(progressResultModel);
    Platform.runLater(() -> {
      if (saved != null) {
        emulatorsController.reloadAfterChange(saved);
      }
      else {
        emulatorsController.onReload();
      }
      if (gamesFolderChanged && saved != null) {
        emulatorsController.openTableImportIfTablesFound(saved);
      }
    });
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, GameEmulatorRepresentation next) {
    try {
      saved = client.getEmulatorService().saveGameEmulator(next);
      client.getGameService().clearCache(next.getId());
    } catch (Exception e) {
      LOG.error("Failed to save emulator: " + e.getMessage(), e);
    }
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }
}
