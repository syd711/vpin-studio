package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.RestClient;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.games.GamesServiceClient;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.util.InstallProgressListener;
import de.mephisto.vpin.restclient.util.UnzipChangeListener;
import de.mephisto.vpin.restclient.util.ZipUtil;
import de.mephisto.vpin.server.security.WebConfig;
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
import org.springframework.context.annotation.Profile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Upload and unpack progress between the real client and the interceptor, without the rest of the server.
 */
@ActiveProfiles("unpack-progress-test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.debug.enabled=false",
    classes = {WebConfig.class, UnpackProgressInterceptor.class, UnpackProgressResource.class, UnpackProgressHttpTest.SlowInstaller.class})
@ImportAutoConfiguration({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class, WebMvcAutoConfiguration.class,
    MultipartAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class})
public class UnpackProgressHttpTest {

  @Value("${local.server.port}")
  private int port;

  @Autowired
  private UnpackProgressInterceptor interceptor;

  @TempDir
  File folder;

  private final List<Double> upload = new CopyOnWriteArrayList<>();
  private final List<Double> install = new CopyOnWriteArrayList<>();
  private final InstallProgressListener listener = new InstallProgressListener() {
    @Override
    public void process(double percent) {
      upload.add(percent);
    }

    @Override
    public void installing(double percent) {
      install.add(percent);
    }
  };

  private GamesServiceClient client;
  private File archive;

  @BeforeEach
  void setUp() throws Exception {
    VPinStudioClient studioClient = Mockito.mock(VPinStudioClient.class);
    Mockito.when(studioClient.getRestClient()).thenReturn(RestClient.createInstance("localhost", port));
    client = new GamesServiceClient(studioClient);

    archive = new File(folder, "test.zip");
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      for (int i = 0; i < 4; i++) {
        out.putNextEntry(new ZipEntry("file" + i));
        out.write(new byte[100_000]);
        out.closeEntry();
      }
    }
  }

  @Test
  void showsUnpackProgressAfterTheUpload() {
    client.uploadTable(archive, UploadType.uploadAndImport, 1, 1, listener);

    assertEquals(1, upload.getLast());
    assertProgress();
  }

  @Test
  void showsUnpackProgressOfProcessing() throws Exception {
    UploadDescriptor descriptor = new UploadDescriptor();
    descriptor.setTempFilename(archive.getAbsolutePath());
    client.proccessTableUpload(descriptor, listener);

    assertProgress();
  }

  private void assertProgress() {
    assertTrue(install.stream().anyMatch(p -> p > 0 && p < 1), "Progress was " + install);
    assertEquals(install.stream().sorted().toList(), install);
    assertNull(interceptor.getProgress("unknown"));
  }

  @Profile("unpack-progress-test")
  @RestController
  static class SlowInstaller {
    @PostMapping("/api/v1/games/upload")
    public UploadDescriptor upload(@RequestParam("file") MultipartFile file) throws Exception {
      File temp = File.createTempFile("upload", ".zip");
      file.transferTo(temp);
      unpack(temp);
      Files.delete(temp.toPath());
      return new UploadDescriptor();
    }

    @PostMapping("/api/v1/games/process")
    public UploadDescriptor process(@RequestBody UploadDescriptor descriptor) throws Exception {
      unpack(new File(descriptor.getTempFilename()));
      return descriptor;
    }

    private void unpack(File archive) throws Exception {
      ZipUtil.unzip(archive, Files.createTempDirectory("unpacked").toFile(), new UnzipChangeListener() {
        @Override
        public boolean unzipping(String name, int index, int total) {
          try {
            Thread.sleep(400);
          }
          catch (InterruptedException e) {
            return false;
          }
          return true;
        }

        @Override
        public void onError(String error) {
        }
      });
    }
  }
}
