package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.util.UndoUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.reactfx.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Collection;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The code area of the text editor: line numbers with fold indicators, syntax highlighting of the whole text
 * (computed in the background after each edit), auto-indent and the editing context menu.
 */
public class RichText {
  private final static Logger LOG = LoggerFactory.getLogger(RichText.class);

  private static final Pattern LEADING_WHITESPACE = Pattern.compile("^[ \\t]+");

  private final CodeArea codeArea;
  private final Syntax syntax;
  private final IntFunction<Node> graphicFactory;

  @Nullable
  private ExecutorService executor;
  @Nullable
  private Subscription highlighting;

  private Runnable onFind = () -> {};
  private Runnable onGoToLine = () -> {};

  public RichText(Syntax syntax) {
    this.syntax = syntax;
    codeArea = new CodeArea();
    codeArea.getStyleClass().add("text-editor-area");
    // style changes (highlighting) must not count as edits for undo and the dirty flag
    codeArea.setUndoManager(UndoUtils.plainTextUndoManager(codeArea));

    IntFunction<Node> lineNumbers = LineNumberFactory.get(codeArea);
    graphicFactory = line -> createParagraphGraphic(lineNumbers, line);
    codeArea.setParagraphGraphicFactory(graphicFactory);
    codeArea.setContextMenu(new EditorContextMenu());

    // auto-indent: insert previous line's indents on enter
    codeArea.addEventHandler(KeyEvent.KEY_PRESSED, ke -> {
      if (ke.getCode() == KeyCode.ENTER && codeArea.isEditable()) {
        int caretPosition = codeArea.getCaretPosition();
        int currentParagraph = codeArea.getCurrentParagraph();
        if (currentParagraph > 0) {
          Matcher m = LEADING_WHITESPACE.matcher(codeArea.getParagraph(currentParagraph - 1).getText());
          if (m.find()) {
            String indent = m.group();
            Platform.runLater(() -> codeArea.insertText(caretPosition, indent));
          }
        }
      }
    });

    if (syntax != Syntax.PLAIN) {
      executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Text Editor Highlighter");
        t.setDaemon(true);
        return t;
      });
      highlighting = codeArea.multiPlainChanges()
          .successionEnds(Duration.ofMillis(250))
          .retainLatestUntilLater(executor)
          .supplyTask(this::computeHighlightingAsync)
          .awaitLatest(codeArea.multiPlainChanges())
          .filterMap(t -> {
            if (t.isSuccess()) {
              return Optional.of(t.get());
            }
            LOG.warn("Syntax highlighting failed: {}", t.getFailure().getMessage());
            return Optional.empty();
          })
          .subscribe(this::applyHighlighting);
    }
  }

  public CodeArea getCodeArea() {
    return codeArea;
  }

  public Syntax getSyntax() {
    return syntax;
  }

  public void setOnFind(Runnable onFind) {
    this.onFind = onFind;
  }

  public void setOnGoToLine(Runnable onGoToLine) {
    this.onGoToLine = onGoToLine;
  }

  /**
   * Replaces the text, the undo history is cleared and the text counts as unmodified.
   *
   * @param spans the highlighting of the text when already computed (e.g. while loading), null to compute it
   */
  public void setText(String text, @Nullable StyleSpans<Collection<String>> spans) {
    codeArea.replaceText(text);
    if (spans != null && spans.length() == text.length()) {
      applyHighlighting(spans);
    }
    else if (syntax != Syntax.PLAIN) {
      applyHighlighting(syntax.computeHighlighting(text));
    }
    codeArea.getUndoManager().forgetHistory();
    codeArea.getUndoManager().mark();
    codeArea.moveTo(0);
    codeArea.requestFollowCaret();
  }

  public void dispose() {
    if (highlighting != null) {
      highlighting.unsubscribe();
      highlighting = null;
    }
    if (executor != null) {
      executor.shutdownNow();
      executor = null;
    }
  }

  private Task<StyleSpans<Collection<String>>> computeHighlightingAsync() {
    String text = codeArea.getText();
    Task<StyleSpans<Collection<String>>> task = new Task<>() {
      @Override
      protected StyleSpans<Collection<String>> call() {
        return syntax.computeHighlighting(text);
      }
    };
    if (executor != null) {
      executor.execute(task);
    }
    return task;
  }

  private void applyHighlighting(StyleSpans<Collection<String>> spans) {
    if (spans.length() == codeArea.getLength()) {
      codeArea.setStyleSpans(0, spans);
    }
  }

  //------------------------------------------------- folding

  private Node createParagraphGraphic(IntFunction<Node> lineNumbers, int line) {
    Node number = lineNumbers.apply(line);
    Label indicator = new Label();
    indicator.getStyleClass().add("fold-indicator");
    indicator.setMinWidth(16);
    indicator.setAlignment(Pos.CENTER);
    if (isFoldStart(line)) {
      FontIcon icon = new FontIcon("mdi2c-chevron-right");
      icon.setIconSize(14);
      icon.getStyleClass().add("fold-indicator-icon");
      indicator.setGraphic(icon);
      indicator.setCursor(Cursor.HAND);
      indicator.setTooltip(new Tooltip(Messages.get("text_editor.unfold")));
      indicator.setOnMouseClicked(e -> {
        codeArea.unfoldParagraphs(line);
        refreshParagraphGraphics();
        e.consume();
      });
    }
    HBox box = new HBox(number, indicator);
    box.setAlignment(Pos.CENTER_LEFT);
    return box;
  }

  /**
   * @return true when the paragraph is visible and the ones after it are folded
   */
  private boolean isFoldStart(int line) {
    return line + 1 < codeArea.getParagraphs().size() && !codeArea.isFolded(line) && codeArea.isFolded(line + 1);
  }

  private void refreshParagraphGraphics() {
    codeArea.setParagraphGraphicFactory(null);
    codeArea.setParagraphGraphicFactory(graphicFactory);
  }

  private void fold() {
    codeArea.foldSelectedParagraphs();
    refreshParagraphGraphics();
  }

  private void unfold() {
    int line = codeArea.getCurrentParagraph();
    // the caret may be inside the block that was folded: unfold the fold that starts at or before the caret line
    while (line > 0 && !isFoldStart(line)) {
      line--;
    }
    if (isFoldStart(line)) {
      codeArea.unfoldParagraphs(line);
      refreshParagraphGraphics();
    }
  }

  private void unfoldAll() {
    for (int i = 0; i < codeArea.getParagraphs().size(); i++) {
      if (isFoldStart(i)) {
        codeArea.unfoldParagraphs(i);
      }
    }
    refreshParagraphGraphics();
  }

  private boolean hasFolds() {
    for (int i = 0; i < codeArea.getParagraphs().size(); i++) {
      if (codeArea.isFolded(i)) {
        return true;
      }
    }
    return false;
  }

  //------------------------------------------------- context menu

  private class EditorContextMenu extends ContextMenu {
    private final MenuItem cut;
    private final MenuItem copy;
    private final MenuItem paste;
    private final MenuItem fold;
    private final MenuItem unfold;
    private final MenuItem unfoldAll;

    EditorContextMenu() {
      cut = ContextMenus.item(Messages.get("text_editor.cut"), "mdi2c-content-cut", KeyCombination.keyCombination("Shortcut+X"), codeArea::cut);
      copy = ContextMenus.item(Messages.get("text_editor.copy"), "mdi2c-content-copy", KeyCombination.keyCombination("Shortcut+C"), codeArea::copy);
      paste = ContextMenus.item(Messages.get("text_editor.paste"), "mdi2c-content-paste", KeyCombination.keyCombination("Shortcut+V"), codeArea::paste);
      MenuItem selectAll = ContextMenus.item(Messages.get("text_editor.select_all"), "mdi2s-select-all", KeyCombination.keyCombination("Shortcut+A"), codeArea::selectAll);
      ContextMenus.section(this, cut, copy, paste, selectAll);

      MenuItem find = ContextMenus.item(Messages.get("text_editor.find"), "mdi2m-magnify", KeyCombination.keyCombination("Shortcut+F"), () -> onFind.run());
      MenuItem goToLine = ContextMenus.item(Messages.get("text_editor.go_to_line"), "mdi2f-format-list-numbered", KeyCombination.keyCombination("Shortcut+G"), () -> onGoToLine.run());
      ContextMenus.section(this, find, goToLine);

      fold = ContextMenus.item(Messages.get("text_editor.fold"), "mdi2a-arrow-collapse-vertical", RichText.this::fold);
      unfold = ContextMenus.item(Messages.get("text_editor.unfold"), "mdi2a-arrow-expand-vertical", RichText.this::unfold);
      unfoldAll = ContextMenus.item(Messages.get("text_editor.unfold_all"), "mdi2u-unfold-more-horizontal", RichText.this::unfoldAll);
      ContextMenus.section(this, fold, unfold, unfoldAll);

      setOnShowing(e -> {
        boolean selection = codeArea.getSelection().getLength() > 0;
        boolean editable = codeArea.isEditable();
        cut.setDisable(!selection || !editable);
        copy.setDisable(!selection);
        paste.setDisable(!editable);
        fold.setDisable(!codeArea.getSelectedText().contains("\n"));
        boolean folds = hasFolds();
        unfold.setDisable(!folds);
        unfoldAll.setDisable(!folds);
      });
    }
  }
}
