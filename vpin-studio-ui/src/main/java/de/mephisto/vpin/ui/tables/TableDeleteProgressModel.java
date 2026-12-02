package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static de.mephisto.vpin.ui.Studio.client;

public class TableDeleteProgressModel extends ProgressModel<GameRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(TableDeleteProgressModel.class);
  private final TableOverviewController tableOverviewController;
  private final List<GameRepresentation> games;
  private final DeleteDescriptor descriptor;
  private final List<String> failed = new ArrayList<>();

  private final Iterator<GameRepresentation> gameIterator;

  public TableDeleteProgressModel(TableOverviewController tableOverviewController, DeleteDescriptor descriptor, List<GameRepresentation> games) {
    super(Messages.get("dialog.table_deletion"));
    this.tableOverviewController = tableOverviewController;
    this.games = games;
    this.descriptor = descriptor;
    this.gameIterator = games.iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return games.size();
  }

  @Override
  public boolean hasNext() {
    return this.gameIterator.hasNext();
  }

  @Override
  public GameRepresentation getNext() {
    return gameIterator.next();
  }

  @Override
  public boolean isIndeterminate() {
    return this.games.size() == 1;
  }

  @Override
  public String nextToString(GameRepresentation game) {
    return Messages.get("dialog.deleting_table_status") + ": " + game.getGameDisplayName();
  }

  @Override
  public void finalizeModel(ProgressResultModel progressResultModel) {
    super.finalizeModel(progressResultModel);
    //TODO mpf, better client cache handling
    client.getPinVolService().clearCache();
    tableOverviewController.doReload(false);

    if (!failed.isEmpty()) {
      Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("tables.table_delete.failed_title"),
          Messages.get("tables.table_delete.failed_text", String.join(", ", failed))));
    }
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, GameRepresentation game) {
    try {
      //one table per request for the progress, the selection tells the server which tables are deleted together
      descriptor.setGameIds(List.of(game.getId()));
      if (!client.getGameService().deleteGame(descriptor, game)) {
        failed.add(game.getGameDisplayName());
        progressResultModel.addError();
      }
      else {
        progressResultModel.addProcessed();
      }
    }
    catch (Exception e) {
      LOG.error("Error during table deletion: " + e.getMessage(), e);
      failed.add(game.getGameDisplayName());
      progressResultModel.addError();
    }
  }
}
