package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

class GlobalScreenResCacheTest {

  @TempDir
  File tmp;

  private BackglassService service;
  private File res;

  @BeforeEach
  void setUp() {
    service = spy(new BackglassService());
    doReturn(tmp).when(service).getBackglassServerFolder();
    ReflectionTestUtils.setField(service, "screenresTxt", "ScreenRes.txt");
    res = new File(tmp, "ScreenRes.txt");
  }

  private void write(int playfieldWidth, long lastModified) throws IOException {
    Files.writeString(res.toPath(), "# V2.0\n" + playfieldWidth + "\n1080\n1280\n1024\n2\n0\n0\n512\n128\n100\n800\n0\n");
    assertThat(res.setLastModified(lastModified)).isTrue();
  }

  @Test
  void unchangedFileIsReadOnce() throws IOException {
    write(1920, 1_000_000_000L);
    DirectB2sScreenRes first = service.getGlobalScreenRes();
    Object cached = ReflectionTestUtils.getField(service, "cachedGlobalScreenRes");
    DirectB2sScreenRes second = service.getGlobalScreenRes();

    assertThat(cached).isNotNull();
    assertThat(ReflectionTestUtils.getField(service, "cachedGlobalScreenRes")).isSameAs(cached);
    // the parsed result is modified by callers and must not be shared
    assertThat(second).isNotSameAs(first);
    assertThat(second.getPlayfieldWidth()).isEqualTo(1920);
    assertThat(second.getDmdY()).isEqualTo(800);
    assertThat(second.getScreenresFilePath()).isEqualTo(res.getAbsolutePath());
  }

  @Test
  void changedFileIsReadAgain() throws IOException {
    write(1920, 1_000_000_000L);
    assertThat(service.getGlobalScreenRes().getPlayfieldWidth()).isEqualTo(1920);
    write(3840, 1_000_010_000L);
    assertThat(service.getGlobalScreenRes().getPlayfieldWidth()).isEqualTo(3840);
  }
}
