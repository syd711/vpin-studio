package de.mephisto.vpin.server.pinvol;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.pinvol.PinVolExtendedSettings;
import de.mephisto.vpin.restclient.pinvol.PinVolTableEntry;
import de.mephisto.vpin.restclient.pinvol.PinVolUpdate;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.Preferences;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The support of PinVol (Ltek).
 */
public class PinVolExtendedTest {

  @TempDir
  Path dir;

  private final PreferencesService preferencesService = mock(PreferencesService.class);
  private final SystemService systemService = mock(SystemService.class);
  private final GameService gameService = mock(GameService.class);
  private final List<String> messages = new ArrayList<>();
  private boolean running = true;
  private boolean listening = true;
  private Path folder;
  private PinVolService service;

  @BeforeEach
  void setUp() throws Exception {
    folder = Files.createDirectories(dir.resolve("current"));
    when(preferencesService.getPreferenceValue(PreferenceNames.PINVOL_FOLDER)).thenAnswer(i -> folder.toString());
    when(preferencesService.savePreference(eq(PreferenceNames.PINVOL_FOLDER), any(), anyBoolean())).thenAnswer(i -> {
      folder = Path.of(i.<String>getArgument(1));
      return true;
    });
    when(preferencesService.getPreferences()).thenReturn(new Preferences());
    when(systemService.isProcessRunning("PinVol")).thenAnswer(i -> running);
    when(systemService.closeProcess(anyString(), anyLong())).thenAnswer(i -> {
      running = false;
      return true;
    });
    service = new PinVolService() {
      @Override
      boolean isExeRunning(File exe) {
        return running;
      }

      @Override
      boolean sendMessage(String message) {
        messages.add(message);
        if (listening && message.equals("quit")) {
          running = false;
        }
        return listening;
      }
    };
    ReflectionTestUtils.setField(service, "preferencesService", preferencesService);
    ReflectionTestUtils.setField(service, "systemService", systemService);
    ReflectionTestUtils.setField(service, "gameService", gameService);
    ReflectionTestUtils.setField(service, "gameLifecycleService", mock(GameLifecycleService.class));
    exe(folder, "PinVol (Ltek)");
  }

  private static void exe(Path folder, String title) throws IOException {
    Files.write(folder.resolve("PinVol.exe"), ("MZ??" + title).getBytes(StandardCharsets.UTF_16LE));
  }

  private String extras() throws IOException {
    return Files.readString(folder.resolve("PinVolExtras.ini"));
  }

  private PinVolUpdate update() {
    Game game = mock(Game.class);
    when(game.getId()).thenReturn(1);
    when(game.isVpxGame()).thenReturn(true);
    when(game.getGameFileName()).thenReturn("Taxi.vpx");
    when(gameService.getGame(1)).thenReturn(game);
    PinVolTableEntry volume = new PinVolTableEntry();
    volume.setPrimaryVolume(40);
    PinVolUpdate update = new PinVolUpdate();
    update.setGameIds(List.of(1));
    update.setTableVolume(volume);
    return update;
  }

  @Test
  void reloadsTheTablesWithoutRestart() throws Exception {
    service.save(update());

    assertThat(messages).containsExactly("reload");
    assertThat(running).isTrue();
    assertThat(Files.readString(folder.resolve("PinVolTables.ini"))).contains("VP.Taxi\t40\t");
  }

  @Test
  void restartsIfTheMessageIsNotReceived() throws Exception {
    listening = false;
    service.save(update());
    verify(systemService).closeProcess(anyString(), anyLong());
    service.killPinVol(); // cancels the restart
  }

  @Test
  void theOriginalPinVolIsStillRestarted() throws Exception {
    exe(folder, "PinVol");
    assertThat(service.isExtended()).isFalse();
    service.save(update());
    assertThat(messages).isEmpty();
    verify(systemService).closeProcess(anyString(), anyLong());
    service.killPinVol();
  }

  @Test
  void quitsWithAMessage() {
    assertThat(service.killPinVol()).isTrue();
    assertThat(messages).containsExactly("quit");
    verify(systemService, never()).closeProcess(anyString(), anyLong());
  }

  @Test
  void aDisabledPluginStaysDisabled() throws Exception {
    running = false;
    Files.writeString(folder.resolve("PinVolExtras.ini"), "[Settings]\r\nPluginAutoRepair = True\r\n\r\n[Tables]\r\nVP.Taxi\tmanual\t-20.0\t\r\n");

    service.disablePluginRepair(false);
    assertThat(extras()).contains("PluginAutoRepair = True");
    service.disablePluginRepair(true);
    assertThat(extras()).isEqualTo("[Settings]\r\nPluginAutoRepair = False\r\n\r\n[Tables]\r\nVP.Taxi\tmanual\t-20.0\t\r\n");

    Files.delete(folder.resolve("PinVolExtras.ini"));
    service.disablePluginRepair(false);
    assertThat(extras()).contains("PluginAutoRepair = False");
  }

