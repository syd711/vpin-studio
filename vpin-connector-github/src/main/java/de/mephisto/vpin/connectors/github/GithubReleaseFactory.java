package de.mephisto.vpin.connectors.github;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.*;

/**
 * Reads the releases from the HTML release page of a GitHub repository.
 * <p>
 * The release page lists the latest releases (10 at the time of writing) with their release notes, long notes are
 * truncated. The artifacts of a release are only loaded with {@link GithubRelease#loadDetails()}, together with the
 * complete release notes if they are truncated.
 */
public class GithubReleaseFactory {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final String READ_MORE = "Read more";
  private static final String PRE_RELEASE = "Pre-release";

  /**
   * The releases of the release page, without their artifacts: they are loaded on demand with
   * {@link GithubRelease#loadDetails()}.
   *
   * @param allowList  every name part an artifact must contain
   * @param ignoreList artifacts containing one of these name parts are skipped
   */
  public static List<GithubRelease> loadReleases(@NonNull String url, @NonNull List<String> allowList, @NonNull List<String> ignoreList) throws IOException {
    long start = System.currentTimeMillis();
    List<GithubRelease> releases = readReleases(url, false, allowList, ignoreList);
    LOG.info("Loaded {} releases of {}, took {}ms.", releases.size(), url, System.currentTimeMillis() - start);
    return releases;
  }

  /**
   * The releases of the release page. The latest stable release is added if the page only lists newer pre-releases.
   */
  public static List<GithubRelease> loadReleasesWithStable(@NonNull String url, @NonNull List<String> allowList, @NonNull List<String> ignoreList) throws IOException {
    List<GithubRelease> releases = new ArrayList<>(loadReleases(url, allowList, ignoreList));
    if (!releases.isEmpty() && releases.stream().allMatch(GithubRelease::isPreRelease)) {
      try {
        GithubRelease stable = loadLatestStableRelease(url, allowList, ignoreList);
        if (stable != null) {
          releases.add(stable);
        }
      }
      catch (IOException e) {
        LOG.warn("Failed to load the latest stable release of {}: {}", url, e.toString());
      }
    }
    return releases;
  }

  /**
   * The latest release, including its artifacts.
   */
  public static GithubRelease loadRelease(@NonNull String url, @NonNull List<String> allowList, @NonNull List<String> ignoreList) throws IOException {
    List<GithubRelease> githubReleases = readReleases(url, true, allowList, ignoreList);
    if (githubReleases.isEmpty()) {
      return null;
    }
    GithubRelease release = githubReleases.getFirst();
    release.loadDetails();
    return release;
  }

  /**
   * The release GitHub marks as "Latest", which is never a pre-release. The release page may not contain it anymore if
   * there are many newer pre-releases.
   *
   * @return the release without its artifacts, null if there are only pre-releases
   */
  @Nullable
  public static GithubRelease loadLatestStableRelease(@NonNull String url, @NonNull List<String> allowList, @NonNull List<String> ignoreList) throws IOException {
    // redirects to the release
    Connection.Response response = Jsoup.connect(url + "/latest").userAgent("Mozilla").execute();
    String releaseUrl = response.url().toString();
    if (!releaseUrl.contains("/releases/tag/")) {
      return null;
    }
    GithubRelease release = new GithubRelease();
    release.setReleasesUrl(url);
    release.setUrl(releaseUrl);
    release.setTag(releaseUrl.substring(releaseUrl.lastIndexOf('/') + 1));
    Element title = response.parse().selectFirst("h1.d-inline");
    release.setName(title != null && !title.text().isBlank() ? title.text() : release.getTag());
    release.setDetailsLoader(r -> loadDetails(r, allowList, ignoreList, true));
    return release;
  }

  /**
   * Loads the artifacts of the release and its complete release notes, if the release page only had an excerpt.
   */
  static void loadDetails(@NonNull GithubRelease githubRelease, @NonNull List<String> allowList, @NonNull List<String> ignoreList,
                          boolean notesTruncated) throws IOException {
    long start = System.currentTimeMillis();
    String releaseUrl = githubRelease.getUrl();
    try {
      if (notesTruncated) {
        Document bodyDoc = Jsoup.connect(releaseUrl).userAgent("Mozilla").get();
        bodyDoc.outputSettings(new Document.OutputSettings().prettyPrint(false));
        Element markdownBody = bodyDoc.selectFirst("div.markdown-body");
        if (markdownBody != null) {
          githubRelease.setReleaseNotes(formatReleaseNotes(markdownBody));
        }
      }

      String assetsUrl = releaseUrl.replace("/releases/tag/", "/releases/expanded_assets/");
      Document doc = Jsoup.connect(assetsUrl).userAgent("Mozilla").get();

      List<ReleaseArtifact> artifacts = new ArrayList<>();
      for (Element e : doc.select("a")) {
        String artifactUrl = "https://github.com" + e.attr("href");
        if (artifactUrl.contains("releases/download") && isAccepted(e.text(), allowList, ignoreList)) {
          ReleaseArtifact artifact = new ReleaseArtifact(githubRelease);
          artifact.setName(e.text());
          artifact.setUrl(artifactUrl);
          artifacts.add(artifact);
          LOG.debug("Added release artifact: {} ({})", e.text(), artifactUrl);
        }
      }
      githubRelease.setArtifacts(artifacts);

      if (artifacts.isEmpty()) {
        LOG.info("No release artifacts found for {}", releaseUrl);
      }
      LOG.info("Loaded release details of {}, took {}ms.", releaseUrl, System.currentTimeMillis() - start);
    }
    catch (IOException e) {
      LOG.warn("Failed to load release details {}: {}", releaseUrl, e.toString());
      throw e;
    }
  }

