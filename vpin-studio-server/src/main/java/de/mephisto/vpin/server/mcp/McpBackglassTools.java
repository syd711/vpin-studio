package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2sConstants;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.mcp.McpToolGroup;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.directb2s.DirectB2SResource;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Consumer;

import static de.mephisto.vpin.server.mcp.McpManagementTools.enumProp;
import static de.mephisto.vpin.server.mcp.McpTableTools.prop;
import static de.mephisto.vpin.server.mcp.McpTableTools.schema;

/**
 * MCP tools for the settings of the B2S backglass server: the settings of one table (B2STableSettings.xml, the table
 * ini in standalone mode) and the server defaults. The backglass files are managed by the tools in
 * {@link McpManagementTools}.
 */
@Service
public class McpBackglassTools implements McpToolProvider {
  private final static Logger LOG = LoggerFactory.getLogger(McpBackglassTools.class);

  private static final int MAX_SKIP_FRAMES = 100;

  /** the settings the B2S plugin of VPX 10.9 uses */
  private static final List<String> PLUGIN_SETTINGS = List.of("hideGrill", "dualMode", "ledType");

  /**
   * The values of the visibility options of a table, as offered in the Backglass Manager.
   */
  static final Choice VISIBILITY = new Choice("VISIBLE", 0, "HIDDEN", 1, "STANDARD", 2);
  static final Choice START_AS_EXE = new Choice("NO", 0, "YES", 1, "SERVER_DEFAULT", 2);
  static final Choice LED_TYPE = new Choice("SIMPLE", 1, "DREAM7", 2);
  static final Choice TABLE_LED_TYPE = new Choice("SIMPLE", 1, "DREAM7", 2, "STANDARD", 0);
  static final Choice DUAL_MODE = new Choice("AUTHENTIC", 1, "FANTASY", 2, "STANDARD", 0);
  static final Choice GLOWING = new Choice("OFF", 0, "LOW", 1, "MEDIUM", 2, "HIGH", 3, "DEFAULT", -1);
  static final Choice FORM_POSITION = new Choice("BACK", DirectB2sConstants.FORM_TO_BACK, "FRONT", DirectB2sConstants.FORM_TO_FRONT,
      "STANDARD", DirectB2sConstants.FORM_TO_STANDARD);
  static final Choice START_MODE = new Choice("STANDARD", DirectB2sConstants.STANDARD_START_MODE, "EXE", DirectB2sConstants.EXE_START_MODE);

  @Autowired
  private BackglassService backglassService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Lazy
  @Autowired
  private DirectB2SResource directB2SResource;

  @Autowired
  private JobService jobService;

