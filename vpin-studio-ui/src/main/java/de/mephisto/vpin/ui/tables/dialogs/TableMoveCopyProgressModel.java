package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.SubfolderNaming;
import de.mephisto.vpin.restclient.games.descriptors.TableUpdateResult;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableMoveCopyProgressModel extends ProgressModel<GameRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final List<GameRepresentation> games;
  private final Iterator<GameRepresentation> gameIterator;
  private final GameEmulatorRepresentation targetEmulator;
  private final boolean move;
  private final boolean createSubfolder;
  private final SubfolderNaming subfolderNaming;
  private final boolean skipVPinMAMEFiles;
  private final boolean exportMedias;
  private final boolean copyCoinDoorSettings;
  private final List<String> enablePlugins;
  /**
   * The tables whose existing folder at the target may be overwritten, as confirmed by the user.
   */
  private final Set<Integer> overwriteGameIds;
  /**
   * The tables that already have a copy at the target, only their changed files are copied.
   */
  private final Set<Integer> updateGameIds;
  private final boolean extendSqlPlaylists;
  private final List<String> updatedFiles = new ArrayList<>();
  private final List<String> keptFiles = new ArrayList<>();

  public TableMoveCopyProgressModel(List<GameRepresentation> games, GameEmulatorRepresentation targetEmulator, boolean move, boolean createSubfolder, SubfolderNaming subfolderNaming,
                                    boolean skipVPinMAMEFiles, boolean exportMedias, boolean copyCoinDoorSettings, List<String> enablePlugins,
                                    Set<Integer> overwriteGameIds, Set<Integer> updateGameIds, boolean extendSqlPlaylists) {
    super(move ? Messages.get("dialog.moving_table") : Messages.get("dialog.copying_table_title"));
    this.games = games;
    this.gameIterator = games.iterator();
    this.targetEmulator = targetEmulator;
    this.move = move;
    this.createSubfolder = createSubfolder;
    this.subfolderNaming = subfolderNaming;
    this.skipVPinMAMEFiles = skipVPinMAMEFiles;
    this.exportMedias = exportMedias;
    this.copyCoinDoorSettings = copyCoinDoorSettings;
    this.enablePlugins = enablePlugins;
    this.overwriteGameIds = overwriteGameIds;
    this.updateGameIds = updateGameIds;
    this.extendSqlPlaylists = extendSqlPlaylists;
  }

  /**
   * @return the files copied to existing copies of the tables
   */
  public List<String> getUpdatedFiles() {
    return updatedFiles;
  }

  /**
   * @return the files of existing copies that are newer than the original
   */
  public List<String> getKeptFiles() {
    return keptFiles;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public boolean isIndeterminate() {
    return games.size() == 1;
  }

  @Override
  public int getMax() {
    return games.size();
  }

  @Override
  public boolean hasNext() {
    return gameIterator.hasNext();
  }

  @Override
  public GameRepresentation getNext() {
    return gameIterator.next();
  }

  @Override
  public String nextToString(GameRepresentation game) {
    return move ? Messages.get("dialog.moving_to", game.getGameDisplayName(), targetEmulator.getName())
        : Messages.get("dialog.copying_to", game.getGameDisplayName(), targetEmulator.getName());
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, GameRepresentation game) {
    try {
      MoveCopyDescriptor descriptor = new MoveCopyDescriptor();
      descriptor.setGameId(game.getId());
      descriptor.setTargetEmulatorId(targetEmulator.getId());
      descriptor.setMove(move);
      descriptor.setCreateSubfolder(createSubfolder);
      descriptor.setSubfolderNaming(subfolderNaming);
      descriptor.setSkipVPinMAMEFiles(skipVPinMAMEFiles);
      descriptor.setExportMediasFolder(exportMedias);
      descriptor.setCopyCoinDoorSettings(copyCoinDoorSettings);
      descriptor.setEnablePlugins(enablePlugins);
      descriptor.setOverwriteExistingFolder(overwriteGameIds.contains(game.getId()));
      descriptor.setExtendSqlPlaylists(extendSqlPlaylists);
      if (updateGameIds.contains(game.getId())) {
        TableUpdateResult result = client.getGameService().updateCopy(descriptor);
        updatedFiles.addAll(result.getUpdatedFiles());
        keptFiles.addAll(result.getKeptFiles());
      }
      else {
        client.getGameService().moveOrCopyGame(descriptor);
      }
      progressResultModel.addProcessed(game.getId());
    }
    catch (Exception e) {
      progressResultModel.addError();
      LOG.error("Failed to {} table \"{}\": {}", move ? "move" : "copy", game.getGameDisplayName(), e.getMessage(), e);
      Platform.runLater(() -> {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get(move ? "msg.failed_to_move_table" : "msg.failed_to_copy_table", game.getGameDisplayName(), e.getMessage()));
      });
    }
  }
}
