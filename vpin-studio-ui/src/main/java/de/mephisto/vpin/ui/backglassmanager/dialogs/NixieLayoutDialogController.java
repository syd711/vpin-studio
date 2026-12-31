package de.mephisto.vpin.ui.backglassmanager.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.ui.backglassmanager.NixiePriority;
import de.mephisto.vpin.ui.util.PreferenceBindingUtil;
import de.mephisto.vpin.ui.util.SegmentedToggles;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The DMD and segment displays the Nixie plugin of VPX 10.9 draws on the ScoreView, for one table or all tables.
 */
public class NixieLayoutDialogController implements Initializable, DialogController {
  /** combo box item of the table renderer: the setting of all tables */
  private static final String INHERITED = "";

  @FXML
  private ToggleButton tableToggle;
  @FXML
  private ToggleButton globalToggle;
  @FXML
  private Label stateLabel;
  @FXML
  private Label pathLabel;
  @FXML
  private HBox layoutBox;
  @FXML
  private Label layoutLabel;
  @FXML
  private Button layoutBtn;
  @FXML
  private HBox warningBox;
  @FXML
  private Label warningLabel;
  @FXML
  private GridPane form;
  @FXML
  private ComboBox<String> rendererCombo;
  @FXML
  private ComboBox<String> dmdStyleCombo;
  @FXML
  private ComboBox<String> segmentStyleCombo;
  @FXML
  private ColorPicker tintPicker;
  @FXML
  private Button tintResetBtn;
  @FXML
  private ComboBox<String> glassCombo;
  @FXML
  private Button resetBtn;
  @FXML
  private Button cancelBtn;
  @FXML
  private Button saveBtn;

  private Stage stage;
  private int emulatorId;
  private int gameId;
  private NixieSettings settings;
  /** the unsaved changes, applied to the settings already: they are applied again if the other scope is reset */
  private final List<Consumer<NixieLayout>> tableChanges = new ArrayList<>();
  private final List<Consumer<NixieLayout>> globalChanges = new ArrayList<>();
  private boolean updating;
  private boolean tableChanged;
  private boolean globalChanged;
  /** the display layout has been saved by its own dialog */
  private boolean layoutSaved;