  @Override
  public List<McpTool> getTools() {
    List<McpTool> tools = new ArrayList<>();

    tools.add(McpTool.read("get_backglass_settings", "Get backglass settings",
        "Returns the B2S backglass server settings of a table, as shown in the Backglass Manager: visibility of the "
            + "grill, the DMD and the backglass, start as EXE, skip frames, LED type, glowing and window position. "
            + "The settings are stored per ROM (or table name), so tables sharing a ROM share them. "
            + "Tables shown by the B2S plugin of VPX 10.9 have their own settings and only use hideGrill, dualMode and ledType. "
            + "STANDARD and SERVER_DEFAULT mean the server default applies, see get_backglass_server_settings.",
        schema(Map.of("id", prop("integer", "The table id, see search_tables.")), List.of("id")),
        args -> {
          Game game = requireGame(args.requireInt("id"));
          return toTableSettings(game, requireTableSettings(game));
        }));

    Map<String, Object> tableProps = new LinkedHashMap<>();
    tableProps.put("id", prop("integer", "The table id, see search_tables."));
    tableProps.put("hideGrill", enumProp("Visibility of the grill.", VISIBILITY.names()));
    tableProps.put("hideDMD", enumProp("Visibility of the DMD window of the table.", VISIBILITY.names()));
    tableProps.put("startBackground", enumProp("Whether the background window is shown.", VISIBILITY.names()));
    tableProps.put("hideB2SDMD", prop("boolean", "true hides the B2S DMD (the score display of the backglass file)."));
    tableProps.put("hideB2SBackglass", prop("boolean", "true hides the backglass."));
    tableProps.put("startAsExe", enumProp("Start the backglass server as separate EXE.", START_AS_EXE.names()));
    tableProps.put("ledType", enumProp("The LED type of the score displays.", TABLE_LED_TYPE.names()));
    tableProps.put("dualMode", enumProp("For backglasses with two modes.", DUAL_MODE.names()));
    tableProps.put("glowing", enumProp("Glowing of the lights.", GLOWING.names()));
    tableProps.put("glowBulbOn", prop("boolean", "Light bulbs on."));
    tableProps.put("lampsSkipFrames", prop("integer", "Skip frames for lamps, 0-" + MAX_SKIP_FRAMES + "."));
    tableProps.put("solenoidsSkipFrames", prop("integer", "Skip frames for solenoids, 0-" + MAX_SKIP_FRAMES + "."));
    tableProps.put("giStringsSkipFrames", prop("integer", "Skip frames for GI strings, 0-" + MAX_SKIP_FRAMES + "."));
    tableProps.put("ledsSkipFrames", prop("integer", "Skip frames for LEDs, 0-" + MAX_SKIP_FRAMES + "."));
    tableProps.put("formPosition", enumProp("Window position of the backglass.", FORM_POSITION.names()));
    tableProps.put("formNoFocus", prop("boolean", "The backglass window does not take the focus."));
    tools.add(McpTool.write(McpToolGroup.TABLES, "update_backglass_settings", "Update backglass settings",
        "Changes the B2S backglass server settings of a table. Only the given fields are changed. Tables sharing "
            + "a ROM share these settings.",
        schema(tableProps, List.of("id")), this::updateTableSettings));

    tools.add(McpTool.write(McpToolGroup.TABLES, "install_backglass", "Install backglass",
        "Downloads a backglass from a URL and installs it for a table: a .directb2s or .B2SPro file, or a ZIP, RAR "
            + "or 7z archive containing one. The URL must point to the file itself; download pages and sites that "
            + "need a login (e.g. VPUniverse) do not work. With mode REPLACE (default) the backglass becomes the active "
            + "one and the current active backglass file is overwritten, with ADD_VERSION it is added as an additional "
            + "version, see set_active_backglass. Runs as background job: returns a job id for get_job.",
        schema(Map.of(
            "id", prop("integer", "The table id, see search_tables."),
            "url", prop("string", "http(s) URL of the backglass file or archive."),
            "mode", enumProp("REPLACE (default) or ADD_VERSION.", List.of("REPLACE", "ADD_VERSION"))), List.of("id", "url")),
        this::installBackglass));

    tools.add(McpTool.read("get_backglass_server_settings", "Get backglass server settings",
        "Returns the defaults of the B2S backglass server that apply to all tables without own settings: plugins, "
            + "start mode, startup errors, fuzzy matching, grill and DMD visibility, window position.",
        schema(Map.of(), List.of()), args -> toServerSettings(requireServerSettings())));

    Map<String, Object> serverProps = new LinkedHashMap<>();
    serverProps.put("pluginsOn", prop("boolean", "Activate the B2S plugins (e.g. DOF through B2S)."));
    serverProps.put("showStartupError", prop("boolean", "Show errors of the backglass server on start."));
    serverProps.put("disableFuzzyMatching", prop("boolean", "Disable the fuzzy matching of backglass file names."));
    serverProps.put("extendedSearch", prop("boolean", "Search the B2STableSettings.xml in the table folder too (Windows only)."));
    serverProps.put("defaultStartMode", enumProp("Default start mode of the backglass server.", START_MODE.names()));
    serverProps.put("hideGrill", prop("boolean", "Hide the grill by default."));
    serverProps.put("hideDMD", prop("boolean", "Hide the DMD window of the tables by default."));
    serverProps.put("hideB2SDMD", prop("boolean", "Hide the B2S DMD by default."));
    serverProps.put("ledType", enumProp("Default LED type of the score displays.", LED_TYPE.names()));
    serverProps.put("formPosition", enumProp("Default window position of the backglass.", FORM_POSITION.names()));
    serverProps.put("formNoFocus", prop("boolean", "The backglass window does not take the focus."));
    tools.add(McpTool.write(McpToolGroup.TABLES, "update_backglass_server_settings", "Update backglass server settings",
        "Changes the defaults of the B2S backglass server. Only the given fields are changed.",
        schema(serverProps, List.of()), this::updateServerSettings));
    return tools;
  }

