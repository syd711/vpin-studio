package de.mephisto.vpin.ui.releasenotes;

import org.commonmark.node.Node;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The notes of one version of RELEASE_NOTES.md, parsed by {@link ReleaseNotesParser}.
 */
public class ReleaseNotesVersion {

  /**
   * A heading of the notes ("### Changes", "### Achievements") with the blocks below it.
   * The blocks are commonmark nodes; a {@link org.commonmark.node.BulletList} is rendered as entry list.
   */
  public static class Section {
    @Nullable
    private final String title;
    private final boolean fixes;
    private final List<Node> blocks = new ArrayList<>();

    public Section(@Nullable String title, boolean fixes) {
      this.title = title;
      this.fixes = fixes;
    }

    /**
     * @return the heading text, null for the content above the first heading of a version
     */
    @Nullable
    public String getTitle() {
      return title;
    }

    /**
     * @return true for a "Bugfixes" / "Fixes" section, rendered as check list
     */
    public boolean isFixes() {
      return fixes;
    }

    public List<Node> getBlocks() {
      return blocks;
    }

    public boolean isEmpty() {
      return blocks.isEmpty();
    }
  }

  private final String version;
  private final List<Section> sections = new ArrayList<>();

  public ReleaseNotesVersion(String version) {
    this.version = version;
  }

  /**
   * @return the version number ("6.0.2"), or the heading text if it has none
   */
  public String getVersion() {
    return version;
  }

  public List<Section> getSections() {
    return sections;
  }

  /**
   * @return the number of entries of all sections except the fixes
   */
  public int getImprovementCount() {
    return count(false);
  }

  /**
   * @return the number of entries of the fixes sections
   */
  public int getFixCount() {
    return count(true);
  }

  /**
   * @return the first section title that describes the release ("New Design"), null if there is none
   */
  @Nullable
  public String getHighlight() {
    for (Section section : sections) {
      String title = section.getTitle();
      if (title != null && !section.isFixes() && !ReleaseNotesParser.isGenericSectionTitle(title)) {
        return title;
      }
    }
    return null;
  }

  private int count(boolean fixes) {
    int count = 0;
    for (Section section : sections) {
      if (section.isFixes() == fixes) {
        for (Node block : section.getBlocks()) {
          if (block instanceof org.commonmark.node.BulletList) {
            for (Node item = block.getFirstChild(); item != null; item = item.getNext()) {
              count++;
            }
          }
        }
      }
    }
    return count;
  }
}
