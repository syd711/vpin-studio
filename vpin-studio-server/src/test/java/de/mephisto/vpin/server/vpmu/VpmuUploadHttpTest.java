package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.RestClient;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.vpmu.VpmuServiceClient;
import de.mephisto.vpin.restclient.vpmu.VpmuUpload;
import de.mephisto.vpin.server.games.GameService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.servlet.autoconfigure.MultipartAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.error.ErrorMvcAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Uploads between the real client and the resource, without the rest of the server.
 */
@ActiveProfiles("vpmu-upload-test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"server.debug.enabled=false", "spring.web.error.include-message=always"},
    classes = {VpmuResource.class, VpmuUploadHttpTest.Config.class})
@ImportAutoConfiguration({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class, WebMvcAutoConfiguration.class,
    MultipartAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class, ErrorMvcAutoConfiguration.class})
public class VpmuUploadHttpTest {

  @TempDir
  static Path tempDir;

  @Profile("vpmu-upload-test")
  static class Config {
    @Bean
    VpmuUploads vpmuUploads() {
      return new VpmuUploads(tempDir.resolve("uploads").toFile());
    }
  }

  @Value("${local.server.port}")
  private int port;

  @Autowired
  private VpmuUploads uploads;

  @MockitoBean
  private VpmuService vpmuService;

  @MockitoBean
  private GameService gameService;

  private VpmuServiceClient client;

  @BeforeEach
  void setUp() {
    VPinStudioClient studioClient = Mockito.mock(VPinStudioClient.class);
    Mockito.when(studioClient.getRestClient()).thenReturn(RestClient.createInstance("localhost", port));
    client = new VpmuServiceClient(studioClient);
  }

  private static Path createFile(String name, int size) throws IOException {
    byte[] data = new byte[size];
    new Random(1).nextBytes(data);
    return Files.write(tempDir.resolve(name), data);
  }

  private static void assertNoUploads() throws InterruptedException {
    File folder = tempDir.resolve("uploads").toFile();
    // the server notices a closed connection a bit later
    for (int i = 0; i < 100 && folder.list() != null && folder.list().length > 0; i++) {
      Thread.sleep(50);
    }
    assertThat(folder.list()).isNullOrEmpty();
  }

  @Test
  void uploadsWithProgress() throws Exception {
    Path file = createFile("image 1+2 & ü.iso.zip", 20_000_000);
    List<Double> progress = new CopyOnWriteArrayList<>();
    VpmuUpload upload = client.upload(file.toFile(), progress::add);

    File uploaded = uploads.getFile(upload.getId());
    assertThat(uploaded).hasName("image 1+2 & ü.iso.zip");
    assertThat(uploaded.toPath()).hasSameBinaryContentAs(file);
    assertThat(progress).isSorted().hasSizeGreaterThan(50).last().isEqualTo(1d);

    client.deleteUpload(upload.getId());
    assertThat(uploads.getFile(upload.getId())).isNull();
    assertNoUploads();
  }

  @Test
  void deletesCancelledUploads() throws Exception {
    Path file = createFile("cancelled.iso", 50_000_000);
    assertThatThrownBy(() -> client.upload(file.toFile(), percent -> {
      if (percent > 0.5) {
        throw new CancellationException();
      }
    })).isInstanceOf(Exception.class);
    assertNoUploads();
  }

  @Test
  void refusesIncompleteAndEmptyFiles() throws Exception {
    assertThatThrownBy(() -> uploads.save("a.iso", 10, new ByteArrayInputStream(new byte[5]))).isInstanceOf(IOException.class);
    Path empty = createFile("empty.iso", 0);
    // the message of the server
    assertThatThrownBy(() -> client.upload(empty.toFile(), percent -> {
    })).hasMessageContaining("empty.iso");
    assertNoUploads();
  }

  @Test
  void checksIdsAndNames() throws Exception {
    Path other = Files.createDirectories(tempDir.resolve("other"));
    Files.writeString(other.resolve("file.txt"), "content");
    for (String id : new String[]{"../other", "..", "", "."}) {
      assertThat(uploads.getFile(id)).isNull();
      uploads.delete(id);
    }
    assertThat(other.resolve("file.txt")).exists();

    assertThat(VpmuUploads.toFileName("..\\..\\a.iso")).isEqualTo("a.iso");
    assertThat(VpmuUploads.toFileName("/tmp/a:b.iso. ")).isEqualTo("a_b.iso");
    assertThat(VpmuUploads.toFileName("..")).isEmpty();
  }
}