  //-------------------------------- install ----------------------------------------------------------

  private Object installBackglass(McpArguments args) {
    Game game = requireGame(args.requireInt("id"));
    String mode = Objects.toString(args.getString("mode"), "REPLACE").trim().toUpperCase(Locale.ROOT);
    UploadType uploadType = switch (mode) {
      case "REPLACE" -> UploadType.uploadAndReplace;
      case "ADD_VERSION" -> UploadType.uploadAndAppend;
      default -> throw new McpToolException("Unknown mode \"" + mode + "\", use REPLACE or ADD_VERSION.");
    };
    String url = StringUtils.trimToNull(args.getString("url"));
    if (url == null) {
      throw new McpToolException("Missing argument \"url\".");
    }
    McpDownloads.requireHttpUri(url);

    JobDescriptor job = new JobDescriptor(JobType.DIRECTB2S_INSTALL);
    job.setTitle(ServerMessages.msg("backglass.download.title", game.getGameDisplayName()));
    job.setGameId(game.getId());
    job.setCancelable(true);
    job.setJob(new McpBackglassInstallJob(directB2SResource, url, game.getId(), game.getGameDisplayName(), uploadType));
    jobService.offer(job);
    LOG.info("MCP: started backglass download for \"{}\" ({}): {}", game.getGameDisplayName(), mode, url);

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("jobId", job.getUuid());
    result.put("tableId", game.getId());
    result.put("tableName", game.getGameDisplayName());
    result.put("mode", mode);
    result.put("hint", "The backglass is downloaded and installed in the background. Follow the job with get_job, "
        + "then check the result with get_table_backglasses.");
    return result;
  }

  //-------------------------------- table settings ---------------------------------------------------

