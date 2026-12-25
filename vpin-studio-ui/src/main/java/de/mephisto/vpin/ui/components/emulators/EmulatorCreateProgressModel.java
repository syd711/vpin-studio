package de.mephisto.vpin.ui.components.emulators;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;

public class EmulatorCreateProgressModel extends ProgressModel<GameEmulatorRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(EmulatorCreateProgressModel.class);

  private final List<GameEmulatorRepresentation> emulators;
  private final EmulatorsController emulatorsController;
  private final Iterator<GameEmulatorRepresentation> iterator;

  /** the created emulator as returned by the server, with its id */
  private GameEmulatorRepresentation saved;
  private String error;

  public EmulatorCreateProgressModel(GameEmulatorRepresentation emulator, EmulatorsController emulatorsController) {
    super(Messages.get("dialog.creating_quoted", emulator.getName()));
    this.emulators = List.of(emulator);
    this.emulatorsController = emulatorsController;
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
    if (c.getType().isPupGameImportSupported()) {
      return Messages.get("dialog.importing_emulator_games");
    }
    return "";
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
        emulatorsController.reloadAfterCreation(saved);
      }
      else {
        emulatorsController.onReload();
        emulatorsController.select(emulators.getFirst());
      }
      if (error != null) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.emulator_creation_failed"), error);
      }
      if (saved != null) {
        emulatorsController.openTableImportIfTablesFound(saved);
      }
    });
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, GameEmulatorRepresentation next) {
    try {
      saved = client.getEmulatorService().saveGameEmulator(next);
      client.getGameService().clearCache(saved != null ? saved.getId() : next.getId());
    }
    catch (Exception e) {
      LOG.error("Failed to create emulator: " + e.getMessage(), e);
      error = e.getMessage();
    }
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }
}
