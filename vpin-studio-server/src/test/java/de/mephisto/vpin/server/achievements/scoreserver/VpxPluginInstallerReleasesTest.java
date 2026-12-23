package de.mephisto.vpin.server.achievements.scoreserver;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxPluginInstallerReleasesTest {

  /**
   * Serves the GitHub release list from the given pages, records the requested URLs.
   */
  private static class StubInstaller extends VpxPluginInstaller {
    final List<String> requests = new ArrayList<>();
    Function<Integer, String> pages;

    StubInstaller(Function<Integer, String> pages) {
      this.pages = pages;
    }

    @Override
    byte[] get(String url) throws Exception {
      requests.add(url);
      int page = Integer.parseInt(url.replaceAll(".*[?&]page=(\\d+).*", "$1"));
      String json = pages.apply(page);
      if (json == null) {
        throw new IOException("HTTP 503 for " + url);
      }
      return json.getBytes(StandardCharsets.UTF_8);
    }
  }

  private static String release(String tag, String published) {
    return "{\"tag_name\":\"" + tag + "\",\"draft\":false,\"published_at\":\"" + published + "\",\"assets\":[]}";
  }

  /**
   * One page of n releases, the regular ones named "5.x.n", plus the given plugin releases.
   */
  private static String page(int regular, String... pluginReleases) {
    List<String> items = new ArrayList<>(List.of(pluginReleases));
    for (int i = 0; i < regular; i++) {
      items.add(release("5.7." + i, "2026-10-01T00:00:00Z"));
    }
    return "[" + String.join(",", items) + "]";
  }

  private static List<String> tags(List<JsonNode> releases) {
    return releases.stream().map(r -> r.path("tag_name").asString("")).toList();
  }

  @Test
  public void readsAllPagesUntilAShortOne() {
    Map<Integer, String> pages = Map.of(
        1, page(VpxPluginInstaller.RELEASES_PER_PAGE - 1, release("vpx-plugins-10.8.1-aaa-r3", "2026-11-01T00:00:00Z")),
        2, page(VpxPluginInstaller.RELEASES_PER_PAGE - 1, release("vpx-plugins-10.8.1-bbb-r1", "2026-03-01T00:00:00Z")),
        3, page(2, release("vpx-plugins-10.8.0-ccc-r7", "2026-05-01T00:00:00Z")));
    StubInstaller installer = new StubInstaller(pages::get);

    List<JsonNode> releases = installer.releases(true);

    // the build on the third page is found, the list is sorted by publication date
    assertThat(tags(releases)).containsExactly("vpx-plugins-10.8.1-aaa-r3", "vpx-plugins-10.8.0-ccc-r7", "vpx-plugins-10.8.1-bbb-r1");
    assertThat(installer.requests).hasSize(3);
    assertThat(installer.requests.get(0)).contains("per_page=" + VpxPluginInstaller.RELEASES_PER_PAGE).contains("page=1");
  }

  @Test
  public void stopsAtAnEmptyPage() {
    StubInstaller installer = new StubInstaller(p -> p == 1 ? page(VpxPluginInstaller.RELEASES_PER_PAGE) : "[]");
    assertThat(installer.releases(true)).isEmpty();
    assertThat(installer.requests).hasSize(2);
  }

  @Test
  public void cachesTheListUntilARefresh() {
    StubInstaller installer = new StubInstaller(p -> page(1, release("vpx-plugins-10.8.1-aaa-r3", "2026-11-01T00:00:00Z")));

    assertThat(installer.releases(false)).hasSize(1);
    assertThat(installer.releases(false)).hasSize(1);
    assertThat(installer.requests).hasSize(1);

    assertThat(installer.releases(true)).hasSize(1);
    assertThat(installer.requests).hasSize(2);
  }

  @Test
  public void keepsTheLastListWhenGitHubFails() {
    StubInstaller installer = new StubInstaller(p -> page(1, release("vpx-plugins-10.8.1-aaa-r3", "2026-11-01T00:00:00Z")));
    assertThat(installer.releases(true)).hasSize(1);

    installer.pages = p -> null;
    assertThat(tags(installer.releases(true))).containsExactly("vpx-plugins-10.8.1-aaa-r3");
    // the failed request is not repeated on the next (periodic) check
    assertThat(installer.releases(false)).hasSize(1);
    assertThat(installer.requests).hasSize(2);
  }

  @Test
  public void noListWhenGitHubIsNeverReachable() {
    StubInstaller installer = new StubInstaller(p -> null);
    assertThat(installer.releases(false)).isEmpty();
    assertThat(installer.releases(false)).isEmpty();
    assertThat(installer.requests).hasSize(1);
  }

  /**
   * The 10.9.0 releases of December 2026: 7328 was built again after 7447.
   */
  private static VpxPluginInstaller pluginBuilds() {
    Map<String, String> builds = Map.of("r7", "7267", "r8", "7328", "r9", "7442", "r10", "7447", "r11", "7328");
    List<String> items = new ArrayList<>();
    builds.forEach((run, build) -> items.add("{\"tag_name\":\"vpx-plugins-10.9.0-" + run + "\",\"draft\":false,"
        + "\"published_at\":\"2026-12-" + (10 + Integer.parseInt(run.substring(1))) + "T00:00:00Z\","
        + "\"assets\":[{\"name\":\"vpx-plugins-manifest.json\",\"browser_download_url\":\"manifest:" + run + "\"}]}"));
    return new VpxPluginInstaller() {
      @Override
      byte[] get(String url) {
        String json = url.startsWith("manifest:")
            ? "{\"vpx_version\":\"10.9.0\",\"vpx_build\":\"" + builds.get(url.substring("manifest:".length())) + "\"}"
            : "[" + String.join(",", items) + "]";
        return json.getBytes(StandardCharsets.UTF_8);
      }
    };
  }

  private static String selectedTag(String vpxVersion) {
    return pluginBuilds().findRelease(vpxVersion, true).release().path("tag_name").asString("");
  }

  @Test
  public void selectsTheHighestCompatibleVpxBuild() {
    assertThat(selectedTag("10.9.0.7267")).isEqualTo("vpx-plugins-10.9.0-r7");
    assertThat(selectedTag("10.9.0.7441")).isEqualTo("vpx-plugins-10.9.0-r11");
    assertThat(selectedTag("10.9.0.7442")).isEqualTo("vpx-plugins-10.9.0-r9");
    assertThat(selectedTag("10.9.0.7447")).isEqualTo("vpx-plugins-10.9.0-r10");
    assertThat(selectedTag("10.9.0.7468")).isEqualTo("vpx-plugins-10.9.0-r10");
  }

  @Test
  public void selectsTheNewestReleaseOfTheSameVpxBuild() {
    assertThat(selectedTag("10.9.0.7328")).isEqualTo("vpx-plugins-10.9.0-r11");
  }

  @Test
  public void selectsNoReleaseForAnOlderVpx() {
    VpxPluginInstaller.ReleaseMatch match = pluginBuilds().findRelease("10.9.0.7000", true);
    assertThat(match.release()).isNull();
    assertThat(match.newestOther()).isEqualTo("10.9.0.7328");
  }
}
