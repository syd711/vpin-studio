package de.mephisto.vpin.server.frontend.popper;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PinUPConnectorPortTest {
  private static final String CALL = "curl -X POST --data-urlencode \"table=[GAMEFULLNAME]\" --data-urlencode \"emu=[DIREMU]\" http://localhost:%d/service/gameLaunch";

  @Test
  void callsToOtherPorts_areRemoved() {
    String script = "START vpx\r\n" + CALL.formatted(8089) + "\r\nREM end\r\n" + CALL.formatted(80901);

    assertThat(PinUPConnector.removeCallsToOtherPorts(script, CALL.formatted(8090), 8090)).isEqualTo("START vpx\r\nREM end\r\n");
  }

  @Test
  void currentPortAndOwnLines_areKept() {
    String script = CALL.formatted(8090) + "\ncurl http://localhost:8089/other\nREM " + CALL.formatted(8089);

    assertThat(PinUPConnector.removeCallsToOtherPorts(script, CALL.formatted(8090), 8090)).isEqualTo(script);
  }
}
