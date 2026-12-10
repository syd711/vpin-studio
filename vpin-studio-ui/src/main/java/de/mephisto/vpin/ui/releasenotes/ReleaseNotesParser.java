package de.mephisto.vpin.ui.releasenotes;

import org.commonmark.node.*;
import org.commonmark.parser.Parser;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits RELEASE_NOTES.md into its versions and sections. Supports every format the file had since 2.x:
 * <ul>
 *   <li>version headings "## Release Notes 6.0.2", "## 2.18.2", "# Hotfix 2.3.1", "## Maintenance Update 4.1.1"
 *   and an unnumbered "## Release Notes" / "## Hotfix" (gets the version the file was loaded for)</li>
 *   <li>section headings on level 2 or 3 ("## Changes", "### Bugfixes", "### Achievements"), deeper headings stay
 *   inside the section</li>
 *   <li>entries "- **Title**: text", "- **Title:** text", "- **Title**" with a nested list, entries without title</li>
 *   <li>a "- **Fixes**: …" entry of a change list, moved into the fixes section (its nested items are the fixes)</li>
 *   <li>inline HTML images ({@code <img src="…" width="…" />}), also indented inside list items</li>
 * </ul>
 * The result keeps the commonmark nodes; entries with a title get an {@link EntryTitle} as first child.
 */
public class ReleaseNotesParser {

  private static final Pattern VERSION_HEADING = Pattern.compile(
      "(?i)^(?:(?:release|relase) notes|hotfix|maintenance[\\w &]*?(?:update|release)|version)?\\s*v?(\\d+\\.\\d+(?:\\.\\d+)*)\\s*$");
  private static final Pattern UNNUMBERED_VERSION_HEADING = Pattern.compile("(?i)^(?:(?:release|relase) notes|hotfix(?: notes)?)$");
  private static final Pattern FIXES_TITLE = Pattern.compile("(?i)^(?:bug\\s?fix(?:es)?|fix(?:es)?|fixed)$");
  private static final Pattern GENERIC_TITLE = Pattern.compile(
      "(?i)^(?:changes.*|other changes|improvements|miscellaneous|bug\\s?fix(?:es)?|fix(?:es)?|we have also been busy with.*)$");

  /**
   * The title of an entry ("**Media Recorder**: …"), holds the inline nodes of the bold text.
   */
  public static class EntryTitle extends CustomBlock {
  }

  private ReleaseNotesParser() {
  }

  /**
   * @param markdown        the content of RELEASE_NOTES.md
   * @param fallbackVersion the version the file was loaded for, used for a document without version headings
   * @return the versions in document order (newest first), never empty for a non-blank document
   */
  public static List<ReleaseNotesVersion> parse(String markdown, String fallbackVersion) {
    Node document = Parser.builder().build().parse(markdown);

    List<ReleaseNotesVersion> versions = new ArrayList<>();
    ReleaseNotesVersion current = null;
    // true while the current version was created for content above the first version heading
    boolean implicit = false;
    ReleaseNotesVersion.Section section = null;

    Node node = document.getFirstChild();
    while (node != null) {
      Node next = node.getNext();
      node.unlink();
      if (node instanceof Heading heading) {
        String text = plainText(heading).trim();
        String version = heading.getLevel() <= 2 ? versionOf(text) : null;
        if (version != null) {
          if (version.isEmpty()) {
            version = versions.isEmpty() || implicit ? fallbackVersion : text;
          }
          ReleaseNotesVersion created = new ReleaseNotesVersion(version);
          if (implicit) {
            created.getSections().addAll(current.getSections());
            versions.remove(current);
          }
          versions.add(created);
          current = created;
          implicit = false;
          section = null;
          node = next;
          continue;
        }
        if (heading.getLevel() <= 3 && !text.isEmpty()) {
          if (current == null) {
            current = new ReleaseNotesVersion(fallbackVersion);
            versions.add(current);
            implicit = true;
          }
          section = new ReleaseNotesVersion.Section(text, FIXES_TITLE.matcher(text).matches());
          current.getSections().add(section);
          node = next;
          continue;
        }
      }

      if (!(node instanceof ThematicBreak) && !(node instanceof LinkReferenceDefinition)) {
        if (current == null) {
          current = new ReleaseNotesVersion(fallbackVersion);
          versions.add(current);
          implicit = true;
        }
        if (section == null) {
          section = new ReleaseNotesVersion.Section(null, false);
          current.getSections().add(section);
        }
        section.getBlocks().add(node);
      }
      node = next;
    }

    for (ReleaseNotesVersion version : versions) {
      normalize(version);
    }
    versions.removeIf(v -> v.getSections().isEmpty());
    return versions;
  }

  /**
   * @return the version number of a version heading, "" for an unnumbered version heading, null for other headings
   */
  @Nullable
  static String versionOf(String headingText) {
    Matcher matcher = VERSION_HEADING.matcher(headingText);
    if (matcher.matches()) {
      return matcher.group(1);
    }
    if (UNNUMBERED_VERSION_HEADING.matcher(headingText).matches()) {
      return "";
    }
    return null;
  }

  static boolean isGenericSectionTitle(String title) {
    return GENERIC_TITLE.matcher(title.trim()).matches();
  }

