package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.BackglassPluginStatus;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Setting;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderKind;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Severity;
import de.mephisto.vpin.ui.util.FilterPills;
import de.mephisto.vpin.ui.util.ThemeColors;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The plugin list of the VPX settings check, see {@link VpxSettingsCheckController}: filter pills to show a single
 * plugin and, sorted by name, one tile per plugin with its
 * enabled state, the folder it reads (checked by the server), the search order and its other settings in the
 * VPinballX.ini.
 */
public class VpxPluginsSection {
  private static final String KEY = "components.vpx.plugins.";
  private static final String UPDATE_AVAILABLE = "components.overview.status_update_available";

  /** same label column in every tile */
  private static final int LABEL_WIDTH = 130;

  /** the plugin a checked folder belongs to and the key of the folder in its section */
  private record PluginFolder(FolderKind kind, String pluginId, String key) {
  }

  private static final List<PluginFolder> PLUGIN_FOLDERS = List.of(
      new PluginFolder(FolderKind.PINMAME, "PinMAME", "PinMAMEPath"),
      new PluginFolder(FolderKind.ALTSOUND, "AltSound", "Folder"),
      new PluginFolder(FolderKind.SERUM, "Serum", "SerumPath"),
      new PluginFolder(FolderKind.VNI, "VNI", "VniPath"),
      new PluginFolder(FolderKind.PUP, "PUP", "PUPFolder"),
      new PluginFolder(FolderKind.DOF, "DOF", "DOFPath"));

  interface Actions {
    /** writes the state of the check box into the VPinballX.ini */
    void setPluginEnabled(Plugin plugin, CheckBox checkBox);

    /** the buttons next to the path of a folder, only the ones that apply */
    List<Button> createFolderButtons(FolderCheck folder, VpxSettingsCheck check);

    /** null if the folder has no finding that can be fixed */
    @Nullable
    Button createFixButton(FolderCheck folder, VpxSettingsCheck check);

    /** installs or updates a plugin that is not part of VPX */
    void installBackglassPlugin(BackglassPluginStatus status);

    void uninstallBackglassPlugin(BackglassPluginStatus status);
  }

  private final Actions actions;

  /** the tiles the user opened or closed, by plugin id, kept over a refresh */
  private final Map<String, Boolean> expanded = new HashMap<>();

  /** the plugin id of the selected filter pill, null for all plugins, kept over a refresh */
  @Nullable
  private String selectedPluginId;

  /** true if the filter pill of the plugins with an update is selected, kept over a refresh */
  private boolean updatesSelected;

  private List<BackglassPluginStatus> backglassPlugins = List.of();

  VpxPluginsSection(Actions actions) {
    this.actions = actions;
  }

  /**
   * @return the folders without a plugin in the list, e.g. the ones of the table browser
   */
  static List<FolderCheck> getOtherFolders(VpxSettingsCheck check, @Nullable VpxPlugins plugins) {
    return check.getFolders().stream()
        .filter(f -> plugins == null || plugins.getPlugins().stream().noneMatch(p -> findFolder(check, p) == f))
        .toList();
  }

  /**
   * @param backglassPlugins the versions of the backglass plugins that are not part of VPX, empty while they are loaded
   */
  VBox create(VpxPlugins plugins, VpxSettingsCheck check, List<BackglassPluginStatus> backglassPlugins) {
    this.backglassPlugins = backglassPlugins;
    List<Plugin> sorted = new ArrayList<>(plugins.getPlugins());
    for (BackglassPluginStatus status : backglassPlugins) {
      if (status.isSupported() && sorted.stream().noneMatch(p -> status.getPluginId().equalsIgnoreCase(p.getId()))) {
        sorted.add(createBackglassPlugin(status.getPluginId()));
      }
    }
    sorted.sort(Comparator.comparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER));

