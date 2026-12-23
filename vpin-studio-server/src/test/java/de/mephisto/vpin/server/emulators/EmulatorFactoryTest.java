package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.restclient.emulators.EmulatorValidation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.Test;
import de.mephisto.vpin.restclient.emulators.EmulatorTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContext;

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