  /**
   * Detects the entry titles, moves "Fixes" entries into the fixes section, drops empty sections.
   */
  private static void normalize(ReleaseNotesVersion version) {
    ReleaseNotesVersion.Section fixes = null;
    for (ReleaseNotesVersion.Section section : version.getSections()) {
      if (section.isFixes() && fixes == null) {
        fixes = section;
      }
    }

    List<Node> movedFixes = new ArrayList<>();
    for (ReleaseNotesVersion.Section section : version.getSections()) {
      for (Node block : new ArrayList<>(section.getBlocks())) {
        if (!(block instanceof BulletList)) {
          continue;
        }
        for (Node item = block.getFirstChild(); item != null; ) {
          Node nextItem = item.getNext();
          EntryTitle title = extractTitle((ListItem) item);
          if (title != null && !section.isFixes() && FIXES_TITLE.matcher(plainText(title).trim()).matches()) {
            movedFixes.addAll(fixItems((ListItem) item));
            item.unlink();
          }
          item = nextItem;
        }
        if (block.getFirstChild() == null) {
          section.getBlocks().remove(block);
        }
      }
    }

    if (!movedFixes.isEmpty()) {
      if (fixes == null) {
        fixes = new ReleaseNotesVersion.Section(null, true);
        version.getSections().add(fixes);
      }
      BulletList list = new BulletList();
      for (Node fix : movedFixes) {
        list.appendChild(fix);
      }
      fixes.getBlocks().add(list);
    }
    version.getSections().removeIf(ReleaseNotesVersion.Section::isEmpty);
  }

  /**
   * @return the items of a "**Fixes**: …" entry: its nested list items, or the text after the title as one item
   */
  private static List<Node> fixItems(ListItem item) {
    List<Node> result = new ArrayList<>();
    for (Node child = item.getFirstChild(); child != null; child = child.getNext()) {
      if (child instanceof ListBlock) {
        for (Node nested = child.getFirstChild(); nested != null; ) {
          Node next = nested.getNext();
          nested.unlink();
          result.add(nested);
          nested = next;
        }
      }
    }
    if (result.isEmpty()) {
      ListItem text = new ListItem();
      for (Node child = item.getFirstChild(); child != null; ) {
        Node next = child.getNext();
        if (!(child instanceof EntryTitle)) {
          child.unlink();
          text.appendChild(child);
        }
        child = next;
      }
      if (text.getFirstChild() != null) {
        result.add(text);
      }
    }
    for (Node fix : result) {
      extractTitle((ListItem) fix);
    }
    return result;
  }

  /**
   * Moves a leading "**Title**:" of the first paragraph into an {@link EntryTitle} (first child of the item).
   *
   * @return the title, null if the entry has none
   */
  @Nullable
  static EntryTitle extractTitle(ListItem item) {
    if (item.getFirstChild() instanceof EntryTitle existing) {
      return existing;
    }
    if (!(item.getFirstChild() instanceof Paragraph paragraph) || !(paragraph.getFirstChild() instanceof StrongEmphasis strong)) {
      return null;
    }

    Node after = strong.getNext();
    boolean colonInside = strong.getLastChild() instanceof Text last && last.getLiteral().trim().endsWith(":");
    boolean colonAfter = after instanceof Text text && text.getLiteral().startsWith(":");
    boolean titleOnly = after == null && paragraph.getNext() != null;
    if (!colonInside && !colonAfter && !titleOnly) {
      return null;
    }

    if (colonInside) {
      Text last = (Text) strong.getLastChild();
      String literal = last.getLiteral().trim();
      last.setLiteral(literal.substring(0, literal.length() - 1).trim());
    }
    if (colonAfter) {
      Text text = (Text) after;
      String rest = text.getLiteral().substring(1).stripLeading();
      if (rest.isEmpty()) {
        text.unlink();
      }
      else {
        text.setLiteral(rest);
      }
    }
    else if (after instanceof Text text) {
      text.setLiteral(text.getLiteral().stripLeading());
    }

    EntryTitle title = new EntryTitle();
    for (Node child = strong.getFirstChild(); child != null; ) {
      Node next = child.getNext();
      title.appendChild(child);
      child = next;
    }
    strong.unlink();

    // drop line breaks at the start of the remaining text
    while (paragraph.getFirstChild() instanceof SoftLineBreak || paragraph.getFirstChild() instanceof HardLineBreak) {
      paragraph.getFirstChild().unlink();
    }
    if (paragraph.getFirstChild() == null) {
      paragraph.unlink();
    }
    item.prependChild(title);
    return title;
  }

  /**
   * @return the text of a node without formatting
   */
  public static String plainText(Node node) {
    StringBuilder builder = new StringBuilder();
    appendText(node, builder);
    return builder.toString();
  }

  private static void appendText(Node node, StringBuilder builder) {
    if (node instanceof Text text) {
      builder.append(text.getLiteral());
    }
    else if (node instanceof Code code) {
      builder.append(code.getLiteral());
    }
    else if (node instanceof SoftLineBreak || node instanceof HardLineBreak) {
      builder.append(' ');
    }
    for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
      appendText(child, builder);
    }
  }
}
