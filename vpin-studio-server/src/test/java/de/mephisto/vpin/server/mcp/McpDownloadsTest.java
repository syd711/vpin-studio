package de.mephisto.vpin.server.mcp;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

class McpDownloadsTest {

  @Test
  void fileNameComesFromTheHeaderOrTheUrl() {
    URI uri = URI.create("https://example.com/dl/Jaws%20(Stern).directb2s?x=1");
    assertThat(McpDownloads.fileName(null, uri)).isEqualTo("Jaws (Stern).directb2s");
    assertThat(McpDownloads.fileName("attachment; filename=\"jaws.zip\"", uri)).isEqualTo("jaws.zip");
    assertThat(McpDownloads.fileName("attachment; filename*=UTF-8''Jaws%20B2S.rar", uri)).isEqualTo("Jaws B2S.rar");
    assertThat(McpDownloads.fileName("attachment; filename=\"../../evil.directb2s\"", uri)).isEqualTo("evil.directb2s");
    assertThat(McpDownloads.fileName(null, URI.create("https://example.com/a+b.directb2s"))).isEqualTo("a+b.directb2s");
  }
}
