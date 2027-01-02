package de.mephisto.vpin.ui.components.screens;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.frontend.DisplayArea;
import de.mephisto.vpin.restclient.frontend.DisplayEditing;
import de.mephisto.vpin.restclient.frontend.DisplayUpdate;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.FrontendScreenSummary;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.system.SystemSummary;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.StudioFXController;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * System / Screens: list of all configured screens, a map of the monitor layout and an inspector
 * for the selected screen or monitor.
 */
public class ScreensController implements Initializable, StudioFXController {
  private final static Logger LOG = LoggerFactory.getLogger(ScreensController.class);

  private static final double ZOOM_MIN = 0.5;
  private static final double ZOOM_MAX = 3;
  private static final double ZOOM_STEP = 0.25;

  /** padding around the monitors on the map */
  private static final double PAD = 24;
  /** space below the monitors for their captions */
  private static final double CAPTION = 40;

  /** distance on the map in which a dragged screen snaps to the borders of a monitor */
  private static final double SNAP = 8;
  private static final int MIN_DRAG_SIZE = 16;
  private static final int MAX_VALUE = 32767;
  private static final long FRONTEND_EXIT_TIMEOUT_MS = 15000;
  private static final String KEEP_RATIO_KEY = "screensKeepRatio";

  /** the aspect ratios of the size buttons */
  private static final List<ScreenRatio> RATIO_PRESETS = List.of(new ScreenRatio(16, 9), new ScreenRatio(16, 10),
      new ScreenRatio(4, 3), new ScreenRatio(4, 1));

  private static final String COLOR_MONITOR_BORDER = ThemeColors.MONITOR_BORDER;
  private static final String COLOR_MONITOR_WARN = ThemeColors.ERROR_DIM;
  private static final String COLOR_MAP_BACKGROUND = ThemeColors.INSET;

  enum Source {
    FRONTEND(ThemeColors.INFO, "components.screens.managed_screen.frontend_displays", "components.screens.source_frontend"),
    SCREENRES(ThemeColors.OK, "components.screens.managed_screen.screenres_txt_displays", "components.screens.source_screenres"),
    VPX(ThemeColors.WARN, "components.screens.managed_screen.vpx_display", "components.screens.source_vpx");

    final String color;
    final String labelKey;
    final String chipKey;

    Source(String color, String labelKey, String chipKey) {
      this.color = color;
      this.labelKey = labelKey;
      this.chipKey = chipKey;
    }
  }

  record ScreenEntry(String id, Source source, FrontendPlayerDisplay display) {
    String name() {
      return display.getName();
    }

    long area() {
      return (long) display.getWidth() * display.getHeight();
    }

    String positionKey() {
      return display.getX() + "," + display.getY();
    }
  }

  /**
   * The size set by a ratio button and the width the screen had before.
   */
  private record RatioPreset(int previousWidth, int width, int height) {
  }

  @FXML
  private HBox errorBox;

  @FXML
  private VBox errorList;

  @FXML
  private Label countLabel;

  @FXML
  private VBox groupsBox;

  @FXML
  private HBox legendBox;

  @FXML
  private Label zoomLabel;

  @FXML
  private Button zoomInBtn;

  @FXML
  private Button zoomOutBtn;

  @FXML
  private ScrollPane mapScroll;

  @FXML
  private Pane canvas;

  @FXML
  private VBox inspector;

  private final List<ScreenEntry> entries = new ArrayList<>();
  private final List<MonitorInfo> monitors = new ArrayList<>();
  private final List<String> errors = new ArrayList<>();
  private final Set<String> hidden = new HashSet<>();
  private String frontendName;

  /** the id of the selected screen entry or "monitor:<id>" */
  @Nullable
  private String selection;
  private double zoom = 1;
  private boolean renderScheduled = false;

  /** the displays without the unsaved changes, by the id of their entry */
  private final Map<String, FrontendPlayerDisplay> originals = new HashMap<>();
  /** the unsaved changes by the id of their entry, the updates are never modified */
  private final Map<String, DisplayUpdate> edits = new HashMap<>();
  /** the unsaved changes of windows that are currently off, they are used again once the window is enabled */
  private final Map<String, DisplayUpdate> parkedEdits = new HashMap<>();
  private boolean saving = false;
  /** the first activation follows the initial load */
  private boolean activated = false;
  /** the map is not rebuilt while a screen is dragged */
  private boolean dragging = false;
  /** enabled by default */
  private boolean keepRatio = !"false".equals(LocalUISettings.getString(KEEP_RATIO_KEY));
  /** the ratios to keep by the id of their entry */
  private final Map<String, ScreenRatio> ratios = new HashMap<>();
  /** the last ratio buttons used by the id of their entry */
  private final Map<String, RatioPreset> ratioPresets = new HashMap<>();

  @FXML
  private void onReload() {
    if (saving) {
      return;
    }
    if (edits.isEmpty()) {
      discardEdits();
      return;
    }
    askToSaveEdits();
  }

  private void discardEdits() {
    edits.clear();
    parkedEdits.clear();
    load(true);
  }

  /**
   * Saves or discards the unsaved changes, they are kept if the dialog is cancelled.
   */
  private void askToSaveEdits() {
    Optional<ButtonType> result = WidgetFactory.showConfirmationWithOption(Studio.stage, Messages.get("components.screens.unsaved"),
        Messages.get("components.screens.unsaved_help"), null, Messages.get("common.save"), Messages.get("components.screens.discard"));
    if (result.isPresent() && ButtonType.OK.equals(result.get())) {
      saveEdits();
    }
    else if (result.isPresent() && ButtonType.APPLY.equals(result.get())) {
      discardEdits();
    }
  }

  @FXML
  private void onZoomOut() {
    setZoom(zoom - ZOOM_STEP);
  }

  @FXML
  private void onZoomIn() {
    setZoom(zoom + ZOOM_STEP);
  }

  @FXML
  private void onZoomFit() {
    setZoom(1);
  }

