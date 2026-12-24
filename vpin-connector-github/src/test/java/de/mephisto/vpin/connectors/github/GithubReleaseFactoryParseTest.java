package de.mephisto.vpin.connectors.github;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Parses an excerpt of the GitHub release page, without network access.
 */
public class GithubReleaseFactoryParseTest {

  private static final String URL = "https://github.com/vpinball/pinmame/releases";

  private static final String PAGE = """
      <html><body>
      <section aria-labelledby="hd-releases">
        <section id="release-v3.7.0-1262-22e78fd">
          <h2 class="sr-only">PinMAME 3.7 RC1</h2>
          <span><a href="/vpinball/pinmame/releases/tag/v3.7.0-1262-22e78fd" class="Link--primary Link">PinMAME 3.7 RC1</a></span>
          <span class="Label Label--warning Label--large">Pre-release</span>
          <div class="markdown-body my-3"><p>First line<br>second line</p><ul><li>fix one</li></ul></div>
          <div class="Box-footer"><a href="/vpinball/pinmame/releases/expanded_assets/v3.7.0-1262-22e78fd">assets</a></div>
        </section>
        <section id="release-v3.7.0-477-6589fc5">
          <span><a href="/vpinball/pinmame/releases/tag/v3.7.0-477-6589fc5" class="Link--primary Link">PinMAME 3.7 beta</a></span>
        </section>
        <section id="release-v3.6.0-1227-ecd032e">
          <span><a href="/vpinball/pinmame/releases/tag/v3.6.0-1227-ecd032e" class="Link--primary Link">PinMAME 3.6</a></span>
          <div class="markdown-body my-3"><p>Michigan ...</p></div>
          <a href="/vpinball/pinmame/releases/tag/v3.6.0-1227-ecd032e" class="Link">Read more</a>
        </section>
      </section>
      </body></html>
      """;

  private static List<String> tags(List<GithubRelease> releases) {
    return releases.stream().map(GithubRelease::getTag).toList();
  }

  @Test
  public void parsesReleasesWithNotesFromTheListPage() {
    Document doc = Jsoup.parse(PAGE, URL);
    List<GithubRelease> releases = GithubReleaseFactory.parseReleases(doc, URL, false, List.of(), List.of());

    assertEquals(List.of("v3.7.0-1262-22e78fd", "v3.7.0-477-6589fc5", "v3.6.0-1227-ecd032e"), tags(releases));
    assertEquals(List.of("PinMAME 3.7 RC1", "PinMAME 3.7 beta", "PinMAME 3.6"), releases.stream().map(GithubRelease::getName).toList());

    GithubRelease first = releases.getFirst();
    assertEquals("https://github.com/vpinball/pinmame/releases/tag/v3.7.0-1262-22e78fd", first.getUrl());
    assertEquals(URL, first.getReleasesUrl());
    assertTrue(first.getReleaseNotes().contains("First line\nsecond line"), first.getReleaseNotes());
    assertTrue(first.getReleaseNotes().contains("- fix one"), first.getReleaseNotes());
    assertTrue(first.getArtifacts().isEmpty());
    assertEquals(List.of(true, false, false), releases.stream().map(GithubRelease::isPreRelease).toList());
    assertFalse(first.isDetailsLoaded());

    assertNull(releases.get(1).getReleaseNotes());
    assertTrue(releases.get(2).getReleaseNotes().contains("Michigan ..."));
  }

  @Test
  public void latestOnly() {
    Document doc = Jsoup.parse(PAGE, URL);
    List<GithubRelease> releases = GithubReleaseFactory.parseReleases(doc, URL, true, List.of(), List.of());
    assertEquals(List.of("v3.7.0-1262-22e78fd"), tags(releases));
  }

  @Test
  public void fallsBackToTitleLinksWithoutSections() {
    String page = "<html><body><a href=\"/a/b/releases/tag/1.0\" class=\"Link--primary\">One</a>"
        + "<a href=\"/a/b/releases/tag/0.9\" class=\"Link--primary\">Nine</a></body></html>";
    List<GithubRelease> releases = GithubReleaseFactory.parseReleases(Jsoup.parse(page), URL, false, List.of(), List.of());
    assertEquals(List.of("1.0", "0.9"), tags(releases));
  }

  @Test
  public void artifactFilter() {
    assertTrue(GithubReleaseFactory.isAccepted("VPinMAME-win-x64.zip", List.of("win-", "VPinMAME"), List.of("linux")));
    assertFalse(GithubReleaseFactory.isAccepted("PinMAME-linux-x64.zip", List.of("win-"), List.of()));
    assertFalse(GithubReleaseFactory.isAccepted("Source.zip", List.of(), List.of("Source")));
    assertTrue(GithubReleaseFactory.isAccepted("anything.zip", List.of(), List.of()));
  }

  @Test
  public void releasesWithoutLoaderAreLoaded() throws Exception {
    GithubRelease release = new GithubRelease();
    assertTrue(release.isDetailsLoaded());
    release.loadDetails();
  }
}