  @Override
  public void initialize(URL url, ResourceBundle resources) {
    SegmentedToggles.keepSelected(tableToggle, globalToggle);
    tableToggle.selectedProperty().addListener((obs, old, selected) -> refresh());
    warningBox.managedProperty().bind(warningBox.visibleProperty());

    dmdStyleCombo.setItems(FXCollections.observableArrayList(NixieSettings.DMD_STYLES));
    segmentStyleCombo.setItems(FXCollections.observableArrayList(NixieSettings.SEGMENT_STYLES));
    rendererCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(String renderer) {
        return getRendererLabel(renderer);
      }

      @Override
      public String fromString(String string) {
        return null;
      }
    });
    glassCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(String image) {
        return image != null ? image.replaceFirst("(?i)^Glass-", "").replaceFirst("\\.[^.]+$", "").replace('-', ' ') : null;
      }

      @Override
      public String fromString(String string) {
        return null;
      }
    });

    List.of(dmdStyleCombo, segmentStyleCombo, glassCombo).forEach(NixieLayoutDialogController::showPromptForNull);

    rendererCombo.valueProperty().addListener((obs, old, value) -> change(l -> l.setRenderer(INHERITED.equals(value) ? null : value)));
    dmdStyleCombo.valueProperty().addListener((obs, old, value) -> change(l -> l.setDmdStyle(value)));
    segmentStyleCombo.valueProperty().addListener((obs, old, value) -> change(l -> l.setSegmentStyle(value)));
    glassCombo.valueProperty().addListener((obs, old, value) -> change(l -> l.setGlassImage(value)));
    tintPicker.valueProperty().addListener((obs, old, value) -> {
      change(l -> l.setTint(PreferenceBindingUtil.toHexString(value).substring(0, 7).toUpperCase()));
      refreshTintReset();
    });
  }

  /** the default cell stays blank instead of showing the prompt when the value changes to null */
  static void showPromptForNull(@NonNull ComboBox<String> combo) {
    combo.setButtonCell(new ListCell<>() {
      @Override
      protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty);
        if (empty || item == null) {
          setText(combo.getPromptText());
        }
        else {
          setText(combo.getConverter() != null ? combo.getConverter().toString(item) : item);
        }
      }
    });
  }

  /**
   * @param gameId the table, -1 if the backglass has none: only the settings of all tables can be changed then
   */
  void setData(@NonNull Stage stage, int emulatorId, int gameId, @NonNull NixieSettings settings) {
    this.stage = stage;
    this.emulatorId = emulatorId;
    this.gameId = gameId;
    this.settings = settings;
    tableToggle.setDisable(settings.getTable() == null);
    (settings.getTable() != null ? tableToggle : globalToggle).setSelected(true);
    refresh();
  }

  private boolean isTableScope() {
    return tableToggle.isSelected();
  }

  @NonNull
  private NixieLayout getLayout() {
    return isTableScope() ? settings.getTable() : settings.getGlobal();
  }

  private void change(Consumer<NixieLayout> change) {
    if (updating || settings == null) {
      return;
    }
    change.accept(getLayout());
    (isTableScope() ? tableChanges : globalChanges).add(change);
    refreshButtons();
  }

  private void refresh() {
    if (settings == null) {
      return;
    }
    NixieLayout layout = getLayout();
    updating = true;
    try {
      List<String> renderers = new ArrayList<>(List.of(NixieSettings.RENDERER_B2S, NixieSettings.RENDERER_NIXIE));
      if (isTableScope()) {
        renderers.addFirst(INHERITED);
        if (settings.isPupPluginEnabled() || NixieSettings.RENDERER_PUP.equals(layout.getRenderer())) {
          renderers.add(NixieSettings.RENDERER_PUP);
        }
      }
      rendererCombo.getItems().setAll(renderers);
      rendererCombo.setValue(layout.getRenderer() != null ? layout.getRenderer() : INHERITED);
      dmdStyleCombo.setValue(layout.getDmdStyle());
      segmentStyleCombo.setValue(layout.getSegmentStyle());
      tintPicker.setValue(layout.getTint() != null ? Color.web(layout.getTint()) : Color.WHITE);
      glassCombo.getItems().setAll(settings.getGlassImages());
      glassCombo.setValue(layout.getGlassImage());
    }
    finally {
      updating = false;
    }
    refreshTintReset();

    if (isTableScope()) {
      stateLabel.setText(Messages.get(layout.isCustom() ? "backglass.nixie.state_table_custom" : "backglass.nixie.state_table_inherited"));
    }
    else {
      stateLabel.setText(Messages.get(layout.isCustom() ? "backglass.nixie.state_global_custom" : "backglass.nixie.state_global_default"));
    }
    // always one line high, also without a path: the window does not grow when the scope is switched
    String path = layout.getPath();
    pathLabel.setText(path != null ? path : " ");
    pathLabel.setTooltip(path != null ? new Tooltip(path) : null);

    layoutBox.setVisible(isTableScope());
    layoutBtn.setDisable(!settings.isTableLayoutEditable());
    layoutLabel.setText(Messages.get(!settings.isTableLayoutEditable() ? "backglass.nixie_layout.not_editable"
        : layoutSaved && settings.isTableLayoutCustom() ? "backglass.nixie_layout.saved"
        : settings.isTableLayoutCustom() ? "backglass.nixie_layout.custom" : "backglass.nixie_layout.none"));

    String warning = getWarning();
    warningLabel.setText(warning);
    warningBox.setVisible(warning != null);
    form.setDisable(!settings.isLayoutsAvailable());
    glassCombo.setDisable(settings.getGlassImages().isEmpty());
    resetBtn.setDisable(!layout.isCustom() && !(isTableScope() && layout.getRenderer() != null));
    refreshButtons();
  }

  /** the display layout and a reset are saved already, there is nothing to cancel then */
  private void refreshButtons() {
    boolean unsaved = !tableChanges.isEmpty() || !globalChanges.isEmpty();
    saveBtn.setDisable(!unsaved);
    cancelBtn.setText(Messages.get(!unsaved && (tableChanged || globalChanged) ? "common.close" : "common.cancel"));
  }

  private void refreshTintReset() {
    tintResetBtn.setDisable(Color.WHITE.equals(tintPicker.getValue()));
  }

  @Nullable
  private String getWarning() {
    if (!settings.isLayoutsAvailable()) {
      return Messages.get("backglass.nixie.no_layouts");
    }
    if (!settings.isPluginEnabled()) {
      return Messages.get("backglass.nixie.plugin_disabled");
    }
    if (isTableScope() && settings.isTableLayoutMismatch()) {
      return Messages.get("backglass.nixie.layout_mismatch", NixieTableLayoutDialogController.getDisplayName(settings.getRomDisplays()));
    }
    return settings.isScoreViewEnabled() ? null : Messages.get("backglass.place_dmd.scoreview_disabled");
  }

  @Nullable
  private String getRendererLabel(@Nullable String renderer) {
    if (renderer == null || settings == null) {
      return null;
    }
    if (INHERITED.equals(renderer)) {
      return Messages.get("backglass.nixie.renderer_inherited", (settings.isPupFirst() ? NixieSettings.RENDERER_PUP + ", " : "") + settings.getGlobal().getRenderer());
    }
    return NixiePriority.getRendererLabel(renderer);
  }

  @FXML
  private void onTintReset() {
    tintPicker.setValue(Color.WHITE);
  }

  @FXML
  private void onReset() {
    boolean table = isTableScope();
    NixieLayout layout = getLayout();
    Optional<ButtonType> result = WidgetFactory.showConfirmation(stage,
        Messages.get(table ? "backglass.nixie.reset_table" : "backglass.nixie.reset_global"),
        Messages.get(table ? "backglass.nixie.reset_table_help" : "backglass.nixie.reset_global_help"), layout.getPath());
    if (result.isEmpty() || result.get() != ButtonType.OK) {
      return;
    }
    run(() -> {
      client.getVpxService().resetNixieLayout(emulatorId, table ? gameId : -1);
      markChanged(table);
      return client.getVpxService().getNixieSettings(emulatorId, gameId);
    }, updated -> {
      (table ? tableChanges : globalChanges).clear();
      setSettings(updated);
    });
  }

  /** applies the unsaved changes to the reloaded settings */
  private void setSettings(@NonNull NixieSettings updated) {
    settings = updated;
    if (settings.getTable() != null) {
      tableChanges.forEach(change -> change.accept(settings.getTable()));
    }
    globalChanges.forEach(change -> change.accept(settings.getGlobal()));
    refresh();
  }

  /** the layout is saved by its own dialog, the changes of this one are kept */
  @FXML
  private void onTableLayout() {
    if (!settings.getTableLayouts().isEmpty() && BackglassManagerDialogs.openNixieTableLayout(stage, emulatorId, gameId, settings, settings.getTable().getPath())) {
      markChanged(true);
      layoutSaved = true;
      NixiePriority.checkLayoutHidden(stage, gameId, () -> run(() -> client.getVpxService().getNixieSettings(emulatorId, gameId), this::setSettings));
    }
  }

  @FXML
  private void onSave() {
    NixieLayout table = !tableChanges.isEmpty() ? settings.getTable() : null;
    NixieLayout global = !globalChanges.isEmpty() ? settings.getGlobal() : null;
    run(() -> {
      // the table first: its unchanged values are compared with the ones it inherited so far
      if (table != null) {
        client.getVpxService().saveNixieLayout(emulatorId, gameId, table);
        markChanged(true);
      }
      if (global != null) {
        client.getVpxService().saveNixieLayout(emulatorId, -1, global);
        markChanged(false);
      }
      return settings;
    }, saved -> stage.close());
  }

  private void markChanged(boolean table) {
    if (table) {
      tableChanged = true;
    }
    else {
      globalChanged = true;
    }
  }

  private void run(Supplier<NixieSettings> action, Consumer<NixieSettings> onSuccess) {
    stage.getScene().getRoot().setDisable(true);
    JFXFuture.supplyAsync(action::get)
        .thenAcceptLater(updated -> {
          stage.getScene().getRoot().setDisable(false);
          onSuccess.accept(updated);
        })
        .onErrorLater(ex -> {
          stage.getScene().getRoot().setDisable(false);
          Throwable cause = ex.getCause() != null && ex instanceof java.util.concurrent.CompletionException ? ex.getCause() : ex;
          WidgetFactory.showAlert(stage, Messages.get("common.error"), cause.getMessage());
        });
  }

  boolean isTableChanged() {
    return tableChanged;
  }

  boolean isGlobalChanged() {
    return globalChanged;
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    stage.close();
  }

  @Override
  public void onDialogCancel() {
  }
}