  @Test
  void savesTheSettings() throws Exception {
    running = false;
    assertThat(service.getExtendedSettings().getFadeMs()).isEqualTo(400);
    PinVolExtendedSettings settings = new PinVolExtendedSettings();
    settings.setFadeMs(99999);
    settings.setNightSchedule(true);
    settings.setNightFrom("21:30");
    service.saveExtendedSettings(settings);

    PinVolExtendedSettings saved = service.getExtendedSettings();
    assertThat(saved.getFadeMs()).isEqualTo(3000);
    assertThat(saved.isNightSchedule()).isTrue();
    assertThat(saved.getNightFrom()).isEqualTo("21:30");
    assertThat(saved.isMeasureNewTables()).isFalse();

    settings.setNightTo("25:00");
    assertThatThrownBy(() -> service.saveExtendedSettings(settings)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void installationTakesTheVolumesOver() throws Exception {
    running = false;
    exe(folder, "PinVol");
    Files.writeString(folder.resolve("PinVolTables.ini"), "System\t50\t50\r\n");
    Path source = dir.resolve("source");
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      for (String name : List.of("PinVol/PinVol.exe", "pinvollink/plugin.cfg", "update-pinvol.ps1")) {
        zip.putNextEntry(new ZipEntry(name));
        zip.write("PinVol (Ltek)".getBytes(StandardCharsets.UTF_16LE));
        zip.closeEntry();
      }
    }
    PinVolExtendedService.unzip(out.toByteArray(), source.toFile());
    Path target = Files.createDirectories(dir.resolve("target"));
    Files.writeString(target.resolve("PinVolTables.ini"), "old");

    service.installExtended(source.toFile(), target.toFile());

    assertThat(folder).isEqualTo(target);
    assertThat(service.isExtended()).isTrue();
    assertThat(target.resolve("pinvollink/plugin.cfg")).exists();
    assertThat(target.resolve("update-pinvol.ps1")).exists();
    assertThat(target.resolve("PinVolTables.ini.bak")).hasContent("old");
    assertThat(service.getPinVolTablePreferences().getSystemVolume().getPrimaryVolume()).isEqualTo(50);
    assertThat(extras()).contains("PluginAutoRepair = False");
  }

  @Test
  void findsTheNewestRelease() {
    PinVolReleases.Release release = PinVolReleases.findLatest(JsonMapper.builder().build().readTree("""
        [{"name":"PinVol-Ltek-2026.12.26.9.zip","download_url":"a","sha":"1"},
         {"name":"PinVol-Ltek-2026.12.26.22.zip","download_url":"b","sha":"2"},
         {"name":"PinVol-Ltek-latest.zip","download_url":"c","sha":"2"}]"""));
    assertThat(release).isEqualTo(new PinVolReleases.Release("2026.12.26.22", "b", "2"));
    // git hash-object of a file with "hello\n"
    assertThat(PinVolReleases.gitSha("hello\n".getBytes())).isEqualTo("ce013625030ba8dba906f756967f9e9ca394464a");
  }

  @Test
  void announcesOnlyTablesWithoutPlugin() {
    Game game = mock(Game.class);
    GameEmulator emulator = mock(GameEmulator.class);
    when(game.getEmulator()).thenReturn(emulator);
    when(game.isVpxGame()).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7482");
    assertThat(PinVolTableNotifier.isPluginMissing(game)).isFalse();
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0.2051");
    assertThat(PinVolTableNotifier.isPluginMissing(game)).isTrue();

    File file = dir.resolve("Taxi.fpt").toFile();
    when(game.getGameFile()).thenReturn(file);
    when(game.getGameDisplayName()).thenReturn("Taxi");
    assertThat(PinVolTableNotifier.createStartMessage(12, game)).isEqualTo("table start 12|" + file.getAbsolutePath() + "|Taxi");
    assertThat(PinVolTableNotifier.isEmulator("Future Pinball.exe", true)).isTrue();
    assertThat(PinVolTableNotifier.isEmulator("VPinballX64.exe", false)).isTrue();
    assertThat(PinVolTableNotifier.isEmulator("VPinballX64.exe", true)).isFalse();
  }

  public interface MailslotApi extends StdCallLibrary {
    WinNT.HANDLE CreateMailslot(String name, int maxMessageSize, int readTimeout, Pointer security);
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void sendsToARealMailslot() {
    // not the one of PinVol, which may be running
    String name = "\\\\.\\mailslot\\VPinStudio.Test." + ProcessHandle.current().pid();
    assertThat(PinVolMailslot.send(name, "reload")).isFalse();

    MailslotApi api = Native.load("kernel32", MailslotApi.class, W32APIOptions.UNICODE_OPTIONS);
    WinNT.HANDLE server = api.CreateMailslot(name, 0, 1000, null);
    try {
      String message = "table start 12|C:\\Tische\\Größe.fpt|Größe";
      assertThat(PinVolMailslot.send(name, message)).isTrue();
      byte[] buffer = new byte[4096];
      IntByReference read = new IntByReference();
      assertThat(Kernel32.INSTANCE.ReadFile(server, buffer, buffer.length, read, null)).isTrue();
      assertThat(new String(buffer, 0, read.getValue(), StandardCharsets.UTF_16LE)).isEqualTo(message);
    }
    finally {
      Kernel32.INSTANCE.CloseHandle(server);
    }
  }
}
