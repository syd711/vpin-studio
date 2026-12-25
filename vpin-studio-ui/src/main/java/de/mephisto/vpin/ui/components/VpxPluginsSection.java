package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Setting;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderKind;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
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
import java.util.List;
import java.util.Map;

/**
 * The plugin list of the VPX settings check, see {@link VpxSettingsCheckController}: one row per plugin with its
 * enabled state, the folder it reads (checked by the server) and its other settings in the VPinballX.ini.
 */
class VpxPluginsSection {
  private static final String KEY = "components.vpx.plugins.";

  /** the plugin a checked folder belongs to and the key of the folder in its section */
  private record PluginFolder(FolderKind kind, String pluginId, String key) {
  }

  /** in the order of the list, plugins with a folder are the first ones */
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

    /** adds the lookup, the path, the finding and the actions of a folder */
    void addFolderDetails(VBox parent, FolderCheck folder, VpxSettingsCheck check);
  }

  private final Actions actions;

  /** the rows the user opened or closed, by plugin id, kept over a refresh */
  private final Map<String, Boolean> expanded = new HashMap<>();

  /** the plugin ids as shown: the server lists enabled plugins first, but a changed row must not jump away */
  private List<String> order = List.of();

  VpxPluginsSection(Actions actions) {
    this.actions = actions;
  }

  /**
   * Uses the order of the server with the next {@link #create}.
   */
  void resetOrder() {
    order = List.of();
  }

  /**
   * @return the folders without a plugin in the list, e.g. the ones of the table browser
   */
  static List<FolderCheck> getOtherFolders(VpxSettingsCheck check, @Nullable VpxPlugins plugins) {
    return check.getFolders().stream()
        .filter(f -> plugins == null || plugins.getPlugins().stream().noneMatch(p -> findFolder(check, p) == f))
        .toList();
  }

  VBox create(VpxPlugins plugins, VpxSettingsCheck check) {
    List<Plugin> sorted = new ArrayList<>(plugins.getPlugins());
    List<String> previous = order;
    sorted.sort(Comparator.comparingInt(VpxPluginsSection::folderIndex)
        .thenComparingInt(p -> previous.contains(p.getId()) ? previous.indexOf(p.getId()) : Integer.MAX_VALUE));
    order = sorted.stream().map(Plugin::getId).toList();

    VBox rows = new VBox(10);
    rows.getChildren().add(VpxSettingsCheckController.hint(Messages.get(KEY + (sorted.isEmpty() ? "none" : "hint"))));
    for (Plugin plugin : sorted) {
      rows.getChildren().add(pluginRow(plugin, check));
    }
    return VpxSettingsCheckController.section(Messages.get(KEY + "view"), rows);
  }

  @Nullable
  private static PluginFolder findPluginFolder(Plugin plugin) {
    return PLUGIN_FOLDERS.stream().filter(f -> f.pluginId().equalsIgnoreCase(plugin.getId())).findFirst().orElse(null);
  }

  private static int folderIndex(Plugin plugin) {
    PluginFolder folder = findPluginFolder(plugin);
    return folder != null ? PLUGIN_FOLDERS.indexOf(folder) : PLUGIN_FOLDERS.size();
  }

  @Nullable
  private static FolderCheck findFolder(VpxSettingsCheck check, Plugin plugin) {
    PluginFolder folder = findPluginFolder(plugin);
    return folder == null ? null : check.getFolders().stream().filter(f -> f.getKind() == folder.kind()).findFirst().orElse(null);
  }

  /**
   * A collapsible plugin: header with name, id and states, the description, the folder and the other keys of the section
   * below. Plugins that use a folder or have changed settings are open.
   */
  private Node pluginRow(Plugin plugin, VpxSettingsCheck check) {
    FolderCheck folder = findFolder(check, plugin);
    PluginFolder pluginFolder = folder != null ? findPluginFolder(plugin) : null;
    boolean folderUsed = folder != null && VpxSettingsCheckController.isFolderUsed(folder);
    // the check box and the folder show these values already
    List<Setting> settings = plugin.getSettings().stream()
        .filter(s -> !s.getKey().equalsIgnoreCase("Enable"))
        .filter(s -> !folderUsed || !s.getKey().equalsIgnoreCase(pluginFolder.key()))
        .toList();
    long changed = settings.stream().filter(s -> !StringUtils.isEmpty(s.getValue())).count();

    FontIcon chevron = new FontIcon("mdi2c-chevron-right");
    chevron.setIconSize(18);
    chevron.getStyleClass().add("c-icon-muted");
    Label name = new Label(plugin.getName());
    name.getStyleClass().add("sm-text-bold");
    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox header = new HBox(8, chevron, name, VpxSettingsCheckController.small("[Plugin." + plugin.getId() + "]"), spacer);
    if (changed > 0) {
      header.getChildren().add(VpxSettingsCheckController.small(Messages.get(KEY + "changed", changed)));
    }
    if (folderUsed) {
      header.getChildren().add(VpxSettingsCheckController.small(Messages.get("components.vpx.check.setby." + folder.getSetBy().name())));
      header.getChildren().add(VpxSettingsCheckController.statusPill(folder.getStatus()));
    }
    header.setAlignment(Pos.CENTER_LEFT);
    Button toggle = new Button();
    toggle.getStyleClass().add("sm-section-header");
    toggle.setGraphic(header);
    toggle.setMaxWidth(Double.MAX_VALUE);
    toggle.setMnemonicParsing(false);

    VBox details = new VBox(8);
    details.setPadding(new Insets(0, 0, 0, 26));
    if (!StringUtils.isBlank(plugin.getDescription())) {
      String version = StringUtils.isBlank(plugin.getVersion()) ? "" : " (" + plugin.getVersion() + ")";
      details.getChildren().add(VpxSettingsCheckController.hint(plugin.getDescription() + version));
    }
    if (folderUsed) {
      VBox folderDetails = new VBox(4);
      actions.addFolderDetails(folderDetails, folder, check);
      details.getChildren().add(folderDetails);
    }
    if (!settings.isEmpty()) {
      GridPane grid = VpxSettingsCheckController.factGrid(240);
      int row = 0;
      for (Setting setting : settings) {
        Label value = StringUtils.isEmpty(setting.getValue())
            ? VpxSettingsCheckController.small(Messages.get(KEY + "default"))
            : VpxSettingsCheckController.mono(setting.getValue());
        VpxSettingsCheckController.addFact(grid, row++, setting.getKey(), value);
      }
      details.getChildren().add(grid);
    }
    details.managedProperty().bind(details.visibleProperty());
    details.visibleProperty().addListener((obs, o, visible) ->
        chevron.setIconLiteral(visible ? "mdi2c-chevron-down" : "mdi2c-chevron-right"));
    details.setVisible(false);
    details.setVisible(expanded.getOrDefault(plugin.getId(), folderUsed || changed > 0));
    toggle.setOnAction(e -> {
      details.setVisible(!details.isVisible());
      expanded.put(plugin.getId(), details.isVisible());
    });

    // next to the toggle button, not inside of it: a click must not open the row
    HBox.setHgrow(toggle, Priority.ALWAYS);
    HBox titleRow = new HBox(12, toggle, plugin.isInstalled() ? enabledCheckBox(plugin) : notInstalledPill());
    titleRow.setAlignment(Pos.CENTER_LEFT);

    VBox box = new VBox(8, titleRow, details);
    box.setId(plugin.getId());
    box.getStyleClass().add("sm-inset");
    box.setPadding(new Insets(10, 12, 10, 12));
    return box;
  }

  private CheckBox enabledCheckBox(Plugin plugin) {
    CheckBox checkBox = new CheckBox(Messages.get(KEY + "enabled"));
    checkBox.getStyleClass().add("sm-text");
    checkBox.setMinWidth(Region.USE_PREF_SIZE);
    checkBox.setSelected(plugin.isEnabled());
    checkBox.setTooltip(new Tooltip(Messages.get(KEY + "enable_tooltip")));
    checkBox.setOnAction(e -> actions.setPluginEnabled(plugin, checkBox));
    return checkBox;
  }

  private static Label notInstalledPill() {
    Label pill = VpxSettingsCheckController.pill(Messages.get(KEY + "not_installed"), "sm-pill-unknown");
    pill.setTooltip(new Tooltip(Messages.get(KEY + "not_installed_tooltip")));
    return pill;
  }
}
