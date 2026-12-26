package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.ui.Studio;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Optional;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * The option of the asset upload dialogs to enable the VPX 10.9 plugins the uploaded file needs. It is only shown if a
 * plugin is installed, but disabled in the VPinballX.ini.
 */
public class EnablePluginsOption {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /** shared with the table upload dialog */
  static final String ENABLE_PLUGINS = "tableUploadEnablePlugins";

  private final VBox box;
  private final CheckBox checkBox = new CheckBox();

  private int lookupId = 0;
  private int emulatorId = -1;
  private List<String> disabledPlugins = List.of();

  public EnablePluginsOption(@NonNull VBox box) {
    this.box = box;
    checkBox.setMnemonicParsing(false);
    checkBox.getStyleClass().addAll("sm-accent-checkbox", "sm-text");
    checkBox.setSelected(isEnabledByDefault());
    checkBox.selectedProperty().addListener((obs, o, n) -> LocalUISettings.saveProperty(ENABLE_PLUGINS, String.valueOf(n)));
    Label hint = new Label(Messages.get("tables.upload.enable_plugins_hint"));
    hint.setWrapText(true);
    hint.getStyleClass().addAll("sm-small", "sm-checkbox-hint");
    box.getChildren().setAll(checkBox, hint);
    box.managedProperty().bind(box.visibleProperty());
    box.setVisible(false);
  }

  private static boolean isEnabledByDefault() {
    return !"false".equalsIgnoreCase(LocalUISettings.getString(ENABLE_PLUGINS));
  }

  /**
   * Checks the plugins for a new file selection.
   */
  public void update(@Nullable GameRepresentation game, @NonNull List<String> requiredPlugins) {
    int id = ++lookupId;
    disabledPlugins = List.of();
    box.setVisible(false);
    if (!isSupported(game) || requiredPlugins.isEmpty()) {
      return;
    }
    emulatorId = game.getEmulatorId();
    JFXFuture.supplyAsync(() -> getDisabledPlugins(game.getEmulatorId(), requiredPlugins))
        .thenAcceptLater(disabled -> {
          if (id != lookupId || disabled.isEmpty()) {
            return;
          }
          disabledPlugins = disabled;
          checkBox.setText(Messages.get("tables.table_move_copy.enable_plugins", String.join(", ", disabled)));
          box.setVisible(true);
          if (box.getScene() != null && box.getScene().getWindow() != null) {
            box.getScene().getWindow().sizeToScene();
          }
        })
        .onErrorLater(e -> LOG.warn("Failed to read the VPX plugins: {}", e.getMessage(), e));
  }

  /**
   * Enables the plugins if the option is shown and selected, called after the upload.
   */
  public void apply() {
    if (!disabledPlugins.isEmpty() && checkBox.isSelected()) {
      enable(emulatorId, disabledPlugins);
    }
  }

  /**
   * For uploads without a dialog: asks if disabled plugins should be enabled.
   */
  public static void confirm(@NonNull GameRepresentation game, @NonNull List<String> requiredPlugins) {
    if (!isSupported(game) || requiredPlugins.isEmpty() || !isEnabledByDefault()) {
      return;
    }
    JFXFuture.supplyAsync(() -> getDisabledPlugins(game.getEmulatorId(), requiredPlugins))
        .thenAcceptLater(disabled -> {
          if (disabled.isEmpty()) {
            return;
          }
          Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage,
              Messages.get("tables.table_move_copy.enable_plugins", String.join(", ", disabled)), Messages.get("tables.upload.enable_plugins_hint"));
          if (result.isPresent() && result.get().equals(ButtonType.OK)) {
            enable(game.getEmulatorId(), disabled);
          }
        })
        .onErrorLater(e -> LOG.warn("Failed to read the VPX plugins: {}", e.getMessage(), e));
  }

  private static boolean isSupported(@Nullable GameRepresentation game) {
    GameEmulatorRepresentation emulator = game != null ? client.getEmulatorService().getGameEmulator(game.getEmulatorId()) : null;
    return emulator != null && emulator.isVpxEmulator() && emulator.isVpx109Emulator();
  }

  @NonNull
  private static List<String> getDisabledPlugins(int emulatorId, @NonNull List<String> requiredPlugins) {
    VpxPlugins plugins = client.getVpxService().getPlugins(emulatorId);
    if (plugins == null || !plugins.isIniCreated()) {
      return List.of();
    }
    return requiredPlugins.stream()
        .filter(id -> plugins.getPlugins().stream().anyMatch(p -> p.isInstalled() && !p.isEnabled() && id.equalsIgnoreCase(p.getId())))
        .toList();
  }

  private static void enable(int emulatorId, @NonNull List<String> plugins) {
    JFXFuture.runAsync(() -> plugins.forEach(id -> client.getVpxService().setPluginEnabled(emulatorId, id, true)))
        .onErrorLater(e -> {
          LOG.error("Failed to enable the plugins {}: {}", plugins, e.getMessage(), e);
          Throwable cause = e.getCause() != null ? e.getCause() : e;
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), cause.getMessage());
        });
  }

  /**
   * @return the ids of the VPX plugins that are needed for the asset type of the upload dialog
   */
  @NonNull
  public static List<String> getRequiredPlugins(@NonNull AssetType assetType, @Nullable File file, @Nullable UploaderAnalysis analysis) {
    List<String> supported = switch (assetType) {
      case ALT_SOUND -> List.of("AltSound");
      case ALT_COLOR -> List.of("Serum", "VNI");
      case PUP_PACK -> List.of("PUP");
      case DIRECTB2S -> List.of("B2S");
      case DMD_PACK -> List.of("FlexDMD");
      default -> List.of();
    };
    if (analysis != null && analysis.isArchive()) {
      return analysis.getRequiredVpxPlugins().stream().filter(supported::contains).toList();
    }
    if (file == null) {
      return List.of();
    }
    // .B2SPro files need another plugin, .pac files are not supported by VPX 10.9
    String plugin = switch (FilenameUtils.getExtension(file.getName()).toLowerCase()) {
      case "crz", "cromc" -> "Serum";
      case "vni", "pal" -> "VNI";
      case "directb2s" -> "B2S";
      default -> null;
    };
    return plugin != null && supported.contains(plugin) ? List.of(plugin) : List.of();
  }
}
