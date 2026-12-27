package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class VpxLaunchOptionsTest {

  @TempDir
  Path tempDir;

  private File install() {
    return tempDir.resolve("VisualPinball").toFile();
  }

  @Test
  void popperScript_quotedPrefPath() {
    File pref = tempDir.resolve("Settings/10.9").toFile();
    String script = "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 30 10 60 \"Visual Pinball Player\" 2\n" +
        "cd /d \"[DIREMU]\"\n" +
        "SET VPXEXE=VPinballX_BGFX64.exe\n" +
        "START /min \"\" %VPXEXE% -PrefPath \"" + pref.getAbsolutePath() + "\" -play \"[GAMEFULLNAME]\"\n";

    VpxLaunchOptions options = VpxLaunchOptions.parse(script, install(), Map.of());

    assertThat(options.prefPath()).isEqualTo(pref);
    assertThat(options.iniFile()).isNull();
    assertThat(options.toArguments()).containsExactly("-PrefPath", pref.getAbsolutePath());
  }

  @Test
  void commentsAreSkipped() {
    String script = "rem START \"\" VPinballX64.exe -PrefPath C:\\old\n" +
        "@REM -PrefPath C:\\old\n" +
        ":: -PrefPath C:\\old\n" +
        "START \"\" VPinballX64.exe -play \"[GAMEFULLNAME]\"\n";
    assertThat(VpxLaunchOptions.parse(script, install(), Map.of()).isEmpty()).isTrue();
  }

  @Test
  void optionsInAnyCaseWithSlash_variablesAndPlaceholders() {
    String script = "SET \"PREFS=[DIREMU]Settings\"\n" +
        "START \"\" VPinballX64.exe /prefpath %PREFS% -INI %VPXINI%\\VPinballX.ini -play \"[GAMEFULLNAME]\"\n";
    VpxLaunchOptions options = VpxLaunchOptions.parse(script, install(), Map.of("VPXINI", tempDir.toString()));

    assertThat(options.prefPath()).isEqualTo(new File(install().getAbsolutePath() + File.separator + "Settings"));
    assertThat(options.iniFile()).isEqualTo(tempDir.resolve("VPinballX.ini").toFile());
  }

  @Test
  void relativePath_isRelativeToInstallationFolder() {
    VpxLaunchOptions options = VpxLaunchOptions.parse("-PrefPath Settings\\10.9 -play", install(), Map.of());
    assertThat(options.prefPath()).isEqualTo(new File(install(), "Settings\\10.9"));
  }

  @Test
  void unresolvedPlaceholder_isIgnored() {
    VpxLaunchOptions options = VpxLaunchOptions.parse("START VPinballX64.exe -PrefPath \"[STARTDIR]Settings\" -Ini %UNKNOWN%\\x.ini", install(), Map.of());
    assertThat(options.isEmpty()).isTrue();
  }

  @Test
  void inspect_keepsRawOptionsAndUnresolvedValues() {
    File ini = tempDir.resolve("my settings/x.ini").toFile();
    VpxLaunchOptions.LaunchLine line = VpxLaunchOptions.inspect(
        "START VPinballX64.exe -PrefPath \"[STARTDIR]Settings\" -Ini \"" + ini.getAbsolutePath() + "\" -play", install(), Map.of());
    assertThat(line.resolved().prefPath()).isNull();
    assertThat(line.resolved().iniFile()).isEqualTo(ini);
    assertThat(line.options()).containsExactly("-PrefPath [STARTDIR]Settings", "-Ini \"" + ini.getAbsolutePath() + "\"");
    assertThat(line.unresolved()).containsExactly("[STARTDIR]Settings");

    assertThat(VpxLaunchOptions.inspect("VPinballX64.exe -play x.vpx", install(), Map.of())).isEqualTo(VpxLaunchOptions.LaunchLine.NONE);
  }

  @Test
  void optionWithoutValue_isIgnored() {
    assertThat(VpxLaunchOptions.parse("VPinballX64.exe -play x.vpx -PrefPath", install(), Map.of()).isEmpty()).isTrue();
  }

  @Test
  void tokenize_keepsQuotedParts() {
    assertThat(VpxLaunchOptions.tokenize("START \"\" a  \"b c\" d\"e f\"")).isEqualTo(List.of("START", "", "a", "b c", "de f"));
  }

  @Test
  void variablesOfOtherVariables_areResolved() {
    String script = "set VPX=[DIREMU]\n" +
        "set PREFS=%VPX%\\Settings\n" +
        "start \"\" ^\r\n  VPinballX64.exe -PrefPath \"%PREFS%\\10.9\" -play \"[GAMEFULLNAME]\"\n";
    VpxLaunchOptions options = VpxLaunchOptions.parse(script, install(), Map.of());
    assertThat(options.prefPath()).isEqualTo(new File(install().getAbsolutePath() + File.separator + "Settings\\10.9"));
  }

  @Test
  void startedExe_calledDirectly() {
    // https://github.com/syd711/vpin-studio/issues/1150
    String start = "start \"\" /D \"%VPX%\" \"%VPX%\\VPinballX_BGFX64.exe\" -PrefPath \"%VPX%\\Settings\\10.9\" -play \"%TABLE%\"\n";
    assertThat(VpxLaunchOptions.findStartedExe(start, Map.of())).isEqualTo("VPinballX_BGFX64.exe");
    // an unused VPXEXE and other commands do not count
    assertThat(VpxLaunchOptions.findStartedExe("SET VPXEXE=VPinballX64.exe\n" +
        "taskkill /f /im VPinballX_GL64.exe\n" +
        "rem start \"\" VPinballX.exe -play \"%TABLE%\"\n" + start, Map.of())).isEqualTo("VPinballX_BGFX64.exe");
  }

  @Test
  void startedExe_ofVariable() {
    assertThat(VpxLaunchOptions.findStartedExe("SET VPXEXE=VPinballX_GL64.exe\n" +
        "if NOT \"[ALTEXE]\"==\"\" (SET VPXEXE=[ALTEXE] )\n" +
        "START /min \"\" %VPXEXE% \"[DIREMU]\" -minimized -play \"[GAMEFULLNAME]\"\n", Map.of())).isEqualTo("VPinballX_GL64.exe");
    assertThat(VpxLaunchOptions.findStartedExe("set \"MYEXE=VPinballX-10.9.exe\"\n" +
        "\"[DIREMU]\\%myexe%\" /Play \"[GAMEFULLNAME]\"", Map.of())).isEqualTo("VPinballX-10.9.exe");
  }

  @Test
  void startedExe_unknown() {
    assertThat(VpxLaunchOptions.findStartedExe(null, Map.of())).isNull();
    assertThat(VpxLaunchOptions.findStartedExe("START \"\" [ALTEXE] -play \"[GAMEFULLNAME]\"", Map.of())).isNull();
    assertThat(VpxLaunchOptions.findStartedExe("taskkill /im VPinballX64.exe", Map.of())).isNull();
  }

  @Test
  void of_readsExeParametersAndLaunchScript() {
    File pref = tempDir.resolve("prefs").toFile();
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.isVpxEmulator()).thenReturn(true);
    when(emulator.getInstallationFolder()).thenReturn(install());
    // PinballX keeps the VPX parameters in the emulator, not in a script
    when(emulator.getExeParameters()).thenReturn("-PrefPath \"" + pref.getAbsolutePath() + "\" /play");
    when(emulator.getLaunchScript()).thenReturn(new GameEmulatorScript());

    assertThat(VpxLaunchOptions.of(emulator).prefPath()).isEqualTo(pref);
  }

  @Test
  void of_otherEmulator_isEmpty() {
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.isVpxEmulator()).thenReturn(false);
    assertThat(VpxLaunchOptions.of(emulator)).isSameAs(VpxLaunchOptions.NONE);
    assertThat(VpxLaunchOptions.of(null)).isSameAs(VpxLaunchOptions.NONE);
  }
}