  private Object updateTableSettings(McpArguments args) {
    Game game = requireGame(args.requireInt("id"));
    DirectB2STableSettings current = requireTableSettings(game);
    // a copy: the current settings are the cached entry, which must not change if saving fails
    DirectB2STableSettings settings = new DirectB2STableSettings(current);
    settings.setRom(current.getRom());

    List<String> updated = new ArrayList<>();
    choice(args, "hideGrill", VISIBILITY, settings::setHideGrill, updated);
    choice(args, "hideDMD", VISIBILITY, settings::setHideDMD, updated);
    choice(args, "startBackground", VISIBILITY, settings::setStartBackground, updated);
    bool(args, "hideB2SDMD", settings::setHideB2SDMD, updated);
    bool(args, "hideB2SBackglass", settings::setHideB2SBackglass, updated);
    choice(args, "startAsExe", START_AS_EXE, settings::setStartAsEXE, updated);
    choice(args, "ledType", TABLE_LED_TYPE, settings::setUsedLEDType, updated);
    choice(args, "dualMode", DUAL_MODE, settings::setDualMode, updated);
    choice(args, "glowing", GLOWING, settings::setGlowIndex, updated);
    bool(args, "glowBulbOn", settings::setGlowBulbOn, updated);
    skipFrames(args, "lampsSkipFrames", settings::setLampsSkipFrames, updated);
    skipFrames(args, "solenoidsSkipFrames", settings::setSolenoidsSkipFrames, updated);
    skipFrames(args, "giStringsSkipFrames", settings::setGiStringsSkipFrames, updated);
    skipFrames(args, "ledsSkipFrames", settings::setLedsSkipFrames, updated);
    choice(args, "formPosition", FORM_POSITION, settings::setFormToPosition, updated);
    bool(args, "formNoFocus", settings::setFormNoFocus, updated);
    if (updated.isEmpty()) {
      throw new McpToolException("Nothing to update: pass at least one setting, see get_backglass_settings.");
    }
    if (settings.isPluginUsed()) {
      List<String> ignored = updated.stream().filter(name -> !PLUGIN_SETTINGS.contains(name) || ("ledType".equals(name) && !settings.isLedTypeSupported())).toList();
      if (!ignored.isEmpty()) {
        throw new McpToolException("The B2S plugin of VPX 10.9 shows this backglass, it only supports "
            + PLUGIN_SETTINGS.stream().filter(name -> !"ledType".equals(name) || settings.isLedTypeSupported()).toList() + ". Not supported: " + ignored + ".");
      }
    }

    try {
      backglassService.checkTableSettingsWritable(game);
      backglassService.saveTableSettings(game, settings);
    }
    catch (Exception e) {
      throw new McpToolException("The backglass settings could not be saved: " + e.getMessage());
    }
    finally {
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.DIRECTB2S, null);
    }
    LOG.info("MCP: updated backglass settings of \"{}\": {}", game.getGameDisplayName(), updated);
    Map<String, Object> result = toTableSettings(game, settings);
    result.put("updated", updated);
    return result;
  }

  private Map<String, Object> toTableSettings(Game game, DirectB2STableSettings s) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("tableId", game.getId());
    m.put("tableName", game.getGameDisplayName());
    m.put("rom", s.getRom());
    m.put("b2sPluginUsed", s.isPluginUsed());
    m.put("hideGrill", VISIBILITY.name(s.getHideGrill()));
    m.put("hideDMD", VISIBILITY.name(s.getHideDMD()));
    m.put("startBackground", VISIBILITY.name(s.getStartBackground()));
    m.put("hideB2SDMD", s.isHideB2SDMD());
    m.put("hideB2SBackglass", s.isHideB2SBackglass());
    m.put("startAsExe", START_AS_EXE.name(s.getStartAsEXE()));
    m.put("ledType", TABLE_LED_TYPE.name(s.getUsedLEDType()));
    m.put("dualMode", DUAL_MODE.name(s.getDualMode()));
    m.put("glowing", GLOWING.name(s.getGlowIndex()));
    m.put("glowBulbOn", s.isGlowBulbOn());
    m.put("lampsSkipFrames", s.getLampsSkipFrames());
    m.put("solenoidsSkipFrames", s.getSolenoidsSkipFrames());
    m.put("giStringsSkipFrames", s.getGiStringsSkipFrames());
    m.put("ledsSkipFrames", s.getLedsSkipFrames());
    m.put("formPosition", FORM_POSITION.name(s.getFormToPosition()));
    m.put("formNoFocus", s.isFormNoFocus());
    return m;
  }

  //-------------------------------- server settings --------------------------------------------------

  private Object updateServerSettings(McpArguments args) {
    DirectB2ServerSettings settings = requireServerSettings();
    List<String> updated = new ArrayList<>();
    bool(args, "pluginsOn", settings::setPluginsOn, updated);
    bool(args, "showStartupError", settings::setShowStartupError, updated);
    bool(args, "disableFuzzyMatching", settings::setDisableFuzzyMatching, updated);
    bool(args, "extendedSearch", settings::setExtendedSearch, updated);
    choice(args, "defaultStartMode", START_MODE, settings::setDefaultStartMode, updated);
    bool(args, "hideGrill", settings::setHideGrillBoolean, updated);
    bool(args, "hideDMD", settings::setHideDMDBoolean, updated);
    bool(args, "hideB2SDMD", settings::setHideB2SDMD, updated);
    choice(args, "ledType", LED_TYPE, settings::setUsedLEDType, updated);
    choice(args, "formPosition", FORM_POSITION, settings::setFormToPosition, updated);
    bool(args, "formNoFocus", settings::setFormNoFocus, updated);
    if (updated.isEmpty()) {
      throw new McpToolException("Nothing to update: pass at least one setting, see get_backglass_server_settings.");
    }

    DirectB2ServerSettings saved;
    try {
      saved = backglassService.saveServerSettings(settings);
    }
    catch (Exception e) {
      throw new McpToolException("The backglass server settings could not be saved: " + e.getMessage());
    }
    LOG.info("MCP: updated backglass server settings: {}", updated);
    Map<String, Object> result = toServerSettings(saved != null ? saved : settings);
    result.put("updated", updated);
    return result;
  }

  private Map<String, Object> toServerSettings(DirectB2ServerSettings s) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("pluginsOn", s.isPluginsOn());
    m.put("showStartupError", s.isShowStartupError());
    m.put("disableFuzzyMatching", s.isDisableFuzzyMatching());
    m.put("extendedSearch", s.isExtendedSearch());
    m.put("defaultStartMode", START_MODE.name(s.getDefaultStartMode()));
    m.put("hideGrill", s.isHideGrill());
    m.put("hideDMD", s.isHideDMD());
    m.put("hideB2SDMD", s.isHideB2SDMD());
    m.put("ledType", LED_TYPE.name(s.getUsedLEDType()));
    m.put("formPosition", FORM_POSITION.name(s.getFormToPosition()));
    m.put("formNoFocus", s.isFormNoFocus());
    return m;
  }

  //-------------------------------- helpers ----------------------------------------------------------

  private Game requireGame(int id) {
    Game game = gameService.getGame(id);
    if (game == null) {
      throw new McpToolException("No table found for id " + id + ", use search_tables to look up the id.");
    }
    return game;
  }

  private DirectB2STableSettings requireTableSettings(Game game) {
    DirectB2STableSettings settings = backglassService.getTableSettings(game);
    if (settings == null) {
      throw new McpToolException("\"" + game.getGameDisplayName() + "\" has no ROM name, the backglass settings are stored per ROM.");
    }
    return settings;
  }

  private DirectB2ServerSettings requireServerSettings() {
    DirectB2ServerSettings settings = backglassService.getServerSettings();
    if (settings == null) {
      throw new McpToolException("No B2S backglass server settings found, is the backglass server installed?");
    }
    return settings;
  }

  private static void bool(McpArguments args, String name, Consumer<Boolean> setter, List<String> updated) {
    Boolean value = args.getBooleanOrNull(name);
    if (value != null) {
      setter.accept(value);
      updated.add(name);
    }
  }

  private static void choice(McpArguments args, String name, Choice choice, Consumer<Integer> setter, List<String> updated) {
    if (args.has(name)) {
      setter.accept(choice.value(name, args.getString(name)));
      updated.add(name);
    }
  }

  private static void skipFrames(McpArguments args, String name, Consumer<Integer> setter, List<String> updated) {
    Integer value = args.getInt(name);
    if (value != null) {
      if (value < 0 || value > MAX_SKIP_FRAMES) {
        throw new McpToolException("\"" + name + "\" must be between 0 and " + MAX_SKIP_FRAMES + ".");
      }
      setter.accept(value);
      updated.add(name);
    }
  }

  /**
   * Maps the readable names of an option to the numbers stored by the backglass server.
   */
  static final class Choice {
    private final Map<String, Integer> values = new LinkedHashMap<>();

    Choice(Object... nameValuePairs) {
      for (int i = 0; i < nameValuePairs.length; i += 2) {
        values.put((String) nameValuePairs[i], (Integer) nameValuePairs[i + 1]);
      }
    }

    List<String> names() {
      return List.copyOf(values.keySet());
    }

    int value(String argument, String name) {
      Integer value = name != null ? values.get(name.trim().toUpperCase(Locale.ROOT)) : null;
      if (value == null) {
        throw new McpToolException("Unknown value \"" + name + "\" for \"" + argument + "\", use one of " + names() + ".");
      }
      return value;
    }

    /**
     * @return the name of the stored value, NOT_SET for a value that is not offered
     */
    String name(int value) {
      return values.entrySet().stream().filter(e -> e.getValue() == value).map(Map.Entry::getKey).findFirst().orElse("NOT_SET");
    }
  }
}
