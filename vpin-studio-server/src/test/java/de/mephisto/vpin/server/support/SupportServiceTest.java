package de.mephisto.vpin.server.support;

import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameValidationService;
import de.mephisto.vpin.server.mcp.McpSettingsTools;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class SupportServiceTest {
  @Mock
  private SystemService systemService;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private FrontendService frontendService;
  @Mock
  private EmulatorService emulatorService;
  @Mock
  private GameService gameService;
  @Mock
  private GameValidationService gameValidationService;
  @Mock
  private VpxSettingsService vpxSettingsService;
  @Mock
  private McpSettingsTools settingsTools;
  @InjectMocks
  private SupportService supportService;

  @TempDir
  private Path folder;

  @Test
  public void testReportFiles() throws Exception {
    File vpxLog = folder.resolve("vpinball.log").toFile();
    Files.writeString(vpxLog.toPath(), "Login with my-secret-password\n");
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getId()).thenReturn(7);
    when(emulator.getInstallationDirectory()).thenReturn("C:\\Users\\joe\\vpx");
    when(emulatorService.getVpxGameEmulators()).thenReturn(List.of(emulator));
    when(emulatorService.getGameEmulators()).thenReturn(List.of(emulator));
    when(vpxSettingsService.getLogFiles(emulator)).thenReturn(List.of(new File("does-not-exist.log"), vpxLog));
    when(settingsTools.getSecretTexts()).thenReturn(Set.of("my-secret-password"));
    Game game = mock(Game.class);
    when(game.getRom()).thenReturn("afm_113b");
    when(gameService.getGame(1)).thenReturn(game);
    // a broken validation must not prevent the report
    when(gameValidationService.validate(any(), anyBoolean())).thenThrow(new IllegalStateException("broken"));

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    supportService.writeReportFiles(out, 1);

    Map<String, String> files = read(out.toByteArray());
    assertEquals("Login with ***\n", files.get("vpx/vpinball-7.log"));
    String context = files.get(SupportService.CONTEXT_FILE);
    assertTrue(context.contains("afm_113b"), context);
    assertTrue(context.contains("broken"), context);
    assertFalse(context.contains("joe"), context);
    assertTrue(files.keySet().stream().noneMatch(name -> name.endsWith(".db")));
  }

  private static Map<String, String> read(byte[] bytes) throws Exception {
    Map<String, String> result = new HashMap<>();
    try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      ZipEntry entry;
      while ((entry = in.getNextEntry()) != null) {
        result.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    return result;
  }
}
