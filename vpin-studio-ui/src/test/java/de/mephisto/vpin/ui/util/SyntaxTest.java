package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import org.fxmisc.richtext.model.StyleSpan;
import org.fxmisc.richtext.model.StyleSpans;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SyntaxTest {

  /**
   * @return "text:class" for every styled span
   */
  private static List<String> tokens(Syntax syntax, String text) {
    StyleSpans<Collection<String>> spans = syntax.computeHighlighting(text);
    assertEquals(text.length(), spans.length());
    List<String> result = new ArrayList<>();
    int pos = 0;
    for (StyleSpan<Collection<String>> span : spans) {
      if (!span.getStyle().isEmpty()) {
        result.add(text.substring(pos, pos + span.getLength()) + ":" + span.getStyle().iterator().next());
      }
      pos += span.getLength();
    }
    return result;
  }

  @Test
  void vbs_keywordsAreCaseInsensitive() {
    assertEquals(List.of("sub:syn-keyword", "end:syn-keyword", "sub:syn-keyword"), tokens(Syntax.VBS, "sub Foo\nend sub"));
    assertEquals(List.of("DIM:syn-keyword"), tokens(Syntax.VBS, "DIM x"));
  }

  @Test
  void vbs_commentsAnywhereAndNotInsideStrings() {
    assertEquals(List.of("Dim:syn-keyword", "' a comment with If inside:syn-comment"),
        tokens(Syntax.VBS, "  Dim x ' a comment with If inside"));
    assertEquals(List.of("\"it's\":syn-string", "' real:syn-comment"), tokens(Syntax.VBS, "x = \"it's\" ' real"));
    assertEquals(List.of("Rem old code:syn-comment"), tokens(Syntax.VBS, "  Rem old code"));
    assertEquals(List.of("\"say \"\"hi\"\"\":syn-string"), tokens(Syntax.VBS, "x = \"say \"\"hi\"\"\""));
  }

  @Test
  void vbs_methodNamesAfterDotAreNoKeywords() {
    // adjacent spans of the same style are merged
    assertEquals(List.of("():syn-paren"), tokens(Syntax.VBS, "Controller.Stop()"));
  }

  @Test
  void ini_sectionsKeysAndComments() {
    assertEquals(List.of("[Player]:syn-section", "Width:syn-key", "; comment:syn-comment", "Height:syn-key"),
        tokens(Syntax.INI, "[Player]\nWidth = 1920\n; comment\nHeight=1080"));
  }

  @Test
  void json_keysAndValues() {
    assertEquals(List.of("\"Title\":syn-key", "\"a \\\"b\\\": c\":syn-string", "\"Year\":syn-key", "1996:syn-number", "\"Favorite\":syn-key", "true:syn-keyword"),
        tokens(Syntax.JSON, "{\"Title\" : \"a \\\"b\\\": c\", \"Year\": 1996, \"Favorite\": true}"));
  }

  @Test
  void syntaxIsChosenByTypeAndExtension() {
    assertEquals(Syntax.VBS, Syntax.forFile(new TextEditorFile(TextEditorFileTypes.VBScript)));
    assertEquals(Syntax.INI, Syntax.forFile(new TextEditorFile(TextEditorFileTypes.VPinballXIni)));
    assertEquals(Syntax.JSON, Syntax.forFile(new TextEditorFile(TextEditorFileTypes.TableInfo)));
    TextEditorFile pov = new TextEditorFile(TextEditorFileTypes.LOCAL_GAME_FILE);
    pov.setPath("C:\\Tables\\Table.pov");
    assertEquals(Syntax.XML, Syntax.forFile(pov));
    assertEquals(Syntax.BAT, Syntax.forFileName("Option1.bat"));
    assertEquals(Syntax.PLAIN, Syntax.forFile(TextEditorFile.readOnlyText("readme")));
  }
}
