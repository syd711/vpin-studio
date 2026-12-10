package de.mephisto.vpin.ui.releasenotes;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The fixtures are excerpts of former RELEASE_NOTES.md versions, one per format the file had.
 */
class ReleaseNotesParserTest {

  private static final ReleaseNotesHtml.Labels LABELS = new ReleaseNotesHtml.Labels("VPin Studio 1.0", "status", "summary",
      false, "Improvements", "Fixes");
  private static final ReleaseNotesHtml.Style STYLE = new ReleaseNotesHtml.Style(14, "#1A1A1A", "#232323", "#2E2E2E",
      "#303030", "#FFFFFF", "#BDBDBD", "#9A9A9A", "#7FB2FF", "#DD9646", "#241D14", "#3D2B17", "#5CC46A", "#161616", "#444444");

  @Test
  void splitsVersionsOfTheCurrentFormat() {
    String md = """
        ## Release Notes 6.0.2

        - **Media Recorder**: Screen previews are paused while recording.
        - **Challenges**: VPin Mania and WOVP challenges sync hourly; use **Reload** for an immediate sync.
        - **Fixes**:
          - Move/copy media when the target emulator has no media folder.
          - Serum `.cROMc` validation for ROM aliases.

        ---

        ## Release Notes 6.0.1

        - **Windows Snap**: The window snaps.

        ---

        ## Release Notes 6.0.0

        ### New Design

        VPin Studio comes with a completely new look.

        - **Revamped UI**: All dialogs have been reworked.

        ### Changes

        - **Logs**: All log files are written into the `logs` subfolder.
        """;

    List<ReleaseNotesVersion> versions = ReleaseNotesParser.parse(md, "6.0.2");

    assertEquals(List.of("6.0.2", "6.0.1", "6.0.0"), map(versions, ReleaseNotesVersion::getVersion));
    ReleaseNotesVersion latest = versions.get(0);
    assertEquals(2, latest.getImprovementCount());
    assertEquals(2, latest.getFixCount());
    assertEquals(List.of(false, true), map(latest.getSections(), ReleaseNotesVersion.Section::isFixes));
    assertEquals("New Design", versions.get(2).getHighlight());
    assertNull(versions.get(1).getHighlight());

    String html = ReleaseNotesHtml.render(latest, LABELS, STYLE);
    assertContains(html, "<div class=\"title\">Media Recorder</div><div class=\"body\"><p>Screen previews are paused while recording.</p>");
    assertContains(html, "use <strong>Reload</strong> for an immediate sync.");
    assertContains(html, "Serum <code>.cROMc</code> validation for ROM aliases.");
    assertContains(html, "<h2>Fixes</h2>");
    assertFalse(html.contains("<strong>Fixes</strong>"));
  }

  @Test
  void fixesEntryWithoutNestedListIsOneFix() {
    String md = """
        ## Release Notes 6.0.2

        - **Logging**: Less logging.
        - **Fixes**: Move/copy media when the target emulator has no media folder, VPin Studio freezing on frontend restart.
        """;

    ReleaseNotesVersion version = ReleaseNotesParser.parse(md, "6.0.2").get(0);

    assertEquals(1, version.getImprovementCount());
    assertEquals(1, version.getFixCount());
    assertContains(ReleaseNotesHtml.render(version, LABELS, STYLE), "<p>Move/copy media when the target emulator has no media folder, VPin Studio freezing on frontend restart.</p>");
  }

  @Test
  void keepsIndentedImagesOfListEntries() {
    // 3.10.0
    String md = """
        ## Release Notes 3.10

        ## Changes

        - **Tables / Remote + In-Game Recording**: The Studio supports remote recording of frontend screens now. More details about this can be found here: https://github.com/syd711/vpin-studio/wiki/Media-Recorder\s

          <img src="https://raw.githubusercontent.com/syd711/vpin-studio/main/documentation/recorder/recorder.png" width="800" />

        - **Tables / Cabinet Monitor**: The Studio supports the screen monitoring of cabinets now.

          <img src="https://raw.githubusercontent.com/syd711/vpin-studio/main/documentation/monitor/monitor-toolbar.png" width="400" />
         \s
          <img src="https://raw.githubusercontent.com/syd711/vpin-studio/main/documentation/monitor/monitor-1.png" width="700" />
         \s
        - **Updates**: The release notes for the next update are now shown before (and after) updating.

        ## Bugfixes

        - **Tables / Uploads**: Improved **cloning** behaviour.

        ## VPin Mania

        - **Tournaments / Tournament Browser**: Fixed remaining time label.
        """;

    List<ReleaseNotesVersion> versions = ReleaseNotesParser.parse(md, "3.10.0");

    assertEquals(1, versions.size());
    ReleaseNotesVersion version = versions.get(0);
    assertEquals("3.10", version.getVersion());
    assertEquals(List.of("Changes", "Bugfixes", "VPin Mania"), map(version.getSections(), ReleaseNotesVersion.Section::getTitle));
    assertEquals(4, version.getImprovementCount());
    assertEquals(1, version.getFixCount());
    assertEquals("VPin Mania", version.getHighlight());

    String html = ReleaseNotesHtml.render(version, LABELS, STYLE);
    assertContains(html, "<div class=\"title\">Tables / Remote + In-Game Recording</div>");
    assertContains(html, "<img src=\"https://raw.githubusercontent.com/syd711/vpin-studio/main/documentation/recorder/recorder.png\" alt=\"\" width=\"800\">");
    assertContains(html, "monitor-toolbar.png");
    assertContains(html, "monitor-1.png");
    assertContains(html, "<a href=\"https://github.com/syd711/vpin-studio/wiki/Media-Recorder\">");
    assertContains(html, "<strong>Tables / Uploads</strong>: Improved <strong>cloning</strong> behaviour.");
  }

