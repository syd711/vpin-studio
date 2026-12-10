package de.mephisto.vpin.ui.releasenotes;

import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.ui.util.ThemeColors;
import org.commonmark.node.*;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders a {@link ReleaseNotesVersion} as HTML page for the WebView of the release notes dialog.
 * <p>
 * Raw HTML of the markdown is not passed through: only {@code <img>} (http/https source, numeric width) and
 * {@code <br>} are kept, every other tag is shown as text (e.g. {@code **Music/<ROM NAME>**}). Bare URLs become links.
 * A click on a link or image calls {@code window.status = "open:<url>"}, the dialog opens it in the browser.
 */
public class ReleaseNotesHtml {

  /** prefix of the WebView status that requests to open an URL */
  public static final String OPEN_PREFIX = "open:";

  private static final Pattern IMG_TAG = Pattern.compile("(?is)<img\\b[^>]*>");
  private static final Pattern BR_TAG = Pattern.compile("(?i)^<br\\s*/?>$");
  private static final Pattern ATTRIBUTE = Pattern.compile("(?is)\\b(src|width|alt)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
  private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+");
  private static final Pattern SAFE_URL = Pattern.compile("(?i)^(https?://|mailto:).+");

  /**
   * Texts and colors of the page, the colors are hex values of the client theme.
   */
  public record Style(int fontSize, String background, String card, String cardBorder, String divider, String text,
                      String muted, String subtle, String link, String accent, String heroBackground,
                      String heroBorder, String ok, String codeBackground, String codeBorder) {

    public static Style current() {
      return new Style(LocalUISettings.getFontSize(), ThemeColors.PANEL, ThemeColors.TILE, ThemeColors.PANEL_BORDER,
          ThemeColors.TABLE_DIVIDER, ThemeColors.WHITE, ThemeColors.MUTED, ThemeColors.SUBTLE, ThemeColors.LINK,
          ThemeColors.WARN, ThemeColors.WARN_BANNER, ThemeColors.WARN_BG, ThemeColors.OK, ThemeColors.INSET,
          ThemeColors.BORDER);
    }
  }

  /**
   * The texts around the notes.
   *
   * @param title         "VPin Studio 6.0.2"
   * @param status        line below the title, e.g. "Ready to install…", may be null
   * @param summary       pill text, e.g. "4 improvements · 4 fixes", may be null
   * @param highlight     true for the accent colored header of an available update
   * @param changesTitle  caption of the changes without heading ("Improvements")
   * @param fixesTitle    caption of the fixes moved out of a change list ("Fixes")
   */
  public record Labels(String title, @Nullable String status, @Nullable String summary, boolean highlight,
                       String changesTitle, String fixesTitle) {
  }

  private ReleaseNotesHtml() {
  }

  public static String render(ReleaseNotesVersion version, Labels labels, Style style) {
    StringBuilder html = new StringBuilder(8192);
    html.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>").append(css(style)).append("</style></head><body>");

    html.append("<div class=\"hero").append(labels.highlight() ? " hero-highlight" : "").append("\"><div class=\"hero-text\">");
    html.append("<h1>").append(escape(labels.title())).append("</h1>");
    if (labels.status() != null) {
      html.append("<p class=\"status\">").append(escape(labels.status())).append("</p>");
    }
    html.append("</div>");
    if (labels.summary() != null) {
      html.append("<span class=\"pill\">").append(escape(labels.summary())).append("</span>");
    }
    html.append("</div>");

    for (ReleaseNotesVersion.Section section : version.getSections()) {
      String title = section.getTitle();
      if (title == null) {
        title = section.isFixes() ? labels.fixesTitle() : labels.changesTitle();
      }
      html.append("<section class=\"").append(section.isFixes() ? "fixes" : "changes").append("\">");
      html.append("<h2>").append(escape(title)).append("</h2>");
      renderSection(section, html);
      html.append("</section>");
    }

    html.append("<script>").append(script()).append("</script></body></html>");
    return html.toString();
  }

  /**
   * A simple page for a message (loading, error) in the same style.
   */
  public static String message(String text, Style style) {
    return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>" + css(style) + "</style></head><body>"
        + "<p class=\"message\">" + escape(text) + "</p></body></html>";
  }

  private static void renderSection(ReleaseNotesVersion.Section section, StringBuilder html) {
    boolean proseOpen = false;
    for (Node block : section.getBlocks()) {
      if (block instanceof BulletList) {
        if (proseOpen) {
          html.append("</div>");
          proseOpen = false;
        }
        html.append("<div class=\"card entries\">");
        for (Node item = block.getFirstChild(); item != null; item = item.getNext()) {
          renderEntry((ListItem) item, section.isFixes(), html);
        }
        html.append("</div>");
      }
      else {
        if (!proseOpen) {
          html.append("<div class=\"card prose\">");
          proseOpen = true;
        }
        renderBlock(block, html);
      }
    }
    if (proseOpen) {
      html.append("</div>");
    }
  }

  private static void renderEntry(ListItem item, boolean fix, StringBuilder html) {
    Node first = item.getFirstChild();
    ReleaseNotesParser.EntryTitle title = first instanceof ReleaseNotesParser.EntryTitle t ? t : null;
    if (fix) {
      html.append("<div class=\"entry fix\"><span class=\"check\">").append(checkIcon()).append("</span><div class=\"body\">");
      if (title != null) {
        html.append("<strong>");
        renderInlines(title, html);
        html.append("</strong>").append(title.getNext() != null ? ": " : "");
      }
    }
    else if (title != null) {
      html.append("<div class=\"entry titled\"><div class=\"title\">");
      renderInlines(title, html);
      html.append("</div><div class=\"body\">");
    }
    else {
      html.append("<div class=\"entry plain\"><span class=\"dot\"></span><div class=\"body\">");
    }

    // a fix title is followed inline by the text of its first paragraph
    boolean inlineFirst = fix && title != null;
    for (Node child = title != null ? title.getNext() : first; child != null; child = child.getNext()) {
      if (inlineFirst && child instanceof Paragraph) {
        renderInlines(child, html);
        inlineFirst = false;
        continue;
      }
      inlineFirst = false;
      renderBlock(child, html);
    }
    html.append("</div></div>");
  }

  private static void renderBlock(Node block, StringBuilder html) {
    if (block instanceof Paragraph) {
      html.append("<p>");
      renderInlines(block, html);
      html.append("</p>");
    }
    else if (block instanceof Heading) {
      html.append("<h3>");
      renderInlines(block, html);
      html.append("</h3>");
    }
    else if (block instanceof BulletList) {
      html.append("<ul>");
      renderChildren(block, html);
      html.append("</ul>");
    }
    else if (block instanceof OrderedList list) {
      Integer start = list.getMarkerStartNumber();
      html.append("<ol").append(start != null && start != 1 ? " start=\"" + start + "\"" : "").append(">");
      renderChildren(block, html);
      html.append("</ol>");
    }
    else if (block instanceof ListItem) {
      html.append("<li>");
      Node first = block.getFirstChild();
      if (first instanceof ReleaseNotesParser.EntryTitle) {
        html.append("<strong>");
        renderInlines(first, html);
        html.append("</strong>").append(first.getNext() != null ? ": " : "");
        first = first.getNext();
      }
      for (Node child = first; child != null; child = child.getNext()) {
        // tight list: no paragraph margins
        if (child instanceof Paragraph && isTight(block)) {
          renderInlines(child, html);
        }
        else {
          renderBlock(child, html);
        }
      }
      html.append("</li>");
    }
    else if (block instanceof HtmlBlock htmlBlock) {
      renderHtml(htmlBlock.getLiteral(), true, html);
    }
    else if (block instanceof FencedCodeBlock code) {
      html.append("<pre><code>").append(escape(code.getLiteral())).append("</code></pre>");
    }
    else if (block instanceof IndentedCodeBlock code) {
      html.append("<pre><code>").append(escape(code.getLiteral())).append("</code></pre>");
    }
    else if (block instanceof BlockQuote) {
      html.append("<blockquote>");
      renderChildren(block, html);
      html.append("</blockquote>");
    }
    else if (block instanceof ThematicBreak) {
      html.append("<hr>");
    }
    else if (block instanceof ReleaseNotesParser.EntryTitle) {
      html.append("<strong>");
      renderInlines(block, html);
      html.append("</strong>");
    }
  }

  private static boolean isTight(Node listItem) {
    return listItem.getParent() instanceof ListBlock list && list.isTight();
  }

  private static void renderChildren(Node parent, StringBuilder html) {
    for (Node child = parent.getFirstChild(); child != null; child = child.getNext()) {
      renderBlock(child, html);
    }
  }

  private static void renderInlines(Node parent, StringBuilder html) {
    for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
      renderInline(node, html);
    }
  }

