package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.restclient.mcp.McpToolGroup;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.vpx.VpxPluginsService;
import de.mephisto.vpin.server.vpx.VpxSettingsCheckService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import static de.mephisto.vpin.server.mcp.McpTableTools.prop;
import static de.mephisto.vpin.server.mcp.McpTableTools.schema;

/**
 * MCP tools for the settings of Visual Pinball X: the settings check of the System Manager with its fixes and the plugins of
 * VPX 10.9. They only offer the changes the Studio offers, there is no tool to write any value into the VPinballX.ini.
 */
@Service
public class McpVpxTools implements McpToolProvider {
  private final static Logger LOG = LoggerFactory.getLogger(McpVpxTools.class);

  private static final String FINDING_PREFIX = "components.vpx.check.finding.";

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private GameService gameService;

  @Autowired
  private VpxSettingsCheckService vpxSettingsCheckService;

  @Autowired
  private VpxPluginsService vpxPluginsService;

  @Override
  public List<McpTool> getTools() {
    List<McpTool> tools = new ArrayList<>();
    Map<String, Object> emulatorId = prop("integer", "The VPX emulator, see list_emulators.");

    tools.add(McpTool.read("check_vpx_settings", "Check VPX settings",
        "Checks the VPinballX.ini of the Visual Pinball X emulators: which file VPX reads, where the plugins of VPX 10.9 look "
            + "for ROMs, ALT sound, colorizations, PUP packs and the DOF config, and what VPX 10.9 ignores after an update from "
            + "10.8, e.g. the keys. Use it for problems after a migration to VPX 10.9. Findings with a \"fix\" can be fixed "
            + "with fix_vpx_setting, the others have to be changed by the user.",
        schema(Map.of("emulatorId", prop("integer", "Only check this VPX emulator, see list_emulators. Default all.")), List.of()),
        this::checkSettings));

    tools.add(McpTool.read("list_vpx_plugins", "List VPX plugins",
        "Lists the plugins of a VPX 10.9 emulator with their state and their settings in the VPinballX.ini.",
        schema(Map.of("emulatorId", emulatorId), List.of("emulatorId")), this::listPlugins));

    Map<String, Object> code = prop("string", "The code of a finding of check_vpx_settings that has a fix.");
    code.put("enum", Arrays.stream(Code.values()).filter(McpVpxTools::isFixSupported).map(Enum::name).toList());
    tools.add(McpTool.write(McpToolGroup.SETTINGS, "fix_vpx_setting", "Fix VPX setting",
        "Fixes a finding of check_vpx_settings in the VPinballX.ini, as described in its \"fix\". Show the change to the user "
            + "first. VPX must be closed.",
        schema(Map.of("emulatorId", emulatorId, "code", code), List.of("emulatorId", "code")), this::fixSetting));

    tools.add(McpTool.write(McpToolGroup.SETTINGS, "set_vpx_plugin_enabled", "Enable VPX plugin",
        "Enables or disables an installed plugin of a VPX 10.9 emulator for all tables. The backglass plugins (B2S, B2S Pro, "
            + "B2SLegacy) replace each other. VPX must be closed.",
        schema(Map.of(
            "emulatorId", emulatorId,
            "pluginId", prop("string", "The id of the plugin, see list_vpx_plugins."),
            "enabled", prop("boolean", "true to enable the plugin.")), List.of("emulatorId", "pluginId", "enabled")),
        this::setPluginEnabled));
    return tools;
  }

  private Object checkSettings(McpArguments args) {
    Integer emulatorId = args.getInt("emulatorId");
    List<GameEmulator> emulators = emulatorId != null ? List.of(requireVpxEmulator(emulatorId)) : emulatorService.getVpxGameEmulators();
    return Map.of("emulators", emulators.stream().map(this::toResult).toList());
  }

  private Object fixSetting(McpArguments args) {
    GameEmulator emulator = requireVpxEmulator(args.requireInt("emulatorId"));
    String name = args.getString("code");
    Code code = Arrays.stream(Code.values()).filter(c -> c.name().equals(name)).findFirst()
        .orElseThrow(() -> new McpToolException("Unknown code \"" + name + "\", see check_vpx_settings."));
    if (!isFixSupported(code)) {
      throw new McpToolException("There is no automatic fix for " + code + ".");
    }
    LOG.info("MCP: fixing the VPX setting {} of \"{}\"", code, emulator.getName());
    try {
      if (code == Code.RENDERER_PRIORITY_TIE) {
        vpxSettingsCheckService.applyRecommendedPriorities(emulator);
      }
      else if (!vpxSettingsCheckService.fix(emulator, code)) {
        throw new McpToolException("\"" + emulator.getName() + "\" does not have the finding " + code + ".");
      }
    }
    catch (McpToolException e) {
      throw e;
    }
    catch (Exception e) {
      throw toToolException("Failed to fix " + code + " of \"" + emulator.getName() + "\"", e);
    }
    return toResult(emulator);
  }

  private Object listPlugins(McpArguments args) {
    return readPlugins(requireVpx109Emulator(args));
  }

  private Map<String, Object> readPlugins(GameEmulator emulator) {
    try {
      return toResult(vpxPluginsService.getPlugins(emulator));
    }
    catch (IOException e) {
      throw toToolException("Failed to read the plugins of \"" + emulator.getName() + "\"", e);
    }
  }

