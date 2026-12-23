package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.restclient.emulators.EmulatorValidation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import org.junit.jupiter.api.Test;
import de.mephisto.vpin.restclient.emulators.EmulatorTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
public class EmulatorFactoryTest {

  @InjectMocks
  private EmulatorFactory emulatorFactory;

  // ---- create — simple paths that do not require Spring beans ----

  @Test
  void create_ZenFX2_returnsEnabledEmulatorWithCorrectType() {
    EmulatorValidation result = emulatorFactory.create(EmulatorType.ZenFX2);

    assertThat(result).isNotNull();
    assertThat(result.getGameEmulator()).isNotNull();
    assertThat(result.getGameEmulator().getType()).isEqualTo(EmulatorType.ZenFX2);
    assertThat(result.getGameEmulator().isEnabled()).isTrue();
  }

  @Test
  void create_PinballArcade_returnsEnabledEmulatorWithCorrectType() {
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
