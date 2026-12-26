package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.system.FolderRepresentation;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxPlugins.Plugin;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Code;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.FolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.RendererPriority;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.Severity;
import de.mephisto.vpin.restclient.vpx.VpxVersions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FolderChooserDialog;
import de.mephisto.vpin.ui.util.SystemUtil;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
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
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Comparator;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.events.EventManager;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * View of the VPX settings check (#1135): which VPinballX.ini VPX reads, where it looks for each kind of file, which
 * renderer fills the display windows of VPX 10.9, the tables whose files VPX will not find and the plugins of VPX 10.9
 * with their folders ({@link VpxPluginsSection}). The only changes it offers are writing the recommended or own renderer priorities, the
 * recommended or own plugin folders and enabling or disabling plugins. Shown in the right panel of the VPX tab, see {@link TabVpxController}; the summary of the left column is filled through {@link #setSummaryListener(Consumer)}.
 */
public class VpxSettingsCheckController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(VpxSettingsCheckController.class);

  private static final String KEY = "components.vpx.check.";

  @FXML
  private ScrollPane root;

  @FXML
  private VBox content;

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
    public Button createFixButton(FolderCheck folder) {
      return VpxSettingsCheckController.this.createFixButton(folder);
    }
  });

  @FXML
  private HBox tools;

  @FXML
  private Button openIniBtn;

  @FXML
  private Button refreshBtn;

  @Nullable
  private GameEmulatorRepresentation emulator;

  @Nullable
  private Runnable openIniAction;

  @Nullable
  private Consumer<VpxSettingsCheck> summaryListener;

  /** increased with every load, results of outdated loads are dropped */
  private int loadId;

  /** true if the check of the current emulator is shown, it stays visible while it is loaded again */
  private boolean loaded;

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
      pluginsSection.resetOrder();
    }
    this.emulator = emulator;
    refresh();
  }

  @FXML
  private void onRefresh() {
    pluginsSection.resetOrder();
    refresh();
  }

  @FXML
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
    refreshBtn.setDisable(true);
    if (target == null) {
      content.setDisable(false);
      content.getChildren().setAll(hint(Messages.get(KEY + "no_emulator")));
      return;
    }

    if (!loaded) {
      content.setDisable(false);
      ProgressIndicator spinner = new ProgressIndicator();
      spinner.setPrefSize(18, 18);
      HBox loading = new HBox(10, spinner, hint(Messages.get(KEY + "loading", target.getName())));
      loading.setAlignment(Pos.CENTER_LEFT);
      content.getChildren().setAll(loading);
    }

    JFXFuture.supplyAsync(() -> load(target))
        .thenAcceptLater(result -> {
          if (id != loadId) {
            return;
          }
          refreshBtn.setDisable(false);
          content.setDisable(false);
          showKeepingPosition(result);
          notifySummary(result.check());
        })
        .onErrorLater(e -> {
          if (id != loadId) {
            return;
          }
          LOG.error("VPX settings check failed: {}", e.getMessage(), e);
          loaded = false;
          refreshBtn.setDisable(false);
          content.setDisable(false);
          content.getChildren().setAll(findingRow(Severity.WARN, Messages.get(KEY + "failed", e.getMessage())));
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
    refreshBtn.setDisable(true);
    content.setDisable(true);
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
            refreshBtn.setDisable(false);
            content.setDisable(false);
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
    double scrollTop = loaded ? root.getVvalue() * getScrollRange() : 0;
    show(result);
    root.applyCss();
    root.layout();
    double range = getScrollRange();
    root.setVvalue(range > 0 ? Math.clamp(scrollTop / range, 0, 1) : 0);
  }

  private double getScrollRange() {
    return Math.max(0, content.getHeight() - root.getViewportBounds().getHeight());
  }

  private void show(Result result) {
    VpxSettingsCheck check = result.check();
    loaded = check != null;
    content.getChildren().clear();
    if (check == null) {
      content.getChildren().add(hint(Messages.get(KEY + "failed", "-")));
      return;
    }
    content.getChildren().add(iniSection(check));
    if (!check.isPluginsSupported()) {
      content.getChildren().add(findingRow(Severity.INFO, Messages.get(KEY + "no_plugins")));
      return;
    }
    if (result.plugins() != null) {
      content.getChildren().add(pluginsSection.create(result.plugins(), check));
    }
    else if (result.pluginsError() != null) {
      content.getChildren().add(findingRow(Severity.WARN, Messages.get("components.vpx.plugins.failed", result.pluginsError())));
    }
    List<FolderCheck> otherFolders = VpxPluginsSection.getOtherFolders(check, result.plugins());
    if (!otherFolders.isEmpty()) {
      content.getChildren().add(foldersSection(otherFolders, check));
    }
    if (!check.getDisplays().isEmpty()) {
      content.getChildren().add(displaysSection(check));
    }
    if (check.getTables() != null) {
      content.getChildren().add(tablesSection(check.getTables()));
    }
  }

  private Node iniSection(VpxSettingsCheck check) {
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

    VBox section = section(Messages.get(KEY + "section_ini"), grid);
    for (VpxSettingsCheck.Finding finding : check.getFindings()) {
      if (finding.getCode() == Code.INI_NOT_CREATED || finding.getCode() == Code.LAUNCH_OPTION_UNRESOLVED || finding.getCode() == Code.INI_IGNORED) {
        section.getChildren().add(findingRow(finding.getSeverity(), findingText(finding.getCode(), finding.getArgs())));
      }
    }
    return section;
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
    return section(Messages.get(KEY + "section_folders"), rows);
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
    Button fix = createFixButton(folder);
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
    select.setDisable(!check.getIni().isExists());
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
    use.setDisable(!check.getIni().isExists());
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
  private Button createFixButton(FolderCheck folder) {
    String change = folder.getCode() != null ? VpxSettingsCheck.getFixDescription(folder.getCode(), folder.getArgs()) : null;
    if (change == null) {
      return null;
    }
    Button fix = fixButton(Messages.get("validation.emulator.action.fix"));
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
    refreshBtn.setDisable(true);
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
            refreshBtn.setDisable(false);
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
    VBox rows = new VBox();
    rows.getStyleClass().add("sm-inset");
    for (DisplayCheck display : check.getDisplays()) {
      rows.getChildren().add(displayRow(display));
    }
    box.getChildren().add(rows);

    List<DisplayCheck> tied = check.getDisplays().stream().filter(DisplayCheck::hasPriorityTie).toList();
    FlowPane actions = new FlowPane(8, 8);
    if (!tied.isEmpty()) {
      Button apply = fixButton(Messages.get(KEY + "apply_priorities"));
      apply.setOnAction(e -> onApplyPriorities(check, tied));
      actions.getChildren().add(apply);
    }
    FontIcon icon = new FontIcon("mdi2t-tune");
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-white");
    Button configure = new Button(Messages.get(KEY + "configure_priorities"), icon);
    configure.getStyleClass().add("sm-button");
    configure.setMnemonicParsing(false);
    configure.setDisable(!check.getIni().isExists());
    configure.setOnAction(e -> onConfigurePriorities(check));
    actions.getChildren().add(configure);
    box.getChildren().add(actions);
    return section(Messages.get(KEY + "section_displays"), box);
  }

  private Node displayRow(DisplayCheck display) {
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
    if (!display.isEnabled()) {
      header.getChildren().add(pill(Messages.get(KEY + "window_off"), "sm-pill-unknown"));
      row.getChildren().add(header);
      row.getChildren().add(small(Messages.get(KEY + "window_off_hint", window, display.getWindow().getOutputKey())));
      return row;
    }
    String mode = Messages.get(KEY + "output." + Math.min(display.getOutputMode(), 2));
    if (display.getOutputMode() == 1) {
      mode = mode + ", " + Messages.get(KEY + "fullscreen." + Math.min(display.getFullScreenMode(), 2));
    }
    header.getChildren().addAll(small(mode), statusPill(display.getStatus()));
    row.getChildren().add(header);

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
    return row;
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
    refreshBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().applyRecommendedPriorities(target.getId()))
        .thenAcceptLater(updated -> {
          if (id != loadId) {
            return;
          }
          refresh();
        })
        .onErrorLater(e -> {
          LOG.error("Failed to apply the renderer priorities: {}", e.getMessage(), e);
          refreshBtn.setDisable(false);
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
      GridPane grid = factGrid();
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
    return section(Messages.get(KEY + "section_tables"), box);
  }

  /**
   * A collapsible finding: header with chevron, title and count, the explanation and the table names below.
   */
  private Node tableFinding(VpxSettingsCheck.TableFinding finding) {
    String code = finding.getCode().name().toLowerCase(Locale.ROOT);
    VBox box = new VBox(8);
    box.getStyleClass().add("sm-inset");
    box.setPadding(new Insets(10, 12, 10, 12));

    FontIcon chevron = new FontIcon("mdi2c-chevron-right");
    chevron.setIconSize(18);
    chevron.getStyleClass().add("c-icon-muted");
    FontIcon warn = new FontIcon("mdi2a-alert-outline");
    warn.setIconSize(16);
    warn.getStyleClass().add("c-icon-warn");
    Label title = text(Messages.get(KEY + "table_finding." + code));
    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox graphic = new HBox(8, chevron, warn, title, spacer, pill(String.valueOf(finding.getGameIds().size()), "sm-pill-warn"));
    graphic.setAlignment(Pos.CENTER_LEFT);
    Button toggle = new Button();
    toggle.getStyleClass().add("sm-section-header");
    toggle.setGraphic(graphic);
    toggle.setMaxWidth(Double.MAX_VALUE);
    toggle.setMnemonicParsing(false);

    VBox details = new VBox(6);
    details.getChildren().add(hint(findingText(finding.getCode(), List.of(String.valueOf(finding.getGameIds().size())))));
    VBox names = new VBox(2);
    for (String gameName : finding.getGameNames()) {
      names.getChildren().add(text(gameName));
    }
    names.setPadding(new Insets(0, 0, 0, 26));
    details.getChildren().add(names);
    details.managedProperty().bind(details.visibleProperty());
    details.setVisible(false);

    toggle.setOnAction(e -> {
      details.setVisible(!details.isVisible());
      chevron.setIconLiteral(details.isVisible() ? "mdi2c-chevron-down" : "mdi2c-chevron-right");
    });
    box.getChildren().addAll(toggle, details);
    return box;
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
    if (!check.getIni().isExists()) {
      return Messages.get(KEY + "status_not_created");
    }
    return Messages.get(KEY + "status_ok");
  }

  static String summaryPillClass(VpxSettingsCheck check) {
    if (check.getWarningCount() > 0) {
      return "sm-pill-warn";
    }
    return check.getIni().isExists() ? "sm-pill-ok" : "sm-pill-info";
  }

  //------------------------------------------- building blocks ------------------------------------------------------

  static VBox section(String caption, Node body) {
    Label label = new Label(caption.toUpperCase());
    label.getStyleClass().add("sm-caption");
    VBox section = new VBox(10, label, body);
    return section;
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

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    content.getChildren().setAll(hint(Messages.get(KEY + "no_emulator")));
    refreshBtn.setDisable(true);
  }
}
