package de.mephisto.vpin.server.dmd;

import de.mephisto.vpin.server.altcolor.PacFile;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.components.ComponentSummary;
import de.mephisto.vpin.restclient.components.ComponentType;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

public class FreezySummarizer {
  private final static Logger LOG = LoggerFactory.getLogger(FreezySummarizer.class);


  public static ComponentSummary summarizeFreezy(File iniFile) {
    ComponentSummary summary = new ComponentSummary();
    summary.setType(ComponentType.freezy);

    try {
      if (!iniFile.exists()) {
        summary.addEntry("DmdDevice.ini", null, false, ServerMessages.msg("freezy.ini_missing", iniFile.getAbsolutePath()));
        return summary;
      }

      DmdDeviceIni ini = DmdDeviceIni.read(iniFile);
      String vniKey = ini.get("global", "vni.key");
      if (StringUtils.isEmpty(vniKey)) {
        summary.addEntry(ServerMessages.msg("freezy.vni_key"), null, false, ServerMessages.msg("freezy.vni_key_not_set", iniFile.getAbsolutePath()), ServerMessages.msg("freezy.vni_key_hint"));
      }
      else if (!vniKey.equals(PacFile.KEY)) {
        summary.addEntry(ServerMessages.msg("freezy.vni_key"), ServerMessages.msg("freezy.vni_key_invalid", vniKey), false, null, ServerMessages.msg("freezy.vni_key_hint"));
      }
      else {
        summary.addEntry(ServerMessages.msg("freezy.vni_key"), ServerMessages.msg("freezy.vni_key_valid", vniKey), true, null, ServerMessages.msg("freezy.vni_key_hint"));
      }

      for (int i = 0; ini.contains("global", "plugin." + i + ".path") || ini.contains("global", "plugin." + i + ".path64"); i++) {
        addPluginPath(summary, "freezy.plugin_path", i, ini.get("global", "plugin." + i + ".path"));
        addPluginPath(summary, "freezy.plugin_path64", i, ini.get("global", "plugin." + i + ".path64"));

        String passthrough = ini.get("global", "plugin." + i + ".passthrough");
        if (passthrough != null) {
          summary.addEntry(ServerMessages.msg("freezy.plugin_passthrough", i), passthrough, true, "");
        }
      }

      summary.addEntry(ServerMessages.msg("freezy.virtual_dmd_enabled"), yesNo(ini.getBoolean("virtualdmd", "enabled", true)));
      summary.addEntry(ServerMessages.msg("freezy.stay_on_top"), yesNo(ini.getBoolean("virtualdmd", "stayontop", false)), true, null, ServerMessages.msg("freezy.stay_on_top_hint"));
      summary.addEntry(ServerMessages.msg("freezy.use_registry"), yesNo(ini.getBoolean("virtualdmd", "useregistry", false)), true, null, ServerMessages.msg("freezy.use_registry_hint"));
    } catch (Exception e) {
      LOG.error("Failed to load {}: {}", iniFile.getAbsolutePath(), e.getMessage(), e);
      summary.setError(ServerMessages.msg("freezy.error", e.getMessage()));
    }
    return summary;
  }

  private static void addPluginPath(ComponentSummary summary, String messageKey, int index, @Nullable String path) {
    if (path != null) {
      boolean exists = new File(path).exists();
      summary.addEntry(ServerMessages.msg(messageKey, index), path, exists, exists ? path : ServerMessages.msg("freezy.dll_missing", path));
    }
  }

  private static String yesNo(boolean value) {
    return value ? ServerMessages.msg("component.summary.yes") : ServerMessages.msg("component.summary.no");
  }
}
