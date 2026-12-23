package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.tags.TagField;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.Pane;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.Collections;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableDataTabCommentsController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private TextArea textArea;

  @FXML
  private Label useTodoLabel;

  @FXML
  private Label useErrorLabel;

  @FXML
  private Label useOutdatedLabel;

  @FXML
  private Pane tags;

  private GameRepresentation game;
  private TagField tagField;
  private TableDataController tableDataController;

  public boolean save(TableDetails tableDetails) {
    game.setComment(textArea.getText());
    tableDetails.setTags(TaggingUtil.join(tagField.getTags()));
    try {
      client.getGameService().saveGame(game);
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to save notes: " + e.getMessage(), e);
      Platform.runLater(() -> {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_notes", e.getMessage()));
      });
      return false;
    }
  }

  @FXML
  private void onDelete() {
    this.textArea.clear();
  }

  @FXML
  private void onReload() {
    if (tableDataController != null) {
      tableDataController.reloadGame();
    }
  }

  private void appendTextAndFocus(String text) {
    this.textArea.insertText(this.textArea.getCaretPosition(), text);
    this.textArea.requestFocus();
  }

  public List<String> getTags() {
    return tagField.getTags();
  }

  public void setTags(List<String> tags) {
    tagField.setTags(tags);
  }

  public void setGame(GameRepresentation game) {
    this.game = game;
    if (StringUtils.isNotEmpty(game.getComment())) {
      this.textArea.setText(game.getComment());
    }
    else {
      this.textArea.clear();
    }

    this.tagField.setTags(game.getTags());
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    useTodoLabel.setOnMouseClicked(mouseEvent -> appendTextAndFocus("//TODO "));
    useErrorLabel.setOnMouseClicked(mouseEvent -> appendTextAndFocus("//ERROR "));
    useOutdatedLabel.setOnMouseClicked(mouseEvent -> appendTextAndFocus("//OUTDATED "));

    tagField = new TagField(Collections.emptyList());
    tags.getChildren().add(tagField);

    JFXFuture.supplyAsync(() -> {
      return client.getTaggingService().getTags();
    }).thenAcceptLater((initialTags) -> {
      tagField.setSuggestions(initialTags);
    });
  }

  public void initBindings(TableDataController tableDataController) {
    this.tableDataController = tableDataController;
    this.textArea.textProperty().addListener((obs, oldValue, newValue) -> {
      tableDataController.setDialogDirty(true);
    });
  }

}
