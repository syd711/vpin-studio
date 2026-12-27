package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.restclient.vpx.DmdWindows;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameValidationService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * Reads and changes which DMD windows are opened for the tables of a VPX 10.9 emulator, see {@link DmdWindows}.
 */
@Service
public class DmdWindowsService {
  private static final String SECTION = DisplayWindow.ScoreView.name();
  private static final String OUTPUT_KEY = DisplayWindow.ScoreView.getOutputKey();

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private GameValidationService gameValidationService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private SystemService systemService;

  @NonNull
  public DmdWindows getDmdWindows(@NonNull GameEmulator emulator, @Nullable Game game) {
    checkSupported(emulator);
    DmdWindows windows = new DmdWindows();
    windows.setScoreViewOutput(VpxSettingsCheckService.checkDisplay(vpxSettingsService.getIniValues(emulator),
        emulator.getEmulatorVersion(), DisplayWindow.ScoreView).getOutputMode());
    if (game == null) {
      return windows;
    }

    windows.setTableScoreViewOutput(parseOutput(vpxSettingsService.getTableIniValue(game, SECTION, OUTPUT_KEY)));
    String rom = dmdDeviceIniService.getRom(game);
    windows.setRom(rom);

    windows.setLegacyVPinMameUsed(rom != null && !gameValidationService.isPinMamePluginUsed(game, emulator));
    windows.setLegacyFlexDmdUsed(isLegacyFlexDmd(game, emulator));

    VPinMameOptions options = null;
    if (windows.isLegacyVPinMameUsed() && Features.VPINMAME_OPTIONS) {
      options = vPinMameService.getOptions(rom);
      windows.setVpinMameWindow(options.isShowDmd());
    }
    if (Features.DMD_DEVICE_INI && ((options != null && options.isUseExternalDmd()) || windows.isLegacyFlexDmdUsed())) {
      windows.setVirtualDmd(dmdDeviceIniService.getVirtualDmdEnabled(game));
    }
    return windows;
  }

  /**
   * @param value see {@link DmdWindows.Target}
   * @throws IllegalStateException if the settings can't be changed, e.g. because VPX is running
   */
  public void update(@NonNull GameEmulator emulator, @Nullable Game game, DmdWindows.@NonNull Target target, int value) throws IOException {
    checkSupported(emulator);
    if (target != DmdWindows.Target.ScoreView && game == null) {
      throw new IllegalArgumentException("No table given.");
    }
    int min = target == DmdWindows.Target.TableScoreView ? DmdWindows.INHERITED : 0;
    int max = target == DmdWindows.Target.ScoreView || target == DmdWindows.Target.TableScoreView ? DmdWindows.OUTPUT_EMBEDDED : 1;
    if (value < min || value > max) {
      throw new IllegalArgumentException("Invalid value " + value + " for " + target + ".");
    }

    switch (target) {
      case ScoreView -> {
        vpxSettingsService.checkIniCreated(emulator);
        vpxSettingsService.setIniValues(emulator, SECTION, VPinScreenService.toVpxOutputValues(emulator.getEmulatorVersion(),
            vpxSettingsService.getIniValues(emulator), DisplayWindow.ScoreView, value, systemService.getMonitorInfos()));
      }
      case TableScoreView ->
          vpxSettingsService.setTableIniValue(game, SECTION, OUTPUT_KEY, value == DmdWindows.INHERITED ? null : String.valueOf(value));
      case VPinMame -> {
        String rom = dmdDeviceIniService.getRom(game);
        if (rom == null) {
          throw new IllegalStateException("The table has no ROM name.");
        }
        VPinMameOptions options = vPinMameService.getOptions(rom);
        if (options.isShowDmd() != (value == 1)) {
          options.setShowDmd(value == 1);
          vPinMameService.saveOptions(options);
        }
      }
      case VirtualDmd -> {
        if (!dmdDeviceIniService.setVirtualDmdEnabled(game, value == 1)) {
          throw new IllegalStateException("The DmdDevice.ini could not be changed.");
        }
      }
    }
  }

  /**
   * The legacy FlexDMD draws into the windows of freezy, the plugin of VPX on the ScoreView.
   */
  private boolean isLegacyFlexDmd(@NonNull Game game, @NonNull GameEmulator emulator) {
    return (DMDPackageTypes.FlexDMD.equals(game.getDMDType()) || DMDPackageTypes.UltraDMD.equals(game.getDMDType()))
        && !gameValidationService.isPluginEnabled(game, emulator, "FlexDMD");
  }

  private static int parseOutput(@Nullable String value) {
    try {
      return value != null ? Integer.parseInt(value) : DmdWindows.INHERITED;
    }
    catch (NumberFormatException e) {
      return DmdWindows.INHERITED;
    }
  }

  private static void checkSupported(@NonNull GameEmulator emulator) {
    if (!emulator.isVpxEmulator() || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalStateException("The ScoreView needs VPX 10.9 or newer.");
    }
  }
}
