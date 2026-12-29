package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import org.apache.commons.io.FilenameUtils;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Syntax highlighting of the text editor: one regex per language, each named group is a token type whose style class
 * is "syn-&lt;group name in lower case&gt;" (see richtext.css). Groups are tried in order, so comments and strings come
 * first: a quote inside a comment or a comment character inside a string is not highlighted.
 */
public enum Syntax {

  VBS(Pattern.compile(
      "(?<COMMENT>'[^\\n]*|\\bRem\\b[^\\n]*)"
          + "|(?<STRING>\"(?:[^\"\\n]|\"\")*\"?)"
          + "|(?<KEYWORD>(?<!\\.)\\b(?:" + String.join("|", Keywords.VBS) + ")\\b)"
          + "|(?<NUMBER>&H[0-9A-F]+&?|\\b\\d+(?:\\.\\d+)?(?:E[+-]?\\d+)?\\b)"
          + "|(?<PAREN>[()])",
      Pattern.CASE_INSENSITIVE)),

  INI(Pattern.compile(
      "(?<COMMENT>^[ \\t]*[;#][^\\n]*)"
          + "|(?<SECTION>^[ \\t]*\\[[^\\]\\n]*\\])"
          + "|(?<KEY>^[ \\t]*[^=\\n;#\\[ \\t][^=\\n]*?(?=[ \\t]*=))",
      Pattern.MULTILINE)),

  XML(Pattern.compile(
      "(?<COMMENT><!--[\\s\\S]*?-->)"
          + "|(?<STRING>\"[^\"]*\"|'[^']*')"
          + "|(?<TAG></?[\\w:.-]+|/?>|<\\?[\\w:.-]*|\\?>)"
          + "|(?<ATTRIBUTE>\\b[\\w:.-]+(?=\\s*=))")),

  JSON(Pattern.compile(
      "(?<KEY>\"(?:[^\"\\\\\\n]|\\\\.)*\"(?=\\s*:))"
          + "|(?<STRING>\"(?:[^\"\\\\\\n]|\\\\.)*\"?)"
          + "|(?<KEYWORD>\\b(?:true|false|null)\\b)"
          + "|(?<NUMBER>-?\\b\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?\\b)")),

  BAT(Pattern.compile(
      "(?<COMMENT>^[ \\t@]*(?:rem\\b|::)[^\\n]*)"
          + "|(?<LABEL>^[ \\t]*:[^:\\n][^\\n]*)"
          + "|(?<STRING>\"[^\"\\n]*\"?)"
          + "|(?<VARIABLE>%~?[\\w]+%?|![\\w]+!)"
          + "|(?<KEYWORD>\\b(?:" + String.join("|", Keywords.BAT) + ")\\b)",
      Pattern.CASE_INSENSITIVE | Pattern.MULTILINE)),

  PLAIN(null);

  private final Pattern pattern;
  /**
   * The token groups the pattern of this syntax has
   */
  private final List<String> groups;

  Syntax(Pattern pattern) {
    this.pattern = pattern;
    this.groups = pattern == null ? List.of() : GroupNames.ALL.stream().filter(g -> pattern.pattern().contains("(?<" + g + ">")).toList();
  }

  public static Syntax forFile(TextEditorFile file) {
    if (file.getFile() != null) {
      switch (file.getFile()) {
        case VBScript:
          return VBS;
        case DmdDeviceIni:
        case DOFLinxINI:
        case VPinballXIni:
        case VPMAliasTxt:
        case PinMameAliasTxt:
          return INI;
        case TableInfo:
          return JSON;
        default:
          break;
      }
    }
    return forFileName(file.getPath());
  }

  public static Syntax forFileName(String name) {
    if (name == null) {
      return PLAIN;
    }
    switch (FilenameUtils.getExtension(name).toLowerCase(Locale.ROOT)) {
      case "vbs":
        return VBS;
      case "ini":
      case "cfg":
        return INI;
      case "xml":
      case "pov":
      case "directb2s":
        return XML;
      case "json":
      case "info":
        return JSON;
      case "bat":
      case "cmd":
        return BAT;
      default:
        return PLAIN;
    }
  }

  /**
   * Computes the style spans of the whole text (safe to call outside the JavaFX thread).
   */
  public StyleSpans<Collection<String>> computeHighlighting(String text) {
    StyleSpansBuilder<Collection<String>> spansBuilder = new StyleSpansBuilder<>();
    int lastEnd = 0;
    if (pattern != null) {
      Matcher matcher = pattern.matcher(text);
      while (matcher.find()) {
        String styleClass = styleClass(matcher);
        if (styleClass == null || matcher.end() == matcher.start()) {
          continue;
        }
        spansBuilder.add(Collections.emptyList(), matcher.start() - lastEnd);
        spansBuilder.add(Collections.singleton(styleClass), matcher.end() - matcher.start());
        lastEnd = matcher.end();
      }
    }
    spansBuilder.add(Collections.emptyList(), text.length() - lastEnd);
    return spansBuilder.create();
  }

  private String styleClass(Matcher matcher) {
    for (String group : groups) {
      if (matcher.group(group) != null) {
        return "syn-" + group.toLowerCase(Locale.ROOT);
      }
    }
    return null;
  }

  private static final class GroupNames {
    static final List<String> ALL = List.of("COMMENT", "STRING", "KEYWORD", "NUMBER", "PAREN", "SECTION", "KEY", "TAG",
        "ATTRIBUTE", "LABEL", "VARIABLE");
  }

  private static final class Keywords {
    /**
     * VBScript statements, declarations and literals (no VB.NET keywords), matched case-insensitively
     */
    static final String[] VBS = {
        "And", "As", "Boolean", "ByRef", "Byte", "ByVal", "Call", "Case", "Class", "Const", "Currency", "Dim", "Do",
        "Double", "Each", "Else", "ElseIf", "Empty", "End", "Enum", "Eqv", "Erase", "Error", "Execute", "ExecuteGlobal",
        "Exit", "Explicit", "False", "For", "Function", "Get", "GoTo", "If", "Imp", "In", "Integer", "Is", "Let", "Like",
        "Long", "Loop", "Me", "Mod", "New", "Next", "Not", "Nothing", "Null", "On", "Option", "Optional", "Or",
        "Preserve", "Private", "Property", "Public", "RaiseEvent", "ReDim", "Resume", "Select", "Set", "Single",
        "Static", "Step", "Stop", "String", "Sub", "Then", "To", "True", "Until", "Variant", "Wend", "While", "With",
        "Xor"
    };

    static final String[] BAT = {
        "echo", "set", "if", "else", "not", "exist", "defined", "goto", "call", "exit", "start", "for", "in", "do",
        "cd", "pushd", "popd", "setlocal", "endlocal", "shift", "pause", "timeout", "taskkill", "copy", "move", "del",
        "errorlevel", "equ", "neq", "lss", "leq", "gtr", "geq", "nul", "off", "on"
    };
  }
}
