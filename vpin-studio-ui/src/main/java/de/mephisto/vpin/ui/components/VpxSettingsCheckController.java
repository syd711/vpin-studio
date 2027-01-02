package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.vpx.BackglassPluginStatus;
import de.mephisto.vpin.restclient.vpx.TablesFolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.RendererPriority;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Severity;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.components.screens.VpxWindowTarget;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FolderChooserDialog;
import de.mephisto.vpin.ui.util.SystemUtil;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.events.EventManager;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * View of the VPX settings check (#1135): which VPinballX.ini VPX reads, where it looks for each kind of file, which
 * renderer fills the display windows of VPX 10.9, the tables whose files VPX will not find and the plugins of VPX 10.9
 * with their folders ({@link VpxPluginsSection}). The only changes it offers are writing the recommended or own renderer priorities, the
 * recommended or own plugin folders and enabling or disabling plugins and changing the output mode, screen and display mode of the display windows. Every {@link View} is a tab in the right panel of the VPX tab, see {@link TabVpxController}; the summary of the left column is filled through {@link #setSummaryListener(Consumer)}.
 */
public class VpxSettingsCheckController {
  private final static Logger LOG = LoggerFactory.getLogger(VpxSettingsCheckController.class);

  private static final String KEY = "components.vpx.check.";

  /** the rows shown per finding of the tables folder check */
  private static final int MAX_FOLDER_ROWS = 200;

  /** the views in the order of their tabs */
  enum View {
    SETTINGS("components.vpx.check.caption"),
    PLUGINS("components.vpx.plugins.view"),
    FOLDERS("components.vpx.check.section_folders"),
    DISPLAYS("components.vpx.check.section_displays"),
    TABLES("components.vpx.check.section_tables");

    final String titleKey;

    View(String titleKey) {
      this.titleKey = titleKey;
    }
  }

  private record Pane(ScrollPane root, VBox content) {
    /** the scroll pane keeps its position as a fraction of this height */
    double getScrollRange() {
      return Math.max(0, content.getHeight() - root.getViewportBounds().getHeight());
    }
  }

  private final Map<View, Pane> panes = new EnumMap<>(View.class);

  /** true while the settings are checked or a change is written */
  private final BooleanProperty busy = new SimpleBooleanProperty(true);

  @Nullable
  private Consumer<Map<View, Boolean>> viewsListener;

  private final VpxPluginsSection pluginsSection = new VpxPluginsSection(new VpxPluginsSection.Actions() {
    @Override
    public void setPluginEnabled(Plugin plugin, CheckBox checkBox) {
      VpxSettingsCheckController.this.setPluginEnabled(plugin, checkBox);
    }

    @Override
    public List<Button> createFolderButtons(FolderCheck folder, VpxSettingsCheck check) {
      return VpxSettingsCheckController.this.createFolderButtons(folder, check);
    }

    @Override
    @Nullable
    public Button createFixButton(FolderCheck folder, VpxSettingsCheck check) {
      return VpxSettingsCheckController.this.createFixButton(folder, check);
    }

    @Override
    public void installBackglassPlugin(BackglassPluginStatus status) {
      VpxSettingsCheckController.this.installBackglassPlugin(status);
    }

    @Override
    public void uninstallBackglassPlugin(BackglassPluginStatus status) {
      VpxSettingsCheckController.this.uninstallBackglassPlugin(status);
    }
  });

  @Nullable
  private GameEmulatorRepresentation emulator;

  @Nullable
  private Runnable openIniAction;

  @Nullable
  private Consumer<VpxSettingsCheck> summaryListener;

  /** increased with every load, results of outdated loads are dropped */
  private int loadId;

  /** the backglass plugins of the current emulator that are not part of VPX, empty until they are loaded */
  private List<BackglassPluginStatus> backglassPlugins = List.of();

  /** the last check of the tables folder of the current emulator, only runs if the user starts it */
  @Nullable
  private TablesFolderCheck tablesFolderCheck;

  /** the findings of the tables view the user opened or closed, by finding code, kept over a refresh */
  private final Map<String, Boolean> expandedFindings = new HashMap<>();

  /** true if the check of the current emulator is shown, it stays visible while it is loaded again */
  private boolean loaded;

  VpxSettingsCheckController() {
    for (View view : View.values()) {
      VBox content = new VBox(22);
      content.setPadding(new Insets(18));
      ScrollPane root = new ScrollPane(content);
      root.setFitToWidth(true);
      root.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
      root.getStyleClass().add("sm-transparent-scroll");
      panes.put(view, new Pane(root, content));
    }
    showInAllViews(() -> hint(Messages.get(KEY + "no_emulator")));
  }

  public ScrollPane getRoot(View view) {
    return panes.get(view).root();
  }

  /**
   * @return the buttons of the toolbar above a view, every view needs its own ones
   */
  public HBox createTools() {
    FontIcon openIcon = new FontIcon("mdi2c-card-text-outline");
    openIcon.setIconSize(16);
    openIcon.getStyleClass().add("c-icon-white");
    Button openIniBtn = new Button(Messages.get(KEY + "open_ini"), openIcon);
    openIniBtn.getStyleClass().add("sm-button");
    openIniBtn.setMnemonicParsing(false);
    openIniBtn.setOnAction(e -> onOpenIni());

    FontIcon refreshIcon = new FontIcon("mdi2r-refresh");
    refreshIcon.setIconSize(16);
    refreshIcon.getStyleClass().add("c-icon-white");
    Button refreshBtn = new Button(null, refreshIcon);
    refreshBtn.getStyleClass().addAll("sm-button", "sm-button-icon");
    refreshBtn.setTooltip(new Tooltip(Messages.get(KEY + "refresh")));
    refreshBtn.disableProperty().bind(busy);
    refreshBtn.setOnAction(e -> refresh());

    HBox tools = new HBox(8, openIniBtn, refreshBtn);
    tools.setAlignment(Pos.CENTER_LEFT);
    return tools;
  }

  /**
   * Called with the views the selected emulator has, the value is true if the view shows a warning.
   */
  public void setViewsListener(@Nullable Consumer<Map<View, Boolean>> viewsListener) {
    this.viewsListener = viewsListener;
  }

  private void notifyViews(Map<View, Boolean> views) {
    if (viewsListener != null) {
      viewsListener.accept(views);
    }
  }

  private void setContentDisabled(boolean disabled) {
    panes.values().forEach(pane -> pane.content().setDisable(disabled));
  }

  private void showInAllViews(Supplier<Node> message) {
    panes.values().forEach(pane -> pane.content().getChildren().setAll(message.get()));
  }

  public void setOpenIniAction(@Nullable Runnable openIniAction) {
    this.openIniAction = openIniAction;
  }

  /**
   * Called with the result of every check, null while loading or if it failed.
   */
  public void setSummaryListener(@Nullable Consumer<VpxSettingsCheck> summaryListener) {
    this.summaryListener = summaryListener;
  }

  /**
   * Checks the given emulator, null clears the view.
   */
  public void setEmulator(@Nullable GameEmulatorRepresentation emulator) {
    if (emulator == null || this.emulator == null || emulator.getId() != this.emulator.getId()) {
      loaded = false;
      backglassPlugins = List.of();
      tablesFolderCheck = null;
    }
    this.emulator = emulator;
    refresh();
  }

  /**
   * Checks the current emulator again when the view is shown, e.g. because VPX has been started in the meantime. Skipped
   * while a check is running or a change is written, both end with the current values.
   */
  public void reload() {
    if (emulator != null && !busy.get()) {
      refresh();
    }
  }

  private void onOpenIni() {
    if (openIniAction != null) {
      openIniAction.run();
    }
  }

  /**
   * @param plugins      null if the emulator has no plugin list (VPX < 10.9) or if it could not be read
   * @param pluginsError the reason if the plugins could not be read
   */
  private record Result(@Nullable VpxSettingsCheck check, @Nullable VpxPlugins plugins, @Nullable String pluginsError) {
  }

  private static Result load(GameEmulatorRepresentation emulator) {
    VpxSettingsCheck check = client.getVpxService().getSettingsCheck(emulator.getId());
    if (VpxVersions.isVpx109(emulator.getEmulatorVersion())) {
      try {
        VpxPlugins plugins = client.getVpxService().getPlugins(emulator.getId());
        // without a VPinballX.ini there are no plugins to show, the check has the hint for it
        return new Result(check, plugins != null && plugins.isIniExists() ? plugins : null, null);
      }
      catch (Exception e) {
        LOG.error("Failed to load the VPX plugins: {}", e.getMessage(), e);
        return new Result(check, null, String.valueOf(e.getMessage()));
      }
    }
    return new Result(check, null, null);
  }

  private void refresh() {
    int id = ++loadId;
    notifySummary(null);
    GameEmulatorRepresentation target = emulator;
    busy.set(true);
    if (target == null) {
      setContentDisabled(false);
      showInAllViews(() -> hint(Messages.get(KEY + "no_emulator")));
      notifyViews(Map.of(View.SETTINGS, false));
      return;
    }

    if (!loaded) {
      setContentDisabled(false);
      showInAllViews(() -> {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(18, 18);
        HBox loading = new HBox(10, spinner, hint(Messages.get(KEY + "loading", target.getName())));
        loading.setAlignment(Pos.CENTER_LEFT);
        return loading;
      });
    }

    JFXFuture.supplyAsync(() -> load(target))
        .thenAcceptLater(result -> {
          if (id != loadId) {
            return;
          }
          setContentDisabled(false);
          showKeepingPosition(result);
          // last, a tab that is selected because another one is not shown anymore must not start the next check
          busy.set(false);
          notifySummary(result.check());
          if (result.plugins() != null) {
            loadBackglassPlugins(target, result, id);
          }
        })
        .onErrorLater(e -> {
          if (id != loadId) {
            return;
          }
          LOG.error("VPX settings check failed: {}", e.getMessage(), e);
          loaded = false;
          busy.set(false);
          setContentDisabled(false);
          showInAllViews(() -> findingRow(Severity.WARN, Messages.get(KEY + "failed", e.getMessage())));
        });
  }

  /**
   * Loaded after the check is shown, because the server may have to wait for GitHub.
   */
  private void loadBackglassPlugins(GameEmulatorRepresentation target, Result result, int id) {
    JFXFuture.supplyAsync(() -> client.getVpxService().getBackglassPlugins(target.getId()))
        .thenAcceptLater(plugins -> {
          if (id == loadId) {
            backglassPlugins = plugins;
            showKeepingPosition(result);
          }
        })
        .onErrorLater(e -> LOG.warn("Failed to load the status of the backglass plugins: {}", e.getMessage(), e));
  }

  private void installBackglassPlugin(BackglassPluginStatus status) {
    GameEmulatorRepresentation target = emulator;
    if (target == null) {
      return;
    }
    String key = "components.vpx.plugins.backglass_plugin." + (status.isInstalled() ? "update" : "install") + "_confirm";
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get(key, status.getLatestVersion(), target.getName(), VpxPluginsSection.getBackglassPluginName(status.getPluginId())), status.getFolder());
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      changeBackglassPlugin(target, status.getPluginId(), "install_failed", () -> {
        client.getVpxService().installBackglassPlugin(target.getId(), status.getPluginId());
        return client.getVpxService().getPlugins(target.getId());
      }, plugins -> offerBackglassPlugin(target, status, plugins));
    }
  }

  private void uninstallBackglassPlugin(BackglassPluginStatus status) {
    GameEmulatorRepresentation target = emulator;
    if (target == null) {
      return;
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("components.vpx.plugins.backglass_plugin.uninstall_confirm", target.getName(), VpxPluginsSection.getBackglassPluginName(status.getPluginId())),
        getPluginText(status, "uninstall_hint"), status.getFolder(), Messages.get("components.vpx.plugins.backglass_plugin.uninstall"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      changeBackglassPlugin(target, status.getPluginId(), "uninstall_failed", () -> {
        client.getVpxService().uninstallBackglassPlugin(target.getId(), status.getPluginId());
        return null;
      }, plugins -> {
      });
    }
  }

  private static String getPluginText(BackglassPluginStatus status, String key) {
    return Messages.get("components.vpx.plugins." + (VpxPlugins.isBackglassPlugin(status.getPluginId()) ? "backglass_plugin" : status.getPluginId().toLowerCase(Locale.ROOT)) + "." + key);
  }

  /**
   * The plugin is off after its installation. Not asked for an update of a plugin that has been disabled.
   *
   * @param status the status before the installation
   */
  private void offerBackglassPlugin(GameEmulatorRepresentation target, BackglassPluginStatus status, @Nullable VpxPlugins plugins) {
    boolean conflict = plugins != null && VpxPlugins.isBackglassPlugin(status.getPluginId()) && plugins.hasBackglassPluginConflict();
    boolean used = plugins == null || !plugins.isIniCreated() || (!conflict
        && plugins.getPlugins().stream().anyMatch(p -> status.getPluginId().equalsIgnoreCase(p.getId()) && p.isEnabled()));
    if (used || status.isInstalled()) {
      return;
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("components.vpx.plugins.backglass_plugin.enable_confirm", target.getName(), VpxPluginsSection.getBackglassPluginName(status.getPluginId())),
        getPluginText(status, "enable_hint"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      changeBackglassPlugin(target, status.getPluginId(), "enable_failed", () -> client.getVpxService().setPluginEnabled(target.getId(), status.getPluginId(), true), p -> {
      });
    }
  }

  /**
   * Runs a change on the server and checks the settings again.
   *
   * @param whenDone called with the result of the change before the check is started
   */
  private void changeBackglassPlugin(GameEmulatorRepresentation target, String pluginId, String errorKey, Supplier<@Nullable VpxPlugins> change, Consumer<@Nullable VpxPlugins> whenDone) {
    int id = ++loadId;
    busy.set(true);
    setContentDisabled(true);
    JFXFuture.supplyAsync(change::get)
        .thenAcceptLater(plugins -> {
          EventManager.getInstance().notify3rdPartyVersionUpdate(ComponentType.b2sbackglass);
          if (id == loadId) {
            whenDone.accept(plugins);
          }
          // unless the next change has been started or another emulator has been selected
          if (id == loadId) {
            refresh();
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to change the {} plugin: {}", pluginId, e.getMessage(), e);
          if (id == loadId) {
            refresh();
          }
          WidgetFactory.showAlert(Studio.stage, Messages.get("components.vpx.plugins.backglass_plugin." + errorKey, VpxPluginsSection.getBackglassPluginName(pluginId)), e.getMessage());
        });
  }

  /**
   * Writes the new state into the VPinballX.ini and runs the check again: it depends on the enabled plugins. The check
   * box is reset if that fails.
   */
  private void setPluginEnabled(Plugin plugin, CheckBox checkBox) {
    GameEmulatorRepresentation target = emulator;
    if (target == null) {
      return;
    }
    boolean enabled = checkBox.isSelected();
    int id = ++loadId;
    busy.set(true);
    setContentDisabled(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().setPluginEnabled(target.getId(), plugin.getId(), enabled))
        .thenAcceptLater(plugins -> {
          // these components are not needed if all VPX emulators use the plugins
          for (ComponentType type : List.of(ComponentType.vpinmame, ComponentType.b2sbackglass, ComponentType.freezy, ComponentType.flexdmd)) {
            EventManager.getInstance().notify3rdPartyVersionUpdate(type);
          }
          // another emulator may have been selected in the meantime
          if (id == loadId) {
            refresh();
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to change the VPX plugin {}: {}", plugin.getId(), e.getMessage(), e);
          if (id == loadId) {
            busy.set(false);
            setContentDisabled(false);
            checkBox.setSelected(!enabled);
          }
          WidgetFactory.showAlert(Studio.stage, Messages.get("components.vpx.plugins.update_failed", plugin.getName()), e.getMessage());
        });
  }

  private void notifySummary(@Nullable VpxSettingsCheck check) {
    if (summaryListener != null) {
      summaryListener.accept(check);
    }
  }

  //------------------------------------------- sections -------------------------------------------------------------

  /**
   * Keeps the scroll position in pixels: the scroll pane keeps it as a fraction, so that a changed height would move the
   * plugin that has just been enabled or disabled.
   */
  private void showKeepingPosition(Result result) {
    Map<View, Double> positions = new EnumMap<>(View.class);
    panes.forEach((view, pane) -> positions.put(view, loaded ? pane.root().getVvalue() * pane.getScrollRange() : 0));
    show(result);
    panes.forEach((view, pane) -> {
      pane.root().applyCss();
      pane.root().layout();
      double range = pane.getScrollRange();
      pane.root().setVvalue(range > 0 ? Math.clamp(positions.get(view) / range, 0, 1) : 0);
    });
  }

  /**
   * Fills the views and reports the ones the VPX version has: before VPX 10.8.1 only the settings file, before VPX 10.9
   * no plugin list and no display windows.
   */
  private void show(Result result) {
    VpxSettingsCheck check = result.check();
    loaded = check != null;
    if (check == null) {
      showInAllViews(() -> hint(Messages.get(KEY + "failed", "-")));
      return;
    }
    panes.values().forEach(pane -> pane.content().getChildren().clear());
    Map<View, Boolean> views = new LinkedHashMap<>();

    addToView(View.SETTINGS, iniSection(check));
    views.put(View.SETTINGS, check.getFindings().stream().anyMatch(f -> f.getCode() == Code.LAUNCH_OPTION_UNRESOLVED || getIniFixText(f.getCode()) != null));
    if (!check.isPluginsSupported()) {
      addToView(View.SETTINGS, findingRow(Severity.INFO, Messages.get(KEY + "no_plugins")));
      addToView(View.TABLES, tablesFolderSection());
      views.put(View.TABLES, false);
      notifyViews(views);
      return;
    }

    boolean locked = !check.getIni().isCreated();
    List<FolderCheck> otherFolders = VpxPluginsSection.getOtherFolders(check, result.plugins());
    if (check.isDefaultsEnabled()) {
      if (locked) {
        addToView(View.PLUGINS, iniMissingRow("plugins_ini_missing", check));
      }
      if (result.plugins() != null) {
        addToView(View.PLUGINS, pluginsSection.create(result.plugins(), check, backglassPlugins));
      }
      else if (result.pluginsError() != null) {
        addToView(View.PLUGINS, findingRow(Severity.WARN, Messages.get("components.vpx.plugins.failed", result.pluginsError())));
      }
      views.put(View.PLUGINS, result.pluginsError() != null
          || (result.plugins() != null && result.plugins().hasBackglassPluginConflict())
          || (result.plugins() != null && backglassPlugins.stream().anyMatch(VpxPluginsSection::hasUpdate))
          || check.getFolders().stream().anyMatch(f -> !otherFolders.contains(f) && hasWarning(f)));
    }
    if (!otherFolders.isEmpty()) {
      if (locked && otherFolders.stream().anyMatch(f -> f.getKind() != VpxSettingsCheck.FolderKind.TABLES)) {
        addToView(View.FOLDERS, iniMissingRow("plugins_ini_missing", check));
      }
      addToView(View.FOLDERS, foldersSection(otherFolders, check));
      views.put(View.FOLDERS, otherFolders.stream().anyMatch(VpxSettingsCheckController::hasWarning));
    }
    if (!check.getDisplays().isEmpty()) {
      addToView(View.DISPLAYS, displaysSection(check));
      views.put(View.DISPLAYS, check.getDisplays().stream().anyMatch(d -> d.getStatus() == Severity.WARN));
    }
    if (check.getTables() != null) {
      addToView(View.TABLES, tablesSection(check.getTables()));
      addToView(View.TABLES, tablesFolderSection());
      views.put(View.TABLES, !check.getTables().getFindings().isEmpty());
    }
    notifyViews(views);
  }

  private void addToView(View view, Node node) {
    panes.get(view).content().getChildren().add(node);
  }

  private static boolean hasWarning(FolderCheck folder) {
    return folder.getCode() != null && folder.getCode().getSeverity() == Severity.WARN;
  }

  private VBox iniSection(VpxSettingsCheck check) {
    VpxSettingsCheck.IniInfo ini = check.getIni();
    GridPane grid = factGrid();
    int row = 0;

    // path + state + actions
    VBox file = new VBox(4);
    if (ini.getPath() != null) {
      file.getChildren().add(path(ini.getPath()));
      HBox state = new HBox(10, small(Messages.get(KEY + (ini.isExists() ? "exists" : "created_on_first_start"))));
      state.setAlignment(Pos.CENTER_LEFT);
      if (SystemUtil.isFolderActionSupported()) {
        File f = new File(ini.getPath());
        if (ini.isExists()) {
          state.getChildren().add(link(Messages.get(KEY + "open"), () -> onOpenIni()));
        }
        state.getChildren().add(folderButton(f.getParentFile()));
      }
      file.getChildren().add(state);
    }
    else {
      file.getChildren().add(text(Messages.get(KEY + "unknown")));
    }
    addFact(grid, row++, Messages.get(KEY + "ini"), file);

    String source = ini.getSource() != null ? Messages.get(KEY + "source." + ini.getSource().name()) : Messages.get(KEY + "unknown");
    addFact(grid, row++, Messages.get(KEY + "source"), text(source));

    Label launchLine = StringUtils.isEmpty(ini.getLaunchOption()) ? text(Messages.get(KEY + "none")) : mono(ini.getLaunchOption());
    addFact(grid, row++, Messages.get(KEY + "launch_line"), launchLine);

    if (!ini.getIgnoredInis().isEmpty()) {
      VBox ignored = new VBox(6);
      DateTimeFormatter format = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(Locale.getDefault());
      for (VpxSettingsCheck.IgnoredIni ignoredIni : ini.getIgnoredInis()) {
        String changed = format.format(Instant.ofEpochMilli(ignoredIni.getLastModified()).atZone(ZoneId.systemDefault()));
        HBox meta = new HBox(10, small(Messages.get(KEY + "changed", changed)));
        meta.setAlignment(Pos.CENTER_LEFT);
        if (SystemUtil.isFolderActionSupported()) {
          File f = new File(ignoredIni.getPath());
          meta.getChildren().add(folderButton(f.getParentFile()));
        }
        ignored.getChildren().add(new VBox(2, path(ignoredIni.getPath()), meta));
      }
      addFact(grid, row++, Messages.get(KEY + "ignored_inis"), ignored);
    }

    VBox section = new VBox(10, grid);
    if (ini.isExists() && !ini.isCreated()) {
      section.getChildren().add(iniMissingRow("plugins_ini_missing", check));
    }
    for (VpxSettingsCheck.Finding finding : check.getFindings()) {
      if (finding.getCode() == Code.INI_NOT_CREATED || finding.getCode() == Code.LAUNCH_OPTION_UNRESOLVED || finding.getCode() == Code.INI_IGNORED
          || finding.getCode() == Code.INPUT_SENSORS_UNSET) {
        section.getChildren().add(findingRow(finding.getSeverity(), findingText(finding.getCode(), finding.getArgs())));
      }
      else if (getIniFixText(finding.getCode()) != null) {
        Button fix = fixButton(Messages.get(KEY + getIniFixText(finding.getCode())));
        fix.setOnAction(e -> onFix(fix, finding.getCode(), VpxSettingsCheck.getFixDescription(finding.getCode(), finding.getArgs())));
        section.getChildren().add(new VBox(6, findingRow(finding.getSeverity(), findingText(finding.getCode(), finding.getArgs())), fix));
      }
    }
    return section;
  }

  /**
   * @return the key of the button text for the findings of the settings file with a fix, null for all others
   */
  @Nullable
  private static String getIniFixText(Code code) {
    return switch (code) {
      case INPUT_SETTINGS_IGNORED -> "copy_input_settings";
      case INPUT_SETTINGS_LEGACY -> "import_input_settings";
      case SOUND_DEVICE_INVALID -> "reset_sound_device";
      default -> null;
    };
  }

  /**
   * The folders without a plugin row: the ones of the table browser and, without a plugin list, all of them.
   */
  private Node foldersSection(List<FolderCheck> folders, VpxSettingsCheck check) {
    VBox rows = new VBox();
    rows.getStyleClass().add("sm-inset");
    for (FolderCheck folder : folders) {
      rows.getChildren().add(folderRow(folder, check));
    }
    return rows;
  }

  private Node folderRow(FolderCheck folder, VpxSettingsCheck check) {
    String kind = folder.getKind().name();
    VBox row = new VBox(4);
    row.getStyleClass().add("sm-row");
    row.setPadding(new Insets(8, 10, 8, 10));

    // kind, set by, status
    Label name = new Label(Messages.get(KEY + "kind." + kind));
    name.getStyleClass().add("sm-text-bold");
    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox header = new HBox(10, name, spacer);
    header.setAlignment(Pos.CENTER_LEFT);
    if (!isFolderUsed(folder)) {
      header.getChildren().add(pill(Messages.get(KEY + "plugin_off"), "sm-pill-unknown"));
    }
    else {
      header.getChildren().add(small(Messages.get(KEY + "setby." + folder.getSetBy().name())));
      header.getChildren().add(statusPill(folder.getStatus()));
    }
    row.getChildren().add(header);

    if (isFolderUsed(folder)) {
      addFolderDetails(row, folder, check);
    }
    return row;
  }

  /**
   * @return false if the plugin is disabled, VPX uses the ROM folders without the PinMAME plugin too
   */
  static boolean isFolderUsed(FolderCheck folder) {
    return folder.isPluginEnabled() || folder.getKind() == VpxSettingsCheck.FolderKind.PINMAME;
  }

  private void addFolderDetails(VBox row, FolderCheck folder, VpxSettingsCheck check) {
    String kind = folder.getKind().name();
    Label lookup = hint(Messages.get(KEY + "looks_in", Messages.get(KEY + "lookup." + kind)));
    row.getChildren().add(lookup);

    // the fallback folder with its actions, only the plugin folders can be changed and a disabled plugin does not use it
    boolean tableFolders = folder.getKind() == VpxSettingsCheck.FolderKind.TABLES;
    if (folder.getFolder() != null || !tableFolders) {
      Label path = folder.getFolder() != null ? path(folder.getFolder()) : small(Messages.get(KEY + "no_fallback"));
      path.setMinWidth(0);
      path.setMaxWidth(Double.MAX_VALUE);
      HBox.setHgrow(path, Priority.ALWAYS);
      HBox fallback = new HBox(8, path);
      fallback.setAlignment(Pos.CENTER_LEFT);
      if (folder.getFolder() != null && !folder.isExists()) {
        fallback.getChildren().add(pill(Messages.get(KEY + "folder_missing"), "sm-pill-warn"));
      }
      Button select = createSelectButton(folder, check);
      if (select != null) {
        fallback.getChildren().add(small(select));
      }
      Button open = createOpenButton(folder);
      if (open != null) {
        fallback.getChildren().add(open);
      }
      row.getChildren().add(fallback);
    }

    FlowPane actions = new FlowPane(8, 8);
    Button use = createUseVpinMameButton(folder, check);
    if (use != null) {
      actions.getChildren().add(small(use));
    }
    if (folder.getCode() != null) {
      row.getChildren().add(findingRow(folder.getCode().getSeverity(), findingText(folder.getCode(), folder.getArgs())));
    }
    Button fix = createFixButton(folder, check);
    if (fix != null) {
      actions.getChildren().addFirst(small(fix));
    }
    if (!actions.getChildren().isEmpty()) {
      VBox.setMargin(actions, new Insets(4, 0, 0, 0));
      row.getChildren().add(actions);
    }
  }

  /**
   * The buttons next to the folder of a plugin tile, only the ones that apply.
   */
  private List<Button> createFolderButtons(FolderCheck folder, VpxSettingsCheck check) {
    Button open = createOpenButton(folder);
    if (open != null) {
      // icon only, the row has up to three buttons
      open.setTooltip(new Tooltip(open.getText()));
      open.setText(null);
      open.getStyleClass().remove("sm-button-small");
      open.getStyleClass().add("sm-button-icon");
      ((FontIcon) open.getGraphic()).setIconSize(16);
    }
    return Stream.of(createUseVpinMameButton(folder, check), createSelectButton(folder, check), open)
        .filter(Objects::nonNull)
        .toList();
  }

  /**
   * @return null if the folder can not be changed: the one of the table browser or of a disabled plugin
   */
  @Nullable
  private Button createSelectButton(FolderCheck folder, VpxSettingsCheck check) {
    if (!folder.isPluginEnabled() || folder.getKind() == VpxSettingsCheck.FolderKind.TABLES) {
      return null;
    }
    Button select = button(Messages.get("pref.client.select.folder"));
    select.setDisable(!check.getIni().isCreated());
    select.setOnAction(e -> onSelectFolder(select, folder));
    return select;
  }

  /**
   * @return null if there is no VPinMAME folder the plugin could use
   */
  @Nullable
  private Button createUseVpinMameButton(FolderCheck folder, VpxSettingsCheck check) {
    if (folder.getVpinMameFolder() == null) {
      return null;
    }
    String version = folder.getVpinMameVersion();
    Button use = button(version != null ? Messages.get(KEY + "use_vpx_folder", version) : Messages.get(KEY + "use_vpinmame_folder"));
    use.setTooltip(new Tooltip(folder.getVpinMameFolder()));
    use.setDisable(!check.getIni().isCreated());
    use.setOnAction(e -> onUseVpinMameFolder(use, folder));
    return use;
  }

  /**
   * @return null if the folder does not exist or can not be opened from this machine
   */
  @Nullable
  private static Button createOpenButton(FolderCheck folder) {
    if (folder.getFolder() == null || !folder.isExists() || folder.getKind() == VpxSettingsCheck.FolderKind.TABLES
        || !SystemUtil.isFolderActionSupported()) {
      return null;
    }
    return folderButton(new File(folder.getFolder()));
  }

  /**
   * @return null if the folder has no finding the server can fix
   */
  @Nullable
  private Button createFixButton(FolderCheck folder, VpxSettingsCheck check) {
    String change = folder.getCode() != null ? VpxSettingsCheck.getFixDescription(folder.getCode(), folder.getArgs()) : null;
    if (change == null) {
      return null;
    }
    Button fix = fixButton(Messages.get("validation.emulator.action.fix"));
    fix.setDisable(!check.getIni().isCreated());
    fix.setOnAction(e -> onFix(fix, folder.getCode(), change));
    return fix;
  }

  /**
   * Selects a folder of the server (with the remote folder chooser if the Studio runs on another machine), writes it
   * into the VPinballX.ini and shows the new check.
   */
  private void onSelectFolder(Button button, FolderCheck folder) {
    GameEmulatorRepresentation target = emulator;
    if (target == null) {
      return;
    }
    String title = Messages.get("dialog.choose_folder") + " - " + Messages.get(KEY + "kind." + folder.getKind().name());
    FolderRepresentation selection = FolderChooserDialog.open(Studio.stage, title, folder.getFolder(), false);
    if (selection != null) {
      setFolder(target, button, folder, selection.getPath());
    }
  }

  /**
   * Uses the VPinMAME folder of an older VPX installation as fallback.
   */
  private void onUseVpinMameFolder(Button button, FolderCheck folder) {
    GameEmulatorRepresentation target = emulator;
    if (target == null) {
      return;
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage,
        Messages.get(KEY + "use_folder_title", Messages.get(KEY + "kind." + folder.getKind().name())),
        folder.getVpinMameFolder(), Messages.get(KEY + "apply_priorities_text"), Messages.get("common.apply"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      setFolder(target, button, folder, folder.getVpinMameFolder());
    }
  }

  private void setFolder(GameEmulatorRepresentation target, Button button, FolderCheck folder, String path) {
    int id = ++loadId;
    button.setDisable(true);
    busy.set(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().setPluginFolder(target.getId(), folder.getKind(), path))
        .thenAcceptLater(updated -> {
          if (id != loadId) {
            return;
          }
          refresh();
        })
        .onErrorLater(e -> {
          LOG.error("Failed to set the {} folder: {}", folder.getKind(), e.getMessage(), e);
          if (id == loadId) {
            button.setDisable(false);
            busy.set(false);
          }
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("validation.emulator.action.fix_failed", e.getMessage()));
        });
  }

  /**
   * Writes the recommended folder into the VPinballX.ini and runs the check again.
   */
  private void onFix(Button button, Code code, String change) {
    GameEmulatorRepresentation target = emulator;
    if (target == null) {
      return;
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("validation.emulator.action.fix_title"),
        change, Messages.get(KEY + "apply_priorities_text"), Messages.get("validation.emulator.action.fix"));
    if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
      return;
    }
    button.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().fixSetting(target.getId(), code))
        .thenAcceptLater(fixed -> {
          // another emulator may have been selected in the meantime, its check is already running
          if (emulator != null && emulator.getId() == target.getId()) {
            refresh();
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to fix {}: {}", code, e.getMessage(), e);
          button.setDisable(false);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("validation.emulator.action.fix_failed", e.getMessage()));
        });
  }

  private static Button fixButton(String text) {
    FontIcon icon = new FontIcon("mdi2a-auto-fix");
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-white");
    Button button = new Button(text);
    button.getStyleClass().add("sm-button");
    button.setGraphic(icon);
    button.setMnemonicParsing(false);
    return button;
  }

  /**
   * The display windows of VPX 10.9 and the order of their renderers, with the action to write the recommended
   * priorities when renderers tie.
   */
  private Node displaysSection(VpxSettingsCheck check) {
    VBox box = new VBox(10);
    box.getChildren().add(hint(Messages.get(KEY + "displays_hint")));
    boolean configurable = check.getIni().isCreated();
    if (!configurable) {
      box.getChildren().add(iniMissingRow("windows_ini_missing", check));
    }
    VBox rows = new VBox();
    rows.getStyleClass().add("sm-inset");
    for (DisplayCheck display : check.getDisplays()) {
      rows.getChildren().add(displayRow(display, check));
    }
    box.getChildren().add(rows);

    List<DisplayCheck> tied = check.getDisplays().stream().filter(DisplayCheck::hasPriorityTie).toList();
    FlowPane actions = new FlowPane(8, 8);
    if (!tied.isEmpty()) {
      Button apply = fixButton(Messages.get(KEY + "apply_priorities"));
      apply.setDisable(!configurable);
      apply.setOnAction(e -> onApplyPriorities(check, tied));
      actions.getChildren().add(apply);
    }
    FontIcon icon = new FontIcon("mdi2t-tune");
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-white");
    Button configure = new Button(Messages.get(KEY + "configure_priorities"), icon);
    configure.getStyleClass().add("sm-button");
    configure.setMnemonicParsing(false);
    configure.setDisable(!configurable);
    configure.setOnAction(e -> onConfigurePriorities(check));
    actions.getChildren().add(configure);
    box.getChildren().add(actions);
    return box;
  }

  private Node displayRow(DisplayCheck display, VpxSettingsCheck check) {
    String window = display.getWindow().name();
    VBox row = new VBox(4);
    row.getStyleClass().add("sm-row");
    row.setPadding(new Insets(8, 10, 8, 10));

    Label name = new Label(Messages.get(KEY + "window." + window));
    name.getStyleClass().add("sm-text-bold");
    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox header = new HBox(10, name, spacer);
    header.setAlignment(Pos.CENTER_LEFT);
    ComboBox<Integer> output = outputCombo(check, display);
    if (!display.isEnabled()) {
      header.getChildren().add(output);
      row.getChildren().add(header);
      row.getChildren().add(small(Messages.get(KEY + "window_off_hint", window, display.getWindow().getOutputKey())));
      row.getChildren().add(screensButton(check, display));
      return row;
    }
    if (display.getOutputMode() == 1) {
      FontIcon icon = new FontIcon("mdi2m-monitor");
      icon.setIconSize(16);
      icon.getStyleClass().add("c-icon-white");
      Button options = new Button(Messages.get(KEY + "window_options"), icon);
      options.getStyleClass().add("sm-button");
      options.setMnemonicParsing(false);
      options.setMinWidth(Region.USE_PREF_SIZE);
      options.setDisable(!check.getIni().isCreated());
      options.setOnAction(e -> onWindowOptions(check, display));
      header.getChildren().addAll(statusPill(display.getStatus()), options, output);
      row.getChildren().addAll(header, small(windowPlacement(check, display)));
    }
    else {
      header.getChildren().addAll(statusPill(display.getStatus()), output);
      row.getChildren().add(header);
    }

    // the renderers in the order VPX asks them, renderers of disabled plugins and negative priorities are left out
    List<String> order = display.getRenderers().stream()
        .filter(r -> r.isPluginEnabled() && r.getEffectivePriority() >= 0)
        .sorted(Comparator.comparingInt(RendererPriority::getEffectivePriority).reversed())
        .map(r -> Messages.get(KEY + "renderer." + r.getId()) + " (" + (r.getPriority() != null ? r.getPriority() : Messages.get(KEY + "not_set")) + ")")
        .toList();
    row.getChildren().add(mono(String.join("  →  ", order)));

    for (VpxSettingsCheck.Finding finding : display.getFindings()) {
      row.getChildren().add(findingRow(finding.getSeverity(), findingText(finding.getCode(), localizedArgs(finding))));
    }
    row.getChildren().add(screensButton(check, display));
    return row;
  }

  /**
   * Opens the window in the Screens view, windows that are off are not listed there.
   */
  private static Button screensButton(VpxSettingsCheck check, DisplayCheck display) {
    FontIcon icon = new FontIcon("mdi2m-monitor-screenshot");
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-white");
    Button button = new Button(Messages.get(KEY + "window_configure"), icon);
    button.getStyleClass().add("sm-button");
    button.setMnemonicParsing(false);
    button.setMinWidth(Region.USE_PREF_SIZE);
    button.setTooltip(new Tooltip(Messages.get(KEY + "window_configure_tooltip")));
    button.setDisable(!check.getIni().isCreated() || !display.isEnabled());
    button.setOnAction(e -> NavigationController.navigateTo(NavigationItem.Screens,
        new NavigationOptions(new VpxWindowTarget(check.getIni().getPath(), display.getWindow()))));
    return button;
  }

  /**
   * The output modes of VPX 10.9: 0 = off, 1 = floating window, 2 = embedded in the playfield.
   */
  private ComboBox<Integer> outputCombo(VpxSettingsCheck check, DisplayCheck display) {
    ComboBox<Integer> combo = new ComboBox<>();
    combo.setPrefWidth(200);
    combo.setMinWidth(Region.USE_PREF_SIZE);
    combo.setConverter(new StringConverter<>() {
      @Override
      public String toString(Integer outputMode) {
        return outputMode != null ? Messages.get(KEY + "output." + outputMode) : "";
      }

      @Override
      public Integer fromString(String s) {
        return null;
      }
    });
    combo.getItems().addAll(0, 1, 2);
    int current = Math.clamp(display.getOutputMode(), 0, 2);
    combo.setValue(current);
    combo.setDisable(!check.getIni().isCreated());
    combo.valueProperty().addListener((obs, oldMode, newMode) -> {
      // the value is set back to the one of the ini if saving fails
      if (newMode != null && newMode != current) {
        saveWindowOutput(check, display, combo, current, newMode);
      }
    });
    return combo;
  }

  /**
   * Writes the output mode of the window into the VPinballX.ini and runs the check again. The combo box is reset if that
   * fails.
   */
  private void saveWindowOutput(VpxSettingsCheck check, DisplayCheck display, ComboBox<Integer> combo, int current, int outputMode) {
    GameEmulatorRepresentation target = emulator;
    if (target == null || target.getId() != check.getEmulatorId()) {
      combo.setValue(current);
      return;
    }
    int id = ++loadId;
    busy.set(true);
    setContentDisabled(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().setWindowOutput(target.getId(), display.getWindow(), outputMode))
        .thenAcceptLater(updated -> {
          // another emulator may have been selected in the meantime
          if (id == loadId) {
            refresh();
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to change the {} window: {}", display.getWindow(), e.getMessage(), e);
          if (id == loadId) {
            busy.set(false);
            setContentDisabled(false);
            combo.setValue(current);
          }
          WidgetFactory.showAlert(Studio.stage, Messages.get(KEY + "window_update_failed",
              Messages.get(KEY + "window." + display.getWindow().name())), e.getMessage());
        });
  }

  /**
   * Opens the dialog with the screen and the display mode of a floating window.
   */
  private void onWindowOptions(VpxSettingsCheck check, DisplayCheck display) {
    GameEmulatorRepresentation target = emulator;
    if (target == null || target.getId() != check.getEmulatorId()) {
      return;
    }
    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, VpxWindowDialogController.class, "dialog-vpx-window.fxml",
        Messages.get(KEY + "window_options.title", Messages.get(KEY + "window." + display.getWindow().name())), null);
    VpxWindowDialogController controller = (VpxWindowDialogController) stage.getUserData();
    controller.setData(stage, check, display);
    stage.showAndWait();

    if (controller.isSaved() && emulator != null && emulator.getId() == target.getId()) {
      refresh();
    }
  }

  /** the screen and the display mode of a floating window */
  private static String windowPlacement(VpxSettingsCheck check, DisplayCheck display) {
    String mode = Messages.get(KEY + "fullscreen." + Math.clamp(display.getFullScreenMode(), 0, 2));
    return check.getMonitors().stream().filter(m -> m.getId() == display.getMonitorId()).findFirst()
        .map(m -> VpxWindowDialogController.getMonitorLabel(m) + "  ·  " + mode).orElse(mode);
  }

  /**
   * The tie finding names the window and the renderer ids, both are shown with their display names.
   */
  private static List<String> localizedArgs(VpxSettingsCheck.Finding finding) {
    if (finding.getCode() != Code.RENDERER_PRIORITY_TIE || finding.getArgs().size() < 2) {
      return finding.getArgs();
    }
    String window = Messages.get(KEY + "window." + finding.getArgs().get(0));
    String renderers = java.util.Arrays.stream(finding.getArgs().get(1).split(",\\s*"))
        .map(id -> Messages.get(KEY + "renderer." + id))
        .collect(java.util.stream.Collectors.joining(", "));
    return List.of(window, renderers);
  }

  private void onConfigurePriorities(VpxSettingsCheck check) {
    GameEmulatorRepresentation target = emulator;
    if (target == null || target.getId() != check.getEmulatorId()) {
      return;
    }
    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, VpxPrioritiesDialogController.class, "dialog-vpx-priorities.fxml",
        Messages.get(KEY + "priorities.title", target.getName()), null);
    VpxPrioritiesDialogController controller = (VpxPrioritiesDialogController) stage.getUserData();
    controller.setData(stage, target.getId(), check.getDisplays());
    stage.showAndWait();

    VpxSettingsCheck updated = controller.getUpdatedCheck();
    if (updated != null && emulator != null && emulator.getId() == target.getId()) {
      refresh();
    }
  }

  private void onApplyPriorities(VpxSettingsCheck check, List<DisplayCheck> tied) {
    GameEmulatorRepresentation target = emulator;
    if (target == null || target.getId() != check.getEmulatorId()) {
      return;
    }
    StringBuilder values = new StringBuilder();
    for (DisplayCheck display : tied) {
      String priorities = display.getRenderers().stream()
          .map(r -> Messages.get(KEY + "renderer." + r.getId()) + " = " + r.getRecommended())
          .collect(java.util.stream.Collectors.joining(", "));
      values.append(Messages.get(KEY + "window." + display.getWindow().name())).append(": ").append(priorities).append("\n");
    }
    String text = Messages.get(KEY + "apply_priorities_text");
    if (tied.stream().anyMatch(d -> d.getWindow() == VpxSettingsCheck.DisplayWindow.ScoreView)) {
      text += "\n\n" + Messages.get("backglass.place_dmd.priority_help");
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get(KEY + "apply_priorities_title"),
        values.toString().trim(), text, Messages.get("common.apply"));
    if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
      return;
    }
    int id = ++loadId;
    busy.set(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().applyRecommendedPriorities(target.getId()))
        .thenAcceptLater(updated -> {
          if (id != loadId) {
            return;
          }
          refresh();
        })
        .onErrorLater(e -> {
          LOG.error("Failed to apply the renderer priorities: {}", e.getMessage(), e);
          busy.set(false);
          WidgetFactory.showAlert(Studio.stage, Messages.get(KEY + "apply_priorities_failed", e.getMessage()));
        });
  }

  private Node tablesSection(VpxSettingsCheck.Tables tables) {
    VBox box = new VBox(10);
    int total = tables.getPerTable() + tables.getShared();
    if (total == 0) {
      box.getChildren().add(hint(Messages.get(KEY + "tables_none")));
    }
    else {
      GridPane grid = factGrid(270);
      addFact(grid, 0, Messages.get(KEY + "tables_per_table"), text(String.valueOf(tables.getPerTable())));
      addFact(grid, 1, Messages.get(KEY + "tables_shared"), text(String.valueOf(tables.getShared())));
      box.getChildren().add(grid);
      if (tables.getFindings().isEmpty()) {
        box.getChildren().add(findingRow(Severity.OK, Messages.get(KEY + "tables_ok")));
      }
      for (VpxSettingsCheck.TableFinding finding : tables.getFindings()) {
        box.getChildren().add(tableFinding(finding));
      }
    }
    return box;
  }

  /**
   * A finding of the tables with the table names, open until the user closes it.
   */
  private Node tableFinding(VpxSettingsCheck.TableFinding finding) {
    String code = finding.getCode().name().toLowerCase(Locale.ROOT);
    int count = finding.getGameIds().size();
    return collapsibleFinding(code, true, Severity.WARN, Messages.get(KEY + "table_finding." + code), Messages.get(KEY + "finding." + code, count),
        count, finding.getGameNames().stream().map(name -> (Node) text(name)).toList());
  }

  /**
   * A collapsible finding: header with chevron, title and count, the explanation and the rows below.
   *
   * @param id                the key the open state is remembered with
   * @param expandedByDefault the state until the user opens or closes the finding
   */
  private Node collapsibleFinding(String id, boolean expandedByDefault, Severity severity, String titleText, String explanation,
                                  int count, List<Node> rows) {
    boolean expanded = expandedFindings.getOrDefault(id, expandedByDefault);
    VBox box = new VBox(8);
    box.getStyleClass().add("sm-inset");
    box.setPadding(new Insets(10, 12, 10, 12));

    FontIcon chevron = new FontIcon(expanded ? "mdi2c-chevron-down" : "mdi2c-chevron-right");
    chevron.setIconSize(18);
    chevron.getStyleClass().add("c-icon-muted");
    Label title = text(titleText);
    // a wrapping label in the graphic makes the button as high as the label at its minimum width
    title.setWrapText(false);
    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox graphic = new HBox(8, chevron, severityIcon(severity), title, spacer,
        pill(String.valueOf(count), severity == Severity.WARN ? "sm-pill-warn" : "sm-pill-unknown"));
    graphic.setAlignment(Pos.CENTER_LEFT);
    Button toggle = new Button();
    toggle.getStyleClass().add("sm-section-header");
    toggle.setGraphic(graphic);
    toggle.setMaxWidth(Double.MAX_VALUE);
    toggle.setMnemonicParsing(false);

    VBox details = new VBox(6);
    details.getChildren().add(hint(explanation));
    VBox names = new VBox(2);
    names.getChildren().addAll(rows);
    names.setPadding(new Insets(0, 0, 0, 26));
    details.getChildren().add(names);
    details.managedProperty().bind(details.visibleProperty());
    details.setVisible(expanded);

    toggle.setOnAction(e -> {
      details.setVisible(!details.isVisible());
      expandedFindings.put(id, details.isVisible());
      chevron.setIconLiteral(details.isVisible() ? "mdi2c-chevron-down" : "mdi2c-chevron-right");
    });
    box.getChildren().addAll(toggle, details);
    return box;
  }

  /**
   * The search for damaged tables and leftover files. It reads the whole games folder, so it only runs on demand.
   */
  private Node tablesFolderSection() {
    VBox box = new VBox(10);
    Label title = new Label(Messages.get(KEY + "tables_folder"));
    title.getStyleClass().add("sm-title");
    box.getChildren().addAll(title, hint(Messages.get(KEY + "tables_folder.hint")));

    FontIcon icon = new FontIcon("mdi2f-folder-search-outline");
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-white");
    Button checkBtn = new Button(Messages.get(KEY + "tables_folder.check"), icon);
    checkBtn.getStyleClass().add("sm-button");
    checkBtn.setMnemonicParsing(false);
    ProgressIndicator spinner = new ProgressIndicator();
    spinner.setPrefSize(18, 18);
    spinner.setVisible(false);
    HBox tools = new HBox(10, checkBtn, spinner);
    tools.setAlignment(Pos.CENTER_LEFT);
    VBox results = new VBox(10);
    box.getChildren().addAll(tools, results);
    showTablesFolderCheck(results);

    checkBtn.setOnAction(e -> {
      GameEmulatorRepresentation target = emulator;
      if (target == null) {
        return;
      }
      checkBtn.setDisable(true);
      spinner.setVisible(true);
      JFXFuture.supplyAsync(() -> client.getVpxService().getTablesFolderCheck(target.getId()))
          .thenAcceptLater(result -> {
            checkBtn.setDisable(false);
            spinner.setVisible(false);
            // another emulator may have been selected in the meantime
            if (emulator != null && emulator.getId() == target.getId()) {
              tablesFolderCheck = result;
              showTablesFolderCheck(results);
            }
          })
          .onErrorLater(ex -> {
            LOG.error("Check of the tables folder failed: {}", ex.getMessage(), ex);
            checkBtn.setDisable(false);
            spinner.setVisible(false);
            results.getChildren().setAll(findingRow(Severity.WARN, Messages.get(KEY + "failed", ex.getMessage())));
          });
    });
    return box;
  }

  private void showTablesFolderCheck(VBox results) {
    results.getChildren().clear();
    TablesFolderCheck result = tablesFolderCheck;
    if (result == null) {
      return;
    }
    if (result.getEntries().isEmpty()) {
      results.getChildren().add(findingRow(Severity.OK, Messages.get(KEY + "tables_folder.ok", result.getTables())));
      return;
    }
    for (TablesFolderCheck.Type type : TablesFolderCheck.Type.values()) {
      List<TablesFolderCheck.Entry> entries = result.getEntries().stream().filter(e -> e.getType() == type).toList();
      if (entries.isEmpty()) {
        continue;
      }
      String key = KEY + "tables_folder." + type.name().toLowerCase(Locale.ROOT);
      List<Node> rows = new ArrayList<>(entries.stream().limit(MAX_FOLDER_ROWS).map(entry -> tablesFolderRow(result, entry)).toList());
      if (entries.size() > MAX_FOLDER_ROWS) {
        rows.add(hint(Messages.get(KEY + "tables_folder.more", entries.size() - MAX_FOLDER_ROWS)));
      }
      results.getChildren().add(collapsibleFinding(key, false,
          type == TablesFolderCheck.Type.DAMAGED_TABLE ? Severity.WARN : Severity.INFO, Messages.get(key), Messages.get(key + ".hint"), entries.size(), rows));
    }
  }

  private static Node tablesFolderRow(TablesFolderCheck check, TablesFolderCheck.Entry entry) {
    VBox paths = new VBox(2);
    HBox.setHgrow(paths, Priority.ALWAYS);
    paths.setMinWidth(0);
    entry.getPaths().forEach(p -> paths.getChildren().add(path(p)));
    HBox row = new HBox(8, paths);
    row.setAlignment(Pos.CENTER_LEFT);
    if (entry.getType() == TablesFolderCheck.Type.FOLDER_WITHOUT_TABLE) {
      row.getChildren().add(fixedWidth(hint(Messages.get(KEY + "tables_folder.content", entry.getFiles(), FileUtils.readableFileSize(entry.getSize())))));
    }
    else if (entry.getType() != TablesFolderCheck.Type.EMPTY_FOLDER) {
      row.getChildren().add(fixedWidth(hint(FileUtils.readableFileSize(entry.getSize()))));
    }
    if (SystemUtil.isFolderActionSupported()) {
      File file = new File(check.getFolder(), entry.getPaths().getFirst());
      boolean folder = entry.getType() == TablesFolderCheck.Type.FOLDER_WITHOUT_TABLE || entry.getType() == TablesFolderCheck.Type.EMPTY_FOLDER;
      row.getChildren().add(folderButton(folder ? file : file.getParentFile()));
    }
    return row;
  }

  private static Label fixedWidth(Label label) {
    label.setWrapText(false);
    label.setMinWidth(Region.USE_PREF_SIZE);
    return label;
  }

  //------------------------------------------- texts ----------------------------------------------------------------

  /**
   * The text of a finding, the arguments are the paths and counts of the server.
   */
  static String findingText(Code code, List<String> args) {
    String key = KEY + "finding." + code.name().toLowerCase(Locale.ROOT);
    return args.isEmpty() ? Messages.get(key) : Messages.get(key, args.toArray());
  }

  /**
   * @return the text of the summary pill: OK, N warnings or "not created yet"
   */
  static String summaryText(VpxSettingsCheck check) {
    long warnings = check.getWarningCount();
    if (warnings > 0) {
      return Messages.get(KEY + "status_warnings", warnings);
    }
    if (!check.getIni().isCreated()) {
      return Messages.get(KEY + "status_not_created");
    }
    return Messages.get(KEY + "status_ok");
  }

  static String summaryPillClass(VpxSettingsCheck check) {
    if (check.getWarningCount() > 0) {
      return "sm-pill-warn";
    }
    return check.getIni().isCreated() ? "sm-pill-ok" : "sm-pill-info";
  }

  //------------------------------------------- building blocks ------------------------------------------------------

  /**
   * The hint that VPX has not created its own ini yet, nothing can be changed until then.
   */
  private static Node iniMissingRow(String key, VpxSettingsCheck check) {
    return findingRow(Severity.INFO, Messages.get(KEY + key, StringUtils.defaultIfEmpty(check.getIni().getExpectedPath(), "VPinballX.ini")));
  }

  private static GridPane factGrid() {
    return factGrid(130);
  }

  static GridPane factGrid(int keyWidth) {
    GridPane grid = new GridPane();
    grid.getStyleClass().add("sm-fact-grid");
    ColumnConstraints key = new ColumnConstraints();
    key.setMinWidth(keyWidth);
    key.setPrefWidth(keyWidth);
    ColumnConstraints value = new ColumnConstraints();
    value.setHgrow(Priority.ALWAYS);
    value.setMinWidth(0);
    grid.getColumnConstraints().addAll(key, value);
    return grid;
  }

  static void addFact(GridPane grid, int row, String key, Node value) {
    Label keyLabel = hint(key);
    keyLabel.setWrapText(false);
    GridPane.setValignment(keyLabel, javafx.geometry.VPos.TOP);
    grid.add(keyLabel, 0, row);
    grid.add(value, 1, row);
  }

  static FontIcon severityIcon(Severity severity) {
    FontIcon icon = new FontIcon(switch (severity) {
      case WARN -> "mdi2a-alert-outline";
      case INFO -> "mdi2i-information-outline";
      case OK -> "mdi2c-check-circle-outline";
    });
    icon.setIconSize(16);
    icon.getStyleClass().add(switch (severity) {
      case WARN -> "c-icon-warn";
      case INFO -> "c-icon-info";
      case OK -> "c-icon-ok";
    });
    return icon;
  }

  static Node findingRow(Severity severity, String text) {
    Label label = hint(text);
    HBox.setHgrow(label, Priority.ALWAYS);
    HBox row = new HBox(8, severityIcon(severity), label);
    row.setAlignment(Pos.TOP_LEFT);
    return row;
  }

  static Label statusPill(Severity severity) {
    return switch (severity) {
      case OK -> pill(Messages.get(KEY + "status_ok"), "sm-pill-ok");
      case INFO -> pill(Messages.get(KEY + "status_info"), "sm-pill-info");
      case WARN -> pill(Messages.get(KEY + "status_warn"), "sm-pill-warn");
    };
  }

  static Label pill(String text, String styleClass) {
    Label pill = new Label(text);
    pill.getStyleClass().addAll("sm-pill", styleClass);
    pill.setMinWidth(Region.USE_PREF_SIZE);
    return pill;
  }

  static Label text(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("sm-text");
    label.setWrapText(true);
    return label;
  }

  static Label hint(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("sm-hint");
    label.setWrapText(true);
    return label;
  }

  static Label small(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("sm-small");
    label.setMinWidth(Region.USE_PREF_SIZE);
    return label;
  }

  static Label mono(String text) {
    Label label = new Label(text);
    label.getStyleClass().addAll("sm-text", "sm-mono");
    label.setWrapText(true);
    return label;
  }

  /**
   * A path: one line, shortened in the middle, the full path in the tooltip.
   */
  static Label path(String path) {
    Label label = new Label(path);
    label.getStyleClass().addAll("sm-text", "sm-mono");
    label.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
    label.setMinWidth(0);
    label.setMaxWidth(Double.MAX_VALUE);
    label.setTooltip(new Tooltip(path));
    return label;
  }

  private static Button button(String text) {
    Button button = new Button(text);
    button.getStyleClass().add("sm-button");
    button.setMinWidth(Region.USE_PREF_SIZE);
    button.setMnemonicParsing(false);
    return button;
  }

  private static Button small(Button button) {
    button.getStyleClass().add("sm-button-small");
    return button;
  }

  /** the small variant of the yellow open-folder button, fits next to a path or small text */
  private static Button folderButton(File folder) {
    FontIcon icon = new FontIcon("mdi2f-folder-open");
    icon.setIconSize(14);
    Button button = small(button(Messages.get(KEY + "open_folder")));
    button.setGraphic(icon);
    button.getStyleClass().add("folder-component");
    button.setOnAction(e -> SystemUtil.openFolder(folder));
    return button;
  }

  private static Hyperlink link(String text, Runnable action) {
    Hyperlink link = new Hyperlink(text);
    link.getStyleClass().add("sm-link");
    link.setMinWidth(Region.USE_PREF_SIZE);
    link.setOnAction(e -> action.run());
    return link;
  }

}
