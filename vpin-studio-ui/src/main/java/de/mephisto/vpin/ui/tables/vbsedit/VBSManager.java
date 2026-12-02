package de.mephisto.vpin.ui.tables.vbsedit;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FileMonitoringService;
import de.mephisto.vpin.ui.util.WindowsFileAssociations;
import de.mephisto.vpin.restclient.util.OSUtil;
import javafx.application.Platform;
import javafx.scene.Cursor;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Editing of table scripts: the embedded editor or the external editor of the OS (synced by the
 * {@link FileMonitoringService}).
 */
public class VBSManager {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final VBSManager instance = new VBSManager();

  private VBSManager() {
  }

  public static VBSManager getInstance() {
    return instance;
  }


  public void edit(Optional<GameRepresentation> game) {
    edit(game, false);
  }

  public void edit(Optional<GameRepresentation> game, boolean embeddedEditor) {
    if (game.isEmpty()) {
      return;
    }
    GameRepresentation g = game.get();
    TextEditorFile textEditorFile = new TextEditorFile(TextEditorFileTypes.VBScript);
    textEditorFile.setFileId(String.valueOf(g.getId()));

    if (!embeddedEditor && OSUtil.isWindows() && !WindowsFileAssociations.isOpenedByProgram("vbs")) {
      // opening a .vbs would run it (default WScript association) or ask for a program: use the Studio editor
      LOG.info("No editor is associated with .vbs files, opening the script of \"{}\" in the Studio editor", g.getGameDisplayName());
      embeddedEditor = true;
    }

    if (embeddedEditor) {
      // the editor extracts the script in the background
      boolean saved = Dialogs.openTextEditor(textEditorFile, g.getGameFileName());
      if (saved) {
        EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
      }
      return;
    }

    // the extraction runs vpxtool on a possibly large table, keep the UI responsive
    Studio.stage.getScene().setCursor(Cursor.WAIT);
    CompletableFuture.supplyAsync(() -> {
      try {
        return client.getTextEditorService().getText(textEditorFile);
      }
      catch (Exception e) {
        throw new IllegalStateException(e.getMessage(), e);
      }
    }).whenComplete((value, ex) -> Platform.runLater(() -> {
      Studio.stage.getScene().setCursor(Cursor.DEFAULT);
      try {
        if (ex != null) {
          throw ex.getCause() != null ? ex.getCause() : ex;
        }
        String name = StringUtils.defaultIfEmpty(g.getGameName(), g.getGameFileName());
        if (FileMonitoringService.getInstance().openExternal(value, g.getId(), name + ".vbs") == null) {
          LOG.info("No external editor could be started, opening the script of \"{}\" in the Studio editor", g.getGameDisplayName());
          if (Dialogs.openTextEditor(textEditorFile, g.getGameFileName())) {
            EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
          }
        }
      }
      catch (Throwable e) {
        LOG.error("Failed to open table script: {}", e.getMessage(), e);
        String msg = e.getMessage();
        if (msg != null) {
          msg = msg.replaceAll("\\\\n", "\n");
        }
        WidgetFactory.showOutputDialog(Studio.stage, Messages.get("common.error"), Messages.get("dialog.the_extraction_of_the_vbs_file_failed"),
            Messages.get("dialog.please_report_this_issue_to_https_github"), msg);
      }
    }));
  }
}