  private static void renderInline(Node node, StringBuilder html) {
    if (node instanceof Text text) {
      autolink(text.getLiteral(), html);
    }
    else if (node instanceof Code code) {
      html.append("<code>").append(escape(code.getLiteral())).append("</code>");
    }
    else if (node instanceof StrongEmphasis) {
      html.append("<strong>");
      renderInlines(node, html);
      html.append("</strong>");
    }
    else if (node instanceof Emphasis) {
      html.append("<em>");
      renderInlines(node, html);
      html.append("</em>");
    }
    else if (node instanceof Link link) {
      String destination = link.getDestination();
      if (SAFE_URL.matcher(destination).matches()) {
        html.append("<a href=\"").append(escape(destination)).append("\">");
        renderInlines(node, html);
        html.append("</a>");
      }
      else {
        renderInlines(node, html);
      }
    }
    else if (node instanceof Image image) {
      image(image.getDestination(), null, ReleaseNotesParser.plainText(image), html);
    }
    else if (node instanceof HtmlInline inline) {
      renderHtml(inline.getLiteral(), false, html);
    }
    else if (node instanceof SoftLineBreak) {
      html.append(' ');
    }
    else if (node instanceof HardLineBreak) {
      html.append("<br>");
    }
    else {
      renderInlines(node, html);
    }
  }

