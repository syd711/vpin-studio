package de.mephisto.vpin.ui;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.fx.DialogHeaderController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.textedit.TextEditorConflictException;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.util.RichText;
import de.mephisto.vpin.ui.util.Syntax;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.undo.UndoManager;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Collection;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The embedded text editor: loads and saves a {@link TextEditorFile} through the server in the background, tracks
 * unsaved changes and offers search / replace and go to line.
 */
public class TextEditorController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(TextEditorController.class);

  @FXML
  private ToolBar toolbar;

  @FXML
  private StackPane centerPane;

  @FXML
  private HBox loadingBox;

  @FXML
  private TextField searchField;

  @FXML
  private ToggleButton matchCaseBtn;

  @FXML
  private Button findPrevBtn;

  @FXML
  private Button findNextBtn;

  @FXML
  private Label matchesLabel;

  @FXML
  private Separator replaceSeparator;

  @FXML
  private TextField replaceField;

  @FXML
  private Button replaceBtn;

  @FXML
  private Button replaceAllBtn;

  @FXML
  private Label pathLabel;

  @FXML
  private Label modifiedLabel;

  @FXML
  private Label readOnlyLabel;

  @FXML
  private Label positionLabel;

  @FXML
  private Separator encodingSeparator;

  @FXML
  private Label encodingLabel;

  @FXML
  private Separator lineSeparatorSeparator;

  @FXML
  private Label lineSeparatorLabel;

  @FXML
  private Label infoLabel;

  @FXML
  private Button saveBtn;

  @FXML
  private Button saveAndCloseBtn;

  @FXML
  private Button closeBtn;

  private Stage stage;
  private RichText richText;
  private TextEditorFile file;
  private boolean readOnly;

  private final BooleanProperty loading = new SimpleBooleanProperty(true);
  private final BooleanProperty saving = new SimpleBooleanProperty(false);
  private final BooleanProperty dirty = new SimpleBooleanProperty(false);

  /**
   * true after the file has been saved successfully at least once
   */
  private boolean saved = false;

  //------------------------------------------------------- loading

  public void load(Stage stage, TextEditorFile file) {
    this.stage = stage;
    this.file = file;
    this.readOnly = file.isReadOnly() || file.getFile() == null;

    richText = new RichText(Syntax.forFile(file));
    CodeArea codeArea = richText.getCodeArea();
    codeArea.setEditable(false);
    richText.setOnFind(this::focusSearch);
    richText.setOnGoToLine(this::onGoToLine);
    VirtualizedScrollPane<CodeArea> scrollPane = new VirtualizedScrollPane<>(codeArea);
    scrollPane.setVisible(false);
    centerPane.getChildren().addFirst(scrollPane);

    setVisible(!readOnly, saveBtn, saveAndCloseBtn, replaceSeparator, replaceField, replaceBtn, replaceAllBtn);
    setVisible(readOnly, readOnlyLabel);
    closeBtn.setDefaultButton(readOnly);
    saveAndCloseBtn.setDefaultButton(!readOnly);

    codeArea.caretPositionProperty().addListener((obs, o, n) -> updatePosition());
    codeArea.getUndoManager().atMarkedPositionProperty().addListener((obs, o, atMarked) -> dirty.set(!readOnly && !atMarked));
    codeArea.textProperty().addListener((obs, o, n) -> updateMatchCount());

    installKeyHandling();
    installCloseHandling();
    bindHeaderDirtyFlag();

    if (readOnly) {
      String text = StringUtils.defaultString(file.getContent());
      showText(text, null);
      return;
    }

    CompletableFuture.supplyAsync(() -> {
      try {
        TextEditorFile loaded = client.getTextEditorService().getText(file);
        String text = StringUtils.defaultString(loaded.getContent());
        return new Loaded(loaded, text, richText.getSyntax().computeHighlighting(text));
      }
      catch (Exception e) {
        throw new CompletionException(e);
      }
    }).whenComplete((result, ex) -> Platform.runLater(() -> {
      if (ex != null) {
        Throwable cause = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
        LOG.error("Failed to load {}: {}", file.getPath(), cause.getMessage(), cause);
        WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_file", cause.getMessage()));
        richText.dispose();
        stage.close();
        return;
      }
      this.file = result.file();
      showText(result.text(), result.spans());
    }));
  }

  private record Loaded(TextEditorFile file, String text, StyleSpans<Collection<String>> spans) {
  }

  private void showText(String text, @Nullable StyleSpans<Collection<String>> spans) {
    CodeArea codeArea = richText.getCodeArea();
    richText.setText(text, spans);
    codeArea.setEditable(!readOnly);
    loading.set(false);
    loadingBox.setVisible(false);
    centerPane.getChildren().getFirst().setVisible(true);
    updateFileInfo();
    updatePosition();
    Platform.runLater(codeArea::requestFocus);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    BooleanBinding busy = loading.or(saving);
    saveBtn.disableProperty().bind(busy);
    saveAndCloseBtn.disableProperty().bind(busy);
    closeBtn.disableProperty().bind(saving);
    toolbar.disableProperty().bind(loading);
    modifiedLabel.visibleProperty().bind(dirty);
    modifiedLabel.managedProperty().bind(dirty);
    replaceBtn.disableProperty().bind(Bindings.isEmpty(searchField.textProperty()));
    replaceAllBtn.disableProperty().bind(Bindings.isEmpty(searchField.textProperty()));
    findNextBtn.disableProperty().bind(Bindings.isEmpty(searchField.textProperty()));
    findPrevBtn.disableProperty().bind(Bindings.isEmpty(searchField.textProperty()));

    searchField.textProperty().addListener((obs, o, n) -> {
      if (richText != null && !StringUtils.isEmpty(n)) {
        // search as you type, starting at the current match
        find(true, true);
      }
      else {
        updateMatchCount();
      }
    });
  }

  private static void setVisible(boolean visible, Node... nodes) {
    for (Node node : nodes) {
      node.setVisible(visible);
      node.setManaged(visible);
    }
  }

  private void updateFileInfo() {
    pathLabel.setText(StringUtils.defaultIfEmpty(file.getPath(), "-"));
    pathLabel.setTooltip(file.getPath() != null ? new Tooltip(file.getPath()) : null);

    boolean hasEncoding = file.getCharset() != null;
    encodingLabel.setText(StringUtils.defaultString(file.getCharset()));
    setVisible(hasEncoding, encodingLabel, encodingSeparator);

    boolean hasLineSeparator = file.getLineSeparator() != null;
    lineSeparatorLabel.setText("\r\n".equals(file.getLineSeparator()) ? "CRLF" : "LF");
    setVisible(hasLineSeparator, lineSeparatorLabel, lineSeparatorSeparator);

    if (file.getLastModified() != null) {
      infoLabel.setText(Messages.get("text_editor.file_info",
          DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(file.getLastModified()),
          FileUtils.readableFileSize(file.getSize())));
    }
    else {
      infoLabel.setText("");
    }
  }

  private void updatePosition() {
    CodeArea codeArea = richText.getCodeArea();
    positionLabel.setText(Messages.get("text_editor.position", codeArea.getCurrentParagraph() + 1, codeArea.getCaretColumn() + 1));
  }

  /**
   * The dialog header shows "(*)" and asks before closing while there are unsaved changes.
   */
  private void bindHeaderDirtyFlag() {
    Node header = stage.getScene().getRoot().lookup("#header");
    if (header != null && header.getUserData() instanceof DialogHeaderController headerController) {
      headerController.dirtyProperty().bind(dirty);
    }
  }

  //------------------------------------------------------- keys and closing

  private void installKeyHandling() {
    stage.getScene().addEventFilter(KeyEvent.KEY_PRESSED, e -> {
      Node focus = stage.getScene().getFocusOwner();
      if (e.isShortcutDown() && !e.isAltDown()) {
        switch (e.getCode()) {
          case S -> {
            e.consume();
            if (!readOnly) {
              save(false, false);
            }
          }
          case F -> {
            e.consume();
            focusSearch();
          }
          case H -> {
            e.consume();
            if (!readOnly) {
              focusSearch();
              replaceField.requestFocus();
              replaceField.selectAll();
            }
          }
          case G -> {
            e.consume();
            onGoToLine();
          }
          default -> {
          }
        }
      }
      else if (e.getCode() == KeyCode.F3) {
        e.consume();
        find(!e.isShiftDown(), false);
      }
      else if (e.getCode() == KeyCode.ENTER && (focus == searchField || focus == replaceField)) {
        // handled here so that the default button (save and close) is not fired
        e.consume();
        if (focus == searchField) {
          find(!e.isShiftDown(), false);
        }
        else {
          onReplace();
        }
      }
      else if (e.getCode() == KeyCode.ESCAPE) {
        // replaces the default handling of the dialog which closes without asking
        e.consume();
        if (focus == searchField || focus == replaceField) {
          richText.getCodeArea().requestFocus();
        }
        else {
          requestClose();
        }
      }
    });
  }

  private void installCloseHandling() {
    stage.setOnCloseRequest(e -> {
      if (saving.get() || !confirmDiscard()) {
        e.consume();
      }
    });
    stage.setOnHidden(e -> richText.dispose());
  }

  private boolean confirmDiscard() {
    if (!dirty.get()) {
      return true;
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.you_have_unsaved_changes"), Messages.get("dialog.close_and_lose_changes"));
    return result.isPresent() && result.get().equals(ButtonType.OK);
  }

  private void requestClose() {
    if (saving.get()) {
      return;
    }
    if (confirmDiscard()) {
      close();
    }
  }

  private void close() {
    // the header flag is bound, the header must not ask a second time
    dirty.set(false);
    stage.close();
  }

  @FXML
  private void onCloseClick(ActionEvent e) {
    requestClose();
  }

  @Override
  public void onDialogCancel() {
    // called by the header close button after it has asked about unsaved changes
    dirty.set(false);
  }

  public boolean isSaved() {
    return saved;
  }

  //------------------------------------------------------- saving

  @FXML
  private void onSave(ActionEvent e) {
    save(false, false);
  }

  @FXML
  private void onSaveAndClose(ActionEvent e) {
    save(true, false);
  }

  /**
   * Saves in the background. The dialog is only closed when the save succeeded.
   *
   * @param force overwrite the file even if it has been changed since it was loaded
   */
  private void save(boolean closeAfterSave, boolean force) {
    if (readOnly || loading.get() || saving.get()) {
      return;
    }
    saving.set(true);
    infoLabel.setText(Messages.get("text_editor.saving"));

    CodeArea codeArea = richText.getCodeArea();
    UndoManager<?> undoManager = codeArea.getUndoManager();
    undoManager.preventMerge();
    UndoManager.UndoPosition savedPosition = undoManager.getCurrentPosition();

    TextEditorFile request = file.copyWithoutContent();
    request.setContent(codeArea.getText());
    request.setForce(force);

    CompletableFuture.supplyAsync(() -> {
      try {
        return client.getTextEditorService().save(request);
      }
      catch (Exception ex) {
        throw new CompletionException(ex);
      }
    }).whenComplete((result, ex) -> Platform.runLater(() -> {
      saving.set(false);
      if (ex == null) {
        saved = true;
        mergeSaved(result);
        savedPosition.mark();
        updateFileInfo();
        if (closeAfterSave) {
          close();
        }
        return;
      }

      updateFileInfo();
      Throwable cause = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
      if (cause instanceof TextEditorConflictException) {
        String name = StringUtils.defaultIfEmpty(file.getPath(), stage.getTitle());
        Optional<ButtonType> result1 = WidgetFactory.showConfirmation(stage, Messages.get("text_editor.conflict", name),
            Messages.get("text_editor.conflict_help"), null, Messages.get("text_editor.conflict_overwrite"));
        if (result1.isPresent() && result1.get().equals(ButtonType.OK)) {
          save(closeAfterSave, true);
        }
        return;
      }
      LOG.error("Failed to save file: {}", cause.getMessage(), cause);
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.error_saving_file", cause.getMessage()));
    }));
  }

  /**
   * Keeps the type and target of the opened file, takes the new state of the file from the server.
   */
  private void mergeSaved(TextEditorFile result) {
    if (result.getVersion() != null) {
      file.setVersion(result.getVersion());
    }
    if (result.getLastModified() != null) {
      file.setLastModified(result.getLastModified());
    }
    file.setSize(result.getSize());
    if (result.getCharset() != null) {
      file.setCharset(result.getCharset());
    }
    if (result.getLineSeparator() != null) {
      file.setLineSeparator(result.getLineSeparator());
    }
  }

  //------------------------------------------------------- search

  private void focusSearch() {
    String selected = richText.getCodeArea().getSelectedText();
    if (!StringUtils.isEmpty(selected) && !selected.contains("\n")) {
      searchField.setText(selected);
    }
    searchField.requestFocus();
    searchField.selectAll();
  }

  @FXML
  private void onFindNext() {
    find(true, false);
  }

  @FXML
  private void onFindPrevious() {
    find(false, false);
  }

  @FXML
  private void onSearchOptionChanged() {
    find(true, true);
  }

  @Nullable
  private Pattern searchPattern() {
    String term = searchField.getText();
    if (StringUtils.isEmpty(term)) {
      return null;
    }
    int flags = matchCaseBtn.isSelected() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    return Pattern.compile(Pattern.quote(term), flags);
  }

  /**
   * Selects the next / previous match and scrolls to it, wrapping around at the end of the text.
   *
   * @param fromSelectionStart search from the start of the current selection (search as you type)
   */
  private boolean find(boolean forward, boolean fromSelectionStart) {
    Pattern pattern = searchPattern();
    if (pattern == null || richText == null) {
      updateMatchCount();
      return false;
    }
    CodeArea codeArea = richText.getCodeArea();
    String text = codeArea.getText();
    Matcher matcher = pattern.matcher(text);
    int start = -1;
    int end = -1;

    if (forward) {
      int from = fromSelectionStart ? codeArea.getSelection().getStart() : codeArea.getSelection().getEnd();
      if (matcher.find(Math.min(from, text.length())) || matcher.find(0)) {
        start = matcher.start();
        end = matcher.end();
      }
    }
    else {
      // the last match before the selection, the last match of the text when there is none (wrap around)
      int before = codeArea.getSelection().getStart();
      int lastBeforeStart = -1;
      int lastBeforeEnd = -1;
      while (matcher.find()) {
        if (matcher.start() < before) {
          lastBeforeStart = matcher.start();
          lastBeforeEnd = matcher.end();
        }
        start = matcher.start();
        end = matcher.end();
      }
      if (lastBeforeStart >= 0) {
        start = lastBeforeStart;
        end = lastBeforeEnd;
      }
    }

    if (start >= 0) {
      codeArea.selectRange(start, end);
      codeArea.requestFollowCaret();
    }
    updateMatchCount();
    return start >= 0;
  }

  private void updateMatchCount() {
    Pattern pattern = searchPattern();
    if (pattern == null || richText == null) {
      matchesLabel.setText("");
      return;
    }
    CodeArea codeArea = richText.getCodeArea();
    Matcher matcher = pattern.matcher(codeArea.getText());
    int count = 0;
    int current = 0;
    int selectionStart = codeArea.getSelection().getStart();
    int selectionEnd = codeArea.getSelection().getEnd();
    while (matcher.find()) {
      count++;
      if (matcher.start() == selectionStart && matcher.end() == selectionEnd) {
        current = count;
      }
    }
    if (count == 0) {
      matchesLabel.setText(Messages.get("text_editor.no_matches"));
    }
    else if (current > 0) {
      matchesLabel.setText(Messages.get("text_editor.matches", current, count));
    }
    else {
      matchesLabel.setText(Messages.get("text_editor.match_count", count));
    }
  }

  @FXML
  private void onReplace() {
    Pattern pattern = searchPattern();
    if (readOnly || pattern == null) {
      return;
    }
    CodeArea codeArea = richText.getCodeArea();
    String selected = codeArea.getSelectedText();
    if (!selected.isEmpty() && pattern.matcher(selected).matches()) {
      codeArea.replaceSelection(replaceField.getText());
    }
    find(true, false);
  }

  @FXML
  private void onReplaceAll() {
    Pattern pattern = searchPattern();
    if (readOnly || pattern == null) {
      return;
    }
    CodeArea codeArea = richText.getCodeArea();
    String text = codeArea.getText();
    Matcher matcher = pattern.matcher(text);
    int count = 0;
    StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      count++;
      matcher.appendReplacement(result, Matcher.quoteReplacement(replaceField.getText()));
    }
    matcher.appendTail(result);
    if (count > 0) {
      int caret = Math.min(codeArea.getCaretPosition(), result.length());
      // one change, so that a single undo reverts it
      codeArea.replaceText(0, text.length(), result.toString());
      codeArea.moveTo(caret);
      codeArea.requestFollowCaret();
    }
    updateMatchCount();
    matchesLabel.setText(Messages.get("text_editor.replaced", count));
  }

  //------------------------------------------------------- go to line

  @FXML
  private void onGoToLine() {
    if (loading.get()) {
      return;
    }
    CodeArea codeArea = richText.getCodeArea();
    int lines = codeArea.getParagraphs().size();
    String value = WidgetFactory.showInputDialog(stage, Messages.get("text_editor.go_to_line_title"),
        Messages.get("text_editor.go_to_line_label", lines), null, null, String.valueOf(codeArea.getCurrentParagraph() + 1));
    if (StringUtils.isBlank(value)) {
      return;
    }
    try {
      int line = Math.max(1, Math.min(lines, Integer.parseInt(value.trim())));
      codeArea.moveTo(line - 1, 0);
      codeArea.requestFollowCaret();
      codeArea.requestFocus();
    }
    catch (NumberFormatException e) {
      // ignore invalid input
    }
  }
}
