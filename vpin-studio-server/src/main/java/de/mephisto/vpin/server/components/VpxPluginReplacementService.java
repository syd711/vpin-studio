package de.mephisto.vpin.server.components;

import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Determines the components that are not used anymore, because VPX 10.9 has its own plugins for them.
 */
@Service
public class VpxPluginReplacementService {

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private DOFLinxService dofLinxService;

  /**
   * Only the VPinballX.ini files are checked, not the ones of the tables, which may disable a plugin too.
   *
   * @param installedVariant the installed B2S server, null for other components or if there is none
   * @return true if all enabled VPX emulators are 10.9 or newer and use their plugins instead of the component
   */
  public boolean isReplaced(@NonNull ComponentType type, @Nullable B2SServerVariant installedVariant) {
    List<String> plugins = getPlugins(type, installedVariant);
    if (plugins.isEmpty()) {
      return false;
    }

    List<GameEmulator> emulators = emulatorService.getGameEmulators().stream().filter(e -> e.isEnabled() && e.isValid()).toList();
    List<GameEmulator> vpxEmulators = emulators.stream().filter(GameEmulator::isVpxEmulator).toList();
    if (vpxEmulators.isEmpty()) {
      return false;
    }
    // the scripts of Future Pinball tables and DOFLinx can use the components too
    if (type != ComponentType.freezy && emulators.stream().anyMatch(GameEmulator::isFpEmulator)) {
      return false;
    }
    if ((type == ComponentType.b2sbackglass || type == ComponentType.flexdmd) && dofLinxService.isValid()) {
      return false;
    }
    return vpxEmulators.stream().allMatch(e -> VpxVersions.isVpx109(e.getEmulatorVersion())
        && plugins.stream().allMatch(plugin -> isPluginUsed(e, plugin)));
  }

  /**
   * The B2S Pro and the B2SLegacy plugin replace the B2S plugin, which is disabled then.
   */
  private boolean isPluginUsed(@NonNull GameEmulator emulator, @NonNull String pluginId) {
    return vpxSettingsService.isPluginEnabled(emulator, pluginId)
        || (VpxPlugins.B2S.equals(pluginId) && VpxPlugins.EXTERNAL_BACKGLASS_PLUGINS.stream().anyMatch(id -> vpxSettingsService.isPluginEnabled(emulator, id)));
  }

  @NonNull
  private static List<String> getPlugins(@NonNull ComponentType type, @Nullable B2SServerVariant installedVariant) {
    return switch (type) {
      case vpinmame -> List.of("PinMAME");
      case flexdmd -> List.of("FlexDMD");
      // the DmdDevice is used by VPinMAME and FlexDMD
      case freezy -> List.of("PinMAME", "FlexDMD");
      // only the B2S Pro plugin loads the .B2SPro files of the B2S Pro server
      case b2sbackglass -> List.of(installedVariant == B2SServerVariant.PRO ? VpxPlugins.B2S_PRO : VpxPlugins.B2S);
      default -> List.of();
    };
  }
}