  /**
   * Keeps images and line breaks of raw HTML, everything else is shown as text.
   */
  private static void renderHtml(String literal, boolean block, StringBuilder html) {
    String trimmed = literal.trim();
    if (BR_TAG.matcher(trimmed).matches()) {
      html.append("<br>");
      return;
    }

    Matcher matcher = IMG_TAG.matcher(literal);
    int position = 0;
    StringBuilder rest = new StringBuilder();
    StringBuilder images = new StringBuilder();
    while (matcher.find()) {
      rest.append(literal, position, matcher.start());
      String src = null;
      String width = null;
      String alt = "";
      Matcher attributes = ATTRIBUTE.matcher(matcher.group());
      while (attributes.find()) {
        String value = attributes.group(2) != null ? attributes.group(2) : attributes.group(3) != null ? attributes.group(3) : attributes.group(4);
        switch (attributes.group(1).toLowerCase()) {
          case "src" -> src = value;
          case "width" -> width = value.matches("\\d{1,4}") ? value : null;
          case "alt" -> alt = value;
          default -> {
          }
        }
      }
      if (src != null) {
        image(src, width, alt, images);
      }
      position = matcher.end();
    }
    rest.append(literal.substring(position));

    String text = rest.toString().trim();
    if (block) {
      if (images.length() > 0) {
        html.append("<div class=\"figure\">").append(images).append("</div>");
      }
      if (!text.isEmpty()) {
        html.append("<p>").append(escape(text)).append("</p>");
      }
    }
    else {
      html.append(images);
      if (!rest.isEmpty()) {
        html.append(escape(rest.toString()));
      }
    }
  }

  private static void image(String src, @Nullable String width, String alt, StringBuilder html) {
    if (!src.toLowerCase().startsWith("https://") && !src.toLowerCase().startsWith("http://")) {
      return;
    }
    html.append("<img src=\"").append(escape(src)).append("\" alt=\"").append(escape(alt)).append("\"");
    if (width != null) {
      html.append(" width=\"").append(width).append("\"");
    }
    html.append(">");
  }

  private static void autolink(String text, StringBuilder html) {
    Matcher matcher = URL.matcher(text);
    int position = 0;
    while (matcher.find()) {
      String url = matcher.group();
      int end = matcher.end();
      // trailing punctuation belongs to the sentence
      while (!url.isEmpty() && ".,;:!?)]'".indexOf(url.charAt(url.length() - 1)) >= 0) {
        url = url.substring(0, url.length() - 1);
        end--;
      }
      html.append(escape(text.substring(position, matcher.start())));
      html.append("<a href=\"").append(escape(url)).append("\">").append(escape(url)).append("</a>");
      position = end;
    }
    html.append(escape(text.substring(position)));
  }