  @Test
  void supportsUnnumberedHeadingsAndStandaloneImages() {
    // 2.x
    String md = """
        ## Release Notes

        ### Breaking Change

        The preferences for filtering highscores by initials is gone.

        ### Changes

        - Moved "Analytics" section into "Tables" section tab "Table Statistics".
        - Replaced transient VPS table update notification with a persisted state.

        <img src="https://github.com/syd711/vpin-studio/blob/main/documentation/vps/update-colum.png?raw=true" width="600" />



        ### Bugfixes

        - Fixed drag and drop of media assets ...again.
        """;

    List<ReleaseNotesVersion> versions = ReleaseNotesParser.parse(md, "2.4.0");

    assertEquals(List.of("2.4.0"), map(versions, ReleaseNotesVersion::getVersion));
    String html = ReleaseNotesHtml.render(versions.get(0), LABELS, STYLE);
    assertContains(html, "<div class=\"card prose\"><p>The preferences for filtering highscores by initials is gone.</p></div>");
    assertContains(html, "<div class=\"entry plain\"><span class=\"dot\"></span><div class=\"body\"><p>Moved &quot;Analytics&quot;");
    assertContains(html, "<div class=\"figure\"><img src=\"https://github.com/syd711/vpin-studio/blob/main/documentation/vps/update-colum.png?raw=true\" alt=\"\" width=\"600\"></div>");
    assertContains(html, "<span class=\"check\">");
  }

  @Test
  void supportsShortVersionHeadings() {
    // 2.18.2
    String md = """
        ## 2.18.2
        - Fixed something.

        ## 2.18.1
        - Fixed something else.

        ## Release Notes 2.18.0

        ### Changes

        - **Highscore Matching:** Fixed highscore matching.
        - **ALT Color**
          - **ALT Color** management has been enabled for FX and FX3.

        # Hotfix 2.3.1

        - Fix.
        """;

    List<ReleaseNotesVersion> versions = ReleaseNotesParser.parse(md, "2.18.2");

    assertEquals(List.of("2.18.2", "2.18.1", "2.18.0", "2.3.1"), map(versions, ReleaseNotesVersion::getVersion));
    String html = ReleaseNotesHtml.render(versions.get(2), LABELS, STYLE);
    assertContains(html, "<div class=\"title\">Highscore Matching</div><div class=\"body\"><p>Fixed highscore matching.</p>");
    assertContains(html, "<div class=\"title\">ALT Color</div><div class=\"body\"><ul><li><strong>ALT Color</strong> management");
  }

  @Test
  void escapesRawHtmlExceptImages() {
    String md = """
        ## Release Notes 4.0.0

        - **Backups**: Previous implementations took only the subfolder from **Music/<ROM NAME>** for the backup.
        - **Competitions**: The id has the format **vps://competition/\\<TYPE\\>/\\<ID\\>**.
        - **Script**: <script>alert(1)</script> and <img src="javascript:alert(1)" onerror="alert(2)"> and [link](javascript:alert(3)).
        """;

    String html = ReleaseNotesHtml.render(ReleaseNotesParser.parse(md, "4.0.0").get(0), LABELS, STYLE);

    assertContains(html, "<strong>Music/&lt;ROM NAME&gt;</strong>");
    assertContains(html, "<strong>vps://competition/&lt;TYPE&gt;/&lt;ID&gt;</strong>");
    assertContains(html, "&lt;script&gt;alert(1)&lt;/script&gt;");
    assertFalse(html.contains("javascript:"));
    assertFalse(html.contains("onerror"));
  }

  @Test
  void currentReleaseNotesCanBeRendered() throws Exception {
    Path file = Path.of("../RELEASE_NOTES.md");
    if (!Files.exists(file)) {
      return;
    }
    String md = Files.readString(file, StandardCharsets.UTF_8);

    List<ReleaseNotesVersion> versions = ReleaseNotesParser.parse(md, "0.0.0");

    assertFalse(versions.isEmpty());
    for (ReleaseNotesVersion version : versions) {
      assertTrue(version.getVersion().matches("\\d+\\.\\d+\\.\\d+"));
      assertTrue(version.getImprovementCount() + version.getFixCount() > 0);
      assertContains(ReleaseNotesHtml.render(version, LABELS, STYLE), "<section");
    }
  }

  @Test
  void cssUsesWholePixels() {
    assertTrue(ReleaseNotesHtml.css(new ReleaseNotesHtml.Style(15, "#1A1A1A", "#232323", "#2E2E2E", "#303030", "#FFFFFF",
        "#BDBDBD", "#9A9A9A", "#7FB2FF", "#DD9646", "#241D14", "#3D2B17", "#5CC46A", "#161616", "#444444")).contains("font-size: 13px"), "font-size: 12.9px");
  }

  private static <T, R> List<R> map(List<T> list, Function<T, R> mapper) {
    return list.stream().map(mapper).toList();
  }

  private static void assertContains(String html, String expected) {
    assertTrue(html.contains(expected), () -> "Expected\n" + expected + "\nin\n" + html);
  }
}
