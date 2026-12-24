package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Setting;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Severity;
import de.mephisto.vpin.ui.Studio;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The plugins in the VPinballX.ini of a VPX 10.9 emulator with their settings, installed ones can be enabled and
 * disabled. Shown in the right panel of the VPX tab, see {@link TabVpxController}.
 */
public class VpxPluginsController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(VpxPluginsController.class);

  private static final String KEY = "components.vpx.plugins.";

  @FXML
  private ScrollPane root;

  @FXML
  private VBox content;

  @FXML
  private HBox tools;

  @FXML
  private Button refreshBtn;

  @Nullable
  private GameEmulatorRepresentation emulator;

  @Nullable
  private Runnable openIniAction;

  @Nullable
  private Runnable changeListener;

  /** the rows the user opened or closed, by plugin id, kept over a refresh */
  private final Map<String, Boolean> expanded = new HashMap<>();

  /** increased with every load, results of outdated loads are dropped */
  private int loadId;

  public ScrollPane getRoot() {
    return root;
  }

  public HBox getTools() {
    return tools;
  }

  public void setOpenIniAction(@Nullable Runnable openIniAction) {
    this.openIniAction = openIniAction;
  }

  /**
   * @param changeListener called after a plugin has been enabled or disabled
   */
  public void setChangeListener(@Nullable Runnable changeListener) {
    this.changeListener = changeListener;
  }

  /**
   * Shows the plugins of the given emulator, null clears the view.
   */
  public void setEmulator(@Nullable GameEmulatorRepresentation emulator) {
    this.emulator = emulator;
    refresh();
  }

  @FXML
  private void onRefresh() {
    refresh();
  }

  @FXML
  private void onOpenIni() {
    if (openIniAction != null) {
      openIniAction.run();
    }
  }

  private void refresh() {
    int id = ++loadId;
    GameEmulatorRepresentation target = emulator;
    refreshBtn.setDisable(true);
    content.setDisable(false);
    if (target == null) {
      content.getChildren().clear();
      return;
    }
    JFXFuture.supplyAsync(() -> client.getVpxService().getPlugins(target.getId()))
        .thenAcceptLater(plugins -> {
          if (id == loadId) {
            refreshBtn.setDisable(false);
            show(plugins);
          }
        })
        .onErrorLater(e -> {
          if (id == loadId) {
            LOG.error("Failed to load the VPX plugins: {}", e.getMessage(), e);
            refreshBtn.setDisable(false);
            content.getChildren().setAll(VpxSettingsCheckController.findingRow(Severity.WARN, Messages.get(KEY + "failed", e.getMessage())));
          }
        });
  }

  /**
   * Writes the new state into the VPinballX.ini, the check box is reset if that fails.
   */
  private void setPluginEnabled(Plugin plugin, CheckBox checkBox) {
    GameEmulatorRepresentation target = emulator;
    if (target == null) {
      return;
    }
    boolean enabled = checkBox.isSelected();
    List<String> order = content.getChildren().stream().map(Node::getId).toList();
    int id = ++loadId;
    refreshBtn.setDisable(true);
    content.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().setPluginEnabled(target.getId(), plugin.getId(), enabled))
        .thenAcceptLater(plugins -> {
          // another emulator may have been selected in the meantime
          if (id == loadId) {
            refreshBtn.setDisable(false);
            content.setDisable(false);
            // the server lists enabled plugins first, but the changed row must not jump away
            plugins.getPlugins().sort(Comparator.comparingInt(p -> order.indexOf(p.getId())));
            show(plugins);
            if (changeListener != null) {
              changeListener.run();
            }
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to change the VPX plugin {}: {}", plugin.getId(), e.getMessage(), e);
          if (id == loadId) {
            refreshBtn.setDisable(false);
            content.setDisable(false);
            checkBox.setSelected(!enabled);
          }
          WidgetFactory.showAlert(Studio.stage, Messages.get(KEY + "update_failed", plugin.getName()), e.getMessage());
        });
  }

  private void show(VpxPlugins plugins) {
    content.getChildren().clear();
    if (!plugins.isIniExists()) {
      String path = plugins.getIniPath() != null ? plugins.getIniPath() : "VPinballX.ini";
      content.getChildren().add(VpxSettingsCheckController.findingRow(Severity.INFO, VpxSettingsCheckController.findingText(Code.INI_NOT_CREATED, List.of(path))));
      return;
    }
    content.getChildren().add(VpxSettingsCheckController.hint(Messages.get(KEY + (plugins.getPlugins().isEmpty() ? "none" : "hint"))));
    for (Plugin plugin : plugins.getPlugins()) {
      content.getChildren().add(pluginRow(plugin));
    }
  }

  /**
   * A collapsible plugin: header with name, id and state, the description and all keys of the section below. Plugins
   * with changed settings are open.
   */
  private Node pluginRow(Plugin plugin) {
    long changed = plugin.getSettings().stream()
        .filter(s -> !StringUtils.isEmpty(s.getValue()) && !s.getKey().equalsIgnoreCase("Enable")).count();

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
    GridPane grid = VpxSettingsCheckController.factGrid(240);
    int row = 0;
    for (Setting setting : plugin.getSettings()) {
      Label value = StringUtils.isEmpty(setting.getValue())
          ? VpxSettingsCheckController.small(Messages.get(KEY + "default"))
          : VpxSettingsCheckController.mono(setting.getValue());
      VpxSettingsCheckController.addFact(grid, row++, setting.getKey(), value);
    }
    if (row > 0) {
      details.getChildren().add(grid);
    }
    details.managedProperty().bind(details.visibleProperty());
    details.visibleProperty().addListener((obs, o, visible) ->
        chevron.setIconLiteral(visible ? "mdi2c-chevron-down" : "mdi2c-chevron-right"));
    details.setVisible(false);
    details.setVisible(expanded.getOrDefault(plugin.getId(), changed > 0));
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
    checkBox.setOnAction(e -> setPluginEnabled(plugin, checkBox));
    return checkBox;
  }

  private static Label notInstalledPill() {
    Label pill = VpxSettingsCheckController.pill(Messages.get(KEY + "not_installed"), "sm-pill-unknown");
    pill.setTooltip(new Tooltip(Messages.get(KEY + "not_installed_tooltip")));
    return pill;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    refreshBtn.setDisable(true);
  }
}
