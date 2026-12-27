package de.mephisto.vpin.server.frontend.popper;

import de.mephisto.vpin.restclient.frontend.EmulatorType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PinUPConnectorEmulatorTypeTest {

  private final PinUPConnector connector = new PinUPConnector();

  @Test
  void vpxEmulatorWithFxInItsName_isVpx() {
    assertThat(connector.getEmulatorType("Visual Pinball X BGFX", null, "vpx", "SET VPXEXE=VPinballX_BGFX64"))
        .isEqualTo(EmulatorType.VisualPinball);
  }

  @Test
  void launchScriptExe() {
    assertThat(PinUPConnector.getLaunchScriptExe("SET VPXEXE=VPinballX64.exe\n" +
        "start \"\" \"%VPX%\\VPinballX_BGFX64.exe\" -play \"[GAMEFULLNAME]\"")).isEqualTo("VPinballX_BGFX64.exe");
    // set without extension
    assertThat(PinUPConnector.getLaunchScriptExe("SET VPXEXE=VPinballX_GL64\n" +
        "START \"\" %VPXEXE% -play \"[GAMEFULLNAME]\"")).isEqualTo("VPinballX_GL64.exe");
    assertThat(PinUPConnector.getLaunchScriptExe("rem SET VPXEXE=VPinballX_GL64.exe")).isNull();
    assertThat(PinUPConnector.getLaunchScriptExe(null)).isNull();
  }

  @Test
  void zenEmulators_keepTheirType() {
    assertThat(connector.getEmulatorType("Pinball FX", null, "pak", "")).isEqualTo(EmulatorType.ZenFX);
    assertThat(connector.getEmulatorType("Pinball FX2", null, "pxp", "start fx2")).isEqualTo(EmulatorType.ZenFX2);
    assertThat(connector.getEmulatorType("Pinball FX3", null, "pxp", "start fx3")).isEqualTo(EmulatorType.ZenFX3);
    assertThat(connector.getEmulatorType("Pinball M", null, "pak", "")).isEqualTo(EmulatorType.PinballM);
  }
}
