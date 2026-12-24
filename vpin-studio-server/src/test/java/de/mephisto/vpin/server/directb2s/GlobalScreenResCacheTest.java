package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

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

  @Test
  void saveKeepsCommentsPercentagesAndEncoding() throws IOException {
    SystemService systemService = mock(SystemService.class);
    MonitorInfo monitor = new MonitorInfo();
    monitor.setId(2);
    monitor.setWidth(1920);
    monitor.setHeight(1080);
    when(systemService.getMonitorInfos()).thenReturn(List.of(monitor));
    ReflectionTestUtils.setField(service, "systemService", systemService);

    String text = "# V2.0\r\n# Gr\u00f6\u00dfe\r\n1920\r\n1080\r\n100%\r\n100%\r\n2\r\n0\r\n0\r\n512\r\n# DMD\r\n128\r\n100\r\n800\r\n0\r\n";
    Files.writeString(res.toPath(), text, StandardCharsets.ISO_8859_1);

    DirectB2sScreenRes values = service.getGlobalScreenRes();
    assertThat(values.getBackglassWidth()).isEqualTo(1920);
    service.saveGlobalScreenRes(values);
    assertThat(new File(tmp, "ScreenRes.txt.studio.bak")).doesNotExist();

    values.setBackglassWidth(1280);
    values.setDmdHeight(256);
    service.saveGlobalScreenRes(values);
    assertThat(Files.readString(res.toPath(), StandardCharsets.ISO_8859_1))
        .isEqualTo(text.replaceFirst("100%", "1280").replace("128\r\n100", "256\r\n100"));
    assertThat(Files.readString(new File(tmp, "ScreenRes.txt.studio.bak").toPath(), StandardCharsets.ISO_8859_1)).isEqualTo(text);
    assertThat(service.getGlobalScreenRes().getDmdHeight()).isEqualTo(256);
    assertThat(new File(tmp, "ScreenRes.txt.tmp")).doesNotExist();
  }
}