  private void setZoom(double value) {
    zoom = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, value));
    zoomLabel.setText(Math.round(zoom * 100) + "%");
    zoomOutBtn.setDisable(zoom <= ZOOM_MIN);
    zoomInBtn.setDisable(zoom >= ZOOM_MAX);
    scheduleRenderMap();
  }

  /**
   * Rebuilds the map on the next pulse. The map must never be rebuilt during a layout pass (e.g. from a size listener):
   * nodes added there miss the CSS pass of that pulse and stay unstyled and invisible.
   */
  private void scheduleRenderMap() {
    if (!renderScheduled) {
      renderScheduled = true;
      Platform.runLater(() -> {
        renderScheduled = false;
        renderMap();
      });
    }
  }

  @Override
  public void onViewActivated(@Nullable NavigationOptions options) {
    NavigationController.setBreadCrumb(List.of(Messages.get("components.components.screens")));
    VpxWindowTarget target = options != null && options.getModel() instanceof VpxWindowTarget t ? t : null;
    if (saving) {
      // reloaded after saving
      if (target != null) {
        showVpxWindow(target);
        refresh();
      }
    }
    // the windows of VPX can be enabled in the VPX component, unsaved changes are kept
    else if (activated || target != null) {
      load(true, target);
    }
    activated = true;
  }

  /**
   * Hides the screens of the other sources and selects the window.
   */
  private void showVpxWindow(VpxWindowTarget target) {
    hidden.clear();
    entries.stream().filter(e -> e.source() != Source.VPX).forEach(e -> hidden.add(e.id()));

    VPinScreen screen = switch (target.window()) {
      case ScoreView -> VPinScreen.DMD;
      case Backglass -> VPinScreen.BackGlass;
      case Topper -> VPinScreen.Topper;
    };
    selection = entries.stream()
        .filter(e -> e.source() == Source.VPX && e.display().getScreen() == screen)
        .filter(e -> e.display().getConfigFile() != null && Objects.equals(e.display().getConfigFile().getPath(), target.iniPath()))
        .map(ScreenEntry::id)
        .findFirst().orElse(null);
  }

  @Override
  public void onViewDeactivated() {
    if (!edits.isEmpty() && !saving) {
      // not during the navigation, the dialog would block it
      Platform.runLater(this::askToSaveEdits);
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    errorBox.managedProperty().bindBidirectional(errorBox.visibleProperty());
    errorBox.setVisible(false);
    mapScroll.setStyle("-fx-background: " + COLOR_MAP_BACKGROUND + "; -fx-background-color: " + COLOR_MAP_BACKGROUND + ";");

    // the scroll pane must not grow with the canvas, otherwise the canvas size feeds back into the layout
    mapScroll.setMinSize(0, 0);
    mapScroll.setPrefSize(100, 100);
    // fit the map into the visible area
    mapScroll.widthProperty().addListener((obs, o, n) -> {
      if (Math.abs(n.doubleValue() - o.doubleValue()) >= 1) {
        scheduleRenderMap();
      }
    });
    mapScroll.heightProperty().addListener((obs, o, n) -> {
      if (Math.abs(n.doubleValue() - o.doubleValue()) >= 1) {
        scheduleRenderMap();
      }
    });

    setZoom(1);
    load(false);
  }

  private void load(boolean reload) {
    load(reload, null);
  }

  /**
   * @param target the VPX window to show once the screens are loaded
   */
  private void load(boolean reload, @Nullable VpxWindowTarget target) {
    JFXFuture.supplyAsync(() -> {
      SystemSummary systemSummary = client.getSystemService().getSystemSummary(reload);
      FrontendScreenSummary screenSummary = client.getFrontendService().getScreenSummary(reload);
      Frontend frontend = client.getFrontendService().getFrontendCached();
      return new Object[]{systemSummary, screenSummary, frontend};
    }).thenAcceptLater(result -> {
      SystemSummary systemSummary = (SystemSummary) result[0];
      FrontendScreenSummary screenSummary = (FrontendScreenSummary) result[1];
      Frontend frontend = (Frontend) result[2];
      frontendName = frontend != null ? frontend.getName() : null;

      monitors.clear();
      if (systemSummary != null && systemSummary.getMonitorInfos() != null) {
        monitors.addAll(systemSummary.getMonitorInfos());
      }

      entries.clear();
      originals.clear();
      errors.clear();
      if (screenSummary != null) {
        addEntries(Source.FRONTEND, screenSummary.getFrontendDisplays());
        addEntries(Source.SCREENRES, screenSummary.getScreenResDisplays());
        addEntries(Source.VPX, screenSummary.getVpxDisplaysDisplays());
        errors.addAll(screenSummary.getErrors());
      }

      restoreEdits();

      if (selection != null && findEntry(selection) == null && findMonitor(selection) == null) {
        selection = null;
      }
      if (target != null) {
        showVpxWindow(target);
      }
      refresh();
    }).onErrorLater(e -> LOG.error("Failed to load screen information: {}", e.getMessage(), e));
  }

  /**
   * Keeps the other unsaved changes after saving, editing a file or changing the output mode of a VPX window: windows that
   * are off are not listed, and floating and embedded windows have different areas.
   */
  private void restoreEdits() {
    parkedEdits.putAll(edits);
    edits.clear();
    for (Map.Entry<String, DisplayUpdate> entry : new ArrayList<>(parkedEdits.entrySet())) {
      FrontendPlayerDisplay display = originals.get(entry.getKey());
      if (display == null || display.getEditing() == null) {
        continue;
      }
      parkedEdits.remove(entry.getKey());
      DisplayUpdate update = entry.getValue();
      DisplayEditing editing = display.getEditing();
      if (editing.getArea(update.getAreaId()) == null) {
        DisplayArea area = editing.getArea(editing.getAreaId());
        if (area == null) {
          continue;
        }
        update = fitIntoArea(display, area, update.getX(), update.getY(), update.getWidth(), update.getHeight(),
            update.isFullscreen() && editing.isFullscreenSupported());
      }
      setEdit(entry.getKey(), update);
    }
  }

  private void addEntries(Source source, List<FrontendPlayerDisplay> displays) {
    if (displays == null) {
      return;
    }
    Set<String> ids = new HashSet<>();
    for (FrontendPlayerDisplay display : displays) {
      String id = source.name() + ":" + display.getName();
      // the names should be unique, but make sure the ids are
      while (!ids.add(id)) {
        id = id + "'";
      }
      entries.add(new ScreenEntry(id, source, display));
      originals.put(id, display);
    }
  }

  //------------------------------------------- editing ----------------------------------------------------------------

  /**
   * @return the current values of the entry, including unsaved changes
   */
  private DisplayUpdate getUpdate(ScreenEntry entry) {
    DisplayUpdate edit = edits.get(entry.id());
    return edit != null ? edit : toUpdate(originals.get(entry.id()));
  }

  private static DisplayUpdate toUpdate(FrontendPlayerDisplay display) {
    DisplayEditing editing = display.getEditing();
    DisplayArea area = editing.getArea(editing.getAreaId());
    return createUpdate(display, area, display.getX() - area.getX(), display.getY() - area.getY(),
        display.getWidth(), display.getHeight(), editing.isFullscreen());
  }

  private static DisplayUpdate createUpdate(FrontendPlayerDisplay display, DisplayArea area, int x, int y, int width, int height, boolean fullscreen) {
    DisplayUpdate update = new DisplayUpdate();
    update.setTarget(display.getEditing().getTarget());
    update.setEmulatorId(display.getEditing().getEmulatorId());
    update.setScreen(display.getScreen());
    update.setTechnicalName(display.getTechnicalName());
    update.setAreaId(area.getId());
    update.setX(x);
    update.setY(y);
    update.setWidth(width);
    update.setHeight(height);
    update.setFullscreen(fullscreen);
    return update;
  }

  /**
   * @return the ratio to keep when the entry is resized, null if the size can be changed freely
   */
  @Nullable
  private ScreenRatio getRatioToKeep(String id, int width, int height) {
    if (!keepRatio) {
      return null;
    }
    ScreenRatio ratio = ratios.get(id);
    if (ratio == null || !ratio.matches(width, height)) {
      // not resized yet or the size has been changed in another way, e.g. by a reset
      ratio = new ScreenRatio(width, height);
      ratios.put(id, ratio);
    }
    return ratio.isValid() ? ratio : null;
  }

  private static boolean isSame(DisplayUpdate a, DisplayUpdate b) {
    return a.getAreaId() == b.getAreaId() && a.isFullscreen() == b.isFullscreen()
        && (a.isFullscreen() || (a.getX() == b.getX() && a.getY() == b.getY() && a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight()));
  }

  /**
   * Remembers the change and shows it in the list and on the map, it is not saved yet.
   */
  private void setEdit(String id, DisplayUpdate update) {
    FrontendPlayerDisplay original = originals.get(id);
    ScreenEntry entry = findEntry(id);
    if (original == null || entry == null) {
      return;
    }
    boolean changed = !isSame(update, toUpdate(original));
    if (changed) {
      edits.put(id, update);
    }
    else {
      edits.remove(id);
    }
    entries.set(entries.indexOf(entry), new ScreenEntry(id, entry.source(), changed ? createPreview(original, update) : original));
  }

  private static FrontendPlayerDisplay createPreview(FrontendPlayerDisplay original, DisplayUpdate update) {
    DisplayArea area = original.getEditing().getArea(update.getAreaId());
    FrontendPlayerDisplay preview = new FrontendPlayerDisplay(original.getScreen());
    preview.setName(original.getName());
    preview.setTechnicalName(original.getTechnicalName());
    preview.setMonitor(area.getId() == DisplayArea.PLAYFIELD ? original.getMonitor() : area.getId());
    preview.setRotation(original.getRotation());
    preview.setInverted(original.isInverted());
    preview.setEmbedded(original.isEmbedded());
    preview.setConfigFile(original.getConfigFile());
    preview.setEditing(original.getEditing());
    preview.setX(area.getX() + (update.isFullscreen() ? 0 : update.getX()));
    preview.setY(area.getY() + (update.isFullscreen() ? 0 : update.getY()));
    preview.setWidth(update.isFullscreen() ? area.getWidth() : update.getWidth());
    preview.setHeight(update.isFullscreen() ? area.getHeight() : update.getHeight());
    return preview;
  }

  /**
   * Reduces and moves the display into its area, if it must be inside of it.
   */
  private static DisplayUpdate fitIntoArea(FrontendPlayerDisplay display, DisplayArea area, int x, int y, int width, int height, boolean fullscreen) {
    if (display.getEditing().isInsideArea()) {
      width = Math.min(width, area.getWidth());
      height = Math.min(height, area.getHeight());
      x = Math.clamp(x, 0, area.getWidth() - width);
      y = Math.clamp(y, 0, area.getHeight() - height);
    }
    return createUpdate(display, area, x, y, width, height, fullscreen);
  }

  @Nullable
  private static String validate(DisplayUpdate update, DisplayEditing editing) {
    if (update.isFullscreen()) {
      return null;
    }
    if (update.getWidth() <= 0 || update.getHeight() <= 0) {
      return Messages.get("components.screens.edit_invalid_size");
    }
    DisplayArea area = editing.getArea(update.getAreaId());
    if (editing.isInsideArea() && (update.getX() < 0 || update.getY() < 0
        || update.getX() + update.getWidth() > area.getWidth() || update.getY() + update.getHeight() > area.getHeight())) {
      return Messages.get("components.screens.edit_outside", area.getWidth() + " × " + area.getHeight());
    }
    return null;
  }

  private void saveEdits() {
    // in the order of the list, the playfield has to be saved before the windows embedded in it
    Map<String, DisplayUpdate> updates = new LinkedHashMap<>();
    entries.stream().filter(e -> edits.containsKey(e.id())).forEach(e -> updates.put(e.id(), edits.get(e.id())));
    if (updates.isEmpty() || saving) {
      return;
    }
    // the frontend only reads its screens on startup
    boolean stopFrontend = updates.values().stream().anyMatch(u -> u.getTarget() == DisplayUpdate.Target.Frontend)
        && client.getFrontendService().isFrontendRunning();
    if (stopFrontend && !Dialogs.openFrontendRunningWarning(Studio.stage)) {
      return;
    }
    saving = true;
    renderInspector();

    List<String> saved = new CopyOnWriteArrayList<>();
    JFXFuture.supplyAsync(() -> {
      if (stopFrontend) {
        waitForFrontendExit();
      }
      for (Map.Entry<String, DisplayUpdate> update : updates.entrySet()) {
        client.getFrontendService().updateDisplay(update.getValue());
        saved.add(update.getKey());
      }
      return true;
    }).thenAcceptLater(result -> onSaved(updates, saved)).onErrorLater(e -> {
      LOG.error("Failed to save the screens: {}", e.getMessage(), e);
      onSaved(updates, saved);
      Throwable cause = e.getCause() != null && !(e instanceof IllegalStateException) ? e.getCause() : e;
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), cause.getMessage());
    });
  }

  /**
   * The dialog may return before the frontend has been stopped, the server rejects the changes until then.
   */
  private static void waitForFrontendExit() {
    long end = System.currentTimeMillis() + FRONTEND_EXIT_TIMEOUT_MS;
    while (client.getFrontendService().isFrontendRunning() && System.currentTimeMillis() < end) {
      try {
        Thread.sleep(500);
      }
      catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
    }
  }

  private void onSaved(Map<String, DisplayUpdate> updates, List<String> saved) {
    saving = false;
    // keep changes made in the meantime
    saved.forEach(id -> edits.remove(id, updates.get(id)));
    renderInspector();
    load(true);
  }

  /**
   * Moves the box with the mouse, or resizes it if a handle is given. Only the nodes follow the mouse, the change is
   * applied when the button is released.
   *
   * @param box    the box of the entry
   * @param label  shows the position and size while dragging
   * @param handle the resize handle, null to move the box
   */
  private void installDrag(ScreenEntry entry, Region box, Label label, @Nullable Region handle, double scale) {
    FrontendPlayerDisplay display = entry.display();
    DisplayEditing editing = display.getEditing();
    Region source = handle != null ? handle : box;
    double[] start = new double[4];
    DisplayUpdate[] result = new DisplayUpdate[1];

    source.setOnMousePressed(e -> {
      start[0] = e.getSceneX();
      start[1] = e.getSceneY();
      start[2] = box.getLayoutX();
      start[3] = box.getLayoutY();
      result[0] = null;
      e.consume();
    });
    source.setOnMouseDragged(e -> {
      e.consume();
      if (saving || !e.isPrimaryButtonDown() || (!dragging && e.isStillSincePress())) {
        return;
      }
      dragging = true;
      int deltaX = (int) Math.round((e.getSceneX() - start[0]) / scale);
      int deltaY = (int) Math.round((e.getSceneY() - start[1]) / scale);
      double snap = SNAP / scale;
      DisplayUpdate update = getUpdate(entry);
      DisplayArea area = editing.getArea(update.getAreaId());

      if (handle != null) {
        int areaWidth = area.getWidth() - update.getX();
        int areaHeight = area.getHeight() - update.getY();
        int maxWidth = editing.isInsideArea() ? Math.max(1, areaWidth) : MAX_VALUE;
        int maxHeight = editing.isInsideArea() ? Math.max(1, areaHeight) : MAX_VALUE;
        int width = display.getWidth() + deltaX;
        int height = display.getHeight() + deltaY;
        ScreenRatio ratio = getRatioToKeep(entry.id(), display.getWidth(), display.getHeight());
        if (ratio != null) {
          int[] size = ratio.resize(width, height, areaWidth, areaHeight, snap, MIN_DRAG_SIZE, maxWidth, maxHeight);
          width = size[0];
          height = size[1];
        }
        else {
          width = Math.min(Math.max(snap(width, snap, areaWidth), MIN_DRAG_SIZE), maxWidth);
          height = Math.min(Math.max(snap(height, snap, areaHeight), MIN_DRAG_SIZE), maxHeight);
        }
        update = createUpdate(display, area, update.getX(), update.getY(), width, height, false);
      }
      else {
        int x = display.getX() + deltaX;
        int y = display.getY() + deltaY;
        // the monitor below the center of the screen
        double centerX = x + display.getWidth() / 2.0;
        double centerY = y + display.getHeight() / 2.0;
        for (DisplayArea candidate : editing.getAreas()) {
          if (centerX >= candidate.getX() && centerX < candidate.getX() + candidate.getWidth()
              && centerY >= candidate.getY() && centerY < candidate.getY() + candidate.getHeight()) {
            area = candidate;
            break;
          }
        }
        if (update.isFullscreen()) {
          update = createUpdate(display, area, update.getX(), update.getY(), update.getWidth(), update.getHeight(), true);
        }
        else {
          int relativeX = snap(x - area.getX(), snap, 0, area.getWidth() - display.getWidth());
          int relativeY = snap(y - area.getY(), snap, 0, area.getHeight() - display.getHeight());
          update = fitIntoArea(display, area, relativeX, relativeY, display.getWidth(), display.getHeight(), false);
        }
      }
      result[0] = update;

      FrontendPlayerDisplay preview = createPreview(display, update);
      box.relocate(start[2] + (preview.getX() - display.getX()) * scale, start[3] + (preview.getY() - display.getY()) * scale);
      double boxWidth = Math.max(18, preview.getWidth() * scale);
      double boxHeight = Math.max(14, preview.getHeight() * scale);
      box.setMinSize(boxWidth, boxHeight);
      box.setPrefSize(boxWidth, boxHeight);
      box.setMaxSize(boxWidth, boxHeight);
      box.resize(boxWidth, boxHeight);
      if (handle != null) {
        relocateHandle(handle, box, boxWidth, boxHeight);
      }
      label.setText(entry.name() + "  " + (preview.getX() - area.getX()) + ", " + (preview.getY() - area.getY())
          + " · " + preview.getWidth() + " × " + preview.getHeight());
    });
    source.setOnMouseReleased(e -> {
      e.consume();
      if (!dragging) {
        return;
      }
      dragging = false;
      if (result[0] != null) {
        setEdit(entry.id(), result[0]);
      }
      select(entry.id());
    });
  }

  private static void relocateHandle(Region handle, Region box, double boxWidth, double boxHeight) {
    handle.relocate(box.getLayoutX() + boxWidth - handle.getPrefWidth() / 2, box.getLayoutY() + boxHeight - handle.getPrefHeight() / 2);
  }

  private static int snap(int value, double distance, int... targets) {
    for (int target : targets) {
      if (Math.abs(value - target) <= distance) {
        return target;
      }
    }
    return value;
  }

  private void refresh() {
    renderErrors();
    renderList();
    renderLegend();
    scheduleRenderMap();
    renderInspector();
  }

  private void select(@Nullable String id) {
    this.selection = id;
    renderList();
    scheduleRenderMap();
    renderInspector();
  }

  private void toggleVisibility(ScreenEntry entry) {
    if (!hidden.remove(entry.id())) {
      hidden.add(entry.id());
    }
    renderList();
    scheduleRenderMap();
    renderInspector();
  }

  //------------------------------------------- errors -----------------------------------------------------------------

  private void renderErrors() {
    errorList.getChildren().clear();
    for (String error : errors) {
      Label label = new Label(error);
      label.setWrapText(true);
      label.getStyleClass().add("sm-alert-text");
      errorList.getChildren().add(label);
    }
    errorBox.setVisible(!errors.isEmpty());
  }

  //------------------------------------------- list -------------------------------------------------------------------

  private void renderList() {
    groupsBox.getChildren().clear();
    long visibleCount = entries.stream().filter(e -> !hidden.contains(e.id())).count();
    countLabel.setText(Messages.get("components.screens.shown_count", visibleCount, entries.size()));

    for (Source source : Source.values()) {
      List<ScreenEntry> items = entries.stream().filter(e -> e.source() == source).toList();
      if (items.isEmpty()) {
        continue;
      }
      VBox group = new VBox(2);

      HBox header = new HBox(10);
      header.setAlignment(Pos.CENTER_LEFT);
      header.setPadding(new Insets(6, 14, 6, 14));
      VBox titles = new VBox(1);
      Label title = new Label(Messages.get(source.labelKey));
      title.setStyle("-fx-font-size: 1em; -fx-font-weight: bold; -fx-text-fill: " + ThemeColors.WHITE + ";");
      Label sub = new Label(getSourceDescription(source));
      sub.getStyleClass().add("sm-small");
      titles.getChildren().addAll(title, sub);
      HBox.setHgrow(titles, Priority.ALWAYS);

      boolean allOn = items.stream().noneMatch(e -> hidden.contains(e.id()));
      CheckBox allCheckbox = new CheckBox(Messages.get("components.screens.all"));
      allCheckbox.getStyleClass().add("sm-hint");
      allCheckbox.setSelected(allOn);
      allCheckbox.setOnAction(e -> {
        items.forEach(item -> {
          if (allOn) {
            hidden.add(item.id());
          }
          else {
            hidden.remove(item.id());
          }
        });
        renderList();
        scheduleRenderMap();
        renderInspector();
      });
      header.getChildren().addAll(createSwatch(source.color), titles);
      List<TextEditorFile> configFiles = getConfigFiles(items);
      if (!configFiles.isEmpty()) {
        header.getChildren().add(createEditButton(configFiles));
      }
      header.getChildren().add(allCheckbox);
      group.getChildren().add(header);

      for (ScreenEntry entry : items) {
        group.getChildren().add(createListRow(entry));
      }
      items.stream().map(item -> item.display().getMissingIniPath()).filter(Objects::nonNull).distinct().forEach(path -> {
        Label missing = createHint(getMissingIniText(path));
        missing.setPadding(new Insets(4, 14, 4, 14));
        group.getChildren().add(missing);
      });
      groupsBox.getChildren().add(group);
    }

    if (entries.isEmpty()) {
      Label empty = new Label(Messages.get("components.screens.no_screens"));
      empty.getStyleClass().add("sm-hint");
      empty.setWrapText(true);
      empty.setPadding(new Insets(8, 14, 8, 14));
      groupsBox.getChildren().add(empty);
    }
  }

  /**
   * @return the files the given screens are configured in, one per VPX installation for the VPX windows
   */
  private static List<TextEditorFile> getConfigFiles(List<ScreenEntry> items) {
    Map<String, TextEditorFile> files = new LinkedHashMap<>();
    for (ScreenEntry item : items) {
      TextEditorFile file = item.display().getConfigFile();
      if (file != null) {
        files.putIfAbsent(file.getPath(), file);
      }
    }
    return new ArrayList<>(files.values());
  }

  private Button createEditButton(List<TextEditorFile> files) {
    Button button = new Button();
    button.getStyleClass().addAll("sm-button", "sm-button-icon");
    button.setMinWidth(Region.USE_PREF_SIZE);
    button.setGraphic(createEditIcon());
    button.setTooltip(new Tooltip(Messages.get("dialog.edit_named", getFileName(files.getFirst()))));
    if (files.size() == 1) {
      button.setOnAction(e -> editConfigFile(files.getFirst()));
    }
    else {
      ContextMenu menu = new ContextMenu();
      for (TextEditorFile file : files) {
        MenuItem item = new MenuItem(file.getPath());
        // no mnemonics, the paths may contain underscores
        item.setMnemonicParsing(false);
        item.setOnAction(e -> editConfigFile(file));
        menu.getItems().add(item);
      }
      button.setOnAction(e -> menu.show(button, Side.BOTTOM, 0, 0));
    }
    return button;
  }

  private static FontIcon createEditIcon() {
    FontIcon icon = new FontIcon("mdi2f-file-document-edit-outline");
    icon.setIconSize(18);
    icon.getStyleClass().add("c-icon-white");
    return icon;
  }

  private static String getFileName(TextEditorFile file) {
    return FilenameUtils.getName(file.getPath());
  }

  private void editConfigFile(TextEditorFile file) {
    if (Dialogs.openTextEditor(file.copyWithoutContent(), getFileName(file))) {
      load(true);
    }
  }

  private HBox createListRow(ScreenEntry entry) {
    boolean visible = !hidden.contains(entry.id());
    boolean selected = entry.id().equals(selection);

    HBox row = new HBox(10);
    row.setAlignment(Pos.CENTER_LEFT);
    row.setMinHeight(30);
    row.setPadding(new Insets(0, 8, 0, 36));
    VBox.setMargin(row, new Insets(0, 6, 0, 6));
    row.getStyleClass().add("sm-list-row");
    if (selected) {
      row.getStyleClass().add("sm-list-row-selected");
    }

    CheckBox checkBox = new CheckBox();
    checkBox.setSelected(visible);
    checkBox.setOnAction(e -> toggleVisibility(entry));
    // toggling the visibility must not select the row
    checkBox.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);

    String text = edits.containsKey(entry.id()) ? entry.name() + " *" : entry.name();
    Label name = new Label(text);
    name.setStyle("-fx-font-size: 1em; -fx-text-fill: " + (!visible ? ThemeColors.DISABLED : ThemeColors.WHITE) + ";" + (selected ? " -fx-font-weight: bold;" : ""));
    // reserves the width of the bold name, so that the list does not resize when the selection changes
    Label boldName = new Label(text);
    boldName.setStyle("-fx-font-size: 1em; -fx-font-weight: bold;");
    boldName.setVisible(false);
    StackPane nameBox = new StackPane(boldName, name);
    nameBox.setAlignment(Pos.CENTER_LEFT);
    HBox.setHgrow(nameBox, Priority.ALWAYS);

    Label resolution = new Label(entry.display().getWidth() + " × " + entry.display().getHeight());
    resolution.getStyleClass().add("sm-small");
    resolution.setMinWidth(Region.USE_PREF_SIZE);

    row.getChildren().addAll(checkBox, nameBox, resolution);
    row.setOnMouseClicked(e -> select(entry.id()));
    return row;
  }

  private String getSourceDescription(Source source) {
    return switch (source) {
      case FRONTEND -> StringUtils.isEmpty(frontendName) ? Messages.get("components.screens.source_frontend_description")
          : Messages.get("components.screens.source_frontend_description_named", frontendName);
      case SCREENRES -> Messages.get("components.screens.source_screenres_description");
      case VPX -> Messages.get("components.screens.source_vpx_description");
    };
  }

  private Region createSwatch(String color) {
    Region swatch = new Region();
    swatch.setMinSize(12, 12);
    swatch.setPrefSize(12, 12);
    swatch.setMaxSize(12, 12);
    swatch.setStyle("-fx-background-color: " + color + "33; -fx-background-radius: 3; -fx-border-color: " + color + "; -fx-border-width: 1.5; -fx-border-radius: 3;");
    return swatch;
  }

  //------------------------------------------- legend -----------------------------------------------------------------

  private void renderLegend() {
    legendBox.getChildren().clear();
    legendBox.getChildren().add(createLegendItem(Messages.get("components.screens.monitor"), "-fx-border-color: " + ThemeColors.DISABLED + ";"));
    for (Source source : Source.values()) {
      if (entries.stream().anyMatch(e -> e.source() == source)) {
        legendBox.getChildren().add(createLegendItem(Messages.get(source.chipKey),
            "-fx-border-color: " + source.color + "; -fx-background-color: " + source.color + "2E;"));
      }
    }
    legendBox.getChildren().add(createLegendItem(Messages.get("components.screens.stacked"),
        "-fx-border-color: " + ThemeColors.INFO + "; -fx-effect: dropshadow(one-pass-box, " + ThemeColors.INFO + ", 0, 0, 2, 2);"));
  }

  private HBox createLegendItem(String text, String swatchStyle) {
    Region swatch = new Region();
    swatch.setMinSize(12, 9);
    swatch.setMaxSize(12, 9);
    swatch.setStyle("-fx-border-width: 1.5; -fx-border-radius: 2; -fx-background-radius: 2; " + swatchStyle);
    Label label = new Label(text);
    label.getStyleClass().add("sm-small");
    HBox item = new HBox(6, swatch, label);
    item.setAlignment(Pos.CENTER_LEFT);
    return item;
  }

  //------------------------------------------- map --------------------------------------------------------------------

  private void renderMap() {
    if (dragging) {
      // rendered when the mouse button is released
      return;
    }
    canvas.getChildren().clear();
    if (monitors.isEmpty()) {
      return;
    }

    double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
    for (MonitorInfo monitor : monitors) {
      minX = Math.min(minX, monitor.getX());
      minY = Math.min(minY, monitor.getY());
      maxX = Math.max(maxX, monitor.getX() + monitor.getWidth());
      maxY = Math.max(maxY, monitor.getY() + monitor.getHeight());
    }
    double totalWidth = Math.max(1, maxX - minX);
    double totalHeight = Math.max(1, maxY - minY);

    // leave some room for the scrollbars
    double availableWidth = Math.max(100, mapScroll.getWidth() - 2 * PAD - 16);
    double availableHeight = Math.max(100, mapScroll.getHeight() - 2 * PAD - CAPTION - 16);
    double scale = Math.min(availableWidth / totalWidth, availableHeight / totalHeight) * zoom;

    double canvasWidth = totalWidth * scale + 2 * PAD;
    double canvasHeight = totalHeight * scale + 2 * PAD + CAPTION;
    canvas.setMinSize(canvasWidth, canvasHeight);
    canvas.setPrefSize(canvasWidth, canvasHeight);
    canvas.setMaxSize(canvasWidth, canvasHeight);

    final double offsetX = minX;
    final double offsetY = minY;

    for (MonitorInfo monitor : monitors) {
      double x = (monitor.getX() - offsetX) * scale + PAD;
      double y = (monitor.getY() - offsetY) * scale + PAD;
      double w = monitor.getWidth() * scale;
      double h = monitor.getHeight() * scale;
      boolean warn = hasError(monitor);
      boolean selected = monitorId(monitor).equals(selection);

      Region rect = new Region();
      rect.relocate(x, y);
      rect.setPrefSize(w, h);
      rect.resize(w, h);
      String border = warn ? COLOR_MONITOR_WARN : COLOR_MONITOR_BORDER;
      rect.setStyle("-fx-background-color: " + ThemeColors.INSET_HOVER + "; -fx-background-radius: 4; -fx-border-radius: 4; -fx-border-width: 1.5; -fx-border-color: "
          + (selected ? ThemeColors.WHITE : border) + ";");
      rect.setOnMouseClicked(e -> select(monitorId(monitor)));
      rect.setCursor(Cursor.HAND);
      canvas.getChildren().add(rect);

      // two lines limited to the monitor width, so captions of narrow monitors do not overlap their neighbours
      Label name = new Label(monitor.getFormattedName());
      name.setStyle("-fx-font-size: 0.857em; -fx-font-weight: bold; -fx-text-fill: " + ThemeColors.WHITE + ";");
      if (warn) {
        FontIcon icon = new FontIcon("mdi2a-alert-outline");
        icon.setIconSize(14);
        ThemeColors.setIconColor(icon, ThemeColors.ERROR);
        name.setGraphic(icon);
      }
      Label meta = new Label(getMonitorMeta(monitor));
      meta.getStyleClass().add("sm-small");
      VBox caption = new VBox(1, name, meta);
      caption.setMaxWidth(Math.max(w, 60));
      caption.setPrefWidth(Math.max(w, 60));
      caption.relocate(x, y + h + 6);
      canvas.getChildren().add(caption);
    }

    // screens sharing the same position are drawn as one stacked box
    Map<String, List<ScreenEntry>> stacks = getStacks();
    List<List<ScreenEntry>> sorted = new ArrayList<>();
    // the selected screen gets its own box if it is smaller than its stack, otherwise its borders would not be visible
    List<ScreenEntry> splitStack = null;
    for (List<ScreenEntry> stack : stacks.values()) {
      ScreenEntry selectedEntry = stack.stream().filter(m -> m.id().equals(selection)).findFirst().orElse(null);
      if (selectedEntry != null && !isSameSize(selectedEntry, stack.get(0))) {
        splitStack = stack;
        sorted.add(stack.stream().filter(m -> m != selectedEntry).toList());
        sorted.add(List.of(selectedEntry));
      }
      else {
        sorted.add(stack);
      }
    }
    sorted.sort(Comparator.comparingLong((List<ScreenEntry> s) -> s.get(0).area()).reversed());

    Region resizeHandle = null;
    Region selectionOutline = null;
    for (List<ScreenEntry> members : sorted) {
      ScreenEntry biggest = members.get(0);
      ScreenEntry lead = members.stream().filter(m -> m.id().equals(selection)).findFirst().orElse(biggest);
      boolean selected = lead.id().equals(selection);
      boolean stacked = members.size() > 1;
      // a click on the selected screen selects the next one of these
      List<ScreenEntry> cycle = selected && splitStack != null ? splitStack : members;
      String color = lead.source().color;

      FrontendPlayerDisplay display = biggest.display();
      double x = (display.getX() - offsetX) * scale + PAD;
      double y = (display.getY() - offsetY) * scale + PAD;
      double w = Math.max(18, display.getWidth() * scale);
      double h = Math.max(14, display.getHeight() * scale);

      if (stacked) {
        Region shadow = new Region();
        shadow.relocate(x + 4, y + 4);
        shadow.resize(w, h);
        shadow.setPrefSize(w, h);
        shadow.setMouseTransparent(true);
        shadow.setStyle("-fx-background-color: " + COLOR_MAP_BACKGROUND + "; -fx-border-color: " + color + "99; -fx-border-width: 1.5; -fx-border-radius: 3; -fx-background-radius: 3;");
        canvas.getChildren().add(shadow);
      }

      HBox box = new HBox(6);
      // the label of the selected screen is in the top left corner of the same stack
      boolean belowSelected = !selected && splitStack != null && splitStack.contains(lead);
      box.setAlignment(belowSelected ? Pos.BOTTOM_LEFT : Pos.TOP_LEFT);
      box.setPadding(new Insets(3, 6, 3, 6));
      box.relocate(x, y);
      box.setMinSize(w, h);
      box.setPrefSize(w, h);
      box.setMaxSize(w, h);
      box.resize(w, h);
      // stacked boxes need an opaque base, otherwise the stack outline behind shines through
      box.setStyle("-fx-background-color: " + (stacked ? COLOR_MAP_BACKGROUND : "transparent") + ", " + color + (selected ? "40" : "1C") + ";"
          + " -fx-background-radius: 3, 3;"
          + " -fx-border-radius: 3; -fx-border-color: " + color + "; -fx-border-width: 1.5;");
      box.setCursor(Cursor.HAND);
      if (selected) {
        selectionOutline = createSelectionOutline(box, color);
      }

      Label label = new Label(lead.name());
      label.setMinWidth(Region.USE_PREF_SIZE);
      label.setStyle("-fx-font-size: 0.857em; -fx-font-weight: bold; -fx-text-fill: " + color + ";");
      box.getChildren().add(label);
      if (stacked) {
        Label badge = new Label("+" + (members.size() - 1));
        badge.setMinWidth(Region.USE_PREF_SIZE);
        badge.setStyle("-fx-font-size: 0.857em; -fx-font-weight: bold; -fx-text-fill: " + COLOR_MAP_BACKGROUND + "; -fx-background-color: " + color
            + "; -fx-background-radius: 8; -fx-padding: 0 5 0 5;");
        box.getChildren().add(badge);
      }

      DisplayEditing editing = lead.display().getEditing();
      if (editing != null && !editing.isSizeOnly()) {
        box.setCursor(Cursor.MOVE);
        installDrag(lead, box, label, null, scale);
      }
      if (selected && editing != null && !getUpdate(lead).isFullscreen()) {
        resizeHandle = new Region();
        resizeHandle.setPrefSize(12, 12);
        resizeHandle.resize(12, 12);
        resizeHandle.setCursor(Cursor.SE_RESIZE);
        resizeHandle.setStyle("-fx-background-color: " + ThemeColors.WHITE + "; -fx-background-radius: 3; -fx-border-color: " + color + "; -fx-border-width: 2; -fx-border-radius: 3;");
        relocateHandle(resizeHandle, box, w, h);
        installDrag(lead, box, label, resizeHandle, scale);
      }

      Tooltip.install(box, new Tooltip(String.join(", ", members.stream().map(ScreenEntry::name).toList())));
      box.setOnMouseClicked(e -> {
        if (!e.isStillSincePress()) {
          // dragged
          return;
        }
        // clicking a selected stack cycles through its members
        if (selected && cycle.size() > 1) {
          int index = cycle.indexOf(lead);
          select(cycle.get((index + 1) % cycle.size()).id());
        }
        else {
          select(lead.id());
        }
      });
      canvas.getChildren().add(box);
    }
    if (selectionOutline != null) {
      canvas.getChildren().add(selectionOutline);
    }
    if (resizeHandle != null) {
      canvas.getChildren().add(resizeHandle);
    }
  }

  private static boolean isSameSize(ScreenEntry a, ScreenEntry b) {
    return a.display().getWidth() == b.display().getWidth() && a.display().getHeight() == b.display().getHeight();
  }

  /**
   * The border of the selected screen, drawn above all screens because others may cover it. It follows the box while
   * dragging and ignores the mouse, so that the screens below can still be selected.
   */
  private static Region createSelectionOutline(Region box, String color) {
    Region outline = new Region();
    outline.setMouseTransparent(true);
    outline.layoutXProperty().bind(box.layoutXProperty());
    outline.layoutYProperty().bind(box.layoutYProperty());
    outline.minWidthProperty().bind(box.minWidthProperty());
    outline.minHeightProperty().bind(box.minHeightProperty());
    outline.prefWidthProperty().bind(box.prefWidthProperty());
    outline.prefHeightProperty().bind(box.prefHeightProperty());
    outline.setStyle("-fx-border-color: " + color + ", white; -fx-border-width: 1.5, 2; -fx-border-radius: 3, 5; -fx-border-insets: 0, -3;");
    return outline;
  }

  /**
   * Groups the visible screens by their position, every group is sorted by size, biggest first.
   */
  private Map<String, List<ScreenEntry>> getStacks() {
    Map<String, List<ScreenEntry>> stacks = new LinkedHashMap<>();
    for (ScreenEntry entry : entries) {
      if (!hidden.contains(entry.id())) {
        stacks.computeIfAbsent(entry.positionKey(), k -> new ArrayList<>()).add(entry);
      }
    }
    stacks.values().forEach(list -> list.sort(Comparator.comparingLong(ScreenEntry::area).reversed()));
    return stacks;
  }

  private boolean hasError(MonitorInfo monitor) {
    String name = monitor.getFormattedName();
    return !StringUtils.isEmpty(name) && errors.stream().anyMatch(e -> e.contains(name));
  }

  private String getMonitorMeta(MonitorInfo monitor) {
    String resolution = monitor.getWidth() + " × " + monitor.getHeight();
    if (monitor.isPrimary()) {
      return Messages.get("components.screens.monitor_meta_primary", monitor.getId(), resolution);
    }
    return Messages.get("components.screens.monitor_meta", monitor.getId(), resolution);
  }

  private static String monitorId(MonitorInfo monitor) {
    return "monitor:" + monitor.getId();
  }

  @Nullable
  private ScreenEntry findEntry(@Nullable String id) {
    return entries.stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
  }

  @Nullable
  private MonitorInfo findMonitor(@Nullable String id) {
    return monitors.stream().filter(m -> monitorId(m).equals(id)).findFirst().orElse(null);
  }

  /**
   * The monitor containing the top left corner of the display, the primary one as fallback.
   */
  @Nullable
  private MonitorInfo getMonitorOf(FrontendPlayerDisplay display) {
    for (MonitorInfo monitor : monitors) {
      if (display.getX() >= monitor.getX() && display.getX() < monitor.getX() + monitor.getWidth()
          && display.getY() >= monitor.getY() && display.getY() < monitor.getY() + monitor.getHeight()) {
        return monitor;
      }
    }
    return monitors.stream().filter(MonitorInfo::isPrimary).findFirst().orElse(monitors.isEmpty() ? null : monitors.get(0));
  }

  //------------------------------------------- inspector --------------------------------------------------------------

  private void renderInspector() {
    inspector.getChildren().clear();

    ScreenEntry entry = findEntry(selection);
    MonitorInfo selectedMonitor = findMonitor(selection);
    if (entry == null && selectedMonitor == null) {
      Label hint = new Label(Messages.get("components.screens.select_hint"));
      hint.getStyleClass().add("sm-hint");
      hint.setWrapText(true);
      inspector.getChildren().add(hint);
      return;
    }

    VBox head = new VBox(6);
    Label caption = new Label(Messages.get("components.screens.selected").toUpperCase());
    caption.getStyleClass().add("sm-caption");
    head.getChildren().add(caption);

    GridPane details = new GridPane();
    details.setHgap(14);
    details.setVgap(10);
    ColumnConstraints c0 = new ColumnConstraints();
    c0.setMinWidth(Region.USE_PREF_SIZE);
    ColumnConstraints c1 = new ColumnConstraints();
    c1.setHgrow(Priority.ALWAYS);
    details.getColumnConstraints().addAll(c0, c1);

    if (entry != null) {
      FrontendPlayerDisplay display = entry.display();
      TextEditorFile configFile = display.getConfigFile();
      Label name = new Label(entry.name());
      name.getStyleClass().add("sm-title");
      FlowPane sourceChips = new FlowPane(6, 6, createSourceChip(Messages.get(entry.source().chipKey), entry.source().color));
      if (display.isEmbedded()) {
        sourceChips.getChildren().add(createSourceChip(Messages.get("backglass.dmd_windows.output_embedded"), ThemeColors.MUTED));
      }
      head.getChildren().addAll(name, sourceChips);

      VBox stackPane = new VBox();
      stackPane.managedProperty().bind(stackPane.visibleProperty());
      renderDetails(details, entry);
      renderStack(stackPane, entry);
      inspector.getChildren().addAll(head, details);
      if (display.getEditing() != null) {
        inspector.getChildren().add(createForm(entry, details, stackPane));
      }
      else if (display.getMissingIniPath() != null) {
        inspector.getChildren().add(createHint(getMissingIniText(display.getMissingIniPath())));
      }
      if (configFile != null) {
        Button editButton = new Button(Messages.get("dialog.edit_named", getFileName(configFile)), createEditIcon());
        editButton.setMnemonicParsing(false);
        editButton.getStyleClass().add("sm-button");
        editButton.setTooltip(new Tooltip(configFile.getPath()));
        editButton.setOnAction(e -> editConfigFile(configFile));
        inspector.getChildren().add(editButton);
      }
      inspector.getChildren().add(stackPane);
    }
    else {
      Label name = new Label(selectedMonitor.getFormattedName());
      name.getStyleClass().add("sm-title");
      head.getChildren().addAll(name, createSourceChip(Messages.get("components.screens.monitor"), ThemeColors.MUTED));

      int row = 0;
      addDetail(details, row++, Messages.get("components.screens.id"), String.valueOf(selectedMonitor.getId()));
      addDetail(details, row++, Messages.get("components.screens.position"),
          "x " + Math.round(selectedMonitor.getX()) + " · y " + Math.round(selectedMonitor.getY()));
      addDetail(details, row++, Messages.get("components.screens.size"), selectedMonitor.getWidth() + " × " + selectedMonitor.getHeight());
      addDetail(details, row++, Messages.get("components.screens.primary"),
          Messages.get(selectedMonitor.isPrimary() ? "components.screens.yes" : "components.screens.no"));
      if (selectedMonitor.getScaling() > 0) {
        addDetail(details, row++, Messages.get("components.screens.scaling"), Math.round(selectedMonitor.getScaling() * 100) + "%");
      }
      long screenCount = entries.stream().filter(e -> !hidden.contains(e.id()) && selectedMonitor.equals(getMonitorOf(e.display()))).count();
      addDetail(details, row, Messages.get("components.screens.screens_on_monitor"), String.valueOf(screenCount));
      inspector.getChildren().addAll(head, details);

      if (hasError(selectedMonitor)) {
        String monitorName = selectedMonitor.getFormattedName();
        VBox errorBox = new VBox(4);
        errorBox.getStyleClass().add("sm-alert");
        errorBox.setPadding(new Insets(10, 12, 10, 12));
        errors.stream().filter(e -> e.contains(monitorName)).forEach(e -> {
          Label l = new Label(e);
          l.setWrapText(true);
          l.getStyleClass().add("sm-alert-text");
          errorBox.getChildren().add(l);
        });
        inspector.getChildren().add(errorBox);
      }
    }
  }

  private static String getMissingIniText(String path) {
    return Messages.get("components.vpx.check.windows_ini_missing", path);
  }

  private void renderDetails(GridPane details, ScreenEntry entry) {
    details.getChildren().clear();
    FrontendPlayerDisplay display = entry.display();
    MonitorInfo monitor = getMonitorOf(display);
    int row = 0;
    if (monitor != null) {
      String monitorText = monitor.getFormattedName();
      if (hasError(monitor)) {
        monitorText = Messages.get("components.screens.unsupported_position", monitorText);
      }
      addDetail(details, row++, Messages.get("components.screens.monitor"), monitorText);
      addDetail(details, row++, Messages.get("components.screens.position"),
          "x " + Math.round(display.getX() - monitor.getX()) + " · y " + Math.round(display.getY() - monitor.getY()));
    }
    else {
      addDetail(details, row++, Messages.get("components.screens.position"), "x " + display.getX() + " · y " + display.getY());
    }
    addDetail(details, row++, Messages.get("components.screens.size"), display.getWidth() + " × " + display.getHeight());
    if (monitor != null && monitor.getWidth() > 0 && monitor.getHeight() > 0) {
      long coverage = Math.round(entry.area() * 100.0 / ((long) monitor.getWidth() * monitor.getHeight()));
      addDetail(details, row++, Messages.get("components.screens.coverage"), Messages.get("components.screens.coverage_value", coverage));
    }
    if (display.getRotation() != 0) {
      addDetail(details, row, Messages.get("components.screens.rotation"), display.getRotation() + "°");
    }
  }

  private void renderStack(VBox stackPane, ScreenEntry entry) {
    stackPane.getChildren().clear();
    List<ScreenEntry> others = new ArrayList<>(getStacks().getOrDefault(entry.positionKey(), Collections.emptyList()));
    others.removeIf(o -> o.id().equals(entry.id()));
    if (!others.isEmpty() && !hidden.contains(entry.id())) {
      VBox stackBox = new VBox(8);
      stackBox.getStyleClass().add("sm-inset");
      stackBox.setPadding(new Insets(12));
      Label title = new Label(others.size() == 1 ? Messages.get("components.screens.same_position_one")
          : Messages.get("components.screens.same_position", others.size()));
      title.getStyleClass().add("sm-text");
      title.setWrapText(true);
      FlowPane chips = new FlowPane(6, 6);
      for (ScreenEntry other : others) {
        Button chip = new Button(other.name());
        chip.getStyleClass().add("sm-chip");
        chip.setOnAction(e -> select(other.id()));
        chips.getChildren().add(chip);
      }
      stackBox.getChildren().addAll(title, chips);
      stackPane.getChildren().add(stackBox);
    }
    stackPane.setVisible(!stackPane.getChildren().isEmpty());
  }

  /**
   * The form to change the size and position of the screen. The changes are shown on the map, but not saved yet.
   */
  private VBox createForm(ScreenEntry entry, GridPane details, VBox stackPane) {
    String id = entry.id();
    FrontendPlayerDisplay display = entry.display();
    DisplayEditing editing = display.getEditing();
    DisplayUpdate values = getUpdate(entry);

    VBox form = new VBox(10);
    Label caption = new Label(Messages.get("components.screens.edit_title").toUpperCase());
    caption.getStyleClass().add("sm-caption");
    form.getChildren().add(caption);

    if (editing.isSizeOnly()) {
      form.getChildren().add(createHint(Messages.get("components.screens.edit_playfield_hint")));
    }
    else if (display.isEmbedded()) {
      form.getChildren().add(createHint(Messages.get("components.screens.edit_embedded_hint")));
    }
    else {
      form.getChildren().add(createHint(Messages.get("components.screens.edit_drag_hint")));
      ComboBox<DisplayArea> monitorCombo = new ComboBox<>();
      monitorCombo.setMaxWidth(Double.MAX_VALUE);
      monitorCombo.setConverter(new StringConverter<>() {
        @Override
        public String toString(DisplayArea area) {
          MonitorInfo monitor = area != null ? findMonitor("monitor:" + area.getId()) : null;
          return monitor != null ? monitor.getFormattedName() + " (" + monitor.getWidth() + " × " + monitor.getHeight() + ")" : "";
        }

        @Override
        public DisplayArea fromString(String text) {
          return null;
        }
      });
      monitorCombo.getItems().addAll(editing.getAreas());
      monitorCombo.setValue(editing.getArea(values.getAreaId()));
      monitorCombo.setDisable(saving || editing.getAreas().size() < 2);
      monitorCombo.setOnAction(e -> {
        DisplayArea area = monitorCombo.getValue();
        DisplayUpdate current = getUpdate(entry);
        if (area != null) {
          setEdit(id, fitIntoArea(display, area, current.getX(), current.getY(), current.getWidth(), current.getHeight(), current.isFullscreen()));
          // not while the popup is closing
          Platform.runLater(() -> select(id));
        }
      });
      form.getChildren().add(monitorCombo);
      if (editing.getTarget() == DisplayUpdate.Target.VpxIni && editing.getAreas().size() < monitors.size()) {
        form.getChildren().add(createHint(Messages.get("components.screens.edit_monitors_hint")));
      }
      if (editing.getTarget() == DisplayUpdate.Target.Frontend) {
        form.getChildren().add(createHint(Messages.get("components.screens.edit_frontend_hint", StringUtils.defaultString(frontendName))));
      }
    }

    if (editing.isFullscreenSupported()) {
      CheckBox fullscreen = new CheckBox(Messages.get("components.screens.fullscreen"));
      fullscreen.setSelected(values.isFullscreen());
      fullscreen.setDisable(saving);
      fullscreen.setOnAction(e -> {
        DisplayUpdate current = getUpdate(entry);
        setEdit(id, createUpdate(display, editing.getArea(current.getAreaId()), current.getX(), current.getY(),
            current.getWidth(), current.getHeight(), fullscreen.isSelected()));
        Platform.runLater(() -> select(id));
      });
      form.getChildren().add(fullscreen);
    }

    Label error = new Label();
    error.getStyleClass().add("sm-field-error");
    error.setWrapText(true);
    FontIcon errorIcon = new FontIcon("mdi2a-alert-circle-outline");
    errorIcon.setIconSize(16);
    ThemeColors.setIconColor(errorIcon, ThemeColors.ERROR);
    error.setGraphic(errorIcon);
    error.managedProperty().bind(error.visibleProperty());

    Button saveButton = new Button();
    saveButton.getStyleClass().add("sm-accent-button");
    saveButton.setMaxWidth(Double.MAX_VALUE);
    saveButton.setOnAction(e -> saveEdits());
    Button resetButton = new Button(Messages.get("common.reset"));
    resetButton.getStyleClass().add("sm-button");
    resetButton.setMaxWidth(Double.MAX_VALUE);
    resetButton.setOnAction(e -> {
      setEdit(id, toUpdate(originals.get(id)));
      select(id);
    });

    Runnable updateState = () -> {
      String message = validate(getUpdate(entry), editing);
      error.setText(message);
      error.setVisible(message != null);
      boolean invalid = entries.stream().anyMatch(e -> edits.containsKey(e.id()) && validate(edits.get(e.id()), e.display().getEditing()) != null);
      saveButton.setText(edits.size() > 1 ? Messages.get("components.screens.save_all", edits.size()) : Messages.get("common.save"));
      saveButton.setDisable(saving || edits.isEmpty() || invalid);
      resetButton.setDisable(saving || !edits.containsKey(id));
    };

    // the form itself is not rendered again, the text fields would lose the focus
    int[] numbers = {values.getX(), values.getY(), values.getWidth(), values.getHeight()};
    Runnable onChange = () -> {
      DisplayUpdate current = getUpdate(entry);
      setEdit(id, createUpdate(display, editing.getArea(current.getAreaId()), numbers[0], numbers[1], numbers[2], numbers[3], current.isFullscreen()));
      ScreenEntry updated = findEntry(id);
      if (updated != null) {
        renderDetails(details, updated);
        renderStack(stackPane, updated);
      }
      renderList();
      scheduleRenderMap();
      updateState.run();
    };

    GridPane grid = new GridPane();
    grid.setHgap(10);
    grid.setVgap(8);
    boolean disabled = saving || values.isFullscreen();
    String[] labels = {"X", "Y", Messages.get("tables.dmd_position.label_width"), Messages.get("tables.dmd_position.label_height")};
    // the ratio is not read while typing, the first digits of a number would change it
    ScreenRatio[] ratio = {getRatioToKeep(id, numbers[2], numbers[3])};
    List<Spinner<Integer>> spinners = new ArrayList<>(Collections.nCopies(labels.length, null));
    boolean[] adjusting = {false};
    int row = 0;
    for (int i = editing.isSizeOnly() ? 2 : 0; i < labels.length; i++) {
      int index = i;
      int min = i >= 2 ? 1 : editing.isInsideArea() ? 0 : -MAX_VALUE;
      Label label = new Label(labels[i]);
      label.getStyleClass().add("sm-hint");
      label.setMinWidth(Region.USE_PREF_SIZE);
      Spinner<Integer> spinner = createSpinner(min, numbers[i], value -> {
        if (adjusting[0]) {
          return;
        }
        numbers[index] = value;
        if (index >= 2 && ratio[0] != null) {
          int other = index == 2 ? 3 : 2;
          numbers[other] = Math.clamp(index == 2 ? ratio[0].heightFor(value) : ratio[0].widthFor(value), 1, MAX_VALUE);
          adjusting[0] = true;
          try {
            spinners.get(other).getValueFactory().setValue(numbers[other]);
            // the value is not changed if another number has been typed but not committed
            spinners.get(other).getEditor().setText(String.valueOf(numbers[other]));
          }
          finally {
            adjusting[0] = false;
          }
        }
        onChange.run();
      });
      spinners.set(i, spinner);
      spinner.setDisable(disabled);
      grid.addRow(row++, label, spinner);
    }

    CheckBox keepRatioCheckbox = new CheckBox(Messages.get("components.screens.keep_ratio"));
    keepRatioCheckbox.setSelected(keepRatio);
    keepRatioCheckbox.setDisable(disabled);
    keepRatioCheckbox.setTooltip(new Tooltip(Messages.get("components.screens.keep_ratio_tooltip")));
    keepRatioCheckbox.setOnAction(e -> {
      keepRatio = keepRatioCheckbox.isSelected();
      LocalUISettings.saveProperty(KEEP_RATIO_KEY, String.valueOf(keepRatio));
      ratios.clear();
      ratio[0] = getRatioToKeep(id, numbers[2], numbers[3]);
    });

    FlowPane sizeButtons = createSizeButtons(entry);
    sizeButtons.setDisable(disabled);

    HBox buttons = new HBox(8, resetButton, saveButton);
    HBox.setHgrow(resetButton, Priority.ALWAYS);
    HBox.setHgrow(saveButton, Priority.ALWAYS);
    form.getChildren().addAll(sizeButtons, grid, keepRatioCheckbox, error, buttons);
    updateState.run();
    return form;
  }

  /**
   * Buttons for common sizes, they are relative to the monitor or to the playfield window for embedded windows.
   */
  private FlowPane createSizeButtons(ScreenEntry entry) {
    FlowPane pane = new FlowPane(6, 6);
    pane.getChildren().add(createSizeButton(Messages.get("components.screens.full_size"),
        Messages.get("components.screens.full_size_tooltip"), () -> applyFullSize(entry)));
    for (ScreenRatio ratio : RATIO_PRESETS) {
      String text = ratio.width() + ":" + ratio.height();
      pane.getChildren().add(createSizeButton(text, Messages.get("components.screens.ratio_tooltip", text), () -> applyRatio(entry, ratio)));
    }
    if (!entry.display().getEditing().isSizeOnly()) {
      pane.getChildren().add(createSizeButton(Messages.get("components.screens.center"),
          Messages.get("components.screens.center_tooltip"), () -> applyCenter(entry)));
    }
    return pane;
  }

  private static Button createSizeButton(String text, String tooltip, Runnable action) {
    Button button = new Button(text);
    button.setMnemonicParsing(false);
    button.getStyleClass().add("sm-chip");
    button.setTooltip(new Tooltip(tooltip));
    button.setOnAction(e -> action.run());
    return button;
  }

  private void applyFullSize(ScreenEntry entry) {
    DisplayArea area = entry.display().getEditing().getArea(getUpdate(entry).getAreaId());
    ratioPresets.remove(entry.id());
    applyBounds(entry, area, 0, 0, area.getWidth(), area.getHeight());
  }

  /**
   * Keeps the width of the screen, unless the screen would be larger than its area.
   */
  private void applyRatio(ScreenEntry entry, ScreenRatio ratio) {
    String id = entry.id();
    DisplayUpdate current = getUpdate(entry);
    DisplayArea area = entry.display().getEditing().getArea(current.getAreaId());

    // the screen must not get smaller and smaller when trying several ratios
    RatioPreset last = ratioPresets.get(id);
    boolean unchanged = last != null && last.width() == current.getWidth() && last.height() == current.getHeight();
    int width = unchanged ? last.previousWidth() : current.getWidth();

    int[] size = ratio.fit(width, area.getWidth(), area.getHeight());
    ratioPresets.put(id, new RatioPreset(width, size[0], size[1]));
    // the exact ratio instead of the rounded size
    ratios.put(id, ratio);
    applyBounds(entry, area, current.getX(), current.getY(), size[0], size[1]);
  }

  private void applyCenter(ScreenEntry entry) {
    DisplayUpdate current = getUpdate(entry);
    DisplayArea area = entry.display().getEditing().getArea(current.getAreaId());
    applyBounds(entry, area, (area.getWidth() - current.getWidth()) / 2, (area.getHeight() - current.getHeight()) / 2,
        current.getWidth(), current.getHeight());
  }

  /**
   * Moves the screen into its area if it is not larger, the position of screens without one is not changed.
   */
  private void applyBounds(ScreenEntry entry, DisplayArea area, int x, int y, int width, int height) {
    if (entry.display().getEditing().isSizeOnly()) {
      DisplayUpdate current = getUpdate(entry);
      x = current.getX();
      y = current.getY();
    }
    else if (width <= area.getWidth() && height <= area.getHeight()) {
      x = Math.clamp(x, 0, area.getWidth() - width);
      y = Math.clamp(y, 0, area.getHeight() - height);
    }
    setEdit(entry.id(), createUpdate(entry.display(), area, x, y, width, height, false));
    select(entry.id());
  }

  private static Label createHint(String text) {
    Label hint = new Label(text);
    hint.getStyleClass().add("sm-small");
    hint.setWrapText(true);
    return hint;
  }

  /**
   * @param listener called for every valid number, also while typing
   */
  private static Spinner<Integer> createSpinner(int min, int value, IntConsumer listener) {
    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(Math.min(min, value), MAX_VALUE, value);
    factory.setConverter(new StringConverter<>() {
      @Override
      public String toString(Integer number) {
        return String.valueOf(number);
      }

      @Override
      public Integer fromString(String text) {
        Integer number = parseNumber(text);
        return number != null ? number : factory.getValue();
      }
    });
    Spinner<Integer> spinner = new Spinner<>(factory);
    spinner.setEditable(true);
    spinner.setPrefWidth(110);
    spinner.getEditor().setTextFormatter(new TextFormatter<>(change -> change.getControlNewText().matches("-?\\d{0,5}") ? change : null));
    spinner.getEditor().textProperty().addListener((obs, o, n) -> {
      Integer number = parseNumber(n);
      if (number != null) {
        listener.accept(number);
      }
    });
    spinner.getEditor().focusedProperty().addListener((obs, o, focused) -> {
      if (!focused && parseNumber(spinner.getEditor().getText()) == null) {
        spinner.getEditor().setText(String.valueOf(factory.getValue()));
      }
    });
    return spinner;
  }

  @Nullable
  private static Integer parseNumber(String text) {
    try {
      return Integer.valueOf(text);
    }
    catch (NumberFormatException e) {
      return null;
    }
  }

  private void addDetail(GridPane grid, int row, String key, String value) {
    Label keyLabel = new Label(key);
    keyLabel.getStyleClass().add("sm-hint");
    Label valueLabel = new Label(value);
    valueLabel.getStyleClass().add("sm-text");
    valueLabel.setWrapText(true);
    grid.add(keyLabel, 0, row);
    grid.add(valueLabel, 1, row);
  }

  private Label createSourceChip(String text, String color) {
    Label chip = new Label(text);
    chip.setStyle("-fx-font-size: 0.857em; -fx-font-weight: bold; -fx-text-fill: " + color + "; -fx-background-color: " + color
        + "26; -fx-background-radius: 11; -fx-padding: 3 10 3 10;");
    return chip;
  }
}