  static String escape(String text) {
    StringBuilder builder = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      switch (c) {
        case '<' -> builder.append("&lt;");
        case '>' -> builder.append("&gt;");
        case '&' -> builder.append("&amp;");
        case '"' -> builder.append("&quot;");
        default -> builder.append(c);
      }
    }
    return builder.toString();
  }

  private static String checkIcon() {
    return "<svg viewBox=\"0 0 24 24\" width=\"16\" height=\"16\"><path d=\"M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z\"/></svg>";
  }

  private static String script() {
    return """
        document.addEventListener('click', function (e) {
          var node = e.target;
          while (node && node.tagName !== 'A' && node.tagName !== 'IMG') {
            node = node.parentElement;
          }
          if (!node) {
            return;
          }
          var url = node.tagName === 'A' ? node.href : node.src;
          if (url) {
            e.preventDefault();
            window.status = '';
            window.status = '%s' + url;
          }
        });
        """.formatted(OPEN_PREFIX);
  }

  /**
   * The page stylesheet: font sizes are multiples of the client font size (UI-STYLEGUIDE.md, 12/14/16/20/26px at 14px),
   * colors are the theme tokens. Sizes and line heights are whole pixels: the WebView drops thin glyphs like hyphens
   * on lines at fractional positions.
   */
  static String css(Style s) {
    int f = s.fontSize();
    return String.format(Locale.ROOT, """
        html, body { margin: 0; padding: 0; background: %1$s; }
        body { font-family: "Segoe UI", system-ui, sans-serif; font-size: %2$dpx; line-height: %18$dpx; color: %3$s;
               padding: 26px 30px 30px 30px; -webkit-font-smoothing: antialiased; }
        a { color: %4$s; text-decoration: none; cursor: pointer; }
        a:hover { text-decoration: underline; }
        strong { font-weight: 700; color: %3$s; }
        code { font-family: Consolas, monospace; font-size: %5$dpx; padding: 1px 6px; border-radius: 4px;
               background: %6$s; border: 1px solid %7$s; white-space: nowrap; }
        pre { background: %6$s; border: 1px solid %7$s; border-radius: 4px; padding: 10px 12px; overflow-x: auto; }
        pre code { border: none; padding: 0; background: transparent; white-space: pre; }
        img { display: block; max-width: 100%%; height: auto; margin: 12px 0 6px 0; border-radius: 4px;
              border: 1px solid %8$s; cursor: zoom-in; }
        .hero { display: flex; align-items: center; justify-content: space-between; gap: 16px;
                background: %9$s; border: 1px solid %8$s; border-radius: 8px; padding: 18px 20px; margin-bottom: 26px; }
        .hero-highlight { background: %10$s; border-color: %11$s; }
        .hero h1 { margin: 0; font-size: %12$dpx; line-height: %19$dpx; font-weight: 700; }
        .hero .status { margin: 6px 0 0 0; color: %13$s; }
        .pill { flex-shrink: 0; font-size: %5$dpx; font-weight: 600; color: %13$s; padding: 3px 12px; border-radius: 12px;
                background: %1$s; border: 1px solid %7$s; white-space: nowrap; }
        section { margin-bottom: 26px; }
        h2 { font-size: %5$dpx; font-weight: 700; letter-spacing: 0.08em; text-transform: uppercase; color: %14$s;
             margin: 0 0 10px 2px; }
        h3 { font-size: %15$dpx; font-weight: 700; margin: 16px 0 6px 0; }
        .card { background: %9$s; border: 1px solid %8$s; border-radius: 8px; }
        .card + .card { margin-top: 12px; }
        .prose { padding: 4px 20px; }
        .prose > p, .prose > ul, .prose > ol, .prose > .figure { margin: 12px 0; }
        .entry { display: flex; gap: 16px; padding: 12px 20px; border-top: 1px solid %16$s; }
        .entry:first-child { border-top: none; }
        .entry .title { flex: 0 0 190px; font-weight: 700; overflow-wrap: break-word; }
        .entry .body { flex: 1 1 auto; min-width: 0; overflow-wrap: break-word; }
        .entry .body p { margin: 0 0 8px 0; }
        .entry .body p:last-child { margin-bottom: 0; }
        .entry .body ul, .entry .body ol { margin: 6px 0 0 0; padding-left: 20px; }
        .entry .body li { margin: 3px 0; }
        .fixes .entry { border-top: none; padding: 7px 20px; }
        .fixes .entry:first-child { padding-top: 14px; }
        .fixes .entry:last-child { padding-bottom: 14px; }
        .check { flex: 0 0 16px; padding-top: 2px; fill: %17$s; }
        .dot { flex: 0 0 6px; height: 6px; margin-top: 0.65em; border-radius: 3px; background: %14$s; }
        .message { color: %13$s; margin-top: 40px; text-align: center; }
        ::-webkit-scrollbar { width: 10px; height: 10px; }
        ::-webkit-scrollbar-track { background: transparent; }
        ::-webkit-scrollbar-thumb { background: %7$s; border-radius: 5px; }
        ::-webkit-scrollbar-corner { background: transparent; }
        """, s.background(), f, s.text(), s.link(), px(f, 12), s.codeBackground(), s.codeBorder(),
        s.cardBorder(), s.card(), s.heroBackground(), s.heroBorder(), px(f, 26), s.muted(), s.subtle(),
        px(f, 16), s.divider(), s.ok(), Math.round(f * 1.55f), Math.round(px(f, 26) * 1.25f));
  }

  /**
   * @return a size of the style guide (at the default font size of 14px) scaled to the client font size
   */
  private static int px(int fontSize, int size) {
    return Math.round(fontSize * size / 14f);
  }
}
