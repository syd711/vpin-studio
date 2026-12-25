package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BackglassServiceEmulatorDeletionTest {

  private final EmulatorService emulatorService = mock(EmulatorService.class);
  private final BackglassService service = new BackglassService();

  @BeforeEach
  void setUp() {
    ReflectionTestUtils.setField(service, "emulatorService", emulatorService);
    addBackglass(1);
    addBackglass(12);
  }

  private void addBackglass(int emulatorId) {
    DirectB2S b2s = new DirectB2S();
    b2s.setEmulatorId(emulatorId);
    b2s.addVersion("Table.directb2s");
    service.setDirectB2SAndVersions(emulatorId, "Table.directb2s", b2s);
  }

  @Test
  void deletedEmulator_backglassesAreRemoved() {
    service.emulatorChanged(1);
    assertThat(service.getBackglasses()).extracting(DirectB2S::getEmulatorId).containsExactly(12);
  }

  @Test
  void savedEmulator_backglassesAreKept() {
    when(emulatorService.getGameEmulator(1)).thenReturn(new GameEmulator());
    service.emulatorChanged(1);
    assertThat(service.getBackglasses()).hasSize(2);
  }
}
