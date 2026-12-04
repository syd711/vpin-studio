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
  void zenEmulators_keepTheirType() {
    assertThat(connector.getEmulatorType("Pinball FX", null, "pak", "")).isEqualTo(EmulatorType.ZenFX);
    assertThat(connector.getEmulatorType("Pinball FX2", null, "pxp", "start fx2")).isEqualTo(EmulatorType.ZenFX2);
    assertThat(connector.getEmulatorType("Pinball FX3", null, "pxp", "start fx3")).isEqualTo(EmulatorType.ZenFX3);
    assertThat(connector.getEmulatorType("Pinball M", null, "pak", "")).isEqualTo(EmulatorType.PinballM);
  }
}
