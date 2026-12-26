package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.function.Function;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Edits the screen and the display mode of a floating display window of VPX 10.9.
 */
public class VpxWindowDialogController implements DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(VpxWindowDialogController.class);

  private static final String KEY = "components.vpx.check.";

  @FXML
  private ComboBox<MonitorInfo> screenCombo;
  @FXML
  private ComboBox<Integer> modeCombo;
  @FXML
  private Label screensHint;
  @FXML
  private HBox playfieldBox;
  @FXML
  private Button saveBtn;

  private Stage stage;
  private VpxSettingsCheck check;
  private DisplayCheck display;
  private int currentMode;
  private boolean saved;

  void setData(@NonNull Stage stage, @NonNull VpxSettingsCheck check, @NonNull DisplayCheck display) {
    this.stage = stage;
    this.check = check;
    this.display = display;
    this.currentMode = Math.clamp(display.getFullScreenMode(), 0, 2);

    screenCombo.setConverter(converter(VpxWindowDialogController::getMonitorLabel));
    screenCombo.getItems().setAll(check.getMonitors());
    check.getMonitors().stream().filter(m -> m.getId() == display.getMonitorId()).findFirst().ifPresent(screenCombo::setValue);

    modeCombo.setConverter(converter(mode -> Messages.get(KEY + "fullscreen." + mode)));
    // exclusive fullscreen is not supported by all builds and needs a video mode, so it can only be selected in VPX
    modeCombo.getItems().setAll(currentMode == 2 ? List.of(0, 1, 2) : List.of(0, 1));
    modeCombo.setValue(currentMode);

    // the names VPX uses for the displays are only known on Windows
    boolean namesUnknown = check.getMonitors().stream().anyMatch(m -> StringUtils.isEmpty(m.getVpxDisplayId()));
    screensHint.setVisible(namesUnknown);
    screensHint.setManaged(namesUnknown);

    screenCombo.valueProperty().addListener((obs, o, n) -> refresh());
    modeCombo.valueProperty().addListener((obs, o, n) -> refresh());
    refresh();
  }

  boolean isSaved() {
    return saved;
  }

  /** e.g. "Gigabyte M32U (3840 × 2160)", with the device name if the one of the monitor is unknown */
  @NonNull
  static String getMonitorLabel(@NonNull MonitorInfo monitor) {
    String name = StringUtils.substringBeforeLast(monitor.getVpxDisplayId(), " [");
    if (StringUtils.isEmpty(name)) {
      name = monitor.getFormattedName();
    }
    // the id tells several monitors of the same model apart
    return monitor.getId() + ": " + name + " (" + monitor.getWidth() + " × " + monitor.getHeight() + ")";
  }

  private static <T> StringConverter<T> converter(Function<T, String> label) {
    return new StringConverter<>() {
      @Override
      public String toString(T value) {
        return value != null ? label.apply(value) : "";
      }

      @Override
      public T fromString(String s) {
        return null;
      }
    };
  }

  private void refresh() {
    MonitorInfo monitor = screenCombo.getValue();
    int mode = modeCombo.getValue();
    // stays managed, the window does not grow when it is shown
    playfieldBox.setVisible(monitor != null && mode != 0 && monitor.getId() == check.getPlayfieldMonitorId());
    saveBtn.setDisable(monitor == null || (monitor.getId() == display.getMonitorId() && mode == currentMode));
  }

  @FXML
  private void onSave() {
    int monitorId = screenCombo.getValue().getId();
    int mode = modeCombo.getValue();
    stage.getScene().getRoot().setDisable(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().setWindowPlacement(check.getEmulatorId(), display.getWindow(), monitorId, mode))
        .thenAcceptLater(updated -> {
          saved = true;
          stage.close();
        })
        .onErrorLater(e -> {
          Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
          LOG.error("Failed to change the {} window: {}", display.getWindow(), cause.getMessage(), cause);
          stage.getScene().getRoot().setDisable(false);
          WidgetFactory.showAlert(stage, Messages.get(KEY + "window_update_failed",
              Messages.get(KEY + "window." + display.getWindow().name())), cause.getMessage());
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