    VBox rows = new VBox(12);
    rows.getChildren().add(VpxSettingsCheckController.hint(Messages.get(KEY + (sorted.isEmpty() ? "none" : "hint"))));
    if (plugins.hasBackglassPluginConflict()) {
      rows.getChildren().add(VpxSettingsCheckController.findingRow(Severity.WARN, Messages.get(KEY + "backglass_conflict")));
    }
    Map<String, VBox> tiles = new LinkedHashMap<>();
    for (Plugin plugin : sorted) {
      tiles.put(plugin.getId(), pluginTile(plugin, plugins.findRenamedPlugin(plugin), check));
    }
    if (tiles.size() > 1) {
      rows.getChildren().add(filterPills(sorted, tiles, plugins));
    }
    rows.getChildren().addAll(tiles.values());
    return rows;
  }

  /**
   * "All", the plugins with an update (only if there are any) and one pill per plugin with a dot for its state, a plugin
   * pill shows only the tile of the plugin.
   */
  private Node filterPills(List<Plugin> plugins, Map<String, VBox> tiles, VpxPlugins vpxPlugins) {
    // e.g. another emulator without this plugin
    if (selectedPluginId != null && !tiles.containsKey(selectedPluginId)) {
      selectedPluginId = null;
    }
    long updates = plugins.stream().filter(this::isUpdateAvailable).count();
    if (updates == 0) {
      updatesSelected = false;
    }

    ToggleGroup group = new ToggleGroup();
    FlowPane pills = new FlowPane(8, 8);
    ToggleButton all = FilterPills.create(group, Messages.get("backglass.directb2s_admin.status_all"), null, plugins.size());
    all.setSelected(selectedPluginId == null && !updatesSelected);
    all.setOnAction(e -> {
      selectedPluginId = null;
      updatesSelected = false;
      applyFilter(tiles);
    });
    pills.getChildren().add(all);
    if (updates > 0) {
      ToggleButton updatesPill = FilterPills.create(group, Messages.get(UPDATE_AVAILABLE), ThemeColors.WARN, updates);
      updatesPill.setSelected(updatesSelected);
      updatesPill.setOnAction(e -> {
        selectedPluginId = null;
        updatesSelected = true;
        applyFilter(tiles);
      });
      pills.getChildren().add(updatesPill);
    }

    for (Plugin plugin : plugins) {
      boolean enabled = plugin.isInstalled() && plugin.isEnabled();
      boolean update = isUpdateAvailable(plugin);
      ToggleButton pill = FilterPills.create(group, plugin.getName(), update ? ThemeColors.WARN : enabled ? ThemeColors.OK : ThemeColors.DISABLED);
      Plugin renamed = vpxPlugins.findRenamedPlugin(plugin);
      String status = renamed != null ? Messages.get(KEY + "renamed", renamed.getName()) : Messages.get(getStatusKey(plugin));
      pill.setTooltip(new Tooltip(update ? status + " · " + Messages.get(UPDATE_AVAILABLE) : status));
      pill.setSelected(plugin.getId().equals(selectedPluginId));
      pill.setOnAction(e -> {
        selectedPluginId = plugin.getId();
        updatesSelected = false;
        applyFilter(tiles);
        openDetails(plugin.getId(), tiles.get(plugin.getId()));
      });
      pills.getChildren().add(pill);
    }
    applyFilter(tiles);
    return pills;
  }

  private void applyFilter(Map<String, VBox> tiles) {
    tiles.forEach((id, tile) -> {
      boolean visible = updatesSelected ? isUpdateAvailable(id) : selectedPluginId == null || selectedPluginId.equals(id);
      tile.setVisible(visible);
      tile.setManaged(visible);
    });
  }

  /** the details are the second child of a tile, see {@link #pluginTile}, tiles without details have only the header */
  private void openDetails(String pluginId, VBox tile) {
    if (tile.getChildren().size() > 1) {
      tile.getChildren().get(1).setVisible(true);
      expanded.put(pluginId, true);
    }
  }

  private boolean isUpdateAvailable(Plugin plugin) {
    return isUpdateAvailable(plugin.getId());
  }

  private boolean isUpdateAvailable(String pluginId) {
    return backglassPlugins.stream().anyMatch(s -> s.getPluginId().equalsIgnoreCase(pluginId) && hasUpdate(s));
  }

  /** true if the update can be installed, see {@link #backglassPluginButtons} */
  static boolean hasUpdate(BackglassPluginStatus status) {
    return status.isSupported() && status.isInstalled() && status.isUpdateAvailable() && status.getLatestVersion() != null;
  }

  @Nullable
  private static PluginFolder findPluginFolder(Plugin plugin) {
    return PLUGIN_FOLDERS.stream().filter(f -> f.pluginId().equalsIgnoreCase(plugin.getId())).findFirst().orElse(null);
  }

  @Nullable
  private static FolderCheck findFolder(VpxSettingsCheck check, Plugin plugin) {
    PluginFolder folder = findPluginFolder(plugin);
    return folder == null ? null : check.getFolders().stream().filter(f -> f.getKind() == folder.kind()).findFirst().orElse(null);
  }

  /**
   * A collapsible tile: name, id, description, folder state and the enabled check box in the header, the folder, its
   * search order and the other keys of the section below. Plugins that use a folder or have changed settings are open.
   *
   * @param renamed the installed plugin with the new name if VPX has renamed the plugin
   */
  private VBox pluginTile(Plugin plugin, @Nullable Plugin renamed, VpxSettingsCheck check) {
    FolderCheck folder = findFolder(check, plugin);
    PluginFolder pluginFolder = folder != null ? findPluginFolder(plugin) : null;
    boolean folderUsed = folder != null && VpxSettingsCheckController.isFolderUsed(folder);
    // the check box and the folder show these values already
    List<Setting> settings = plugin.getSettings().stream()
        .filter(s -> !s.getKey().equalsIgnoreCase("Enable"))
        .filter(s -> !folderUsed || !s.getKey().equalsIgnoreCase(pluginFolder.key()))
        .toList();
    long changed = settings.stream().filter(s -> !StringUtils.isEmpty(s.getValue())).count();

    GridPane details = new GridPane();
    details.getStyleClass().add("sm-plugin-details");
    ColumnConstraints labels = new ColumnConstraints();
    labels.setMinWidth(LABEL_WIDTH);
    labels.setPrefWidth(LABEL_WIDTH);
    ColumnConstraints values = new ColumnConstraints();
    values.setHgrow(Priority.ALWAYS);
    values.setMinWidth(0);
    details.getColumnConstraints().addAll(labels, values);
    if (folderUsed) {
      boolean fallback = isFallbackFolder(folder);
      addDetails(details, fallback ? "fallback_folder" : "folder", folderDetails(folder, check), 5);
      addDetails(details, "search_order", searchOrder(folder, pluginFolder), 0);
    }
    boolean pluginMissing = folder != null && !folderUsed && folder.getCode() != null;
    if (pluginMissing) {
      // e.g. the DOF plugin is off although DOF is installed
      VBox finding = new VBox(6, VpxSettingsCheckController.findingRow(folder.getCode().getSeverity(),
          VpxSettingsCheckController.findingText(folder.getCode(), folder.getArgs())));
      Button fix = actions.createFixButton(folder, check);
      if (fix != null) {
        finding.getChildren().add(fix);
      }
      details.add(finding, 0, details.getRowCount(), 2, 1);
    }
    if (!settings.isEmpty()) {
      addDetails(details, "settings", settingsGrid(settings), 4);
    }

    VBox tile = new VBox();
    tile.setId(plugin.getId());
    tile.getStyleClass().add("sm-plugin-tile");
    if (isUpdateAvailable(plugin)) {
      tile.getStyleClass().add("sm-plugin-tile-update");
    }
    tile.getChildren().add(header(plugin, renamed, folderUsed ? folder : null, pluginMissing || changed > 0, changed, details, check.getIni().isCreated()));
    if (!details.getChildren().isEmpty()) {
      tile.getChildren().add(details);
    }
    return tile;
  }

  private Node header(Plugin plugin, @Nullable Plugin renamed, @Nullable FolderCheck folder, boolean open, long changed, GridPane details, boolean editable) {
    FontIcon chevron = new FontIcon("mdi2c-chevron-right");
    chevron.setIconSize(18);
    chevron.getStyleClass().add("c-icon-muted");
    Button toggle = new Button(null, chevron);
    toggle.getStyleClass().add("sm-section-header");
    toggle.setMinWidth(Region.USE_PREF_SIZE);

    Label name = new Label(plugin.getName());
    name.getStyleClass().add("sm-title");
    // only the section is cut off if there is not enough space, e.g. because of the buttons of an update
    name.setMinWidth(Region.USE_PREF_SIZE);
    String section = "[Plugin." + plugin.getId() + "]";
    Label id = VpxSettingsCheckController.small(StringUtils.isBlank(plugin.getVersion()) ? section : plugin.getVersion() + " · " + section);
    id.setMinWidth(0);
    HBox nameRow = new HBox(8, name, id);
    if (VpxPlugins.PINVOL_LINK.equalsIgnoreCase(plugin.getId())) {
      Label experimental = VpxSettingsCheckController.pill(Messages.get("common.experimental"), "sm-pill-warn");
      experimental.setMinWidth(Region.USE_PREF_SIZE);
      nameRow.getChildren().add(1, experimental);
    }
    nameRow.setAlignment(Pos.BASELINE_LEFT);
    VBox title = new VBox(2, nameRow);
    if (!StringUtils.isBlank(plugin.getDescription())) {
      title.getChildren().add(VpxSettingsCheckController.hint(plugin.getDescription()));
    }
    HBox.setHgrow(title, Priority.ALWAYS);

    HBox header = new HBox(12, toggle, title);
    header.getStyleClass().add("sm-plugin-header");
    header.setAlignment(Pos.CENTER_LEFT);
    if (changed > 0) {
      header.getChildren().add(VpxSettingsCheckController.small(Messages.get(KEY + "changed", changed)));
    }
    if (folder != null) {
      header.getChildren().add(folderStatus(folder));
    }
    backglassPlugins.stream().filter(s -> s.getPluginId().equalsIgnoreCase(plugin.getId())).findFirst()
        .ifPresent(status -> header.getChildren().addAll(backglassPluginButtons(status)));
    header.getChildren().add(plugin.isInstalled() ? enabledCheckBox(plugin, editable) : renamed != null ? renamedPill(plugin, renamed) : notInstalledPill(plugin));

    if (details.getChildren().isEmpty()) {
      // keeps its space, so that the names of all tiles are aligned
      toggle.setVisible(false);
      return header;
    }
    details.managedProperty().bind(details.visibleProperty());
    details.visibleProperty().addListener((obs, o, visible) ->
        chevron.setIconLiteral(visible ? "mdi2c-chevron-down" : "mdi2c-chevron-right"));
    details.setVisible(false);
    details.setVisible(expanded.getOrDefault(plugin.getId(), folder != null || open));
    Runnable toggleDetails = () -> {
      details.setVisible(!details.isVisible());
      expanded.put(plugin.getId(), details.isVisible());
    };
    toggle.setOnAction(e -> toggleDetails.run());
    // only the title, a click on the check box must not open the tile
    title.setCursor(Cursor.HAND);
    title.setOnMouseClicked(e -> {
      if (e.getButton() == MouseButton.PRIMARY) {
        toggleDetails.run();
      }
    });
    return header;
  }

  /**
   * @param labelOffset moves the label down to the text of the first line of the value
   */
  private static void addDetails(GridPane details, String key, Node value, int labelOffset) {
    Label label = VpxSettingsCheckController.hint(Messages.get(KEY + key));
    GridPane.setValignment(label, VPos.TOP);
    GridPane.setMargin(label, new Insets(labelOffset, 0, 0, 0));
    details.addRow(details.getRowCount(), label, value);
  }

  /**
   * @return false for the plugins that read a single folder instead of the one next to the table first
   */
  private static boolean isFallbackFolder(FolderCheck folder) {
    return folder.getKind() != FolderKind.PINMAME && folder.getKind() != FolderKind.DOF;
  }

  private static Label folderStatus(FolderCheck folder) {
    boolean missing = folder.getFolder() != null && !folder.isExists();
    Severity severity = missing ? Severity.WARN : folder.getStatus();
    boolean tableFoldersOnly = severity == Severity.INFO && folder.getFolder() == null && isFallbackFolder(folder);
    String text = switch (severity) {
      case OK -> Messages.get(KEY + "folder_set");
      case WARN -> missing ? Messages.get(KEY + "folder_missing") : Messages.get("components.vpx.check.status_warn");
      case INFO -> Messages.get(tableFoldersOnly ? KEY + "table_folders_only" : "components.vpx.check.status_info");
    };
    String name = severity.name().toLowerCase(Locale.ROOT);
    Label status = new Label(text, VpxSettingsCheckController.severityIcon(severity));
    status.getStyleClass().addAll("sm-status", "sm-status-" + name);
    status.setMinWidth(Region.USE_PREF_SIZE);
    if (tableFoldersOnly) {
      Tooltip tooltip = new Tooltip(Messages.get(KEY + "table_folders_only_tooltip"));
      tooltip.setWrapText(true);
      tooltip.setMaxWidth(400);
      status.setTooltip(tooltip);
    }
    return status;
  }

  /**
   * The path with its buttons, where it is set and the finding of the check.
   */
  private Node folderDetails(FolderCheck folder, VpxSettingsCheck check) {
    // a read-only field: the path can be selected and copied
    TextField path = new TextField(folder.getFolder());
    path.getStyleClass().addAll("sm-text-field", "sm-mono");
    path.setPromptText(Messages.get("components.vpx.check.setby.NONE"));
    path.setEditable(false);
    path.setFocusTraversable(false);
    // takes the space the buttons leave, in a narrow panel the texts of the buttons are shortened
    path.setMinWidth(80);
    path.setPrefWidth(80);
    if (folder.getFolder() != null) {
      path.setTooltip(new Tooltip(folder.getFolder()));
    }
    HBox.setHgrow(path, Priority.ALWAYS);
    HBox pathRow = new HBox(6, path);
    pathRow.setAlignment(Pos.CENTER_LEFT);
    for (Button button : actions.createFolderButtons(folder, check)) {
      if (button.getText() != null) {
        button.setMinWidth(60);
      }
      pathRow.getChildren().add(button);
    }

    VBox box = new VBox(6, pathRow);
    String source = switch (folder.getSetBy()) {
      case VPINMAME -> Messages.get(KEY + "from_vpinmame");
      case INI, PREF_PATH -> Messages.get("components.vpx.check.setby." + folder.getSetBy().name());
      case NONE -> isFallbackFolder(folder) ? Messages.get(KEY + "table_files_only") : null;
    };
    if (source != null) {
      box.getChildren().add(VpxSettingsCheckController.small(source));
    }
    if (folder.getCode() != null) {
      box.getChildren().add(VpxSettingsCheckController.findingRow(folder.getCode().getSeverity(),
          VpxSettingsCheckController.findingText(folder.getCode(), folder.getArgs())));
    }
    Button fix = actions.createFixButton(folder, check);
    if (fix != null) {
      box.getChildren().add(fix);
    }
    return box;
  }

  /**
   * The places VPX looks in as numbered list, built from the "a → b (condition) → c" text of the folder kind.
   */
  private static Node searchOrder(FolderCheck folder, PluginFolder pluginFolder) {
    VBox steps = new VBox(4);
    int number = 1;
    for (String step : Messages.get("components.vpx.check.lookup." + folder.getKind().name()).split("\\s*→\\s*")) {
      int bracket = step.endsWith(")") ? step.indexOf(" (") : -1;
      String place = bracket > 0 ? step.substring(0, bracket) : step;
      String note = bracket > 0 ? step.substring(bracket + 2, step.length() - 1) : null;
      boolean iniKey = place.equals(pluginFolder.key()) || place.startsWith(pluginFolder.key() + "/");
      if (iniKey) {
        note = Messages.get(KEY + (!isFallbackFolder(folder) ? "step_ini" : folder.getFolder() != null ? "step_fallback" : "step_fallback_unset"));
      }

      Label index = VpxSettingsCheckController.hint(String.valueOf(number++));
      index.setMinWidth(12);
      // paths and ini keys are monospaced, descriptions like "VPinMAME folders" are not
      Label text = iniKey || place.contains("/") ? VpxSettingsCheckController.mono(place) : VpxSettingsCheckController.text(place);
      HBox row = new HBox(8, index, text);
      if (note != null) {
        row.getChildren().add(VpxSettingsCheckController.hint(note));
      }
      row.setAlignment(Pos.BASELINE_LEFT);
      steps.getChildren().add(row);
    }
    return steps;
  }

  /**
   * Two columns of "key … value" rows with a line below each one, long values (e.g. paths) use both columns.
   */
  private static Node settingsGrid(List<Setting> settings) {
    GridPane grid = new GridPane();
    grid.setHgap(28);
    for (int i = 0; i < 2; i++) {
      ColumnConstraints column = new ColumnConstraints();
      column.setPercentWidth(50);
      grid.getColumnConstraints().add(column);
    }
    int cell = 0;
    for (Setting setting : settings) {
      Label key = VpxSettingsCheckController.text(setting.getKey());
      key.setWrapText(false);
      key.setTooltip(new Tooltip(setting.getKey()));
      boolean unset = StringUtils.isEmpty(setting.getValue());
      Label value = unset ? VpxSettingsCheckController.hint(Messages.get(KEY + "default")) : VpxSettingsCheckController.path(setting.getValue());
      value.setWrapText(false);
      value.setMaxWidth(Region.USE_PREF_SIZE);
      if (unset) {
        value.setMinWidth(Region.USE_PREF_SIZE);
      }
      Region spacer = new Region();
      HBox.setHgrow(spacer, Priority.ALWAYS);
      HBox row = new HBox(8, key, spacer, value);
      row.setAlignment(Pos.CENTER_LEFT);
      row.getStyleClass().add("sm-setting-row");
      if (!unset && setting.getValue().length() > 20) {
        key.setMinWidth(Region.USE_PREF_SIZE);
        cell += cell % 2;
        grid.add(row, 0, cell / 2, 2, 1);
        cell += 2;
      }
      else {
        grid.add(row, cell % 2, cell / 2);
        cell++;
      }
    }
    return grid;
  }

  private static String getStatusKey(Plugin plugin) {
    if (!plugin.isInstalled()) {
      return KEY + (VpxPlugins.getReplacementOfRemovedPlugin(plugin) != null ? "removed" : "not_installed");
    }
    if (VpxPlugins.isBackglassPlugin(plugin.getId())) {
      return KEY + (plugin.isEnabled() ? "backglass_default" : "backglass_default_available");
    }
    return plugin.isEnabled() ? KEY + "enabled" : "backglass.directb2s_admin.status_disabled";
  }

  /** the VPinballX.ini only defines the default of the backglass plugins, the ini of a table can enable another one */
  private CheckBox enabledCheckBox(Plugin plugin, boolean editable) {
    boolean backglassPlugin = VpxPlugins.isBackglassPlugin(plugin.getId());
    CheckBox checkBox = new CheckBox(Messages.get(KEY + (backglassPlugin ? "backglass_default" : "enabled")));
    checkBox.getStyleClass().add("sm-text");
    checkBox.setMinWidth(Region.USE_PREF_SIZE);
    checkBox.setSelected(plugin.isEnabled());
    checkBox.setDisable(!editable);
    Tooltip tooltip = new Tooltip(Messages.get(KEY + (backglassPlugin ? "backglass_default_tooltip" : "enable_tooltip")));
    tooltip.setWrapText(true);
    tooltip.setMaxWidth(400);
    checkBox.setTooltip(tooltip);
    checkBox.setOnAction(e -> actions.setPluginEnabled(plugin, checkBox));
    return checkBox;
  }

  /** the name of a plugin that is not part of VPX */
  public static String getBackglassPluginName(String pluginId) {
    return VpxPlugins.B2S_PRO.equalsIgnoreCase(pluginId) ? "B2S Pro" : pluginId;
  }

  /** the tile to install the plugin, it is not part of VPX */
  private static Plugin createBackglassPlugin(String pluginId) {
    Plugin plugin = new Plugin();
    plugin.setId(pluginId);
    plugin.setName(getBackglassPluginName(pluginId));
    plugin.setDescription(Messages.get(KEY + pluginId.toLowerCase(Locale.ROOT) + ".description"));
    return plugin;
  }

  /**
   * The latest version and the buttons to install, update and uninstall a plugin that is not part of VPX.
   */
  private List<Node> backglassPluginButtons(BackglassPluginStatus status) {
    List<Node> nodes = new ArrayList<>();
    if (status.isSupported()) {
      String latest = status.getLatestVersion();
      boolean update = hasUpdate(status);
      Label version = VpxSettingsCheckController.small(latest == null ? Messages.get(KEY + (VpxPlugins.VPMU.equalsIgnoreCase(status.getPluginId()) ? "vpmu.component_missing" : "backglass_plugin.latest_unknown"))
          : status.isInstalled() && !status.isUpdateAvailable() ? Messages.get(KEY + "backglass_plugin.up_to_date")
          : update && !StringUtils.isBlank(status.getInstalledVersion()) ? status.getInstalledVersion() + " → " + latest
          : Messages.get(KEY + "backglass_plugin.latest", latest));
      version.setMinWidth(Region.USE_PREF_SIZE);
      if (latest == null && status.getLatestVersionError() != null) {
        version.setTooltip(new Tooltip(status.getLatestVersionError()));
      }
      if (update) {
        // below each other, the name of the plugin needs the space
        VBox updateInfo = new VBox(2, VpxSettingsCheckController.pill(Messages.get(UPDATE_AVAILABLE), "sm-pill-warn"), version);
        updateInfo.setAlignment(Pos.CENTER_RIGHT);
        updateInfo.setMinWidth(Region.USE_PREF_SIZE);
        nodes.add(updateInfo);
      }
      else {
        nodes.add(version);
      }
      if (latest != null && (!status.isInstalled() || status.isUpdateAvailable())) {
        Button install = smallButton(Messages.get(status.isInstalled() ? "common.update" : KEY + "backglass_plugin.install"), "sm-button");
        install.setTooltip(new Tooltip(status.getFolder()));
        install.setOnAction(e -> actions.installBackglassPlugin(status));
        nodes.add(install);
      }
    }
    if (status.isInstalled()) {
      Button uninstall = smallButton(Messages.get(KEY + "backglass_plugin.uninstall"), "sm-danger-button");
      uninstall.setTooltip(new Tooltip(status.getFolder()));
      uninstall.setOnAction(e -> actions.uninstallBackglassPlugin(status));
      nodes.add(uninstall);
    }
    return nodes;
  }

  private static Button smallButton(String text, String styleClass) {
    Button button = new Button(text);
    button.getStyleClass().addAll(styleClass, "sm-button-small");
    button.setMinWidth(Region.USE_PREF_SIZE);
    button.setMnemonicParsing(false);
    return button;
  }

  private static Label renamedPill(Plugin plugin, Plugin renamed) {
    return outdatedPill(Messages.get(KEY + "renamed", renamed.getName()),
        Messages.get(KEY + "renamed_tooltip", renamed.getName(), "[Plugin." + plugin.getId() + "]"));
  }

  /** for the section of a plugin that is not part of VPX anymore */
  private static Label outdatedPill(String text, String help) {
    Label pill = VpxSettingsCheckController.pill(text, "sm-pill-unknown");
    pill.setMinWidth(Region.USE_PREF_SIZE);
    Tooltip tooltip = new Tooltip(help);
    tooltip.setWrapText(true);
    tooltip.setMaxWidth(400);
    pill.setTooltip(tooltip);
    return pill;
  }

  private static Label notInstalledPill(Plugin plugin) {
    String replacement = VpxPlugins.getReplacementOfRemovedPlugin(plugin);
    if (replacement != null) {
      return outdatedPill(Messages.get(KEY + "removed"),
          Messages.get(KEY + "removed_tooltip", replacement, "[Plugin." + plugin.getId() + "]"));
    }
    Label pill = VpxSettingsCheckController.pill(Messages.get(KEY + "not_installed"), "sm-pill-unknown");
    pill.setTooltip(new Tooltip(Messages.get(KEY + "not_installed_tooltip")));
    return pill;
  }
}
