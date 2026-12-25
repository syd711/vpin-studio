package de.mephisto.vpin.server.frontend;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The requests the scripts of the frontends send.
 */
@ExtendWith(MockitoExtension.class)
class FrontendStatusEventsRequestTest {
  private static final String TABLE = "C:\\vPinball\\VisualPinball\\Tables\\Table.vpx";

  @Mock
  private FrontendStatusService frontendStatusService;

  @InjectMocks
  private FrontendStatusEventsResource resource;

  @Test
  void pinballX_sendsNoEmulator() throws Exception {
    send("/service/gameLaunch", null);
    send("/service/gameExit", null);

    verify(frontendStatusService).gameLaunch(TABLE, null);
    verify(frontendStatusService).gameExit(TABLE, null);
  }

  @Test
  void popper_sendsTheEmulator() throws Exception {
    send("/service/gameLaunch", "C:\\vPinball\\VisualPinball");

    verify(frontendStatusService).gameLaunch(TABLE, "C:\\vPinball\\VisualPinball");
  }

  private void send(String url, String emu) throws Exception {
    var request = post(url).param("table", TABLE);
    if (emu != null) {
      request = request.param("emu", emu);
    }
    MockMvcBuilders.standaloneSetup(resource).build().perform(request).andExpect(status().isOk());
  }
}
