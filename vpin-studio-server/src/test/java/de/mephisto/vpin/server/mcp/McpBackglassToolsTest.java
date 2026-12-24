package de.mephisto.vpin.server.mcp;

import com.sun.net.httpserver.HttpServer;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.server.directb2s.DirectB2SResource;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class McpBackglassToolsTest {

  @Mock
  private BackglassService backglassService;

  @Mock
  private GameService gameService;

  @Mock
  private GameLifecycleService gameLifecycleService;

  @Mock
  private DirectB2SResource directB2SResource;

  @Mock
  private JobService jobService;

  @InjectMocks
  private McpBackglassTools tools;

  private final Game game = mock(Game.class);
  private final DirectB2STableSettings tableSettings = new DirectB2STableSettings();
  private final DirectB2ServerSettings serverSettings = new DirectB2ServerSettings();
  private HttpServer server;

  @BeforeEach
  void setUp() throws Exception {
    when(game.getId()).thenReturn(7);
    when(game.getGameDisplayName()).thenReturn("Jaws");
    when(gameService.getGame(7)).thenReturn(game);
    tableSettings.setRom("jaws");
    when(backglassService.getTableSettings(game)).thenReturn(tableSettings);
    when(backglassService.getServerSettings()).thenReturn(serverSettings);
    when(backglassService.saveServerSettings(any())).thenAnswer(i -> i.getArgument(0));
  }

  @AfterEach
  void stopServer() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void installsABackglassFromAUrlInABackgroundJob() throws Exception {
    String base = serve("application/octet-stream", "b2s-data");
    AtomicReference<String> imported = new AtomicReference<>();
    AtomicReference<File> tempFile = new AtomicReference<>();
    doAnswer(i -> {
      UploadDescriptor d = i.getArgument(0);
      tempFile.set(new File(d.getTempFilename()));
      imported.set(Files.readString(tempFile.get().toPath()));
      return null;
    }).when(directB2SResource).importDirectB2s(any());

    @SuppressWarnings("unchecked")
    Map<String, Object> result = (Map<String, Object>) call("install_backglass",
        Map.of("id", 7, "url", base + "/files/Jaws%20(Stern).directb2s", "mode", "ADD_VERSION"));

    JobDescriptor job = offeredJob();
    assertThat(result).containsEntry("jobId", job.getUuid());
    assertThat(job.getJobType()).isEqualTo(JobType.DIRECTB2S_INSTALL);
    assertThat(job.getGameId()).isEqualTo(7);
    assertThat(job.isCancelable()).isTrue();
    verify(directB2SResource, never()).importDirectB2s(any());

    job.getJob().execute(job);

    ArgumentCaptor<UploadDescriptor> descriptor = ArgumentCaptor.forClass(UploadDescriptor.class);
    verify(directB2SResource).importDirectB2s(descriptor.capture());
    assertThat(descriptor.getValue().getGameId()).isEqualTo(7);
    assertThat(descriptor.getValue().getUploadType()).isEqualTo(UploadType.uploadAndAppend);
    assertThat(descriptor.getValue().getOriginalUploadFileName()).isEqualTo("Jaws (Stern).directb2s");
    assertThat(imported.get()).isEqualTo("b2s-data");
    assertThat(tempFile.get()).doesNotExist();
    assertThat(job.getError()).isNull();
    assertThat(job.getProgress()).isEqualTo(1);
    assertThat(job.getStatus()).contains("Jaws (Stern).directb2s");
  }

  @Test
  void jobReportsWebPagesAndOtherFilesAsError() throws Exception {
    String html = serve("text/html; charset=utf-8", "<html>login</html>");
    call("install_backglass", Map.of("id", 7, "url", html + "/jaws.directb2s"));
    JobDescriptor job = offeredJob();
    job.getJob().execute(job);
    assertThat(job.getError()).contains("web page");
    assertThat(job.isFinished()).isTrue();
    server.stop(0);

    clearInvocations(jobService);
    String other = serve("application/octet-stream", "data");
    call("install_backglass", Map.of("id", 7, "url", other + "/jaws.vpx"));
    job = offeredJob();
    job.getJob().execute(job);
    assertThat(job.getError()).contains("neither a backglass");
    verify(directB2SResource, never()).importDirectB2s(any());
  }

  @Test
  void cancelledJobInstallsNothing() throws Exception {
    String base = serve("application/octet-stream", "b2s-data");
    call("install_backglass", Map.of("id", 7, "url", base + "/jaws.directb2s"));
    JobDescriptor job = offeredJob();
    job.setCancelled(true);
    job.getJob().execute(job);
    assertThat(job.getError()).isNull();
    verify(directB2SResource, never()).importDirectB2s(any());
  }

  @Test
  void invalidArgumentsStartNoJob() {
    assertThatThrownBy(() -> call("install_backglass", Map.of("id", 7, "url", "file:///c:/jaws.directb2s")))
        .isInstanceOf(McpToolException.class).hasMessageContaining("http");
    assertThatThrownBy(() -> call("install_backglass", Map.of("id", 7, "url", "https://example.com/a.directb2s", "mode", "MERGE")))
        .isInstanceOf(McpToolException.class).hasMessageContaining("ADD_VERSION");
    verify(jobService, never()).offer(any());
  }

  private JobDescriptor offeredJob() {
    ArgumentCaptor<JobDescriptor> job = ArgumentCaptor.forClass(JobDescriptor.class);
    verify(jobService).offer(job.capture());
    return job.getValue();
  }

  @Test
  void readsTableSettingsWithReadableValues() {
    tableSettings.setHideGrill(1);
    tableSettings.setStartAsEXE(2);
    @SuppressWarnings("unchecked")
    Map<String, Object> result = (Map<String, Object>) call("get_backglass_settings", Map.of("id", 7));
    assertThat(result).containsEntry("rom", "jaws").containsEntry("hideGrill", "HIDDEN")
        .containsEntry("startAsExe", "SERVER_DEFAULT").containsEntry("ledType", "STANDARD");
  }

  @Test
  void updatesACopyOfTheTableSettings() throws Exception {
    call("update_backglass_settings", Map.of("id", 7, "hideGrill", "visible", "hideB2SDMD", true, "lampsSkipFrames", 5, "glowing", "HIGH"));

    ArgumentCaptor<DirectB2STableSettings> saved = ArgumentCaptor.forClass(DirectB2STableSettings.class);
    verify(backglassService).saveTableSettings(eq(game), saved.capture());
    assertThat(saved.getValue()).isNotSameAs(tableSettings);
    assertThat(saved.getValue().getRom()).isEqualTo("jaws");
    assertThat(saved.getValue().getHideGrill()).isZero();
    assertThat(saved.getValue().isHideB2SDMD()).isTrue();
    assertThat(saved.getValue().getLampsSkipFrames()).isEqualTo(5);
    assertThat(saved.getValue().getGlowIndex()).isEqualTo(3);
    assertThat(tableSettings.isHideB2SDMD()).isFalse();
    verify(gameLifecycleService).notifyGameAssetsChanged(eq(7), any(), any());
  }

  @Test
  void theB2SPluginOnlySupportsSomeTableSettings() throws Exception {
    tableSettings.setPluginUsed(true);
    assertThatThrownBy(() -> call("update_backglass_settings", Map.of("id", 7, "hideB2SDMD", true)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("hideB2SDMD");
    verify(backglassService, never()).saveTableSettings(any(), any());

    call("update_backglass_settings", Map.of("id", 7, "dualMode", "FANTASY"));
    verify(backglassService).saveTableSettings(eq(game), any());
  }

  @Test
  void rejectsInvalidTableSettings() throws Exception {
    assertThatThrownBy(() -> call("update_backglass_settings", Map.of("id", 7, "hideGrill", "MAYBE")))
        .isInstanceOf(McpToolException.class).hasMessageContaining("VISIBLE");
    assertThatThrownBy(() -> call("update_backglass_settings", Map.of("id", 7, "lampsSkipFrames", 500)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("between 0 and 100");
    assertThatThrownBy(() -> call("update_backglass_settings", Map.of("id", 7)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("Nothing to update");
    verify(backglassService, never()).saveTableSettings(any(), any());
  }

  @Test
  void tablesWithoutRomHaveNoSettings() {
    when(backglassService.getTableSettings(game)).thenReturn(null);
    assertThatThrownBy(() -> call("get_backglass_settings", Map.of("id", 7)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("no ROM");
  }

  @Test
  void updatesServerSettings() throws Exception {
    @SuppressWarnings("unchecked")
    Map<String, Object> result = (Map<String, Object>) call("update_backglass_server_settings",
        Map.of("pluginsOn", true, "defaultStartMode", "STANDARD", "hideGrill", true));
    verify(backglassService).saveServerSettings(serverSettings);
    assertThat(serverSettings.isPluginsOn()).isTrue();
    assertThat(serverSettings.getDefaultStartMode()).isEqualTo(1);
    assertThat(result).containsEntry("hideGrill", true).containsEntry("defaultStartMode", "STANDARD");
  }

  @Test
  void settingsChangesNeedTheWriteMode() {
    assertThat(tool("get_backglass_settings").readOnly()).isTrue();
    assertThat(tool("update_backglass_settings").readOnly()).isFalse();
    assertThat(tool("update_backglass_server_settings").readOnly()).isFalse();
  }

  /**
   * @return the base URL of a local server answering every request with the given content
   */
  private String serve(String contentType, String body) throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", contentType);
      exchange.sendResponseHeaders(200, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    });
    server.start();
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  private Object call(String name, Map<String, Object> args) {
    return tool(name).handler().apply(new McpArguments(args));
  }

  private McpTool tool(String name) {
    return tools.getTools().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
  }
}
