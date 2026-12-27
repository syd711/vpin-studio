package de.mephisto.vpin.server.components;

import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class VpxPluginReplacementServiceTest {
  private static final String VPX_109 = "10.9.0.7482";

  @Mock
  private EmulatorService emulatorService;
  @Mock
  private VpxSettingsService vpxSettingsService;
  @Mock
  private DOFLinxService dofLinxService;

  @InjectMocks
  private VpxPluginReplacementService service;

  @BeforeEach
  void setUp() {
    lenient().when(vpxSettingsService.isPluginEnabled(any(), anyString())).thenReturn(true);
  }

  @Test
  void replaced_whenOnlyVpx109() {
    emulators(vpx(VPX_109));

    assertTrue(service.isReplaced(ComponentType.vpinmame, null));
    assertTrue(service.isReplaced(ComponentType.flexdmd, null));
    assertTrue(service.isReplaced(ComponentType.freezy, null));
    assertTrue(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.STANDARD));
    assertFalse(service.isReplaced(ComponentType.vpinball, null));
    assertFalse(service.isReplaced(ComponentType.dof, null));
    assertFalse(service.isReplaced(ComponentType.doflinx, null));
  }

  @Test
  void needed_whenOlderOrUnknownVersionInstalled() {
    emulators(vpx(VPX_109), vpx("10.8.0.2051"));
    assertFalse(service.isReplaced(ComponentType.vpinmame, null));

    emulators(vpx(VPX_109), vpx(null));
    assertFalse(service.isReplaced(ComponentType.vpinmame, null));

    emulators();
    assertFalse(service.isReplaced(ComponentType.vpinmame, null));
  }

  @Test
  void disabledEmulatorsAreIgnored() {
    GameEmulator disabled = vpx("10.8.0.2051");
    when(disabled.isEnabled()).thenReturn(false);
    emulators(vpx(VPX_109), disabled);

    assertTrue(service.isReplaced(ComponentType.vpinmame, null));
  }

  @Test
  void needed_whenPluginDisabled() {
    emulators(vpx(VPX_109));
    when(vpxSettingsService.isPluginEnabled(any(), eq("B2SPro"))).thenReturn(false);
    when(vpxSettingsService.isPluginEnabled(any(), eq("B2SLegacy"))).thenReturn(false);

    assertTrue(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.STANDARD));
    assertFalse(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.PRO));

    // B2S Pro replaces the B2S plugin
    when(vpxSettingsService.isPluginEnabled(any(), eq("B2S"))).thenReturn(false);
    assertFalse(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.STANDARD));
    when(vpxSettingsService.isPluginEnabled(any(), eq("B2SPro"))).thenReturn(true);
    assertTrue(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.STANDARD));
    assertTrue(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.PRO));

    // B2SLegacy too, but it does not load .B2SPro files
    when(vpxSettingsService.isPluginEnabled(any(), eq("B2SPro"))).thenReturn(false);
    when(vpxSettingsService.isPluginEnabled(any(), eq("B2SLegacy"))).thenReturn(true);
    assertTrue(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.STANDARD));
    assertFalse(service.isReplaced(ComponentType.b2sbackglass, B2SServerVariant.PRO));

    when(vpxSettingsService.isPluginEnabled(any(), eq("PinMAME"))).thenReturn(false);
    assertFalse(service.isReplaced(ComponentType.vpinmame, null));
    assertFalse(service.isReplaced(ComponentType.freezy, null));
  }

  @Test
  void needed_whenUsedByFuturePinballOrDofLinx() {
    GameEmulator fp = emulator();
    lenient().when(fp.isFpEmulator()).thenReturn(true);
    emulators(vpx(VPX_109), fp);
    assertFalse(service.isReplaced(ComponentType.vpinmame, null));

    emulators(vpx(VPX_109));
    when(dofLinxService.isValid()).thenReturn(true);
    assertFalse(service.isReplaced(ComponentType.b2sbackglass, null));
    assertTrue(service.isReplaced(ComponentType.vpinmame, null));
  }

  private void emulators(GameEmulator... emulators) {
    when(emulatorService.getGameEmulators()).thenReturn(List.of(emulators));
  }

  private static GameEmulator emulator() {
    GameEmulator emulator = mock(GameEmulator.class);
    lenient().when(emulator.isEnabled()).thenReturn(true);
    lenient().when(emulator.isValid()).thenReturn(true);
    return emulator;
  }

  private static GameEmulator vpx(String version) {
    GameEmulator emulator = emulator();
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getEmulatorVersion()).thenReturn(version);
    return emulator;
  }
}