  /** the messages of the checks are made for the user, all other errors are logged too */
  private static McpToolException toToolException(String message, Exception e) {
    if (!(e instanceof IllegalStateException) && !(e instanceof IllegalArgumentException)) {
      LOG.error("{}: {}", message, e.getMessage(), e);
    }
    return new McpToolException(e.getMessage() != null ? e.getMessage() : message);
  }

  private Object setPluginEnabled(McpArguments args) {
    GameEmulator emulator = requireVpx109Emulator(args);
    String pluginId = args.getString("pluginId");
    if (StringUtils.isBlank(pluginId)) {
      throw new McpToolException("Missing argument \"pluginId\".");
    }
    boolean enabled = args.requireBoolean("enabled");
    LOG.info("MCP: {} the VPX plugin {} of \"{}\"", enabled ? "enabling" : "disabling", pluginId, emulator.getName());
    try {
      vpxPluginsService.setPluginEnabled(emulator, pluginId, enabled);
    }
    catch (Exception e) {
      throw toToolException("Failed to change the plugin " + pluginId + " of \"" + emulator.getName() + "\"", e);
    }
    return readPlugins(emulator);
  }

  @NonNull
  private GameEmulator requireVpxEmulator(int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || !emulator.isVpxEmulator()) {
      throw new McpToolException("There is no VPX emulator with id " + emulatorId + ", see list_emulators.");
    }
    return emulator;
  }

  @NonNull
  private GameEmulator requireVpx109Emulator(McpArguments args) {
    GameEmulator emulator = requireVpxEmulator(args.requireInt("emulatorId"));
    if (!EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new McpToolException("\"" + emulator.getName() + "\" is not VPX 10.9 or newer.");
    }
    return emulator;
  }

  private Map<String, Object> toResult(GameEmulator emulator) {
    VpxSettingsCheck check = vpxSettingsCheckService.check(emulator, gameService.getKnownGames(emulator.getId()));
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("emulatorId", emulator.getId());
    result.put("name", emulator.getName());
    result.put("vpxVersion", check.getVpxVersion());
    result.put("iniFile", check.getIni().getPath());
    result.put("iniExists", check.getIni().isExists());
    result.put("findings", check.getFindings().stream().map(McpVpxTools::toResult).toList());
    return result;
  }

  private static Map<String, Object> toResult(VpxSettingsCheck.Finding finding) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("code", finding.getCode().name());
    result.put("severity", finding.getSeverity().name());
    result.put("message", getMessage(finding));
    String fix = finding.getCode() == Code.RENDERER_PRIORITY_TIE ? "Sets the recommended renderer priorities of the display windows."
        : VpxSettingsCheck.getFixDescription(finding.getCode(), finding.getArgs());
    if (fix != null) {
      result.put("fix", fix);
    }
    return result;
  }

  private static Map<String, Object> toResult(VpxPlugins plugins) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("iniFile", plugins.getIniPath());
    result.put("plugins", plugins.getPlugins().stream().map(plugin -> {
      Map<String, Object> p = new LinkedHashMap<>();
      p.put("id", plugin.getId());
      p.put("name", plugin.getName());
      p.put("installed", plugin.isInstalled());
      p.put("enabled", plugin.isEnabled());
      Map<String, String> settings = new LinkedHashMap<>();
      plugin.getSettings().stream().filter(s -> !StringUtils.isBlank(s.getValue()))
          .forEach(s -> settings.put(s.getKey(), McpSecrets.isSecretName(s.getKey()) ? McpSecrets.MASK : s.getValue()));
      p.put("settings", settings);
      return p;
    }).toList());
    return result;
  }

  static boolean isFixSupported(@NonNull Code code) {
    return switch (code) {
      case INPUT_SETTINGS_IGNORED, INPUT_SETTINGS_LEGACY, SOUND_DEVICE_INVALID, PINMAME_PATH_MISSING, PUP_FOLDER_MISMATCH,
           PUP_FOLDER_UNSET, DOF_PATH_MISSING, DOF_PLUGIN_OFF, RENDERER_PRIORITY_TIE -> true;
      default -> false;
    };
  }

  /**
   * The English text of the Studio. {@code Messages} is not used, it would change the locale of the server.
   */
  @NonNull
  static String getMessage(VpxSettingsCheck.@NonNull Finding finding) {
    String text = findText(FINDING_PREFIX + finding.getCode().name().toLowerCase(Locale.ROOT));
    if (text == null) {
      return String.join(", ", finding.getArgs());
    }
    return finding.getArgs().isEmpty() ? text : MessageFormat.format(text, toFormatArguments(finding.getArgs()));
  }

  /** the "choice" formats need numbers */
  private static Object[] toFormatArguments(List<String> args) {
    return args.stream().map(arg -> arg.matches("\\d{1,9}") ? (Object) Integer.valueOf(arg) : arg).toArray();
  }

  @Nullable
  private static String findText(String key) {
    try {
      return ResourceBundle.getBundle("de/mephisto/vpin/ui/messages/messages", Locale.ROOT).getString(key);
    }
    catch (MissingResourceException e) {
      LOG.warn("No text found for {}", key);
      return null;
    }
  }
}