  static boolean isAccepted(@NonNull String artifactName, @NonNull List<String> allowList, @NonNull List<String> ignoreList) {
    for (String s : allowList) {
      if (!artifactName.contains(s)) {
        return false;
      }
    }
    for (String s : ignoreList) {
      if (artifactName.contains(s)) {
        return false;
      }
    }
    return true;
  }

  private static List<GithubRelease> readReleases(String url, boolean latestOnly, List<String> allowList, List<String> ignoreList) throws IOException {
    try {
      Document doc = Jsoup
          .connect(url)
          .userAgent("Mozilla")
          .get();
      List<GithubRelease> result = parseReleases(doc, url, latestOnly, allowList, ignoreList);
      if (result.isEmpty()) {
        LOG.info("No releases found for {}", url);
      }
      return result;
    }
    catch (IOException e) {
      // rethrown, the caller decides how to report it (e.g. offline is not worth a stack trace)
      LOG.warn("Failed to load release page {}: {}", url, e.toString());
      throw e;
    }
  }

  /**
   * Every release of the release page is a section with the title link and the (possibly truncated) release notes.
   */
  static List<GithubRelease> parseReleases(@NonNull Document doc, @NonNull String url, boolean latestOnly,
                                           @NonNull List<String> allowList, @NonNull List<String> ignoreList) {
    doc.outputSettings(new Document.OutputSettings().prettyPrint(false));//makes html() preserve linebreaks and spacing

    List<GithubRelease> result = new ArrayList<>();
    Set<String> urls = new HashSet<>();
    for (Element section : doc.select("section")) {
      Elements titleLinks = section.select("a.Link--primary");
      // the sections of a release are nested, the innermost one with a single title belongs to the release
      if (titleLinks.size() != 1 || !section.select("section").stream().skip(1).toList().isEmpty()) {
        continue;
      }
      Element titleLink = titleLinks.first();
      GithubRelease release = createRelease(url, titleLink);
      if (release == null || !urls.add(release.getUrl())) {
        continue;
      }

      Element markdownBody = section.selectFirst("div.markdown-body");
      if (markdownBody != null) {
        release.setReleaseNotes(formatReleaseNotes(markdownBody));
      }
      String href = titleLink.attr("href");
      boolean truncated = section.select("a").stream()
          .anyMatch(a -> a != titleLink && href.equals(a.attr("href")) && READ_MORE.equalsIgnoreCase(a.text().trim()));
      release.setDetailsLoader(r -> loadDetails(r, allowList, ignoreList, truncated));
      release.setPreRelease(section.select("span.Label").stream().anyMatch(l -> PRE_RELEASE.equalsIgnoreCase(l.text().trim())));

      result.add(release);
      if (latestOnly) {
        return result;
      }
    }

    if (result.isEmpty()) {
      // fallback if the page layout changed: the title links only, the release notes are read from the release
      for (Element titleLink : doc.select("a.Link--primary")) {
        GithubRelease release = createRelease(url, titleLink);
        if (release == null || !urls.add(release.getUrl())) {
          continue;
        }
        release.setDetailsLoader(r -> loadDetails(r, allowList, ignoreList, true));
        result.add(release);
        if (latestOnly) {
          break;
        }
      }
    }
    return result;
  }

  private static GithubRelease createRelease(String url, Element titleLink) {
    String href = titleLink.attr("href");
    if (!href.contains("/releases/tag/")) {
      return null;
    }
    String[] split = href.split("/");

    GithubRelease release = new GithubRelease();
    release.setName(titleLink.text());
    release.setReleasesUrl(url);
    release.setUrl("https://github.com" + href);
    release.setTag(split[split.length - 1]);
    LOG.debug("Resolved release entry: {} ({})", release.getName(), release.getUrl());
    return release;
  }

  private static String formatReleaseNotes(Element markdownBody) {
    // modifies the element, the document is not used afterwards
    Element body = markdownBody;
    body.select("br").append("\\n");
    body.select("li").prepend("- ");
    body.select("p").prepend("\\n\\n");
    String s = body.html().replaceAll("\\\\n", "\n");
    return Jsoup.clean(s, "", Safelist.none(), new Document.OutputSettings().prettyPrint(false));
  }
}
