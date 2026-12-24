package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.restclient.emulators.EmulatorValidation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.Test;
import de.mephisto.vpin.restclient.emulators.EmulatorTemplate;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContext;

import java.io.File;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class EmulatorFactoryTest {

  @Mock
  private ApplicationContext applicationContext;

  @Mock
  private SystemService systemService;

  @InjectMocks
  private EmulatorFactory emulatorFactory;

  /**
   * The standalone mode has its own emulator defaults, so the frontend type is always resolved.
   */
  private void mockFrontend(FrontendType frontendType) {
    when(applicationContext.getBean(SystemService.class)).thenReturn(systemService);
    when(systemService.getFrontendType()).thenReturn(frontendType);
  }

  // ---- create — simple paths that only require the frontend type ----

  @Test
  void create_ZenFX2_returnsEnabledEmulatorWithCorrectType() {
    mockFrontend(FrontendType.Popper);

    EmulatorValidation result = emulatorFactory.create(EmulatorType.ZenFX2);

    assertThat(result).isNotNull();
    assertThat(result.getGameEmulator()).isNotNull();
    assertThat(result.getGameEmulator().getType()).isEqualTo(EmulatorType.ZenFX2);
    assertThat(result.getGameEmulator().isEnabled()).isTrue();
  }

  @Test
  void create_PinballArcade_returnsEnabledEmulatorWithCorrectType() {
    mockFrontend(FrontendType.Popper);

    EmulatorValidation result = emulatorFactory.create(EmulatorType.PinballArcade);

    assertThat(result).isNotNull();
    assertThat(result.getGameEmulator()).isNotNull();
    assertThat(result.getGameEmulator().getType()).isEqualTo(EmulatorType.PinballArcade);
    assertThat(result.getGameEmulator().isEnabled()).isTrue();
  }

  // ---- Standalone mode ----

  @TempDir
  File folder;

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void createStandalone_futurePinball() throws Exception {
    File tables = Files.createDirectories(new File(folder, "Tables").toPath()).toFile();
    Files.createFile(new File(tables, "Jaws.fpt").toPath());

    EmulatorValidation result = emulatorFactory.createStandalone(EmulatorType.FuturePinball, folder.getAbsolutePath());
    assertThat(result.getErrorTitle()).isNull();
    assertThat(result.isExecutableMissing()).isTrue();
    assertThat(result.getGameCount()).isEqualTo(1);
    assertThat(result.getGameEmulator().getType()).isEqualTo(EmulatorType.FuturePinball);
    assertThat(result.getGameEmulator().getInstallationDirectory()).isEqualTo(folder.getAbsolutePath());
    assertThat(result.getGameEmulator().getGamesDirectory()).isEqualTo(tables.getAbsolutePath());

    Files.createFile(new File(folder, "Future Pinball.exe").toPath());
    assertThat(emulatorFactory.createStandalone(EmulatorType.FuturePinball, folder.getAbsolutePath()).isExecutableMissing()).isFalse();
  }

  @Test
  void createStandalone_folderIsSelectedLater() {
    EmulatorValidation result = emulatorFactory.createStandalone(EmulatorType.VisualPinball, null);
    assertThat(result.getErrorTitle()).isNull();
    assertThat(result.getGameEmulator().getInstallationDirectory()).isNull();
  }

  @Test
  void createStandalone_missingFolder() {
    EmulatorValidation result = emulatorFactory.createStandalone(EmulatorType.VisualPinball, new File(folder, "missing").getAbsolutePath());
    assertThat(result.getErrorTitle()).isNotBlank();
    assertThat(result.getErrorText()).contains("missing");
  }

  @Test
  void futurePinballFolder_ofTheBamLoader() throws Exception {
    File bam = Files.createDirectories(new File(folder, "BAM").toPath()).toFile();
    File loader = Files.createFile(new File(bam, "FPLoader.exe").toPath()).toFile();
    assertThat(EmulatorFactory.getFuturePinballFolder(loader)).isEqualTo(folder);
    assertThat(EmulatorFactory.getFuturePinballFolder(null)).isNull();
  }

  // ---- VPX 10.9 template ----

  @Test
  void vpx109LaunchScript_hasNoOptionsRejectedBy109() {
    String script = EmulatorFactory.VPX_109_LAUNCH_SCRIPT.toLowerCase();
    assertThat(script).contains("vpinballx_bgfx64.exe").contains("-play \"[gamefullname]\"");
    assertThat(script).doesNotContain("-primary").doesNotContain("-minimized").doesNotContain("-%fsmode%");
  }

  @Test
  void vpx109LaunchScript_usesTheTableFileNameAsWindowTitle() {
    String script = EmulatorFactory.VPX_109_LAUNCH_SCRIPT;
    assertThat(script).startsWith("for %%F in (\"[GAMEFULLNAME]\") do SET \"VPXTITLE=%%~nxF - Visual Pinball\"\n");
    assertThat(script).contains("VPXSTARTER.exe\" 30 10 60 \"%VPXTITLE%\" 2\n").doesNotContain("Visual Pinball Player");
  }

  @Test
  void setScriptExe_replacesTheDefaultExecutableOnly() {
    String script = EmulatorFactory.setScriptExe(EmulatorFactory.VPX_109_LAUNCH_SCRIPT, "VPinballX_GL64.exe");
    assertThat(script).contains("\nSET VPXEXE=VPinballX_GL64.exe\n").contains("(SET VPXEXE=[ALTEXE] )");
    assertThat(script).doesNotContain("VPinballX_BGFX64.exe");
  }

  @Test
  void toExeParameters_removesOptionsRejectedBy109() {
    String parameters = "-DisableTrueFullScreen -minimized /play \"[TABLEPATH]\\[TABLEFILE]\"";
    assertThat(EmulatorFactory.toExeParameters(parameters, true)).isEqualTo("/play \"[TABLEPATH]\\[TABLEFILE]\"");
    assertThat(EmulatorFactory.toExeParameters(parameters, false)).isEqualTo(parameters);
    assertThat(EmulatorFactory.toExeParameters(null, true)).isEqualTo("-play \"[TABLEPATH]\\[TABLEFILE]\"");
  }

  @Test
  void vpx109Template_isVisualPinballType() {
    assertThat(EmulatorTemplate.VPX_109.getEmulatorType()).isEqualTo(EmulatorType.VisualPinball);
  }
}
