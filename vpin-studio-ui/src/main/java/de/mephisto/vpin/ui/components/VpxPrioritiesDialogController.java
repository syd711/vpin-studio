package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.RendererPriority;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Edits the renderer priorities of the display windows of VPX 10.9: one row per renderer, one column per window, and
 * the resulting order of every window below.
 */
public class VpxPrioritiesDialogController implements DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(VpxPrioritiesDialogController.class);

  private static final String KEY = "components.vpx.check.";

  @FXML
  private GridPane priorityGrid;
  @FXML
  private GridPane orderGrid;
  @FXML
  private HBox tieBox;
  @FXML
  private Button saveBtn;

  private Stage stage;
  private int emulatorId;
  private final List<WindowEditor> editors = new ArrayList<>();
  @Nullable
  private VpxSettingsCheck updatedCheck;

  /** the edited copy of a window, the original values are the ones of the ini */
  private record WindowEditor(@NonNull DisplayCheck display, @NonNull Map<String, Integer> original,
                              @NonNull Map<String, Spinner<Integer>> spinners, @NonNull Label order, @NonNull FontIcon warning) {
  }

  void setData(@NonNull Stage stage, int emulatorId, @NonNull List<DisplayCheck> displays) {
    this.stage = stage;
    this.emulatorId = emulatorId;

    Map<String, Integer> rows = new LinkedHashMap<>();
    for (DisplayCheck display : displays) {
      int column = editors.size() + 1;
      // the pill is placed below the name, the columns are too narrow for both in one line
      VBox header = new VBox(4, bold(Messages.get(KEY + "window." + display.getWindow().name())));
      header.setAlignment(Pos.TOP_LEFT);
      if (!display.isEnabled()) {
        header.getChildren().add(VpxSettingsCheckController.pill(Messages.get(KEY + "window_off"), "sm-pill-unknown"));
      }
      priorityGrid.add(header, column, 0);

      WindowEditor editor = createEditor(display);
      editors.add(editor);
      for (RendererPriority renderer : editor.display().getRenderers()) {
        Integer row = rows.get(renderer.getId());
        if (row == null) {
          row = rows.size() + 1;
          rows.put(renderer.getId(), row);
          priorityGrid.add(rendererLabel(renderer), 0, row);
        }
        Spinner<Integer> spinner = createSpinner(renderer);
        editor.spinners().put(renderer.getId(), spinner);
        priorityGrid.add(spinner, column, row);
      }

      Label window = VpxSettingsCheckController.text(Messages.get(KEY + "window." + display.getWindow().name()));
      orderGrid.addRow(column - 1, window, editor.warning(), editor.order());
    }
    refresh();
  }

  /** @return the check after saving, null if nothing has been saved */
  @Nullable
  VpxSettingsCheck getUpdatedCheck() {
    return updatedCheck;
  }

  private static WindowEditor createEditor(DisplayCheck display) {
    DisplayCheck copy = new DisplayCheck();
    copy.setWindow(display.getWindow());
    copy.setOutputMode(display.getOutputMode());
    Map<String, Integer> original = new LinkedHashMap<>();
    for (RendererPriority renderer : display.getRenderers()) {
      copy.getRenderers().add(new RendererPriority(renderer.getId(), renderer.isPluginEnabled(), renderer.getPriority(), renderer.getRecommended()));
      original.put(renderer.getId(), renderer.getEffectivePriority());
    }
    FontIcon warning = new FontIcon("mdi2a-alert-outline");
    warning.setIconSize(16);
    warning.getStyleClass().add("c-icon-warn");
    return new WindowEditor(copy, original, new LinkedHashMap<>(), VpxSettingsCheckController.mono(""), warning);
  }

  private static Label rendererLabel(RendererPriority renderer) {
    String name = Messages.get(KEY + "renderer." + renderer.getId());
    if (renderer.isPluginEnabled()) {
      return VpxSettingsCheckController.text(name);
    }
    return VpxSettingsCheckController.hint(Messages.get(KEY + "priorities.plugin_disabled", name));
  }

  private static Label bold(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("sm-text-bold");
    return label;
  }

  private Spinner<Integer> createSpinner(RendererPriority renderer) {
    int original = renderer.getEffectivePriority();
    // a negative value can only be kept, VPX does not offer it
    SpinnerValueFactory<Integer> factory = new SpinnerValueFactory<>() {
      @Override
      public void decrement(int steps) {
        if (getValue() > RendererPriority.MIN) {
          setValue(Math.max(RendererPriority.MIN, getValue() - steps));
        }
      }

      @Override
      public void increment(int steps) {
        setValue(Math.clamp((long) getValue() + steps, RendererPriority.MIN, RendererPriority.MAX));
      }
    };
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
    factory.setValue(original);

    Spinner<Integer> spinner = new Spinner<>(factory);
    spinner.setEditable(true);
    spinner.setPrefWidth(100);
    spinner.getEditor().setTextFormatter(new TextFormatter<>(change ->
        change.getControlNewText().matches("\\d{0,2}|100") || change.getControlNewText().equals(String.valueOf(original)) ? change : null));
    spinner.getEditor().textProperty().addListener((obs, o, text) -> {
      Integer number = parseNumber(text);
      if (number != null) {
        renderer.setPriority(number);
        refresh();
      }
    });
    spinner.getEditor().focusedProperty().addListener((obs, o, focused) -> {
      if (!focused && parseNumber(spinner.getEditor().getText()) == null) {
        spinner.getEditor().setText(String.valueOf(renderer.getEffectivePriority()));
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

  private void refresh() {
    boolean anyTie = false;
    for (WindowEditor editor : editors) {
      List<String> tied = editor.display().findTiedRenderers();
      editor.order().setText(getOrder(editor.display(), tied));
      boolean warn = editor.display().isEnabled() && !tied.isEmpty();
      editor.warning().setVisible(warn);
      anyTie |= warn;
    }
    // stays managed, the window does not grow when it is shown
    tieBox.setVisible(anyTie);
    saveBtn.setDisable(getChanges().isEmpty());
  }

  /** the renderers in the order VPX asks them, tied ones are joined with "=" */
  private static String getOrder(DisplayCheck display, List<String> tied) {
    List<RendererPriority> renderers = display.getRenderers().stream()
        .filter(r -> r.isPluginEnabled() && r.getEffectivePriority() >= 0)
        .sorted(Comparator.comparingInt(RendererPriority::getEffectivePriority).reversed())
        .toList();
    StringBuilder order = new StringBuilder();
    RendererPriority previous = null;
    for (RendererPriority renderer : renderers) {
      if (previous != null) {
        boolean tie = previous.getEffectivePriority() == renderer.getEffectivePriority()
            && tied.contains(previous.getId()) && tied.contains(renderer.getId());
        order.append(tie ? "  =  " : "  →  ");
      }
      order.append(Messages.get(KEY + "renderer." + renderer.getId()));
      previous = renderer;
    }
    return order.toString();
  }

  /** only the changed values, the others stay as they are in the ini, also if they are not set */
  private Map<DisplayWindow, Map<String, Integer>> getChanges() {
    Map<DisplayWindow, Map<String, Integer>> changes = new EnumMap<>(DisplayWindow.class);
    for (WindowEditor editor : editors) {
      for (RendererPriority renderer : editor.display().getRenderers()) {
        int value = renderer.getEffectivePriority();
        if (value != editor.original().get(renderer.getId())) {
          changes.computeIfAbsent(editor.display().getWindow(), w -> new LinkedHashMap<>()).put(renderer.getId(), value);
        }
      }
    }
    return changes;
  }

  @FXML
  private void onRecommended() {
    for (WindowEditor editor : editors) {
      for (RendererPriority renderer : editor.display().getRenderers()) {
        Spinner<Integer> spinner = editor.spinners().get(renderer.getId());
        spinner.getValueFactory().setValue(renderer.getRecommended());
        // the value does not change if another one has only been typed so far
        spinner.getEditor().setText(String.valueOf(renderer.getRecommended()));
      }
    }
  }

  @FXML
  private void onSave() {
    Map<DisplayWindow, Map<String, Integer>> changes = getChanges();
    if (changes.isEmpty()) {
      return;
    }
    stage.getScene().getRoot().setDisable(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().savePriorities(emulatorId, changes))
        .thenAcceptLater(check -> {
          updatedCheck = check;
          stage.close();
        })
        .onErrorLater(e -> {
          Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
          LOG.error("Failed to save the renderer priorities: {}", cause.getMessage(), cause);
          stage.getScene().getRoot().setDisable(false);
          WidgetFactory.showAlert(stage, Messages.get(KEY + "apply_priorities_failed", cause.getMessage()));
        });
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    stage.close();
  }

  @Override
  public void onDialogCancel() {
  }
}
